package com.opeshealth.medisentria.programmes;

import com.opeshealth.medisentria.foundation.settings.Settings;
import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import com.opeshealth.medisentria.surveillance.EpisodeService;
import com.opeshealth.medisentria.surveillance.SurveillanceService;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * MS-10 malaria programme. Rules that matter: (1) the case definition is never invented here: a programme definition only points at an
 * APPROVED surveillance policy (exact code system, version and code); (2) a record links one episode that the shared episode engine
 * currently counts as CONFIRMED, so confirmed counts always come from that engine; (3) there is no treatment dose or default of any
 * kind, only a reference to the treatment evidence; (4) evidence and reconciliation are append-only.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class MalariaService {
    static final Set<String> PURPOSE = Set.of("malaria_programme");
    static final Set<String> KINDS = Set.of("TEST", "TREATMENT", "PREVENTION", "OUTCOME", "FOLLOW_UP");
    static final Set<String> TEST_RESULTS = Set.of("POSITIVE", "NEGATIVE", "INCONCLUSIVE");
    static final Set<String> OUTCOMES = Set.of("RECOVERED", "DIED", "REFERRED", "LOST_TO_FOLLOW_UP", "UNKNOWN");
    static final Set<String> DECISIONS = Set.of("RECURRENCE", "NEW_ILLNESS", "FOLLOW_UP_DONE");
    public static final Gate.Requirement DEFINE = Gate.Requirement.of(Set.of("government_reviewer"), PURPOSE, false);
    public static final Gate.Requirement DECIDE = Gate.Requirement.of(Set.of("government_reviewer"), PURPOSE, true);
    public static final Gate.Requirement LINK = Gate.Requirement.of(Set.of("malaria_officer", "facility_surveillance_officer"), PURPOSE, false);
    public static final Gate.Requirement RECONCILE = Gate.Requirement.of(Set.of("clinical_reviewer"), PURPOSE, false);
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("malaria_officer", "facility_surveillance_officer", "clinical_reviewer", "government_reviewer"), PURPOSE, false);

    public record DefinitionView(UUID definitionId, UUID policyId, String codeSystem, String codeVersion, String conditionCode, String state, String proposedBy) {}
    public record EvidenceView(UUID evidenceId, String kind, String evidenceRef, String resultCode, Instant occurredOn, String actor) {}
    public record ReconciliationView(UUID reconciliationId, String decision, UUID relatedRecordId, String reasonCode, String actor) {}
    public record RecordView(UUID recordId, UUID episodeId, UUID definitionId, String policyVersion, String caseClassification, boolean stillConfirmed, String patientLink,
                             String latestOutcome, List<EvidenceView> evidence, List<ReconciliationView> reconciliations, List<UUID> possibleRecurrences, String linkedBy) {}
    public record Eligible(UUID episodeId, UUID definitionId, String conditionCode, String patientLink) {}
    public record Report(long confirmedCases, long linkedNoLongerConfirmed, long tested, long testedPositive, long treatmentRecorded, long deaths, long withoutOutcome,
                         long preventionRecorded, String interventionCoveragePercent, long recurrenceNotReconciled) {}
    /** The published dashboard: every figure passes the same small-cell rules as the other programme reports (NcdService), so a withheld cell carries no number. */
    public record Dashboard(int suppressionThreshold, List<NcdService.Cell> cells, String interventionCoveragePercent) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    private final EpisodeService episodes;
    private final SurveillanceService surveillance;
    public MalariaService(JdbcTemplate db, Gate gate, AuditService audit, EpisodeService episodes, SurveillanceService surveillance) {
        this.db = db; this.gate = gate; this.audit = audit; this.episodes = episodes; this.surveillance = surveillance;
    }

    // ------------------------------------------------------------------ definitions
    private static final String DEF_STATE = "coalesce((select e.state from malaria_definition_event e where e.tenant_id=d.tenant_id and e.definition_id=d.definition_id order by e.seq desc limit 1),'PROPOSED')";

    private DefinitionView definition(Principal p, UUID id) {
        var rows = db.query("select d.definition_id,d.policy_id,c.code_system,c.code_version,c.disease_code,d.proposed_by," + DEF_STATE + " as state from malaria_definition d"
            + " join case_policy c on c.tenant_id=d.tenant_id and c.policy_id=d.policy_id where d.tenant_id=? and d.definition_id=?",
            (rs, i) -> new DefinitionView(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString("state"), rs.getString(6)), p.scope().tenantId(), id);
        if (rows.isEmpty()) throw new FoundationExceptions.Missing();
        return rows.getFirst();
    }

    @Transactional
    public DefinitionView proposeDefinition(Principal p, UUID definitionId, UUID policyId) {
        gate.require(p, "MALARIA_DEFINE", DEFINE);
        Check.required(definitionId, "definitionId"); Check.required(policyId, "policyId");
        var existing = db.queryForList("select policy_id from malaria_definition where tenant_id=? and definition_id=?", UUID.class, p.scope().tenantId(), definitionId);
        if (!existing.isEmpty()) { if (existing.getFirst().equals(policyId)) return definition(p, definitionId); throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        if (!surveillance.policyFor(p, policyId).state().equals("APPROVED")) throw gate.reject(p, "MALARIA_DEFINE", "case_policy", policyId.toString(), "malaria_programme", "POLICY_NOT_APPROVED");
        if (db.queryForObject("select count(*) from malaria_definition where tenant_id=? and policy_id=?", Integer.class, p.scope().tenantId(), policyId) > 0)
            throw new FoundationExceptions.Conflict("DEFINITION_EXISTS");
        db.update("insert into malaria_definition(tenant_id,definition_id,policy_id,proposed_by) values (?,?,?,?)", p.scope().tenantId(), definitionId, policyId, p.actor());
        audit.record(p, "MALARIA_DEFINE", "malaria_definition", definitionId.toString(), "malaria_programme", "PROPOSED");
        return definition(p, definitionId);
    }

    @Transactional
    public DefinitionView decideDefinition(Principal p, UUID definitionId, String decision, String approvalRef) {
        Check.required(definitionId, "definitionId"); Check.in(decision, Set.of("APPROVE", "REJECT"), "decision"); Check.match(approvalRef, Check.REF, "approvalRef");
        gate.require(p, "MALARIA_" + decision, DECIDE);
        DefinitionView v = definition(p, definitionId);
        String target = decision.equals("APPROVE") ? "APPROVED" : "REJECTED";
        if (v.state().equals(target)) return v;
        if (!v.state().equals("PROPOSED")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + v.state());
        if (v.proposedBy().equals(p.actor())) throw gate.reject(p, "MALARIA_" + decision, "malaria_definition", definitionId.toString(), "malaria_programme", "SELF_APPROVAL");
        db.update("insert into malaria_definition_event(tenant_id,definition_id,state,actor,approval_ref) values (?,?,?,?,?)", p.scope().tenantId(), definitionId, target, p.actor(), approvalRef);
        audit.record(p, "MALARIA_" + decision, "malaria_definition", definitionId.toString(), "malaria_programme", target);
        return definition(p, definitionId);
    }

    /** Every row, read page by page (reports and in-process callers); the web reads definitionsPage. */
    @Transactional(readOnly = true)
    public List<DefinitionView> definitions(Principal p) { return Keyset.all((c, n) -> definitionsPage(p, c, n)); }

    @Transactional(readOnly = true)
    public Keyset.Page<DefinitionView> definitionsPage(Principal p, String cursor, Integer limit) {
        gate.require(p, "MALARIA_DEFINITION_LIST", READ);
        return Keyset.ofIds(db, "malaria_definition", "definition_id", "created_at", "", p.scope().tenantId(), new Object[0], cursor, limit, id -> definition(p, id));
    }

    // ------------------------------------------------------------------ records
    @Transactional
    public RecordView link(Principal p, UUID recordId, UUID episodeId, UUID definitionId) {
        gate.require(p, "MALARIA_LINK", LINK);
        Check.required(recordId, "recordId"); Check.required(episodeId, "episodeId"); Check.required(definitionId, "definitionId");
        var byId = db.query("select episode_id,definition_id from malaria_record where tenant_id=? and record_id=?", (rs, i) -> new UUID[] { rs.getObject(1, UUID.class), rs.getObject(2, UUID.class) }, p.scope().tenantId(), recordId);
        if (!byId.isEmpty()) { if (byId.getFirst()[0].equals(episodeId) && byId.getFirst()[1].equals(definitionId)) return record(p, recordId); throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        if (!db.queryForList("select 1 from malaria_record where tenant_id=? and episode_id=?", Integer.class, p.scope().tenantId(), episodeId).isEmpty()) throw new FoundationExceptions.Conflict("ALREADY_LINKED");
        DefinitionView d = definition(p, definitionId);
        if (!d.state().equals("APPROVED")) throw gate.reject(p, "MALARIA_LINK", "malaria_definition", definitionId.toString(), "malaria_programme", "DEFINITION_NOT_APPROVED");
        var e = episodes.episodeFor(p, episodeId);
        if (!(e.codeSystem().equals(d.codeSystem()) && e.codeVersion().equals(d.codeVersion()) && e.conditionCode().equals(d.conditionCode())))
            throw gate.reject(p, "MALARIA_LINK", "disease_episode", episodeId.toString(), "malaria_programme", "DEFINITION_MISMATCH");
        if (!"CONFIRMED".equals(e.effectiveClassification())) throw gate.reject(p, "MALARIA_LINK", "disease_episode", episodeId.toString(), "malaria_programme", "EPISODE_NOT_CONFIRMED");
        db.update("insert into malaria_record(tenant_id,record_id,episode_id,definition_id,created_by) values (?,?,?,?,?)", p.scope().tenantId(), recordId, episodeId, definitionId, p.actor());
        audit.record(p, "MALARIA_LINK", "malaria_record", recordId.toString(), "malaria_programme", "LINKED");
        return record(p, recordId);
    }

    @Transactional
    public RecordView addEvidence(Principal p, UUID recordId, UUID evidenceId, String kind, String evidenceRef, String resultCode, Instant occurredOn) {
        gate.require(p, "MALARIA_EVIDENCE", LINK);
        Check.required(recordId, "recordId"); Check.required(evidenceId, "evidenceId"); Check.in(kind, KINDS, "kind"); Check.match(evidenceRef, Check.REF, "evidenceRef"); Check.required(occurredOn, "occurredOn");
        switch (kind) {
            case "TEST" -> Check.in(resultCode, TEST_RESULTS, "resultCode");
            case "OUTCOME" -> Check.in(resultCode, OUTCOMES, "resultCode");
            default -> Check.match(resultCode, Check.CODE, "resultCode");
        }
        record(p, recordId); // 404 if absent in this tenant
        var existing = db.query("select record_id,kind,evidence_ref,result_code,occurred_on from malaria_evidence where tenant_id=? and evidence_id=?",
            (rs, i) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getTimestamp(5).toInstant() }, p.scope().tenantId(), evidenceId);
        if (!existing.isEmpty()) {
            Object[] o = existing.getFirst();
            if (o[0].equals(recordId) && o[1].equals(kind) && o[2].equals(evidenceRef) && o[3].equals(resultCode) && ((Instant) o[4]).toEpochMilli() == occurredOn.toEpochMilli()) return record(p, recordId);
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        if (occurredOn.isAfter(Instant.now().plusSeconds(300))) throw gate.reject(p, "MALARIA_EVIDENCE", "malaria_record", recordId.toString(), "malaria_programme", "FUTURE_DATE");
        db.update("insert into malaria_evidence(tenant_id,evidence_id,record_id,kind,evidence_ref,result_code,occurred_on,actor) values (?,?,?,?,?,?,?,?)",
            p.scope().tenantId(), evidenceId, recordId, kind, evidenceRef, resultCode, java.sql.Timestamp.from(occurredOn.truncatedTo(java.time.temporal.ChronoUnit.MICROS)), p.actor());
        audit.record(p, "MALARIA_EVIDENCE", "malaria_record", recordId.toString(), "malaria_programme", kind);
        return record(p, recordId);
    }

    /** Clinical review of whether a later record for the same person is a recurrence or a new illness, or that follow-up is complete. */
    @Transactional
    public RecordView reconcile(Principal p, UUID reconciliationId, UUID recordId, String decision, UUID relatedRecordId, String reasonCode) {
        gate.require(p, "MALARIA_RECONCILE", RECONCILE);
        Check.required(reconciliationId, "reconciliationId"); Check.required(recordId, "recordId"); Check.in(decision, DECISIONS, "decision"); Check.match(reasonCode, Check.CODE, "reasonCode");
        RecordView v = record(p, recordId);
        var existing = db.query("select record_id,decision,related_record_id,reason_code from malaria_reconciliation where tenant_id=? and reconciliation_id=?",
            (rs, i) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class), rs.getString(4) }, p.scope().tenantId(), reconciliationId);
        if (!existing.isEmpty()) {
            Object[] o = existing.getFirst();
            if (o[0].equals(recordId) && o[1].equals(decision) && Objects.equals(o[2], relatedRecordId) && o[3].equals(reasonCode)) return v;
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        if (v.linkedBy().equals(p.actor())) throw gate.reject(p, "MALARIA_RECONCILE", "malaria_record", recordId.toString(), "malaria_programme", "SELF_RECONCILE");
        if (decision.equals("RECURRENCE")) {
            if (relatedRecordId == null || relatedRecordId.equals(recordId) || !v.possibleRecurrences().contains(relatedRecordId))
                throw gate.reject(p, "MALARIA_RECONCILE", "malaria_record", recordId.toString(), "malaria_programme", "RECURRENCE_NOT_SAME_PERSON");
        } else if (relatedRecordId != null && !v.possibleRecurrences().contains(relatedRecordId)) {
            throw gate.reject(p, "MALARIA_RECONCILE", "malaria_record", recordId.toString(), "malaria_programme", "RECURRENCE_NOT_SAME_PERSON");
        }
        db.update("insert into malaria_reconciliation(tenant_id,reconciliation_id,record_id,decision,related_record_id,reason_code,actor) values (?,?,?,?,?,?,?)",
            p.scope().tenantId(), reconciliationId, recordId, decision, relatedRecordId, reasonCode, p.actor());
        audit.record(p, "MALARIA_RECONCILE", "malaria_record", recordId.toString(), "malaria_programme", decision);
        return record(p, recordId);
    }

    /** Confirmed episodes (per the shared episode engine) that match an approved definition and are not yet linked: what a malaria officer may link. */
    @Transactional(readOnly = true)
    public List<Eligible> eligible(Principal p) {
        gate.require(p, "MALARIA_ELIGIBLE", LINK);
        List<Eligible> out = new ArrayList<>();
        for (UUID defId : db.queryForList("select definition_id from malaria_definition where tenant_id=?", UUID.class, p.scope().tenantId())) {
            DefinitionView d = definition(p, defId);
            if (!d.state().equals("APPROVED")) continue;
            // Confirmation is derived by the episode engine: read batch by batch so a confirmed episode is never lost behind newer unconfirmed ones.
            for (UUID id : ProgrammePaging.collect(db, "select e.episode_id from disease_episode e where e.tenant_id=? and e.code_system=? and e.code_version=? and e.condition_code=?"
                + " and not exists (select 1 from malaria_record r where r.tenant_id=e.tenant_id and r.episode_id=e.episode_id) order by e.opened_at desc, e.episode_id limit ? offset ?",
                List.of(p.scope().tenantId(), d.codeSystem(), d.codeVersion(), d.conditionCode()),
                id -> "CONFIRMED".equals(episodes.episodeFor(p, id).effectiveClassification()), ProgrammePaging.PAGE)) {
                var e = episodes.episodeFor(p, id);
                out.add(new Eligible(id, defId, e.conditionCode(), e.patientLink()));
            }
        }
        return out;
    }

    @Transactional(readOnly = true)
    public RecordView detail(Principal p, UUID recordId) { gate.require(p, "MALARIA_READ", READ); return record(p, recordId); }

    @Transactional(readOnly = true)
    public List<RecordView> list(Principal p) { return list(p, 0); }

    @Transactional(readOnly = true)
    public List<RecordView> list(Principal p, int page) { return list(p, ListFilter.NONE, page); }

    /** Records narrowed by the period they were opened in, latest outcome (NONE: no outcome yet) and person link text; all in SQL, before the page is cut. */
    @Transactional(readOnly = true)
    public List<RecordView> list(Principal p, ListFilter filter, int page) {
        gate.require(p, "MALARIA_LIST", READ);
        List<Object> binds = new ArrayList<>(List.of(p.scope().tenantId()));
        binds.addAll(Arrays.asList(filter.periodBinds()));
        String where = ListFilter.period("r.created_at");
        if (filter.status() != null) { where += "and coalesce((select e.result_code from malaria_evidence e where e.tenant_id=r.tenant_id and e.record_id=r.record_id and e.kind='OUTCOME' order by e.seq desc limit 1),'NONE')=? "; binds.add(filter.status()); }
        if (filter.search() != null) { where += "and exists(select 1 from disease_episode x where x.tenant_id=r.tenant_id and x.episode_id=r.episode_id and position(? in lower(x.patient_link))>0) "; binds.add(filter.search()); }
        binds.add(ProgrammePaging.PAGE); binds.add(ProgrammePaging.offset(page));
        return db.queryForList("select r.record_id from malaria_record r where r.tenant_id=?" + where + "order by r.created_at desc, r.record_id limit ? offset ?", UUID.class, binds.toArray()).stream().map(id -> record(p, id)).toList();
    }

    /** The national malaria dashboard. Raw figures never leave: small counts are withheld (primary), a part whose remainder is small is withheld (complementary), and a total split only into small parts is withheld (protection of totals). */
    @Transactional(readOnly = true)
    public Dashboard report(Principal p) {
        gate.require(p, "MALARIA_REPORT", READ);
        return publish(reportFor(p), Settings.smallCountThreshold(db, p.scope().tenantId()));
    }

    /** Aggregate CSV of the same suppressed dashboard; audited as an export. No record-level or patient data leaves. */
    @Transactional
    public String exportCsv(Principal p) {
        Dashboard d = report(p);
        List<List<Object>> rows = new ArrayList<>();
        for (NcdService.Cell c : d.cells()) rows.add(Arrays.asList("indicator", c.indicator(), ProgrammeCsv.cell(c.value(), c.suppressed())));
        rows.add(Arrays.asList("summary", "interventionCoveragePercent", d.interventionCoveragePercent()));
        rows.add(Arrays.asList("summary", "suppressionThreshold", d.suppressionThreshold()));
        audit.record(p, "MALARIA_EXPORT", "malaria_report", "malaria", "malaria_programme", "EXPORTED");
        return ProgrammeCsv.of(List.of("section", "name", "value"), rows);
    }

    /** Parts of the confirmed cases that are published beside it; each part and its unpublished remainder must both be safe to disclose. */
    private static final List<String> PARTS_OF_CONFIRMED = List.of("TESTED", "TESTED_POSITIVE", "TREATMENT_RECORDED", "PREVENTION_RECORDED", "RECURRENCE_NOT_RECONCILED");

    /** Applies the shared programme disclosure rules (NcdService.cell, conditionCells and totalRevealsWithheld) to the raw malaria figures. */
    static Dashboard publish(Report r) { return publish(r, NcdService.SUPPRESSION_THRESHOLD); }

    static Dashboard publish(Report r, int threshold) {
        Map<String, Long> raw = new LinkedHashMap<>();
        raw.put("CONFIRMED_CASES", r.confirmedCases()); raw.put("LINKED_NO_LONGER_CONFIRMED", r.linkedNoLongerConfirmed());
        raw.put("TESTED", r.tested()); raw.put("TESTED_POSITIVE", r.testedPositive()); raw.put("TREATMENT_RECORDED", r.treatmentRecorded());
        raw.put("DEATHS", r.deaths()); raw.put("WITHOUT_OUTCOME", r.withoutOutcome()); raw.put("PREVENTION_RECORDED", r.preventionRecorded());
        raw.put("RECURRENCE_NOT_RECONCILED", r.recurrenceNotReconciled());
        Set<String> withheld = new HashSet<>();
        raw.forEach((k, v) -> { if (NcdService.cell(k, v, threshold).suppressed()) withheld.add(k); }); // primary
        for (String part : PARTS_OF_CONFIRMED) protect("CONFIRMED_CASES", List.of(part), raw, withheld, threshold);
        // Deaths and no-outcome are disjoint parts of confirmed cases: the joint remainder (other recorded outcomes) must be protected too.
        protect("CONFIRMED_CASES", List.of("DEATHS", "WITHOUT_OUTCOME"), raw, withheld, threshold);
        protect("TESTED", List.of("TESTED_POSITIVE"), raw, withheld, threshold); // tested minus positive is the negative/inconclusive remainder
        List<NcdService.Cell> cells = raw.entrySet().stream().map(e -> withheld.contains(e.getKey()) ? new NcdService.Cell(e.getKey(), null, true) : new NcdService.Cell(e.getKey(), e.getValue(), false)).toList();
        // Missing is never zero, and a percentage over a withheld figure would reveal it.
        String coverage = r.confirmedCases() == 0 || withheld.contains("CONFIRMED_CASES") || withheld.contains("PREVENTION_RECORDED") ? null
            : String.format(Locale.ROOT, "%.1f", 100.0 * r.preventionRecorded() / r.confirmedCases());
        return new Dashboard(threshold, cells, coverage);
    }

    /** total = parts + remainder (a disjoint partition). The remainder is not published but follows by subtraction: complementary suppression withholds the part when the remainder is small, and the total is withheld when both are small. */
    private static void protect(String total, List<String> parts, Map<String, Long> raw, Set<String> withheld, int threshold) {
        Map<String, Long> split = new LinkedHashMap<>();
        long rest = raw.get(total);
        for (String part : parts) { split.put(part, raw.get(part)); rest -= raw.get(part); }
        split.put("REMAINDER", rest); // never published, but derivable as total minus the shown parts
        List<NcdService.Cell> cells = NcdService.conditionCells(split, threshold);
        for (NcdService.Cell c : cells) if (c.suppressed() && parts.contains(c.indicator())) withheld.add(c.indicator());
        if (NcdService.totalRevealsWithheld(split, cells, threshold)) withheld.add(total);
    }

    /** The same figures for in-process composition by other modules (government reporting, performance, dashboard). The caller enforces its own authorisation. */
    @Transactional(readOnly = true)
    public Report reportFor(Principal p) {
        long confirmed = 0, notConfirmed = 0, tested = 0, positive = 0, treated = 0, deaths = 0, noOutcome = 0, prevented = 0, recurrence = 0;
        for (UUID id : db.queryForList("select record_id from malaria_record where tenant_id=?", UUID.class, p.scope().tenantId())) {
            RecordView v = record(p, id);
            if (!v.stillConfirmed()) { notConfirmed++; continue; } // confirmed counts only ever come from the shared episode engine
            confirmed++;
            boolean t = false, pos = false, tr = false, pr = false;
            for (EvidenceView e : v.evidence()) {
                switch (e.kind()) {
                    case "TEST" -> { t = true; if (e.resultCode().equals("POSITIVE")) pos = true; }
                    case "TREATMENT" -> tr = true;
                    case "PREVENTION" -> pr = true;
                    default -> { }
                }
            }
            if (t) tested++; if (pos) positive++; if (tr) treated++; if (pr) prevented++;
            if ("DIED".equals(v.latestOutcome())) deaths++;
            if (v.latestOutcome() == null) noOutcome++;
            if (!v.possibleRecurrences().isEmpty() && v.reconciliations().stream().noneMatch(r -> !r.decision().equals("FOLLOW_UP_DONE"))) recurrence++;
        }
        String coverage = confirmed == 0 ? null : String.format(java.util.Locale.ROOT, "%.1f", 100.0 * prevented / confirmed);
        return new Report(confirmed, notConfirmed, tested, positive, treated, deaths, noOutcome, prevented, coverage, recurrence);
    }

    private RecordView record(Principal p, UUID id) {
        var head = db.query("select episode_id,definition_id,created_by from malaria_record where tenant_id=? and record_id=?", (rs, i) -> new Object[] { rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3) }, p.scope().tenantId(), id);
        if (head.isEmpty()) throw new FoundationExceptions.Missing();
        UUID episodeId = (UUID) head.getFirst()[0], defId = (UUID) head.getFirst()[1];
        var ep = episodes.episodeFor(p, episodeId);
        var def = definition(p, defId);
        List<EvidenceView> ev = db.query("select evidence_id,kind,evidence_ref,result_code,occurred_on,actor from malaria_evidence where tenant_id=? and record_id=? order by seq",
            (rs, i) -> new EvidenceView(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getTimestamp(5).toInstant(), rs.getString(6)), p.scope().tenantId(), id);
        List<ReconciliationView> rec = db.query("select reconciliation_id,decision,related_record_id,reason_code,actor from malaria_reconciliation where tenant_id=? and record_id=? order by seq",
            (rs, i) -> new ReconciliationView(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class), rs.getString(4), rs.getString(5)), p.scope().tenantId(), id);
        String outcome = null;
        for (EvidenceView e : ev) if (e.kind().equals("OUTCOME")) outcome = e.resultCode(); // latest by sequence wins
        List<UUID> others = db.query("select r.record_id from malaria_record r join disease_episode x on x.tenant_id=r.tenant_id and x.episode_id=r.episode_id"
            + " where r.tenant_id=? and r.record_id<>? and x.patient_link=? and x.condition_code=? order by r.created_at", (rs, i) -> rs.getObject(1, UUID.class), p.scope().tenantId(), id, ep.patientLink(), ep.conditionCode());
        return new RecordView(id, episodeId, defId, def.codeVersion(), ep.effectiveClassification(), "CONFIRMED".equals(ep.effectiveClassification()), ep.patientLink(), outcome, ev, rec, others, (String) head.getFirst()[2]);
    }

    /** Dated malaria counts and the facilities that ever had a malaria record. */
    public record Monthly(List<PeriodCount> counts, Set<UUID> reporting) {}

    /**
     * Confirmed cases by the month their episode started and the facility of their first report; tested, positive and died are counted on those same cases, in that same month.
     * Confirmation comes only from the shared episode engine. A case with no linked report has no start date and cannot be placed in a period.
     */
    @Transactional(readOnly = true)
    public Monthly monthly(Principal p, java.time.YearMonth from, java.time.YearMonth to) {
        com.opeshealth.medisentria.DatabaseScope.bind(db, p.scope());
        List<PeriodCount> out = new ArrayList<>();
        Set<UUID> reporting = new HashSet<>();
        for (Object[] r : db.query("select record_id,episode_id from malaria_record where tenant_id=?", (rs, i) -> new Object[] { rs.getObject(1, UUID.class), rs.getObject(2, UUID.class) }, p.scope().tenantId())) {
            var ep = episodes.episodeFor(p, (UUID) r[1]);
            UUID facility = surveillance.firstFacility(p, ep.signalIds());
            if (facility != null) reporting.add(facility);
            if (!"CONFIRMED".equals(ep.effectiveClassification()) || ep.episodeStart() == null) continue;
            var m = java.time.YearMonth.from(ep.episodeStart());
            if (m.isBefore(from) || m.isAfter(to)) continue;
            out.add(new PeriodCount("MALARIA_CONFIRMED_CASES", m, facility, 1));
            boolean tested = false, positive = false; String outcome = null;
            for (String[] e : db.query("select kind,result_code from malaria_evidence where tenant_id=? and record_id=? order by seq", (rs, i) -> new String[] { rs.getString(1), rs.getString(2) }, p.scope().tenantId(), r[0])) {
                if (e[0].equals("TEST")) { tested = true; positive |= e[1].equals("POSITIVE"); }
                if (e[0].equals("OUTCOME")) outcome = e[1]; // latest by sequence wins
            }
            if (tested) out.add(new PeriodCount("MALARIA_TESTED", m, facility, 1));
            if (positive) out.add(new PeriodCount("MALARIA_TESTED_POSITIVE", m, facility, 1));
            if ("DIED".equals(outcome)) out.add(new PeriodCount("MALARIA_DEATHS", m, facility, 1));
        }
        return new Monthly(out, reporting);
    }
}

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
    static final Set<String> DECISIONS = Set.of("RECURRENCE", "NEW_ILLNESS", "FOLLOW_UP_DONE", "DEATH_MALARIA", "DEATH_OTHER");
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
        if (decision.startsWith("DEATH_")) {
            // A death is attributed only by a reviewer who neither linked the case nor recorded the outcome.
            if (!"DIED".equals(v.latestOutcome())) throw gate.reject(p, "MALARIA_RECONCILE", "malaria_record", recordId.toString(), "malaria_programme", "NO_DEATH_RECORDED");
            if (v.evidence().stream().filter(e -> e.kind().equals("OUTCOME")).reduce((a, b) -> b).orElseThrow().actor().equals(p.actor())) throw gate.reject(p, "MALARIA_RECONCILE", "malaria_record", recordId.toString(), "malaria_programme", "SELF_RECONCILE");
            if (relatedRecordId != null) throw new IllegalArgumentException("Invalid relatedRecordId");
        } else if (decision.equals("RECURRENCE")) {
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
            // The state is decided for every unlinked episode before the newest are taken, so a confirmed one is never lost behind newer unconfirmed ones.
            out.addAll(com.opeshealth.medisentria.foundation.WholeTable.read(db, () -> db.query("select e.episode_id,e.condition_code,e.patient_link from " + EpisodeService.states("select e.tenant_id,e.episode_id from disease_episode e where e.tenant_id=? and e.code_system=? and e.code_version=? and e.condition_code=?"
                + " and not exists (select 1 from malaria_record r where r.tenant_id=e.tenant_id and r.episode_id=e.episode_id)") + " x join disease_episode e on e.tenant_id=x.tenant_id and e.episode_id=x.episode_id"
                + " where x.effective='CONFIRMED' order by e.opened_at desc, e.episode_id limit ?",
                (rs, i) -> new Eligible(rs.getObject(1, UUID.class), defId, rs.getString(2), rs.getString(3)), p.scope().tenantId(), d.codeSystem(), d.codeVersion(), d.conditionCode(), ProgrammePaging.PAGE)));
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
    public String exportCsv(Principal p) { return exportCsv(p, List.of()); }

    /** The same file followed by the rows of a chosen period and place, already protected by their own service. */
    @Transactional
    public String exportCsv(Principal p, List<List<Object>> more) {
        Dashboard d = report(p);
        List<List<Object>> rows = new ArrayList<>();
        for (NcdService.Cell c : d.cells()) rows.add(Arrays.asList("indicator", c.indicator(), ProgrammeCsv.cell(c.value(), c.suppressed())));
        rows.add(Arrays.asList("summary", "interventionCoveragePercent", d.interventionCoveragePercent()));
        rows.add(Arrays.asList("summary", "suppressionThreshold", d.suppressionThreshold()));
        rows.addAll(more);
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
        return com.opeshealth.medisentria.foundation.WholeTable.read(db, () -> db.queryForObject("select count(*) filter (where confirmed),count(*) filter (where not confirmed),count(*) filter (where confirmed and tested),count(*) filter (where confirmed and positive),count(*) filter (where confirmed and treated),"
            + "count(*) filter (where confirmed and outcome='DIED'),count(*) filter (where confirmed and outcome is null),count(*) filter (where confirmed and prevented),count(*) filter (where confirmed and repeated and not compared) from " + CASES + " c",
            (rs, i) -> {
                long confirmed = rs.getLong(1), prevented = rs.getLong(8);
                String coverage = confirmed == 0 ? null : String.format(java.util.Locale.ROOT, "%.1f", 100.0 * prevented / confirmed);
                return new Report(confirmed, rs.getLong(2), rs.getLong(3), rs.getLong(4), rs.getLong(5), rs.getLong(6), rs.getLong(7), prevented, coverage, rs.getLong(9));
            }, caseBinds(p)));
    }

    /**
     * One row per malaria record with everything a report counts (binds: {@link #caseBinds}). Whether the case is confirmed, when it started and where it was first reported come from the shared
     * episode engine ({@link EpisodeService#states}); the latest outcome and death review win by sequence; repeated: the same person has another malaria record for the condition.
     */
    private static final String CASES = "(select r.tenant_id,r.record_id,e.patient_link,coalesce(x.effective='CONFIRMED',false) as confirmed,x.started,x.facility_id,coalesce(v.tested,false) as tested,coalesce(v.positive,false) as positive,"
        + "coalesce(v.treated,false) as treated,coalesce(v.prevented,false) as prevented,v.outcome,count(*) over (partition by e.patient_link,e.condition_code)>1 as repeated,coalesce(q.compared,false) as compared,"
        + "coalesce(v.followed,false) or coalesce(q.followed,false) as followed,q.death from malaria_record r join disease_episode e on e.tenant_id=r.tenant_id and e.episode_id=r.episode_id"
        + " join " + EpisodeService.states("select tenant_id,episode_id from malaria_record where tenant_id=?") + " x on x.tenant_id=r.tenant_id and x.episode_id=r.episode_id"
        + " left join (select record_id,bool_or(kind='TEST') as tested,bool_or(kind='TEST' and result_code='POSITIVE') as positive,bool_or(kind='TREATMENT') as treated,bool_or(kind='PREVENTION') as prevented,"
        + "bool_or(kind='FOLLOW_UP') as followed,(array_agg(result_code order by seq desc) filter (where kind='OUTCOME'))[1] as outcome from malaria_evidence where tenant_id=? group by record_id) v on v.record_id=r.record_id"
        + " left join (select record_id,bool_or(decision in ('RECURRENCE','NEW_ILLNESS')) as compared,bool_or(decision='FOLLOW_UP_DONE') as followed,(array_agg(decision order by seq desc) filter (where decision in ('DEATH_MALARIA','DEATH_OTHER')))[1] as death"
        + " from malaria_reconciliation where tenant_id=? group by record_id) q on q.record_id=r.record_id where r.tenant_id=?)";
    private static Object[] caseBinds(Principal p, Object... more) {
        UUID t = p.scope().tenantId();
        List<Object> b = new ArrayList<>(List.of(t, t, t, t)); b.addAll(Arrays.asList(more));
        return b.toArray();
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

    /** What {@link #slices} counts, in this order. Deaths are recorded outcomes; whether malaria caused one is a separate clinical review. */
    public static final List<String> SLICE_KEYS = List.of("CONFIRMED_CASES", "TESTED", "TESTED_POSITIVE", "TREATMENT_RECORDED", "DEATHS", "DEATHS_REVIEWED_MALARIA", "DEATHS_NOT_REVIEWED", "WITHOUT_OUTCOME", "FOLLOW_UP_OVERDUE");
    private static final String SLICE_COUNTS = "count(*) filter (where c.confirmed),count(*) filter (where c.confirmed and c.tested),count(*) filter (where c.confirmed and c.positive),count(*) filter (where c.confirmed and c.treated),"
        + "count(*) filter (where c.confirmed and c.outcome='DIED'),count(*) filter (where c.confirmed and c.outcome='DIED' and c.death='DEATH_MALARIA'),count(*) filter (where c.confirmed and c.outcome='DIED' and c.death is null),"
        + "count(*) filter (where c.confirmed and c.outcome is null),count(*) filter (where c.confirmed and c.outcome is null and not c.followed and c.started+?::int<current_date)";
    private static long[] counts(java.sql.ResultSet rs, int first) throws java.sql.SQLException { long[] n = new long[SLICE_KEYS.size()]; for (int i = 0; i < n.length; i++) n[i] = rs.getLong(first + i); return n; }

    /** Counts (in the order of SLICE_KEYS) of confirmed cases that started in one month and were first reported by one facility (null: none). */
    public record Slice(java.time.YearMonth month, UUID facility, long[] counts) {}
    /** undated: confirmed cases with no linked report, which cannot be placed in any period. Raw: never return these to a caller without disclosure control. */
    public record Slices(List<Slice> slices, long undated, Set<UUID> reporting) {}

    /**
     * Confirmed cases by the month their episode started and the facility of their first report, in one statement; every other figure is counted on those same cases, in that same month.
     * A case with no outcome and no follow-up is overdue {@code followUpDays} days after it started. In-process use only; the caller enforces its own authorisation.
     */
    @Transactional(readOnly = true)
    public Slices slices(Principal p, java.time.YearMonth from, java.time.YearMonth to, int followUpDays) {
        com.opeshealth.medisentria.DatabaseScope.bind(db, p.scope());
        List<Slice> out = new ArrayList<>();
        Set<UUID> reporting = new HashSet<>();
        long[] undated = new long[1];
        java.sql.Date lo = java.sql.Date.valueOf(from.atDay(1)), hi = java.sql.Date.valueOf(to.plusMonths(1).atDay(1));
        com.opeshealth.medisentria.foundation.WholeTable.read(db, () -> { db.query("select case when c.started>=? and c.started<? then to_char(c.started,'YYYY-MM') end,c.facility_id,count(*) filter (where c.confirmed and c.started is null)," + SLICE_COUNTS + " from " + CASES + " c group by 1,2", rs -> {
            UUID facility = rs.getObject(2, UUID.class);
            if (facility != null) reporting.add(facility);
            undated[0] += rs.getLong(3);
            long[] n = counts(rs, 4);
            if (rs.getString(1) != null && n[0] > 0) out.add(new Slice(java.time.YearMonth.parse(rs.getString(1)), facility, n));
        }, sliceBinds(p, lo, hi, followUpDays)); return null; });
        return new Slices(out, undated[0], reporting);
    }
    /** The same counts (in the order of SLICE_KEYS) for one facility and any stretch of days, the last day included. counts is null when the facility never sent a malaria record. In-process use only, as {@link #slices}. */
    public record FacilityCounts(long[] counts, Instant newestRecord) {}
    @Transactional(readOnly = true)
    public FacilityCounts facilityCounts(Principal p, UUID facility, java.time.LocalDate first, java.time.LocalDate last, int followUpDays) {
        com.opeshealth.medisentria.DatabaseScope.bind(db, p.scope());
        return com.opeshealth.medisentria.foundation.WholeTable.read(db, () -> {
            // Counted per "in the period or not", so that a facility with cases in other periods has a true zero here and one without any record has nothing.
            return db.query("select (c.started between ? and ?) is true,max((select greatest(max(v.recorded_at),max(r.created_at)) from malaria_record r left join malaria_evidence v on v.tenant_id=r.tenant_id and v.record_id=r.record_id where r.tenant_id=c.tenant_id and r.record_id=c.record_id)),"
                + SLICE_COUNTS + " from " + CASES + " c where c.facility_id=? group by 1", rs -> {
                    long[] n = null; Instant newest = null;
                    while (rs.next()) {
                        if (n == null) n = new long[SLICE_KEYS.size()];
                        if (rs.getBoolean(1)) n = counts(rs, 3);
                        java.sql.Timestamp at = rs.getTimestamp(2);
                        if (at != null && (newest == null || at.toInstant().isAfter(newest))) newest = at.toInstant();
                    }
                    return new FacilityCounts(n, newest);
                }, facilityBinds(p, facility, first, last, followUpDays));
        });
    }
    private static Object[] facilityBinds(Principal p, UUID facility, java.time.LocalDate first, java.time.LocalDate last, int days) {
        List<Object> b = new ArrayList<>(List.of(java.sql.Date.valueOf(first), java.sql.Date.valueOf(last), days)); b.addAll(Arrays.asList(caseBinds(p, facility)));
        return b.toArray();
    }
    private static Object[] sliceBinds(Principal p, java.sql.Date lo, java.sql.Date hi, int days, Object... more) {
        List<Object> b = new ArrayList<>(List.of(lo, hi, days)); b.addAll(Arrays.asList(caseBinds(p, more)));
        return b.toArray();
    }

    /** Age groups used for malaria reporting; the names match the bands of the population register. */
    public static final List<String> AGE_GROUPS = List.of("0-4", "5-14", "15+"), SEXES = List.of("female", "male", "other");
    public static final String NOT_RECORDED = "NOT_RECORDED";
    /** The same counts by age group and by sex. */
    public record PeopleSlices(Map<String, long[]> byAge, Map<String, long[]> bySex) {}

    /**
     * The same cases by age at the start of the illness and by sex, taken from the patient register for these facilities (null: everywhere). A person the register does not know, knows as two different
     * people, or records inconsistently is NOT_RECORDED: nothing is guessed. Only for a caller that has checked the organisation allows this use of the register.
     */
    @Transactional(readOnly = true)
    public PeopleSlices peopleSlices(Principal p, java.time.YearMonth from, java.time.YearMonth to, int followUpDays, Set<UUID> facilities) {
        com.opeshealth.medisentria.DatabaseScope.bind(db, p.scope());
        UUID t = p.scope().tenantId();
        UUID[] in = facilities == null ? null : facilities.toArray(UUID[]::new);
        Map<String, long[]> age = new HashMap<>(), sex = new HashMap<>();
        String cases = "(select c.*,coalesce(case when g.birth_date>c.started then null when age(c.started,g.birth_date)<interval '5 years' then '0-4' when age(c.started,g.birth_date)<interval '15 years' then '5-14' when g.birth_date is not null then '15+' end,'NOT_RECORDED') as age_group,"
            + "coalesce(g.sex,'NOT_RECORDED') as sex from " + CASES + " c left join " + com.opeshealth.medisentria.patients.PatientIdentityService.demographics("select patient_link from disease_episode e join malaria_record r on r.tenant_id=e.tenant_id and r.episode_id=e.episode_id where r.tenant_id=?")
            + " g on g.reference=c.patient_link where c.started>=? and c.started<? and (?::uuid[] is null or c.facility_id=any(?::uuid[])))";
        java.sql.Date lo = java.sql.Date.valueOf(from.atDay(1)), hi = java.sql.Date.valueOf(to.plusMonths(1).atDay(1));
        List<Object> binds = new ArrayList<>(List.of(followUpDays)); binds.addAll(Arrays.asList(caseBinds(p, t, t, lo, hi, in, in)));
        com.opeshealth.medisentria.foundation.WholeTable.read(db, () -> { db.query("select c.age_group,c.sex," + SLICE_COUNTS + " from " + cases + " c group by grouping sets ((c.age_group),(c.sex))", rs -> {
            if (rs.getString(1) != null) age.put(rs.getString(1), counts(rs, 3)); else sex.put(rs.getString(2), counts(rs, 3));
        }, binds.toArray()); return null; });
        return new PeopleSlices(age, sex);
    }

    /** When malaria data last arrived (null: never), and the approved definitions the cases rest on. */
    @Transactional(readOnly = true)
    public Instant watermark(Principal p) {
        com.opeshealth.medisentria.DatabaseScope.bind(db, p.scope());
        java.sql.Timestamp at = db.queryForObject("select greatest((select max(recorded_at) from malaria_evidence where tenant_id=?),(select max(created_at) from malaria_record where tenant_id=?))", java.sql.Timestamp.class, p.scope().tenantId(), p.scope().tenantId());
        return at == null ? null : at.toInstant();
    }
    @Transactional(readOnly = true)
    public List<SurveillanceService.PolicyView> approvedDefinitions(Principal p) {
        return db.queryForList("select d.policy_id from malaria_definition d where d.tenant_id=? and " + DEF_STATE + "='APPROVED' order by d.created_at", UUID.class, p.scope().tenantId()).stream().map(id -> surveillance.policyFor(p, id)).toList();
    }

    /** The slices as the dated counts the national dashboard adds up. */
    @Transactional(readOnly = true)
    public Monthly monthly(Principal p, java.time.YearMonth from, java.time.YearMonth to) {
        Slices s = slices(p, from, to, 0);
        List<PeriodCount> out = new ArrayList<>();
        Map<String, String> keys = Map.of("CONFIRMED_CASES", "MALARIA_CONFIRMED_CASES", "TESTED", "MALARIA_TESTED", "TESTED_POSITIVE", "MALARIA_TESTED_POSITIVE", "DEATHS", "MALARIA_DEATHS");
        for (Slice x : s.slices()) keys.forEach((k, name) -> { long n = x.counts()[SLICE_KEYS.indexOf(k)]; if (n > 0) out.add(new PeriodCount(name, x.month(), x.facility(), n)); });
        return new Monthly(out, s.reporting());
    }
}

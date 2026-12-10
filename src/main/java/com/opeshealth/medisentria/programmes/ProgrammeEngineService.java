package com.opeshealth.medisentria.programmes;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import com.opeshealth.medisentria.programmes.ProgrammeCatalogue.Spec;
import com.opeshealth.medisentria.programmes.ProgrammeRules.IndicatorFigure;
import com.opeshealth.medisentria.reporting.Disclosure;
import com.opeshealth.medisentria.surveillance.EpisodeService;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.*;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Shared governed programme engine (MS-15 HIV/AIDS, MS-16 tuberculosis, and later programmes). One engine, configured per programme by an approved DEFINITION VERSION: typed code lists
 * for milestones and outcomes, and indicators (explicit numerator, denominator, exclusions). A definition points at an ACTIVE programme pack (MS-35) or an APPROVED case policy and is
 * proposed by one person and decided once by a different person with step-up. Nothing clinical is hard-coded and nothing is decided automatically: there is no dose, regimen, diagnosis or
 * triage logic, every milestone is a person recording a coded event with an evidence reference, and loss to follow-up and transfer are explicit events recorded by a person.
 * Invariants: strict segmentation (each programme has its own purpose and roles; no integration with dashboards, notifications or SMS); a clinician sees only enrolments assigned to them;
 * an enrolment keeps the definition version it was made under; outcomes never overwrite (a correction is a new event with a reason, reviewed again by someone other than its author);
 * a transfer changes nothing until the named receiver acknowledges and the acknowledgement creates the receiving enrolment, so nobody is counted twice; reports are aggregate only with
 * small-count suppression and a missing denominator is never shown as zero. Gaps: access scope is the tenant (facility scoping needs the CORE-03 facility grants), facility references are
 * opaque and not checked against the registry, workspace pagination loads the programme in memory, and report export is not wired to the export engine.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class ProgrammeEngineService {
    static final Set<String> KINDS = Set.of(ProgrammeRules.KIND_MILESTONE, ProgrammeRules.KIND_OUTCOME, ProgrammeRules.KIND_LOST);
    static final Pattern CODE = Pattern.compile("[A-Z][A-Z0-9_]{1,59}");
    static final Pattern KEY = Pattern.compile("[a-z][a-z0-9_]{1,59}");
    static final int PAGE = 50;
    static final int MAX_CODES = 100, MAX_INDICATORS = 30;

    public record CodeView(String listKind, String code, String labelEn, String labelFr, boolean requiresEvidence) {}
    public record IndicatorDef(String key, String labelEn, String labelFr, String numerator, String denominator, String exclusions) {}
    public record DefineCommand(UUID definitionId, String versionLabel, String nameEn, String nameFr, String sourceKind, UUID sourceId, boolean requiresEpisode, List<CodeView> codes, List<IndicatorDef> indicators) {}
    public record DefinitionView(UUID definitionId, String programmeRef, String versionLabel, String nameEn, String nameFr, String sourceKind, UUID sourceId, String sourceLabel, boolean sourceActive,
                                 String state, boolean requiresEpisode, boolean synthetic, String proposedBy, String approvalRef, String decidedBy, List<CodeView> codes, List<IndicatorDef> indicators) {}

    public record EnrolCommand(UUID enrolmentId, String patientLink, UUID episodeId, String facilityRef, LocalDate enrolledOn, String sourceEvidence) {}
    public record EventCommand(UUID eventId, String kind, String code, String evidenceRef, LocalDate occurredOn, String reasonCode) {}
    public record FollowUpCommand(UUID followUpId, String assignedTo, LocalDate dueOn, String reasonCode) {}
    public record TransferCommand(UUID transferId, String toActor, String toFacilityRef, String reasonCode) {}
    public record ReconcileCommand(UUID reconciliationId, UUID eventId, String decision, String reasonCode) {}

    public record EventView(UUID eventId, String kind, String code, String evidenceRef, LocalDate occurredOn, String reasonCode, String actor, Instant at, String review) {}
    public record FollowUpView(UUID followUpId, String assignedTo, LocalDate dueOn, String reasonCode, boolean done, boolean overdue, String outcomeRef) {}
    public record TransferView(UUID transferId, String toActor, String toFacilityRef, String reasonCode, String requestedBy, boolean acknowledged, UUID newEnrolmentId) {}
    public record EnrolmentView(UUID enrolmentId, String programmeRef, String patientLink, UUID episodeId, UUID definitionId, String policyVersion, String facilityRef, LocalDate enrolledOn, String sourceEvidence,
                                UUID transferredFrom, String status, String assignedTo, String latestOutcome, boolean outcomeAwaitingReview, List<String> milestones, List<EventView> events,
                                List<FollowUpView> followUps, List<TransferView> transfers, String createdBy) {}
    public record Row(UUID enrolmentId, String patientLink, String status, String assignedTo, String facilityRef, LocalDate enrolledOn, String latestOutcome, int overdueFollowUps, boolean outcomeAwaitingReview) {}
    public record Exceptions(long overdueFollowUps, long pendingTransfers, long outcomesAwaitingReview, long lostToFollowUp) {}
    public record Workspace(List<Row> rows, String nextCursor, String freshness, Instant asOf, Exceptions exceptions, String definitionVersion) {}
    public record Eligible(UUID episodeId, String conditionCode, String patientLink) {}
    public record Report(String programmeRef, String definitionVersion, String nameEn, String nameFr, LocalDate from, LocalDate to, Instant asOf, String freshness, int threshold, Disclosure.Figure enrolled,
                         List<IndicatorFigure> indicators, List<Disclosure.Figure> followUp, List<String> flags) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    private final EpisodeService episodes;
    public ProgrammeEngineService(JdbcTemplate db, Gate gate, AuditService audit, EpisodeService episodes) { this.db = db; this.gate = gate; this.audit = audit; this.episodes = episodes; }

    private static Spec spec(String slug) {
        Spec s = ProgrammeCatalogue.ALL.get(slug);
        if (s == null) throw new FoundationExceptions.Missing();
        return s;
    }
    private static LocalDate today() { return LocalDate.now(ZoneOffset.UTC); }
    private static LocalDate day(java.sql.Date d) { return d == null ? null : d.toLocalDate(); }
    private static java.sql.Date sql(LocalDate d) { return java.sql.Date.valueOf(d); }

    // ------------------------------------------------------------------ definitions
    private record Source(String programmeRef, String codeSystem, String codeVersion, String diseaseCode, String label, boolean active) {}

    private Source source(UUID t, String kind, UUID id) {
        if (kind.equals("PACK")) {
            var rows = db.query("select k.programme_ref,k.version_label,c.code_system,c.code_version,c.disease_code,(select e.state from pk_pack_event e where e.tenant_id=k.tenant_id and e.pack_id=k.pack_id order by e.seq desc limit 1)"
                + " from pk_pack k join case_policy c on c.tenant_id=k.tenant_id and c.policy_id=k.case_policy_id where k.tenant_id=? and k.pack_id=?",
                (rs, i) -> new Source(rs.getString(1), rs.getString(3), rs.getString(4), rs.getString(5), "pack:" + rs.getString(2), "ACTIVE".equals(rs.getString(6))), t, id);
            if (rows.isEmpty()) throw new FoundationExceptions.Missing();
            return rows.getFirst();
        }
        var rows = db.query("select c.code_system,c.code_version,c.disease_code,(select e.state from case_policy_event e where e.tenant_id=c.tenant_id and e.policy_id=c.policy_id order by e.seq desc limit 1) from case_policy c where c.tenant_id=? and c.policy_id=?",
            (rs, i) -> new Source(null, rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(1) + " " + rs.getString(2), "APPROVED".equals(rs.getString(4))), t, id);
        if (rows.isEmpty()) throw new FoundationExceptions.Missing();
        return rows.getFirst();
    }

    private DefinitionView definition(UUID t, String slug, UUID id) {
        var heads = db.query("select d.definition_id,d.programme_ref,d.version_label,d.name_en,d.name_fr,d.source_kind,d.pack_id,d.policy_id,d.requires_episode,d.synthetic,d.proposed_by,"
            + "coalesce((select e.state from pe_definition_event e where e.tenant_id=d.tenant_id and e.definition_id=d.definition_id order by e.seq desc limit 1),'PROPOSED') as st,"
            + "(select e.approval_ref from pe_definition_event e where e.tenant_id=d.tenant_id and e.definition_id=d.definition_id order by e.seq desc limit 1) as ap,"
            + "(select e.actor from pe_definition_event e where e.tenant_id=d.tenant_id and e.definition_id=d.definition_id order by e.seq desc limit 1) as who"
            + " from pe_definition d where d.tenant_id=? and d.definition_id=? and d.programme_ref=?", (rs, i) -> {
                UUID pack = rs.getObject(7, UUID.class), policy = rs.getObject(8, UUID.class);
                return new Object[] { rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), pack != null ? pack : policy, rs.getBoolean(9), rs.getBoolean(10),
                    rs.getString(11), rs.getString("st"), rs.getString("ap"), rs.getString("who") };
            }, t, id, slug);
        if (heads.isEmpty()) throw new FoundationExceptions.Missing();
        Object[] h = heads.getFirst();
        Source src = source(t, (String) h[5], (UUID) h[6]);
        List<CodeView> codes = db.query("select list_kind,code,label_en,label_fr,requires_evidence from pe_code where tenant_id=? and definition_id=? order by list_kind,ordinal,code",
            (rs, i) -> new CodeView(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getBoolean(5)), t, id);
        List<IndicatorDef> inds = db.query("select indicator_key,label_en,label_fr,numerator,denominator,exclusions from pe_indicator where tenant_id=? and definition_id=? order by ordinal,indicator_key",
            (rs, i) -> new IndicatorDef(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6)), t, id);
        return new DefinitionView((UUID) h[0], (String) h[1], (String) h[2], (String) h[3], (String) h[4], (String) h[5], (UUID) h[6], src.label(), src.active(), (String) h[10], (boolean) h[7], (boolean) h[8],
            (String) h[9], (String) h[11], (String) h[12], codes, inds);
    }

    /** The approved definition currently in force for new enrolments: the most recently approved version. Null when none is approved. */
    private UUID activeDefinitionId(UUID t, String slug) {
        var rows = db.queryForList("select d.definition_id from pe_definition d join pe_definition_event e on e.tenant_id=d.tenant_id and e.definition_id=d.definition_id"
            + " where d.tenant_id=? and d.programme_ref=? and e.state='APPROVED' order by e.seq desc limit 1", UUID.class, t, slug);
        return rows.isEmpty() ? null : rows.getFirst();
    }

    private boolean productionTenant(UUID t) {
        var rows = db.queryForList("select deployment_mode from pk_tenant_setting where tenant_id=? order by seq desc limit 1", String.class, t);
        return !rows.isEmpty() && rows.getFirst().equals("PRODUCTION");
    }

    private static boolean sameDefinition(DefinitionView v, DefineCommand c) {
        Set<String> a = new HashSet<>(), b = new HashSet<>();
        v.codes().forEach(x -> a.add(x.listKind() + "|" + x.code() + "|" + x.labelEn() + "|" + x.labelFr() + "|" + x.requiresEvidence()));
        c.codes().forEach(x -> b.add(x.listKind() + "|" + x.code() + "|" + x.labelEn().trim() + "|" + x.labelFr().trim() + "|" + x.requiresEvidence()));
        Set<String> ia = new HashSet<>(), ib = new HashSet<>();
        v.indicators().forEach(x -> ia.add(x.key() + "|" + x.labelEn() + "|" + x.labelFr() + "|" + ProgrammeRules.terms(x.numerator()) + "|" + ProgrammeRules.terms(x.denominator()) + "|" + ProgrammeRules.terms(x.exclusions())));
        c.indicators().forEach(x -> ib.add(x.key() + "|" + x.labelEn().trim() + "|" + x.labelFr().trim() + "|" + ProgrammeRules.terms(x.numerator()) + "|" + ProgrammeRules.terms(x.denominator()) + "|" + ProgrammeRules.terms(x.exclusions())));
        return v.versionLabel().equals(c.versionLabel()) && v.nameEn().equals(c.nameEn().trim()) && v.nameFr().equals(c.nameFr().trim()) && v.sourceKind().equals(c.sourceKind()) && v.sourceId().equals(c.sourceId())
            && v.requiresEpisode() == c.requiresEpisode() && a.equals(b) && ia.equals(ib);
    }

    @Transactional
    public DefinitionView proposeDefinition(Principal p, String slug, DefineCommand c) {
        Spec s = spec(slug);
        gate.require(p, "PROGRAMME_DEFINE", s.define);
        Check.required(c, "command"); Check.required(c.definitionId(), "definitionId"); Check.match(c.versionLabel(), Check.CODE, "versionLabel");
        Check.text(c.nameEn(), 120, "nameEn"); Check.text(c.nameFr(), 120, "nameFr"); Check.in(c.sourceKind(), Set.of("PACK", "POLICY"), "sourceKind"); Check.required(c.sourceId(), "sourceId");
        Check.required(c.codes(), "codes"); Check.required(c.indicators(), "indicators");
        if (c.codes().isEmpty() || c.codes().size() > MAX_CODES || c.indicators().size() > MAX_INDICATORS) throw new IllegalArgumentException("Invalid definition");
        Set<String> milestones = new HashSet<>(), outcomes = new HashSet<>(), seen = new HashSet<>();
        for (CodeView x : c.codes()) {
            Check.required(x, "code"); Check.in(x.listKind(), Set.of("MILESTONE", "OUTCOME"), "listKind"); Check.match(x.code(), CODE, "code"); Check.text(x.labelEn(), 160, "labelEn"); Check.text(x.labelFr(), 160, "labelFr");
            if (!seen.add(x.listKind() + "|" + x.code())) throw new IllegalArgumentException("Duplicate code");
            (x.listKind().equals("MILESTONE") ? milestones : outcomes).add(x.code());
        }
        if (milestones.isEmpty()) throw new IllegalArgumentException("Invalid definition");
        Set<String> keys = new HashSet<>();
        for (IndicatorDef x : c.indicators()) {
            Check.required(x, "indicator"); Check.match(x.key(), KEY, "key"); Check.text(x.labelEn(), 200, "labelEn"); Check.text(x.labelFr(), 200, "labelFr");
            if (!keys.add(x.key())) throw new IllegalArgumentException("Duplicate indicator");
            Check.text(x.numerator(), 400, "numerator"); Check.text(x.denominator(), 400, "denominator");
            if (x.exclusions() != null && x.exclusions().length() > 400) throw new IllegalArgumentException("Invalid exclusions");
            for (String term : ProgrammeRules.terms(x.numerator())) if (!ProgrammeRules.validTerm(term, milestones, outcomes)) throw new IllegalArgumentException("Invalid term");
            for (String term : ProgrammeRules.terms(x.denominator())) if (!ProgrammeRules.validTerm(term, milestones, outcomes)) throw new IllegalArgumentException("Invalid term");
            for (String term : ProgrammeRules.terms(x.exclusions())) if (!ProgrammeRules.validTerm(term, milestones, outcomes)) throw new IllegalArgumentException("Invalid term");
            if (ProgrammeRules.terms(x.numerator()).isEmpty() || ProgrammeRules.terms(x.denominator()).isEmpty()) throw new IllegalArgumentException("Invalid term");
        }
        UUID t = p.scope().tenantId();
        var existing = db.queryForList("select programme_ref from pe_definition where tenant_id=? and definition_id=?", String.class, t, c.definitionId());
        if (!existing.isEmpty()) {
            if (existing.getFirst().equals(slug) && sameDefinition(definition(t, slug, c.definitionId()), c)) return definition(t, slug, c.definitionId());
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        if (!db.queryForList("select 1 from pe_definition where tenant_id=? and programme_ref=? and version_label=?", Integer.class, t, slug, c.versionLabel()).isEmpty()) throw new FoundationExceptions.Conflict("PROGRAMME_VERSION_EXISTS");
        Source src = source(t, c.sourceKind(), c.sourceId());
        if (c.sourceKind().equals("PACK") && !slug.equals(src.programmeRef())) throw gate.reject(p, "PROGRAMME_DEFINE", "pe_definition", c.definitionId().toString(), s.purpose, "SOURCE_OTHER_PROGRAMME");
        if (!src.active()) throw gate.reject(p, "PROGRAMME_DEFINE", "pe_definition", c.definitionId().toString(), s.purpose, "SOURCE_NOT_ACTIVE");
        if (db.queryForList("select 1 from pe_programme where tenant_id=? and programme_ref=?", Integer.class, t, slug).isEmpty()) db.update("insert into pe_programme(tenant_id,programme_ref,created_by) values (?,?,?)", t, slug, p.actor());
        db.update("insert into pe_definition(tenant_id,definition_id,programme_ref,version_label,name_en,name_fr,source_kind,pack_id,policy_id,requires_episode,synthetic,proposed_by) values (?,?,?,?,?,?,?,?,?,?,true,?)",
            t, c.definitionId(), slug, c.versionLabel(), c.nameEn().trim(), c.nameFr().trim(), c.sourceKind(), c.sourceKind().equals("PACK") ? c.sourceId() : null, c.sourceKind().equals("POLICY") ? c.sourceId() : null, c.requiresEpisode(), p.actor());
        int n = 0;
        for (CodeView x : c.codes()) db.update("insert into pe_code(tenant_id,definition_id,list_kind,code,label_en,label_fr,requires_evidence,ordinal) values (?,?,?,?,?,?,?,?)",
            t, c.definitionId(), x.listKind(), x.code(), x.labelEn().trim(), x.labelFr().trim(), x.requiresEvidence(), n++);
        n = 0;
        for (IndicatorDef x : c.indicators()) db.update("insert into pe_indicator(tenant_id,definition_id,indicator_key,label_en,label_fr,numerator,denominator,exclusions,ordinal) values (?,?,?,?,?,?,?,?,?)",
            t, c.definitionId(), x.key(), x.labelEn().trim(), x.labelFr().trim(), String.join(",", ProgrammeRules.terms(x.numerator())), String.join(",", ProgrammeRules.terms(x.denominator())), String.join(",", ProgrammeRules.terms(x.exclusions())), n++);
        audit.record(p, "PROGRAMME_DEFINE", "pe_definition", c.definitionId().toString(), s.purpose, "PROPOSED");
        return definition(t, slug, c.definitionId());
    }

    @Transactional
    public DefinitionView decideDefinition(Principal p, String slug, UUID definitionId, String decision, String approvalRef) {
        Spec s = spec(slug);
        Check.required(definitionId, "definitionId"); Check.in(decision, Set.of("APPROVE", "REJECT"), "decision"); Check.match(approvalRef, Check.REF, "approvalRef");
        gate.require(p, "PROGRAMME_DEFINITION_DECIDE", s.decide);
        UUID t = p.scope().tenantId();
        DefinitionView v = definition(t, slug, definitionId);
        String target = decision.equals("APPROVE") ? "APPROVED" : "REJECTED";
        if (v.state().equals(target)) return v;
        if (!v.state().equals("PROPOSED")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + v.state());
        if (v.proposedBy().equals(p.actor())) throw gate.reject(p, "PROGRAMME_DEFINITION_DECIDE", "pe_definition", definitionId.toString(), s.purpose, "SELF_APPROVAL");
        if (target.equals("APPROVED")) {
            if (v.synthetic() && productionTenant(t)) throw gate.reject(p, "PROGRAMME_DEFINITION_DECIDE", "pe_definition", definitionId.toString(), s.purpose, "SYNTHETIC_NOT_FOR_PRODUCTION");
            if (!v.sourceActive()) throw gate.reject(p, "PROGRAMME_DEFINITION_DECIDE", "pe_definition", definitionId.toString(), s.purpose, "SOURCE_NOT_ACTIVE");
        }
        db.update("insert into pe_definition_event(tenant_id,definition_id,state,approval_ref,actor) values (?,?,?,?,?)", t, definitionId, target, approvalRef, p.actor());
        audit.record(p, "PROGRAMME_DEFINITION_DECIDE", "pe_definition", definitionId.toString(), s.purpose, target);
        return definition(t, slug, definitionId);
    }

    @Transactional
    public List<DefinitionView> definitions(Principal p, String slug) {
        Spec s = spec(slug);
        gate.require(p, "PROGRAMME_DEFINITION_LIST", s.definitionsRead);
        UUID t = p.scope().tenantId();
        return db.queryForList("select definition_id from pe_definition where tenant_id=? and programme_ref=? order by created_at desc limit 50", UUID.class, t, slug).stream().map(id -> definition(t, slug, id)).toList();
    }

    /** The definition in force: what a clinician sees when recording (the code lists and their labels). */
    @Transactional
    public DefinitionView activeDefinition(Principal p, String slug) {
        Spec s = spec(slug);
        gate.require(p, "PROGRAMME_DEFINITION_LIST", s.definitionsRead);
        UUID t = p.scope().tenantId();
        UUID id = activeDefinitionId(t, slug);
        if (id == null) throw new FoundationExceptions.Missing();
        return definition(t, slug, id);
    }

    // ------------------------------------------------------------------ loading
    private static final class Rec {
        long seq; UUID id; String patientLink, policyVersion, facilityRef, sourceEvidence, createdBy, assignedTo; UUID episodeId, definitionId, transferredFrom; LocalDate enrolledOn; Instant createdAt, lastAt;
        final List<EventView> events = new ArrayList<>(); final List<FollowUpView> followUps = new ArrayList<>(); final List<TransferView> transfers = new ArrayList<>();
        List<ProgrammeRules.Ev> evs() { return events.stream().map(e -> new ProgrammeRules.Ev(e.kind(), e.code(), e.review())).toList(); }
        String status() {
            boolean acked = transfers.stream().anyMatch(TransferView::acknowledged), pending = transfers.stream().anyMatch(x -> !x.acknowledged());
            return ProgrammeRules.status(evs(), acked, pending);
        }
        boolean overdue() { return followUps.stream().anyMatch(FollowUpView::overdue); }
        UUID latestOutcomeEventId() { UUID id = null; for (EventView e : events) if (e.kind().equals(ProgrammeRules.KIND_OUTCOME)) id = e.eventId(); return id; }
        void touch(Instant at) { if (at != null && (lastAt == null || at.isAfter(lastAt))) lastAt = at; }
    }

    /** Loads enrolments of a programme with their events, follow-ups, transfers and current assignee, in a fixed number of queries. Optional filters: one enrolment, or one person. */
    private List<Rec> load(UUID t, String slug, UUID enrolmentId, String patientLink) {
        LocalDate today = today();
        StringBuilder where = new StringBuilder(" where e.tenant_id=? and e.programme_ref=?");
        List<Object> args = new ArrayList<>(List.of(t, slug));
        if (enrolmentId != null) { where.append(" and e.enrolment_id=?"); args.add(enrolmentId); }
        if (patientLink != null) { where.append(" and e.patient_link=?"); args.add(patientLink); }
        Map<UUID, Rec> byId = new LinkedHashMap<>();
        db.query("select e.seq,e.enrolment_id,e.patient_link,e.episode_id,e.definition_id,e.policy_version,e.facility_ref,e.enrolled_on,e.source_evidence,e.transferred_from_enrolment_id,e.created_by,e.created_at from pe_enrolment e" + where + " order by e.seq", rs -> {
            Rec r = new Rec();
            r.seq = rs.getLong(1); r.id = rs.getObject(2, UUID.class); r.patientLink = rs.getString(3); r.episodeId = rs.getObject(4, UUID.class); r.definitionId = rs.getObject(5, UUID.class); r.policyVersion = rs.getString(6);
            r.facilityRef = rs.getString(7); r.enrolledOn = day(rs.getDate(8)); r.sourceEvidence = rs.getString(9); r.transferredFrom = rs.getObject(10, UUID.class); r.createdBy = rs.getString(11); r.createdAt = rs.getTimestamp(12).toInstant();
            r.touch(r.createdAt);
            byId.put(r.id, r);
        }, args.toArray());
        if (byId.isEmpty()) return List.of();
        String join = " join pe_enrolment e on e.tenant_id=%s.tenant_id and e.enrolment_id=%s.enrolment_id";
        db.query("select v.enrolment_id,v.event_id,v.kind,v.code,v.evidence_ref,v.occurred_on,v.reason_code,v.actor,v.created_at,(select r.decision from pe_reconciliation r where r.tenant_id=v.tenant_id and r.event_id=v.event_id) from pe_event v"
            + join.formatted("v", "v") + where + " order by v.seq", rs -> {
                Rec r = byId.get(rs.getObject(1, UUID.class));
                if (r == null) return;
                Instant at = rs.getTimestamp(9).toInstant();
                r.events.add(new EventView(rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getString(5), day(rs.getDate(6)), rs.getString(7), rs.getString(8), at, rs.getString(10)));
                r.touch(at);
            }, args.toArray());
        db.query("select a.enrolment_id,a.clinician from pe_assignment a" + join.formatted("a", "a") + where + " order by a.seq", rs -> {
            Rec r = byId.get(rs.getObject(1, UUID.class));
            if (r != null) r.assignedTo = rs.getString(2);
        }, args.toArray());
        db.query("select f.enrolment_id,f.followup_id,f.assigned_to,f.due_on,f.reason_code,d.outcome_ref from pe_followup f left join pe_followup_done d on d.tenant_id=f.tenant_id and d.followup_id=f.followup_id"
            + join.formatted("f", "f") + where + " order by f.created_at,f.followup_id", rs -> {
                Rec r = byId.get(rs.getObject(1, UUID.class));
                if (r == null) return;
                LocalDate due = day(rs.getDate(4)); String outcome = rs.getString(6); boolean done = outcome != null;
                r.followUps.add(new FollowUpView(rs.getObject(2, UUID.class), rs.getString(3), due, rs.getString(5), done, !done && due.isBefore(today), outcome));
            }, args.toArray());
        db.query("select x.enrolment_id,x.transfer_id,x.to_actor,x.to_facility_ref,x.reason_code,x.actor,a.new_enrolment_id from pe_transfer x left join pe_transfer_ack a on a.tenant_id=x.tenant_id and a.transfer_id=x.transfer_id"
            + join.formatted("x", "x") + where + " order by x.created_at,x.transfer_id", rs -> {
                Rec r = byId.get(rs.getObject(1, UUID.class));
                if (r == null) return;
                UUID next = rs.getObject(7, UUID.class);
                r.transfers.add(new TransferView(rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), next != null, next));
            }, args.toArray());
        return new ArrayList<>(byId.values());
    }

    private Rec one(UUID t, String slug, UUID id) {
        var rows = load(t, slug, id, null);
        if (rows.isEmpty()) throw new FoundationExceptions.Missing();
        return rows.getFirst();
    }

    private EnrolmentView view(Rec r) {
        List<ProgrammeRules.Ev> evs = r.evs();
        Set<String> milestones = new TreeSet<>();
        for (EventView e : r.events) if (e.kind().equals(ProgrammeRules.KIND_MILESTONE)) milestones.add(e.code());
        return new EnrolmentView(r.id, null, r.patientLink, r.episodeId, r.definitionId, r.policyVersion, r.facilityRef, r.enrolledOn, r.sourceEvidence, r.transferredFrom, r.status(), r.assignedTo,
            ProgrammeRules.effectiveOutcome(evs), ProgrammeRules.outcomeAwaitingReview(evs), List.copyOf(milestones), List.copyOf(r.events), List.copyOf(r.followUps), List.copyOf(r.transfers), r.createdBy);
    }

    private EnrolmentView view(UUID t, String slug, UUID id) {
        EnrolmentView v = view(one(t, slug, id));
        return new EnrolmentView(v.enrolmentId(), slug, v.patientLink(), v.episodeId(), v.definitionId(), v.policyVersion(), v.facilityRef(), v.enrolledOn(), v.sourceEvidence(), v.transferredFrom(), v.status(), v.assignedTo(),
            v.latestOutcome(), v.outcomeAwaitingReview(), v.milestones(), v.events(), v.followUps(), v.transfers(), v.createdBy());
    }

    /** An officer sees every enrolment of the programme in the tenant; a clinician only those assigned to them. A refused direct reference is an audited denial. */
    private void visible(Principal p, Spec s, String action, Rec r) {
        if (gate.can(p, s.assign) || p.actor().equals(r.assignedTo)) return;
        if (r.transfers.stream().anyMatch(x -> !x.acknowledged() && x.toActor().equals(p.actor()))) return; // the named receiver needs the context to acknowledge
        throw gate.deny(p, action, "pe_enrolment", "NOT_ASSIGNED", s.purpose);
    }

    private boolean holdsGrant(UUID t, String subject, Set<String> roles, String purpose) {
        List<Object> args = new ArrayList<>();
        args.add(t); args.add(subject); args.addAll(roles); args.add(purpose);
        Long n = db.queryForObject("select count(*) from access_grant g where g.tenant_id=? and g.subject=? and g.resource_scope='tenant' and g.role in (" + Check.placeholders(roles.size()) + ") and g.purpose=?"
            + " and g.valid_from<=clock_timestamp() and g.valid_to>clock_timestamp()"
            + " and exists(select 1 from access_grant_event e where e.tenant_id=g.tenant_id and e.grant_id=g.grant_id and e.state='APPROVED')"
            + " and not exists(select 1 from access_grant_event e where e.tenant_id=g.tenant_id and e.grant_id=g.grant_id and e.state in ('REVOKED','REJECTED'))", Long.class, args.toArray());
        return n != null && n > 0;
    }

    private static boolean notFuture(LocalDate d) { return !d.isAfter(today()); }

    // ------------------------------------------------------------------ enrolment
    @Transactional
    public EnrolmentView enrol(Principal p, String slug, EnrolCommand c) {
        Spec s = spec(slug);
        gate.require(p, "PROGRAMME_ENROL", s.enrol);
        Check.required(c, "command"); Check.required(c.enrolmentId(), "enrolmentId"); Check.match(c.facilityRef(), Check.REF, "facilityRef"); Check.required(c.enrolledOn(), "enrolledOn"); Check.match(c.sourceEvidence(), Check.REF, "sourceEvidence");
        if (c.patientLink() != null) Check.match(c.patientLink(), Check.OPAQUE, "patientLink");
        UUID t = p.scope().tenantId();
        var prior = load(t, slug, c.enrolmentId(), null);
        if (!prior.isEmpty()) {
            Rec r = prior.getFirst();
            boolean same = r.transferredFrom == null && Objects.equals(r.episodeId, c.episodeId()) && r.facilityRef.equals(c.facilityRef()) && r.enrolledOn.equals(c.enrolledOn()) && r.sourceEvidence.equals(c.sourceEvidence())
                && (c.patientLink() == null || r.patientLink.equals(c.patientLink()));
            if (same) return view(t, slug, c.enrolmentId());
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        if (!db.queryForList("select 1 from pe_enrolment where tenant_id=? and enrolment_id=?", Integer.class, t, c.enrolmentId()).isEmpty()) throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        UUID defId = activeDefinitionId(t, slug);
        if (defId == null) throw gate.reject(p, "PROGRAMME_ENROL", "pe_enrolment", c.enrolmentId().toString(), s.purpose, "NO_APPROVED_DEFINITION");
        DefinitionView d = definition(t, slug, defId);
        if (!d.sourceActive()) throw gate.reject(p, "PROGRAMME_ENROL", "pe_enrolment", c.enrolmentId().toString(), s.purpose, "SOURCE_NOT_ACTIVE");
        if (!notFuture(c.enrolledOn())) throw gate.reject(p, "PROGRAMME_ENROL", "pe_enrolment", c.enrolmentId().toString(), s.purpose, "FUTURE_DATE");
        String link = c.patientLink();
        if (d.requiresEpisode()) {
            if (c.episodeId() == null) throw gate.reject(p, "PROGRAMME_ENROL", "pe_enrolment", c.enrolmentId().toString(), s.purpose, "EPISODE_REQUIRED");
            Source src = source(t, d.sourceKind(), d.sourceId());
            var e = episodes.episodeFor(p, c.episodeId());
            if (!(e.codeSystem().equals(src.codeSystem()) && e.codeVersion().equals(src.codeVersion()) && e.conditionCode().equals(src.diseaseCode())))
                throw gate.reject(p, "PROGRAMME_ENROL", "pe_enrolment", c.enrolmentId().toString(), s.purpose, "DEFINITION_MISMATCH");
            if (!"CONFIRMED".equals(e.effectiveClassification())) throw gate.reject(p, "PROGRAMME_ENROL", "pe_enrolment", c.enrolmentId().toString(), s.purpose, "EPISODE_NOT_CONFIRMED");
            if (link != null && !link.equals(e.patientLink())) throw gate.reject(p, "PROGRAMME_ENROL", "pe_enrolment", c.enrolmentId().toString(), s.purpose, "PATIENT_LINK_MISMATCH");
            link = e.patientLink();
            if (!db.queryForList("select 1 from pe_enrolment where tenant_id=? and programme_ref=? and episode_id=? and transferred_from_enrolment_id is null", Integer.class, t, slug, c.episodeId()).isEmpty())
                throw new FoundationExceptions.Conflict("EPISODE_ALREADY_ENROLLED");
        } else {
            if (c.episodeId() != null) throw gate.reject(p, "PROGRAMME_ENROL", "pe_enrolment", c.enrolmentId().toString(), s.purpose, "EPISODE_NOT_ALLOWED");
            if (link == null) throw new IllegalArgumentException("Missing patientLink");
        }
        for (Rec other : load(t, slug, null, link)) {
            String st = other.status();
            if (!st.equals(ProgrammeRules.TRANSFERRED_OUT) && !st.equals(ProgrammeRules.OUTCOME_RECORDED)) throw new FoundationExceptions.Conflict("PATIENT_ALREADY_ENROLLED");
        }
        db.update("insert into pe_enrolment(tenant_id,enrolment_id,programme_ref,definition_id,policy_version,patient_link,episode_id,facility_ref,enrolled_on,source_evidence,created_by) values (?,?,?,?,?,?,?,?,?,?,?)",
            t, c.enrolmentId(), slug, defId, policyVersion(d), link, c.episodeId(), c.facilityRef(), sql(c.enrolledOn()), c.sourceEvidence(), p.actor());
        audit.record(p, "PROGRAMME_ENROL", "pe_enrolment", c.enrolmentId().toString(), s.purpose, "ENROLLED");
        return view(t, slug, c.enrolmentId());
    }

    private static String policyVersion(DefinitionView d) {
        String v = d.versionLabel() + " / " + d.sourceLabel();
        return v.length() > 160 ? v.substring(0, 160) : v;
    }

    /** Confirmed episodes (per the shared episode engine) that match the definition in force and are not yet enrolled: what an officer may enrol. Empty for a programme that does not enrol from episodes. */
    @Transactional
    public List<Eligible> eligible(Principal p, String slug) {
        Spec s = spec(slug);
        gate.require(p, "PROGRAMME_ELIGIBLE", s.enrol);
        UUID t = p.scope().tenantId();
        UUID defId = activeDefinitionId(t, slug);
        if (defId == null) return List.of();
        DefinitionView d = definition(t, slug, defId);
        if (!d.requiresEpisode() || !d.sourceActive()) return List.of();
        Source src = source(t, d.sourceKind(), d.sourceId());
        List<Eligible> out = new ArrayList<>();
        for (UUID id : db.queryForList("select e.episode_id from disease_episode e where e.tenant_id=? and e.code_system=? and e.code_version=? and e.condition_code=?"
            + " and not exists (select 1 from pe_enrolment r where r.tenant_id=e.tenant_id and r.programme_ref=? and r.episode_id=e.episode_id and r.transferred_from_enrolment_id is null) order by e.opened_at desc limit 200",
            UUID.class, t, src.codeSystem(), src.codeVersion(), src.diseaseCode(), slug)) {
            var e = episodes.episodeFor(p, id);
            if ("CONFIRMED".equals(e.effectiveClassification())) out.add(new Eligible(id, e.conditionCode(), e.patientLink()));
        }
        return out;
    }

    @Transactional
    public EnrolmentView assign(Principal p, String slug, UUID id, UUID assignmentId, String clinician) {
        Spec s = spec(slug);
        gate.require(p, "PROGRAMME_ASSIGN", s.assign);
        Check.required(assignmentId, "assignmentId"); Check.match(clinician, Check.OPAQUE, "clinician");
        UUID t = p.scope().tenantId();
        Rec r = one(t, slug, id);
        var prior = db.query("select enrolment_id,clinician from pe_assignment where tenant_id=? and assignment_id=?", (rs, i) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2) }, t, assignmentId);
        if (!prior.isEmpty()) {
            if (prior.getFirst()[0].equals(id) && prior.getFirst()[1].equals(clinician)) return view(t, slug, id);
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        if (r.status().equals(ProgrammeRules.TRANSFERRED_OUT)) throw new FoundationExceptions.Conflict("INVALID_STATE_" + r.status());
        if (!holdsGrant(t, clinician, s.clinicalRoles, s.purpose)) throw gate.reject(p, "PROGRAMME_ASSIGN", "pe_enrolment", id.toString(), s.purpose, "ASSIGNEE_NOT_AUTHORISED");
        db.update("insert into pe_assignment(tenant_id,assignment_id,enrolment_id,clinician,actor) values (?,?,?,?,?)", t, assignmentId, id, clinician, p.actor());
        audit.record(p, "PROGRAMME_ASSIGN", "pe_enrolment", id.toString(), s.purpose, "ASSIGNED");
        return view(t, slug, id);
    }

    // ------------------------------------------------------------------ events
    /** A person records a milestone, an outcome or a loss to follow-up. Codes come only from the definition the enrolment was made under; evidence is a reference. Nothing is derived or defaulted. */
    @Transactional
    public EnrolmentView record(Principal p, String slug, UUID id, EventCommand c) {
        Spec s = spec(slug);
        gate.require(p, "PROGRAMME_EVENT", s.record);
        Check.required(c, "command"); Check.required(c.eventId(), "eventId"); Check.in(c.kind(), KINDS, "kind"); Check.required(c.occurredOn(), "occurredOn");
        UUID t = p.scope().tenantId();
        Rec r = one(t, slug, id);
        visible(p, s, "PROGRAMME_EVENT", r);
        boolean lost = c.kind().equals(ProgrammeRules.KIND_LOST);
        String code = lost ? ProgrammeRules.KIND_LOST : Check.match(c.code(), CODE, "code");
        var prior = db.query("select enrolment_id,kind,code,evidence_ref,occurred_on,reason_code from pe_event where tenant_id=? and event_id=?",
            (rs, i) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), day(rs.getDate(5)), rs.getString(6) }, t, c.eventId());
        if (!prior.isEmpty()) {
            Object[] o = prior.getFirst();
            if (o[0].equals(id) && o[1].equals(c.kind()) && o[2].equals(code) && Objects.equals(o[3], c.evidenceRef()) && o[4].equals(c.occurredOn()) && Objects.equals(o[5], c.reasonCode())) return view(t, slug, id);
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        String st = r.status();
        if (st.equals(ProgrammeRules.TRANSFERRED_OUT)) throw new FoundationExceptions.Conflict("INVALID_STATE_" + st);
        if (!c.kind().equals(ProgrammeRules.KIND_OUTCOME) && st.equals(ProgrammeRules.OUTCOME_RECORDED)) throw new FoundationExceptions.Conflict("INVALID_STATE_" + st);
        if (!c.kind().equals(ProgrammeRules.KIND_MILESTONE) && st.equals(ProgrammeRules.TRANSFER_PENDING)) throw new FoundationExceptions.Conflict("TRANSFER_PENDING");
        if (lost && st.equals(ProgrammeRules.LOST)) throw new FoundationExceptions.Conflict("INVALID_STATE_" + st);
        if (!notFuture(c.occurredOn())) throw gate.reject(p, "PROGRAMME_EVENT", "pe_enrolment", id.toString(), s.purpose, "FUTURE_DATE");
        String evidence = c.evidenceRef();
        String reason = c.reasonCode();
        if (lost) {
            Check.match(reason, Check.CODE, "reasonCode"); Check.match(evidence, Check.REF, "evidenceRef");
        } else {
            String list = c.kind().equals(ProgrammeRules.KIND_MILESTONE) ? "MILESTONE" : "OUTCOME";
            var codes = db.query("select requires_evidence from pe_code where tenant_id=? and definition_id=? and list_kind=? and code=?", (rs, i) -> rs.getBoolean(1), t, r.definitionId, list, code);
            if (codes.isEmpty()) throw gate.reject(p, "PROGRAMME_EVENT", "pe_enrolment", id.toString(), s.purpose, "CODE_NOT_IN_DEFINITION");
            if (codes.getFirst() || c.kind().equals(ProgrammeRules.KIND_OUTCOME)) Check.match(evidence, Check.REF, "evidenceRef"); else if (evidence != null) Check.match(evidence, Check.REF, "evidenceRef");
            if (reason != null) Check.match(reason, Check.CODE, "reasonCode");
            if (c.kind().equals(ProgrammeRules.KIND_OUTCOME) && r.latestOutcomeEventId() != null && reason == null) throw gate.reject(p, "PROGRAMME_EVENT", "pe_enrolment", id.toString(), s.purpose, "CORRECTION_NEEDS_REASON");
        }
        db.update("insert into pe_event(tenant_id,event_id,enrolment_id,kind,code,evidence_ref,occurred_on,reason_code,actor) values (?,?,?,?,?,?,?,?,?)", t, c.eventId(), id, c.kind(), code, evidence, sql(c.occurredOn()), reason, p.actor());
        audit.record(p, "PROGRAMME_EVENT", "pe_enrolment", id.toString(), s.purpose, c.kind());
        return view(t, slug, id);
    }

    @Transactional
    public EnrolmentView assignFollowUp(Principal p, String slug, UUID id, FollowUpCommand c) {
        Spec s = spec(slug);
        gate.require(p, "PROGRAMME_FOLLOW_UP_ASSIGN", s.assign);
        Check.required(c, "command"); Check.required(c.followUpId(), "followUpId"); Check.match(c.assignedTo(), Check.OPAQUE, "assignedTo"); Check.required(c.dueOn(), "dueOn"); Check.match(c.reasonCode(), Check.CODE, "reasonCode");
        UUID t = p.scope().tenantId();
        Rec r = one(t, slug, id);
        var prior = db.query("select enrolment_id,assigned_to,due_on,reason_code from pe_followup where tenant_id=? and followup_id=?", (rs, i) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2), day(rs.getDate(3)), rs.getString(4) }, t, c.followUpId());
        if (!prior.isEmpty()) {
            Object[] o = prior.getFirst();
            if (o[0].equals(id) && o[1].equals(c.assignedTo()) && o[2].equals(c.dueOn()) && o[3].equals(c.reasonCode())) return view(t, slug, id);
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        String st = r.status();
        if (!st.equals(ProgrammeRules.ACTIVE) && !st.equals(ProgrammeRules.LOST)) throw new FoundationExceptions.Conflict("INVALID_STATE_" + st);
        if (c.dueOn().isAfter(today().plusDays(366))) throw gate.reject(p, "PROGRAMME_FOLLOW_UP_ASSIGN", "pe_enrolment", id.toString(), s.purpose, "DUE_DATE_TOO_FAR");
        if (!holdsGrant(t, c.assignedTo(), s.clinicalRoles, s.purpose)) throw gate.reject(p, "PROGRAMME_FOLLOW_UP_ASSIGN", "pe_enrolment", id.toString(), s.purpose, "ASSIGNEE_NOT_AUTHORISED");
        db.update("insert into pe_followup(tenant_id,followup_id,enrolment_id,assigned_to,due_on,reason_code,created_by) values (?,?,?,?,?,?,?)", t, c.followUpId(), id, c.assignedTo(), sql(c.dueOn()), c.reasonCode(), p.actor());
        audit.record(p, "PROGRAMME_FOLLOW_UP_ASSIGN", "pe_enrolment", id.toString(), s.purpose, "ASSIGNED");
        return view(t, slug, id);
    }

    @Transactional
    public EnrolmentView completeFollowUp(Principal p, String slug, UUID id, UUID followUpId, String outcomeRef) {
        Spec s = spec(slug);
        gate.require(p, "PROGRAMME_FOLLOW_UP_DONE", s.record);
        Check.required(followUpId, "followUpId"); Check.match(outcomeRef, Check.REF, "outcomeRef");
        UUID t = p.scope().tenantId();
        Rec r = one(t, slug, id);
        visible(p, s, "PROGRAMME_FOLLOW_UP_DONE", r);
        FollowUpView f = r.followUps.stream().filter(x -> x.followUpId().equals(followUpId)).findFirst().orElseThrow(FoundationExceptions.Missing::new);
        if (f.done()) return view(t, slug, id);
        if (!p.actor().equals(f.assignedTo()) && !gate.can(p, s.assign)) throw gate.reject(p, "PROGRAMME_FOLLOW_UP_DONE", "pe_enrolment", id.toString(), s.purpose, "NOT_FOLLOW_UP_OWNER");
        db.update("insert into pe_followup_done(tenant_id,followup_id,outcome_ref,actor) values (?,?,?,?)", t, followUpId, outcomeRef, p.actor());
        audit.record(p, "PROGRAMME_FOLLOW_UP_DONE", "pe_enrolment", id.toString(), s.purpose, "COMPLETED");
        return view(t, slug, id);
    }

    // ------------------------------------------------------------------ transfer
    @Transactional
    public EnrolmentView requestTransfer(Principal p, String slug, UUID id, TransferCommand c) {
        Spec s = spec(slug);
        gate.require(p, "PROGRAMME_TRANSFER_REQUEST", s.transfer);
        Check.required(c, "command"); Check.required(c.transferId(), "transferId"); Check.match(c.toActor(), Check.OPAQUE, "toActor"); Check.match(c.toFacilityRef(), Check.REF, "toFacilityRef"); Check.match(c.reasonCode(), Check.CODE, "reasonCode");
        UUID t = p.scope().tenantId();
        Rec r = one(t, slug, id);
        visible(p, s, "PROGRAMME_TRANSFER_REQUEST", r);
        var prior = db.query("select enrolment_id,to_actor,to_facility_ref,reason_code from pe_transfer where tenant_id=? and transfer_id=?", (rs, i) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4) }, t, c.transferId());
        if (!prior.isEmpty()) {
            Object[] o = prior.getFirst();
            if (o[0].equals(id) && o[1].equals(c.toActor()) && o[2].equals(c.toFacilityRef()) && o[3].equals(c.reasonCode())) return view(t, slug, id);
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        String st = r.status();
        if (st.equals(ProgrammeRules.TRANSFER_PENDING)) throw new FoundationExceptions.Conflict("TRANSFER_PENDING");
        if (!st.equals(ProgrammeRules.ACTIVE)) throw new FoundationExceptions.Conflict("INVALID_STATE_" + st);
        if (c.toActor().equals(p.actor())) throw gate.reject(p, "PROGRAMME_TRANSFER_REQUEST", "pe_enrolment", id.toString(), s.purpose, "TRANSFER_TO_SELF");
        if (!holdsGrant(t, c.toActor(), s.clinicalRoles, s.purpose)) throw gate.reject(p, "PROGRAMME_TRANSFER_REQUEST", "pe_enrolment", id.toString(), s.purpose, "ASSIGNEE_NOT_AUTHORISED");
        db.update("insert into pe_transfer(tenant_id,transfer_id,enrolment_id,to_actor,to_facility_ref,reason_code,actor) values (?,?,?,?,?,?,?)", t, c.transferId(), id, c.toActor(), c.toFacilityRef(), c.reasonCode(), p.actor());
        audit.record(p, "PROGRAMME_TRANSFER_REQUEST", "pe_enrolment", id.toString(), s.purpose, "REQUESTED");
        return view(t, slug, id);
    }

    /** Only the named receiver can acknowledge. The acknowledgement creates the receiving enrolment and, from then on, the sending one is no longer counted: nobody is counted twice. Returns the receiving enrolment. */
    @Transactional
    public EnrolmentView acknowledgeTransfer(Principal p, String slug, UUID id, UUID transferId, UUID newEnrolmentId) {
        Spec s = spec(slug);
        gate.require(p, "PROGRAMME_TRANSFER_ACK", s.transfer);
        Check.required(transferId, "transferId"); Check.required(newEnrolmentId, "newEnrolmentId");
        UUID t = p.scope().tenantId();
        Rec r = one(t, slug, id);
        TransferView tr = r.transfers.stream().filter(x -> x.transferId().equals(transferId)).findFirst().orElseThrow(FoundationExceptions.Missing::new);
        if (!p.actor().equals(tr.toActor())) throw gate.reject(p, "PROGRAMME_TRANSFER_ACK", "pe_enrolment", id.toString(), s.purpose, "NOT_RECEIVING_PARTY");
        if (tr.acknowledged()) {
            if (tr.newEnrolmentId().equals(newEnrolmentId)) return view(t, slug, newEnrolmentId);
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        if (!db.queryForList("select 1 from pe_enrolment where tenant_id=? and enrolment_id=?", Integer.class, t, newEnrolmentId).isEmpty()) throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        db.update("insert into pe_enrolment(tenant_id,enrolment_id,programme_ref,definition_id,policy_version,patient_link,episode_id,facility_ref,enrolled_on,source_evidence,transferred_from_enrolment_id,created_by) values (?,?,?,?,?,?,?,?,?,?,?,?)",
            t, newEnrolmentId, slug, r.definitionId, r.policyVersion, r.patientLink, r.episodeId, tr.toFacilityRef(), sql(r.enrolledOn), "transfer:" + transferId, id, p.actor());
        db.update("insert into pe_transfer_ack(tenant_id,transfer_id,new_enrolment_id,actor) values (?,?,?,?)", t, transferId, newEnrolmentId, p.actor());
        db.update("insert into pe_assignment(tenant_id,assignment_id,enrolment_id,clinician,actor) values (?,?,?,?,?)", t, UUID.randomUUID(), newEnrolmentId, p.actor(), p.actor());
        audit.record(p, "PROGRAMME_TRANSFER_ACK", "pe_enrolment", id.toString(), s.purpose, "ACKNOWLEDGED");
        return view(t, slug, newEnrolmentId);
    }

    // ------------------------------------------------------------------ outcome reconciliation
    /** A programme officer other than the person who recorded the outcome confirms or disputes it. A disputed outcome stops counting until a corrected outcome is recorded (a new event). */
    @Transactional
    public EnrolmentView reconcile(Principal p, String slug, UUID id, ReconcileCommand c) {
        Spec s = spec(slug);
        gate.require(p, "PROGRAMME_RECONCILE", s.reconcile);
        Check.required(c, "command"); Check.required(c.reconciliationId(), "reconciliationId"); Check.required(c.eventId(), "eventId"); Check.in(c.decision(), Set.of("CONFIRMED", "DISPUTED"), "decision"); Check.match(c.reasonCode(), Check.CODE, "reasonCode");
        UUID t = p.scope().tenantId();
        Rec r = one(t, slug, id);
        var prior = db.query("select enrolment_id,event_id,decision,reason_code from pe_reconciliation where tenant_id=? and reconciliation_id=?", (rs, i) -> new Object[] { rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4) }, t, c.reconciliationId());
        if (!prior.isEmpty()) {
            Object[] o = prior.getFirst();
            if (o[0].equals(id) && o[1].equals(c.eventId()) && o[2].equals(c.decision()) && o[3].equals(c.reasonCode())) return view(t, slug, id);
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        EventView ev = r.events.stream().filter(x -> x.eventId().equals(c.eventId()) && x.kind().equals(ProgrammeRules.KIND_OUTCOME)).findFirst().orElseThrow(FoundationExceptions.Missing::new);
        if (ev.review() != null) throw new FoundationExceptions.Conflict("OUTCOME_ALREADY_REVIEWED");
        if (!c.eventId().equals(r.latestOutcomeEventId())) throw gate.reject(p, "PROGRAMME_RECONCILE", "pe_enrolment", id.toString(), s.purpose, "NOT_LATEST_OUTCOME");
        if (ev.actor().equals(p.actor())) throw gate.reject(p, "PROGRAMME_RECONCILE", "pe_enrolment", id.toString(), s.purpose, "OUTCOME_SELF_REVIEW");
        db.update("insert into pe_reconciliation(tenant_id,reconciliation_id,enrolment_id,event_id,decision,reason_code,actor) values (?,?,?,?,?,?,?)", t, c.reconciliationId(), id, c.eventId(), c.decision(), c.reasonCode(), p.actor());
        audit.record(p, "PROGRAMME_RECONCILE", "pe_enrolment", id.toString(), s.purpose, c.decision());
        return view(t, slug, id);
    }

    // ------------------------------------------------------------------ reads
    @Transactional
    public EnrolmentView detail(Principal p, String slug, UUID id) {
        Spec s = spec(slug);
        gate.require(p, "PROGRAMME_READ", s.read);
        UUID t = p.scope().tenantId();
        Rec r = one(t, slug, id);
        visible(p, s, "PROGRAMME_READ", r);
        audit.record(p, "PROGRAMME_READ", "pe_enrolment", id.toString(), s.purpose, "READ");
        return view(t, slug, id);
    }

    /** The workspace: only enrolments the caller may see, filtered by status, search, period and cursor. A non-existent status filter is rejected, not treated as empty. */
    @Transactional
    public Workspace list(Principal p, String slug, String status, String search, String from, String to, String cursor) {
        Spec s = spec(slug);
        gate.require(p, "PROGRAMME_LIST", s.read);
        if (status != null && !status.isBlank()) Check.in(status, ProgrammeRules.STATUSES, "status");
        LocalDate f = date(from), u = date(to);
        long after = Long.MAX_VALUE;
        if (cursor != null && !cursor.isBlank()) { try { after = Long.parseLong(cursor); } catch (NumberFormatException e) { throw new IllegalArgumentException("Invalid cursor"); } }
        String needle = search == null ? "" : search.trim().toLowerCase(Locale.ROOT);
        if (needle.length() > 100) throw new IllegalArgumentException("Invalid search");
        UUID t = p.scope().tenantId();
        boolean officer = gate.can(p, s.assign);
        List<Rec> mine = load(t, slug, null, null).stream().filter(r -> officer || p.actor().equals(r.assignedTo)).filter(r -> f == null || !r.enrolledOn.isBefore(f)).filter(r -> u == null || !r.enrolledOn.isAfter(u))
            .sorted(Comparator.comparingLong((Rec r) -> r.seq).reversed()).toList();
        long overdue = mine.stream().filter(Rec::overdue).count(), pending = 0, awaiting = 0, lost = 0;
        Instant latest = null;
        for (Rec r : mine) {
            String st = r.status();
            if (st.equals(ProgrammeRules.TRANSFER_PENDING)) pending++;
            if (st.equals(ProgrammeRules.LOST)) lost++;
            if (ProgrammeRules.outcomeAwaitingReview(r.evs())) awaiting++;
            if (r.lastAt != null && (latest == null || r.lastAt.isAfter(latest))) latest = r.lastAt;
        }
        final long cur = after;
        List<Rec> page = mine.stream().filter(r -> r.seq < cur).filter(r -> status == null || status.isBlank() || r.status().equals(status)).filter(r -> needle.isEmpty() || r.patientLink.toLowerCase(Locale.ROOT).contains(needle)).limit(PAGE + 1L).toList();
        boolean more = page.size() > PAGE;
        List<Rec> shown = more ? page.subList(0, PAGE) : page;
        List<Row> rows = shown.stream().map(r -> new Row(r.id, r.patientLink, r.status(), r.assignedTo, r.facilityRef, r.enrolledOn, ProgrammeRules.effectiveOutcome(r.evs()), (int) r.followUps.stream().filter(FollowUpView::overdue).count(), ProgrammeRules.outcomeAwaitingReview(r.evs()))).toList();
        UUID defId = activeDefinitionId(t, slug);
        String version = defId == null ? null : definition(t, slug, defId).versionLabel();
        audit.record(p, "PROGRAMME_LIST", "pe_enrolment", slug, s.purpose, "LISTED");
        return new Workspace(rows, more ? String.valueOf(shown.get(shown.size() - 1).seq) : null, Disclosure.freshness(latest, Instant.now()), latest, new Exceptions(overdue, pending, awaiting, lost), version);
    }

    private static LocalDate date(String v) {
        if (v == null || v.isBlank()) return null;
        try { return LocalDate.parse(v); } catch (java.time.format.DateTimeParseException e) { throw new IllegalArgumentException("Invalid date"); }
    }

    /** Aggregate-only report from the recorded events, by the indicators of the definition in force. Small counts are suppressed; an empty denominator has no percentage. */
    @Transactional
    public Report report(Principal p, String slug, String from, String to) {
        Spec s = spec(slug);
        gate.require(p, "PROGRAMME_REPORT", s.reportRead);
        LocalDate f = date(from), u = date(to);
        UUID t = p.scope().tenantId();
        List<Rec> cohort = load(t, slug, null, null).stream().filter(r -> f == null || !r.enrolledOn.isBefore(f)).filter(r -> u == null || !r.enrolledOn.isAfter(u)).toList();
        UUID defId = activeDefinitionId(t, slug);
        DefinitionView d = defId == null ? null : definition(t, slug, defId);
        List<ProgrammeRules.Facts> facts = new ArrayList<>();
        long transferredOut = 0, lost = 0, awaiting = 0, overdue = 0, pending = 0;
        Instant latest = null;
        Set<UUID> versions = new HashSet<>();
        for (Rec r : cohort) {
            List<ProgrammeRules.Ev> evs = r.evs();
            Set<String> ms = new HashSet<>();
            for (EventView e : r.events) if (e.kind().equals(ProgrammeRules.KIND_MILESTONE)) ms.add(e.code());
            String st = r.status();
            facts.add(new ProgrammeRules.Facts(r.enrolledOn, st, ms, ProgrammeRules.effectiveOutcome(evs), r.overdue(), ProgrammeRules.outcomeAwaitingReview(evs)));
            if (r.lastAt != null && (latest == null || r.lastAt.isAfter(latest))) latest = r.lastAt;
            versions.add(r.definitionId);
            if (st.equals(ProgrammeRules.TRANSFERRED_OUT)) { transferredOut++; continue; }
            if (st.equals(ProgrammeRules.LOST)) lost++;
            if (st.equals(ProgrammeRules.TRANSFER_PENDING)) pending++;
            if (ProgrammeRules.outcomeAwaitingReview(evs)) awaiting++;
            if (r.overdue()) overdue++;
        }
        long enrolled = facts.stream().filter(ProgrammeRules::countable).count();
        List<ProgrammeRules.Indicator> inds = d == null ? List.of() : d.indicators().stream().map(x -> new ProgrammeRules.Indicator(x.key(), x.labelEn(), x.labelFr(), ProgrammeRules.terms(x.numerator()), ProgrammeRules.terms(x.denominator()), ProgrammeRules.terms(x.exclusions()))).toList();
        List<IndicatorFigure> figures = ProgrammeRules.disclose(ProgrammeRules.evaluate(facts, inds), Disclosure.DEFAULT_THRESHOLD);
        Map<String, Long> raw = new LinkedHashMap<>();
        raw.put("enrolled", enrolled); raw.put("transferredOut", transferredOut); raw.put("lostToFollowUp", lost); raw.put("outcomesAwaitingReview", awaiting); raw.put("overdueFollowUps", overdue); raw.put("pendingTransfers", pending);
        List<Disclosure.Figure> all = Disclosure.apply(raw, Disclosure.DEFAULT_THRESHOLD);
        List<String> flags = new ArrayList<>();
        if (d == null) flags.add("NO_APPROVED_DEFINITION");
        if (versions.size() > 1) flags.add("MIXED_DEFINITION_VERSIONS");
        if (cohort.isEmpty()) flags.add("NO_ENROLMENTS");
        audit.record(p, "PROGRAMME_REPORT", "pe_enrolment", slug, s.purpose, "REPORTED");
        return new Report(slug, d == null ? null : d.versionLabel(), d == null ? null : d.nameEn(), d == null ? null : d.nameFr(), f, u, latest, Disclosure.freshness(latest, Instant.now()), Disclosure.DEFAULT_THRESHOLD, all.getFirst(), figures, all.subList(1, all.size()), flags);
    }
}

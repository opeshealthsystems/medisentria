package com.opeshealth.medisentria.programmes;

import com.opeshealth.medisentria.foundation.settings.Settings;
import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import com.opeshealth.medisentria.reporting.PackService;
import com.opeshealth.medisentria.surveillance.EpisodeService;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * MS-15 HIV/AIDS programme. Binding reuse decision: native, one shared governed programme engine. So: (1) no diagnosis is made here: an
 * enrolment links an episode that the shared episode engine (MS-05) currently counts as CONFIRMED, a human decision; (2) the programme
 * definition is the MS-35 pack ACTIVE for programme "hiv" today, and the enrolment keeps that pack version; (3) milestones are references to
 * source evidence with no clinical content (no regimen, no dose), and only count once a different person verifies them; (4) strict segmentation:
 * every action needs the hiv_programme purpose, nothing here is offered to the general dashboard or messaging; (5) the cascade report
 * suppresses small cells. Everything is append-only.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class HivService {
    static final String PURPOSE_NAME = "hiv_programme";
    static final String PROGRAMME_REF = "hiv";
    static final Set<String> PURPOSE = Set.of(PURPOSE_NAME);
    static final int SUPPRESSION_THRESHOLD = com.opeshealth.medisentria.reporting.Disclosure.DEFAULT_THRESHOLD;
    static final Map<String, Set<String>> RESULTS = Map.of(
        "TREATMENT_START", Set.of("STARTED"),
        "VIRAL_LOAD", Set.of("SUPPRESSED", "NOT_SUPPRESSED", "INVALID_SAMPLE"),
        "FOLLOW_UP_VISIT", Set.of("ATTENDED", "MISSED"),
        "OUTCOME", Set.of("TRANSFERRED_OUT", "DIED", "LOST_TO_FOLLOW_UP", "STOPPED_TREATMENT"));
    static final Set<String> VERIFY_DECISIONS = Set.of("VERIFIED", "REJECTED");
    public static final Gate.Requirement ENROL = Gate.Requirement.of(Set.of("hiv_programme_officer"), PURPOSE, false);
    public static final Gate.Requirement RECORD = Gate.Requirement.of(Set.of("hiv_programme_officer", "assigned_clinician"), PURPOSE, false);
    public static final Gate.Requirement VERIFY = Gate.Requirement.of(Set.of("assigned_clinician"), PURPOSE, false);
    public static final Gate.Requirement ASSIGN = Gate.Requirement.of(Set.of("hiv_programme_officer"), PURPOSE, false);
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("hiv_programme_officer", "assigned_clinician"), PURPOSE, false);
    public static final Gate.Requirement REPORT = Gate.Requirement.of(Set.of("hiv_programme_officer", "assigned_clinician", "privacy_officer"), PURPOSE, false);

    public record MilestoneView(UUID milestoneId, String kind, String sourceEvidence, String resultCode, Instant occurredOn, String actor, String verification, String verifiedBy) {}
    public record FollowUpView(UUID assignmentId, String assignee, LocalDate dueOn, String reasonCode, String actor, boolean done, boolean overdue) {}
    public record RecordView(UUID recordId, String enrolmentRef, UUID episodeId, String patientLink, String programmeRef, UUID packId, String policyVersion,
                             String caseClassification, boolean stillConfirmed, String latestOutcome, List<MilestoneView> milestones, FollowUpView followUp, String enrolledBy, String facilityRef) {}
    public record Eligible(UUID episodeId, String patientLink, String conditionCode) {}
    public record Cell(String indicator, Long value, boolean suppressed) {}
    public record Report(String programmeRef, String definitionVersion, int suppressionThreshold, List<Cell> cascade, String suppressedPercentOfTested,
                         long unverifiedMilestones, long followUpOverdue, Instant sourceWatermark) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    private final EpisodeService episodes;
    private final PackService packs;
    private final ProgrammeFacility facilities;
    public HivService(JdbcTemplate db, Gate gate, AuditService audit, EpisodeService episodes, PackService packs, ProgrammeFacility facilities) {
        this.db = db; this.gate = gate; this.audit = audit; this.episodes = episodes; this.packs = packs; this.facilities = facilities;
    }

    /** Facility scope: a record outside the caller's facility grants is treated as not found. */
    private RecordView scoped(Principal p, Set<String> scopes, UUID recordId) {
        RecordView v = record(p, recordId);
        if (!Gate.covers(scopes, v.facilityRef())) throw gate.outOfScope(p, "HIV_RECORD_ACCESS", "hiv_enrolment", recordId.toString(), PURPOSE_NAME);
        return v;
    }

    private RuntimeException reject(Principal p, String action, String type, Object id, String reason) {
        return gate.reject(p, action, type, String.valueOf(id), PURPOSE_NAME, reason);
    }

    // ------------------------------------------------------------------ enrolment
    @Transactional
    public RecordView enrol(Principal p, UUID recordId, UUID episodeId, String enrolmentRef) { return enrol(p, recordId, episodeId, enrolmentRef, null); }

    @Transactional
    public RecordView enrol(Principal p, UUID recordId, UUID episodeId, String enrolmentRef, String facilityRef) {
        Set<String> scopes = gate.requireScopes(p, "HIV_ENROL", ENROL);
        Check.required(recordId, "recordId"); Check.required(episodeId, "episodeId"); Check.match(enrolmentRef, Check.REF, "enrolmentRef");
        var byId = db.query("select episode_id,enrolment_ref from hiv_enrolment where tenant_id=? and record_id=?", (rs, i) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2) }, p.scope().tenantId(), recordId);
        if (!byId.isEmpty()) { if (byId.getFirst()[0].equals(episodeId) && byId.getFirst()[1].equals(enrolmentRef) && Objects.equals(facilities.current(p, PROGRAMME_REF, recordId), facilityRef)) return scoped(p, scopes, recordId); throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        if (!db.queryForList("select 1 from hiv_enrolment where tenant_id=? and (episode_id=? or enrolment_ref=?)", Integer.class, p.scope().tenantId(), episodeId, enrolmentRef).isEmpty())
            throw new FoundationExceptions.Conflict("ALREADY_ENROLLED");
        String fp = facilities.problem(p, scopes, facilityRef);
        if (fp != null) throw reject(p, "HIV_ENROL", "disease_episode", episodeId, fp);
        PackService.PackView pack = packs.activePackFor(p, PROGRAMME_REF, LocalDate.now());
        if (pack == null) throw reject(p, "HIV_ENROL", "disease_episode", episodeId, "NO_ACTIVE_PACK");
        var e = episodes.episodeFor(p, episodeId);
        if (!(e.codeSystem().equals(pack.codeSystem()) && e.codeVersion().equals(pack.codeVersion()) && e.conditionCode().equals(pack.diseaseCode())))
            throw reject(p, "HIV_ENROL", "disease_episode", episodeId, "PACK_MISMATCH");
        // No automatic diagnosis: only an episode a person has confirmed in the shared engine can be enrolled.
        if (!"CONFIRMED".equals(e.effectiveClassification())) throw reject(p, "HIV_ENROL", "disease_episode", episodeId, "EPISODE_NOT_CONFIRMED");
        db.update("insert into hiv_enrolment(tenant_id,record_id,episode_id,pack_id,enrolment_ref,created_by) values (?,?,?,?,?,?)", p.scope().tenantId(), recordId, episodeId, pack.packId(), enrolmentRef, p.actor());
        if (facilityRef != null) facilities.place(p, PROGRAMME_REF, recordId, facilityRef);
        audit.record(p, "HIV_ENROL", "hiv_enrolment", recordId.toString(), PURPOSE_NAME, "ENROLLED");
        return record(p, recordId);
    }

    /** Confirmed episodes matching the active pack that are not yet enrolled. */
    @Transactional
    public List<Eligible> eligible(Principal p) {
        gate.require(p, "HIV_ELIGIBLE", ENROL);
        PackService.PackView pack = packs.activePackFor(p, PROGRAMME_REF, LocalDate.now());
        if (pack == null) return List.of();
        List<Eligible> out = new ArrayList<>();
        // Confirmation is derived by the episode engine, so it is checked batch by batch until enough are found; none is lost behind a cap.
        for (var e : ProgrammePaging.confirmed(db, p.scope().tenantId(), "select e.episode_id from disease_episode e where e.tenant_id=? and e.code_system=? and e.code_version=? and e.condition_code=?"
            + " and not exists (select 1 from hiv_enrolment r where r.tenant_id=e.tenant_id and r.episode_id=e.episode_id) order by e.opened_at desc, e.episode_id limit ? offset ?",
            List.of(p.scope().tenantId(), pack.codeSystem(), pack.codeVersion(), pack.diseaseCode()))) {
            out.add(new Eligible(e.episodeId(), e.patientLink(), e.conditionCode()));
        }
        return out;
    }

    // ------------------------------------------------------------------ milestones
    @Transactional
    public RecordView addMilestone(Principal p, UUID recordId, UUID milestoneId, String kind, String sourceEvidence, String resultCode, Instant occurredOn) {
        Set<String> scopes = gate.requireScopes(p, "HIV_MILESTONE", RECORD);
        Check.required(recordId, "recordId"); Check.required(milestoneId, "milestoneId"); Check.in(kind, RESULTS.keySet(), "kind");
        Check.match(sourceEvidence, Check.REF, "sourceEvidence"); Check.in(resultCode, RESULTS.get(kind), "resultCode"); Check.required(occurredOn, "occurredOn");
        scoped(p, scopes, recordId);
        var existing = db.query("select record_id,kind,source_evidence,result_code,occurred_on from hiv_milestone where tenant_id=? and milestone_id=?",
            (rs, i) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getTimestamp(5).toInstant() }, p.scope().tenantId(), milestoneId);
        if (!existing.isEmpty()) {
            Object[] o = existing.getFirst();
            if (o[0].equals(recordId) && o[1].equals(kind) && o[2].equals(sourceEvidence) && o[3].equals(resultCode) && ((Instant) o[4]).toEpochMilli() == occurredOn.toEpochMilli()) return record(p, recordId);
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        if (occurredOn.isAfter(Instant.now().plusSeconds(300))) throw reject(p, "HIV_MILESTONE", "hiv_enrolment", recordId, "FUTURE_DATE");
        db.update("insert into hiv_milestone(tenant_id,milestone_id,record_id,kind,source_evidence,result_code,occurred_on,actor) values (?,?,?,?,?,?,?,?)",
            p.scope().tenantId(), milestoneId, recordId, kind, sourceEvidence, resultCode, java.sql.Timestamp.from(occurredOn.truncatedTo(java.time.temporal.ChronoUnit.MICROS)), p.actor());
        audit.record(p, "HIV_MILESTONE", "hiv_enrolment", recordId.toString(), PURPOSE_NAME, kind);
        return record(p, recordId);
    }

    /** A different person checks the milestone against its source evidence. Only verified milestones count in the cascade. */
    @Transactional
    public RecordView verifyMilestone(Principal p, UUID recordId, UUID milestoneId, String decision, String reasonCode) {
        Set<String> scopes = gate.requireScopes(p, "HIV_VERIFY", VERIFY);
        Check.required(recordId, "recordId"); Check.required(milestoneId, "milestoneId"); Check.in(decision, VERIFY_DECISIONS, "decision"); Check.match(reasonCode, Check.CODE, "reasonCode");
        RecordView v = scoped(p, scopes, recordId);
        MilestoneView m = v.milestones().stream().filter(x -> x.milestoneId().equals(milestoneId)).findFirst().orElseThrow(FoundationExceptions.Missing::new);
        if (m.verification() != null) {
            String prior = db.queryForObject("select reason_code from hiv_milestone_verification where tenant_id=? and milestone_id=?", String.class, p.scope().tenantId(), milestoneId);
            if (m.verification().equals(decision) && reasonCode.equals(prior) && p.actor().equals(m.verifiedBy())) return v;
            throw new FoundationExceptions.Conflict("ALREADY_VERIFIED");
        }
        if (m.actor().equals(p.actor())) throw reject(p, "HIV_VERIFY", "hiv_milestone", milestoneId, "SELF_VERIFY");
        db.update("insert into hiv_milestone_verification(tenant_id,milestone_id,decision,reason_code,actor) values (?,?,?,?,?)", p.scope().tenantId(), milestoneId, decision, reasonCode, p.actor());
        audit.record(p, "HIV_VERIFY", "hiv_milestone", milestoneId.toString(), PURPOSE_NAME, decision);
        return record(p, recordId);
    }

    // ------------------------------------------------------------------ follow-up
    @Transactional
    public RecordView assignFollowUp(Principal p, UUID recordId, UUID assignmentId, String assignee, LocalDate dueOn, String reasonCode) {
        Set<String> scopes = gate.requireScopes(p, "HIV_FOLLOW_UP_ASSIGN", ASSIGN);
        Check.required(recordId, "recordId"); Check.required(assignmentId, "assignmentId"); Check.match(assignee, Check.OPAQUE, "assignee");
        Check.required(dueOn, "dueOn"); Check.match(reasonCode, Check.CODE, "reasonCode");
        RecordView v = scoped(p, scopes, recordId);
        var existing = db.query("select record_id,assignee,due_on,reason_code from hiv_follow_up where tenant_id=? and assignment_id=?",
            (rs, i) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2), rs.getDate(3).toLocalDate(), rs.getString(4) }, p.scope().tenantId(), assignmentId);
        if (!existing.isEmpty()) {
            Object[] o = existing.getFirst();
            if (o[0].equals(recordId) && o[1].equals(assignee) && o[2].equals(dueOn) && o[3].equals(reasonCode)) return v;
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        if (dueOn.isBefore(LocalDate.now())) throw reject(p, "HIV_FOLLOW_UP_ASSIGN", "hiv_enrolment", recordId, "DUE_DATE_PAST");
        if (v.latestOutcome() != null) throw reject(p, "HIV_FOLLOW_UP_ASSIGN", "hiv_enrolment", recordId, "RECORD_CLOSED");
        if (assignee.equals(p.actor())) throw reject(p, "HIV_FOLLOW_UP_ASSIGN", "hiv_enrolment", recordId, "SELF_ASSIGNMENT");
        if (!hasClinicianGrant(p, assignee, v.facilityRef())) throw reject(p, "HIV_FOLLOW_UP_ASSIGN", "hiv_enrolment", recordId, "ASSIGNEE_NOT_AUTHORISED");
        db.update("insert into hiv_follow_up(tenant_id,assignment_id,record_id,assignee,due_on,reason_code,actor) values (?,?,?,?,?,?,?)",
            p.scope().tenantId(), assignmentId, recordId, assignee, java.sql.Date.valueOf(dueOn), reasonCode, p.actor());
        audit.record(p, "HIV_FOLLOW_UP_ASSIGN", "hiv_enrolment", recordId.toString(), PURPOSE_NAME, "ASSIGNED");
        return record(p, recordId);
    }

    /** The assignee must hold an active clinician grant covering the record: tenant-wide, or for the record's facility. */
    private boolean hasClinicianGrant(Principal p, String subject, String facilityRef) {
        return !db.queryForList("select 1 from access_grant g where g.tenant_id=? and g.subject=? and g.role='assigned_clinician' and g.purpose=? and (g.resource_scope='tenant' or g.resource_scope=?) and g.valid_from<=clock_timestamp() and g.valid_to>clock_timestamp()"
            + " and exists(select 1 from access_grant_event e where e.tenant_id=g.tenant_id and e.grant_id=g.grant_id and e.state='APPROVED')"
            + " and not exists(select 1 from access_grant_event e where e.tenant_id=g.tenant_id and e.grant_id=g.grant_id and e.state in ('REVOKED','REJECTED'))",
            Integer.class, p.scope().tenantId(), subject, PURPOSE_NAME, facilityRef == null ? "tenant" : facilityRef).isEmpty();
    }

    // ------------------------------------------------------------------ reads
    @Transactional
    public RecordView detail(Principal p, UUID recordId) { return scoped(p, gate.requireScopes(p, "HIV_READ", READ), recordId); }

    @Transactional
    public List<RecordView> list(Principal p) { return list(p, 0); }

    /** One page of records; the facility scope is part of the query, so the page is never thinned after the limit. */
    @Transactional
    public List<RecordView> list(Principal p, int page) { return list(p, page, null, null, null); }

    /** The same list narrowed for work (see {@link ProgrammePaging#narrowed}) and in smaller pages; both apply in SQL before the limit. */
    @Transactional
    public List<RecordView> list(Principal p, int page, String show, String search, Integer limit) {
        Set<String> scopes = gate.requireScopes(p, "HIV_LIST", READ);
        Object[] sa = ProgrammePaging.scopeArgs(scopes);
        String w = ProgrammePaging.show(show), like = ProgrammePaging.like(search);
        int size = ProgrammePaging.size(limit);
        return db.queryForList("select r.record_id from hiv_enrolment r where r.tenant_id=? and (? or " + ProgrammePaging.placed(PROGRAMME_REF) + " = any(?))"
            + ProgrammePaging.narrowed("hiv_milestone", "hiv_milestone_verification", "milestone_id", "hiv_follow_up", "m.kind='FOLLOW_UP_VISIT' and m.recorded_at>=f.occurred_at")
            + " order by r.created_at desc, r.record_id limit ? offset ?", UUID.class, p.scope().tenantId(), sa[0], sa[1], w, w, w, w, w, like, like, size, ProgrammePaging.offset(page, size))
            .stream().map(id -> record(p, id)).toList();
    }

    /**
     * Every figure of the report in one statement over the whole register (binds: tenant twice, today, tenant twice, then the facility scope). Counts follow the shared episode engine
     * ({@link EpisodeService#states}); only the caller's facilities count; the latest verified viral load and the latest follow-up win by entry order. {@link #record} says the same for one record: keep in step,
     * the comparison test checks both.
     */
    private static final String FIGURES = "with ms as (select m.record_id,count(*) filter (where v.decision is null) as unverified,coalesce(bool_or(v.decision='VERIFIED' and m.kind='TREATMENT_START'),false) as treated,"
        + "(array_agg(m.result_code order by m.seq desc) filter (where v.decision='VERIFIED' and m.kind='VIRAL_LOAD' and m.result_code<>'INVALID_SAMPLE'))[1] as load,max(m.recorded_at) filter (where m.kind='FOLLOW_UP_VISIT') as visited"
        + " from hiv_milestone m left join hiv_milestone_verification v on v.tenant_id=m.tenant_id and v.milestone_id=m.milestone_id where m.tenant_id=? group by m.record_id),"
        + " fu as (select distinct on (f.record_id) f.record_id,f.due_on,f.occurred_at from hiv_follow_up f where f.tenant_id=? order by f.record_id,f.seq desc)"
        + " select count(*),count(*) filter (where ms.treated),count(*) filter (where ms.treated and ms.load is not null),count(*) filter (where ms.treated and ms.load='SUPPRESSED'),coalesce(sum(ms.unverified),0),"
        + "count(*) filter (where fu.due_on<x.today and (ms.visited is null or ms.visited<fu.occurred_at))"
        + " from (select s.*,?::date as today from " + EpisodeService.states("select tenant_id,episode_id from hiv_enrolment where tenant_id=?") + " s) x"
        + " join hiv_enrolment r on r.tenant_id=x.tenant_id and r.episode_id=x.episode_id left join ms on ms.record_id=r.record_id left join fu on fu.record_id=r.record_id"
        + " where r.tenant_id=? and x.effective='CONFIRMED' and (? or " + ProgrammePaging.placed(PROGRAMME_REF) + " = any(?))";

    @Transactional
    public Report report(Principal p) {
        Set<String> scopes = gate.requireScopes(p, "HIV_REPORT", REPORT);
        Object[] sa = ProgrammePaging.scopeArgs(scopes);
        UUID t = p.scope().tenantId();
        long[] n = com.opeshealth.medisentria.foundation.WholeTable.read(db, () -> db.queryForObject(FIGURES, (rs, i) -> new long[] { rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4), rs.getLong(5), rs.getLong(6) },
            t, t, java.sql.Date.valueOf(LocalDate.now()), t, t, sa[0], sa[1]));
        long enrolled = n[0], onTreatment = n[1], vlTested = n[2], vlSuppressed = n[3], unverified = n[4], overdue = n[5];
        Instant watermark = db.queryForObject("select greatest((select max(created_at) from hiv_enrolment where tenant_id=?),(select max(recorded_at) from hiv_milestone where tenant_id=?))",
            (rs, i) -> rs.getTimestamp(1) == null ? null : rs.getTimestamp(1).toInstant(), p.scope().tenantId(), p.scope().tenantId());
        PackService.PackView pack = packs.activePackFor(p, PROGRAMME_REF, LocalDate.now());
        int threshold = Settings.smallCountThreshold(db, p.scope().tenantId());
        List<Cell> cascade = List.of(cell("ENROLLED_CONFIRMED", enrolled, threshold), cell("ON_TREATMENT", onTreatment, threshold), cell("VIRAL_LOAD_TESTED", vlTested, threshold), cell("VIRAL_LOAD_SUPPRESSED", vlSuppressed, threshold));
        String pct = cascade.get(2).suppressed() || cascade.get(3).suppressed() || vlTested == 0 ? null : String.format(Locale.ROOT, "%.1f", 100.0 * vlSuppressed / vlTested);
        audit.record(p, "HIV_REPORT", "hiv_report", PROGRAMME_REF, PURPOSE_NAME, "GENERATED");
        return new Report(PROGRAMME_REF, pack == null ? null : pack.versionLabel(), threshold, cascade, pct, unverified, overdue, watermark);
    }

    /** Small cells (1 to threshold-1) are withheld; zero is a true zero and is shown. */
    static Cell cell(String name, long value) { return cell(name, value, SUPPRESSION_THRESHOLD); }

    static Cell cell(String name, long value, int threshold) {
        boolean small = value > 0 && value < threshold;
        return new Cell(name, small ? null : value, small);
    }

    private RecordView record(Principal p, UUID id) {
        var head = db.query("select episode_id,pack_id,enrolment_ref,created_by from hiv_enrolment where tenant_id=? and record_id=?",
            (rs, i) -> new Object[] { rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4) }, p.scope().tenantId(), id);
        if (head.isEmpty()) throw new FoundationExceptions.Missing();
        UUID episodeId = (UUID) head.getFirst()[0], packId = (UUID) head.getFirst()[1];
        var ep = episodes.episodeFor(p, episodeId);
        var pack = packs.packFor(p, packId);
        List<MilestoneView> ms = db.query("select m.milestone_id,m.kind,m.source_evidence,m.result_code,m.occurred_on,m.actor,v.decision,v.actor from hiv_milestone m"
            + " left join hiv_milestone_verification v on v.tenant_id=m.tenant_id and v.milestone_id=m.milestone_id where m.tenant_id=? and m.record_id=? order by m.seq",
            (rs, i) -> new MilestoneView(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getTimestamp(5).toInstant(), rs.getString(6), rs.getString(7), rs.getString(8)), p.scope().tenantId(), id);
        String outcome = null;
        for (MilestoneView m : ms) if (m.kind().equals("OUTCOME") && "VERIFIED".equals(m.verification())) outcome = m.resultCode();
        var fu = db.query("select f.assignment_id,f.assignee,f.due_on,f.reason_code,f.actor,f.occurred_at from hiv_follow_up f where f.tenant_id=? and f.record_id=? order by f.seq desc limit 1",
            (rs, i) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2), rs.getDate(3).toLocalDate(), rs.getString(4), rs.getString(5), rs.getTimestamp(6).toInstant() }, p.scope().tenantId(), id);
        FollowUpView follow = null;
        if (!fu.isEmpty()) {
            Object[] o = fu.getFirst();
            Instant assignedAt = (Instant) o[5];
            boolean done = db.queryForObject("select count(*) from hiv_milestone where tenant_id=? and record_id=? and kind='FOLLOW_UP_VISIT' and recorded_at>=?", Long.class,
                p.scope().tenantId(), id, java.sql.Timestamp.from(assignedAt)) > 0;
            follow = new FollowUpView((UUID) o[0], (String) o[1], (LocalDate) o[2], (String) o[3], (String) o[4], done, !done && ((LocalDate) o[2]).isBefore(LocalDate.now()));
        }
        return new RecordView(id, (String) head.getFirst()[2], episodeId, ep.patientLink(), pack.programmeRef(), packId, pack.versionLabel(), ep.effectiveClassification(),
            "CONFIRMED".equals(ep.effectiveClassification()), outcome, ms, follow, (String) head.getFirst()[3], facilities.current(p, PROGRAMME_REF, id));
    }

    /** Aggregate CSV of the same suppressed report; audited as an export. No record-level or patient data leaves. */
    @Transactional
    public String exportCsv(Principal p) {
        Report r = report(p);
        List<List<Object>> rows = new ArrayList<>();
        for (Cell c : r.cascade()) rows.add(Arrays.asList("indicator", c.indicator(), ProgrammeCsv.cell(c.value(), c.suppressed())));
        rows.add(Arrays.asList("summary", "definitionVersion", r.definitionVersion()));
        rows.add(Arrays.asList("summary", "suppressedPercentOfTested", r.suppressedPercentOfTested()));
        rows.add(Arrays.asList("summary", "unverifiedMilestones", r.unverifiedMilestones()));
        rows.add(Arrays.asList("summary", "followUpOverdue", r.followUpOverdue()));
        rows.add(Arrays.asList("summary", "sourceWatermark", r.sourceWatermark()));
        audit.record(p, "HIV_EXPORT", "hiv_report", PROGRAMME_REF, PURPOSE_NAME, "EXPORTED");
        return ProgrammeCsv.of(List.of("section", "name", "value"), rows);
    }

    /** Facilities the caller may choose when placing a record; same grants as placing one. */
    @Transactional(readOnly = true)
    public List<ProgrammeFacility.Option> facilityOptions(Principal p, int page) {
        return facilities.options(p, gate.requireScopes(p, "HIV_FACILITIES", ENROL), page);
    }
}

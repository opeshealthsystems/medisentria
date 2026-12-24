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
 * MS-18 Noncommunicable diseases programme (ProgrammeEnrollment). Binding reuse decision: native, one shared governed programme engine, so this
 * composes the shared engines instead of holding its own rules: (1) no diagnosis is inferred here, from screening or anything else: an assigned
 * clinician enrols an episode the shared episode engine (MS-05) counts as CONFIRMED, with a care plan reference; a screening-only, suspected or
 * probable episode is refused; (2) the programme definition is the MS-35 pack ACTIVE for programme "ncd" today, and the enrolment keeps that
 * version; (3) monitoring entries are references to source evidence with coded results only (no values, no medicines, no doses) and only count
 * once a different person verifies them; (4) longitudinal case detail is restricted: the programme officer, or a clinician who enrolled the record
 * or holds its current follow-up; everyone else is refused and audited; (5) the adherence report suppresses small cells. Everything is append-only.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class NcdService {
    static final String PURPOSE_NAME = "ncd_programme";
    static final String PROGRAMME_REF = "ncd";
    static final Set<String> PURPOSE = Set.of(PURPOSE_NAME);
    static final int SUPPRESSION_THRESHOLD = com.opeshealth.medisentria.reporting.Disclosure.DEFAULT_THRESHOLD;
    static final Map<String, Set<String>> RESULTS = Map.of(
        "MONITORING_VISIT", Set.of("ATTENDED", "MISSED"),
        "BLOOD_PRESSURE_CONTROL", Set.of("CONTROLLED", "NOT_CONTROLLED"),
        "GLYCAEMIC_CONTROL", Set.of("CONTROLLED", "NOT_CONTROLLED"),
        "OUTCOME", Set.of("TRANSFERRED_OUT", "DIED", "LOST_TO_FOLLOW_UP", "DISCHARGED"));
    static final Set<String> REVIEW_DECISIONS = Set.of("VERIFIED", "REJECTED");
    static final Gate.Requirement OFFICER = Gate.Requirement.of(Set.of("ncd_officer"), PURPOSE, false);
    public static final Gate.Requirement ENROL = Gate.Requirement.of(Set.of("assigned_clinician"), PURPOSE, false);
    public static final Gate.Requirement RECORD = Gate.Requirement.of(Set.of("ncd_officer", "assigned_clinician"), PURPOSE, false);
    public static final Gate.Requirement VERIFY = Gate.Requirement.of(Set.of("assigned_clinician"), PURPOSE, false);
    public static final Gate.Requirement ASSIGN = OFFICER;
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("ncd_officer", "assigned_clinician"), PURPOSE, false);
    /** The officer identifies the cohort; clinicians see the same list so they can link a care plan. */
    public static final Gate.Requirement IDENTIFY = READ;
    public static final Gate.Requirement REPORT = READ;

    public record MonitoringView(UUID monitoringId, String kind, String sourceEvidence, String resultCode, Instant occurredOn, String actor, String verification, String verifiedBy) {}
    public record FollowUpView(UUID assignmentId, String assignee, LocalDate dueOn, String reasonCode, String actor, boolean done, boolean overdue) {}
    public record RecordView(UUID recordId, String enrolmentRef, String carePlanRef, UUID episodeId, String patientLink, String programmeRef, UUID packId, String policyVersion,
                             String caseClassification, boolean stillConfirmed, String latestOutcome, boolean active, List<MonitoringView> monitoring, FollowUpView followUp, String enrolledBy, String facilityRef) {}
    public record Eligible(UUID episodeId, String patientLink, String conditionCode) {}
    public record Cell(String indicator, Long value, boolean suppressed) {}
    public record Report(String programmeRef, String definitionVersion, int suppressionThreshold, List<Cell> cells, String followUpAdherencePercent,
                         long unverifiedMonitoring, Instant sourceWatermark, List<Cell> activeByCondition) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    private final EpisodeService episodes;
    private final PackService packs;
    private final ProgrammeFacility facilities;
    public NcdService(JdbcTemplate db, Gate gate, AuditService audit, EpisodeService episodes, PackService packs, ProgrammeFacility facilities) {
        this.facilities = facilities;
        this.db = db; this.gate = gate; this.audit = audit; this.episodes = episodes; this.packs = packs;
    }

    private RuntimeException reject(Principal p, String action, String type, Object id, String reason) {
        return gate.reject(p, action, type, String.valueOf(id), PURPOSE_NAME, reason);
    }

    // ------------------------------------------------------------------ cohort identification
    /** Confirmed episodes matching the active pack that are not yet enrolled: the authorised cohort awaiting a clinician's care plan. */
    @Transactional
    public List<Eligible> eligible(Principal p) {
        gate.require(p, "NCD_COHORT", IDENTIFY);
        List<Eligible> out = new ArrayList<>();
        for (PackService.PackView pack : activePacks(p))
        // Confirmation is derived by the episode engine, so it is checked batch by batch until enough are found; none is lost behind a cap.
        for (var e : ProgrammePaging.confirmed(db, p.scope().tenantId(), "select e.episode_id from disease_episode e where e.tenant_id=? and e.code_system=? and e.code_version=? and e.condition_code=?"
            + " and not exists (select 1 from ncd_enrolment r where r.tenant_id=e.tenant_id and r.episode_id=e.episode_id) order by e.opened_at desc, e.episode_id limit ? offset ?",
            List.of(p.scope().tenantId(), pack.codeSystem(), pack.codeVersion(), pack.diseaseCode()))) {
            out.add(new Eligible(e.episodeId(), e.patientLink(), e.conditionCode()));
        }
        audit.record(p, "NCD_COHORT", "ncd_cohort", PROGRAMME_REF, PURPOSE_NAME, "LISTED");
        return out;
    }

    /**
     * Several noncommunicable conditions: each has its own governed pack, programme "ncd" or "ncd-&lt;condition&gt;" (for example ncd-diabetes),
     * activated through the normal pack flow. The programme works over every pack active today.
     */
    List<PackService.PackView> activePacks(Principal p) {
        List<PackService.PackView> out = new ArrayList<>();
        for (String ref : db.queryForList("select distinct programme_ref from pk_pack where tenant_id=? and (programme_ref=? or programme_ref like ?) order by programme_ref",
            String.class, p.scope().tenantId(), PROGRAMME_REF, PROGRAMME_REF + "-%")) {
            PackService.PackView k = packs.activePackFor(p, ref, LocalDate.now());
            if (k != null) out.add(k);
        }
        return out;
    }

    // ------------------------------------------------------------------ enrolment (clinician links the care plan)
    @Transactional
    public RecordView enrol(Principal p, UUID recordId, UUID episodeId, String enrolmentRef, String carePlanRef) { return enrol(p, recordId, episodeId, enrolmentRef, carePlanRef, null); }

    @Transactional
    public RecordView enrol(Principal p, UUID recordId, UUID episodeId, String enrolmentRef, String carePlanRef, String facilityRef) {
        Set<String> scopes = gate.requireScopes(p, "NCD_ENROL", ENROL);
        Check.required(recordId, "recordId"); Check.required(episodeId, "episodeId");
        Check.match(enrolmentRef, Check.REF, "enrolmentRef"); Check.match(carePlanRef, Check.REF, "carePlanRef");
        var byId = db.query("select episode_id,enrolment_ref,care_plan_ref from ncd_enrolment where tenant_id=? and record_id=?",
            (rs, i) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3) }, p.scope().tenantId(), recordId);
        if (!byId.isEmpty()) {
            Object[] o = byId.getFirst();
            // A replay returns the record only to someone who may read it now (same rule as detail()).
            if (o[0].equals(episodeId) && o[1].equals(enrolmentRef) && o[2].equals(carePlanRef) && Objects.equals(facilities.current(p, PROGRAMME_REF, recordId), facilityRef)) return restricted(p, scopes, "NCD_ENROL", recordId);
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        if (!db.queryForList("select 1 from ncd_enrolment where tenant_id=? and (episode_id=? or enrolment_ref=?)", Integer.class, p.scope().tenantId(), episodeId, enrolmentRef).isEmpty())
            throw new FoundationExceptions.Conflict("NCD_ALREADY_ENROLLED");
        String fp = facilities.problem(p, scopes, facilityRef);
        if (fp != null) throw reject(p, "NCD_ENROL", "disease_episode", episodeId, fp);
        List<PackService.PackView> active = activePacks(p);
        if (active.isEmpty()) throw reject(p, "NCD_ENROL", "disease_episode", episodeId, "NCD_NO_ACTIVE_PACK");
        var e = episodes.episodeFor(p, episodeId);
        // Several conditions: the episode's exact code picks the condition's own active pack; no pack for that code, no enrolment.
        PackService.PackView pack = active.stream().filter(k -> e.codeSystem().equals(k.codeSystem()) && e.codeVersion().equals(k.codeVersion()) && e.conditionCode().equals(k.diseaseCode()))
            .findFirst().orElse(null);
        if (pack == null) throw reject(p, "NCD_ENROL", "disease_episode", episodeId, "NCD_PACK_MISMATCH");
        // No inferred diagnosis: a screening, suspected or probable result alone never enrols anyone.
        if (!"CONFIRMED".equals(e.effectiveClassification())) throw reject(p, "NCD_ENROL", "disease_episode", episodeId, "NCD_SCREENING_ONLY");
        db.update("insert into ncd_enrolment(tenant_id,record_id,episode_id,pack_id,enrolment_ref,care_plan_ref,created_by) values (?,?,?,?,?,?,?)",
            p.scope().tenantId(), recordId, episodeId, pack.packId(), enrolmentRef, carePlanRef, p.actor());
        if (facilityRef != null) facilities.place(p, PROGRAMME_REF, recordId, facilityRef);
        audit.record(p, "NCD_ENROL", "ncd_enrolment", recordId.toString(), PURPOSE_NAME, "ENROLLED");
        return record(p, recordId);
    }

    // ------------------------------------------------------------------ monitoring
    @Transactional
    public RecordView addMonitoring(Principal p, UUID recordId, UUID monitoringId, String kind, String sourceEvidence, String resultCode, Instant occurredOn) {
        Set<String> scopes = gate.requireScopes(p, "NCD_MONITORING", RECORD);
        Check.required(recordId, "recordId"); Check.required(monitoringId, "monitoringId"); Check.in(kind, RESULTS.keySet(), "kind");
        Check.match(sourceEvidence, Check.REF, "sourceEvidence"); Check.in(resultCode, RESULTS.get(kind), "resultCode"); Check.required(occurredOn, "occurredOn");
        RecordView v = restricted(p, scopes, "NCD_MONITORING", recordId);
        var existing = db.query("select record_id,kind,source_evidence,result_code,occurred_on from ncd_monitoring where tenant_id=? and monitoring_id=?",
            (rs, i) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getTimestamp(5).toInstant() }, p.scope().tenantId(), monitoringId);
        if (!existing.isEmpty()) {
            Object[] o = existing.getFirst();
            if (o[0].equals(recordId) && o[1].equals(kind) && o[2].equals(sourceEvidence) && o[3].equals(resultCode) && ((Instant) o[4]).toEpochMilli() == occurredOn.toEpochMilli()) return v;
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        if (occurredOn.isAfter(Instant.now().plusSeconds(300))) throw reject(p, "NCD_MONITORING", "ncd_enrolment", recordId, "FUTURE_DATE");
        if (v.latestOutcome() != null) throw reject(p, "NCD_MONITORING", "ncd_enrolment", recordId, "NCD_RECORD_CLOSED");
        db.update("insert into ncd_monitoring(tenant_id,monitoring_id,record_id,kind,source_evidence,result_code,occurred_on,actor) values (?,?,?,?,?,?,?,?)",
            p.scope().tenantId(), monitoringId, recordId, kind, sourceEvidence, resultCode, java.sql.Timestamp.from(occurredOn.truncatedTo(java.time.temporal.ChronoUnit.MICROS)), p.actor());
        audit.record(p, "NCD_MONITORING", "ncd_enrolment", recordId.toString(), PURPOSE_NAME, kind);
        return record(p, recordId);
    }

    /** A different assigned clinician checks the entry against its source evidence. Only verified entries count. */
    @Transactional
    public RecordView verifyMonitoring(Principal p, UUID recordId, UUID monitoringId, String decision, String reasonCode) {
        Set<String> scopes = gate.requireScopes(p, "NCD_VERIFY", VERIFY);
        Check.required(recordId, "recordId"); Check.required(monitoringId, "monitoringId"); Check.in(decision, REVIEW_DECISIONS, "decision"); Check.match(reasonCode, Check.CODE, "reasonCode");
        RecordView v = restricted(p, scopes, "NCD_VERIFY", recordId);
        MonitoringView m = v.monitoring().stream().filter(x -> x.monitoringId().equals(monitoringId)).findFirst().orElseThrow(FoundationExceptions.Missing::new);
        if (m.verification() != null) {
            String prior = db.queryForObject("select reason_code from ncd_monitoring_review where tenant_id=? and monitoring_id=?", String.class, p.scope().tenantId(), monitoringId);
            if (m.verification().equals(decision) && reasonCode.equals(prior) && p.actor().equals(m.verifiedBy())) return v;
            throw new FoundationExceptions.Conflict("NCD_ALREADY_REVIEWED");
        }
        if (m.actor().equals(p.actor())) throw reject(p, "NCD_VERIFY", "ncd_monitoring", monitoringId, "SELF_VERIFY");
        db.update("insert into ncd_monitoring_review(tenant_id,monitoring_id,decision,reason_code,actor) values (?,?,?,?,?)", p.scope().tenantId(), monitoringId, decision, reasonCode, p.actor());
        audit.record(p, "NCD_VERIFY", "ncd_monitoring", monitoringId.toString(), PURPOSE_NAME, decision);
        return record(p, recordId);
    }

    // ------------------------------------------------------------------ follow-up
    @Transactional
    public RecordView assignFollowUp(Principal p, UUID recordId, UUID assignmentId, String assignee, LocalDate dueOn, String reasonCode) {
        Set<String> scopes = gate.requireScopes(p, "NCD_FOLLOW_UP_ASSIGN", ASSIGN);
        Check.required(recordId, "recordId"); Check.required(assignmentId, "assignmentId"); Check.match(assignee, Check.OPAQUE, "assignee");
        Check.required(dueOn, "dueOn"); Check.match(reasonCode, Check.CODE, "reasonCode");
        RecordView v = record(p, recordId);
        if (!Gate.covers(scopes, v.facilityRef())) throw gate.outOfScope(p, "NCD_FOLLOW_UP_ASSIGN", "ncd_enrolment", recordId.toString(), PURPOSE_NAME);
        var existing = db.query("select record_id,assignee,due_on,reason_code from ncd_follow_up where tenant_id=? and assignment_id=?",
            (rs, i) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2), rs.getDate(3).toLocalDate(), rs.getString(4) }, p.scope().tenantId(), assignmentId);
        if (!existing.isEmpty()) {
            Object[] o = existing.getFirst();
            if (o[0].equals(recordId) && o[1].equals(assignee) && o[2].equals(dueOn) && o[3].equals(reasonCode)) return v;
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        if (dueOn.isBefore(LocalDate.now())) throw reject(p, "NCD_FOLLOW_UP_ASSIGN", "ncd_enrolment", recordId, "NCD_DUE_DATE_PAST");
        if (v.latestOutcome() != null) throw reject(p, "NCD_FOLLOW_UP_ASSIGN", "ncd_enrolment", recordId, "NCD_RECORD_CLOSED");
        if (assignee.equals(p.actor())) throw reject(p, "NCD_FOLLOW_UP_ASSIGN", "ncd_enrolment", recordId, "NCD_SELF_ASSIGNMENT");
        if (!hasClinicianGrant(p, assignee, v.facilityRef())) throw reject(p, "NCD_FOLLOW_UP_ASSIGN", "ncd_enrolment", recordId, "NCD_ASSIGNEE_NOT_AUTHORISED");
        db.update("insert into ncd_follow_up(tenant_id,assignment_id,record_id,assignee,due_on,reason_code,actor) values (?,?,?,?,?,?,?)",
            p.scope().tenantId(), assignmentId, recordId, assignee, java.sql.Date.valueOf(dueOn), reasonCode, p.actor());
        audit.record(p, "NCD_FOLLOW_UP_ASSIGN", "ncd_enrolment", recordId.toString(), PURPOSE_NAME, "ASSIGNED");
        return record(p, recordId);
    }

    private boolean hasClinicianGrant(Principal p, String subject, String facilityRef) {
        return !db.queryForList("select 1 from access_grant g where g.tenant_id=? and g.subject=? and g.role='assigned_clinician' and g.purpose=? and (g.resource_scope='tenant' or g.resource_scope=?) and g.valid_from<=clock_timestamp() and g.valid_to>clock_timestamp()"
            + " and exists(select 1 from access_grant_event e where e.tenant_id=g.tenant_id and e.grant_id=g.grant_id and e.state='APPROVED')"
            + " and not exists(select 1 from access_grant_event e where e.tenant_id=g.tenant_id and e.grant_id=g.grant_id and e.state in ('REVOKED','REJECTED'))",
            Integer.class, p.scope().tenantId(), subject, PURPOSE_NAME, facilityRef == null ? "tenant" : facilityRef).isEmpty();
    }

    // ------------------------------------------------------------------ reads
    @Transactional
    public RecordView detail(Principal p, UUID recordId) {
        Set<String> scopes = gate.requireScopes(p, "NCD_READ", READ);
        RecordView v = restricted(p, scopes, "NCD_READ", recordId);
        audit.record(p, "NCD_READ", "ncd_enrolment", recordId.toString(), PURPOSE_NAME, "VIEWED");
        return v;
    }

    /** The officer sees the programme's records; a clinician sees only the records assigned to them. */
    @Transactional
    public List<RecordView> list(Principal p) { return list(p, 0); }

    /** One page. Facility scope and the officer-or-assigned rule are SQL predicates applied before the limit, so a visible record is never cut off. */
    @Transactional
    public List<RecordView> list(Principal p, int page) { return list(p, page, null, null, null); }

    /** The same list narrowed for work (see {@link ProgrammePaging#narrowed}) and in smaller pages; both apply in SQL before the limit. */
    @Transactional
    public List<RecordView> list(Principal p, int page, String show, String search, Integer limit) {
        Set<String> scopes = gate.requireScopes(p, "NCD_LIST", READ);
        Object[] sa = ProgrammePaging.scopeArgs(scopes), oa = ProgrammePaging.scopeArgs(gate.heldScopes(p, OFFICER));
        String fac = ProgrammePaging.placed(PROGRAMME_REF), w = ProgrammePaging.show(show), like = ProgrammePaging.like(search);
        int size = ProgrammePaging.size(limit);
        List<RecordView> out = db.queryForList("select r.record_id from ncd_enrolment r where r.tenant_id=? and (? or " + fac + " = any(?))"
            + " and ((? or " + fac + " = any(?)) or r.created_by=?"
            + " or (select f.assignee from ncd_follow_up f where f.tenant_id=r.tenant_id and f.record_id=r.record_id order by f.seq desc limit 1)=?)"
            + ProgrammePaging.narrowed("ncd_monitoring", "ncd_monitoring_review", "monitoring_id", "ncd_follow_up", "v.decision='VERIFIED' and m.kind='MONITORING_VISIT' and m.result_code='ATTENDED' and m.occurred_on>=f.occurred_at")
            + " order by r.created_at desc, r.record_id limit ? offset ?",
            UUID.class, p.scope().tenantId(), sa[0], sa[1], oa[0], oa[1], p.actor(), p.actor(), w, w, w, w, w, like, like, size, ProgrammePaging.offset(page, size)).stream()
            .map(id -> record(p, id)).toList();
        audit.record(p, "NCD_LIST", "ncd_enrolment", PROGRAMME_REF, PURPOSE_NAME, "LISTED");
        return out;
    }

    /** A generated identifier in the order Java compares it (two signed halves), so a tie between two checks at the same moment is broken the same way everywhere. */
    private static String half(int from) { return "('x'||substr(replace(m.monitoring_id::text,'-','')," + from + ",16))::bit(64)::bigint desc"; }
    /**
     * One row for each condition with every figure of the report (binds: tenant, today, tenant three times, then the facility scope). Entries awaiting verification count for every record in scope, the rest only for
     * active ones (confirmed, no verified outcome). A follow-up is done once a verified attended visit took place on or after its assignment. {@link #record} and {@link #followUps} say the same for one record:
     * keep in step, the comparison test checks both.
     */
    private static final String FIGURES = "with ms as (select m.record_id,count(*) filter (where v.decision is null) as unverified,bool_or(v.decision='VERIFIED' and m.kind='OUTCOME') as ended,"
        + "(array_agg(m.result_code order by m.occurred_on desc," + half(1) + "," + half(17) + ") filter (where v.decision='VERIFIED' and m.kind in ('BLOOD_PRESSURE_CONTROL','GLYCAEMIC_CONTROL')))[1] as control,"
        + "max(m.occurred_on) filter (where v.decision='VERIFIED' and m.kind='MONITORING_VISIT' and m.result_code='ATTENDED') as visited"
        + " from ncd_monitoring m left join ncd_monitoring_review v on v.tenant_id=m.tenant_id and v.monitoring_id=m.monitoring_id where m.tenant_id=? group by m.record_id),"
        + " fu as (select f.record_id,count(*) filter (where ms.visited>=f.occurred_at) as attended,count(*) filter (where f.due_on<?::date and (ms.visited is null or ms.visited<f.occurred_at)) as overdue"
        + " from ncd_follow_up f left join ms on ms.record_id=f.record_id where f.tenant_id=? group by f.record_id)"
        + " select c.condition_code,count(*) filter (where c.active),count(*) filter (where c.active and c.control='CONTROLLED'),coalesce(sum(c.attended) filter (where c.active),0),coalesce(sum(c.overdue) filter (where c.active),0),coalesce(sum(c.unverified),0)"
        + " from (select e.condition_code,(coalesce(x.effective='CONFIRMED',false) and not coalesce(ms.ended,false)) as active,ms.control,ms.unverified,fu.attended,fu.overdue"
        + " from " + EpisodeService.states("select tenant_id,episode_id from ncd_enrolment where tenant_id=?") + " x join ncd_enrolment r on r.tenant_id=x.tenant_id and r.episode_id=x.episode_id"
        + " join disease_episode e on e.tenant_id=r.tenant_id and e.episode_id=r.episode_id left join ms on ms.record_id=r.record_id left join fu on fu.record_id=r.record_id"
        + " where r.tenant_id=? and (? or " + ProgrammePaging.placed(PROGRAMME_REF) + " = any(?))) c group by c.condition_code";

    @Transactional
    public Report report(Principal p) {
        Set<String> scopes = gate.requireScopes(p, "NCD_REPORT", REPORT);
        long[] n = new long[5]; // active, controlled at the latest verified check, follow-ups attended, follow-ups overdue, entries awaiting verification
        Map<String, Long> byCondition = new TreeMap<>();
        UUID t = p.scope().tenantId();
        Object[] sa = ProgrammePaging.scopeArgs(scopes);
        com.opeshealth.medisentria.foundation.WholeTable.read(db, () -> { db.query(FIGURES, rs -> {
            for (int i = 0; i < n.length; i++) n[i] += rs.getLong(i + 2);
            if (rs.getLong(2) > 0) byCondition.merge(rs.getString(1), rs.getLong(2), Long::sum);
        }, t, java.sql.Date.valueOf(LocalDate.now()), t, t, t, sa[0], sa[1]); return true; });
        long activeCohort = n[0], controlled = n[1], attended = n[2], overdue = n[3], due = attended + overdue, unverified = n[4];
        Instant watermark = db.queryForObject("select greatest((select max(created_at) from ncd_enrolment where tenant_id=?),(select max(recorded_at) from ncd_monitoring where tenant_id=?),(select max(occurred_at) from ncd_follow_up where tenant_id=?))",
            (rs, i) -> rs.getTimestamp(1) == null ? null : rs.getTimestamp(1).toInstant(), t, t, t);
        for (PackService.PackView k : activePacks(p)) byCondition.putIfAbsent(k.diseaseCode(), 0L);
        PackService.PackView pack = packs.activePackFor(p, PROGRAMME_REF, LocalDate.now());
        int threshold = Settings.smallCountThreshold(db, t);
        List<Cell> byConditionCells = conditionCells(byCondition, threshold);
        Cell total = cell("ACTIVE_COHORT", activeCohort, threshold);
        // The total minus the shown condition cells is the sum of the withheld ones; with only primary small cells withheld it can pin them down (3 x 4 = 12).
        if (!total.suppressed() && totalRevealsWithheld(byCondition, byConditionCells, threshold)) total = new Cell("ACTIVE_COHORT", null, true);
        List<Cell> cells = new ArrayList<>(List.of(total, cell("LATEST_CONTROL_VERIFIED_CONTROLLED", controlled, threshold)));
        cells.addAll(followUpCells(due, attended, overdue, threshold));
        cells = List.copyOf(cells);
        // Missing is never zero: no due follow-up gives no adherence figure; a withheld cell gives none either, since a percentage would reveal it.
        String pct = cells.get(2).suppressed() || cells.get(3).suppressed() || due == 0 ? null : String.format(Locale.ROOT, "%.1f", 100.0 * attended / due);
        audit.record(p, "NCD_REPORT", "ncd_report", PROGRAMME_REF, PURPOSE_NAME, "GENERATED");
        return new Report(PROGRAMME_REF, pack == null ? null : pack.versionLabel(), threshold, cells, pct, unverified, watermark, byConditionCells);
    }

    /** Active cohort per condition. The per-condition cells add up to the total, so one withheld cell is protected by also withholding the next smallest non-zero one. */
    static List<Cell> conditionCells(Map<String, Long> byCondition) { return conditionCells(byCondition, SUPPRESSION_THRESHOLD); }

    static List<Cell> conditionCells(Map<String, Long> byCondition, int threshold) {
        List<Cell> g = new ArrayList<>(byCondition.entrySet().stream().map(x -> cell(x.getKey(), x.getValue(), threshold)).toList());
        if (g.stream().filter(Cell::suppressed).count() == 1) {
            g.stream().filter(c -> !c.suppressed() && c.value() > 0).min(Comparator.comparing(Cell::value)).ifPresent(c -> g.set(g.indexOf(c), new Cell(c.indicator(), null, true)));
        }
        return List.copyOf(g);
    }

    /** True when every withheld condition cell is a primary small cell (no complementary cell among them), so the published total would let them be reconstructed. */
    static boolean totalRevealsWithheld(Map<String, Long> byCondition, List<Cell> conditionCells) { return totalRevealsWithheld(byCondition, conditionCells, SUPPRESSION_THRESHOLD); }

    static boolean totalRevealsWithheld(Map<String, Long> byCondition, List<Cell> conditionCells, int threshold) {
        List<Cell> withheld = conditionCells.stream().filter(Cell::suppressed).toList();
        return !withheld.isEmpty() && withheld.stream().allMatch(c -> byCondition.get(c.indicator()) < threshold);
    }

    static MonitoringView latestVerifiedControl(List<MonitoringView> ms) {
        return ms.stream()
            .filter(m -> "VERIFIED".equals(m.verification()) && (m.kind().equals("BLOOD_PRESSURE_CONTROL") || m.kind().equals("GLYCAEMIC_CONTROL")))
            .max(Comparator.comparing(MonitoringView::occurredOn).thenComparing(MonitoringView::monitoringId)).orElse(null);
    }

    /** due = attended + overdue, so the three are disclosed together: if any is withheld, every non-zero one is withheld (complementary suppression). */
    static List<Cell> followUpCells(long due, long attended, long overdue) { return followUpCells(due, attended, overdue, SUPPRESSION_THRESHOLD); }

    static List<Cell> followUpCells(long due, long attended, long overdue, int threshold) {
        List<Cell> g = List.of(cell("FOLLOW_UP_DUE", due, threshold), cell("FOLLOW_UP_ATTENDED", attended, threshold), cell("FOLLOW_UP_OVERDUE", overdue, threshold));
        if (g.stream().noneMatch(Cell::suppressed)) return g;
        return g.stream().map(c -> c.suppressed() || c.value() == 0 ? c : new Cell(c.indicator(), null, true)).toList();
    }

    /** Small cells (1 to threshold-1) are withheld; zero is a true zero and is shown. */
    static Cell cell(String name, long value) { return cell(name, value, SUPPRESSION_THRESHOLD); }

    static Cell cell(String name, long value, int threshold) {
        boolean small = value > 0 && value < threshold;
        return new Cell(name, small ? null : value, small);
    }

    /** Longitudinal detail: officer, or a clinician who enrolled the record or holds its current follow-up. Others are refused and audited. */
    private RecordView restricted(Principal p, Set<String> scopes, String action, UUID recordId) {
        RecordView v = record(p, recordId);
        if (!Gate.covers(scopes, v.facilityRef())) throw gate.outOfScope(p, action, "ncd_enrolment", recordId.toString(), PURPOSE_NAME); // outside the caller's facility grants
        if (gate.canAt(p, OFFICER, v.facilityRef()) || assigned(p, v)) return v;
        throw gate.deny(p, action, "ncd_enrolment:" + recordId, "NCD_NOT_ASSIGNED", PURPOSE_NAME);
    }

    private static boolean assigned(Principal p, RecordView v) {
        return p.actor().equals(v.enrolledBy()) || (v.followUp() != null && p.actor().equals(v.followUp().assignee()));
    }

    private List<FollowUpView> followUps(Principal p, UUID id) {
        UUID t = p.scope().tenantId();
        return db.query("select f.assignment_id,f.assignee,f.due_on,f.reason_code,f.actor,f.occurred_at from ncd_follow_up f where f.tenant_id=? and f.record_id=? order by f.seq",
            (rs, i) -> {
                Instant assignedAt = rs.getTimestamp(6).toInstant();
                LocalDate dueOn = rs.getDate(3).toLocalDate();
                // Done once a verified attended visit took place (occurred_on) on or after the assignment; a late entry of an earlier visit does not count.
                boolean done = db.queryForObject("select count(*) from ncd_monitoring m join ncd_monitoring_review r on r.tenant_id=m.tenant_id and r.monitoring_id=m.monitoring_id and r.decision='VERIFIED'"
                    + " where m.tenant_id=? and m.record_id=? and m.kind='MONITORING_VISIT' and m.result_code='ATTENDED' and m.occurred_on>=?", Long.class, t, id, java.sql.Timestamp.from(assignedAt)) > 0;
                return new FollowUpView(rs.getObject(1, UUID.class), rs.getString(2), dueOn, rs.getString(4), rs.getString(5), done, !done && dueOn.isBefore(LocalDate.now()));
            }, t, id);
    }

    private RecordView record(Principal p, UUID id) {
        var head = db.query("select episode_id,pack_id,enrolment_ref,care_plan_ref,created_by from ncd_enrolment where tenant_id=? and record_id=?",
            (rs, i) -> new Object[] { rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getString(5) }, p.scope().tenantId(), id);
        if (head.isEmpty()) throw new FoundationExceptions.Missing();
        Object[] h = head.getFirst();
        UUID episodeId = (UUID) h[0], packId = (UUID) h[1];
        var ep = episodes.episodeFor(p, episodeId);
        var pack = packs.packFor(p, packId);
        List<MonitoringView> ms = db.query("select m.monitoring_id,m.kind,m.source_evidence,m.result_code,m.occurred_on,m.actor,v.decision,v.actor from ncd_monitoring m"
            + " left join ncd_monitoring_review v on v.tenant_id=m.tenant_id and v.monitoring_id=m.monitoring_id where m.tenant_id=? and m.record_id=? order by m.seq",
            (rs, i) -> new MonitoringView(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getTimestamp(5).toInstant(), rs.getString(6), rs.getString(7), rs.getString(8)), p.scope().tenantId(), id);
        String outcome = null;
        for (MonitoringView m : ms) if (m.kind().equals("OUTCOME") && "VERIFIED".equals(m.verification())) outcome = m.resultCode();
        List<FollowUpView> fus = followUps(p, id);
        boolean confirmed = "CONFIRMED".equals(ep.effectiveClassification());
        return new RecordView(id, (String) h[2], (String) h[3], episodeId, ep.patientLink(), pack.programmeRef(), packId, pack.versionLabel(), ep.effectiveClassification(),
            confirmed, outcome, confirmed && outcome == null, ms, fus.isEmpty() ? null : fus.getLast(), (String) h[4], facilities.current(p, PROGRAMME_REF, id));
    }

    /** Aggregate CSV of the same suppressed report; audited as an export. No record-level or patient data leaves. */
    @Transactional
    public String exportCsv(Principal p) {
        Report r = report(p);
        List<List<Object>> rows = new ArrayList<>();
        for (Cell c : r.cells()) rows.add(Arrays.asList("indicator", c.indicator(), ProgrammeCsv.cell(c.value(), c.suppressed())));
        for (Cell c : r.activeByCondition()) rows.add(Arrays.asList("condition", c.indicator(), ProgrammeCsv.cell(c.value(), c.suppressed())));
        rows.add(Arrays.asList("summary", "definitionVersion", r.definitionVersion()));
        rows.add(Arrays.asList("summary", "followUpAdherencePercent", r.followUpAdherencePercent()));
        rows.add(Arrays.asList("summary", "unverifiedMonitoring", r.unverifiedMonitoring()));
        rows.add(Arrays.asList("summary", "sourceWatermark", r.sourceWatermark()));
        audit.record(p, "NCD_EXPORT", "ncd_report", PROGRAMME_REF, PURPOSE_NAME, "EXPORTED");
        return ProgrammeCsv.of(List.of("section", "name", "value"), rows);
    }

    /** Facilities the caller may choose when placing a record; same grants as placing one. */
    @Transactional(readOnly = true)
    public List<ProgrammeFacility.Option> facilityOptions(Principal p, int page) {
        return facilities.options(p, gate.requireScopes(p, "NCD_FACILITIES", ENROL), page);
    }
}

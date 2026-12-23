package com.opeshealth.medisentria.surveillance;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * MS-13 vaccine safety and adverse events (AEFI). Invariants: (1) temporal association is not proof of causality: the report keeps `association` (what is known about timing) apart from
 * `causality`, which is empty until an assessor records an assessment with a recognised category, and nothing in the record says an event was "caused by" a vaccine before then; (2) the
 * treating clinician gives immediate care outside this system: serious or urgent reports carry an urgent-care notice and nothing here delays or replaces care (no step blocks on another);
 * (3) the person who submitted or triaged a report can never be its assessor; (4) an official outcome update is a new event, never an overwrite; (5) an exposure is a vaccination dose
 * (imm_dose, by id) or explicitly unknown, never a guess. Status is derived from append-only events. Gap: the assignee is not checked against the safety_assessor grant at assignment time
 * (the assessment itself is gated on the role) and there is no external pharmacovigilance export.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class VaccineSafetyService {
    static final Set<String> PURPOSE = Set.of("vaccine_safety");
    public static final Gate.Requirement SUBMIT = Gate.Requirement.of(Set.of("safety_reporter"), PURPOSE, false);
    public static final Gate.Requirement TRIAGE = Gate.Requirement.of(Set.of("safety_reporter", "government_reviewer"), PURPOSE, false);
    public static final Gate.Requirement ASSIGN = Gate.Requirement.of(Set.of("government_reviewer"), PURPOSE, false);
    public static final Gate.Requirement ASSESS = Gate.Requirement.of(Set.of("safety_assessor"), PURPOSE, false);
    public static final Gate.Requirement OUTCOME = Gate.Requirement.of(Set.of("safety_assessor", "government_reviewer"), PURPOSE, false);
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("safety_reporter", "safety_assessor", "clinical_reviewer", "government_reviewer"), PURPOSE, false);

    static final Set<String> CAUSALITY = Set.of("CONSISTENT_WITH_VACCINE", "INDETERMINATE", "COINCIDENTAL", "UNCLASSIFIABLE");
    static final Set<String> OUTCOMES = Set.of("RECOVERED", "RECOVERING", "NOT_RECOVERED", "SEQUELAE", "DIED", "UNKNOWN");

    public record OutcomeEvent(UUID outcomeId, String outcome, String reviewRef, String actor, Instant at) {}
    /** causality is "NOT_ASSESSED" until an assessment exists; association is only ever temporal or unknown. urgentCare is true for serious events and urgent triage. */
    public record ReportView(UUID reportId, String reportRef, String patientLink, String exposure, UUID doseId, String vaccineCode, Instant doseAdministeredAt, Instant onsetTime, Long hoursFromDoseToOnset,
        String eventCode, String seriousness, String association, String causality, String status, String urgency, boolean urgentCare, String submittedBy, String triagedBy, String assessor,
        String assessedBy, String reviewRef, Instant assessedAt, String officialOutcome, List<OutcomeEvent> outcomes, Instant createdAt) {}
    public record Row(String seriousness, String status, long reports) {}
    /** meanHoursToAssessment is null (not zero) when no report has been assessed yet. */
    public record Report(long reports, long serious, long nonSerious, long unknownExposure, long awaitingAssessment, long urgentAwaitingAssessment, long assessed, Double meanHoursToAssessment, List<Row> byStatus) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    public VaccineSafetyService(JdbcTemplate db, Gate gate, AuditService audit) { this.db = db; this.gate = gate; this.audit = audit; }

    private static boolean same(Instant a, Instant b) { return a.truncatedTo(ChronoUnit.MICROS).equals(b.truncatedTo(ChronoUnit.MICROS)); }

    private ReportView view(Principal p, UUID id) {
        UUID t = p.scope().tenantId();
        var r = db.query("select r.report_ref,r.patient_link,r.exposure,r.dose_id,r.vaccine_code,d.administered_at,r.onset_time,r.event_code,r.seriousness,r.association,r.submitted_by,r.created_at"
            + " from aefi_report r left join imm_dose d on d.tenant_id=r.tenant_id and d.dose_id=r.dose_id where r.tenant_id=? and r.report_id=?", (rs, n) -> new Object[] {
                rs.getString(1), rs.getString(2), rs.getString(3), rs.getObject(4, UUID.class), rs.getString(5), rs.getTimestamp(6) == null ? null : rs.getTimestamp(6).toInstant(), rs.getTimestamp(7).toInstant(),
                rs.getString(8), rs.getString(9), rs.getString(10), rs.getString(11), rs.getTimestamp(12).toInstant() }, t, id);
        if (r.isEmpty()) throw new FoundationExceptions.Missing();
        Object[] o = r.getFirst();
        var tri = db.query("select urgency,actor from aefi_triage where tenant_id=? and report_id=?", (rs, n) -> new String[] { rs.getString(1), rs.getString(2) }, t, id);
        var asg = db.queryForList("select assessor from aefi_assignment where tenant_id=? and report_id=?", String.class, t, id);
        var ass = db.query("select causality,review_ref,actor,occurred_at from aefi_assessment where tenant_id=? and report_id=?", (rs, n) -> new Object[] { rs.getString(1), rs.getString(2), rs.getString(3), rs.getTimestamp(4).toInstant() }, t, id);
        var outs = db.query("select outcome_id,outcome,review_ref,actor,occurred_at from aefi_outcome where tenant_id=? and report_id=? order by seq",
            (rs, n) -> new OutcomeEvent(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getTimestamp(5).toInstant()), t, id);
        Instant onset = (Instant) o[6], dose = (Instant) o[5];
        String urgency = tri.isEmpty() ? null : tri.getFirst()[0];
        String status = !outs.isEmpty() ? "OUTCOME_RECORDED" : !ass.isEmpty() ? "ASSESSED" : !asg.isEmpty() ? "ASSIGNED" : !tri.isEmpty() ? "TRIAGED" : "SUBMITTED";
        boolean urgent = "SERIOUS".equals(o[8]) || "URGENT".equals(urgency);
        return new ReportView(id, (String) o[0], (String) o[1], (String) o[2], (UUID) o[3], (String) o[4], dose, onset, dose == null ? null : Duration.between(dose, onset).toHours(), (String) o[7], (String) o[8], (String) o[9],
            ass.isEmpty() ? "NOT_ASSESSED" : (String) ass.getFirst()[0], status, urgency, urgent, (String) o[10], tri.isEmpty() ? null : tri.getFirst()[1], asg.isEmpty() ? null : asg.getFirst(),
            ass.isEmpty() ? null : (String) ass.getFirst()[2], ass.isEmpty() ? null : (String) ass.getFirst()[1], ass.isEmpty() ? null : (Instant) ass.getFirst()[3],
            outs.isEmpty() ? null : outs.getLast().outcome(), outs, (Instant) o[11]);
    }

    /**
     * Submits an adverse event. The exposure is stated explicitly: LINKED_DOSE with the id of an imm_dose in this tenant (not voided; onset cannot precede the dose), or UNKNOWN with no dose and no
     * vaccine. Submission never waits on any other step: urgent care is the clinician's business outside the system.
     */
    @Transactional
    public ReportView submit(Principal p, UUID reportId, String reportRef, String patientLink, String exposure, UUID doseId, Instant onsetTime, String eventCode, String seriousness) {
        gate.require(p, "AEFI_SUBMIT", SUBMIT);
        Check.required(reportId, "reportId"); Check.match(reportRef, Check.CODE, "reportRef"); Check.match(patientLink, Check.OPAQUE, "patientLink");
        Check.in(exposure, Set.of("LINKED_DOSE", "UNKNOWN"), "exposure"); Check.required(onsetTime, "onsetTime"); Check.match(eventCode, Check.CODE, "eventCode"); Check.in(seriousness, Set.of("SERIOUS", "NON_SERIOUS"), "seriousness");
        boolean linked = exposure.equals("LINKED_DOSE");
        if (linked != (doseId != null)) throw new IllegalArgumentException("Invalid doseId");
        UUID t = p.scope().tenantId();
        var prior = db.query("select report_ref,patient_link,exposure,dose_id,onset_time,event_code,seriousness from aefi_report where tenant_id=? and report_id=?",
            (rs, n) -> new Object[] { rs.getString(1), rs.getString(2), rs.getString(3), rs.getObject(4, UUID.class), rs.getTimestamp(5).toInstant(), rs.getString(6), rs.getString(7) }, t, reportId);
        if (!prior.isEmpty()) {
            Object[] o = prior.getFirst();
            if (o[0].equals(reportRef) && o[1].equals(patientLink) && o[2].equals(exposure) && Objects.equals(o[3], doseId) && same((Instant) o[4], onsetTime) && o[5].equals(eventCode) && o[6].equals(seriousness)) return view(p, reportId);
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        if (!db.queryForList("select 1 from aefi_report where tenant_id=? and report_ref=?", Integer.class, t, reportRef).isEmpty()) throw new FoundationExceptions.Conflict("REPORT_REF_EXISTS");
        if (onsetTime.isAfter(Instant.now().plusSeconds(300))) throw gate.reject(p, "AEFI_SUBMIT", "aefi_report", reportId.toString(), "vaccine_safety", "ONSET_IN_FUTURE");
        String vaccine = null;
        if (linked) {
            var d = db.query("select d.vaccine_code,d.administered_at,exists(select 1 from imm_dose_void v where v.tenant_id=d.tenant_id and v.dose_id=d.dose_id) from imm_dose d where d.tenant_id=? and d.dose_id=?",
                (rs, n) -> new Object[] { rs.getString(1), rs.getTimestamp(2).toInstant(), rs.getBoolean(3) }, t, doseId);
            if (d.isEmpty()) throw new FoundationExceptions.Missing();
            if (Boolean.TRUE.equals(d.getFirst()[2])) throw gate.reject(p, "AEFI_SUBMIT", "aefi_report", reportId.toString(), "vaccine_safety", "DOSE_VOIDED");
            if (onsetTime.isBefore((Instant) d.getFirst()[1])) throw gate.reject(p, "AEFI_SUBMIT", "aefi_report", reportId.toString(), "vaccine_safety", "ONSET_BEFORE_EXPOSURE");
            vaccine = (String) d.getFirst()[0];
        }
        db.update("insert into aefi_report(tenant_id,report_id,report_ref,patient_link,exposure,dose_id,vaccine_code,onset_time,event_code,seriousness,association,submitted_by) values (?,?,?,?,?,?,?,?,?,?,?,?)",
            t, reportId, reportRef, patientLink, exposure, doseId, vaccine, Timestamp.from(onsetTime.truncatedTo(ChronoUnit.MICROS)), eventCode, seriousness, linked ? "TEMPORAL_ONLY" : "UNKNOWN_EXPOSURE", p.actor());
        audit.record(p, "AEFI_SUBMIT", "aefi_report", reportId.toString(), "vaccine_safety", "SUBMITTED");
        return view(p, reportId);
    }

    /** Records the urgency decision once. The person who triages can never later assess the same report. */
    @Transactional
    public ReportView triage(Principal p, UUID id, String urgency, String reasonCode) {
        gate.require(p, "AEFI_TRIAGE", TRIAGE);
        Check.in(urgency, Set.of("URGENT", "ROUTINE"), "urgency"); Check.match(reasonCode, Check.CODE, "reasonCode");
        ReportView v = view(p, id);
        UUID t = p.scope().tenantId();
        if (v.urgency() != null) {
            var prior = db.queryForList("select reason_code from aefi_triage where tenant_id=? and report_id=?", String.class, t, id);
            if (v.urgency().equals(urgency) && prior.getFirst().equals(reasonCode)) return v;
            throw new FoundationExceptions.Conflict("ALREADY_TRIAGED");
        }
        db.update("insert into aefi_triage(tenant_id,report_id,urgency,reason_code,actor) values (?,?,?,?,?)", t, id, urgency, reasonCode, p.actor());
        audit.record(p, "AEFI_TRIAGE", "aefi_report", id.toString(), "vaccine_safety", "TRIAGED");
        return view(p, id);
    }

    /** Names the independent assessor. The submitter and the triager are refused. */
    @Transactional
    public ReportView assign(Principal p, UUID id, String assessor) {
        gate.require(p, "AEFI_ASSIGN", ASSIGN);
        Check.match(assessor, Check.OPAQUE, "assessor");
        ReportView v = view(p, id);
        if (v.assessor() != null) { if (v.assessor().equals(assessor)) return v; throw new FoundationExceptions.Conflict("ALREADY_ASSIGNED"); }
        if (v.triagedBy() == null) throw gate.reject(p, "AEFI_ASSIGN", "aefi_report", id.toString(), "vaccine_safety", "TRIAGE_REQUIRED");
        if (assessor.equals(v.submittedBy())) throw gate.reject(p, "AEFI_ASSIGN", "aefi_report", id.toString(), "vaccine_safety", "ASSESSOR_IS_SUBMITTER");
        if (assessor.equals(v.triagedBy())) throw gate.reject(p, "AEFI_ASSIGN", "aefi_report", id.toString(), "vaccine_safety", "ASSESSOR_IS_TRIAGER");
        db.update("insert into aefi_assignment(tenant_id,report_id,assessor,actor) values (?,?,?,?)", p.scope().tenantId(), id, assessor, p.actor());
        audit.record(p, "AEFI_ASSIGN", "aefi_report", id.toString(), "vaccine_safety", "ASSIGNED");
        return view(p, id);
    }

    /** Only the assigned assessor, who is neither the submitter nor the triager, sets causality, from the recognised category list. */
    @Transactional
    public ReportView assess(Principal p, UUID id, String causality, String reviewRef) {
        gate.require(p, "AEFI_ASSESS", ASSESS);
        Check.in(causality, CAUSALITY, "causality"); Check.match(reviewRef, Check.REF, "reviewRef");
        ReportView v = view(p, id);
        if (p.actor().equals(v.submittedBy())) throw gate.reject(p, "AEFI_ASSESS", "aefi_report", id.toString(), "vaccine_safety", "ASSESSOR_IS_SUBMITTER");
        if (p.actor().equals(v.triagedBy())) throw gate.reject(p, "AEFI_ASSESS", "aefi_report", id.toString(), "vaccine_safety", "ASSESSOR_IS_TRIAGER");
        if (v.assessor() == null) throw gate.reject(p, "AEFI_ASSESS", "aefi_report", id.toString(), "vaccine_safety", "ASSIGNMENT_REQUIRED");
        if (!p.actor().equals(v.assessor())) throw gate.reject(p, "AEFI_ASSESS", "aefi_report", id.toString(), "vaccine_safety", "NOT_ASSIGNED_ASSESSOR");
        if (v.assessedBy() != null) { if (v.causality().equals(causality) && v.reviewRef().equals(reviewRef)) return v; throw new FoundationExceptions.Conflict("ALREADY_ASSESSED"); }
        db.update("insert into aefi_assessment(tenant_id,report_id,causality,review_ref,actor) values (?,?,?,?,?)", p.scope().tenantId(), id, causality, reviewRef, p.actor());
        audit.record(p, "AEFI_ASSESS", "aefi_report", id.toString(), "vaccine_safety", "ASSESSED");
        return view(p, id);
    }

    /** Appends an official outcome event after assessment. The latest event is the current outcome; earlier ones stay in the history. */
    @Transactional
    public ReportView recordOutcome(Principal p, UUID id, UUID outcomeId, String outcome, String reviewRef) {
        gate.require(p, "AEFI_OUTCOME", OUTCOME);
        Check.required(outcomeId, "outcomeId"); Check.in(outcome, OUTCOMES, "outcome"); Check.match(reviewRef, Check.REF, "reviewRef");
        ReportView v = view(p, id);
        UUID t = p.scope().tenantId();
        var prior = db.query("select report_id,outcome,review_ref from aefi_outcome where tenant_id=? and outcome_id=?", (rs, n) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3) }, t, outcomeId);
        if (!prior.isEmpty()) { Object[] o = prior.getFirst(); if (o[0].equals(id) && o[1].equals(outcome) && o[2].equals(reviewRef)) return v; throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        if (v.assessedBy() == null) throw new FoundationExceptions.Conflict("INVALID_STATE_" + v.status());
        db.update("insert into aefi_outcome(tenant_id,outcome_id,report_id,outcome,review_ref,actor) values (?,?,?,?,?,?)", t, outcomeId, id, outcome, reviewRef, p.actor());
        audit.record(p, "AEFI_OUTCOME", "aefi_report", id.toString(), "vaccine_safety", "OUTCOME_RECORDED");
        return view(p, id);
    }

    @Transactional(readOnly = true)
    public ReportView detail(Principal p, UUID id) { gate.require(p, "AEFI_READ", READ); return view(p, id); }

    /** Every row, read page by page (reports and in-process callers); the web reads reportsPage. */
    @Transactional(readOnly = true)
    public List<ReportView> reports(Principal p) { return Keyset.all((c, n) -> reportsPage(p, c, n)); }

    @Transactional(readOnly = true)
    public Keyset.Page<ReportView> reportsPage(Principal p, String cursor, Integer limit) {
        gate.require(p, "AEFI_LIST", READ);
        return Keyset.ofIds(db, "aefi_report", "report_id", "created_at", "", p.scope().tenantId(), new Object[0], cursor, limit, i -> view(p, i));
    }

    /** Events by seriousness and status, and assessment latency (submission to assessment). Reports not yet assessed are counted apart and never averaged in as zero. */
    @Transactional(readOnly = true)
    public Report report(Principal p) {
        gate.require(p, "AEFI_REPORT", READ);
        UUID t = p.scope().tenantId();
        // Counted by the database: the register can hold far more reports than may be read one by one.
        String from = " from aefi_report r left join aefi_triage g on g.tenant_id=r.tenant_id and g.report_id=r.report_id left join aefi_assessment a on a.tenant_id=r.tenant_id and a.report_id=r.report_id where r.tenant_id=?";
        List<Row> rows = db.query("select seriousness,stage,count(*) from (select r.seriousness," + STAGE + " as stage" + from + ") x group by 1,2 order by seriousness collate \"C\",stage collate \"C\"", (rs, n) -> new Row(rs.getString(1), rs.getString(2), rs.getLong(3)), t);
        return db.queryForObject("select count(*),count(*) filter (where r.seriousness='SERIOUS'),count(*) filter (where r.seriousness='NON_SERIOUS'),count(*) filter (where r.exposure='UNKNOWN'),count(*) filter (where a.report_id is null),"
            + "count(*) filter (where a.report_id is null and (r.seriousness='SERIOUS' or g.urgency='URGENT')),count(a.report_id),avg(extract(epoch from (a.occurred_at-r.created_at))/3600.0)" + from,
            (rs, n) -> new Report(rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4), rs.getLong(5), rs.getLong(6), rs.getLong(7), rs.getLong(7) == 0 ? null : Math.round(rs.getDouble(8) * 100) / 100.0, rows), t);
    }
    /** The stage of one report (alias r), as view() derives it from the same events (g = triage, a = assessment). */
    private static final String STAGE = "case when exists(select 1 from aefi_outcome x where x.tenant_id=r.tenant_id and x.report_id=r.report_id) then 'OUTCOME_RECORDED' when a.report_id is not null then 'ASSESSED'"
        + " when exists(select 1 from aefi_assignment x where x.tenant_id=r.tenant_id and x.report_id=r.report_id) then 'ASSIGNED' when g.report_id is not null then 'TRIAGED' else 'SUBMITTED' end";
}

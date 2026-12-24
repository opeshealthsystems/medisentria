package com.opeshealth.medisentria.surveillance;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * MS-23 pharmacovigilance: suspected adverse drug reactions (ADR) and product quality complaints (QUALITY) for medicines, a medicine product reference (opaque ref with batch or lot, no stock
 * link), and signal review. Invariants: (1) temporal association is not proof of causality: `association` is kept apart from `finding`, which is empty until an independent assessor records
 * it; (2) the treating clinician gives immediate care outside this system, serious or urgent reports carry an urgent-care notice and no step blocks on another; (3) the submitter or triager
 * can never assess the same report; (4) an outcome update is a new event; (5) an exposure is a registered product (batch validated) or a medicine code with the batch explicitly unknown;
 * (6) a signal is raised for review only when an approved threshold (proposed and approved by different people, with step-up) is reached, counts distinct patients, is never a confirmed
 * safety conclusion and never a recall decision; (7) a regulatory submission is recorded only as an outbound record (RECORDED_NOT_SENT): nothing is transmitted. Gaps: the assignee is not
 * checked against the assessor grant at assignment (the assessment itself is), and the submission record is not yet linked to the exchange outbox (that needs a real authority contract).
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class PharmacovigilanceService {
    static final Set<String> PURPOSE = Set.of("pharmacovigilance");
    public static final Set<String> CONTRACTS = Set.of("v1");
    public static final Gate.Requirement REGISTER = Gate.Requirement.of(Set.of("pharmacovigilance_officer"), PURPOSE, false);
    public static final Gate.Requirement SUBMIT = Gate.Requirement.of(Set.of("pharmacovigilance_officer", "clinical_reviewer"), PURPOSE, false);
    public static final Gate.Requirement TRIAGE = Gate.Requirement.of(Set.of("pharmacovigilance_officer", "government_reviewer"), PURPOSE, false);
    public static final Gate.Requirement ASSIGN = Gate.Requirement.of(Set.of("government_reviewer"), PURPOSE, false);
    public static final Gate.Requirement ASSESS = Gate.Requirement.of(Set.of("safety_assessor"), PURPOSE, false);
    public static final Gate.Requirement OUTCOME = Gate.Requirement.of(Set.of("safety_assessor", "government_reviewer"), PURPOSE, false);
    public static final Gate.Requirement PROPOSE = Gate.Requirement.of(Set.of("pharmacovigilance_officer"), PURPOSE, false);
    public static final Gate.Requirement DECIDE = Gate.Requirement.of(Set.of("government_reviewer"), PURPOSE, true);
    public static final Gate.Requirement EVALUATE = Gate.Requirement.of(Set.of("pharmacovigilance_officer"), PURPOSE, false);
    public static final Gate.Requirement SIGNAL_REVIEW = Gate.Requirement.of(Set.of("government_reviewer"), PURPOSE, false);
    public static final Gate.Requirement AUTHORISE = Gate.Requirement.of(Set.of("government_reviewer"), PURPOSE, true);
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("pharmacovigilance_officer", "safety_assessor", "clinical_reviewer", "government_reviewer"), PURPOSE, false);

    static final Set<String> OUTCOMES = Set.of("RECOVERED", "RECOVERING", "NOT_RECOVERED", "SEQUELAE", "DIED", "UNKNOWN");

    public record ProductView(UUID productId, String productRef, String medicineCode, String batchRef, String registeredBy) {}
    public record OutcomeEvent(UUID outcomeId, String outcome, String reviewRef, String actor, Instant at) {}
    /** finding is "NOT_ASSESSED" until an assessment exists; association is only temporal (ADR) or not applicable (QUALITY). urgentCare is true for serious reports and urgent triage. */
    public record ReportView(UUID reportId, String reportRef, String reportType, String patientLink, String exposure, String productRef, String medicineCode, String batchRef, String reactionCode, String defectCode,
        Instant exposureStart, Instant onsetTime, String seriousness, String association, String finding, String status, String urgency, boolean urgentCare, String submittedBy, String triagedBy, String assessor,
        String assessedBy, String reviewRef, Instant assessedAt, String officialOutcome, List<OutcomeEvent> outcomes, Instant createdAt) {}
    public record ThresholdView(UUID thresholdId, String medicineCode, String reactionCode, int windowDays, int minPatients, String versionLabel, String state, String proposedBy) {}
    public record SubmissionView(UUID submissionId, String authorityRef, String contractVersion, String payloadHash, String approvalRef, String state, String recordedBy, Instant createdAt) {}
    public record EvaluationView(UUID evaluationId, UUID thresholdId, String medicineCode, String reactionCode, LocalDate asOf, LocalDate windowStart, int reportCount, int patientCount, int coincidentalExcluded,
        String outcome, String review, String reviewReason, String evaluatedBy, String note, SubmissionView submission, Instant createdAt) {}
    public record Row(String reportType, String status, long reports) {}
    /** meanHoursToAssessment is null (not zero) when nothing has been assessed. */
    public record Report(long reports, long adr, long quality, long serious, long awaitingAssessment, long urgentAwaitingAssessment, long assessed, Double meanHoursToAssessment, long signalsForReview,
        long signalsReviewed, long signalsInvestigated, long signalsDismissed, long submissionsRecorded, List<Row> byStatus) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    public PharmacovigilanceService(JdbcTemplate db, Gate gate, AuditService audit) { this.db = db; this.gate = gate; this.audit = audit; }

    private static boolean same(Instant a, Instant b) { return a == null ? b == null : b != null && a.truncatedTo(ChronoUnit.MICROS).equals(b.truncatedTo(ChronoUnit.MICROS)); }
    private static Timestamp ts(Instant i) { return i == null ? null : Timestamp.from(i.truncatedTo(ChronoUnit.MICROS)); }
    private static Instant inst(Timestamp t) { return t == null ? null : t.toInstant(); }
    static String sha256(String s) { try { StringBuilder b = new StringBuilder(); for (byte x : MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8))) b.append(String.format("%02x", x)); return b.toString(); } catch (Exception e) { throw new IllegalStateException(e); } }

    // ------------------------------------------------------------------ product reference
    private ProductView product(UUID t, UUID id) {
        var r = db.query("select product_ref,medicine_code,batch_ref,registered_by from pv_product where tenant_id=? and product_id=?", (rs, n) -> new ProductView(id, rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4)), t, id);
        if (r.isEmpty()) throw new FoundationExceptions.Missing();
        return r.getFirst();
    }

    /** Registers an opaque product reference with its medicine code and batch or lot. There is no stock-system link. */
    @Transactional
    public ProductView registerProduct(Principal p, UUID productId, String productRef, String medicineCode, String batchRef) {
        gate.require(p, "PV_PRODUCT_REGISTER", REGISTER);
        Check.required(productId, "productId"); Check.match(productRef, Check.REF, "productRef"); Check.match(medicineCode, Check.CODE, "medicineCode"); Check.match(batchRef, Check.REF, "batchRef");
        UUID t = p.scope().tenantId();
        var prior = db.query("select product_ref,medicine_code,batch_ref from pv_product where tenant_id=? and product_id=?", (rs, n) -> new String[] { rs.getString(1), rs.getString(2), rs.getString(3) }, t, productId);
        if (!prior.isEmpty()) { String[] o = prior.getFirst(); if (o[0].equals(productRef) && o[1].equals(medicineCode) && o[2].equals(batchRef)) return product(t, productId); throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        if (!db.queryForList("select 1 from pv_product where tenant_id=? and product_ref=?", Integer.class, t, productRef).isEmpty()) throw new FoundationExceptions.Conflict("PRODUCT_REF_EXISTS");
        db.update("insert into pv_product(tenant_id,product_id,product_ref,medicine_code,batch_ref,registered_by) values (?,?,?,?,?,?)", t, productId, productRef, medicineCode, batchRef, p.actor());
        audit.record(p, "PV_PRODUCT_REGISTER", "pv_product", productId.toString(), "pharmacovigilance", "REGISTERED");
        return product(t, productId);
    }

    /** Every row, read page by page (reports and in-process callers); the web reads productsPage. */
    @Transactional(readOnly = true)
    public List<ProductView> products(Principal p) { return Keyset.all((c, n) -> productsPage(p, c, n)); }

    @Transactional(readOnly = true)
    public Keyset.Page<ProductView> productsPage(Principal p, String cursor, Integer limit) {
        gate.require(p, "PV_PRODUCT_LIST", READ);
        UUID t = p.scope().tenantId();
        return Keyset.ofIds(db, "pv_product", "product_id", "created_at", "", t, new Object[0], cursor, limit, i -> product(t, i));
    }

    // ------------------------------------------------------------------ reports
    private ReportView view(Principal p, UUID id) {
        UUID t = p.scope().tenantId();
        var r = db.query("select r.report_ref,r.report_type,r.patient_link,r.exposure,pr.product_ref,r.medicine_code,r.batch_ref,r.reaction_code,r.defect_code,r.exposure_start,r.onset_time,r.seriousness,r.association,r.submitted_by,r.created_at"
            + " from pv_report r left join pv_product pr on pr.tenant_id=r.tenant_id and pr.product_id=r.product_id where r.tenant_id=? and r.report_id=?",
            (rs, n) -> new Object[] { rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8), rs.getString(9), inst(rs.getTimestamp(10)),
                rs.getTimestamp(11).toInstant(), rs.getString(12), rs.getString(13), rs.getString(14), rs.getTimestamp(15).toInstant() }, t, id);
        if (r.isEmpty()) throw new FoundationExceptions.Missing();
        Object[] o = r.getFirst();
        var tri = db.query("select urgency,actor from pv_triage where tenant_id=? and report_id=?", (rs, n) -> new String[] { rs.getString(1), rs.getString(2) }, t, id);
        var asg = db.queryForList("select assessor from pv_assignment where tenant_id=? and report_id=?", String.class, t, id);
        var ass = db.query("select finding,review_ref,actor,occurred_at from pv_assessment where tenant_id=? and report_id=?", (rs, n) -> new Object[] { rs.getString(1), rs.getString(2), rs.getString(3), rs.getTimestamp(4).toInstant() }, t, id);
        var outs = db.query("select outcome_id,outcome,review_ref,actor,occurred_at from pv_outcome where tenant_id=? and report_id=? order by seq",
            (rs, n) -> new OutcomeEvent(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getTimestamp(5).toInstant()), t, id);
        String urgency = tri.isEmpty() ? null : tri.getFirst()[0];
        String status = !outs.isEmpty() ? "OUTCOME_RECORDED" : !ass.isEmpty() ? "ASSESSED" : !asg.isEmpty() ? "ASSIGNED" : !tri.isEmpty() ? "TRIAGED" : "SUBMITTED";
        boolean urgent = "SERIOUS".equals(o[11]) || "URGENT".equals(urgency);
        return new ReportView(id, (String) o[0], (String) o[1], (String) o[2], (String) o[3], (String) o[4], (String) o[5], (String) o[6], (String) o[7], (String) o[8], (Instant) o[9], (Instant) o[10], (String) o[11], (String) o[12],
            ass.isEmpty() ? "NOT_ASSESSED" : (String) ass.getFirst()[0], status, urgency, urgent, (String) o[13], tri.isEmpty() ? null : tri.getFirst()[1], asg.isEmpty() ? null : asg.getFirst(),
            ass.isEmpty() ? null : (String) ass.getFirst()[2], ass.isEmpty() ? null : (String) ass.getFirst()[1], ass.isEmpty() ? null : (Instant) ass.getFirst()[3], outs.isEmpty() ? null : outs.getLast().outcome(), outs, (Instant) o[14]);
    }

    /**
     * Submits an ADR (patient link and reaction code) or a QUALITY complaint (defect code, no patient link). The exposure is a registered product (productRef; the batch comes from the
     * reference and the medicine code must match if given) or a medicine code alone with the batch unknown. Submission never waits on any other step: urgent care is the clinician's business.
     */
    @Transactional
    public ReportView submit(Principal p, UUID reportId, String reportRef, String reportType, String patientLink, String productRef, String medicineCode, String reactionCode, String defectCode, Instant exposureStart, Instant onsetTime, String seriousness) {
        gate.require(p, "PV_SUBMIT", SUBMIT);
        Check.required(reportId, "reportId"); Check.match(reportRef, Check.CODE, "reportRef"); Check.in(reportType, Set.of("ADR", "QUALITY"), "reportType"); Check.required(onsetTime, "onsetTime"); Check.in(seriousness, Set.of("SERIOUS", "NON_SERIOUS"), "seriousness");
        boolean adr = reportType.equals("ADR");
        if (adr) { Check.match(patientLink, Check.OPAQUE, "patientLink"); Check.match(reactionCode, Check.CODE, "reactionCode"); if (defectCode != null) throw new IllegalArgumentException("Invalid defectCode"); }
        else { Check.match(defectCode, Check.CODE, "defectCode"); if (patientLink != null || reactionCode != null) throw new IllegalArgumentException("Invalid quality report"); }
        if (productRef != null) Check.match(productRef, Check.REF, "productRef");
        if (productRef == null) Check.match(medicineCode, Check.CODE, "medicineCode"); else if (medicineCode != null) Check.match(medicineCode, Check.CODE, "medicineCode");
        UUID t = p.scope().tenantId();
        var prior = db.query("select r.report_ref,r.report_type,r.patient_link,pr.product_ref,r.medicine_code,r.reaction_code,r.defect_code,r.exposure_start,r.onset_time,r.seriousness from pv_report r left join pv_product pr on pr.tenant_id=r.tenant_id and pr.product_id=r.product_id where r.tenant_id=? and r.report_id=?",
            (rs, n) -> new Object[] { rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7), inst(rs.getTimestamp(8)), rs.getTimestamp(9).toInstant(), rs.getString(10) }, t, reportId);
        if (!prior.isEmpty()) {
            Object[] o = prior.getFirst();
            if (o[0].equals(reportRef) && o[1].equals(reportType) && Objects.equals(o[2], patientLink) && Objects.equals(o[3], productRef) && (medicineCode == null || o[4].equals(medicineCode)) && Objects.equals(o[5], reactionCode) && Objects.equals(o[6], defectCode)
                && same((Instant) o[7], exposureStart) && same((Instant) o[8], onsetTime) && o[9].equals(seriousness)) return view(p, reportId);
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        if (!db.queryForList("select 1 from pv_report where tenant_id=? and report_ref=?", Integer.class, t, reportRef).isEmpty()) throw new FoundationExceptions.Conflict("REPORT_REF_EXISTS");
        if (onsetTime.isAfter(Instant.now().plusSeconds(300))) throw gate.reject(p, "PV_SUBMIT", "pv_report", reportId.toString(), "pharmacovigilance", "ONSET_IN_FUTURE");
        if (exposureStart != null && onsetTime.isBefore(exposureStart)) throw gate.reject(p, "PV_SUBMIT", "pv_report", reportId.toString(), "pharmacovigilance", "ONSET_BEFORE_EXPOSURE");
        UUID productId = null; String batch = null, medicine = medicineCode;
        if (productRef != null) {
            var pr = db.query("select product_id,medicine_code,batch_ref from pv_product where tenant_id=? and product_ref=?", (rs, n) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3) }, t, productRef);
            if (pr.isEmpty()) throw new FoundationExceptions.Missing();
            if (medicineCode != null && !medicineCode.equals(pr.getFirst()[1])) throw gate.reject(p, "PV_SUBMIT", "pv_report", reportId.toString(), "pharmacovigilance", "MEDICINE_MISMATCH");
            productId = (UUID) pr.getFirst()[0]; medicine = (String) pr.getFirst()[1]; batch = (String) pr.getFirst()[2];
        }
        db.update("insert into pv_report(tenant_id,report_id,report_ref,report_type,patient_link,exposure,product_id,medicine_code,batch_ref,reaction_code,defect_code,exposure_start,onset_time,seriousness,association,submitted_by) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
            t, reportId, reportRef, reportType, patientLink, productId == null ? "MEDICINE_ONLY" : "LISTED_PRODUCT", productId, medicine, batch, reactionCode, defectCode, ts(exposureStart), ts(onsetTime), seriousness, adr ? "TEMPORAL_ONLY" : "NOT_APPLICABLE", p.actor());
        audit.record(p, "PV_SUBMIT", "pv_report", reportId.toString(), "pharmacovigilance", "SUBMITTED");
        return view(p, reportId);
    }

    /** Records the urgency decision once. The person who triages can never later assess the same report. */
    @Transactional
    public ReportView triage(Principal p, UUID id, String urgency, String reasonCode) {
        gate.require(p, "PV_TRIAGE", TRIAGE);
        Check.in(urgency, Set.of("URGENT", "ROUTINE"), "urgency"); Check.match(reasonCode, Check.CODE, "reasonCode");
        ReportView v = view(p, id);
        UUID t = p.scope().tenantId();
        if (v.urgency() != null) {
            var prior = db.queryForList("select reason_code from pv_triage where tenant_id=? and report_id=?", String.class, t, id);
            if (v.urgency().equals(urgency) && prior.getFirst().equals(reasonCode)) return v;
            throw new FoundationExceptions.Conflict("ALREADY_TRIAGED");
        }
        db.update("insert into pv_triage(tenant_id,report_id,urgency,reason_code,actor) values (?,?,?,?,?)", t, id, urgency, reasonCode, p.actor());
        audit.record(p, "PV_TRIAGE", "pv_report", id.toString(), "pharmacovigilance", "TRIAGED");
        return view(p, id);
    }

    /** Names the independent assessor. The submitter and the triager are refused. */
    @Transactional
    public ReportView assign(Principal p, UUID id, String assessor) {
        gate.require(p, "PV_ASSIGN", ASSIGN);
        Check.match(assessor, Check.OPAQUE, "assessor");
        ReportView v = view(p, id);
        if (v.assessor() != null) { if (v.assessor().equals(assessor)) return v; throw new FoundationExceptions.Conflict("ALREADY_ASSIGNED"); }
        if (v.triagedBy() == null) throw gate.reject(p, "PV_ASSIGN", "pv_report", id.toString(), "pharmacovigilance", "TRIAGE_REQUIRED");
        String bad = PharmacovigilanceRules.independenceViolation(assessor, v.submittedBy(), v.triagedBy());
        if (bad != null) throw gate.reject(p, "PV_ASSIGN", "pv_report", id.toString(), "pharmacovigilance", bad);
        db.update("insert into pv_assignment(tenant_id,report_id,assessor,actor) values (?,?,?,?)", p.scope().tenantId(), id, assessor, p.actor());
        audit.record(p, "PV_ASSIGN", "pv_report", id.toString(), "pharmacovigilance", "ASSIGNED");
        return view(p, id);
    }

    /** Only the assigned assessor, who is neither the submitter nor the triager, records the finding from the list that fits the report type. */
    @Transactional
    public ReportView assess(Principal p, UUID id, String finding, String reviewRef) {
        gate.require(p, "PV_ASSESS", ASSESS);
        Check.required(finding, "finding"); Check.match(reviewRef, Check.REF, "reviewRef");
        ReportView v = view(p, id);
        if (!PharmacovigilanceRules.findingMatchesType(v.reportType(), finding)) throw new IllegalArgumentException("Invalid finding");
        String bad = PharmacovigilanceRules.independenceViolation(p.actor(), v.submittedBy(), v.triagedBy());
        if (bad != null) throw gate.reject(p, "PV_ASSESS", "pv_report", id.toString(), "pharmacovigilance", bad);
        if (v.assessor() == null) throw gate.reject(p, "PV_ASSESS", "pv_report", id.toString(), "pharmacovigilance", "ASSIGNMENT_REQUIRED");
        if (!p.actor().equals(v.assessor())) throw gate.reject(p, "PV_ASSESS", "pv_report", id.toString(), "pharmacovigilance", "NOT_ASSIGNED_ASSESSOR");
        if (v.assessedBy() != null) { if (v.finding().equals(finding) && v.reviewRef().equals(reviewRef)) return v; throw new FoundationExceptions.Conflict("ALREADY_ASSESSED"); }
        db.update("insert into pv_assessment(tenant_id,report_id,finding,review_ref,actor) values (?,?,?,?,?)", p.scope().tenantId(), id, finding, reviewRef, p.actor());
        audit.record(p, "PV_ASSESS", "pv_report", id.toString(), "pharmacovigilance", "ASSESSED");
        return view(p, id);
    }

    /** Appends an outcome event after assessment (ADR only). The latest event is the current outcome; earlier ones stay in the history. */
    @Transactional
    public ReportView recordOutcome(Principal p, UUID id, UUID outcomeId, String outcome, String reviewRef) {
        gate.require(p, "PV_OUTCOME", OUTCOME);
        Check.required(outcomeId, "outcomeId"); Check.in(outcome, OUTCOMES, "outcome"); Check.match(reviewRef, Check.REF, "reviewRef");
        ReportView v = view(p, id);
        UUID t = p.scope().tenantId();
        var prior = db.query("select report_id,outcome,review_ref from pv_outcome where tenant_id=? and outcome_id=?", (rs, n) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3) }, t, outcomeId);
        if (!prior.isEmpty()) { Object[] o = prior.getFirst(); if (o[0].equals(id) && o[1].equals(outcome) && o[2].equals(reviewRef)) return v; throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        if (!v.reportType().equals("ADR")) throw gate.reject(p, "PV_OUTCOME", "pv_report", id.toString(), "pharmacovigilance", "OUTCOME_NOT_APPLICABLE");
        if (v.assessedBy() == null) throw new FoundationExceptions.Conflict("INVALID_STATE_" + v.status());
        db.update("insert into pv_outcome(tenant_id,outcome_id,report_id,outcome,review_ref,actor) values (?,?,?,?,?,?)", t, outcomeId, id, outcome, reviewRef, p.actor());
        audit.record(p, "PV_OUTCOME", "pv_report", id.toString(), "pharmacovigilance", "OUTCOME_RECORDED");
        return view(p, id);
    }

    @Transactional(readOnly = true)
    public ReportView detail(Principal p, UUID id) { gate.require(p, "PV_READ", READ); return view(p, id); }

    /** Every row, read page by page (reports and in-process callers); the web reads reportsPage. */
    @Transactional(readOnly = true)
    public List<ReportView> reports(Principal p) { return Keyset.all((c, n) -> reportsPage(p, c, n)); }

    @Transactional(readOnly = true)
    public Keyset.Page<ReportView> reportsPage(Principal p, String cursor, Integer limit) {
        gate.require(p, "PV_LIST", READ);
        return Keyset.ofIds(db, "pv_report", "report_id", "created_at", "", p.scope().tenantId(), new Object[0], cursor, limit, i -> view(p, i));
    }

    // ------------------------------------------------------------------ signal thresholds and review
    private static final String T_STATE = "coalesce((select e.state from pv_threshold_event e where e.tenant_id=t.tenant_id and e.threshold_id=t.threshold_id order by e.seq desc limit 1),'PROPOSED')";

    private ThresholdView threshold(UUID tenant, UUID id) {
        var r = db.query("select t.medicine_code,t.reaction_code,t.window_days,t.min_patients,t.version_label,t.proposed_by," + T_STATE + " as st from pv_threshold t where t.tenant_id=? and t.threshold_id=?",
            (rs, i) -> new ThresholdView(id, rs.getString(1), rs.getString(2), rs.getInt(3), rs.getInt(4), rs.getString(5), rs.getString("st"), rs.getString(6)), tenant, id);
        if (r.isEmpty()) throw new FoundationExceptions.Missing();
        return r.getFirst();
    }

    @Transactional
    public ThresholdView propose(Principal p, UUID id, String medicineCode, String reactionCode, int windowDays, int minPatients, String versionLabel) {
        gate.require(p, "PV_THRESHOLD_PROPOSE", PROPOSE);
        Check.required(id, "thresholdId"); Check.match(medicineCode, Check.CODE, "medicineCode"); Check.match(reactionCode, Check.CODE, "reactionCode"); Check.match(versionLabel, Check.CODE, "versionLabel");
        if (windowDays < 1 || windowDays > 730 || minPatients < 2 || minPatients > 100000) throw new IllegalArgumentException("Invalid threshold");
        UUID t = p.scope().tenantId();
        var prior = db.query("select medicine_code,reaction_code,window_days,min_patients,version_label from pv_threshold where tenant_id=? and threshold_id=?", (rs, i) -> new Object[] { rs.getString(1), rs.getString(2), rs.getInt(3), rs.getInt(4), rs.getString(5) }, t, id);
        if (!prior.isEmpty()) { Object[] o = prior.getFirst(); if (o[0].equals(medicineCode) && o[1].equals(reactionCode) && o[2].equals(windowDays) && o[3].equals(minPatients) && o[4].equals(versionLabel)) return threshold(t, id); throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        if (!db.queryForList("select 1 from pv_threshold where tenant_id=? and medicine_code=? and reaction_code=? and version_label=?", Integer.class, t, medicineCode, reactionCode, versionLabel).isEmpty()) throw new FoundationExceptions.Conflict("THRESHOLD_VERSION_EXISTS");
        db.update("insert into pv_threshold(tenant_id,threshold_id,medicine_code,reaction_code,window_days,min_patients,version_label,proposed_by) values (?,?,?,?,?,?,?,?)", t, id, medicineCode, reactionCode, windowDays, minPatients, versionLabel, p.actor());
        audit.record(p, "PV_THRESHOLD_PROPOSE", "pv_threshold", id.toString(), "pharmacovigilance", "PROPOSED");
        return threshold(t, id);
    }

    /** Approval needs step-up and someone other than the proposer. */
    @Transactional
    public ThresholdView decide(Principal p, UUID id, String decision, String approvalRef) {
        gate.require(p, "PV_THRESHOLD_DECIDE", DECIDE);
        Check.in(decision, Set.of("APPROVE", "REJECT"), "decision"); Check.match(approvalRef, Check.REF, "approvalRef");
        UUID tenant = p.scope().tenantId();
        ThresholdView t = threshold(tenant, id);
        String target = decision.equals("APPROVE") ? "APPROVED" : "REJECTED";
        if (t.state().equals(target)) return t;
        if (!t.state().equals("PROPOSED")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + t.state());
        if (p.actor().equals(t.proposedBy())) throw gate.reject(p, "PV_THRESHOLD_DECIDE", "pv_threshold", id.toString(), "pharmacovigilance", "SELF_REVIEW_THRESHOLD");
        db.update("insert into pv_threshold_event(tenant_id,threshold_id,state,approval_ref,actor) values (?,?,?,?,?)", tenant, id, target, approvalRef, p.actor());
        audit.record(p, "PV_THRESHOLD_DECIDE", "pv_threshold", id.toString(), "pharmacovigilance", target);
        return threshold(tenant, id);
    }

    /** Every row, read page by page (reports and in-process callers); the web reads thresholdsPage. */
    @Transactional(readOnly = true)
    public List<ThresholdView> thresholds(Principal p) { return Keyset.all((c, n) -> thresholdsPage(p, c, n)); }

    @Transactional(readOnly = true)
    public Keyset.Page<ThresholdView> thresholdsPage(Principal p, String cursor, Integer limit) {
        gate.require(p, "PV_THRESHOLD_LIST", READ);
        UUID t = p.scope().tenantId();
        return Keyset.ofIds(db, "pv_threshold", "threshold_id", "created_at", "", t, new Object[0], cursor, limit, i -> threshold(t, i));
    }

    private SubmissionView submissionOf(UUID t, UUID evaluationId) {
        var r = db.query("select submission_id,authority_ref,contract_version,payload_hash,approval_ref,state,recorded_by,created_at from pv_submission where tenant_id=? and evaluation_id=? order by created_at limit 1",
            (rs, n) -> new SubmissionView(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7), rs.getTimestamp(8).toInstant()), t, evaluationId);
        return r.isEmpty() ? null : r.getFirst();
    }

    private EvaluationView evaluation(Principal p, UUID id) {
        UUID t = p.scope().tenantId();
        var r = db.query("select e.threshold_id,th.medicine_code,th.reaction_code,e.as_of,e.window_start,e.report_count,e.patient_count,e.coincidental_excluded,e.outcome,e.evaluated_by,e.created_at,"
            + "(select r.decision from pv_signal_review r where r.tenant_id=e.tenant_id and r.evaluation_id=e.evaluation_id) as rv,(select r.reason_code from pv_signal_review r where r.tenant_id=e.tenant_id and r.evaluation_id=e.evaluation_id) as rr"
            + " from pv_evaluation e join pv_threshold th on th.tenant_id=e.tenant_id and th.threshold_id=e.threshold_id where e.tenant_id=? and e.evaluation_id=?",
            (rs, i) -> new EvaluationView(id, rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getDate(4).toLocalDate(), rs.getDate(5).toLocalDate(), rs.getInt(6), rs.getInt(7), rs.getInt(8), rs.getString(9), rs.getString("rv"), rs.getString("rr"),
                rs.getString(10), PharmacovigilanceRules.signalNote(rs.getString(9)), submissionOf(t, id), rs.getTimestamp(11).toInstant()), t, id);
        if (r.isEmpty()) throw new FoundationExceptions.Missing();
        return r.getFirst();
    }

    /**
     * Evaluates an approved threshold as of a date, idempotent per threshold and day. Counts ADR reports of the medicine and reaction whose onset falls in the window, excluding reports an
     * independent assessor judged COINCIDENTAL (counted apart), and compares distinct patients with the approved minimum. QUALITY reports never count. Reaching the threshold only raises a signal for review.
     */
    @Transactional
    public EvaluationView evaluate(Principal p, UUID evaluationId, UUID thresholdId, LocalDate asOf) {
        gate.require(p, "PV_EVALUATE", EVALUATE);
        Check.required(evaluationId, "evaluationId"); Check.required(thresholdId, "thresholdId"); Check.required(asOf, "asOf");
        UUID t = p.scope().tenantId();
        var same = db.queryForList("select evaluation_id from pv_evaluation where tenant_id=? and threshold_id=? and as_of=?", UUID.class, t, thresholdId, java.sql.Date.valueOf(asOf));
        if (!same.isEmpty()) return evaluation(p, same.getFirst());
        if (!db.queryForList("select 1 from pv_evaluation where tenant_id=? and evaluation_id=?", Integer.class, t, evaluationId).isEmpty()) throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        if (asOf.isAfter(LocalDate.now().plusDays(1))) throw new IllegalArgumentException("Invalid asOf");
        ThresholdView th = threshold(t, thresholdId);
        if (!th.state().equals("APPROVED")) throw gate.reject(p, "PV_EVALUATE", "pv_threshold", thresholdId.toString(), "pharmacovigilance", "THRESHOLD_NOT_APPROVED");
        LocalDate from = asOf.minusDays(th.windowDays() - 1L);
        var row = db.queryForMap("select count(*) filter (where not coalesce(a.finding='COINCIDENTAL',false)) as reports, count(distinct r.patient_link) filter (where not coalesce(a.finding='COINCIDENTAL',false)) as patients,"
            + " count(*) filter (where a.finding='COINCIDENTAL') as excluded from pv_report r left join pv_assessment a on a.tenant_id=r.tenant_id and a.report_id=r.report_id"
            + " where r.tenant_id=? and r.report_type='ADR' and r.medicine_code=? and r.reaction_code=? and r.onset_time >= ? and r.onset_time < ?",
            t, th.medicineCode(), th.reactionCode(), Timestamp.from(from.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant()), Timestamp.from(asOf.plusDays(1).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant()));
        int reports = ((Number) row.get("reports")).intValue(), patients = ((Number) row.get("patients")).intValue(), excluded = ((Number) row.get("excluded")).intValue();
        String outcome = PharmacovigilanceRules.signalOutcome(patients, th.minPatients());
        db.update("insert into pv_evaluation(tenant_id,evaluation_id,threshold_id,as_of,window_start,report_count,patient_count,coincidental_excluded,outcome,evaluated_by) values (?,?,?,?,?,?,?,?,?,?)",
            t, evaluationId, thresholdId, java.sql.Date.valueOf(asOf), java.sql.Date.valueOf(from), reports, patients, excluded, outcome, p.actor());
        audit.record(p, "PV_EVALUATE", "pv_evaluation", evaluationId.toString(), "pharmacovigilance", outcome);
        return evaluation(p, evaluationId);
    }

    /** A person reviews a signal: investigate, or dismiss with a reason. Neither confirms a safety conclusion. The evaluator cannot review their own evaluation. */
    @Transactional
    public EvaluationView reviewSignal(Principal p, UUID evaluationId, String decision, String reasonCode) {
        gate.require(p, "PV_SIGNAL_REVIEW", SIGNAL_REVIEW);
        Check.in(decision, Set.of("INVESTIGATE", "DISMISS"), "decision");
        if (decision.equals("DISMISS")) Check.match(reasonCode, Check.CODE, "reasonCode");
        EvaluationView e = evaluation(p, evaluationId);
        if (e.review() != null) { if (e.review().equals(decision)) return e; throw new FoundationExceptions.Conflict("INVALID_STATE_" + e.review()); }
        if (!e.outcome().equals("SIGNAL_FOR_REVIEW")) throw gate.reject(p, "PV_SIGNAL_REVIEW", "pv_evaluation", evaluationId.toString(), "pharmacovigilance", "NO_SIGNAL_TO_REVIEW");
        if (p.actor().equals(e.evaluatedBy())) throw gate.reject(p, "PV_SIGNAL_REVIEW", "pv_evaluation", evaluationId.toString(), "pharmacovigilance", "SELF_REVIEW_SIGNAL");
        db.update("insert into pv_signal_review(tenant_id,evaluation_id,decision,reason_code,actor) values (?,?,?,?,?)", p.scope().tenantId(), evaluationId, decision, decision.equals("DISMISS") ? reasonCode : null, p.actor());
        audit.record(p, "PV_SIGNAL_REVIEW", "pv_evaluation", evaluationId.toString(), "pharmacovigilance", decision);
        return evaluation(p, evaluationId);
    }

    /**
     * Records that an investigated signal is to be reported to an external authority. This is only an outbound record (state RECORDED_NOT_SENT, payload hash, approval reference); nothing is
     * transmitted. Needs step-up. One record per signal and authority; a replay with the same id returns it.
     */
    @Transactional
    public EvaluationView recordSubmission(Principal p, UUID evaluationId, UUID submissionId, String authorityRef, String contractVersion, String approvalRef) {
        gate.require(p, "PV_SUBMISSION_RECORD", AUTHORISE);
        Check.required(submissionId, "submissionId"); Check.match(authorityRef, Check.REF, "authorityRef"); Check.match(approvalRef, Check.REF, "approvalRef");
        if (contractVersion == null || !CONTRACTS.contains(contractVersion)) throw new IllegalArgumentException("Invalid contractVersion");
        UUID t = p.scope().tenantId();
        EvaluationView e = evaluation(p, evaluationId);
        var prior = db.query("select evaluation_id,authority_ref,approval_ref from pv_submission where tenant_id=? and submission_id=?", (rs, n) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3) }, t, submissionId);
        if (!prior.isEmpty()) { Object[] o = prior.getFirst(); if (o[0].equals(evaluationId) && o[1].equals(authorityRef) && o[2].equals(approvalRef)) return e; throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        if (!"INVESTIGATE".equals(e.review())) throw gate.reject(p, "PV_SUBMISSION_RECORD", "pv_evaluation", evaluationId.toString(), "pharmacovigilance", "SIGNAL_NOT_INVESTIGATED");
        if (e.submission() != null) throw new FoundationExceptions.Conflict("SUBMISSION_EXISTS");
        String payload = "pv-signal|" + evaluationId + "|" + e.medicineCode() + "|" + e.reactionCode() + "|" + e.patientCount() + "|" + e.asOf();
        db.update("insert into pv_submission(tenant_id,submission_id,evaluation_id,authority_ref,contract_version,payload_hash,approval_ref,state,recorded_by) values (?,?,?,?,?,?,?,'RECORDED_NOT_SENT',?)",
            t, submissionId, evaluationId, authorityRef, contractVersion, sha256(payload), approvalRef, p.actor());
        audit.record(p, "PV_SUBMISSION_RECORD", "pv_evaluation", evaluationId.toString(), "pharmacovigilance", "RECORDED_NOT_SENT");
        return evaluation(p, evaluationId);
    }

    @Transactional(readOnly = true)
    public EvaluationView evaluationDetail(Principal p, UUID id) { gate.require(p, "PV_EVALUATION_READ", READ); return evaluation(p, id); }

    /** Every row, read page by page (reports and in-process callers); the web reads evaluationsPage. */
    @Transactional(readOnly = true)
    public List<EvaluationView> evaluations(Principal p) { return Keyset.all((c, n) -> evaluationsPage(p, c, n)); }

    @Transactional(readOnly = true)
    public Keyset.Page<EvaluationView> evaluationsPage(Principal p, String cursor, Integer limit) {
        gate.require(p, "PV_EVALUATION_LIST", READ);
        return Keyset.ofIds(db, "pv_evaluation", "evaluation_id", "created_at", "", p.scope().tenantId(), new Object[0], cursor, limit, i -> evaluation(p, i));
    }

    /** Reports by type and status, assessment turnaround, and signal counts. Reports not yet assessed are counted apart and never averaged in as zero. */
    @Transactional(readOnly = true)
    public Report report(Principal p) {
        gate.require(p, "PV_REPORT", READ);
        UUID t = p.scope().tenantId();
        // Counted by the database: the registers can hold far more records than may be read one by one.
        String from = " from pv_report r left join pv_triage g on g.tenant_id=r.tenant_id and g.report_id=r.report_id left join pv_assessment a on a.tenant_id=r.tenant_id and a.report_id=r.report_id where r.tenant_id=?";
        List<Row> rows = db.query("select report_type,stage,count(*) from (select r.report_type," + STAGE + " as stage" + from + ") x group by 1,2 order by report_type collate \"C\",stage collate \"C\"", (rs, n) -> new Row(rs.getString(1), rs.getString(2), rs.getLong(3)), t);
        long[] e = db.queryForObject("select count(*) filter (where e.outcome='SIGNAL_FOR_REVIEW'),count(v.evaluation_id),count(*) filter (where v.decision='INVESTIGATE'),count(*) filter (where v.decision='DISMISS'),"
            + "count(*) filter (where exists(select 1 from pv_submission s where s.tenant_id=e.tenant_id and s.evaluation_id=e.evaluation_id)) from pv_evaluation e left join pv_signal_review v on v.tenant_id=e.tenant_id and v.evaluation_id=e.evaluation_id where e.tenant_id=?",
            (rs, n) -> new long[] { rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4), rs.getLong(5) }, t);
        return db.queryForObject("select count(*),count(*) filter (where r.report_type='ADR'),count(*) filter (where r.report_type='QUALITY'),count(*) filter (where r.seriousness='SERIOUS'),count(*) filter (where a.report_id is null),"
            + "count(*) filter (where a.report_id is null and (r.seriousness='SERIOUS' or g.urgency='URGENT')),count(a.report_id),avg(extract(epoch from (a.occurred_at-r.created_at))/3600.0)" + from,
            (rs, n) -> new Report(rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4), rs.getLong(5), rs.getLong(6), rs.getLong(7), rs.getLong(7) == 0 ? null : Math.round(rs.getDouble(8) * 100) / 100.0, e[0], e[1], e[2], e[3], e[4], rows), t);
    }
    /** The stage of one report (alias r), as view() derives it from the same events (g = triage, a = assessment). */
    private static final String STAGE = "case when exists(select 1 from pv_outcome x where x.tenant_id=r.tenant_id and x.report_id=r.report_id) then 'OUTCOME_RECORDED' when a.report_id is not null then 'ASSESSED'"
        + " when exists(select 1 from pv_assignment x where x.tenant_id=r.tenant_id and x.report_id=r.report_id) then 'ASSIGNED' when g.report_id is not null then 'TRIAGED' else 'SUBMITTED' end";
}

package com.opeshealth.medisentria.surveillance;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.surveillance.PharmacovigilanceService.*;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** MS-23-T01..T03 against PostgreSQL. Synthetic data only. */
class PharmacovigilanceIntegrationTest extends FoundationTestBase {
    @Autowired PharmacovigilanceService svc;

    private record Ctx(UUID tenant, String officer, String assessor, String assessor2, String reviewer, String reviewer2, String clinician, String outsider) { Principal as(String who) { return principal(tenant, who); } }
    private Ctx ctx() {
        UUID t = UUID.randomUUID();
        Ctx c = new Ctx(t, subject("off"), subject("ass"), subject("ass"), subject("rev"), subject("rev"), subject("cli"), subject("out"));
        grant(t, c.officer(), "pharmacovigilance_officer", "pharmacovigilance"); grant(t, c.assessor(), "safety_assessor", "pharmacovigilance"); grant(t, c.assessor2(), "safety_assessor", "pharmacovigilance");
        grant(t, c.reviewer(), "government_reviewer", "pharmacovigilance"); grant(t, c.reviewer2(), "government_reviewer", "pharmacovigilance"); grant(t, c.clinician(), "clinical_reviewer", "pharmacovigilance");
        grant(t, c.outsider(), "epi_officer", "immunisation_programme");
        return c;
    }
    private static String ref() { return "PV-" + UUID.randomUUID().toString().substring(0, 8); }
    private ReportView adr(Ctx c, String patient, String medicine, String reaction, String seriousness) {
        return svc.submit(c.as(c.officer()), UUID.randomUUID(), ref(), "ADR", patient, null, medicine, reaction, null, null, Instant.now().minus(1, ChronoUnit.DAYS), seriousness);
    }
    private ReportView assigned(Ctx c) {
        ReportView r = adr(c, "link:syn", "AMOXICILLIN", "RASH", "NON_SERIOUS");
        svc.triage(c.as(c.reviewer()), r.reportId(), "ROUTINE", "mild_event");
        return svc.assign(c.as(c.reviewer()), r.reportId(), c.assessor());
    }
    private ThresholdView approved(Ctx c, String medicine, String reaction, int min) {
        UUID id = UUID.randomUUID();
        svc.propose(c.as(c.officer()), id, medicine, reaction, 30, min, "v" + id.toString().substring(0, 6));
        return svc.decide(c.as(c.reviewer()), id, "APPROVE", "approval:thr");
    }

    @Test void productReportTriageAssessOutcomeSignalReviewAndRecordedSubmission() { // MS-23-T01
        Ctx c = ctx();
        UUID pid = UUID.randomUUID();
        var prod = svc.registerProduct(c.as(c.officer()), pid, "PROD-AMX-250", "AMOXICILLIN", "LOT-2026-01");
        assertEquals("LOT-2026-01", prod.batchRef());
        assertEquals(prod, svc.registerProduct(c.as(c.officer()), pid, "PROD-AMX-250", "AMOXICILLIN", "LOT-2026-01"), "register replay");
        Instant start = Instant.now().minus(3, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS);
        UUID id = UUID.randomUUID();
        var sub = svc.submit(c.as(c.officer()), id, "PV-0001", "ADR", "link:syn-1", "PROD-AMX-250", null, "ANAPHYLAXIS", null, start, start.plus(2, ChronoUnit.HOURS), "SERIOUS");
        assertEquals("SUBMITTED", sub.status()); assertEquals("LISTED_PRODUCT", sub.exposure()); assertEquals("LOT-2026-01", sub.batchRef()); assertEquals("AMOXICILLIN", sub.medicineCode());
        assertEquals("TEMPORAL_ONLY", sub.association()); assertEquals("NOT_ASSESSED", sub.finding(), "timing alone never sets a finding"); assertTrue(sub.urgentCare());
        assertEquals(sub, svc.submit(c.as(c.officer()), id, "PV-0001", "ADR", "link:syn-1", "PROD-AMX-250", null, "ANAPHYLAXIS", null, start, start.plus(2, ChronoUnit.HOURS), "SERIOUS"), "replay returns the stored report");
        assertEquals("TRIAGED", svc.triage(c.as(c.reviewer()), id, "URGENT", "life_threatening").status());
        assertEquals("ASSIGNED", svc.assign(c.as(c.reviewer()), id, c.assessor()).status());
        var done = svc.assess(c.as(c.assessor()), id, "CONSISTENT_WITH_MEDICINE", "review:pv-1");
        assertEquals("ASSESSED", done.status()); assertEquals("TEMPORAL_ONLY", done.association()); assertEquals(c.assessor(), done.assessedBy());
        svc.recordOutcome(c.as(c.assessor()), id, UUID.randomUUID(), "NOT_RECOVERED", "review:o1");
        var o2 = svc.recordOutcome(c.as(c.reviewer()), id, UUID.randomUUID(), "RECOVERED", "review:o2");
        assertEquals(2, o2.outcomes().size(), "an outcome update is a new event"); assertEquals("RECOVERED", o2.officialOutcome());
        // A medicine-only report keeps the batch explicitly unknown.
        var only = adr(c, "link:syn-2", "AMOXICILLIN", "RASH", "NON_SERIOUS");
        assertEquals("MEDICINE_ONLY", only.exposure()); assertNull(only.batchRef()); assertNull(only.productRef());
        // A quality complaint has no patient link and its own findings; no outcome.
        UUID qid = UUID.randomUUID();
        var q = svc.submit(c.as(c.clinician()), qid, "PV-Q1", "QUALITY", null, "PROD-AMX-250", "AMOXICILLIN", null, "DISCOLOURED_TABLETS", null, Instant.now().minusSeconds(3600), "NON_SERIOUS");
        assertEquals("NOT_APPLICABLE", q.association()); assertNull(q.patientLink()); assertEquals("DISCOLOURED_TABLETS", q.defectCode());
        svc.triage(c.as(c.reviewer()), qid, "ROUTINE", "quality_check"); svc.assign(c.as(c.reviewer()), qid, c.assessor());
        assertEquals("DEFECT_NOT_CONFIRMED", svc.assess(c.as(c.assessor()), qid, "DEFECT_NOT_CONFIRMED", "review:q1").finding());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.recordOutcome(c.as(c.assessor()), qid, UUID.randomUUID(), "RECOVERED", "review:o"));
        assertEquals(1, denials(c.tenant(), "OUTCOME_NOT_APPLICABLE"));
        // Signal: three distinct patients reach an approved threshold of three; the signal is for review only.
        adr(c, "link:syn-3", "AMOXICILLIN", "RASH", "NON_SERIOUS");
        var th = approved(c, "AMOXICILLIN", "RASH", 3);
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        UUID eid = UUID.randomUUID();
        var ev = svc.evaluate(c.as(c.officer()), eid, th.thresholdId(), today);
        assertEquals("BELOW_THRESHOLD", ev.outcome()); assertEquals(2, ev.patientCount(), "anaphylaxis is a different reaction; two patients with rash so far");
        adr(c, "link:syn-4", "AMOXICILLIN", "RASH", "NON_SERIOUS");
        var ev2 = svc.evaluate(c.as(c.officer()), UUID.randomUUID(), th.thresholdId(), today.plusDays(1));
        assertEquals("SIGNAL_FOR_REVIEW", ev2.outcome()); assertEquals(3, ev2.patientCount()); assertEquals("SIGNAL_FOR_REVIEW_NOT_A_SAFETY_CONCLUSION", ev2.note());
        var inv = svc.reviewSignal(c.as(c.reviewer()), ev2.evaluationId(), "INVESTIGATE", null);
        assertEquals("INVESTIGATE", inv.review());
        var rec = svc.recordSubmission(c.as(c.reviewer()), ev2.evaluationId(), UUID.randomUUID(), "authority:national-pv", "v1", "approval:sub-1");
        assertEquals("RECORDED_NOT_SENT", rec.submission().state()); assertEquals(64, rec.submission().payloadHash().length());
        var rep = svc.report(c.as(c.reviewer()));
        assertEquals(5, rep.reports()); assertEquals(4, rep.adr()); assertEquals(1, rep.quality()); assertEquals(1, rep.signalsForReview()); assertEquals(1, rep.signalsInvestigated()); assertEquals(1, rep.submissionsRecorded()); assertNotNull(rep.meanHoursToAssessment());
        assertEquals(1, svc.products(c.as(c.clinician())).size()); assertEquals(5, svc.reports(c.as(c.clinician())).size());
    }

    @Test void independenceExposureNeverGuessedSignalAndSubmissionInvariants() { // MS-23-T02
        Ctx c = ctx();
        assertThrows(FoundationExceptions.Missing.class, () -> svc.submit(c.as(c.officer()), UUID.randomUUID(), ref(), "ADR", "link:x", "NO-SUCH", null, "RASH", null, null, Instant.now().minusSeconds(60), "NON_SERIOUS"), "an unregistered product reference");
        svc.registerProduct(c.as(c.officer()), UUID.randomUUID(), "PROD-X", "MEDX", "LOT-9");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.submit(c.as(c.officer()), UUID.randomUUID(), ref(), "ADR", "link:x", "PROD-X", "OTHER", "RASH", null, null, Instant.now().minusSeconds(60), "NON_SERIOUS"));
        assertEquals(1, denials(c.tenant(), "MEDICINE_MISMATCH"));
        assertThrows(IllegalArgumentException.class, () -> svc.submit(c.as(c.officer()), UUID.randomUUID(), ref(), "ADR", "link:x", null, null, "RASH", null, null, Instant.now().minusSeconds(60), "NON_SERIOUS"), "no product and no medicine");
        assertThrows(IllegalArgumentException.class, () -> svc.submit(c.as(c.officer()), UUID.randomUUID(), ref(), "ADR", null, null, "MEDX", "RASH", null, null, Instant.now().minusSeconds(60), "NON_SERIOUS"), "an ADR needs a patient link");
        assertThrows(IllegalArgumentException.class, () -> svc.submit(c.as(c.officer()), UUID.randomUUID(), ref(), "QUALITY", "link:x", null, "MEDX", null, "DEFECT", null, Instant.now().minusSeconds(60), "NON_SERIOUS"), "a quality report carries no patient link");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.submit(c.as(c.officer()), UUID.randomUUID(), ref(), "ADR", "link:x", null, "MEDX", "RASH", null, null, Instant.now().plus(2, ChronoUnit.DAYS), "NON_SERIOUS"));
        assertEquals(1, denials(c.tenant(), "ONSET_IN_FUTURE"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.submit(c.as(c.officer()), UUID.randomUUID(), ref(), "ADR", "link:x", null, "MEDX", "RASH", null, Instant.now().minus(1, ChronoUnit.DAYS), Instant.now().minus(2, ChronoUnit.DAYS), "NON_SERIOUS"));
        assertEquals(1, denials(c.tenant(), "ONSET_BEFORE_EXPOSURE"));
        // Independent assessment.
        ReportView r = adr(c, "link:y", "MEDX", "RASH", "NON_SERIOUS"); UUID id = r.reportId();
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.assign(c.as(c.reviewer()), id, c.assessor()), "triage first");
        assertEquals(1, denials(c.tenant(), "TRIAGE_REQUIRED"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.assess(c.as(c.assessor()), id, "COINCIDENTAL", "review:x"));
        assertEquals(1, denials(c.tenant(), "ASSIGNMENT_REQUIRED"));
        String dual = subject("dual"); grant(c.tenant(), dual, "pharmacovigilance_officer", "pharmacovigilance"); grant(c.tenant(), dual, "safety_assessor", "pharmacovigilance");
        UUID mine = UUID.randomUUID();
        svc.submit(c.as(dual), mine, ref(), "ADR", "link:z", null, "MEDX", "RASH", null, null, Instant.now().minusSeconds(120), "NON_SERIOUS");
        svc.triage(c.as(c.reviewer()), mine, "ROUTINE", "mild_event");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.assign(c.as(c.reviewer()), mine, dual));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.assess(c.as(dual), mine, "COINCIDENTAL", "review:own"));
        assertEquals(2, denials(c.tenant(), "ASSESSOR_IS_SUBMITTER"));
        svc.triage(c.as(c.reviewer()), id, "ROUTINE", "mild_event");
        grant(c.tenant(), c.reviewer(), "safety_assessor", "pharmacovigilance");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.assign(c.as(c.reviewer()), id, c.reviewer()));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.assess(c.as(c.reviewer()), id, "COINCIDENTAL", "review:own"));
        assertEquals(2, denials(c.tenant(), "ASSESSOR_IS_TRIAGER"));
        svc.assign(c.as(c.reviewer()), id, c.assessor());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.assess(c.as(c.assessor2()), id, "COINCIDENTAL", "review:x"));
        assertEquals(1, denials(c.tenant(), "NOT_ASSIGNED_ASSESSOR"));
        assertThrows(IllegalArgumentException.class, () -> svc.assess(c.as(c.assessor()), id, "CAUSED_BY_MEDICINE", "review:x"), "only recognised findings");
        assertThrows(IllegalArgumentException.class, () -> svc.assess(c.as(c.assessor()), id, "DEFECT_CONFIRMED", "review:x"), "a quality finding on an ADR");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.recordOutcome(c.as(c.assessor()), id, UUID.randomUUID(), "RECOVERED", "review:o"), "an outcome needs an assessment");
        assertEquals("ASSIGNED", svc.detail(c.as(c.reviewer()), id).status());
        svc.assess(c.as(c.assessor()), id, "INDETERMINATE", "review:a1");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.assess(c.as(c.assessor()), id, "COINCIDENTAL", "review:a1"));
        assertThrows(Exception.class, () -> adminSql("update pv_assessment set finding='COINCIDENTAL' where tenant_id=?", c.tenant()), "evidence tables refuse updates");
        // Threshold: proposer cannot approve, step-up required, evaluation needs approval, and one signal does not appear below the threshold.
        UUID tid = UUID.randomUUID();
        svc.propose(c.as(c.officer()), tid, "MEDX", "RASH", 30, 3, "v1");
        UUID ev0 = UUID.randomUUID(); LocalDate today = LocalDate.now(ZoneOffset.UTC);
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.evaluate(c.as(c.officer()), ev0, tid, today), "not approved yet");
        assertEquals(1, denials(c.tenant(), "THRESHOLD_NOT_APPROVED"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decide(c.as(c.officer()), tid, "APPROVE", "approval:self"), "the proposer holds no approving role");
        grant(c.tenant(), c.officer(), "government_reviewer", "pharmacovigilance");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decide(c.as(c.officer()), tid, "APPROVE", "approval:self"));
        assertEquals(1, denials(c.tenant(), "SELF_REVIEW_THRESHOLD"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decide(principal(c.tenant(), c.reviewer(), false), tid, "APPROVE", "approval:nomfa"), "step-up required");
        assertThrows(IllegalArgumentException.class, () -> svc.propose(c.as(c.officer()), UUID.randomUUID(), "MEDX", "RASH", 30, 1, "v2"), "a threshold of one report is not a signal");
        svc.decide(c.as(c.reviewer()), tid, "APPROVE", "approval:ok");
        var low = svc.evaluate(c.as(c.officer()), ev0, tid, today);
        assertEquals("BELOW_THRESHOLD", low.outcome(), "two patients with rash are below the approved minimum of three"); assertEquals(2, low.patientCount()); assertEquals("BELOW_THRESHOLD_REPORTS_ONLY_NOT_PROOF_OF_SAFETY", low.note());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.reviewSignal(c.as(c.reviewer()), ev0, "DISMISS", "no_signal"));
        assertEquals(1, denials(c.tenant(), "NO_SIGNAL_TO_REVIEW"));
        // A repeat from the same patient is one patient; a quality complaint never counts; a third patient reaches the threshold.
        adr(c, "link:y", "MEDX", "RASH", "NON_SERIOUS");
        svc.submit(c.as(c.officer()), UUID.randomUUID(), ref(), "QUALITY", null, null, "MEDX", null, "RASH", null, Instant.now().minusSeconds(60), "NON_SERIOUS");
        adr(c, "link:w", "MEDX", "RASH", "NON_SERIOUS");
        var raised = svc.evaluate(c.as(c.officer()), UUID.randomUUID(), tid, today.plusDays(1));
        assertEquals("SIGNAL_FOR_REVIEW", raised.outcome()); assertEquals(3, raised.patientCount()); assertEquals(4, raised.reportCount());
        // Only someone other than the evaluator reviews; only an investigated signal can be recorded for submission.
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.reviewSignal(c.as(c.officer()), raised.evaluationId(), "INVESTIGATE", null), "the evaluator cannot review their own evaluation");
        assertEquals(1, denials(c.tenant(), "SELF_REVIEW_SIGNAL"));
        assertThrows(IllegalArgumentException.class, () -> svc.reviewSignal(c.as(c.reviewer()), raised.evaluationId(), "DISMISS", null), "dismissal needs a reason");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.recordSubmission(c.as(c.reviewer()), raised.evaluationId(), UUID.randomUUID(), "authority:x", "v1", "approval:s"), "not investigated yet");
        assertEquals(1, denials(c.tenant(), "SIGNAL_NOT_INVESTIGATED"));
        svc.reviewSignal(c.as(c.reviewer()), raised.evaluationId(), "INVESTIGATE", null);
        assertThrows(IllegalArgumentException.class, () -> svc.recordSubmission(c.as(c.reviewer()), raised.evaluationId(), UUID.randomUUID(), "authority:x", "v9", "approval:s"), "unsupported contract");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.recordSubmission(principal(c.tenant(), c.reviewer(), false), raised.evaluationId(), UUID.randomUUID(), "authority:x", "v1", "approval:s"), "step-up required");
        assertEquals(0, adminCount("select count(*) from pv_submission where tenant_id=?", c.tenant()), "every refusal records nothing");
        UUID sid = UUID.randomUUID();
        var rec = svc.recordSubmission(c.as(c.reviewer()), raised.evaluationId(), sid, "authority:x", "v1", "approval:s");
        assertEquals("RECORDED_NOT_SENT", rec.submission().state());
        assertEquals(rec, svc.recordSubmission(c.as(c.reviewer()), raised.evaluationId(), sid, "authority:x", "v1", "approval:s"), "replay returns the stored record");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.recordSubmission(c.as(c.reviewer()), raised.evaluationId(), UUID.randomUUID(), "authority:y", "v1", "approval:s"), "one record per signal");
        assertEquals(1, adminCount("select count(*) from pv_submission where tenant_id=?", c.tenant()));
    }

    @Test void replaysConflictsRolesAndTenantIsolation() { // MS-23-T03
        Ctx a = ctx(), b = ctx();
        UUID id = UUID.randomUUID(); Instant onset = Instant.now().minus(2, ChronoUnit.HOURS);
        var r = svc.submit(a.as(a.officer()), id, "PV-A1", "ADR", "link:a", null, "MEDA", "RASH", null, null, onset, "NON_SERIOUS");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.submit(a.as(a.officer()), id, "PV-A1", "ADR", "link:a", null, "MEDA", "RASH", null, null, onset, "SERIOUS"), "same id, different content");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.submit(a.as(a.officer()), UUID.randomUUID(), "PV-A1", "ADR", "link:a", null, "MEDA", "RASH", null, null, onset, "NON_SERIOUS"), "a reference is never reused");
        var t1 = svc.triage(a.as(a.reviewer()), id, "ROUTINE", "mild_event");
        assertEquals(t1, svc.triage(a.as(a.reviewer()), id, "ROUTINE", "mild_event"));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.triage(a.as(a.reviewer()), id, "URGENT", "mild_event"));
        var asg = svc.assign(a.as(a.reviewer()), id, a.assessor());
        assertEquals(asg, svc.assign(a.as(a.reviewer()), id, a.assessor()));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.assign(a.as(a.reviewer()), id, a.assessor2()));
        var done = svc.assess(a.as(a.assessor()), id, "COINCIDENTAL", "review:a");
        assertEquals(done, svc.assess(a.as(a.assessor()), id, "COINCIDENTAL", "review:a"));
        UUID oid = UUID.randomUUID();
        var o = svc.recordOutcome(a.as(a.assessor()), id, oid, "RECOVERED", "review:o");
        assertEquals(o, svc.recordOutcome(a.as(a.assessor()), id, oid, "RECOVERED", "review:o")); assertEquals(1, o.outcomes().size());
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.recordOutcome(a.as(a.assessor()), id, oid, "DIED", "review:o"));
        UUID pid = UUID.randomUUID();
        svc.registerProduct(a.as(a.officer()), pid, "PROD-1", "MEDA", "LOT-1");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.registerProduct(a.as(a.officer()), pid, "PROD-1", "MEDA", "LOT-2"), "same id, different batch");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.registerProduct(a.as(a.officer()), UUID.randomUUID(), "PROD-1", "MEDA", "LOT-1"), "a product ref is never reused");
        UUID tid = UUID.randomUUID();
        var th = svc.propose(a.as(a.officer()), tid, "MEDA", "RASH", 30, 2, "v1");
        assertEquals(th, svc.propose(a.as(a.officer()), tid, "MEDA", "RASH", 30, 2, "v1"));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.propose(a.as(a.officer()), tid, "MEDA", "RASH", 30, 3, "v1"));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.propose(a.as(a.officer()), UUID.randomUUID(), "MEDA", "RASH", 30, 2, "v1"), "a version label is never reused");
        svc.decide(a.as(a.reviewer()), tid, "APPROVE", "approval:1");
        assertEquals("APPROVED", svc.decide(a.as(a.reviewer2()), tid, "APPROVE", "approval:1").state(), "decision replay");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.decide(a.as(a.reviewer()), tid, "REJECT", "approval:2"));
        UUID eid = UUID.randomUUID(); LocalDate day = LocalDate.now(ZoneOffset.UTC);
        var ev = svc.evaluate(a.as(a.officer()), eid, tid, day);
        assertEquals(ev, svc.evaluate(a.as(a.officer()), UUID.randomUUID(), tid, day), "one evaluation per threshold and day");
        assertEquals(1, ev.coincidentalExcluded(), "a report judged coincidental is excluded and counted apart"); assertEquals(0, ev.patientCount());
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.evaluate(a.as(a.officer()), eid, tid, day.minusDays(1)), "evaluation id reused for another day");
        // Missing is never zero.
        assertNull(svc.report(b.as(b.reviewer())).meanHoursToAssessment()); assertEquals(0, svc.report(b.as(b.reviewer())).reports());
        adr(b, "link:b", "MEDB", "RASH", "SERIOUS");
        var rb = svc.report(b.as(b.reviewer()));
        assertEquals(1, rb.awaitingAssessment()); assertEquals(1, rb.urgentAwaitingAssessment()); assertNull(rb.meanHoursToAssessment());
        // Roles and tenant isolation.
        assertThrows(FoundationExceptions.Denied.class, () -> svc.submit(a.as(a.reviewer()), UUID.randomUUID(), ref(), "ADR", "link:z", null, "MEDA", "RASH", null, null, onset, "NON_SERIOUS"), "a reviewer cannot submit");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.registerProduct(a.as(a.clinician()), UUID.randomUUID(), "P2", "MEDA", "L"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.triage(a.as(a.assessor()), id, "ROUTINE", "x"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.assign(a.as(a.officer()), id, a.assessor()));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.assess(a.as(a.officer()), id, "COINCIDENTAL", "review:x"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.evaluate(a.as(a.reviewer()), UUID.randomUUID(), tid, day.minusDays(3)), "a reviewer does not evaluate");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.reviewSignal(a.as(a.officer()), ev.evaluationId(), "DISMISS", "x"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.detail(a.as(a.outsider()), id));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.report(a.as(a.outsider())));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.detail(principal(b.tenant(), a.reviewer()), id), "a grant in another tenant gives nothing");
        assertThrows(FoundationExceptions.Missing.class, () -> svc.detail(b.as(b.reviewer()), id), "another tenant cannot see the report");
        assertThrows(FoundationExceptions.Missing.class, () -> svc.assign(b.as(b.reviewer()), id, b.assessor()));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.evaluate(b.as(b.officer()), UUID.randomUUID(), tid, day), "a threshold of another tenant");
        assertThrows(FoundationExceptions.Missing.class, () -> svc.submit(b.as(b.officer()), UUID.randomUUID(), ref(), "ADR", "link:b", "PROD-1", null, "RASH", null, null, onset, "NON_SERIOUS"), "a product of another tenant");
        assertEquals(r.reportId(), svc.reports(a.as(a.reviewer())).getFirst().reportId()); assertEquals(1, svc.reports(a.as(a.reviewer())).size());
        assertEquals(0, svc.products(b.as(b.reviewer())).size());
    }
}

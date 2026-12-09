package com.opeshealth.medisentria.surveillance;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.surveillance.VaccineSafetyService.*;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** MS-13-T01..T03 against PostgreSQL. Vaccination doses (imm_dose) are privileged fixtures standing in for the immunisation module. Synthetic data only. */
class VaccineSafetyIntegrationTest extends FoundationTestBase {
    @Autowired VaccineSafetyService svc;

    private record Ctx(UUID tenant, String reporter, String assessor, String assessor2, String reviewer, String clinician, String outsider) { Principal as(String who) { return principal(tenant, who); } }
    private Ctx ctx() {
        UUID t = UUID.randomUUID();
        Ctx c = new Ctx(t, subject("rep"), subject("ass"), subject("ass"), subject("rev"), subject("cli"), subject("out"));
        grant(t, c.reporter(), "safety_reporter", "vaccine_safety"); grant(t, c.assessor(), "safety_assessor", "vaccine_safety"); grant(t, c.assessor2(), "safety_assessor", "vaccine_safety");
        grant(t, c.reviewer(), "government_reviewer", "vaccine_safety"); grant(t, c.clinician(), "clinical_reviewer", "vaccine_safety"); grant(t, c.outsider(), "epi_officer", "immunisation_programme");
        return c;
    }
    private UUID dose(Ctx c, Instant at) {
        UUID sched = UUID.randomUUID(), person = UUID.randomUUID(), dose = UUID.randomUUID();
        adminSql("insert into imm_schedule(tenant_id,schedule_id,name,version_label,proposed_by) values (?,?,'fixture',?,'fixture')", c.tenant(), sched, "v" + sched.toString().substring(0, 6));
        adminSql("insert into imm_person(tenant_id,person_id,family_name,given_name,birth_date,gender,family_key,created_by) values (?,?,'Synthetic','Person',date '2024-01-01','F','SYN','fixture')", c.tenant(), person);
        adminSql("insert into imm_dose(tenant_id,dose_id,person_id,schedule_id,vaccine_code,dose_number,administered_at,facility_ref,source,evidence_ref,recorded_by) values (?,?,?,?,'MEASLES',1,?,'facility:syn','ADMINISTERED','evidence:syn','fixture')",
            c.tenant(), dose, person, sched, java.sql.Timestamp.from(at));
        return dose;
    }
    private static String ref() { return "AE-" + UUID.randomUUID().toString().substring(0, 8); }
    private ReportView unknown(Ctx c, String seriousness) { return svc.submit(c.as(c.reporter()), UUID.randomUUID(), ref(), "link:syn", "UNKNOWN", null, Instant.now().minus(1, ChronoUnit.HOURS), "FEVER", seriousness); }
    private ReportView ready(Ctx c) {
        ReportView r = unknown(c, "NON_SERIOUS");
        svc.triage(c.as(c.reviewer()), r.reportId(), "ROUTINE", "mild_event");
        return svc.assign(c.as(c.reviewer()), r.reportId(), c.assessor());
    }

    @Test void submitTriageAssignAssessAndRecordOutcomesWithReport() { // MS-13-T01
        Ctx c = ctx();
        Instant given = Instant.now().minus(3, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS);
        UUID dose = dose(c, given), id = UUID.randomUUID();
        var sub = svc.submit(c.as(c.reporter()), id, "AE-0001", "link:syn-1", "LINKED_DOSE", dose, given.plus(6, ChronoUnit.HOURS), "ANAPHYLAXIS", "SERIOUS");
        assertEquals("SUBMITTED", sub.status()); assertEquals("MEASLES", sub.vaccineCode()); assertEquals(6L, sub.hoursFromDoseToOnset()); assertEquals("TEMPORAL_ONLY", sub.association());
        assertEquals("NOT_ASSESSED", sub.causality(), "timing alone never sets causality"); assertTrue(sub.urgentCare(), "a serious event carries the urgent-care notice"); assertNull(sub.assessor());
        assertEquals(sub, svc.submit(c.as(c.reporter()), id, "AE-0001", "link:syn-1", "LINKED_DOSE", dose, given.plus(6, ChronoUnit.HOURS), "ANAPHYLAXIS", "SERIOUS"), "replay returns the stored report");
        assertEquals("TRIAGED", svc.triage(c.as(c.reviewer()), id, "URGENT", "life_threatening").status());
        var assigned = svc.assign(c.as(c.reviewer()), id, c.assessor());
        assertEquals("ASSIGNED", assigned.status()); assertEquals("NOT_ASSESSED", assigned.causality());
        var assessed = svc.assess(c.as(c.assessor()), id, "CONSISTENT_WITH_VACCINE", "review:aefi-1");
        assertEquals("ASSESSED", assessed.status()); assertEquals("CONSISTENT_WITH_VACCINE", assessed.causality()); assertEquals("TEMPORAL_ONLY", assessed.association(), "association stays a separate field"); assertEquals(c.assessor(), assessed.assessedBy());
        var o1 = svc.recordOutcome(c.as(c.assessor()), id, UUID.randomUUID(), "NOT_RECOVERED", "review:out-1");
        var o2 = svc.recordOutcome(c.as(c.reviewer()), id, UUID.randomUUID(), "RECOVERED", "review:out-2");
        assertEquals("OUTCOME_RECORDED", o2.status()); assertEquals("RECOVERED", o2.officialOutcome()); assertEquals(2, o2.outcomes().size(), "an update is a new event; the earlier outcome remains");
        assertEquals("NOT_RECOVERED", o2.outcomes().getFirst().outcome()); assertEquals(1, o1.outcomes().size());
        assertEquals(o2, svc.detail(c.as(c.clinician()), id)); assertEquals(1, svc.reports(c.as(c.clinician())).size());
        unknown(c, "NON_SERIOUS");
        var rep = svc.report(c.as(c.reviewer()));
        assertEquals(2, rep.reports()); assertEquals(1, rep.serious()); assertEquals(1, rep.nonSerious()); assertEquals(1, rep.unknownExposure()); assertEquals(1, rep.assessed()); assertEquals(1, rep.awaitingAssessment()); assertEquals(0, rep.urgentAwaitingAssessment());
        assertNotNull(rep.meanHoursToAssessment()); assertTrue(rep.byStatus().contains(new Row("SERIOUS", "OUTCOME_RECORDED", 1))); assertTrue(rep.byStatus().contains(new Row("NON_SERIOUS", "SUBMITTED", 1)));
    }

    @Test void causalityOnlyFromTheIndependentAssessorAndExposureIsNeverGuessed() { // MS-13-T02
        Ctx c = ctx();
        // Unknown exposure is explicit: no dose, no vaccine, no association claim.
        var unk = unknown(c, "NON_SERIOUS");
        assertEquals("UNKNOWN", unk.exposure()); assertNull(unk.doseId()); assertNull(unk.vaccineCode()); assertNull(unk.hoursFromDoseToOnset()); assertEquals("UNKNOWN_EXPOSURE", unk.association());
        assertThrows(IllegalArgumentException.class, () -> svc.submit(c.as(c.reporter()), UUID.randomUUID(), ref(), "link:x", "LINKED_DOSE", null, Instant.now().minusSeconds(60), "FEVER", "NON_SERIOUS"), "a linked exposure needs a dose id");
        assertThrows(IllegalArgumentException.class, () -> svc.submit(c.as(c.reporter()), UUID.randomUUID(), ref(), "link:x", "UNKNOWN", UUID.randomUUID(), Instant.now().minusSeconds(60), "FEVER", "NON_SERIOUS"), "an unknown exposure cannot carry a dose id");
        assertThrows(FoundationExceptions.Missing.class, () -> svc.submit(c.as(c.reporter()), UUID.randomUUID(), ref(), "link:x", "LINKED_DOSE", UUID.randomUUID(), Instant.now().minusSeconds(60), "FEVER", "NON_SERIOUS"), "a dose that does not exist");
        UUID dose = dose(c, Instant.now().minus(2, ChronoUnit.DAYS));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.submit(c.as(c.reporter()), UUID.randomUUID(), ref(), "link:x", "LINKED_DOSE", dose, Instant.now().minus(3, ChronoUnit.DAYS), "FEVER", "NON_SERIOUS"));
        assertEquals(1, denials(c.tenant(), "ONSET_BEFORE_EXPOSURE"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.submit(c.as(c.reporter()), UUID.randomUUID(), ref(), "link:x", "UNKNOWN", null, Instant.now().plus(2, ChronoUnit.DAYS), "FEVER", "NON_SERIOUS"));
        assertEquals(1, denials(c.tenant(), "ONSET_IN_FUTURE"));
        UUID voided = dose(c, Instant.now().minus(2, ChronoUnit.DAYS));
        adminSql("insert into imm_dose_void(tenant_id,dose_id,reason_code,actor) values (?,?,'ENTRY_ERROR','fixture')", c.tenant(), voided);
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.submit(c.as(c.reporter()), UUID.randomUUID(), ref(), "link:x", "LINKED_DOSE", voided, Instant.now().minusSeconds(60), "FEVER", "NON_SERIOUS"));
        assertEquals(1, denials(c.tenant(), "DOSE_VOIDED"));
        // Steps cannot be skipped and causality cannot be set early.
        ReportView r = unknown(c, "NON_SERIOUS"); UUID id = r.reportId();
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.assign(c.as(c.reviewer()), id, c.assessor()), "triage first");
        assertEquals(1, denials(c.tenant(), "TRIAGE_REQUIRED"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.assess(c.as(c.assessor()), id, "CONSISTENT_WITH_VACCINE", "review:x"), "no assignment yet");
        assertEquals(1, denials(c.tenant(), "ASSIGNMENT_REQUIRED"));
        assertEquals("NOT_ASSESSED", svc.detail(c.as(c.reviewer()), id).causality());
        // The submitter and the triager can never be the assessor, even holding the assessor role.
        UUID both = UUID.randomUUID();
        String dual = subject("dual"); grant(c.tenant(), dual, "safety_reporter", "vaccine_safety"); grant(c.tenant(), dual, "safety_assessor", "vaccine_safety");
        var mine = svc.submit(c.as(dual), both, ref(), "link:y", "UNKNOWN", null, Instant.now().minusSeconds(120), "RASH", "NON_SERIOUS");
        svc.triage(c.as(c.reviewer()), both, "ROUTINE", "mild_event");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.assign(c.as(c.reviewer()), both, dual));
        assertEquals(1, denials(c.tenant(), "ASSESSOR_IS_SUBMITTER"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.assess(c.as(dual), both, "COINCIDENTAL", "review:own"));
        assertEquals(2, denials(c.tenant(), "ASSESSOR_IS_SUBMITTER"));
        svc.triage(c.as(c.reviewer()), id, "ROUTINE", "mild_event");
        grant(c.tenant(), c.reviewer(), "safety_assessor", "vaccine_safety");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.assign(c.as(c.reviewer()), id, c.reviewer()), "the triager");
        assertEquals(1, denials(c.tenant(), "ASSESSOR_IS_TRIAGER"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.assess(c.as(c.reviewer()), id, "COINCIDENTAL", "review:own"));
        assertEquals(2, denials(c.tenant(), "ASSESSOR_IS_TRIAGER"));
        svc.assign(c.as(c.reviewer()), id, c.assessor());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.assess(c.as(c.assessor2()), id, "COINCIDENTAL", "review:x"), "an assessor who was not assigned");
        assertEquals(1, denials(c.tenant(), "NOT_ASSIGNED_ASSESSOR"));
        assertThrows(IllegalArgumentException.class, () -> svc.assess(c.as(c.assessor()), id, "CAUSED_BY_VACCINE", "review:x"), "only recognised categories");
        assertThrows(IllegalArgumentException.class, () -> svc.assess(c.as(c.assessor()), id, "PROBABLE", null));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.recordOutcome(c.as(c.assessor()), id, UUID.randomUUID(), "RECOVERED", "review:o"), "an outcome needs an assessment first");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.assess(c.as(c.reporter()), id, "COINCIDENTAL", "review:x"), "role denial");
        assertEquals("ASSIGNED", svc.detail(c.as(c.reviewer()), id).status(), "every refusal leaves the report unchanged");
        // Once assessed, causality is fixed and an outcome is only ever appended.
        svc.assess(c.as(c.assessor()), id, "INDETERMINATE", "review:a1");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.assess(c.as(c.assessor()), id, "COINCIDENTAL", "review:a1"));
        assertEquals("INDETERMINATE", svc.detail(c.as(c.assessor()), id).causality());
        assertEquals(0, adminCount("select count(*) from aefi_assessment where tenant_id=? and report_id=? and causality='COINCIDENTAL'", c.tenant(), id));
        assertThrows(Exception.class, () -> adminSql("update aefi_assessment set causality='COINCIDENTAL' where tenant_id=?", c.tenant()), "the evidence tables refuse updates");
        assertNotNull(mine);
    }

    @Test void replaysConflictsRolesAndTenantIsolation() { // MS-13-T03
        Ctx a = ctx(), b = ctx();
        UUID id = UUID.randomUUID(); Instant onset = Instant.now().minus(2, ChronoUnit.HOURS);
        var r = svc.submit(a.as(a.reporter()), id, "AE-A1", "link:a", "UNKNOWN", null, onset, "FEVER", "NON_SERIOUS");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.submit(a.as(a.reporter()), id, "AE-A1", "link:a", "UNKNOWN", null, onset, "FEVER", "SERIOUS"), "same id, different content");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.submit(a.as(a.reporter()), UUID.randomUUID(), "AE-A1", "link:a", "UNKNOWN", null, onset, "FEVER", "NON_SERIOUS"), "a reference is never reused");
        var t1 = svc.triage(a.as(a.reviewer()), id, "ROUTINE", "mild_event");
        assertEquals(t1, svc.triage(a.as(a.reviewer()), id, "ROUTINE", "mild_event"), "triage replay");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.triage(a.as(a.reviewer()), id, "URGENT", "mild_event"));
        var asg = svc.assign(a.as(a.reviewer()), id, a.assessor());
        assertEquals(asg, svc.assign(a.as(a.reviewer()), id, a.assessor()));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.assign(a.as(a.reviewer()), id, a.assessor2()));
        var done = svc.assess(a.as(a.assessor()), id, "COINCIDENTAL", "review:a");
        assertEquals(done, svc.assess(a.as(a.assessor()), id, "COINCIDENTAL", "review:a"), "assessment replay");
        UUID oid = UUID.randomUUID();
        var o = svc.recordOutcome(a.as(a.assessor()), id, oid, "RECOVERED", "review:o");
        assertEquals(o, svc.recordOutcome(a.as(a.assessor()), id, oid, "RECOVERED", "review:o"), "outcome replay adds nothing"); assertEquals(1, o.outcomes().size());
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.recordOutcome(a.as(a.assessor()), id, oid, "DIED", "review:o"), "same outcome id, different content");
        // No data (not zero) when nothing is assessed yet.
        assertNull(svc.report(b.as(b.reviewer())).meanHoursToAssessment()); assertEquals(0, svc.report(b.as(b.reviewer())).reports());
        unknown(b, "SERIOUS");
        var rb = svc.report(b.as(b.reviewer()));
        assertEquals(1, rb.awaitingAssessment()); assertEquals(1, rb.urgentAwaitingAssessment()); assertNull(rb.meanHoursToAssessment(), "missing is never zero");
        // Roles and tenant isolation.
        assertThrows(FoundationExceptions.Denied.class, () -> svc.submit(a.as(a.clinician()), UUID.randomUUID(), ref(), "link:z", "UNKNOWN", null, onset, "FEVER", "NON_SERIOUS"), "a reviewer cannot submit");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.triage(a.as(a.assessor()), id, "ROUTINE", "x"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.assign(a.as(a.reporter()), id, a.assessor()));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.recordOutcome(a.as(a.reporter()), id, UUID.randomUUID(), "RECOVERED", "review:o"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.detail(a.as(a.outsider()), id));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.report(a.as(a.outsider())));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.detail(principal(b.tenant(), a.reviewer()), id), "a grant in another tenant gives nothing");
        assertThrows(FoundationExceptions.Missing.class, () -> svc.detail(b.as(b.reviewer()), id), "another tenant cannot see the report");
        assertThrows(FoundationExceptions.Missing.class, () -> svc.assign(b.as(b.reviewer()), id, b.assessor()));
        UUID dose = dose(a, Instant.now().minus(2, ChronoUnit.DAYS));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.submit(b.as(b.reporter()), UUID.randomUUID(), ref(), "link:b", "LINKED_DOSE", dose, Instant.now().minusSeconds(60), "FEVER", "NON_SERIOUS"), "a dose of another tenant");
        assertEquals(r.reportId(), svc.reports(a.as(a.reviewer())).getFirst().reportId()); assertEquals(1, svc.reports(a.as(a.reviewer())).size());
    }
}

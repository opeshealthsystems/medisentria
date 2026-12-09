package com.opeshealth.medisentria.surveillance;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.surveillance.OutbreakService.*;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** MS-06-T01..T03 against PostgreSQL. Episodes and facility reports are privileged fixtures standing in for the owning modules. Synthetic data only. */
class OutbreakServiceIntegrationTest extends FoundationTestBase {
    @Autowired OutbreakService svc;

    private record Ctx(UUID tenant, String epi, String reviewer, String district) { Principal as(String who) { return principal(tenant, who); } }
    private Ctx ctx() {
        UUID t = UUID.randomUUID();
        Ctx c = new Ctx(t, subject("epi"), subject("rev"), subject("dis"));
        grant(t, c.epi(), "epidemiologist", "outbreak_detection"); grant(t, c.reviewer(), "government_reviewer", "outbreak_detection"); grant(t, c.district(), "district_officer", "outbreak_detection");
        return c;
    }
    private void episode(Ctx c, String condition, String classification, String openedSql) {
        UUID e = UUID.randomUUID();
        adminSql("insert into disease_episode(tenant_id,episode_id,patient_link,code_system,code_version,condition_code,opened_by,opened_at) values (?,?,?,'ICD-10-WHO','2019',?,'fixture'," + openedSql + ")", c.tenant(), e, "link:" + e, condition);
        if (classification != null) adminSql("insert into episode_correction(tenant_id,episode_id,classification,reason_code,actor) values (?,?,?,'FIXTURE','fixture')", c.tenant(), e, classification);
    }
    /** An active facility whose monthly report fell due recently, with the given number of the expected reports received. */
    private void reporting(Ctx c, int expected, int received) {
        UUID f = UUID.randomUUID(), o = UUID.randomUUID();
        adminSql("insert into facility_submission(tenant_id,facility_ref,revision,official_code,authority_ref,registry_basis,licence_ref,licence_expiry,geography_code,representative_ref,submitted_by) values (?,?,1,?,'authority:syn','SYNTHETIC','lic:syn',current_date+365,'geo:syn','rep:syn','fixture')", c.tenant(), f, "SYN-" + f.toString().substring(0, 6));
        adminSql("insert into facility_event(tenant_id,facility_ref,revision,state,actor) values (?,?,1,'ACTIVATED','fixture')", c.tenant(), f);
        adminSql("insert into perf_obligation(tenant_id,obligation_id,facility_ref,period,expected_count,due_at,registered_by) values (?,?,?,'2026-11',?,now()-interval '1 day','fixture')", c.tenant(), o, f, expected);
        for (int i = 0; i < received; i++) adminSql("insert into perf_receipt(tenant_id,receipt_id,obligation_id,report_ref,reported_cases,quality,recorded_by) values (?,?,?,?,1,'COMPLETE','fixture')", c.tenant(), UUID.randomUUID(), o, "report:" + i);
    }
    private UUID approved(Ctx c, int window, int minCases, int minCompleteness) {
        UUID id = UUID.randomUUID(); svc.propose(c.as(c.epi()), id, "B50", window, minCases, minCompleteness, "v" + UUID.randomUUID().toString().substring(0, 6)); svc.decide(c.as(c.reviewer()), id, "APPROVE", "approval:th"); return id;
    }

    @Test void approvedThresholdOverEffectiveCasesRaisesASignalNotAnOutbreak() { // MS-06-T01
        Ctx c = ctx(); UUID th = approved(c, 14, 3, 80);
        for (int i = 0; i < 3; i++) episode(c, "B50", "CONFIRMED", "now()-interval '2 days'");
        episode(c, "B50", "PROBABLE", "now()-interval '1 day'");
        episode(c, "B50", "SUSPECTED", "now()-interval '1 day'");        // suspected cases do not count
        episode(c, "B50", "CONFIRMED", "now()-interval '40 days'");        // outside the window
        episode(c, "A00", "CONFIRMED", "now()-interval '1 day'");          // another condition
        reporting(c, 4, 4);
        var e = svc.evaluate(c.as(c.epi()), UUID.randomUUID(), th, LocalDate.now());
        assertEquals(4, e.caseCount(), "three confirmed and one probable in the window"); assertEquals("THRESHOLD_EXCEEDED", e.outcome()); assertEquals("100.0", e.completenessPercent().toPlainString());
        assertEquals("SIGNAL_FOR_REVIEW_NOT_A_CONFIRMED_OUTBREAK", e.note(), "a threshold signal is not a confirmed outbreak");
        assertEquals(e, svc.evaluate(c.as(c.epi()), UUID.randomUUID(), th, LocalDate.now()), "one evaluation per threshold and day: no duplicate signal");
        assertEquals(1, svc.evaluations(c.as(c.district())).size());
        var inv = svc.review(c.as(c.epi()), e.evaluationId(), "INVESTIGATE", null);
        assertEquals("INVESTIGATE", inv.review()); assertEquals(inv, svc.review(c.as(c.epi()), e.evaluationId(), "INVESTIGATE", null));
        var rep = svc.report(c.as(c.reviewer()));
        assertEquals(1, rep.signals()); assertEquals(1, rep.investigated()); assertEquals(0, rep.falseSignalPercent());
    }

    @Test void lowCompletenessNeverMeansNoOutbreakAndUnapprovedOrSelfApprovedThresholdsAreRefused() { // MS-06-T02
        Ctx c = ctx(); UUID th = approved(c, 14, 3, 80);
        episode(c, "B50", "CONFIRMED", "now()-interval '1 day'");
        var unknown = svc.evaluate(c.as(c.epi()), UUID.randomUUID(), th, LocalDate.now());
        assertEquals("INCONCLUSIVE_LOW_COMPLETENESS", unknown.outcome(), "no reporting data at all: unknown, not 'no outbreak'"); assertNull(unknown.completenessPercent());
        assertEquals("REPORTING_TOO_INCOMPLETE_TO_CONCLUDE", unknown.note());
        reporting(c, 10, 3);
        var low = svc.evaluate(c.as(c.epi()), UUID.randomUUID(), th, LocalDate.now().minusDays(1));
        assertEquals("INCONCLUSIVE_LOW_COMPLETENESS", low.outcome(), "30% of expected reports received: too incomplete to conclude"); assertEquals("30.0", low.completenessPercent().toPlainString());
        Ctx d = ctx(); UUID ok = approved(d, 14, 3, 50); reporting(d, 4, 4); episode(d, "B50", "CONFIRMED", "now()-interval '1 day'");
        var below = svc.evaluate(d.as(d.epi()), UUID.randomUUID(), ok, LocalDate.now());
        assertEquals("BELOW_THRESHOLD", below.outcome(), "adequate reporting and fewer cases: genuinely below threshold");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.review(d.as(d.epi()), below.evaluationId(), "DISMISS", "NOISE"), "nothing to review when below threshold");
        assertEquals(1, denials(d.tenant(), "NO_SIGNAL_TO_REVIEW"));
        UUID draft = UUID.randomUUID(); svc.propose(c.as(c.epi()), draft, "B50", 7, 2, 70, "draft1");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.evaluate(c.as(c.epi()), UUID.randomUUID(), draft, LocalDate.now()), "an unapproved threshold is not used");
        assertEquals(1, denials(c.tenant(), "THRESHOLD_NOT_APPROVED"));
        String both = subject("both"); grant(c.tenant(), both, "epidemiologist", "outbreak_detection"); grant(c.tenant(), both, "government_reviewer", "outbreak_detection");
        UUID own = UUID.randomUUID(); svc.propose(c.as(both), own, "B50", 7, 2, 70, "own1");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decide(c.as(both), own, "APPROVE", "approval:self"));
        assertEquals(1, denials(c.tenant(), "SELF_REVIEW_THRESHOLD"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decide(principal(c.tenant(), c.reviewer(), false), draft, "APPROVE", "approval:nomfa"));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.propose(c.as(c.epi()), UUID.randomUUID(), "B50", 7, 2, 70, "draft1"), "a version label is never reused");
        // Dismissal needs a reason and the false-signal rate is reported.
        for (int i = 0; i < 3; i++) episode(c, "B50", "CONFIRMED", "now()-interval '1 day'");
        UUID th2 = approved(c, 14, 3, 1);
        var sig = svc.evaluate(c.as(c.epi()), UUID.randomUUID(), th2, LocalDate.now());
        assertEquals("THRESHOLD_EXCEEDED", sig.outcome());
        assertThrows(IllegalArgumentException.class, () -> svc.review(c.as(c.epi()), sig.evaluationId(), "DISMISS", null), "dismissal needs a reason");
        assertEquals("DISMISS", svc.review(c.as(c.epi()), sig.evaluationId(), "DISMISS", "DATA_ENTRY_ERROR").review());
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.review(c.as(c.epi()), sig.evaluationId(), "INVESTIGATE", null));
        assertEquals(100.0, svc.report(c.as(c.reviewer())).falseSignalPercent());
    }

    @Test void replaysConflictsRolesAndTenantIsolation() { // MS-06-T03
        Ctx a = ctx(), b = ctx(); UUID th = approved(a, 14, 1, 1);
        UUID evalId = UUID.randomUUID(); var e = svc.evaluate(a.as(a.epi()), evalId, th, LocalDate.now().minusDays(1));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.evaluate(a.as(a.epi()), evalId, th, LocalDate.now()), "same id, different day");
        assertThrows(FoundationExceptions.Missing.class, () -> svc.detail(b.as(b.epi()), e.evaluationId()));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.evaluate(b.as(b.epi()), UUID.randomUUID(), th, LocalDate.now()), "another tenant's threshold is not usable");
        assertThrows(FoundationExceptions.Missing.class, () -> svc.review(b.as(b.epi()), e.evaluationId(), "INVESTIGATE", null));
        assertTrue(svc.evaluations(b.as(b.district())).isEmpty()); assertTrue(svc.thresholds(b.as(b.district())).isEmpty());
        assertThrows(FoundationExceptions.Denied.class, () -> svc.evaluate(a.as(a.district()), UUID.randomUUID(), th, LocalDate.now()), "a district officer reads, an epidemiologist evaluates");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.review(a.as(a.district()), e.evaluationId(), "INVESTIGATE", null));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.propose(a.as(a.district()), UUID.randomUUID(), "B50", 7, 2, 70, "x1"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.evaluations(a.as(subject("none"))));
        assertTrue(denials(a.tenant(), "NO_ACTIVE_GRANT") >= 1);
    }
}

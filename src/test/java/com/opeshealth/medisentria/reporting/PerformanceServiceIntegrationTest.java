package com.opeshealth.medisentria.reporting;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.reporting.PerformanceService.*;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** MS-36-T01..T03 against PostgreSQL. Facilities are privileged fixtures standing in for registry-verified facilities. Synthetic data only. */
class PerformanceServiceIntegrationTest extends FoundationTestBase {
    @Autowired PerformanceService svc;

    private record Ctx(UUID tenant, String district, String admin, String analyst) { Principal as(String who) { return principal(tenant, who); } }
    private Ctx ctx() {
        UUID t = UUID.randomUUID();
        Ctx c = new Ctx(t, subject("dis"), subject("adm"), subject("ana"));
        grant(t, c.district(), "district_officer", "facility_performance"); grant(t, c.admin(), "facility_admin", "facility_performance"); grant(t, c.analyst(), "analyst", "facility_performance");
        return c;
    }
    private UUID facility(Ctx c, String code, boolean active) {
        UUID f = UUID.randomUUID();
        adminSql("insert into facility_submission(tenant_id,facility_ref,revision,official_code,authority_ref,registry_basis,licence_ref,licence_expiry,geography_code,representative_ref,submitted_by) values (?,?,1,?,'authority:syn','SYNTHETIC','lic:syn',current_date+365,'geo:syn','rep:syn','fixture')", c.tenant(), f, code);
        if (active) adminSql("insert into facility_event(tenant_id,facility_ref,revision,state,actor) values (?,?,1,'ACTIVATED','fixture')", c.tenant(), f);
        return f;
    }
    private ObligationView obligation(Ctx c, UUID f, String period, int expected, Instant due) { return svc.register(c.as(c.district()), UUID.randomUUID(), f, period, expected, due); }
    private static Instant future() { return Instant.now().plus(Duration.ofDays(3)); }
    private static Instant past() { return Instant.now().minus(Duration.ofDays(3)); }

    @Test void onlyActiveFacilitiesOweReports() { // MS-36-T01
        Ctx c = ctx();
        UUID active = facility(c, "SYN-001", true), dormant = facility(c, "SYN-002", false);
        assertEquals(1, svc.eligibleFacilities(c.as(c.district())).size());
        assertThrows(FoundationExceptions.Rejected.class, () -> obligation(c, dormant, "2026-11", 1, future()), "a facility that is not active is not an eligible reporter");
        assertEquals(1, denials(c.tenant(), "FACILITY_NOT_ACTIVE"));
        UUID id = UUID.randomUUID(); Instant due = future();
        var o = svc.register(c.as(c.district()), id, active, "2026-11", 2, due);
        assertEquals(o, svc.register(c.as(c.district()), id, active, "2026-11", 2, due), "identical replay changes nothing");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.register(c.as(c.district()), id, active, "2026-11", 3, due));
        assertThrows(FoundationExceptions.Conflict.class, () -> obligation(c, active, "2026-11", 2, due), "one obligation per facility and month");
        assertEquals("NOT_YET_DUE", o.status());
        assertThrows(FoundationExceptions.Denied.class, () -> svc.register(c.as(c.admin()), UUID.randomUUID(), active, "2026-10", 1, due), "a facility administrator does not register obligations");
    }

    /** A closed facility owes nothing for the month it closed in or later ones, and goes on owing the months before. */
    @Test void closureCountsFromTheMonthItHappened() {
        Ctx c = ctx();
        String decider = subject("dec"); grant(c.tenant(), decider, "district_officer", "facility_performance");
        UUID open = facility(c, "SYN-O", false), closed = facility(c, "SYN-C", false), back = facility(c, "SYN-B", false);
        for (UUID f : new UUID[] { open, closed, back }) at(c, f, "ACTIVATED", "2025-12-01");
        at(c, closed, "SUSPENDED", "2026-03-15"); at(c, back, "SUSPENDED", "2026-02-10"); at(c, back, "ACTIVATED", "2026-03-20");
        UUID rule = UUID.randomUUID();
        calendar.propose(c.as(c.district()), new ReportingCalendarService.RuleCommand(rule, "2026-01", 1, 10, "order:synthetic"));
        calendar.decide(c.as(decider), rule, "APPROVE", "approval:synthetic");
        assertEquals(3, calendar.open(c.as(c.district()), "2026-01").created());
        assertEquals(2, calendar.open(c.as(c.district()), "2026-02").created(), "closed at the end of February: not owed");
        assertEquals(2, calendar.open(c.as(c.district()), "2026-03").created(), "reopened before the end of March");
        assertEquals(java.util.Set.of("SYN-O", "SYN-C"), svc.report(c.as(c.analyst()), "2026-02").rows().stream().map(Row::officialCode).collect(java.util.stream.Collectors.toSet()), "February stays owed by a facility that closed in March");
        assertEquals(0, svc.report(c.as(c.analyst()), "2026-02").excludedIneligible());
        assertThrows(FoundationExceptions.Rejected.class, () -> obligation(c, closed, "2026-04", 1, past()));
        var late = svc.list(c.as(c.analyst())).stream().filter(o -> o.period().equals("2026-02") && o.officialCode().equals("SYN-C")).findFirst().orElseThrow();
        assertTrue(late.eligible());
        assertEquals(1, svc.receive(c.as(c.admin()), UUID.randomUUID(), late.obligationId(), "report:late", 2, "COMPLETE").receipts().size(), "the outstanding February report can still arrive");
    }
    private void at(Ctx c, UUID f, String state, String day) { adminSql("insert into facility_event(tenant_id,facility_ref,revision,state,actor,occurred_at) values (?,?,1,?,'fixture',?::timestamptz)", c.tenant(), f, state, day + " 12:00:00+01"); }

    @Test void zeroCasesMustBeStatedNotAssumed() {
        Ctx c = ctx();
        var o = obligation(c, facility(c, "SYN-Z", true), "2026-10", 2, future());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.receive(c.as(c.admin()), UUID.randomUUID(), o.obligationId(), "report:z-1", 0, "COMPLETE", false));
        assertEquals(1, denials(c.tenant(), "ZERO_NOT_CONFIRMED"));
        assertTrue(svc.detail(c.as(c.admin()), o.obligationId()).receipts().isEmpty(), "nothing was recorded");
        assertEquals(Boolean.TRUE, svc.receive(c.as(c.admin()), UUID.randomUUID(), o.obligationId(), "report:z-1", 0, "COMPLETE", true).receipts().getFirst().zeroConfirmed());
        assertNull(svc.receive(c.as(c.admin()), UUID.randomUUID(), o.obligationId(), "report:z-2", 3, "COMPLETE", false).receipts().getLast().zeroConfirmed());
    }

    @Test void obligationsArePagedWithoutLossOrRepeat() { // MS-36-P01 cursor
        Ctx c = ctx();
        for (int i = 0; i < 5; i++) obligation(c, facility(c, "SYN-P" + i, true), "2026-10", 1, future());
        java.util.Set<UUID> seen = new java.util.HashSet<>(); String cursor = null; int pages = 0;
        do { var page = svc.listPage(c.as(c.analyst()), cursor, 2); page.items().forEach(o -> assertTrue(seen.add(o.obligationId()))); cursor = page.nextCursor(); pages++; } while (cursor != null);
        assertEquals(5, seen.size()); assertEquals(3, pages);
        assertThrows(IllegalArgumentException.class, () -> svc.listPage(c.as(c.analyst()), "broken", 2));
    }

    @Test void completenessTimelinessAndNoReportIsNeverZero() { // MS-36-T02
        Ctx c = ctx();
        UUID a = facility(c, "SYN-A", true), b = facility(c, "SYN-B", true), d = facility(c, "SYN-D", true), gone = facility(c, "SYN-G", true);
        var oa = obligation(c, a, "2026-10", 2, past()); // overdue obligation
        var ob = obligation(c, b, "2026-10", 1, future());
        var od = obligation(c, d, "2026-10", 1, past()); // never reports
        var og = obligation(c, gone, "2026-10", 1, future());
        // Facility A sends one of two reports (late, because the due date has passed) and one of them says zero cases explicitly.
        var r1 = svc.receive(c.as(c.admin()), UUID.randomUUID(), oa.obligationId(), "report:a-1", 0, "COMPLETE", true);
        assertEquals("INCOMPLETE", r1.status()); assertEquals(0, r1.receipts().getFirst().reportedCases()); assertFalse(r1.receipts().getFirst().onTime());
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.receive(c.as(c.admin()), UUID.randomUUID(), oa.obligationId(), "report:a-1", 5, "COMPLETE"), "the same report is never counted twice");
        var r2 = svc.receive(c.as(c.admin()), UUID.randomUUID(), oa.obligationId(), "report:a-2", 4, "COMPLETE");
        assertEquals("COMPLETE_BUT_LATE_OR_POOR", r2.status());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.receive(c.as(c.admin()), UUID.randomUUID(), oa.obligationId(), "report:a-3", 1, "COMPLETE"));
        assertEquals(1, denials(c.tenant(), "EXPECTED_COUNT_REACHED"));
        var rb = svc.receive(c.as(c.admin()), UUID.randomUUID(), ob.obligationId(), "report:b-1", 7, "COMPLETE");
        assertEquals("ON_TRACK", rb.status()); assertTrue(rb.receipts().getFirst().onTime());
        UUID rid = UUID.randomUUID();
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.receive(c.as(c.district()), rid, ob.obligationId(), "report:b-2", 1, "COMPLETE"), "district officers may record receipts but the expected count is already met");
        // The facility that never reported shows as no report, not as zero cases. A facility later suspended is excluded, not compared.
        adminSql("insert into facility_event(tenant_id,facility_ref,revision,state,actor) values (?,?,1,'SUSPENDED','fixture')", c.tenant(), gone);
        var rep = svc.report(c.as(c.analyst()), "2026-10");
        assertEquals(3, rep.rows().size()); assertEquals(1, rep.excludedIneligible()); assertEquals(1, rep.facilitiesNoReport());
        var none = rep.rows().stream().filter(x -> x.facilityRef().equals(d)).findFirst().get();
        assertEquals("NO_REPORT_RECEIVED", none.status()); assertNull(none.casesReported(), "no report is not zero cases"); assertNull(none.timelinessPercent());
        var zero = rep.rows().stream().filter(x -> x.facilityRef().equals(a)).findFirst().get();
        assertEquals(4L, zero.casesReported()); assertEquals("100.0", zero.completenessPercent()); assertEquals("0.0", zero.timelinessPercent());
        assertEquals("75.0", rep.overallCompletenessPercent()); // 3 reports received of 4 expected, eligible reporters only
        obligation(c, a, "2026-09", 1, past());
        var two = svc.report(c.as(c.analyst()), "2026-09", "2026-10");
        assertEquals(4, two.rows().size()); assertEquals("60.0", two.overallCompletenessPercent(), "3 of 5 over both months"); assertEquals(2, two.facilitiesNoReport());
        assertEquals(java.util.List.of("2026-09", "2026-10"), two.rows().stream().filter(x -> x.facilityRef().equals(a)).map(Row::month).toList());
        assertEquals(rep, svc.report(c.as(c.analyst()), "2026-10", "2026-10"));
        assertThrows(IllegalArgumentException.class, () -> svc.report(c.as(c.analyst()), "2026-10", "2026-09"));
        assertThrows(IllegalArgumentException.class, () -> svc.report(c.as(c.analyst()), "2025-01", "2026-01"), "more than twelve months is refused, not cut off");
    }

    @Test void aFacilityAnswersFeedbackWithACorrectedReportOrAnExplanation() { // SUR-F-P11-T1
        Ctx a = ctx(); UUID f = facility(a, "SYN-R", true);
        var o = obligation(a, f, "2026-09", 1, future()); UUID receipt = UUID.randomUUID();
        svc.receive(a.as(a.admin()), receipt, o.obligationId(), new ReceiptCommand("report:v1", 12, "COMPLETE", false, 40, 25));
        assertThrows(IllegalArgumentException.class, () -> svc.receive(a.as(a.admin()), UUID.randomUUID(), o.obligationId(), new ReceiptCommand("report:x", 1, "COMPLETE", false, 40, null)), "the two record counts go together");
        UUID task = UUID.randomUUID();
        assertEquals("OPEN", svc.assignTask(a.as(a.district()), task, o.obligationId(), "SHORTENED_REPORT", a.admin()).tasks().getFirst().state(), "a shortened report can be questioned although it arrived on time");
        UUID rev = UUID.randomUUID(); var better = new ReceiptCommand("report:v2", 19, "COMPLETE", false, 40, 40);
        var revised = svc.revise(a.as(a.admin()), receipt, rev, better, "FILE_CUT_SHORT");
        assertEquals(revised, svc.revise(a.as(a.admin()), receipt, rev, better, "FILE_CUT_SHORT"), "replay changes nothing");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.revise(a.as(a.admin()), receipt, rev, better, "OTHER"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.revise(a.as(a.admin()), receipt, UUID.randomUUID(), better, "AGAIN"), "a version that changes nothing is refused");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.revise(a.as(a.analyst()), receipt, UUID.randomUUID(), better, "X"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.revise(a.as(a.admin()), receipt, UUID.randomUUID(), new ReceiptCommand("report:v3", 0, "COMPLETE", false, null, null), "X"), "zero must be stated in a new version too");
        assertEquals(1, revised.receipts().size(), "still one report"); assertEquals(19, revised.receipts().getFirst().reportedCases()); assertEquals(1, revised.receipts().getFirst().revisions()); assertTrue(revised.receipts().getFirst().onTime());
        assertEquals(19L, svc.report(a.as(a.analyst()), "2026-09").rows().getFirst().casesReported(), "the report counts the corrected figure once");
        assertEquals(12, adminCount("select reported_cases from perf_receipt where tenant_id=? and receipt_id=?", a.tenant(), receipt), "the first version is kept");
        svc.completeTask(a.as(a.admin()), task, "report:v2"); assertEquals("VERIFIED", svc.verifyTask(a.as(a.district()), task, true).tasks().getFirst().state());
        // Nothing can be sent for a month the facility was flooded: it explains, and a second person accepts the explanation. The report stays missing.
        var lost = obligation(a, facility(a, "SYN-S", true), "2026-09", 1, past()); UUID ask = UUID.randomUUID();
        svc.assignTask(a.as(a.district()), ask, lost.obligationId(), "MISSING_REPORT", a.admin());
        assertThrows(IllegalArgumentException.class, () -> svc.completeTask(a.as(a.admin()), ask, "letter:1", "not a code!"));
        assertEquals("REGISTER_LOST", svc.completeTask(a.as(a.admin()), ask, "letter:1", "REGISTER_LOST").tasks().getFirst().explanation());
        var accepted = svc.verifyTask(a.as(a.district()), ask, true);
        assertEquals("VERIFIED", accepted.tasks().getFirst().state()); assertEquals("NO_REPORT_RECEIVED", accepted.status());
        Ctx b = ctx(); assertThrows(FoundationExceptions.Missing.class, () -> svc.revise(b.as(b.admin()), receipt, UUID.randomUUID(), better, "X"));
    }

    @Test void correctiveTasksNeedIndependentVerificationAndTenantsAreIsolated() { // MS-36-T03
        Ctx a = ctx(), b = ctx();
        UUID f = facility(a, "SYN-T", true);
        var ok = obligation(a, f, "2026-09", 1, future());
        svc.receive(a.as(a.admin()), UUID.randomUUID(), ok.obligationId(), "report:t-1", 1, "COMPLETE");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.assignTask(a.as(a.district()), UUID.randomUUID(), ok.obligationId(), "FOLLOW_UP", a.admin()), "no task for a facility that is on track");
        assertEquals(1, denials(a.tenant(), "NOT_BEHIND"));
        UUID f2 = facility(a, "SYN-U", true);
        var late = obligation(a, f2, "2026-09", 1, past());
        UUID task = UUID.randomUUID();
        var t1 = svc.assignTask(a.as(a.district()), task, late.obligationId(), "MISSING_REPORT", a.admin());
        assertEquals(t1, svc.assignTask(a.as(a.district()), task, late.obligationId(), "MISSING_REPORT", a.admin()), "replay changes nothing");
        assertEquals("OPEN", t1.tasks().getFirst().state());
        String other = subject("fadm"); grant(a.tenant(), other, "facility_admin", "facility_performance");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.completeTask(a.as(other), task, "evidence:fix"), "only the assignee completes it");
        var done = svc.completeTask(a.as(a.admin()), task, "evidence:fix-1");
        assertEquals("DONE", done.tasks().getFirst().state());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.verifyTask(a.as(a.district()), task, true), "still no report received: remediation cannot be verified");
        assertEquals(1, denials(a.tenant(), "STILL_BEHIND"));
        svc.receive(a.as(a.admin()), UUID.randomUUID(), late.obligationId(), "report:u-1", 2, "COMPLETE");
        String both = subject("both"); grant(a.tenant(), both, "district_officer", "facility_performance"); grant(a.tenant(), both, "facility_admin", "facility_performance");
        UUID own = UUID.randomUUID(); svc.assignTask(a.as(a.district()), own, late.obligationId(), "LATE_REPORT", both); svc.completeTask(a.as(both), own, "evidence:fix-2");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.verifyTask(a.as(both), own, true), "the person who did the work cannot verify it");
        assertEquals(1, denials(a.tenant(), "SELF_VERIFY"));
        var verified = svc.verifyTask(a.as(a.district()), task, true);
        assertEquals("VERIFIED", verified.tasks().getFirst().state()); assertEquals(verified, svc.verifyTask(a.as(a.district()), task, true));
        assertEquals(1L, svc.report(a.as(a.analyst()), "2026-09").rows().stream().mapToLong(Row::openTasks).sum(), "the unverified task is still open");
        // Isolation and roles.
        assertThrows(FoundationExceptions.Missing.class, () -> svc.detail(b.as(b.analyst()), late.obligationId()));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.receive(b.as(b.admin()), UUID.randomUUID(), late.obligationId(), "report:x", 1, "COMPLETE"));
        assertTrue(svc.list(b.as(b.analyst())).isEmpty()); assertTrue(svc.eligibleFacilities(b.as(b.district())).isEmpty());
        assertThrows(FoundationExceptions.Denied.class, () -> svc.assignTask(a.as(a.analyst()), UUID.randomUUID(), late.obligationId(), "X_CODE", a.admin()));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.list(a.as(subject("none"))));
        assertTrue(denials(a.tenant(), "NO_ACTIVE_GRANT") >= 2);
    }

    @Test void anIdenticalRegisterReplayAtANanosecondEdgeIsNotARequestIdReuse() { // replay precision regression
        Ctx c = ctx();
        UUID active = facility(c, "SYN-009", true);
        UUID id = UUID.randomUUID();
        Instant due = future().truncatedTo(java.time.temporal.ChronoUnit.SECONDS).plusNanos(999_999_999);
        var o = svc.register(c.as(c.district()), id, active, "2026-11", 2, due);
        assertEquals(o, svc.register(c.as(c.district()), id, active, "2026-11", 2, due), "identical replay is accepted unchanged");
    }

    @Autowired ReportingCalendarService calendar;
    private static final ReportingCalendarService.RuleCommand rule(String first, int expected, int due) { return new ReportingCalendarService.RuleCommand(UUID.randomUUID(), first, expected, due, "basis:syn"); }

    @Test void anApprovedCalendarOpensTheMonthForEveryActiveFacilityOnce() {
        Ctx c = ctx(); String second = subject("dis2"); grant(c.tenant(), second, "district_officer", "facility_performance");
        UUID a = facility(c, "SYN-A", true), b = facility(c, "SYN-B", true); facility(c, "SYN-X", false);
        assertThrows(FoundationExceptions.Rejected.class, () -> calendar.open(c.as(c.district()), "2026-05"), "no approved rule, nothing is expected");
        assertEquals(1, denials(c.tenant(), "NO_APPROVED_CALENDAR"));
        var first = rule("2026-04", 1, 5); var v = calendar.propose(c.as(c.district()), first);
        assertEquals(v, calendar.propose(c.as(c.district()), first), "identical replay changes nothing");
        assertThrows(FoundationExceptions.Rejected.class, () -> calendar.decide(c.as(c.district()), v.ruleId(), "APPROVE", "approval:x")); assertEquals(1, denials(c.tenant(), "SELF_APPROVAL"));
        assertThrows(FoundationExceptions.Denied.class, () -> calendar.decide(principal(c.tenant(), second, false), v.ruleId(), "APPROVE", "approval:x"), "approval needs a fresh second step");
        assertEquals("APPROVED", calendar.decide(c.as(second), v.ruleId(), "APPROVE", "approval:x").state());
        assertThrows(FoundationExceptions.Rejected.class, () -> calendar.open(c.as(c.district()), "2026-03"), "before the first month of the rule");
        svc.register(c.as(c.district()), UUID.randomUUID(), a, "2026-05", 4, past()); // added by hand earlier: kept as it is
        var o = calendar.open(c.as(c.district()), "2026-05");
        assertEquals(1, o.created()); assertEquals(1, o.alreadyThere());
        assertEquals(0, calendar.open(c.as(second), "2026-05").created(), "opening again adds nothing");
        assertEquals(2, svc.list(c.as(c.analyst())).size());
        var ob = svc.list(c.as(c.analyst())).stream().filter(x -> x.facilityRef().equals(b)).findFirst().orElseThrow();
        assertEquals(1, ob.expected()); assertEquals(Instant.parse("2026-06-05T22:59:59Z"), ob.dueAt(), "the end of 5 June in Cameroon");
        // A later rule applies from its own first month only.
        var later = calendar.propose(c.as(second), rule("2026-07", 2, 10)); calendar.decide(c.as(c.district()), later.ruleId(), "APPROVE", "approval:y");
        calendar.open(c.as(c.district()), "2026-06"); calendar.open(c.as(c.district()), "2026-07");
        assertEquals(java.util.List.of(1, 2), svc.list(c.as(c.analyst())).stream().filter(x -> x.facilityRef().equals(b) && !x.period().equals("2026-05")).sorted(java.util.Comparator.comparing(ObligationView::period)).map(ObligationView::expected).toList());
        assertThrows(FoundationExceptions.Denied.class, () -> calendar.open(c.as(c.analyst()), "2026-05"));
        assertThrows(IllegalArgumentException.class, () -> calendar.open(c.as(c.district()), "2099-01")); assertThrows(IllegalArgumentException.class, () -> calendar.propose(c.as(c.district()), rule("2026-04", 0, 5)));
        Ctx other = ctx(); assertTrue(calendar.rules(other.as(other.analyst())).isEmpty(), "another organisation sees none of it");
    }

    @Test void anUnusualMonthIsFlaggedButStillCounted() {
        Ctx c = ctx(); UUID f = facility(c, "SYN-U", true);
        int[] cases = { 20, 22, 18 };
        for (int i = 0; i < 3; i++) { var o = obligation(c, f, "2026-0" + (i + 1), 1, past()); var r = svc.receive(c.as(c.admin()), UUID.randomUUID(), o.obligationId(), "report:u" + i, cases[i], "COMPLETE"); assertFalse(r.unusual()); assertNull(r.usualCases(), "too little history to judge"); }
        var high = svc.receive(c.as(c.admin()), UUID.randomUUID(), obligation(c, f, "2026-04", 1, past()).obligationId(), "report:u4", 60, "COMPLETE");
        assertTrue(high.unusual()); assertEquals(20L, high.usualCases());
        var row = svc.report(c.as(c.analyst()), "2026-04").rows().getFirst(); assertTrue(row.unusual()); assertEquals(60L, row.casesReported(), "kept and counted");
        assertTrue(svc.receive(c.as(c.admin()), UUID.randomUUID(), obligation(c, f, "2026-05", 1, past()).obligationId(), "report:u5", 0, "COMPLETE", true).unusual(), "a sudden zero is a question too");
        assertFalse(PerformanceService.unusual(59, 20, 3, 10)); assertFalse(PerformanceService.unusual(9, 1, 3, 10), "a small difference is never flagged"); assertFalse(PerformanceService.unusual(7, 20, 3, 14));
    }
}

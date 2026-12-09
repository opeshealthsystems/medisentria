package com.opeshealth.medisentria.programmes;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.programmes.ImmunisationService.DoseRule;
import com.opeshealth.medisentria.programmes.ImmunisationService.ScheduleCommand;
import com.opeshealth.medisentria.programmes.VaccinationCampaignService.*;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** MS-12-T01..T03 against PostgreSQL. The approved MS-11 schedule is created through the real immunisation service. Synthetic data only. */
class VaccinationCampaignIntegrationTest extends FoundationTestBase {
    @Autowired VaccinationCampaignService svc;
    @Autowired ImmunisationService imm;

    private record Ctx(UUID tenant, String planner, String planner2, String lead, String lead2, String epi, String epi2, String reviewer, String both) { Principal as(String who) { return principal(tenant, who); } }
    private Ctx ctx(boolean schedule) {
        UUID t = UUID.randomUUID();
        Ctx c = new Ctx(t, subject("pl"), subject("pl"), subject("sl"), subject("sl"), subject("epi"), subject("epi"), subject("rr"), subject("both"));
        String p = "vaccination_campaigns";
        grant(t, c.planner(), "campaign_planner", p); grant(t, c.planner2(), "campaign_planner", p); grant(t, c.lead(), "campaign_site_lead", p); grant(t, c.lead2(), "campaign_site_lead", p);
        grant(t, c.epi(), "epi_officer", p); grant(t, c.epi2(), "epi_officer", p); grant(t, c.reviewer(), "report_reviewer", p);
        grant(t, c.both(), "campaign_planner", p); grant(t, c.both(), "epi_officer", p);
        if (schedule) {
            String pro = subject("gp"), apr = subject("ga");
            grant(t, pro, "government_reviewer", "immunisation_programme"); grant(t, apr, "government_reviewer", "immunisation_programme");
            UUID s = UUID.randomUUID();
            imm.proposeSchedule(principal(t, pro), new ScheduleCommand(s, "Synthetic schedule", "camp-v1", List.of(new DoseRule("MEASLES", 1, 270, null, 270, 30))));
            imm.decideSchedule(principal(t, apr), s, "APPROVE", "approval:syn-schedule");
        }
        return c;
    }
    private static final LocalDate START = LocalDate.now(ZoneOffset.UTC).minusDays(5), END = LocalDate.now(ZoneOffset.UTC).plusDays(5);
    private CampaignView plan(Ctx c, String ref, String round) { return svc.plan(c.as(c.planner()), UUID.randomUUID(), ref, "Synthetic measles campaign", "MEASLES", round, START, END); }
    private static LocalDate day(int back) { return LocalDate.now(ZoneOffset.UTC).minusDays(back); }

    @Test void planTargetAssignEvidenceReconcileAndCloseWithCoverageAndWastage() { // MS-12-T01
        Ctx c = ctx(true);
        UUID id = UUID.randomUUID();
        var planned = svc.plan(c.as(c.planner()), id, "CMP-1", "Synthetic measles campaign", "MEASLES", "ROUND-1", START, END);
        assertEquals("OPEN", planned.status()); assertEquals("camp-v1", planned.scheduleVersion()); assertEquals(c.planner(), planned.planner());
        assertEquals(planned, svc.plan(c.as(c.planner()), id, "CMP-1", "Synthetic measles campaign", "MEASLES", "ROUND-1", START, END), "replay");
        UUID tg = UUID.randomUUID();
        svc.proposeTarget(c.as(c.planner()), id, tg, "area-1", 1000, "census:syn-1");
        assertNull(svc.detail(c.as(c.epi()), id).coveragePercent(), "no approved denominator: coverage is null, not zero");
        assertEquals(1000L, svc.decideTarget(c.as(c.epi()), id, tg, "APPROVE", "approval:t1").approvedDenominator());
        UUID a1 = UUID.randomUUID(), a2 = UUID.randomUUID();
        svc.assign(c.as(c.planner()), id, a1, "site-a", "team-1", c.lead(), "LOT-1", 600);
        svc.assign(c.as(c.planner()), id, a2, "site-b", "team-2", c.lead2(), "LOT-1", 500);
        svc.recordEvidence(c.as(c.lead()), id, a1, UUID.randomUUID(), day(2), 410, 20, 0, "tally:a-1");
        UUID ev = UUID.randomUUID();
        var withEv = svc.recordEvidence(c.as(c.lead()), id, a1, ev, day(1), 150, 10, 10, "tally:a-2");
        assertEquals(withEv, svc.recordEvidence(c.as(c.lead()), id, a1, ev, day(1), 150, 10, 10, "tally:a-2"), "evidence replay");
        svc.recordEvidence(c.as(c.lead2()), id, a2, UUID.randomUUID(), day(1), 300, 50, 150, "tally:b-1");
        var v = svc.detail(c.as(c.planner()), id);
        assertEquals(860, v.administered()); assertEquals("86.0", v.coveragePercent()); assertEquals(1100, v.issued());
        // a1 balanced (600), a2 balanced (500): nothing to write off. Reconcile, then close by an independent epi officer.
        svc.reconcile(c.as(c.epi()), id, a1, null); svc.reconcile(c.as(c.epi()), id, a2, null);
        var rep = svc.report(c.as(c.reviewer()));
        assertEquals(1, rep.rounds().size()); assertEquals("86.0", rep.rounds().getFirst().coveragePercent()); assertEquals("7.3", rep.rounds().getFirst().wastagePercent()); assertTrue(rep.exceptions().isEmpty());
        var closed = svc.close(c.as(c.epi2()), id, "review:close-1");
        assertEquals("CLOSED", closed.status()); assertEquals("review:close-1", closed.reviewRef());
        assertEquals(0, adminCount("select count(*) from imm_dose where tenant_id=?", c.tenant()), "campaign totals never become individual vaccination records");
        assertEquals(0, adminCount("select count(*) from imm_person where tenant_id=?", c.tenant()));
    }

    @Test void denominatorLotBalanceAndSeparationOfDutiesInvariants() { // MS-12-T02
        Ctx noSched = ctx(false);
        assertThrows(FoundationExceptions.Rejected.class, () -> plan(noSched, "CMP-X", "R1"));
        assertEquals(1, denials(noSched.tenant(), "NO_APPROVED_SCHEDULE"));
        Ctx c = ctx(true);
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.plan(c.as(c.planner()), UUID.randomUUID(), "CMP-Y", "Unknown vaccine", "NOTINSCHEDULE", "R1", START, END));
        assertEquals(1, denials(c.tenant(), "VACCINE_NOT_IN_SCHEDULE"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.plan(c.as(c.epi()), UUID.randomUUID(), "CMP-Z2", "x", "MEASLES", "R1", START, END), "an epi officer is not a planner");
        CampaignView camp = plan(c, "CMP-2", "R2"); UUID id = camp.campaignId();
        // Denominator: only approved targets count; second person with step-up.
        UUID tg = UUID.randomUUID();
        svc.proposeTarget(c.as(c.planner()), id, tg, "area-1", 2000, "census:syn");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decideTarget(c.as(c.planner()), id, tg, "APPROVE", "approval:x"), "a planner cannot approve");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decideTarget(principal(c.tenant(), c.epi(), false), id, tg, "APPROVE", "approval:x"), "step-up needed");
        assertEquals(1, denials(c.tenant(), "STEP_UP_REQUIRED"));
        UUID own = UUID.randomUUID();
        svc.proposeTarget(c.as(c.both()), id, own, "area-2", 500, "census:syn2");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decideTarget(c.as(c.both()), id, own, "APPROVE", "approval:self"));
        assertEquals(1, denials(c.tenant(), "PROPOSER_CANNOT_APPROVE"));
        UUID a1 = UUID.randomUUID();
        svc.assign(c.as(c.planner()), id, a1, "site-a", "team-1", c.lead(), "LOT-9", 100);
        svc.recordEvidence(c.as(c.lead()), id, a1, UUID.randomUUID(), day(1), 60, 5, 0, "tally:1");
        var v = svc.detail(c.as(c.reviewer()), id);
        assertNull(v.approvedDenominator()); assertNull(v.coveragePercent(), "unapproved denominator: coverage is null, never zero or a percentage");
        assertNull(svc.report(c.as(c.reviewer())).rounds().getFirst().coveragePercent());
        svc.decideTarget(c.as(c.epi()), id, tg, "REJECT", "approval:r");
        assertNull(svc.detail(c.as(c.epi()), id).coveragePercent(), "a rejected target is not a denominator");
        // Evidence scope and limits.
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.recordEvidence(c.as(c.lead2()), id, a1, UUID.randomUUID(), day(2), 1, 0, 0, "tally:x"), "only the assigned site lead");
        assertEquals(1, denials(c.tenant(), "NOT_ASSIGNED_SITE_LEAD"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.recordEvidence(c.as(c.planner()), id, a1, UUID.randomUUID(), day(2), 1, 0, 0, "tally:x"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.recordEvidence(c.as(c.lead()), id, a1, UUID.randomUUID(), day(2), 40, 0, 0, "tally:x"), "more than issued");
        assertEquals(1, denials(c.tenant(), "EXCEEDS_ISSUED"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.recordEvidence(c.as(c.lead()), id, a1, UUID.randomUUID(), LocalDate.now(ZoneOffset.UTC).minusDays(30), 1, 0, 0, "tally:x"));
        assertEquals(1, denials(c.tenant(), "DAY_OUTSIDE_CAMPAIGN"));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.recordEvidence(c.as(c.lead()), id, a1, UUID.randomUUID(), day(1), 1, 0, 0, "tally:x"), "one line per day");
        assertThrows(IllegalArgumentException.class, () -> svc.recordEvidence(c.as(c.lead()), id, a1, UUID.randomUUID(), day(3), -1, 0, 0, "tally:x"));
        // Lot reconciliation: 100 issued, 65 accounted for, 35 unexplained.
        assertEquals(35, svc.detail(c.as(c.epi()), id).assignments().getFirst().unaccounted());
        assertEquals(1, svc.report(c.as(c.epi())).exceptions().size()); assertEquals("UNEXPLAINED_DIFFERENCE", svc.report(c.as(c.epi())).exceptions().getFirst().code());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.close(c.as(c.epi2()), id, "review:early"), "unexplained difference blocks the close");
        assertEquals(1, denials(c.tenant(), "UNEXPLAINED_DIFFERENCE"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.reconcile(c.as(c.epi()), id, a1, null), "a difference needs a reason");
        assertEquals(2, denials(c.tenant(), "UNEXPLAINED_DIFFERENCE"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.reconcile(c.as(c.lead()), id, a1, "lost"), "a site lead does not reconcile");
        var rec = svc.reconcile(c.as(c.epi()), id, a1, "cold_box_failure");
        assertEquals(0, rec.assignments().getFirst().unaccounted()); assertEquals(40, rec.assignments().getFirst().wasted(), "write-off counts as wastage"); assertEquals(35, rec.assignments().getFirst().writtenOff());
        assertEquals("WRITTEN_OFF", svc.report(c.as(c.epi())).exceptions().getFirst().code());
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.recordEvidence(c.as(c.lead()), id, a1, UUID.randomUUID(), day(3), 1, 0, 0, "tally:late"), "reconciled lots take no more evidence");
        // Closer: step-up, not the planner.
        assertThrows(FoundationExceptions.Denied.class, () -> svc.close(c.as(c.planner()), id, "review:x"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.close(principal(c.tenant(), c.epi2(), false), id, "review:x"));
        CampaignView mine = svc.plan(c.as(c.both()), UUID.randomUUID(), "CMP-3", "Own campaign", "MEASLES", "R3", START, END);
        UUID ma = UUID.randomUUID();
        svc.assign(c.as(c.both()), mine.campaignId(), ma, "site-z", "team-z", c.lead(), "LOT-Z", 10);
        svc.reconcile(c.as(c.epi()), mine.campaignId(), ma, "unused_returned_late");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.close(c.as(c.both()), mine.campaignId(), "review:self"), "the closer is not the planner");
        assertEquals(1, denials(c.tenant(), "CLOSER_IS_PLANNER"));
        assertEquals("CLOSED", svc.close(c.as(c.epi2()), id, "review:ok").status());
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.assign(c.as(c.planner()), id, UUID.randomUUID(), "site-q", "team-q", c.lead(), "LOT-Q", 5), "closed is read-only");
        // Void: someone other than the recorder, only before reconciliation.
        CampaignView w = plan(c, "CMP-4", "R4"); UUID wa = UUID.randomUUID(), we = UUID.randomUUID();
        svc.assign(c.as(c.planner()), w.campaignId(), wa, "site-w", "team-w", c.lead(), "LOT-W", 50);
        svc.recordEvidence(c.as(c.lead()), w.campaignId(), wa, we, day(1), 10, 0, 0, "tally:w");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.voidEvidence(c.as(c.lead()), w.campaignId(), we, "typo"));
        var voided = svc.voidEvidence(c.as(c.epi()), w.campaignId(), we, "typo");
        assertEquals(0, voided.administered()); assertEquals(50, voided.assignments().getFirst().unaccounted());
        assertEquals(10, svc.recordEvidence(c.as(c.lead()), w.campaignId(), wa, UUID.randomUUID(), day(1), 10, 0, 0, "tally:w2").administered(), "re-entry after void");
        UUID empty = plan(c, "CMP-5", "R5").campaignId();
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.close(c.as(c.epi2()), empty, "review:none"), "nothing assigned");
        assertEquals(1, denials(c.tenant(), "NO_ASSIGNMENTS"));
    }

    @Test void replaysConflictsRolesAndTenantIsolation() { // MS-12-T03
        Ctx a = ctx(true), b = ctx(true);
        UUID id = UUID.randomUUID();
        svc.plan(a.as(a.planner()), id, "CMP-A1", "Synthetic campaign", "MEASLES", "R1", START, END);
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.plan(a.as(a.planner()), id, "CMP-A2", "Synthetic campaign", "MEASLES", "R1", START, END), "same id, different reference");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.plan(a.as(a.planner()), UUID.randomUUID(), "CMP-A1", "Another", "MEASLES", "R1", START, END), "reference never reused");
        UUID tg = UUID.randomUUID();
        var t1 = svc.proposeTarget(a.as(a.planner()), id, tg, "area-1", 100, "census:1");
        assertEquals(t1, svc.proposeTarget(a.as(a.planner()), id, tg, "area-1", 100, "census:1"));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.proposeTarget(a.as(a.planner()), id, tg, "area-1", 101, "census:1"));
        var d1 = svc.decideTarget(a.as(a.epi()), id, tg, "APPROVE", "approval:1");
        assertEquals(d1, svc.decideTarget(a.as(a.epi()), id, tg, "APPROVE", "approval:1"));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.decideTarget(a.as(a.epi()), id, tg, "REJECT", "approval:1"));
        UUID as = UUID.randomUUID();
        var s1 = svc.assign(a.as(a.planner()), id, as, "site-a", "team-1", a.lead(), "LOT-1", 50);
        assertEquals(s1, svc.assign(a.as(a.planner()), id, as, "site-a", "team-1", a.lead(), "LOT-1", 50));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.assign(a.as(a.planner()), id, as, "site-a", "team-1", a.lead(), "LOT-1", 51));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.assign(a.as(a.planner()), id, UUID.randomUUID(), "site-a", "team-1", a.lead(), "LOT-1", 5), "same site, team and lot");
        UUID ev = UUID.randomUUID();
        var e1 = svc.recordEvidence(a.as(a.lead()), id, as, ev, day(1), 20, 1, 0, "tally:1");
        assertEquals(e1, svc.recordEvidence(a.as(a.lead()), id, as, ev, day(1), 20, 1, 0, "tally:1"));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.recordEvidence(a.as(a.lead()), id, as, ev, day(1), 21, 1, 0, "tally:1"));
        var r1 = svc.reconcile(a.as(a.epi()), id, as, "spoiled_in_transit");
        assertEquals(r1, svc.reconcile(a.as(a.epi()), id, as, "spoiled_in_transit"), "reconcile twice changes nothing");
        var cl = svc.close(a.as(a.epi2()), id, "review:1");
        assertEquals(cl, svc.close(a.as(a.epi2()), id, "review:1"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.plan(a.as(a.lead()), UUID.randomUUID(), "CMP-A9", "x", "MEASLES", "R1", START, END));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.report(a.as(a.lead())), "site leads read campaigns, not reports");
        assertEquals(1, svc.report(a.as(a.reviewer())).rounds().size());
        assertThrows(FoundationExceptions.Denied.class, () -> svc.campaigns(a.as(subject("none"))));
        assertTrue(denials(a.tenant(), "NO_ACTIVE_GRANT") >= 1);
        assertThrows(FoundationExceptions.Missing.class, () -> svc.detail(b.as(b.planner()), id));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.proposeTarget(b.as(b.planner()), id, UUID.randomUUID(), "x", 1, "census:1"));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.close(b.as(b.epi()), id, "review:x"));
        assertTrue(svc.campaigns(b.as(b.planner())).isEmpty()); assertTrue(svc.report(b.as(b.epi())).rounds().isEmpty());
        assertEquals(1, svc.campaigns(a.as(a.reviewer())).size());
    }
}

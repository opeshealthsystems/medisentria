package com.opeshealth.medisentria.programmes;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.foundation.geography.GeographyService;
import com.opeshealth.medisentria.foundation.geography.GeographyService.ImportCommand;
import com.opeshealth.medisentria.foundation.geography.GeographyService.UnitInput;
import com.opeshealth.medisentria.programmes.PreventionCampaignService.*;
import com.opeshealth.medisentria.reporting.PopulationService;
import com.opeshealth.medisentria.reporting.PopulationService.LineInput;
import com.opeshealth.medisentria.reporting.PopulationService.ProposeCommand;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** MS-28-T01..T03 against PostgreSQL. The denominator comes from a real approved MS-02 population version. Synthetic data only. */
class PreventionCampaignIntegrationTest extends FoundationTestBase {
    @Autowired PreventionCampaignService svc;
    @Autowired PopulationService population;
    @Autowired GeographyService geography;

    private static final String P = "prevention_campaigns";
    private static final int YEAR = LocalDate.now(ZoneOffset.UTC).getYear() - 1;
    private static final LocalDate START = LocalDate.now(ZoneOffset.UTC).minusDays(5), END = LocalDate.now(ZoneOffset.UTC).plusDays(5);
    private static LocalDate day(int back) { return LocalDate.now(ZoneOffset.UTC).minusDays(back); }

    private record Ctx(UUID tenant, String mgr, String mgr2, String sup, String sup2) { Principal as(String who) { return principal(tenant, who); } }
    private Ctx ctx(boolean withDenominator) {
        UUID t = UUID.randomUUID();
        Ctx c = new Ctx(t, subject("cm"), subject("cm"), subject("chw"), subject("chw"));
        grant(t, c.mgr(), "campaign_manager", P); grant(t, c.mgr2(), "campaign_manager", P); grant(t, c.sup(), "chw_supervisor", P); grant(t, c.sup2(), "chw_supervisor", P);
        String gs = subject("gs"), gr = subject("gr");
        grant(t, gs, "registry_steward", "registry_management"); grant(t, gr, "government_reviewer", "registry_management");
        UUID g = UUID.randomUUID();
        geography.importVersion(principal(t, gs), new ImportCommand(g, "CM", "authority:syn", LocalDate.of(2020, 1, 1),
            List.of(new UnitInput("REGION", "SYN-R1", "Area R1", null, LocalDate.of(2020, 1, 1), null), new UnitInput("DISTRICT", "SYN-D1", "Area D1", "SYN-R1", LocalDate.of(2020, 1, 1), null))));
        geography.publish(principal(t, gr), g, "approval:geo");
        if (withDenominator) {
            String st = subject("st"), rv = subject("pr");
            grant(t, st, "population_steward", "population_denominators"); grant(t, rv, "report_reviewer", "population_denominators");
            UUID v = UUID.randomUUID();
            population.propose(principal(t, st), new ProposeCommand(v, YEAR, "ESTIMATE", "census:synthetic", "synthetic method", null, new BigDecimal("95"), null, null,
                List.of(new LineInput("SYN-D1", "all", "all", 1000L, 990L, 1010L))));
            population.decide(principal(t, rv), v, "APPROVE", "approval:pop");
        }
        return c;
    }
    private final java.util.Map<String, String> sites = new java.util.HashMap<>();
    /** A synthetic ACTIVATED facility of the CORE-03 registry, as the "facility:<id>" site reference. */
    private String site(Ctx c, String key) {
        return sites.computeIfAbsent(c.tenant() + key, k -> {
            UUID f = UUID.randomUUID();
            adminSql("insert into facility_submission(tenant_id,facility_ref,revision,official_code,authority_ref,registry_basis,licence_ref,licence_expiry,geography_code,representative_ref,submitted_by) values (?,?,1,?,'authority:syn','NATIONAL_REGISTRY','lic:syn',current_date+365,'SYN-D1','rep:syn','fixture')",
                c.tenant(), f, "SYN-" + f.toString().substring(0, 8));
            adminSql("insert into facility_event(tenant_id,facility_ref,revision,state,actor) values (?,?,1,'ACTIVATED','fixture')", c.tenant(), f);
            return "facility:" + f;
        });
    }
    private CampaignView plan(Ctx c, String ref, String round) {
        return svc.plan(c.as(c.mgr()), UUID.randomUUID(), ref, "Synthetic net distribution", "ITN", round, "SYN-D1", "all", "all", YEAR, START, END);
    }
    private CampaignView approved(Ctx c, String ref, String round) { UUID id = plan(c, ref, round).campaignId(); return svc.decide(c.as(c.mgr2()), id, "APPROVE", "approval:" + ref); }

    @Test void approveAllocateDeliverReconcileAndCloseWithCoverageAndVariance() { // MS-28-T01
        Ctx c = ctx(true);
        UUID id = UUID.randomUUID();
        var planned = svc.plan(c.as(c.mgr()), id, "PC-1", "Synthetic net distribution", "ITN", "R1", "SYN-D1", "all", "all", YEAR, START, END);
        assertEquals("PLANNED", planned.status()); assertNull(planned.coveragePercent(), "no approved denominator yet: coverage unknown, not zero");
        assertEquals(planned, svc.plan(c.as(c.mgr()), id, "PC-1", "Synthetic net distribution", "ITN", "R1", "SYN-D1", "all", "all", YEAR, START, END), "replay");
        var ok = svc.decide(c.as(c.mgr2()), id, "APPROVE", "approval:pc-1");
        assertEquals("APPROVED", ok.status()); assertEquals(1000L, ok.denominator()); assertNotNull(ok.denominatorVersionId(), "the MS-02 version is snapshotted");
        UUID a1 = UUID.randomUUID(), a2 = UUID.randomUUID();
        svc.allocate(c.as(c.mgr()), id, a1, site(c, "a"), "LOT-1", c.sup(), 400);
        svc.allocate(c.as(c.mgr()), id, a2, site(c, "b"), "LOT-1", c.sup2(), 200);
        svc.deliver(c.as(c.sup()), id, a1, UUID.randomUUID(), "tally:a-1", "AGGREGATE", null, 300, 350, day(2));
        UUID d = UUID.randomUUID();
        var withInd = svc.deliver(c.as(c.sup2()), id, a2, d, "card:b-1", "INDIVIDUAL", "member:syn-1", 1, 2, day(1));
        assertEquals(withInd, svc.deliver(c.as(c.sup2()), id, a2, d, "card:b-1", "INDIVIDUAL", "member:syn-1", 1, 2, day(1)), "delivery replay");
        svc.deliver(c.as(c.sup2()), id, a2, UUID.randomUUID(), "tally:b-2", "AGGREGATE", null, 99, 150, day(1));
        var v = svc.detail(c.as(c.sup()), id);
        assertEquals(399, v.personsAggregate()); assertEquals(1, v.personsIndividual(), "aggregate and individual evidence are kept apart");
        assertEquals("40.0", v.coveragePercent()); assertEquals(600, v.allocated()); assertEquals(502, v.delivered());
        svc.reconcile(c.as(c.mgr()), id, a1, 50, null);
        var rec = svc.reconcile(c.as(c.mgr2()), id, a2, 40, "damaged_in_storage");
        assertEquals(8, rec.allocations().get(1).writtenOff()); assertEquals(0, rec.allocations().get(1).unaccounted());
        var rep = svc.report(c.as(c.sup()));
        assertEquals("prevention-coverage-1", rep.definitionVersion()); assertEquals("FRESH", rep.freshness());
        var r = rep.rounds().getFirst();
        assertEquals("40.0", r.coveragePercent()); assertEquals(90, r.unusedReturned()); assertEquals(8, r.writtenOff()); assertEquals("1.3", r.deliveryVariancePercent());
        assertEquals("WRITTEN_OFF", rep.exceptions().getFirst().code());
        var closed = svc.close(c.as(c.mgr2()), id, "review:pc-1");
        assertEquals("CLOSED", closed.status()); assertEquals("review:pc-1", closed.reviewRef());
        assertTrue(adminCount("select count(*) from audit_event where tenant_id=? and action='PREVENTION_READ'", c.tenant()) >= 1, "opening a campaign is audited");
    }

    @Test void denominatorDuplicateDeliveryAndBalanceInvariants() { // MS-28-T02
        Ctx none = ctx(false);
        UUID nid = plan(none, "PC-N", "R1").campaignId();
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decide(none.as(none.mgr2()), nid, "APPROVE", "approval:x"), "no approved MS-02 denominator");
        assertEquals(1, denials(none.tenant(), "PC_NO_APPROVED_DENOMINATOR"));
        assertNull(svc.report(none.as(none.mgr())).rounds().getFirst().coveragePercent(), "never zero, never invented");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.allocate(none.as(none.mgr()), nid, UUID.randomUUID(), "s", "L", none.sup(), 5));
        assertEquals(1, denials(none.tenant(), "PC_NOT_APPROVED"));

        Ctx c = ctx(true);
        UUID own = plan(c, "PC-2", "R2").campaignId();
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decide(c.as(c.mgr()), own, "APPROVE", "approval:self"));
        assertEquals(1, denials(c.tenant(), "PC_PLANNER_CANNOT_APPROVE"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decide(principal(c.tenant(), c.mgr2(), false), own, "APPROVE", "approval:x"), "step-up needed");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decide(c.as(c.sup()), own, "APPROVE", "approval:x"));
        UUID id = svc.decide(c.as(c.mgr2()), own, "APPROVE", "approval:2").campaignId();
        UUID a = UUID.randomUUID();
        svc.allocate(c.as(c.mgr()), id, a, site(c, "a"), "LOT-9", c.sup(), 10);
        svc.deliver(c.as(c.sup()), id, a, UUID.randomUUID(), "card:1", "INDIVIDUAL", "member:1", 1, 1, day(1));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.deliver(c.as(c.sup()), id, a, UUID.randomUUID(), "card:2", "INDIVIDUAL", "member:1", 1, 1, day(1)), "same member twice");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.deliver(c.as(c.sup()), id, a, UUID.randomUUID(), "card:1", "AGGREGATE", null, 3, 3, day(1)), "same delivery reference twice");
        assertEquals(2, denials(c.tenant(), "PC_DUPLICATE_DELIVERY"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.deliver(c.as(c.sup2()), id, a, UUID.randomUUID(), "card:3", "AGGREGATE", null, 1, 1, day(1)), "only the named supervisor");
        assertEquals(1, denials(c.tenant(), "PC_NOT_ASSIGNED_SUPERVISOR"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.deliver(c.as(c.mgr()), id, a, UUID.randomUUID(), "card:4", "AGGREGATE", null, 1, 1, day(1)));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.deliver(c.as(c.sup()), id, a, UUID.randomUUID(), "tally:big", "AGGREGATE", null, 9, 10, day(1)));
        assertEquals(1, denials(c.tenant(), "PC_EXCEEDS_ALLOCATED"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.deliver(c.as(c.sup()), id, a, UUID.randomUUID(), "tally:old", "AGGREGATE", null, 1, 1, day(30)));
        assertEquals(1, denials(c.tenant(), "PC_DAY_OUTSIDE_CAMPAIGN"));
        assertThrows(IllegalArgumentException.class, () -> svc.deliver(c.as(c.sup()), id, a, UUID.randomUUID(), "card:x", "INDIVIDUAL", "member:9", 2, 1, day(1)), "an individual is one person");
        assertThrows(IllegalArgumentException.class, () -> svc.deliver(c.as(c.sup()), id, a, UUID.randomUUID(), "tally:x", "AGGREGATE", "member:9", 1, 1, day(1)), "a tally names no person");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.close(c.as(c.mgr2()), id, "review:early"));
        assertEquals(1, denials(c.tenant(), "PC_UNRECONCILED_ALLOCATION"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.reconcile(c.as(c.mgr()), id, a, 20, null));
        assertEquals(1, denials(c.tenant(), "PC_RETURN_EXCEEDS_BALANCE"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.reconcile(c.as(c.mgr()), id, a, 5, null), "a variance needs a reason");
        assertEquals(1, denials(c.tenant(), "PC_UNEXPLAINED_VARIANCE"));
        assertEquals(4, svc.reconcile(c.as(c.mgr()), id, a, 5, "lost_in_transit").allocations().getFirst().writtenOff());
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.deliver(c.as(c.sup()), id, a, UUID.randomUUID(), "card:late", "INDIVIDUAL", "member:2", 1, 1, day(1)), "reconciled allocations take no more deliveries");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.close(c.as(c.mgr()), id, "review:self"));
        assertEquals(1, denials(c.tenant(), "PC_CLOSER_IS_PLANNER"));
        UUID empty = approved(c, "PC-3", "R3").campaignId();
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.close(c.as(c.mgr2()), empty, "review:none"));
        assertEquals(1, denials(c.tenant(), "PC_NO_ALLOCATIONS"));
        // Reach beyond the denominator is flagged, not hidden.
        UUID big = approved(c, "PC-4", "R4").campaignId(); UUID ba = UUID.randomUUID();
        svc.allocate(c.as(c.mgr()), big, ba, site(c, "z"), "LOT-Z", c.sup(), 2000);
        svc.deliver(c.as(c.sup()), big, ba, UUID.randomUUID(), "tally:z", "AGGREGATE", null, 1100, 1100, day(1));
        assertTrue(svc.detail(c.as(c.mgr()), big).reachExceedsDenominator());
        assertTrue(svc.report(c.as(c.mgr())).exceptions().stream().anyMatch(e -> e.code().equals("PC_REACH_EXCEEDS_DENOMINATOR")));
        // Rejected campaigns do not count.
        UUID rej = plan(c, "PC-5", "R5").campaignId();
        assertEquals("REJECTED", svc.decide(c.as(c.mgr2()), rej, "REJECT", "approval:no").status());
        assertTrue(svc.report(c.as(c.mgr())).rounds().stream().noneMatch(r -> r.roundRef().equals("R5")));
    }

    @Test void replaysConflictsRolesAndTenantIsolation() { // MS-28-T03
        Ctx a = ctx(true), b = ctx(true);
        UUID id = UUID.randomUUID();
        svc.plan(a.as(a.mgr()), id, "PC-A1", "Synthetic campaign", "ITN", "R1", "SYN-D1", "all", "all", YEAR, START, END);
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.plan(a.as(a.mgr()), id, "PC-A2", "Synthetic campaign", "ITN", "R1", "SYN-D1", "all", "all", YEAR, START, END));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.plan(a.as(a.mgr()), UUID.randomUUID(), "PC-A1", "Other", "ITN", "R1", "SYN-D1", "all", "all", YEAR, START, END));
        var d1 = svc.decide(a.as(a.mgr2()), id, "APPROVE", "approval:1");
        assertEquals(d1, svc.decide(a.as(a.mgr2()), id, "APPROVE", "approval:1"));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.decide(a.as(a.mgr2()), id, "REJECT", "approval:1"));
        UUID al = UUID.randomUUID();
        var s1 = svc.allocate(a.as(a.mgr()), id, al, site(a, "a"), "LOT-1", a.sup(), 50);
        assertEquals(s1, svc.allocate(a.as(a.mgr()), id, al, site(a, "a"), "LOT-1", a.sup(), 50));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.allocate(a.as(a.mgr()), id, al, site(a, "a"), "LOT-1", a.sup(), 51));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.allocate(a.as(a.mgr()), id, UUID.randomUUID(), site(a, "a"), "LOT-1", a.sup(), 5), "same site and lot");
        UUID dv = UUID.randomUUID();
        svc.deliver(a.as(a.sup()), id, al, dv, "tally:1", "AGGREGATE", null, 20, 20, day(1));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.deliver(a.as(a.sup()), id, al, dv, "tally:1", "AGGREGATE", null, 21, 21, day(1)));
        var r1 = svc.reconcile(a.as(a.mgr()), id, al, 30, null);
        assertEquals(r1, svc.reconcile(a.as(a.mgr()), id, al, 30, null));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.reconcile(a.as(a.mgr()), id, al, 29, "x"));
        var cl = svc.close(a.as(a.mgr2()), id, "review:1");
        assertEquals(cl, svc.close(a.as(a.mgr2()), id, "review:1"));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.allocate(a.as(a.mgr()), id, UUID.randomUUID(), site(a, "q"), "LOT-Q", a.sup(), 5), "closed is read-only");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.plan(a.as(a.sup()), UUID.randomUUID(), "PC-A9", "x", "ITN", "R1", "SYN-D1", "all", "all", YEAR, START, END));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.campaigns(a.as(subject("none")), null));
        assertTrue(denials(a.tenant(), "NO_ACTIVE_GRANT") >= 1);
        assertEquals(1, svc.campaigns(a.as(a.sup()), "CLOSED").size()); assertTrue(svc.campaigns(a.as(a.sup()), "PLANNED").isEmpty());
        assertThrows(FoundationExceptions.Missing.class, () -> svc.detail(b.as(b.mgr()), id));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.decide(b.as(b.mgr2()), id, "APPROVE", "approval:x"));
        assertTrue(svc.campaigns(b.as(b.mgr()), null).isEmpty()); assertTrue(svc.report(b.as(b.mgr())).rounds().isEmpty());
    }

    @Test void concurrentDeliveriesCannotOverdrawAndStatusFilterSeesPastTheLimit() { // Codex review: balance race and list limit
        Ctx c = ctx(true);
        UUID id = approved(c, "PC-RACE", "R9").campaignId();
        UUID a = UUID.randomUUID();
        svc.allocate(c.as(c.mgr()), id, a, site(c, "r"), "LOT-R", c.sup(), 10);
        java.util.concurrent.ExecutorService ex = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            java.util.concurrent.CountDownLatch go = new java.util.concurrent.CountDownLatch(1);
            var f1 = ex.submit(() -> { go.await(); return svc.deliver(c.as(c.sup()), id, a, UUID.randomUUID(), "tally:r-1", "AGGREGATE", null, 5, 8, day(1)); });
            var f2 = ex.submit(() -> { go.await(); return svc.deliver(c.as(c.sup()), id, a, UUID.randomUUID(), "tally:r-2", "AGGREGATE", null, 5, 8, day(1)); });
            go.countDown();
            int ok = 0, refused = 0;
            for (var f : List.of(f1, f2)) {
                try { f.get(60, java.util.concurrent.TimeUnit.SECONDS); ok++; }
                catch (java.util.concurrent.ExecutionException e) { if (e.getCause() instanceof RuntimeException) refused++; else throw new AssertionError(e); }
                catch (Exception e) { throw new AssertionError(e); }
            }
            assertEquals(1, ok); assertEquals(1, refused, "the second concurrent delivery sees the first and is refused");
        } finally { ex.shutdownNow(); }
        assertEquals(8, svc.detail(c.as(c.mgr()), id).delivered(), "never more delivered than allocated");
        // 250 newer planned campaigns do not hide the approved one behind the list limit.
        for (int i = 0; i < 250; i++) plan(c, "PC-BULK-" + i, "R9");
        var approvedList = svc.campaigns(c.as(c.mgr()), "APPROVED");
        assertEquals(1, approvedList.size()); assertEquals(id, approvedList.getFirst().campaignId());
        var firstPage = svc.campaignsPage(c.as(c.mgr()), "PLANNED", null, null);
        assertEquals(200, firstPage.items().size()); assertNotNull(firstPage.nextCursor());
        var secondPage = svc.campaignsPage(c.as(c.mgr()), "PLANNED", firstPage.nextCursor(), null);
        assertEquals(50, secondPage.items().size()); assertNull(secondPage.nextCursor());
        assertEquals(250, svc.campaigns(c.as(c.mgr()), "PLANNED").size(), "the array method walks every page, none repeated");
    }

    @Test void sitesAreActiveFacilitiesAndWrongDeliveriesAreVoided() { // MS-28-T02: registry-linked sites, void without losing evidence
        Ctx c = ctx(true);
        UUID id = approved(c, "PC-V", "RV").campaignId();
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.allocate(c.as(c.mgr()), id, UUID.randomUUID(), "free-text-site", "LOT-1", c.sup(), 5), "free text is not a site");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.allocate(c.as(c.mgr()), id, UUID.randomUUID(), "facility:" + UUID.randomUUID(), "LOT-1", c.sup(), 5), "unknown facility");
        UUID suspended = UUID.randomUUID();
        adminSql("insert into facility_submission(tenant_id,facility_ref,revision,official_code,authority_ref,registry_basis,licence_ref,licence_expiry,geography_code,representative_ref,submitted_by) values (?,?,1,'SYN-SUSP','authority:syn','NATIONAL_REGISTRY','lic:syn',current_date+365,'SYN-D1','rep:syn','fixture')", c.tenant(), suspended);
        adminSql("insert into facility_event(tenant_id,facility_ref,revision,state,actor) values (?,?,1,'ACTIVATED','fixture')", c.tenant(), suspended);
        adminSql("insert into facility_event(tenant_id,facility_ref,revision,state,actor) values (?,?,1,'SUSPENDED','fixture')", c.tenant(), suspended);
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.allocate(c.as(c.mgr()), id, UUID.randomUUID(), "facility:" + suspended, "LOT-1", c.sup(), 5), "suspended facility");
        Ctx other = ctx(true);
        String foreign = site(other, "x");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.allocate(c.as(c.mgr()), id, UUID.randomUUID(), foreign, "LOT-1", c.sup(), 5), "another tenant's facility");
        assertEquals(4, denials(c.tenant(), "PC_SITE_NOT_ACTIVE_FACILITY"));

        UUID a = UUID.randomUUID();
        svc.allocate(c.as(c.mgr()), id, a, site(c, "v"), "LOT-1", c.sup(), 10);
        UUID wrong = UUID.randomUUID();
        svc.deliver(c.as(c.sup()), id, a, wrong, "card:v-1", "INDIVIDUAL", "member:v-1", 1, 3, day(1));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.voidDelivery(c.as(c.sup()), id, wrong, "wrong_member"), "a supervisor cannot void");
        var voided = svc.voidDelivery(c.as(c.mgr()), id, wrong, "wrong_member");
        assertEquals(voided, svc.voidDelivery(c.as(c.mgr()), id, wrong, "wrong_member"), "void replay");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.voidDelivery(c.as(c.mgr()), id, wrong, "other_reason"));
        assertEquals(0, voided.delivered()); assertEquals(0, voided.personsIndividual()); assertEquals(0, voided.allocations().getFirst().delivered());
        var line = voided.deliveries().getFirst();
        assertTrue(line.voided()); assertEquals("wrong_member", line.voidReason(), "the voided line stays visible with its reason");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.deliver(c.as(c.sup()), id, a, UUID.randomUUID(), "card:v-1", "INDIVIDUAL", "member:v-1", 1, 1, day(1)), "a voided reference is not reused");
        var again = svc.deliver(c.as(c.sup()), id, a, UUID.randomUUID(), "card:v-2", "INDIVIDUAL", "member:v-1", 1, 1, day(1));
        assertEquals(1, again.personsIndividual(), "the member can be recorded correctly after the void");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.deliver(c.as(c.sup()), id, a, UUID.randomUUID(), "card:v-3", "INDIVIDUAL", "member:v-1", 1, 1, day(1)), "still once per campaign");
        // The database refuses a second live INDIVIDUAL line for the member even if the service check were bypassed.
        assertThrows(Exception.class, () -> adminSql("insert into pc_delivery(tenant_id,delivery_id,campaign_id,allocation_id,delivery_ref,evidence_kind,cohort_ref,persons_reached,quantity,day,recorded_by) values (?,?,?,?,'card:raw','INDIVIDUAL','member:v-1',1,1,current_date,'fixture')",
            c.tenant(), UUID.randomUUID(), id, a));
        assertThrows(Exception.class, () -> adminSql("update pc_delivery_void set reason_code='x' where tenant_id=?", c.tenant()), "voids are append-only");
        svc.reconcile(c.as(c.mgr()), id, a, 9, null);
        UUID late = svc.detail(c.as(c.mgr()), id).deliveries().get(1).deliveryId();
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.voidDelivery(c.as(c.mgr()), id, late, "late"));
        assertEquals(1, denials(c.tenant(), "PC_ALLOCATION_RECONCILED"));
        assertTrue(adminCount("select count(*) from audit_event where tenant_id=? and action='PREVENTION_VOID'", c.tenant()) >= 1);
    }

    @Test void supervisorsSeeOnlyTheirAssignedCampaigns() { // MS-28-T03: scoped reads
        Ctx c = ctx(true);
        UUID mine = approved(c, "PC-S1", "RS").campaignId(), theirs = approved(c, "PC-S2", "RT").campaignId();
        svc.allocate(c.as(c.mgr()), mine, UUID.randomUUID(), site(c, "s1"), "LOT-1", c.sup(), 10);
        svc.allocate(c.as(c.mgr()), theirs, UUID.randomUUID(), site(c, "s2"), "LOT-1", c.sup2(), 10);
        assertEquals(List.of(mine), svc.campaigns(c.as(c.sup()), null).stream().map(Summary::campaignId).toList());
        assertThrows(FoundationExceptions.Missing.class, () -> svc.detail(c.as(c.sup()), theirs), "no disclosure of an unassigned campaign");
        assertEquals(List.of("RS"), svc.report(c.as(c.sup())).rounds().stream().map(RoundRow::roundRef).toList());
        assertEquals(2, svc.campaigns(c.as(c.mgr()), null).size(), "campaign managers see the tenant");
        assertEquals(2, svc.report(c.as(c.mgr())).rounds().size());
    }

    @Test void supervisorStillSeesOlderAssignedCampaignsBehindTheListLimit() { // Codex review PR #58: scope filter applied before the limit
        Ctx c = ctx(true);
        UUID mine = approved(c, "PC-OLD", "RO").campaignId();
        svc.allocate(c.as(c.mgr()), mine, UUID.randomUUID(), site(c, "o"), "LOT-1", c.sup(), 10);
        for (int i = 0; i < 210; i++) plan(c, "PC-NEW-" + i, "RO");
        assertEquals(List.of(mine), svc.campaigns(c.as(c.sup()), null).stream().map(Summary::campaignId).toList());
        assertEquals(List.of(mine), svc.campaigns(c.as(c.sup()), "APPROVED").stream().map(Summary::campaignId).toList());
    }

    @Test void coverageExportIsApprovedBeforeReleaseAndCarriesNoPersons() { // MS-28 P03 governed export
        Ctx c = ctx(true);
        UUID none = UUID.randomUUID();
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.requestExport(c.as(c.mgr()), none, "recipient:moh"), "nothing to export");
        UUID id = approved(c, "PC-E", "RE").campaignId(); UUID a = UUID.randomUUID();
        svc.allocate(c.as(c.mgr()), id, a, site(c, "e"), "LOT-1", c.sup(), 10);
        svc.deliver(c.as(c.sup()), id, a, UUID.randomUUID(), "card:e-1", "INDIVIDUAL", "member:secret-1", 1, 1, day(1));
        UUID ex = UUID.randomUUID();
        assertThrows(FoundationExceptions.Denied.class, () -> svc.requestExport(c.as(c.sup()), ex, "recipient:moh"));
        var req = svc.requestExport(c.as(c.mgr()), ex, "recipient:moh");
        assertEquals("REQUESTED", req.state()); assertEquals(64, req.contentHash().length());
        assertEquals(req, svc.requestExport(c.as(c.mgr()), ex, "recipient:moh"), "replay");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.requestExport(c.as(c.mgr()), ex, "recipient:other"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.downloadExport(c.as(c.mgr()), ex), "not before approval");
        assertEquals(1, denials(c.tenant(), "PC_EXPORT_NOT_APPROVED"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decideExport(c.as(c.mgr()), ex, "APPROVE", "approval:self"));
        assertEquals(1, denials(c.tenant(), "PC_REQUESTER_CANNOT_APPROVE_EXPORT"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decideExport(principal(c.tenant(), c.mgr2(), false), ex, "APPROVE", "approval:e"), "step-up needed");
        var ok = svc.decideExport(c.as(c.mgr2()), ex, "APPROVE", "approval:e");
        assertEquals("APPROVED", ok.state()); assertEquals(c.mgr2(), ok.decidedBy());
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.decideExport(c.as(c.mgr2()), ex, "REJECT", "approval:e"));
        // Later deliveries do not change the frozen snapshot.
        svc.deliver(c.as(c.sup()), id, a, UUID.randomUUID(), "card:e-2", "INDIVIDUAL", "member:secret-2", 1, 1, day(1));
        var file = svc.downloadExport(c.as(c.mgr()), ex);
        assertEquals(req.contentHash(), file.contentHash());
        assertTrue(file.content().startsWith("definition_version,"));
        assertTrue(file.content().contains(",RE,1,0,10,1,"), file.content());
        assertFalse(file.content().contains("member:"), "no person references leave the product");
        assertEquals(1, svc.exports(c.as(c.mgr())).size());
        Ctx b = ctx(true);
        assertThrows(FoundationExceptions.Missing.class, () -> svc.downloadExport(b.as(b.mgr()), ex), "tenant isolation");
        UUID rj = UUID.randomUUID();
        svc.requestExport(c.as(c.mgr()), rj, "recipient:moh");
        svc.decideExport(c.as(c.mgr2()), rj, "REJECT", "approval:no");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.downloadExport(c.as(c.mgr()), rj));
        assertTrue(adminCount("select count(*) from audit_event where tenant_id=? and action='PREVENTION_EXPORT_DOWNLOAD'", c.tenant()) >= 1);
    }
}

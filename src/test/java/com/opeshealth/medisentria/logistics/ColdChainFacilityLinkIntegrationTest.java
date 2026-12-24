package com.opeshealth.medisentria.logistics;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.logistics.ColdChainService.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Governed link between cold-chain locations and registered facilities, and the facility-set read behind the dashboards. Synthetic data only. */
class ColdChainFacilityLinkIntegrationTest extends FoundationTestBase {
    @Autowired ColdChainService svc;

    private static final String P = "cold_chain_monitoring";
    private record Ctx(UUID tenant, String officer, String owner, String reviewer, String reviewer2, UUID f1, UUID f2) { Principal as(String who) { return principal(tenant, who); } }

    private UUID facility(UUID t, String code) {
        UUID f = UUID.randomUUID();
        adminSql("insert into facility_submission(tenant_id,facility_ref,revision,official_code,authority_ref,registry_basis,licence_ref,licence_expiry,geography_code,representative_ref,submitted_by) values (?,?,1,?,'authority:syn','SYNTHETIC','lic:syn',current_date+365,'G-1','rep:syn','fixture')", t, f, code);
        adminSql("insert into facility_event(tenant_id,facility_ref,revision,state,actor) values (?,?,1,'ACTIVATED','fixture')", t, f);
        return f;
    }
    private Ctx ctx() {
        UUID t = UUID.randomUUID();
        String x = UUID.randomUUID().toString().substring(0, 6);
        Ctx c = new Ctx(t, subject("off"), subject("own"), subject("rev"), subject("rev"), facility(t, "SYN-A-" + x), facility(t, "SYN-B-" + x));
        grant(t, c.officer(), "cold_chain_officer", P); grant(t, c.owner(), "stock_owner", P);
        grant(t, c.reviewer(), "government_reviewer", P); grant(t, c.reviewer2(), "report_reviewer", P);
        return c;
    }
    private static Instant ago(int minutes) { return Instant.now().minus(minutes, ChronoUnit.MINUTES); }
    /** One calibrated sensor and one lot of an approved product at a location; returns the lot reference. */
    private void store(Ctx c, String location, String sensor, String lotRef, String product) {
        svc.registerSensor(c.as(c.officer()), sensor, location);
        svc.recordCalibration(c.as(c.officer()), UUID.randomUUID(), sensor, "cal:" + sensor, LocalDate.now().minusDays(3), LocalDate.now().plusDays(60));
        svc.registerLot(c.as(c.owner()), UUID.randomUUID(), lotRef, product, location);
    }
    private void policy(Ctx c, String product) {
        UUID id = UUID.randomUUID();
        svc.proposePolicy(c.as(c.officer()), id, product, "v1", new BigDecimal("2"), new BigDecimal("8"), 0);
        svc.decidePolicy(c.as(c.reviewer()), id, "APPROVE", "approval:pol");
    }
    private UUID excursion(Ctx c, String sensor, String lotRef) {
        return svc.ingest(c.as(c.officer()), UUID.randomUUID(), sensor, lotRef, new BigDecimal("11.0"), "CEL", ago(5)).excursionId();
    }
    private LinkView link(Ctx c, String location, UUID facility) {
        UUID id = UUID.randomUUID();
        svc.proposeLink(c.as(c.officer()), id, location, facility);
        return svc.decideLink(c.as(c.reviewer()), id, "APPROVE", "approval:link");
    }

    @Test void aLinkOnlyTakesEffectOnceADifferentPersonApprovesIt() { // T01
        Ctx c = ctx();
        store(c, "store-1", "S-1", "LOT-1", "VAC-A"); policy(c, "VAC-A"); excursion(c, "S-1", "LOT-1");
        UUID id = UUID.randomUUID();
        grant(c.tenant(), c.reviewer2(), "cold_chain_officer", P); // one person who may both propose and approve, to prove the rule is about the person
        LinkView v = svc.proposeLink(c.as(c.reviewer2()), id, "store-1", c.f1());
        assertEquals("PROPOSED", v.state());
        assertNull(svc.figuresForFacilities(c.as(c.reviewer()), Set.of(c.f1())).watermark(), "an unapproved link changes nothing: no data, never zero");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decideLink(c.as(c.reviewer2()), id, "APPROVE", "approval:self"), "the proposer cannot approve");
        assertEquals(1, adminCount("select count(*) from audit_event where tenant_id=? and reason_code='PROPOSER_CANNOT_APPROVE'", c.tenant()));
        assertEquals("APPROVED", svc.decideLink(c.as(c.reviewer()), id, "APPROVE", "approval:ok").state());
        assertEquals("APPROVED", svc.decideLink(c.as(c.reviewer()), id, "APPROVE", "approval:ok").state(), "replay returns the stored decision");
        FacilityFigures f = svc.figuresForFacilities(c.as(c.reviewer()), Set.of(c.f1()));
        assertNotNull(f.watermark()); assertEquals(1, f.openExcursions()); assertEquals(0, f.openQuarantines());
        FacilityFigures other = svc.figuresForFacilities(c.as(c.reviewer()), Set.of(c.f2()));
        assertNull(other.watermark(), "another facility has no link: no data"); assertEquals(0, other.openExcursions());
        assertEquals(0, svc.figuresForFacilities(c.as(c.reviewer()), Set.of()).openExcursions(), "an empty set reads nothing, not the whole tenant");
        assertNull(svc.figuresForFacilities(c.as(c.reviewer()), Set.of()).watermark());
    }

    @Test void inputsAreValidatedAndReplayIsExact() { // T02
        Ctx c = ctx();
        store(c, "store-1", "S-1", "LOT-1", "VAC-A");
        UUID id = UUID.randomUUID();
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.proposeLink(c.as(c.officer()), UUID.randomUUID(), "no-such-place", c.f1()), "a location nobody registered");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.proposeLink(c.as(c.officer()), UUID.randomUUID(), "store-1", UUID.randomUUID()), "a facility that is not registered");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.proposeLink(c.as(c.officer()), UUID.randomUUID(), "store-1", null), "nothing to withdraw yet");
        LinkView a = svc.proposeLink(c.as(c.officer()), id, "store-1", c.f1());
        assertEquals(a, svc.proposeLink(c.as(c.officer()), id, "store-1", c.f1()), "same content replays");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.proposeLink(c.as(c.officer()), id, "store-1", c.f2()), "same id, different content");
        assertEquals("REJECTED", svc.decideLink(c.as(c.reviewer()), id, "REJECT", "approval:no").state());
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.decideLink(c.as(c.reviewer2()), id, "APPROVE", "approval:late"), "a decided link never changes");
        assertNull(svc.figuresForFacilities(c.as(c.reviewer()), Set.of(c.f1())).watermark(), "a rejected link changes nothing");
        // roles: the owner and an unrelated person may neither propose nor decide
        String stranger = subject("x"); grant(c.tenant(), stranger, "auditor", "audit_review");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.proposeLink(c.as(c.owner()), UUID.randomUUID(), "store-1", c.f1()));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decideLink(c.as(c.officer()), UUID.randomUUID(), "APPROVE", "approval:x"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.linksPage(c.as(stranger), null, null));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decideLink(principal(c.tenant(), c.reviewer(), false), id, "APPROVE", "approval:nostepup"), "step-up is required");
    }

    @Test void relinkingMovesTheLocationAndWithdrawingRemovesIt() { // T03
        Ctx c = ctx();
        store(c, "store-1", "S-1", "LOT-1", "VAC-A"); policy(c, "VAC-A"); excursion(c, "S-1", "LOT-1");
        link(c, "store-1", c.f1());
        assertEquals(1, svc.figuresForFacilities(c.as(c.reviewer()), Set.of(c.f1())).openExcursions());
        link(c, "store-1", c.f2());
        assertNull(svc.figuresForFacilities(c.as(c.reviewer()), Set.of(c.f1())).watermark(), "the earlier facility no longer sees it");
        assertEquals(1, svc.figuresForFacilities(c.as(c.reviewer()), Set.of(c.f2())).openExcursions());
        assertEquals(1, svc.figuresForFacilities(c.as(c.reviewer()), Set.of(c.f1(), c.f2())).openExcursions(), "a set counts each excursion once");
        link(c, "store-1", null); // withdrawn
        assertNull(svc.figuresForFacilities(c.as(c.reviewer()), Set.of(c.f2())).watermark());
        assertEquals(3, svc.linksPage(c.as(c.reviewer()), null, null).items().size());
        assertThrows(IllegalStateException.class, () -> adminSql("update cc_location_link set facility_ref=null where tenant_id=?", c.tenant()), "append-only");
    }

    @Test void openQuarantinesAreCountedAndReconciledExcursionsAreNot() { // T04
        Ctx c = ctx();
        store(c, "store-1", "S-1", "LOT-1", "VAC-A"); policy(c, "VAC-A");
        link(c, "store-1", c.f1());
        UUID e = excursion(c, "S-1", "LOT-1");
        assertEquals(new FacilityFigures(svc.figuresForFacilities(c.as(c.reviewer()), Set.of(c.f1())).watermark(), 1, 0), svc.figuresForFacilities(c.as(c.reviewer()), Set.of(c.f1())));
        svc.requestQuarantine(c.as(c.officer()), e, UUID.randomUUID(), "temperature_excursion");
        assertEquals(1, svc.figuresForFacilities(c.as(c.reviewer()), Set.of(c.f1())).openQuarantines(), "requested is open");
        svc.respondQuarantine(c.as(c.owner()), e, "CONFIRM", "location:fridge-2", null);
        svc.dispose(c.as(subjectWith(c, "cold_chain_officer")), e, "RELEASE", "basis:potency-ok");
        FacilityFigures released = svc.figuresForFacilities(c.as(c.reviewer()), Set.of(c.f1()));
        assertEquals(1, released.openExcursions(), "released but not yet reconciled by the owner"); assertEquals(0, released.openQuarantines());
        svc.reconcile(c.as(c.owner()), e, "stock:shelf-1");
        FacilityFigures done = svc.figuresForFacilities(c.as(c.reviewer()), Set.of(c.f1()));
        assertEquals(0, done.openExcursions()); assertNotNull(done.watermark(), "readings exist, so zero is a real zero");
    }
    private String subjectWith(Ctx c, String role) { String s = subject("d"); grant(c.tenant(), s, role, P); return s; }

    @Test void otherTenantsLinksNeverCount() { // T05
        Ctx a = ctx(), b = ctx();
        store(a, "store-1", "S-1", "LOT-1", "VAC-A"); policy(a, "VAC-A"); excursion(a, "S-1", "LOT-1");
        link(a, "store-1", a.f1());
        assertEquals(1, svc.figuresForFacilities(a.as(a.reviewer()), Set.of(a.f1())).openExcursions());
        assertNull(svc.figuresForFacilities(b.as(b.reviewer()), Set.of(a.f1())).watermark(), "another tenant cannot reach it even with the facility id");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.proposeLink(b.as(b.officer()), UUID.randomUUID(), "store-1", a.f1()), "nor register a link to it");
    }

    @Test void aReadingBelongsToTheLocationOfItsLotNotOfItsSensor() { // T06
        Ctx c = ctx();
        svc.registerSensor(c.as(c.officer()), "S-1", "sensor-room");
        svc.recordCalibration(c.as(c.officer()), UUID.randomUUID(), "S-1", "cal:s1", LocalDate.now().minusDays(3), LocalDate.now().plusDays(60));
        svc.registerLot(c.as(c.owner()), UUID.randomUUID(), "LOT-1", "VAC-A", "lot-store"); // the lot sits elsewhere than the sensor
        policy(c, "VAC-A"); excursion(c, "S-1", "LOT-1");
        link(c, "lot-store", c.f1());
        FacilityFigures f = svc.figuresForFacilities(c.as(c.reviewer()), Set.of(c.f1()));
        assertNotNull(f.watermark(), "data presence follows the lot's location, like the excursion"); assertEquals(1, f.openExcursions());
        link(c, "sensor-room", c.f2());
        assertNull(svc.figuresForFacilities(c.as(c.reviewer()), Set.of(c.f2())).watermark(), "linking only the sensor's room shows nothing for a lot kept elsewhere");
    }

    /** The grouped figures must be the figures a reader would get by opening every excursion one after the other. */
    @Test void theFiguresOfManyExcursionsAreTheSumOfTheirRecordsInEveryState() { // T06
        Ctx c = ctx();
        store(c, "store-1", "S-1", "LOT-1", "VAC-A"); store(c, "store-2", "S-2", "LOT-2", "VAC-A"); policy(c, "VAC-A");
        excursion(c, "S-1", "LOT-1"); excursion(c, "S-2", "LOT-2");
        link(c, "store-1", c.f1()); link(c, "store-2", c.f2());
        UUID t = c.tenant();
        // 200 excursions a lot: 5 quarantine histories x 5 disposition histories x reconciled or not, each 4 times. The minutes to a disposition differ.
        adminSql("insert into cc_excursion(tenant_id,excursion_id,lot_id,sensor_ref,policy_id,first_reading_id,detected_at,detected_by)"
            + " select ?,md5(l.lot_ref||':'||n)::uuid,l.lot_id,e.sensor_ref,e.policy_id,e.first_reading_id,now()-interval '40 days'-n*interval '1 hour','fixture'"
            + " from cc_lot l join cc_excursion e on e.tenant_id=l.tenant_id and e.lot_id=l.lot_id cross join generate_series(0,199) n where l.tenant_id=?", t, t);
        String each = " from cc_lot l cross join generate_series(0,199) n where l.tenant_id=? and ";
        for (int round = 1; round <= 2; round++) { // the second request only follows a declined one
            String who = round == 1 ? "n%5>0" : "n%5=4";
            adminSql("insert into cc_quarantine_request(tenant_id,request_id,excursion_id,reason_code,requested_by,addressed_to) select l.tenant_id,md5('q" + round + "'||l.lot_ref||':'||n)::uuid,md5(l.lot_ref||':'||n)::uuid,'x','fixture','fixture'" + each + who, t);
            if (round == 1) adminSql("insert into cc_quarantine_response(tenant_id,request_id,state,ref,reason_code,actor) select l.tenant_id,md5('q1'||l.lot_ref||':'||n)::uuid,case when n%5=2 then 'CONFIRMED' else 'DECLINED' end,"
                + "case when n%5=2 then 'location:x' end,case when n%5<>2 then 'x' end,'fixture'" + each + "n%5>1", t);
        }
        String[] first = { null, "RETEST", "RETEST", "RELEASE", "DISCARD" }, then = { null, null, "RELEASE", null, null };
        for (int k = 1; k < 5; k++) for (String decision : new String[] { first[k], then[k] }) if (decision != null)
            adminSql("insert into cc_disposition(tenant_id,excursion_id,decision,basis_ref,actor,occurred_at) select l.tenant_id,md5(l.lot_ref||':'||n)::uuid,'" + decision + "','basis:x','fixture',now()-interval '39 days'+n*interval '97 seconds'" + each + "(n/5)%5=" + k, t);
        adminSql("insert into cc_reconciliation(tenant_id,excursion_id,execution_ref,actor) select l.tenant_id,md5(l.lot_ref||':'||n)::uuid,'stock:x','fixture'" + each + "(n/25)%2=1", t);

        Principal p = c.as(c.reviewer());
        java.util.List<UUID> ids = com.opeshealth.medisentria.foundation.Keyset.all((cur, n) -> svc.excursionsPage(p, cur, n)).stream().map(ExcursionView::excursionId).toList();
        java.util.List<ExcursionView> all = ids.stream().map(id -> svc.detail(p, id)).toList();
        assertEquals(402, all.size());
        java.util.function.Function<java.util.function.Predicate<ExcursionView>, Long> count = q -> all.stream().filter(q).count();
        var minutes = all.stream().map(ExcursionView::minutesToDisposition).filter(java.util.Objects::nonNull).mapToLong(Long::longValue).toArray();
        assertTrue(minutes.length > 100);
        assertEquals(8, all.stream().map(ExcursionView::state).distinct().count(), "every state is present");
        Report r = svc.report(p);
        assertEquals(402, r.excursions());
        assertEquals(count.apply(e -> !e.state().equals("RECONCILED")), r.openExcursions());
        assertEquals(count.apply(e -> e.state().equals("DETECTED") || e.state().equals("QUARANTINE_DECLINED")), r.awaitingQuarantineRequest());
        assertEquals(count.apply(e -> ColdChainRules.openQuarantine(e.state())), r.openQuarantines());
        assertEquals(count.apply(e -> e.state().equals("RELEASED")), r.released()); assertEquals(count.apply(e -> e.state().equals("DISCARDED")), r.discarded());
        assertEquals(count.apply(e -> e.state().equals("RETEST_PENDING")), r.retestPending()); assertEquals(count.apply(e -> e.state().equals("RECONCILED")), r.reconciled());
        assertEquals(minutes.length, r.dispositioned()); assertEquals(Math.round(java.util.Arrays.stream(minutes).average().orElseThrow()), r.averageMinutesToDisposition());
        for (var place : java.util.Map.of("store-1", c.f1(), "store-2", c.f2()).entrySet()) {
            FacilityFigures f = svc.figuresForFacilities(p, Set.of(place.getValue()));
            assertEquals(count.apply(e -> e.locationRef().equals(place.getKey()) && !e.state().equals("RECONCILED")), f.openExcursions());
            assertEquals(count.apply(e -> e.locationRef().equals(place.getKey()) && ColdChainRules.openQuarantine(e.state())), f.openQuarantines());
        }
        FacilityFigures both = svc.figuresForFacilities(p, Set.of(c.f1(), c.f2()));
        assertEquals(r.openExcursions(), both.openExcursions()); assertEquals(r.openQuarantines(), both.openQuarantines());
    }
}

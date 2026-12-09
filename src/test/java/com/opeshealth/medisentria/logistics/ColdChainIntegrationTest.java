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
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** MS-14-T01..T03 against PostgreSQL. Synthetic products, sensors and limits only. */
class ColdChainIntegrationTest extends FoundationTestBase {
    @Autowired ColdChainService svc;

    private record Ctx(UUID tenant, String off1, String off2, String owner, String owner2, String reviewer, String proposerReviewer) { Principal as(String who) { return principal(tenant, who); } }
    private Ctx ctx() {
        UUID t = UUID.randomUUID();
        Ctx c = new Ctx(t, subject("off"), subject("off"), subject("own"), subject("own"), subject("rev"), subject("rev"));
        String p = "cold_chain_monitoring";
        grant(t, c.off1(), "cold_chain_officer", p); grant(t, c.off2(), "cold_chain_officer", p); grant(t, c.owner(), "stock_owner", p); grant(t, c.owner2(), "stock_owner", p);
        grant(t, c.reviewer(), "government_reviewer", p); grant(t, c.proposerReviewer(), "report_reviewer", p); grant(t, c.proposerReviewer(), "cold_chain_officer", p);
        return c;
    }
    private static Instant ago(int minutes) { return Instant.now().minus(minutes, ChronoUnit.MINUTES); }
    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private void sensor(Ctx c, String ref) {
        svc.registerSensor(c.as(c.off1()), ref, "store-1");
        svc.recordCalibration(c.as(c.off1()), UUID.randomUUID(), ref, "cal:" + ref, LocalDate.now(ZoneOffset.UTC).minusDays(3), LocalDate.now(ZoneOffset.UTC).plusDays(60));
    }
    private UUID lot(Ctx c, String owner, String lotRef, String product) { UUID id = UUID.randomUUID(); svc.registerLot(c.as(owner), id, lotRef, product, "store-1"); return id; }
    private PolicyView approvedPolicy(Ctx c, String product, String lo, String hi, int tolerance) {
        UUID id = UUID.randomUUID();
        svc.proposePolicy(c.as(c.off1()), id, product, "v1", lo == null ? null : d(lo), hi == null ? null : d(hi), tolerance);
        return svc.decidePolicy(c.as(c.reviewer()), id, "APPROVE", "approval:" + id.toString().substring(0, 6));
    }
    private ReadingView read(Ctx c, String sensor, String lotRef, String value, int minutesAgo) { return svc.ingest(c.as(c.off1()), UUID.randomUUID(), sensor, lotRef, d(value), "CEL", ago(minutesAgo)); }

    @Test void readingDetectsAnApprovedExcursionTheOwnerQuarantinesADifferentPersonDisposesAndTheOwnerReconciles() { // MS-14-T01
        Ctx c = ctx();
        sensor(c, "S-1");
        lot(c, c.owner(), "LOT-1", "VAC-A");
        var pol = approvedPolicy(c, "VAC-A", "2", "8", 30);
        assertEquals("APPROVED", pol.state());
        assertEquals("WITHIN_LIMITS", read(c, "S-1", "LOT-1", "5.0", 120).assessment());
        assertEquals("OUT_OF_LIMITS_WITHIN_TOLERANCE", read(c, "S-1", "LOT-1", "9.5", 60).assessment(), "outside, but not for long enough");
        var ex = read(c, "S-1", "LOT-1", "10.1", 20);
        assertEquals("EXCURSION", ex.assessment()); assertNotNull(ex.excursionId()); assertEquals("v1", ex.policyVersion()); assertEquals("cal:S-1", ex.calibrationRef());
        var again = read(c, "S-1", "LOT-1", "10.4", 10);
        assertEquals(ex.excursionId(), again.excursionId(), "a continuing excursion stays one excursion");
        ExcursionView e = svc.detail(c.as(c.reviewer()), ex.excursionId());
        assertEquals("DETECTED", e.state(), "detection alone quarantines nothing"); assertEquals(c.owner(), e.sourceOwner()); assertEquals(2, e.readings().size());
        // The quarantine goes to the source owner as a request.
        UUID rq = UUID.randomUUID();
        var asked = svc.requestQuarantine(c.as(c.off1()), e.excursionId(), rq, "temperature_excursion");
        assertEquals("QUARANTINE_REQUESTED", asked.state()); assertEquals(c.owner(), asked.quarantines().getFirst().addressedTo());
        assertEquals(asked, svc.requestQuarantine(c.as(c.off1()), e.excursionId(), rq, "temperature_excursion"), "replay returns the stored request");
        assertEquals("QUARANTINED", svc.respondQuarantine(c.as(c.owner()), e.excursionId(), "CONFIRM", "location:quarantine-fridge-2", null).state());
        var retest = svc.dispose(c.as(c.off2()), e.excursionId(), "RETEST", "basis:potency-test-ordered");
        assertEquals("RETEST_PENDING", retest.state());
        var released = svc.dispose(c.as(c.off2()), e.excursionId(), "RELEASE", "basis:potency-test-passed");
        assertEquals("RELEASED", released.state()); assertNotNull(released.minutesToDisposition()); assertEquals(2, released.dispositions().size());
        var rep1 = svc.report(c.as(c.reviewer()));
        assertEquals(1, rep1.excursions()); assertEquals(1, rep1.openExcursions()); assertEquals(0, rep1.openQuarantines()); assertEquals(1, rep1.released()); assertEquals(1, rep1.dispositioned()); assertNotNull(rep1.averageMinutesToDisposition());
        var done = svc.reconcile(c.as(c.owner()), e.excursionId(), "stock:released-to-shelf-77");
        assertEquals("RECONCILED", done.state()); assertEquals("stock:released-to-shelf-77", done.executionRef());
        assertEquals(done, svc.reconcile(c.as(c.owner()), e.excursionId(), "stock:released-to-shelf-77"));
        var rep2 = svc.report(c.as(c.off1()));
        assertEquals(1, rep2.reconciled()); assertEquals(0, rep2.openExcursions()); assertEquals(4, rep2.readings());
        assertEquals(1, svc.excursions(c.as(c.owner())).size());
    }

    @Test void noExcursionWithoutAnApprovedPolicyAndAnUnknownOrUncalibratedSensorAlertsAndNothingIsReleasedAutomatically() { // MS-14-T02
        Ctx c = ctx();
        sensor(c, "S-2");
        lot(c, c.owner(), "LOT-2", "VAC-B");
        // No policy at all: stored, not assessed, no excursion at any temperature.
        assertEquals("NO_APPROVED_POLICY", read(c, "S-2", "LOT-2", "40", 50).assessment());
        // A proposed but unapproved policy changes nothing.
        UUID pid = UUID.randomUUID();
        svc.proposePolicy(c.as(c.off1()), pid, "VAC-B", "v1", d("2"), d("8"), 0);
        assertEquals("NO_APPROVED_POLICY", read(c, "S-2", "LOT-2", "40", 45).assessment());
        assertEquals(0, svc.report(c.as(c.off1())).excursions());
        assertEquals(2, svc.report(c.as(c.off1())).notAssessed());
        // Approval needs a reviewer with step-up other than the proposer.
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decidePolicy(c.as(c.off1()), pid, "APPROVE", "approval:x"), "an officer cannot approve limits");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decidePolicy(principal(c.tenant(), c.reviewer(), false), pid, "APPROVE", "approval:x"));
        assertEquals(1, denials(c.tenant(), "STEP_UP_REQUIRED"));
        UUID own = UUID.randomUUID();
        svc.proposePolicy(c.as(c.proposerReviewer()), own, "VAC-C", "v1", null, d("-15"), 0);
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decidePolicy(c.as(c.proposerReviewer()), own, "APPROVE", "approval:self"), "the proposer cannot approve their own limits");
        assertEquals(1, denials(c.tenant(), "PROPOSER_CANNOT_APPROVE"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.proposePolicy(c.as(c.reviewer()), UUID.randomUUID(), "VAC-C", "v2", null, d("-15"), 0), "a reviewer cannot propose");
        assertThrows(IllegalArgumentException.class, () -> svc.proposePolicy(c.as(c.off1()), UUID.randomUUID(), "VAC-D", "v1", d("8"), d("2"), 0), "limits must be ordered");
        assertThrows(IllegalArgumentException.class, () -> svc.proposePolicy(c.as(c.off1()), UUID.randomUUID(), "VAC-D", "v1", null, null, 0), "a policy needs a limit");
        assertEquals("PROPOSED", svc.policies(c.as(c.reviewer())).stream().filter(x -> x.policyId().equals(own)).findFirst().orElseThrow().state());
        svc.decidePolicy(c.as(c.reviewer()), pid, "APPROVE", "approval:ok");
        assertEquals("EXCURSION", read(c, "S-2", "LOT-2", "12", 40).assessment());
        // Unknown sensor: an alert, whatever the temperature, never an excursion.
        var unknown = read(c, "S-GHOST", "LOT-2", "40", 30);
        assertEquals("ALERT_UNKNOWN_SENSOR", unknown.assessment()); assertNull(unknown.excursionId()); assertEquals("UNKNOWN", unknown.sensorState());
        // Uncalibrated: registered with no calibration, or an expired one.
        svc.registerSensor(c.as(c.off1()), "S-RAW", "store-1");
        assertEquals("ALERT_UNCALIBRATED_SENSOR", read(c, "S-RAW", "LOT-2", "40", 25).assessment());
        svc.registerSensor(c.as(c.off1()), "S-OLD", "store-1");
        svc.recordCalibration(c.as(c.off1()), UUID.randomUUID(), "S-OLD", "cal:old", LocalDate.now(ZoneOffset.UTC).minusDays(90), LocalDate.now(ZoneOffset.UTC).minusDays(30));
        assertEquals("ALERT_UNCALIBRATED_SENSOR", read(c, "S-OLD", "LOT-2", "40", 20).assessment());
        var alerts = svc.alerts(c.as(c.owner()));
        assertEquals(3, alerts.size(), "each untrusted sensor is an open alert"); assertTrue(alerts.stream().anyMatch(a -> a.sensorRef().equals("S-GHOST")));
        var rep = svc.report(c.as(c.off1()));
        assertEquals(1, rep.unknownSensorAlerts()); assertEquals(2, rep.uncalibratedSensorAlerts()); assertEquals(3, rep.sensorsWithOpenAlert()); assertEquals(1, rep.excursions());
        assertNull(rep.averageMinutesToDisposition(), "no disposition yet: missing, not zero");
        // A later trusted reading closes the alert for that sensor.
        svc.recordCalibration(c.as(c.off1()), UUID.randomUUID(), "S-RAW", "cal:fresh", LocalDate.now(ZoneOffset.UTC).minusDays(1), LocalDate.now(ZoneOffset.UTC).plusDays(30));
        assertEquals("WITHIN_LIMITS", read(c, "S-RAW", "LOT-2", "5", 1).assessment());
        assertEquals(2, svc.alerts(c.as(c.owner())).size());
        // The excursion: nothing moves without people. Quarantine is a request, only the owner answers, a disposition needs a confirmed quarantine.
        UUID ex = svc.excursions(c.as(c.off1())).getFirst().excursionId();
        assertEquals("DETECTED", svc.detail(c.as(c.off1()), ex).state());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.dispose(c.as(c.off2()), ex, "RELEASE", "basis:early"), "no release before a confirmed quarantine");
        assertEquals(1, denials(c.tenant(), "QUARANTINE_NOT_CONFIRMED"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.requestQuarantine(c.as(c.owner()), ex, UUID.randomUUID(), "x"), "the owner does not raise the request");
        UUID rq = UUID.randomUUID();
        svc.requestQuarantine(c.as(c.off1()), ex, rq, "temperature_excursion");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.requestQuarantine(c.as(c.off1()), ex, UUID.randomUUID(), "again"), "one request at a time");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.respondQuarantine(c.as(c.owner2()), ex, "CONFIRM", "location:x", null), "only the lot's source owner answers");
        assertEquals(1, denials(c.tenant(), "NOT_SOURCE_OWNER"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.respondQuarantine(c.as(c.off1()), ex, "CONFIRM", "location:x", null));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.dispose(c.as(c.off2()), ex, "RELEASE", "basis:early"), "still only requested");
        // A declined request is not a release; a new request can be made.
        assertEquals("QUARANTINE_DECLINED", svc.respondQuarantine(c.as(c.owner()), ex, "DECLINE", null, "stock_already_issued").state());
        UUID rq2 = UUID.randomUUID();
        svc.requestQuarantine(c.as(c.off1()), ex, rq2, "temperature_excursion_repeat");
        svc.respondQuarantine(c.as(c.owner()), ex, "CONFIRM", "location:q-2", null);
        // The requester cannot dispose, and disposition needs step-up and the officer role.
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.dispose(c.as(c.off1()), ex, "RELEASE", "basis:self"), "the requester cannot decide the disposition");
        assertEquals(1, denials(c.tenant(), "REQUESTER_CANNOT_DISPOSE"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.dispose(principal(c.tenant(), c.off2(), false), ex, "RELEASE", "basis:x"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.dispose(c.as(c.owner()), ex, "RELEASE", "basis:x"), "the owner does not decide");
        assertThrows(IllegalArgumentException.class, () -> svc.dispose(c.as(c.off2()), ex, "AUTO_RELEASE", "basis:x"));
        assertEquals("QUARANTINED", svc.detail(c.as(c.off1()), ex).state(), "every refusal leaves the lot quarantined");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.reconcile(c.as(c.owner()), ex, "stock:x"), "nothing to reconcile before a final disposition");
        assertEquals(1, denials(c.tenant(), "DISPOSITION_NOT_FINAL"));
        assertEquals(0, adminCount("select count(*) from cc_disposition where tenant_id=?", c.tenant()), "the system never records a disposition itself");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.reconcile(c.as(c.owner2()), ex, "stock:x"));
        assertEquals("DISCARDED", svc.dispose(c.as(c.off2()), ex, "DISCARD", "basis:potency-failed").state());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.dispose(c.as(c.off2()), ex, "RELEASE", "basis:changed-mind"), "a final disposition is not reversed");
        var rep2 = svc.report(c.as(c.off1()));
        assertEquals(1, rep2.discarded()); assertEquals(0, rep2.openQuarantines()); assertNotNull(rep2.averageMinutesToDisposition());
    }

    @Test void replayConflictTenantIsolationAndRoleDenial() { // MS-14-T03
        Ctx c = ctx(), other = ctx();
        sensor(c, "S-3");
        lot(c, c.owner(), "LOT-3", "VAC-E");
        approvedPolicy(c, "VAC-E", "2", "8", 0);
        UUID rid = UUID.randomUUID();
        Instant at = ago(30);
        var first = svc.ingest(c.as(c.off1()), rid, "S-3", "LOT-3", d("9"), "CEL", at);
        assertEquals(first, svc.ingest(c.as(c.off1()), rid, "S-3", "LOT-3", d("9"), "CEL", at), "a replayed reading returns the stored one");
        assertEquals(1, adminCount("select count(*) from cc_reading where tenant_id=?", c.tenant()));
        assertEquals(1, adminCount("select count(*) from cc_excursion where tenant_id=?", c.tenant()));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.ingest(c.as(c.off1()), rid, "S-3", "LOT-3", d("4"), "CEL", at), "the same id with a different value is refused");
        assertThrows(IllegalArgumentException.class, () -> svc.ingest(c.as(c.off1()), UUID.randomUUID(), "S-3", "LOT-3", d("4"), "KEL", at), "only Celsius is accepted");
        assertThrows(IllegalArgumentException.class, () -> svc.ingest(c.as(c.off1()), UUID.randomUUID(), "S-3", "LOT-3", d("4"), "CEL", Instant.now().plus(1, ChronoUnit.HOURS)), "no reading from the future");
        assertThrows(IllegalArgumentException.class, () -> svc.ingest(c.as(c.off1()), UUID.randomUUID(), "S-3", "LOT-3", d("400"), "CEL", at));
        assertEquals(1, adminCount("select count(*) from cc_reading where tenant_id=?", c.tenant()));
        UUID ex = first.excursionId();
        UUID rq = UUID.randomUUID();
        svc.requestQuarantine(c.as(c.off1()), ex, rq, "temperature_excursion");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.requestQuarantine(c.as(c.off1()), ex, rq, "different_reason"));
        UUID lotId = UUID.randomUUID();
        svc.registerLot(c.as(c.owner()), lotId, "LOT-3B", "VAC-E", "store-1");
        assertEquals(1, adminCount("select count(*) from cc_lot where tenant_id=? and lot_ref='LOT-3B'", c.tenant()));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.registerLot(c.as(c.owner()), lotId, "LOT-3C", "VAC-E", "store-1"));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.registerLot(c.as(c.owner2()), UUID.randomUUID(), "LOT-3", "VAC-E", "store-1"), "a lot reference is unique");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.registerSensor(c.as(c.off1()), "S-3", "store-9"));
        // Another tenant sees nothing and cannot reach the object by id.
        assertThrows(FoundationExceptions.Missing.class, () -> svc.detail(other.as(other.off1()), ex));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.requestQuarantine(other.as(other.off1()), ex, UUID.randomUUID(), "x"));
        assertTrue(svc.excursions(other.as(other.off1())).isEmpty()); assertTrue(svc.readings(other.as(other.off1()), null).isEmpty());
        assertEquals(0, svc.report(other.as(other.off1())).readings());
        assertEquals(0, svc.report(other.as(other.off1())).excursions());
        // Unrelated roles are denied; a grant for another purpose does not help.
        String stranger = subject("str");
        grant(c.tenant(), stranger, "district_officer", "emergency_coordination");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.excursions(c.as(stranger)));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.ingest(c.as(c.owner()), UUID.randomUUID(), "S-3", "LOT-3", d("5"), "CEL", ago(5)), "a stock owner does not ingest");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.registerLot(c.as(c.off1()), UUID.randomUUID(), "LOT-X", "VAC-E", "store-1"), "an officer is not a source owner");
        assertThrows(Exception.class, () -> adminSql("update cc_reading set reading=1 where tenant_id=?", c.tenant()), "readings are append-only");
        assertThrows(Exception.class, () -> adminSql("delete from cc_disposition where tenant_id=?", c.tenant()));
    }
}

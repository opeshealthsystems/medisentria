package com.opeshealth.medisentria.logistics;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.logistics.CommodityService.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** MS-27-T01..T03 against PostgreSQL. Synthetic products, lots and locations only. */
class CommodityIntegrationTest extends FoundationTestBase {
    @Autowired CommodityService svc;

    private record Ctx(UUID tenant, String off1, String off2, String pharm1, String pharm2, String reviewer) { Principal as(String who) { return principal(tenant, who); } }
    private Ctx ctx() {
        UUID t = UUID.randomUUID();
        Ctx c = new Ctx(t, subject("lo"), subject("lo"), subject("ph"), subject("ph"), subject("rr"));
        String p = "commodity_monitoring";
        grant(t, c.off1(), "logistics_officer", p); grant(t, c.off2(), "logistics_officer", p); grant(t, c.pharm1(), "pharmacist", p); grant(t, c.pharm2(), "pharmacist", p);
        grant(t, c.reviewer(), "report_reviewer", p);
        // An officer who is also a pharmacist, to prove a proposer cannot approve their own conversion.
        grant(t, c.off2(), "pharmacist", p);
        return c;
    }
    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static LocalDate today() { return LocalDate.now(ZoneOffset.UTC); }
    private static Instant ago(int days) { return Instant.now().minus(days, ChronoUnit.DAYS); }
    private void approvedConversion(Ctx c, String product, String unit, String factor) {
        UUID id = UUID.randomUUID();
        svc.proposeConversion(c.as(c.off1()), id, product, unit, "TABLET", d(factor));
        assertEquals("APPROVED", svc.decideConversion(c.as(c.pharm1()), id, "APPROVE", "approval:" + id.toString().substring(0, 6)).state());
    }
    private SnapshotView snap(Ctx c, String product, String lot, String loc, String qty, String unit, long version, LocalDate expiry, String use) {
        return svc.receive(c.as(c.off1()), UUID.randomUUID(), product, lot, loc, d(qty), unit, ago(1), version, expiry, use == null ? null : d(use));
    }
    private UUID activeFacility(UUID t) {
        UUID f = UUID.randomUUID();
        adminSql("insert into facility_submission(tenant_id,facility_ref,revision,official_code,authority_ref,registry_basis,licence_ref,licence_expiry,geography_code,representative_ref,submitted_by) values (?,?,1,?,'authority:syn','NATIONAL_REGISTRY','lic:syn',current_date+365,'CM-SYN','rep:syn','fixture')",
            t, f, "SYN-" + f.toString().substring(0, 8));
        adminSql("insert into facility_event(tenant_id,facility_ref,revision,state,actor) values (?,?,1,'ACTIVATED','fixture')", t, f);
        return f;
    }

    @Test void receiveNormaliseFlagRedistributeAndReconcileTheReceipt() { // MS-27-T01
        Ctx c = ctx();
        UUID from = activeFacility(c.tenant()), to = activeFacility(c.tenant());
        UUID silent = activeFacility(c.tenant());
        String fromLoc = "facility:" + from, toLoc = "facility:" + to;
        approvedConversion(c, "ACT-20", "BOX100", "100");
        var a = snap(c, "ACT-20", "LOT-A", fromLoc, "12", "BOX100", 1, today().plusDays(400), "20");
        assertEquals("NORMALIZED", a.normalization()); assertEquals(0, d("1200").compareTo(a.baseQuantity())); assertEquals("TABLET", a.baseUnit()); assertEquals(60L, a.daysOfStock()); assertEquals("OK", a.status());
        var risk = snap(c, "ACT-20", "LOT-B", fromLoc, "1", "BOX100", 1, today().plusDays(30), null);
        assertEquals("EXPIRY_RISK", risk.status()); assertNull(risk.daysOfStock(), "no consumption: missing, not zero");
        var out = snap(c, "ACT-20", "LOT-C", toLoc, "0", "BOX100", 1, null, "5");
        assertEquals("STOCKOUT", out.status());
        // A newer source version is shown; the earlier stays as history and is never summed.
        var a2 = snap(c, "ACT-20", "LOT-A", fromLoc, "10", "BOX100", 2, today().plusDays(400), "20");
        Detail det = svc.detail(c.as(c.pharm1()), a2.snapshotId());
        assertEquals(2, det.history().size()); assertTrue(det.snapshot().current()); assertFalse(det.history().get(1).current());
        assertEquals("LOT-B", det.lotsAtLocation().getFirst().lotRef(), "first expiry first out");
        var page = svc.positions(c.as(c.reviewer()), null, null, null, null, null);
        assertEquals(3, page.items().size()); assertNotNull(page.sourceWatermark()); assertNull(page.nextCursor());
        assertEquals(1, svc.positions(c.as(c.reviewer()), "STOCKOUT", null, null, null, null).items().size());
        assertEquals(1, svc.positions(c.as(c.reviewer()), null, "lot-a", null, null, null).items().size());
        // Redistribution: officer requests, a pharmacist accepts, the receipt is reconciled.
        UUID rq = UUID.randomUUID();
        var r = svc.requestRedistribution(c.as(c.off1()), a2.snapshotId(), rq, toLoc, d("300"), "stockout_cover");
        assertEquals("REQUESTED", r.state());
        assertEquals(r, svc.requestRedistribution(c.as(c.off1()), a2.snapshotId(), rq, toLoc, d("300"), "stockout_cover"), "replay returns the stored request");
        assertEquals("ACCEPTED", svc.respond(c.as(c.pharm1()), rq, "ACCEPT", "dispatch:syn-1").state());
        var done = svc.reconcileReceipt(c.as(c.off2()), rq, "receipt:syn-1", d("300"));
        assertEquals("RECONCILED", done.state());
        assertEquals(done, svc.reconcileReceipt(c.as(c.off2()), rq, "receipt:syn-1", d("300")));
        UUID rq2 = UUID.randomUUID();
        svc.requestRedistribution(c.as(c.off1()), a2.snapshotId(), rq2, toLoc, d("100"), "stockout_cover");
        svc.respond(c.as(c.pharm2()), rq2, "ACCEPT", "dispatch:syn-2");
        assertEquals("DISCREPANCY", svc.reconcileReceipt(c.as(c.off1()), rq2, "receipt:syn-2", d("90")).state(), "a short receipt is a discrepancy, never adjusted");
        Report rep = svc.report(c.as(c.reviewer()), null, null);
        assertEquals(3, rep.positions()); assertEquals(1, rep.stockouts()); assertEquals(1, rep.expiryRisk()); assertEquals(1, rep.daysOfStockUnknown());
        assertEquals(3, rep.activeFacilities()); assertEquals(1, rep.activeFacilitiesNotReporting(), "a facility that never reported is counted, not treated as zero stock");
        assertEquals(1, rep.redistributionsReconciled()); assertEquals(1, rep.redistributionsDiscrepancy()); assertEquals(0, rep.redistributionsOpen());
        assertEquals("commodity-stock-v1", rep.definitionVersion()); assertNotNull(rep.medianDaysOfStock());
        assertNotNull(silent);
    }

    @Test void unapprovedUnitsAreNotCountedNoShadowLedgerAndSeparationOfDuties() { // MS-27-T02
        Ctx c = ctx();
        var raw = snap(c, "RDT-1", "LOT-R", "store-1", "40", "KIT25", 1, today().plusDays(300), "2");
        assertEquals("UNIT_NOT_APPROVED", raw.normalization()); assertNull(raw.baseQuantity()); assertNull(raw.daysOfStock());
        Report rep = svc.report(c.as(c.off1()), null, null);
        assertEquals(1, rep.positions()); assertEquals(0, rep.counted()); assertEquals(1, rep.unitNotApproved()); assertNull(rep.medianDaysOfStock(), "nothing counted: missing, not zero");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.requestRedistribution(c.as(c.off1()), raw.snapshotId(), UUID.randomUUID(), "store-2", d("1"), "cover"));
        assertEquals(1, denials(c.tenant(), "COMMODITY_UNIT_NOT_APPROVED"));
        // Conversions: proposer cannot approve; approval needs a pharmacist with step-up; officers cannot approve.
        UUID own = UUID.randomUUID();
        svc.proposeConversion(c.as(c.off2()), own, "RDT-1", "KIT25", "TEST", d("25"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decideConversion(c.as(c.off2()), own, "APPROVE", "approval:self"));
        assertEquals(1, denials(c.tenant(), "COMMODITY_PROPOSER_CANNOT_APPROVE"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decideConversion(c.as(c.off1()), own, "APPROVE", "approval:x"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decideConversion(principal(c.tenant(), c.pharm1(), false), own, "APPROVE", "approval:x"));
        assertEquals(1, denials(c.tenant(), "STEP_UP_REQUIRED"));
        assertEquals("APPROVED", svc.decideConversion(c.as(c.pharm1()), own, "APPROVE", "approval:ok").state());
        UUID dup = UUID.randomUUID();
        svc.proposeConversion(c.as(c.off1()), dup, "RDT-1", "KIT25", "TEST", d("20"));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.decideConversion(c.as(c.pharm2()), dup, "APPROVE", "approval:2"), "one approved conversion per product and unit");
        assertThrows(IllegalArgumentException.class, () -> svc.proposeConversion(c.as(c.off1()), UUID.randomUUID(), "RDT-1", "KIT10", "TEST", d("0")));
        // A later snapshot is normalised; an older or equal source version is refused (no shadow ledger, no rewind).
        var norm = snap(c, "RDT-1", "LOT-R", "store-1", "40", "KIT25", 2, today().plusDays(300), "2");
        assertEquals(0, d("1000").compareTo(norm.baseQuantity()));
        assertThrows(FoundationExceptions.Conflict.class, () -> snap(c, "RDT-1", "LOT-R", "store-1", "41", "KIT25", 2, null, null));
        assertThrows(FoundationExceptions.Conflict.class, () -> snap(c, "RDT-1", "LOT-R", "store-1", "41", "KIT25", 1, null, null));
        assertThrows(IllegalArgumentException.class, () -> snap(c, "RDT-1", "LOT-R", "store-1", "-1", "KIT25", 3, null, null));
        // Superseded snapshot, over-quantity and inactive facility destination are refused.
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.requestRedistribution(c.as(c.off1()), raw.snapshotId(), UUID.randomUUID(), "store-2", d("1"), "cover"));
        assertEquals(1, denials(c.tenant(), "COMMODITY_SNAPSHOT_SUPERSEDED"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.requestRedistribution(c.as(c.off1()), norm.snapshotId(), UUID.randomUUID(), "store-2", d("1001"), "cover"));
        assertEquals(1, denials(c.tenant(), "COMMODITY_QUANTITY_EXCEEDS_STOCK"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.requestRedistribution(c.as(c.off1()), norm.snapshotId(), UUID.randomUUID(), "facility:" + UUID.randomUUID(), d("1"), "cover"));
        assertEquals(1, denials(c.tenant(), "COMMODITY_DESTINATION_NOT_ACTIVE"));
        // The requester cannot answer their own request (off2 also holds pharmacist); a receipt needs an accepted request.
        UUID rq = UUID.randomUUID();
        svc.requestRedistribution(c.as(c.off2()), norm.snapshotId(), rq, "store-2", d("100"), "cover");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.reconcileReceipt(c.as(c.off1()), rq, "receipt:early", d("100")));
        assertEquals(1, denials(c.tenant(), "COMMODITY_NOT_ACCEPTED"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.respond(c.as(c.off2()), rq, "ACCEPT", "dispatch:self"));
        assertEquals(1, denials(c.tenant(), "COMMODITY_REQUESTER_CANNOT_RESPOND"));
        assertEquals("DECLINED", svc.respond(c.as(c.pharm1()), rq, "DECLINE", "reason:no_transport").state());
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.respond(c.as(c.pharm2()), rq, "ACCEPT", "dispatch:late"));
        // Append-only: the runtime cannot rewrite a snapshot.
        assertThrows(Exception.class, () -> db.update("update cm_snapshot set quantity=0 where snapshot_id=?", norm.snapshotId()));
    }

    @Test void replaysConflictsRolesAndTenantIsolation() { // MS-27-T03
        Ctx c = ctx();
        UUID id = UUID.randomUUID();
        Instant at = ago(2);
        var s1 = svc.receive(c.as(c.off1()), id, "ORS-1", "LOT-O", "store-9", d("5"), "SACHET", at, 1, null, null);
        assertEquals(s1, svc.receive(c.as(c.off1()), id, "ORS-1", "LOT-O", "store-9", d("5"), "SACHET", at, 1, null, null), "replay returns the stored snapshot");
        var reused = assertThrows(FoundationExceptions.Conflict.class, () -> svc.receive(c.as(c.off1()), id, "ORS-1", "LOT-O", "store-9", d("6"), "SACHET", at, 1, null, null));
        assertEquals("REQUEST_ID_REUSED", reused.getMessage());
        UUID cid = UUID.randomUUID();
        svc.proposeConversion(c.as(c.off1()), cid, "ORS-1", "SACHET", "SACHET", d("1"));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.proposeConversion(c.as(c.off1()), cid, "ORS-1", "SACHET", "SACHET", d("2")));
        // Roles: a pharmacist cannot ingest; a reviewer can only read; an ungranted subject is denied.
        assertThrows(FoundationExceptions.Denied.class, () -> svc.receive(c.as(c.pharm1()), UUID.randomUUID(), "ORS-1", "LOT-O", "store-9", d("5"), "SACHET", at, 2, null, null));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.requestRedistribution(c.as(c.reviewer()), s1.snapshotId(), UUID.randomUUID(), "store-2", d("1"), "cover"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.positions(c.as(subject("nobody")), null, null, null, null, null));
        assertTrue(adminCount("select count(*) from audit_event where tenant_id=? and decision='DENY'", c.tenant()) >= 3);
        // Another tenant sees nothing and cannot open the record.
        Ctx other = ctx();
        assertEquals(0, svc.positions(other.as(other.reviewer()), null, null, null, null, null).items().size());
        assertThrows(FoundationExceptions.Missing.class, () -> svc.detail(other.as(other.reviewer()), s1.snapshotId()));
        assertNull(svc.report(other.as(other.reviewer()), null, null).sourceWatermark(), "no data: no watermark");
        assertThrows(IllegalArgumentException.class, () -> svc.report(c.as(c.reviewer()), today(), today().minusDays(1)));
    }
}

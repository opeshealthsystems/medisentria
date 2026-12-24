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
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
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
    private static LocalDate today() { return LocalDate.now(); }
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
        UUID lapsed = activeFacility(c.tenant()); // activated, but its latest submission's licence has expired: not eligible
        adminSql("insert into facility_submission(tenant_id,facility_ref,revision,official_code,authority_ref,registry_basis,licence_ref,licence_expiry,geography_code,representative_ref,submitted_by) values (?,?,2,?,'authority:syn','NATIONAL_REGISTRY','lic:syn',current_date-1,'CM-SYN','rep:syn','fixture')",
            c.tenant(), lapsed, "SYN-" + lapsed.toString().substring(0, 8));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.requestRedistribution(c.as(c.off1()), norm.snapshotId(), UUID.randomUUID(), "facility:" + lapsed, d("1"), "cover"));
        assertEquals(2, denials(c.tenant(), "COMMODITY_DESTINATION_NOT_ACTIVE"));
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

    /** Synthetic bulk fixture: current NORMALIZED positions inserted directly (privileged), lot refs L00001.. in one location. */
    private void bulk(UUID t, String product, String loc, int fromLot, int toLot, String base, String use, String expirySql) {
        adminSql("insert into cm_snapshot(tenant_id,snapshot_id,product_code,lot_ref,location_ref,quantity,unit,observed_at,source_version,expiry_date,avg_daily_use,base_quantity,base_unit,normalization,received_by)"
            + " select ?,gen_random_uuid(),?,'L'||lpad(i::text,5,'0'),?,?::numeric,'TABLET',now()-interval '1 day',1," + expirySql + ",?::numeric,?::numeric,'TABLET','NORMALIZED','fixture' from generate_series(?,?) i",
            t, product, loc, base, use, base, fromLot, toLot);
    }

    @Test void filtersPagingAndReportCoverTheWholePopulationBeyondFiveThousand() { // MS-27 review: no truncation at 5,000
        Ctx c = ctx();
        // 2,500 positions with 100 days of stock, 2,550 with 10 days, then 50 stockouts sorted last (L05051..L05100).
        bulk(c.tenant(), "BULK-1", "store-b", 1, 2500, "100", "1", "null");
        bulk(c.tenant(), "BULK-1", "store-b", 2501, 5050, "10", "1", "null");
        bulk(c.tenant(), "BULK-1", "store-b", 5051, 5100, "0", "1", "null");
        var out = svc.positions(c.as(c.reviewer()), "STOCKOUT", null, null, null, null);
        assertEquals(50, out.items().size(), "stockouts past the 5,000th position are found"); assertNull(out.nextCursor());
        assertTrue(out.items().stream().allMatch(x -> x.status().equals("STOCKOUT")));
        assertEquals(1, svc.positions(c.as(c.reviewer()), null, "l05100", null, null, null).items().size(), "search reaches the last position");
        var p100 = svc.positions(c.as(c.reviewer()), null, null, null, null, 5000);
        assertEquals(50, p100.items().size()); assertEquals(5050, p100.nextCursor());
        var last = svc.positions(c.as(c.reviewer()), null, null, null, null, 5050);
        assertEquals(50, last.items().size()); assertNull(last.nextCursor()); assertEquals("L05100", last.items().getLast().lotRef());
        Report rep = svc.report(c.as(c.reviewer()), null, null);
        assertEquals(5100, rep.positions()); assertEquals(5100, rep.counted()); assertEquals(50, rep.stockouts());
        assertEquals(2600, rep.understock()); assertEquals(0, rep.daysOfStockUnknown());
        assertEquals(10L, rep.medianDaysOfStock(), "median over all 5,100 positions, not the first 5,000 (which would give 55)");
    }

    @Test void daysOfStockNamesTheLowestCountedPositionOfEachProductAndNothingUnknown() {
        Ctx c = ctx();
        bulk(c.tenant(), "DAYS-1", "store-a", 1, 300, "100", "1", "null"); bulk(c.tenant(), "DAYS-1", "store-b", 301, 301, "7", "1", "null");
        bulk(c.tenant(), "DAYS-2", "store-a", 1, 10, "3", "1", "null");
        bulk(c.tenant(), "DAYS-3", "store-a", 1, 5, "50", null, "null"); // no daily use: days unknown, so not listed rather than zero
        assertEquals(java.util.List.of(new ProductDays("DAYS-2", "store-a", 3), new ProductDays("DAYS-1", "store-b", 7)), svc.daysOfStock(c.as(c.reviewer())));
        assertTrue(svc.daysOfStock(ctxReviewer()).isEmpty(), "another tenant sees none of it");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.daysOfStock(principal(c.tenant(), subject("nobody"))));
    }
    private Principal ctxReviewer() { Ctx o = ctx(); return o.as(o.reviewer()); }

    @Test void fefoPicksTheEarliestExpiringLotsBeforeTheLotLimit() { // MS-27 review: order before LIMIT 200
        Ctx c = ctx();
        // 250 lots inserted so that later-inserted lots expire earlier; the earliest-expiring lot is inserted last. L-EARLY plus the 199 earliest bulk lots (L00250..L00052) fill the 200.
        bulk(c.tenant(), "FEFO-1", "store-f", 1, 250, "100", "1", "(now() at time zone 'UTC')::date + (1000 - i)");
        approvedConversion(c, "FEFO-1", "BOX10", "10");
        var early = snap(c, "FEFO-1", "L-EARLY", "store-f", "1", "BOX10", 1, today().plusDays(100), "1");
        var lots = svc.detail(c.as(c.reviewer()), early.snapshotId()).lotsAtLocation();
        assertEquals(251, lots.size(), "every lot of the product at the location, no cap");
        assertEquals("L-EARLY", lots.get(0).lotRef()); assertEquals("L00250", lots.get(1).lotRef()); assertEquals("L00001", lots.getLast().lotRef());
    }

    @Test void concurrentApprovalsOfCompetingConversionsCannotBothCommit() throws Exception { // MS-27 review: serialised approvals
        Ctx c = ctx();
        for (int round = 0; round < 8; round++) {
            String product = "RACE-" + round;
            UUID a = UUID.randomUUID(), b = UUID.randomUUID();
            svc.proposeConversion(c.as(c.off1()), a, product, "BOX", "TABLET", d("10"));
            svc.proposeConversion(c.as(c.off1()), b, product, "BOX", "TABLET", d("12"));
            var gate = new CountDownLatch(1);
            try (var pool = Executors.newFixedThreadPool(2)) {
                Callable<Boolean> ra = () -> { gate.await(); try { svc.decideConversion(c.as(c.pharm1()), a, "APPROVE", "approval:a"); return true; } catch (FoundationExceptions.Conflict e) { return false; } };
                Callable<Boolean> rb = () -> { gate.await(); try { svc.decideConversion(c.as(c.pharm2()), b, "APPROVE", "approval:b"); return true; } catch (FoundationExceptions.Conflict e) { return false; } };
                var fa = pool.submit(ra); var fb = pool.submit(rb); gate.countDown();
                assertNotEquals(fa.get(20, TimeUnit.SECONDS), fb.get(20, TimeUnit.SECONDS), "exactly one approval wins");
            }
            assertEquals(1, adminCount("select count(*) from cm_conversion c join cm_conversion_decision d on d.tenant_id=c.tenant_id and d.conversion_id=c.conversion_id and d.decision='APPROVED' where c.tenant_id=? and c.product_code=?", c.tenant(), product));
        }
    }

    @Test void reportExportCarriesTheSameGatedSuppressedFigures() { // MS-27 export
        Ctx c = ctx();
        approvedConversion(c, "SYN-EXP", "BOX10", "10");
        snap(c, "SYN-EXP", "LOT-E", "facility:" + activeFacility(c.tenant()), "5", "BOX10", 1, today().plusDays(400), "1");
        Report rep = svc.report(c.as(c.reviewer()), null, null);
        String csv = com.opeshealth.medisentria.reporting.ReportCsv.toCsv(rep);
        assertTrue(csv.startsWith("field,value\n"));
        assertTrue(csv.contains("\"activeFacilities\",\"" + rep.activeFacilities() + "\""));
        Ctx other = ctx();
        String outsider = subject("no");
        assertThrows(RuntimeException.class, () -> svc.report(other.as(outsider), null, null), "export path uses the same gate: no grant, no export");
    }

    @Test void aFacilityScopedOfficerSeesIngestsAndReportsOnlyTheirFacility() { // MS-27 facility scope
        Ctx c = ctx();
        UUID mine = activeFacility(c.tenant()), other = activeFacility(c.tenant());
        String local = subject("lol");
        grant(c.tenant(), local, "logistics_officer", "commodity_monitoring", "facility:" + mine);
        approvedConversion(c, "SYN-FAC", "BOX10", "10");
        var a = snap(c, "SYN-FAC", "LOT-A", "facility:" + mine, "5", "BOX10", 1, today().plusDays(400), "1");
        var b = snap(c, "SYN-FAC", "LOT-B", "facility:" + other, "0", "BOX10", 1, today().plusDays(400), "1");
        var page = svc.positions(c.as(local), null, null, null, null, null);
        assertEquals(1, page.items().size()); assertEquals(a.snapshotId(), page.items().getFirst().snapshotId());
        assertEquals(2, svc.positions(c.as(c.off1()), null, null, null, null, null).items().size(), "a tenant-wide grant is unrestricted");
        assertThrows(FoundationExceptions.Missing.class, () -> svc.detail(c.as(local), b.snapshotId()));
        assertTrue(adminCount("select count(*) from audit_event where tenant_id=? and decision='DENY' and reason_code='FACILITY_OUT_OF_SCOPE' and action=?", c.tenant(), "COMMODITY_READ") >= 1, "a cross-facility read is refused and audited: COMMODITY_READ");
        assertEquals(a.snapshotId(), svc.detail(c.as(local), a.snapshotId()).snapshot().snapshotId());
        Report rep = svc.report(c.as(local), null, null);
        assertEquals(1, rep.positions()); assertEquals(0, rep.stockouts(), "the other facility's stockout is not in this facility's report"); assertEquals(1, rep.activeFacilities());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.receive(c.as(local), UUID.randomUUID(), "SYN-FAC", "LOT-C", "facility:" + other, d("1"), "BOX10", ago(1), 1, null, null));
        assertEquals(2, denials(c.tenant(), "FACILITY_OUT_OF_SCOPE"), "refused commands and, since the facility-scope sweep, refused reads by id");
        assertNotNull(svc.receive(c.as(local), UUID.randomUUID(), "SYN-FAC", "LOT-C", "facility:" + mine, d("1"), "BOX10", ago(1), 1, null, null));
        assertFalse(svc.conversions(c.as(local)).isEmpty(), "approved conversions are tenant reference data");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.requestRedistribution(c.as(local), b.snapshotId(), UUID.randomUUID(), "facility:" + mine, d("1"), "stockout_cover"));
        // A delivery from the other facility to this one: the destination officer reaches it from the redistribution list and reconciles it,
        // without the source snapshot's stock history becoming visible.
        var c2 = snap(c, "SYN-FAC", "LOT-D", "facility:" + other, "50", "BOX10", 1, today().plusDays(400), "1");
        UUID inbound = UUID.randomUUID();
        svc.requestRedistribution(c.as(c.off1()), c2.snapshotId(), inbound, "facility:" + mine, d("100"), "stockout_cover");
        svc.respond(c.as(c.pharm1()), inbound, "ACCEPT", "dispatch:syn-in");
        var listed = svc.redistributions(c.as(local)).stream().filter(r -> r.requestId().equals(inbound)).findFirst().orElseThrow();
        assertEquals("ACCEPTED", listed.state());
        assertThrows(FoundationExceptions.Missing.class, () -> svc.detail(c.as(local), c2.snapshotId()), "the source snapshot stays out of reach");
        assertEquals("receipt:syn-in", svc.reconcileReceipt(c.as(local), inbound, "receipt:syn-in", d("100")).receiptRef());
        String elsewhere = subject("loe"); grant(c.tenant(), elsewhere, "logistics_officer", "commodity_monitoring", "facility:" + activeFacility(c.tenant()));
        assertTrue(svc.redistributions(c.as(elsewhere)).stream().noneMatch(r -> r.requestId().equals(inbound)), "a third facility does not see the movement");
    }

    @Test void aSourcePullIngestsThroughTheConnectorUnderTheSameRulesAndAnUnreachableSourceIsNeverZero() { // MS-27 source connector (mock transport)
        Ctx c = ctx();
        approvedConversion(c, "SYN-RDT", "KIT25", "25");
        UUID run = UUID.randomUUID();
        var first = svc.pull(c.as(c.off1()), run, "mock:lmis");
        assertEquals(List.of("COMPLETED", 3, 0, 0, 0), List.of(first.outcome(), first.received(), first.unchanged(), first.stale(), first.refused()));
        assertEquals(first, svc.pull(c.as(c.off1()), run, "mock:lmis"), "replaying a run pulls nothing again");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.pull(c.as(c.off1()), run, "mock:lmis-v2"));
        var page = svc.positions(c.as(c.reviewer()), null, null, null, null, null);
        assertEquals(3, page.items().size());
        assertEquals(0, d("1000").compareTo(page.items().stream().filter(s -> s.productCode().equals("SYN-RDT")).findFirst().get().baseQuantity()), "approved unit normalised");
        assertNull(page.items().stream().filter(s -> s.productCode().equals("SYN-ITN")).findFirst().get().baseQuantity(), "an unapproved unit is stored but never counted");
        // The same positions again: already held, nothing stored twice. A newer source version replaces nothing and is received.
        var again = svc.pull(c.as(c.off2()), UUID.randomUUID(), "mock:lmis");
        assertEquals(List.of(0, 3), List.of(again.received(), again.unchanged()));
        var v2 = svc.pull(c.as(c.off1()), UUID.randomUUID(), "mock:lmis-v2");
        assertEquals(1, v2.received());
        assertEquals(4, adminCount("select count(*) from cm_snapshot where tenant_id=?", c.tenant()));
        assertEquals(0, d("750").compareTo(svc.positions(c.as(c.reviewer()), null, "LOT-MOCK-1", null, null, null).items().getFirst().baseQuantity()));
        var older = svc.pull(c.as(c.off1()), UUID.randomUUID(), "mock:lmis");
        assertEquals(List.of(0, 3, 0), List.of(older.received(), older.unchanged(), older.refused()), "version-1 records are already held and never displace version 2");
        assertEquals(0, d("750").compareTo(svc.positions(c.as(c.reviewer()), null, "LOT-MOCK-1", null, null, null).items().getFirst().baseQuantity()));
        // Unreachable source: recorded, nothing changes. Unconfigured source: refused. Pulling needs a tenant-wide logistics officer.
        var down = svc.pull(c.as(c.off1()), UUID.randomUUID(), "mock:down");
        assertEquals(List.of("UNAVAILABLE", 0), List.of(down.outcome(), down.received()));
        assertEquals(4, adminCount("select count(*) from cm_snapshot where tenant_id=?", c.tenant()));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.pull(c.as(c.off1()), UUID.randomUUID(), "lmis:national"));
        assertEquals(1, denials(c.tenant(), "COMMODITY_SOURCE_NOT_CONFIGURED"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.pull(c.as(c.reviewer()), UUID.randomUUID(), "mock:lmis"));
        assertEquals(5, svc.pulls(c.as(c.off1())).size(), "a refused or conflicting pull is not a run");
    }

    @Autowired com.opeshealth.medisentria.reporting.ReportExporter exporter;

    @Test void exportIsAuditedAsADistinctEventAndDeniedExportsLeaveNoAllowEvent() { // export audit
        Ctx c = ctx();
        var resp = exporter.csv(c.as(c.reviewer()), "commodity-report", CommodityService.PURPOSE_NAME, "recipient:synthetic", () -> svc.report(c.as(c.reviewer()), null, null));
        assertTrue(new String(resp.getBody(), java.nio.charset.StandardCharsets.UTF_8).startsWith("field,value"));
        assertEquals(1, adminCount("select count(*) from audit_event where tenant_id=? and action='REPORT_EXPORT' and decision='ALLOW' and resource_ref='commodity-report' and actor=?", c.tenant(), c.reviewer()));
        String outsider = subject("no");
        assertThrows(RuntimeException.class, () -> exporter.csv(c.as(outsider), "commodity-report", CommodityService.PURPOSE_NAME, "recipient:synthetic", () -> svc.report(c.as(outsider), null, null)));
        assertEquals(0, adminCount("select count(*) from audit_event where tenant_id=? and action='REPORT_EXPORT' and actor=?", c.tenant(), outsider));
    }
}

package com.opeshealth.medisentria.imports;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.foundation.geography.GeographyService;
import com.opeshealth.medisentria.foundation.geography.GeographyService.ImportCommand;
import com.opeshealth.medisentria.foundation.geography.GeographyService.UnitInput;
import com.opeshealth.medisentria.imports.ImportService.*;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Governed import centre against PostgreSQL. Synthetic facilities, practitioners, areas and products only. */
class ImportIntegrationTest extends FoundationTestBase {
    @Autowired ImportService svc;
    @Autowired GeographyService geography;

    private record Ctx(UUID tenant, String officer, String reviewer, String reviewer2) { Principal as(String who) { return principal(tenant, who); } }
    private Ctx ctx(String role, String purpose) {
        UUID t = UUID.randomUUID();
        Ctx c = new Ctx(t, subject("imp"), subject("rev"), subject("rev"));
        grant(t, c.officer(), "import_officer", "data_import");
        grant(t, c.reviewer(), "import_reviewer", "data_import"); grant(t, c.reviewer2(), "import_reviewer", "data_import");
        for (String s : List.of(c.officer(), c.reviewer(), c.reviewer2())) grant(t, s, role, purpose);
        return c;
    }
    private void publishGeography(UUID t) {
        String gs = subject("geo"), gr = subject("gr");
        grant(t, gs, "registry_steward", "registry_management"); grant(t, gr, "government_reviewer", "registry_management");
        UUID v = UUID.randomUUID();
        geography.importVersion(principal(t, gs), new ImportCommand(v, "CM", "authority:syn", LocalDate.of(2024, 1, 1), List.of(
            new UnitInput("REGION", "SYN-R1", "R", null, LocalDate.of(2020, 1, 1), null), new UnitInput("DISTRICT", "SYN-D1", "D1", "SYN-R1", LocalDate.of(2020, 1, 1), null))));
        geography.publish(principal(t, gr), v, "approval:geo");
    }
    private UUID facility(UUID t) {
        UUID f = UUID.randomUUID();
        adminSql("insert into facility_submission(tenant_id,facility_ref,revision,official_code,authority_ref,registry_basis,licence_ref,licence_expiry,geography_code,representative_ref,submitted_by) values (?,?,1,?,'authority:syn','NATIONAL_REGISTRY','lic:syn',current_date+365,'SYN-D1','rep:syn','fixture')",
            t, f, "SYN-F-" + f.toString().substring(0, 8));
        adminSql("insert into facility_event(tenant_id,facility_ref,revision,state,actor) values (?,?,1,'ACTIVATED','fixture')", t, f);
        return f;
    }
    private BatchView upload(Ctx c, String who, String dataset, String csv) { return svc.upload(c.as(who), new UploadCommand(UUID.randomUUID(), dataset, "synthetic.csv", csv)); }
    private static String hwCsv(String... rows) { return "practitioner_ref,facility_ref,cadre_code\n" + String.join("\n", rows) + "\n"; }

    @Test void facilitiesCommitThroughTheRegistryAfterIndependentReview() {
        Ctx c = ctx("facility_registrar", "registry_management");
        publishGeography(c.tenant());
        String code = "SYN-IMP-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        String csv = "﻿official_code;licence_ref;licence_expiry;geography_code;representative_ref\r\n" + code + ";licence:syn-1;2031-01-31;SYN-D1;rep:syn-1\r\n";
        BatchView b = upload(c, c.officer(), ImportDatasets.FACILITIES, csv);
        assertEquals("VALIDATED", b.state()); assertEquals(1, b.rowCount()); assertEquals(0, b.errorCount());
        assertEquals(0, adminCount("select count(*) from facility_submission where tenant_id=?", c.tenant()), "staged only: nothing live before approval");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.approve(c.as(c.officer()), b.batchId()), "an officer is not a reviewer");
        grant(c.tenant(), c.officer(), "import_reviewer", "data_import");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.approve(c.as(c.officer()), b.batchId()));
        assertEquals(1, denials(c.tenant(), "SELF_APPROVAL"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.approve(principal(c.tenant(), c.reviewer(), false), b.batchId()), "step-up required");
        BatchView done = svc.approve(c.as(c.reviewer()), b.batchId());
        assertEquals("COMMITTED", done.state()); assertEquals(c.reviewer(), done.decidedBy());
        assertEquals(1, adminCount("select count(*) from facility_submission where tenant_id=? and official_code=?", c.tenant(), code));
        assertEquals(1, adminCount("select count(*) from facility_event where tenant_id=? and state='SUBMITTED'", c.tenant()), "the registry's own workflow still applies");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.approve(c.as(c.reviewer2()), b.batchId()), "never committed twice");
        assertThrows(FoundationExceptions.Rejected.class, () -> upload(c, c.officer(), ImportDatasets.FACILITIES, csv), "same file cannot be staged again");
        assertEquals(1, denials(c.tenant(), "IMPORT_DUPLICATE_FILE"));
        // Re-uploading the same records in a different file is reported as already existing.
        BatchView again = upload(c, c.officer(), ImportDatasets.FACILITIES, csv.replace("\r\n", "\n"));
        assertEquals("INVALID", again.state());
        assertEquals(List.of("ALREADY_EXISTS"), svc.detail(c.as(c.officer()), again.batchId()).problems().getFirst().problems());
        assertEquals(2, adminCount("select count(*) from audit_event where tenant_id=? and action='IMPORT_UPLOAD' and decision='ALLOW'", c.tenant()));
        assertEquals(1, adminCount("select count(*) from audit_event where tenant_id=? and action='IMPORT_COMMIT'", c.tenant()));
    }

    @Test void invalidRowsAreReportedAndTheErrorReportIsSafe() {
        Ctx c = ctx("facility_admin", "workforce_registry");
        UUID f = facility(c.tenant());
        String csv = hwCsv("pr:syn-1," + f + ",NURSE", "pr:syn-1," + f + ",NURSE", "pr:syn-2,not-a-uuid,NURSE", "=HYPERLINK(1)," + f + ",NURSE",
            "pr:syn-3," + UUID.randomUUID() + ",NURSE", "pr:syn-4," + f, "practitioner:SYN-EXAMPLE,00000000-0000-4000-8000-000000000001,NURSE", "pr:syn-5," + f + ",");
        BatchView b = upload(c, c.officer(), ImportDatasets.HEALTH_WORKERS, csv);
        assertEquals("INVALID", b.state()); assertEquals(8, b.rowCount()); assertEquals(7, b.errorCount());
        Map<Integer, List<String>> byRow = new HashMap<>();
        svc.detail(c.as(c.reviewer()), b.batchId()).problems().forEach(r -> byRow.put(r.rowNo(), r.problems()));
        assertFalse(byRow.containsKey(1));
        assertEquals(List.of("DUPLICATE_IN_FILE"), byRow.get(2));
        assertEquals(List.of("facility_ref:INVALID_UUID"), byRow.get(3));
        assertEquals(List.of("practitioner_ref:INVALID_FORMAT"), byRow.get(4));
        assertEquals(List.of("facility_ref:UNKNOWN_FACILITY"), byRow.get(5));
        assertEquals(List.of("WRONG_CELL_COUNT"), byRow.get(6));
        assertEquals(List.of("EXAMPLE_ROW"), byRow.get(7));
        assertEquals(List.of("cadre_code:REQUIRED"), byRow.get(8));
        String report = svc.errorReport(c.as(c.officer()), b.batchId());
        assertTrue(report.startsWith(ImportCsv.BOM + "line,problems,practitioner_ref,facility_ref,cadre_code"));
        assertTrue(report.contains("'=HYPERLINK(1)"), "formula cells are neutralised");
        assertEquals(8, report.split("\r\n").length);
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.approve(c.as(c.reviewer()), b.batchId()), "an invalid batch cannot be approved");
        assertEquals("REJECTED", svc.reject(c.as(c.reviewer()), b.batchId(), "fix_and_resubmit").state());
        // Unknown and missing columns refuse the whole file.
        assertThrows(FoundationExceptions.Rejected.class, () -> upload(c, c.officer(), ImportDatasets.HEALTH_WORKERS, "practitioner_ref,facility_ref,cadre_code,name\na,b,c,d\n"));
        assertEquals(1, denials(c.tenant(), "IMPORT_UNKNOWN_COLUMN"));
        assertThrows(FoundationExceptions.Rejected.class, () -> upload(c, c.officer(), ImportDatasets.HEALTH_WORKERS, "practitioner_ref,facility_ref\na,b\n"));
        assertEquals(1, denials(c.tenant(), "IMPORT_MISSING_COLUMN"));
        assertThrows(FoundationExceptions.Rejected.class, () -> upload(c, c.officer(), ImportDatasets.HEALTH_WORKERS, "practitioner_ref,facility_ref,cadre_code\n\"open,b,c\n"));
        assertThrows(FoundationExceptions.Denied.class, () -> upload(c, subject("nobody"), ImportDatasets.HEALTH_WORKERS, hwCsv("pr:x," + f + ",NURSE")));
    }

    @Test void existingDuplicatesAreFoundBeyondAnyListCapAndOutOfScopeRowsAreRefused() {
        Ctx c = ctx("facility_admin", "workforce_registry");
        UUID f = facility(c.tenant()), other = facility(c.tenant());
        for (int i = 0; i < 260; i++) adminSql("insert into hw_worker(tenant_id,worker_id,practitioner_ref,facility_ref,cadre_code,invited_by) values (?,?,?,?,'NURSE','fixture')",
            c.tenant(), UUID.randomUUID(), "pr:old-" + i, f.toString());
        BatchView b = upload(c, c.officer(), ImportDatasets.CHW_ROSTER, "practitioner_ref,facility_ref\npr:old-259," + f + "\npr:new-1," + f + "\n");
        assertEquals(List.of("ALREADY_EXISTS"), svc.detail(c.as(c.officer()), b.batchId()).problems().getFirst().problems(), "the 260th existing record is still found");
        // A facility-scoped officer may only import for their own facility.
        String local = subject("imp");
        grant(c.tenant(), local, "import_officer", "data_import", "facility:" + f); grant(c.tenant(), local, "facility_admin", "workforce_registry");
        BatchView mixed = upload(c, local, ImportDatasets.CHW_ROSTER, "practitioner_ref,facility_ref\npr:chw-1," + f + "\npr:chw-2," + other + "\n");
        var problems = svc.detail(c.as(local), mixed.batchId()).problems();
        assertEquals(1, problems.size()); assertEquals(2, problems.getFirst().rowNo()); assertEquals(List.of("OUT_OF_SCOPE"), problems.getFirst().problems());
        assertThrows(FoundationExceptions.Missing.class, () -> svc.detail(c.as(local), b.batchId()), "facility-scoped officers see only their own batches");
        // Tenant-scope reviewers cannot approve rows outside their own scope either.
        String scopedReviewer = subject("rev");
        grant(c.tenant(), scopedReviewer, "import_reviewer", "data_import", "facility:" + other); grant(c.tenant(), scopedReviewer, "facility_admin", "workforce_registry");
        BatchView ok = upload(c, local, ImportDatasets.CHW_ROSTER, "practitioner_ref,facility_ref\npr:chw-9," + f + "\n");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.approve(c.as(scopedReviewer), ok.batchId()));
        assertEquals(1, denials(c.tenant(), "IMPORT_OUT_OF_SCOPE"));
        BatchView done = svc.approve(c.as(c.reviewer()), ok.batchId());
        assertEquals("COMMITTED", done.state());
        assertEquals(1, adminCount("select count(*) from hw_worker where tenant_id=? and practitioner_ref='pr:chw-9' and cadre_code='CHW'", c.tenant()));
    }

    @Test void concurrentApprovalsCommitExactlyOnce() throws Exception {
        Ctx c = ctx("facility_admin", "workforce_registry");
        UUID f = facility(c.tenant());
        StringBuilder rows = new StringBuilder();
        for (int i = 0; i < 30; i++) rows.append("pr:con-").append(i).append(',').append(f).append(",MIDWIFE\n");
        BatchView b = upload(c, c.officer(), ImportDatasets.HEALTH_WORKERS, "practitioner_ref,facility_ref,cadre_code\n" + rows);
        var pool = Executors.newFixedThreadPool(2);
        CountDownLatch go = new CountDownLatch(1);
        Callable<String> a1 = () -> { go.await(); try { return svc.approve(c.as(c.reviewer()), b.batchId()).state(); } catch (FoundationExceptions.Conflict e) { return "CONFLICT"; } };
        Callable<String> a2 = () -> { go.await(); try { return svc.approve(c.as(c.reviewer2()), b.batchId()).state(); } catch (FoundationExceptions.Conflict e) { return "CONFLICT"; } };
        var f1 = pool.submit(a1); var f2 = pool.submit(a2);
        go.countDown();
        List<String> out = new ArrayList<>(List.of(f1.get(60, TimeUnit.SECONDS), f2.get(60, TimeUnit.SECONDS)));
        pool.shutdown();
        Collections.sort(out);
        assertEquals(List.of("COMMITTED", "CONFLICT"), out);
        assertEquals(30, adminCount("select count(*) from hw_worker where tenant_id=?", c.tenant()));
        assertEquals(1, adminCount("select count(*) from import_event where tenant_id=? and state='COMMITTED'", c.tenant()));
    }

    @Test void aFailedCommitWritesNothingAndIsRecorded() {
        Ctx c = ctx("facility_admin", "workforce_registry");
        UUID f = facility(c.tenant());
        BatchView b = upload(c, c.officer(), ImportDatasets.HEALTH_WORKERS, hwCsv("pr:a," + f + ",NURSE", "pr:b," + f + ",NURSE"));
        // The second practitioner is linked elsewhere after validation: re-validation on approval catches it and nothing is written.
        adminSql("insert into hw_worker(tenant_id,worker_id,practitioner_ref,facility_ref,cadre_code,invited_by) values (?,?,'pr:b',?,'NURSE','fixture')", c.tenant(), UUID.randomUUID(), f.toString());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.approve(c.as(c.reviewer()), b.batchId()));
        assertEquals(1, denials(c.tenant(), "IMPORT_REVALIDATION_FAILED"));
        assertEquals(0, adminCount("select count(*) from hw_worker where tenant_id=? and practitioner_ref='pr:a'", c.tenant()));
        // A reviewer without the module's own write role fails at commit: atomic rollback and a recorded failure.
        Ctx d = ctx("facility_admin", "workforce_registry");
        UUID g = facility(d.tenant());
        String bare = subject("rev"); grant(d.tenant(), bare, "import_reviewer", "data_import");
        BatchView e = upload(d, d.officer(), ImportDatasets.HEALTH_WORKERS, hwCsv("pr:x," + g + ",NURSE"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.approve(d.as(bare), e.batchId()));
        BatchView failed = svc.detail(d.as(d.officer()), e.batchId()).batch();
        assertEquals("COMMIT_FAILED", failed.state()); assertEquals("ROW_1:NO_ACTIVE_GRANT", failed.reasonCode());
        assertEquals(0, adminCount("select count(*) from hw_worker where tenant_id=?", d.tenant()));
    }

    @Test void populationFileBecomesOneProposedVersion() {
        Ctx c = ctx("population_steward", "population_denominators");
        publishGeography(c.tenant());
        String h = "reference_year,kind,source,method,projection_method,confidence_level,area_code,age_band,sex,population,ci_lower,ci_upper\n";
        String ok = h + "2024,ESTIMATE,census:syn,method:syn,,95,SYN-D1,0-4,female,600,580,620\n2024,ESTIMATE,census:syn,method:syn,,95,SYN-D1,0-4,male,610,590,630\n";
        BatchView b = upload(c, c.officer(), ImportDatasets.POPULATION, ok);
        assertEquals("VALIDATED", b.state());
        assertEquals("COMMITTED", svc.approve(c.as(c.reviewer()), b.batchId()).state());
        assertEquals(1, adminCount("select count(*) from pop_version where tenant_id=? and version_id=?", c.tenant(), b.batchId()));
        assertEquals(2, adminCount("select count(*) from pop_line where tenant_id=?", c.tenant()));
        assertEquals(0, adminCount("select count(*) from pop_event where tenant_id=?", c.tenant()), "still a proposal: decided in the population module");
        BatchView bad = upload(c, c.officer(), ImportDatasets.POPULATION, h + "2024,ESTIMATE,census:syn,method:syn,,95,SYN-XX,0-4,female,600,580,620\n2023,ESTIMATE,census:syn,method:syn,,95,SYN-D1,0-4,male,0,0,0\n");
        var p = svc.detail(c.as(c.officer()), bad.batchId()).problems();
        assertEquals(List.of("area_code:GEOGRAPHY_NOT_EFFECTIVE"), p.get(0).problems());
        assertTrue(p.get(1).problems().contains("INCONSISTENT_VERSION_FIELDS"));
        // A facility-scoped officer cannot import area-based data.
        String local = subject("imp");
        grant(c.tenant(), local, "import_officer", "data_import", "facility:" + UUID.randomUUID()); grant(c.tenant(), local, "population_steward", "population_denominators");
        BatchView scoped = upload(c, local, ImportDatasets.POPULATION, ok.replace("600", "601"));
        assertEquals("INVALID", scoped.state());
        assertTrue(svc.detail(c.as(local), scoped.batchId()).problems().stream().allMatch(r -> r.problems().equals(List.of("OUT_OF_SCOPE"))));
    }

    @Test void commoditySnapshotsCommitInSourceOrder() {
        Ctx c = ctx("logistics_officer", "commodity_monitoring");
        UUID f = facility(c.tenant());
        String h = "product_code,lot_ref,facility_ref,quantity,unit,observed_at,source_version,expiry_date,avg_daily_use\n";
        BatchView b = upload(c, c.officer(), ImportDatasets.COMMODITY_STOCK, h + "SYN-ACT," + "LOT-1," + f + ",12,BOX100,2026-01-31T08:00:00Z,1,2027-06-30,2\nSYN-ACT,LOT-1," + f + ",10,BOX100,2026-02-28T08:00:00Z,2,,\n");
        assertEquals("VALIDATED", b.state());
        assertEquals("COMMITTED", svc.approve(c.as(c.reviewer()), b.batchId()).state());
        assertEquals(2, adminCount("select count(*) from cm_snapshot where tenant_id=? and location_ref=?", c.tenant(), "facility:" + f));
        BatchView stale = upload(c, c.officer(), ImportDatasets.COMMODITY_STOCK, h + "SYN-ACT,LOT-1," + f + ",9,BOX100,2026-03-01T08:00:00Z,2,,\nSYN-ACT,LOT-2," + f + ",-1,BOX100,2026-03-01T08:00:00Z,1,,\n");
        var p = svc.detail(c.as(c.officer()), stale.batchId()).problems();
        assertEquals(List.of("source_version:STALE_SOURCE_VERSION"), p.get(0).problems());
        assertEquals(List.of("quantity:NEGATIVE"), p.get(1).problems());
    }

    @Test void templatesGuidesAndPagedBatchList() {
        Ctx c = ctx("facility_admin", "workforce_registry");
        for (var d : svc.catalogue(c.as(c.officer()))) {
            String t = svc.template(c.as(c.officer()), d.code());
            assertTrue(t.startsWith(ImportCsv.BOM)); assertEquals(2, t.split("\r\n").length);
            String g = svc.guide(c.as(c.reviewer()), d.code());
            assertEquals(d.columns().size() + 1, g.split("\r\n").length);
        }
        assertThrows(FoundationExceptions.Denied.class, () -> svc.catalogue(c.as(subject("nobody"))));
        UUID f = facility(c.tenant());
        BatchView first = upload(c, c.officer(), ImportDatasets.HEALTH_WORKERS, hwCsv("pr:first," + f + ",NURSE"));
        for (int i = 0; i < 105; i++) upload(c, c.officer(), ImportDatasets.HEALTH_WORKERS, hwCsv("pr:bad-" + i + ",x,NURSE"));
        Page page = svc.batches(c.as(c.reviewer()), "VALIDATED", null, null);
        assertEquals(List.of(first.batchId()), page.items().stream().map(BatchView::batchId).toList(), "state filter applies before the page limit");
        Page all = svc.batches(c.as(c.reviewer()), null, null, null);
        assertEquals(100, all.items().size()); assertNotNull(all.nextCursor());
        Page rest = svc.batches(c.as(c.reviewer()), null, null, all.nextCursor());
        assertEquals(6, rest.items().size()); assertEquals(first.batchId(), rest.items().getLast().batchId());
    }
    @Test void aFacilityScopedReviewerCannotRejectAnotherFacilitysBatch() {
        Ctx c = ctx("facility_admin", "workforce_registry");
        UUID a = facility(c.tenant()), b = facility(c.tenant());
        String revA = subject("rev");
        grant(c.tenant(), revA, "import_reviewer", "data_import", "facility:" + a);
        BatchView forB = upload(c, c.officer(), ImportDatasets.HEALTH_WORKERS, hwCsv("pr:b1," + b + ",NURSE"));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.reject(c.as(revA), forB.batchId(), "wrong_facility"));
        assertEquals("VALIDATED", svc.detail(c.as(c.officer()), forB.batchId()).batch().state(), "nothing recorded");
        BatchView malformed = upload(c, c.officer(), ImportDatasets.HEALTH_WORKERS, hwCsv("pr:a9," + a));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.reject(c.as(revA), malformed.batchId(), "wrong_facility"), "malformed rows need tenant scope");
        BatchView forA = upload(c, c.officer(), ImportDatasets.HEALTH_WORKERS, hwCsv("pr:a1," + a + ",NURSE"));
        assertEquals("REJECTED", svc.reject(c.as(revA), forA.batchId(), "wrong_facility").state());
    }

    @Test void malformedRowsKeepTheirCellsAndHugeYearsAreRowErrors() {
        Ctx c = ctx("population_steward", "population_denominators");
        publishGeography(c.tenant());
        String h = "reference_year,kind,source,method,projection_method,confidence_level,area_code,age_band,sex,population,ci_lower,ci_upper\n";
        BatchView b = upload(c, c.officer(), ImportDatasets.POPULATION, h + "9999999999,ESTIMATE,census:syn,method:syn,,95,SYN-D1,0-4,female,600,580,620\n2024,ESTIMATE,short-row-syn\n");
        assertEquals("INVALID", b.state());
        var p = svc.detail(c.as(c.officer()), b.batchId()).problems();
        assertEquals(List.of("reference_year:OUT_OF_RANGE"), p.get(0).problems());
        assertEquals(List.of("WRONG_CELL_COUNT"), p.get(1).problems());
        String report = svc.errorReport(c.as(c.officer()), b.batchId());
        assertTrue(report.contains("3,WRONG_CELL_COUNT,2024,ESTIMATE,short-row-syn"), report);
    }
}

package com.opeshealth.medisentria.foundation;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.facility.FacilityService;
import com.opeshealth.medisentria.foundation.facility.FacilityService.SubmitCommand;
import com.opeshealth.medisentria.foundation.geography.GeographyService;
import com.opeshealth.medisentria.foundation.geography.GeographyService.ImportCommand;
import com.opeshealth.medisentria.foundation.geography.GeographyService.UnitInput;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * CORE-03-T01 .. T03 and the product part of G20-T01 (component proofs; scenarios remain PARTIAL/BLOCKED).
 * The facility registry is the SYNTHETIC MOCK; no verified partner (OHN) registry exists yet.
 */
class FacilityServiceIntegrationTest extends FoundationTestBase {
    @Autowired FacilityService facilities;
    @Autowired GeographyService geography;

    private record Ctx(UUID tenant, String registrar, String steward, String reviewer) {}

    private Ctx ctx() {
        UUID tenant = UUID.randomUUID(); String registrar = subject("reg"), steward = subject("stw"), reviewer = subject("rev");
        grant(tenant, registrar, "facility_registrar", "registry_management");
        grant(tenant, steward, "registry_steward", "registry_management");
        grant(tenant, reviewer, "government_reviewer", "registry_management");
        UUID version = UUID.randomUUID();
        geography.importVersion(principal(tenant, steward), new ImportCommand(version, "CM", "authority:syn", LocalDate.of(2024, 1, 1), List.of(
            new UnitInput("REGION", "SYN-R1", "R", null, LocalDate.of(2020, 1, 1), null), new UnitInput("DISTRICT", "SYN-D1", "D", "SYN-R1", LocalDate.of(2020, 1, 1), null))));
        geography.publish(principal(tenant, reviewer), version, "approval:geo");
        return new Ctx(tenant, registrar, steward, reviewer);
    }
    private SubmitCommand submit(UUID ref, int rev, String code, LocalDate licence) {
        return new SubmitCommand(ref, rev, code, "licence:syn-1", licence, "SYN-D1", "rep:syn-1");
    }
    private static LocalDate future() { return LocalDate.now().plusDays(200); }

    @Test void submitApproveActivateAndReport() { // CORE-03-T01
        Ctx c = ctx(); UUID ref = UUID.randomUUID();
        var submitted = facilities.submit(principal(c.tenant(), c.registrar()), submit(ref, 1, "SYN-F001", future()));
        assertEquals("SUBMITTED", submitted.state()); assertEquals("SYNTHETIC_MOCK", submitted.registryBasis()); assertFalse(submitted.eligibleForOfficialReports());
        var approved = facilities.approve(principal(c.tenant(), c.steward()), ref);
        assertEquals("APPROVED", approved.state()); assertFalse(approved.eligibleForOfficialReports(), "approved is not yet active");
        var active = facilities.activate(principal(c.tenant(), c.steward()), ref);
        assertTrue(active.eligibleForOfficialReports());
        var report = facilities.report(principal(c.tenant(), c.reviewer()));
        assertEquals(1, report.verified().size()); assertTrue(report.licenceExpiringWithin60Days().isEmpty());
        assertEquals(report, facilities.report(principal(c.tenant(), c.reviewer()), new com.opeshealth.medisentria.foundation.ListFilter(java.time.LocalDate.now().minusDays(1).toString(), java.time.LocalDate.now().plusDays(1).toString(), null, null)), "activated in the period");
        assertTrue(facilities.report(principal(c.tenant(), c.reviewer()), new com.opeshealth.medisentria.foundation.ListFilter("2020-01-01", "2020-12-31", null, null)).verified().isEmpty());
        assertEquals(active, facilities.get(principal(c.tenant(), c.registrar()), ref));
    }

    @Test void inventedIdentifiersExpiredLicencesAndUnverifiedFacilitiesAreRefused() { // CORE-03-T02 and G20-T01 (product part)
        Ctx c = ctx(); Principal registrar = principal(c.tenant(), c.registrar());
        assertThrows(FoundationExceptions.Rejected.class, () -> facilities.submit(registrar, submit(UUID.randomUUID(), 1, "INVENTED-1", future())));
        assertEquals(1, denials(c.tenant(), "UNKNOWN_OFFICIAL_CODE"));
        assertThrows(FoundationExceptions.Rejected.class, () -> facilities.submit(registrar, submit(UUID.randomUUID(), 1, "SYN-F002", LocalDate.now().minusDays(1))));
        assertEquals(1, denials(c.tenant(), "LICENCE_EXPIRED"));
        assertThrows(FoundationExceptions.Rejected.class, () -> facilities.submit(registrar, new SubmitCommand(UUID.randomUUID(), 1, "SYN-F003", "licence:1", future(), "SYN-NOPE", "rep:1")));
        assertEquals(1, denials(c.tenant(), "GEOGRAPHY_NOT_EFFECTIVE"));
        UUID ref = UUID.randomUUID();
        facilities.submit(registrar, submit(ref, 1, "SYN-F004", future()));
        // Submitter cannot approve; an unapproved facility cannot be activated; nothing official is eligible.
        assertThrows(FoundationExceptions.Denied.class, () -> facilities.approve(registrar, ref), "registrar role cannot approve");
        assertThrows(FoundationExceptions.Rejected.class, () -> facilities.activate(principal(c.tenant(), c.steward()), ref));
        assertFalse(facilities.get(principal(c.tenant(), c.steward()), ref).eligibleForOfficialReports());
        // A steward who also submitted cannot approve their own submission.
        String dual = subject("dual"); grant(c.tenant(), dual, "facility_registrar", "registry_management"); grant(c.tenant(), dual, "registry_steward", "registry_management");
        UUID own = UUID.randomUUID();
        facilities.submit(principal(c.tenant(), dual), submit(own, 1, "SYN-F005", future()));
        assertThrows(FoundationExceptions.Rejected.class, () -> facilities.approve(principal(c.tenant(), dual), own));
        assertEquals(1, denials(c.tenant(), "SELF_APPROVAL"));
        // Licence that lapses after activation removes eligibility.
        UUID lapsing = UUID.randomUUID();
        facilities.submit(registrar, submit(lapsing, 1, "SYN-F006", LocalDate.now().plusDays(1)));
        facilities.approve(principal(c.tenant(), c.steward()), lapsing); facilities.activate(principal(c.tenant(), c.steward()), lapsing);
        try { // privileged fixture: simulate the passage of time by backdating the stored licence expiry
            adminSql("alter table facility_submission disable trigger immutable_facility_submission");
            adminSql("update facility_submission set licence_expiry=current_date-1 where tenant_id=? and facility_ref=?", c.tenant(), lapsing);
        } finally { adminSql("alter table facility_submission enable trigger immutable_facility_submission"); }
        assertFalse(facilities.get(principal(c.tenant(), c.steward()), lapsing).eligibleForOfficialReports());
    }

    @Test void duplicatesMustBeResolvedAndCorrectionsAreRevisions() { // CORE-03-T01 / T02
        Ctx c = ctx(); Principal registrar = principal(c.tenant(), c.registrar());
        UUID first = UUID.randomUUID(), dup = UUID.randomUUID();
        facilities.submit(registrar, submit(first, 1, "SYN-F100", future()));
        var flagged = facilities.submit(registrar, submit(dup, 1, "SYN-F100", future()));
        assertEquals("DUPLICATE_FLAGGED", flagged.state());
        assertThrows(FoundationExceptions.Rejected.class, () -> facilities.approve(principal(c.tenant(), c.steward()), dup));
        assertEquals(1, denials(c.tenant(), "UNRESOLVED_DUPLICATE"));
        assertEquals("REJECTED", facilities.resolveDuplicate(principal(c.tenant(), c.steward()), dup).state());
        // Correction: a new revision of the first facility.
        var corrected = facilities.submit(registrar, new SubmitCommand(first, 2, "SYN-F100", "licence:syn-2", future().plusDays(30), "SYN-D1", "rep:syn-2"));
        assertEquals(2, corrected.revision());
        assertThrows(FoundationExceptions.Conflict.class, () -> facilities.submit(registrar, submit(first, 4, "SYN-F100", future())), "revision gaps are refused");
        assertEquals(corrected, facilities.submit(registrar, new SubmitCommand(first, 2, "SYN-F100", "licence:syn-2", future().plusDays(30), "SYN-D1", "rep:syn-2")), "replay is idempotent");
        assertThrows(FoundationExceptions.Conflict.class, () -> facilities.submit(registrar, new SubmitCommand(first, 2, "SYN-F100", "licence:other", future(), "SYN-D1", "rep:syn-2")));
    }

    @Test void facilitiesAreTenantScopedAndImmutable() { // CORE-03-T03
        Ctx a = ctx(); Ctx b = ctx(); UUID ref = UUID.randomUUID();
        facilities.submit(principal(a.tenant(), a.registrar()), submit(ref, 1, "SYN-F200", future()));
        assertThrows(FoundationExceptions.Missing.class, () -> facilities.get(principal(b.tenant(), b.steward()), ref));
        assertThrows(FoundationExceptions.Missing.class, () -> facilities.approve(principal(b.tenant(), b.steward()), ref));
        assertTrue(facilities.report(principal(b.tenant(), b.steward())).verified().isEmpty());
        assertThrows(org.springframework.dao.DataAccessException.class, () -> db.update("update facility_submission set official_code='X' where tenant_id=?", a.tenant()));
        assertThrows(FoundationExceptions.Denied.class, () -> facilities.get(principal(a.tenant(), subject("nobody")), ref));
    }

    @Test void suspendThenCorrectThenReapproveAndReactivate() { // CORE-03-T01 / T02: suspension and correction workflow
        Ctx c = ctx(); Principal registrar = principal(c.tenant(), c.registrar()), steward = principal(c.tenant(), c.steward());
        UUID ref = UUID.randomUUID();
        facilities.submit(registrar, submit(ref, 1, "SYN-F300", future())); facilities.approve(steward, ref); facilities.activate(steward, ref);
        assertThrows(FoundationExceptions.Rejected.class, () -> facilities.submit(registrar, submit(ref, 2, "SYN-F300", future())), "activated facility must be suspended before correction");
        assertThrows(IllegalArgumentException.class, () -> facilities.suspend(steward, ref, "bad reason"));
        assertThrows(FoundationExceptions.Denied.class, () -> facilities.suspend(registrar, ref, "LICENCE_UNDER_REVIEW"), "registrar cannot suspend");
        var suspended = facilities.suspend(steward, ref, "LICENCE_UNDER_REVIEW");
        assertEquals("SUSPENDED", suspended.state()); assertFalse(suspended.eligibleForOfficialReports());
        assertEquals(suspended, facilities.suspend(steward, ref, "LICENCE_UNDER_REVIEW"), "replay is idempotent");
        assertTrue(facilities.report(steward).verified().isEmpty(), "suspended facility leaves the verified register");
        var corrected = facilities.submit(registrar, new SubmitCommand(ref, 2, "SYN-F300", "licence:syn-renewed", future().plusDays(100), "SYN-D1", "rep:syn-1"));
        assertEquals("SUBMITTED", corrected.state()); assertEquals(2, corrected.revision());
        facilities.approve(steward, ref);
        assertTrue(facilities.activate(steward, ref).eligibleForOfficialReports());
        // Only activated facilities can be suspended.
        UUID pending = UUID.randomUUID(); facilities.submit(registrar, submit(pending, 1, "SYN-F301", future()));
        assertThrows(FoundationExceptions.Rejected.class, () -> facilities.suspend(steward, pending, "LICENCE_UNDER_REVIEW"));
        assertEquals(1, denials(c.tenant(), "FACILITY_NOT_ACTIVATED"));
    }

    @Test void registerListsAndFiltersAndExportIsAuditedAndTenantScoped() { // CORE-03-T01 / T03: register and governed export
        Ctx c = ctx(); Ctx other = ctx(); Principal registrar = principal(c.tenant(), c.registrar()), steward = principal(c.tenant(), c.steward());
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        facilities.submit(registrar, submit(a, 1, "SYN-F400", future())); facilities.approve(steward, a); facilities.activate(steward, a);
        facilities.submit(registrar, submit(b, 1, "SYN-F401", future()));
        assertEquals(2, facilities.register(principal(c.tenant(), c.reviewer()), null, null).size());
        assertEquals(List.of(b), facilities.register(steward, "SUBMITTED", null).stream().map(FacilityService.FacilityView::facilityRef).toList());
        assertEquals(2, facilities.register(steward, null, "SYN-D1").size());
        assertTrue(facilities.register(steward, null, "SYN-R1").isEmpty());
        assertThrows(IllegalArgumentException.class, () -> facilities.register(steward, "NOPE", null));
        String csv = facilities.exportCsv(principal(c.tenant(), c.reviewer()));
        String[] lines = csv.split("\n");
        assertEquals(3, lines.length);
        assertTrue(lines[0].startsWith("facility_ref,revision,official_code,state"));
        assertTrue(csv.contains("SYN-F400") && csv.contains(",ACTIVATED,") && csv.contains(",true"));
        assertFalse(csv.contains("rep:syn-1") || csv.contains(c.registrar()), "no representative or submitter identities in the export");
        assertEquals(1, adminCount("select count(*) from audit_event where tenant_id=? and action='FACILITY_EXPORT'", c.tenant()));
        assertEquals(1, facilities.exportCsv(principal(other.tenant(), other.reviewer())).split("\n").length, "other tenant exports only a header");
        assertThrows(FoundationExceptions.Denied.class, () -> facilities.exportCsv(principal(c.tenant(), subject("nobody"))));
        assertEquals("'=SUM(A1)", FacilityService.csv("=SUM(A1)"));
    }

    @Test void filtersApplyBeforePagingAndExportIsNotTruncatedBeyondOneThousand() { // CORE-03-T01: review findings on PR #57
        Ctx c = ctx(); Principal steward = principal(c.tenant(), c.steward());
        // privileged fixture: 1,200 synthetic activated facilities sorting before the one suspended facility
        adminSql("insert into facility_submission(tenant_id,facility_ref,revision,official_code,authority_ref,registry_basis,licence_ref,licence_expiry,geography_code,representative_ref,submitted_by)"
            + " select ?, gen_random_uuid(), 1, 'SYN-A' || lpad(g::text,5,'0'), 'authority:syn', 'SYNTHETIC_MOCK', 'licence:syn', current_date+200, 'SYN-D1', 'rep:syn', 'fixture' from generate_series(1,1200) g", c.tenant());
        adminSql("insert into facility_event(tenant_id,facility_ref,revision,state,actor) select tenant_id,facility_ref,1,'ACTIVATED','fixture' from facility_submission where tenant_id=?", c.tenant());
        UUID late = UUID.randomUUID();
        facilities.submit(principal(c.tenant(), c.registrar()), submit(late, 1, "SYN-Z999", future()));
        facilities.approve(steward, late); facilities.activate(steward, late); facilities.suspend(steward, late, "LICENCE_UNDER_REVIEW");
        assertEquals(List.of(late), facilities.register(steward, "SUSPENDED", null, 0, 100).stream().map(FacilityService.FacilityView::facilityRef).toList(), "match beyond the first 1,000 is found");
        assertEquals(500, facilities.register(steward, "ACTIVATED", "SYN-D1", 0, 500).size());
        assertEquals(200, facilities.register(steward, "ACTIVATED", "SYN-D1", 2, 500).size());
        assertEquals("SYN-A00501", facilities.register(steward, null, null, 1, 500).getFirst().officialCode());
        assertThrows(IllegalArgumentException.class, () -> facilities.register(steward, null, null, 0, 501));
        assertThrows(IllegalArgumentException.class, () -> facilities.register(steward, null, null, -1, 10));
        String csv = facilities.exportCsv(steward);
        assertEquals(1202, csv.split("\n").length, "header plus every facility, no silent truncation");
        assertTrue(csv.contains("SYN-Z999"));
        // Report predicates run before the cap: an expiring facility sorting after 1,200 others is still reported.
        UUID expiring = UUID.randomUUID();
        facilities.submit(principal(c.tenant(), c.registrar()), submit(expiring, 1, "SYN-Z998", LocalDate.now().plusDays(10)));
        facilities.approve(steward, expiring); facilities.activate(steward, expiring);
        var report = facilities.report(steward);
        assertEquals(List.of(expiring), report.licenceExpiringWithin60Days().stream().map(FacilityService.FacilityView::facilityRef).toList());
        assertTrue(report.verified().stream().noneMatch(f -> f.facilityRef().equals(late)), "suspended facility is not verified");
        assertEquals(1, adminCount("select count(*) from audit_event where tenant_id=? and action='FACILITY_EXPORT' and reason_code='EXPORTED_1201'", c.tenant()));
    }
}

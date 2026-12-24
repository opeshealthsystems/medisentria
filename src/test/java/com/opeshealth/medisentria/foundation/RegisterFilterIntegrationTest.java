package com.opeshealth.medisentria.foundation;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.access.AccessService;
import com.opeshealth.medisentria.foundation.access.ViewScopeService;
import com.opeshealth.medisentria.foundation.facility.FacilityService;
import com.opeshealth.medisentria.foundation.geography.GeographyService;
import com.opeshealth.medisentria.foundation.identity.IdentityService;
import com.opeshealth.medisentria.foundation.terminology.TerminologyService;
import com.opeshealth.medisentria.programmes.ImmunisationService;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Period, status and text filters of the registers run on the server and only narrow what the caller may already read. Synthetic data only. */
class RegisterFilterIntegrationTest extends FoundationTestBase {
    @Autowired GeographyService geography;
    @Autowired FacilityService facilities;
    @Autowired IdentityService identity;
    @Autowired AccessService access;
    @Autowired TerminologyService terminology;
    @Autowired ImmunisationService immunisation;
    @Autowired ViewScopeService scopes;

    private static final String TODAY = LocalDate.now().toString(), YESTERDAY = LocalDate.now().minusDays(1).toString();
    private static ListFilter search(String text) { return new ListFilter(null, null, null, text); }
    private static ListFilter status(String s) { return new ListFilter(null, null, s, null); }
    private static final ListFilter TODAY_ONLY = new ListFilter(TODAY, TODAY, null, null), UNTIL_YESTERDAY = new ListFilter(null, YESTERDAY, null, null);

    private UUID facility(UUID t, String code, String area, String state) {
        UUID f = UUID.randomUUID();
        adminSql("insert into facility_submission(tenant_id,facility_ref,revision,official_code,authority_ref,registry_basis,licence_ref,licence_expiry,geography_code,representative_ref,submitted_by) values (?,?,1,?,'authority:syn','SYNTHETIC','lic:syn',current_date+365,?,'rep:syn','fixture')", t, f, code, area);
        adminSql("insert into facility_event(tenant_id,facility_ref,revision,state,actor) values (?,?,1,?,'fixture')", t, f, state);
        return f;
    }

    @Test void areaVersionsArePagedAndFiltered() {
        UUID t = UUID.randomUUID(), other = UUID.randomUUID(); String steward = subject("steward"), foreign = subject("foreign");
        grant(t, steward, "registry_steward", "registry_management"); grant(other, foreign, "registry_steward", "registry_management");
        for (int i = 1; i <= 3; i++) {
            LocalDate from = LocalDate.of(2020 + i, 1, 1);
            geography.importVersion(principal(t, steward), new GeographyService.ImportCommand(UUID.randomUUID(), "CM", "authority:v" + i, from, List.of(new GeographyService.UnitInput("REGION", "CE", "Centre", null, from, null))));
        }
        var first = geography.versionsPage(principal(t, steward), ListFilter.NONE, null, 2);
        assertEquals(2, first.items().size()); assertNotNull(first.nextCursor());
        assertEquals("authority:v1", geography.versionsPage(principal(t, steward), ListFilter.NONE, first.nextCursor(), 2).items().getFirst().authorityRef());
        assertEquals(1, geography.versionsPage(principal(t, steward), search("V2"), null, null).items().size());
        assertEquals("authority:v2", geography.versionsPage(principal(t, steward), new ListFilter("2022-01-01", "2022-12-31", "DRAFT", null), null, null).items().getFirst().authorityRef(), "the period is the day the version takes effect");
        assertTrue(geography.versionsPage(principal(t, steward), status("PUBLISHED"), null, null).items().isEmpty());
        assertThrows(IllegalArgumentException.class, () -> geography.versionsPage(principal(t, steward), status("ANYTHING"), null, null));
        assertTrue(geography.versionsPage(principal(other, foreign), ListFilter.NONE, null, null).items().isEmpty());
        assertThrows(FoundationExceptions.Denied.class, () -> geography.versionsPage(principal(t, subject("nobody")), ListFilter.NONE, null, null));
    }

    @Test void facilitiesAccountsAndGrantsAreFiltered() {
        UUID t = UUID.randomUUID(); String admin = subject("admin"), steward = subject("steward");
        grant(t, admin, "security_admin", "foundation_administration"); grant(t, steward, "registry_steward", "registry_management");
        facility(t, "SYN-ALPHA", "CE-01", "ACTIVATED"); facility(t, "SYN-BETA", "LT-02", "SUSPENDED");
        var reader = principal(t, steward);
        assertEquals("SYN-ALPHA", facilities.register(reader, null, null, search("alpha"), 0, 100).getFirst().officialCode());
        assertEquals("SYN-BETA", facilities.register(reader, null, null, search("lt-02"), 0, 100).getFirst().officialCode());
        assertEquals(1, facilities.register(reader, null, null, status("SUSPENDED"), 0, 100).size());
        assertEquals(2, facilities.register(reader, null, null, TODAY_ONLY, 0, 100).size());
        assertTrue(facilities.register(reader, null, null, UNTIL_YESTERDAY, 0, 100).isEmpty());
        assertThrows(IllegalArgumentException.class, () -> facilities.register(reader, null, null, status("ANYTHING"), 0, 100));

        identity.invite(principal(t, admin), "person-one", "invite:1"); identity.setSuspended(principal(t, admin), "person-two", true);
        assertEquals("person-two", identity.accounts(principal(t, admin), status("SUSPENDED"), null, 50).items().getFirst().subject());
        assertEquals(1, identity.accounts(principal(t, admin), search("ONE"), null, 50).items().size());
        assertEquals(2, identity.accounts(principal(t, admin), TODAY_ONLY, null, 50).items().size());
        assertTrue(identity.accounts(principal(t, admin), UNTIL_YESTERDAY, null, 50).items().isEmpty());

        assertEquals(1, access.listPage(principal(t, admin), null, null, search("stew"), null, null).items().size());
        assertEquals("security_admin", access.listPage(principal(t, admin), null, "security_admin", status("APPROVED"), null, null).items().getFirst().role());
        assertTrue(access.listPage(principal(t, admin), null, null, status("REVOKED"), null, null).items().isEmpty());
        assertTrue(access.listPage(principal(t, admin), null, null, UNTIL_YESTERDAY, null, null).items().isEmpty());
        var page = access.listPage(principal(t, admin), null, null, TODAY_ONLY, null, 1);
        assertEquals(1, access.listPage(principal(t, admin), null, null, TODAY_ONLY, page.nextCursor(), 1).items().size(), "a filtered list goes on to its next page");
    }

    @Test void releasesAndRegisteredPeopleAreFiltered() {
        UUID t = UUID.randomUUID(), other = UUID.randomUUID(); String steward = subject("steward"), epi = subject("epi"), foreign = subject("foreign");
        grant(t, steward, "terminology_steward", "terminology_management"); grant(t, epi, "epi_officer", "immunisation_programme"); grant(other, foreign, "epi_officer", "immunisation_programme");
        for (String v : new String[] { "2.77", "2.78" }) terminology.importRelease(principal(t, steward), new TerminologyService.ImportCommand(UUID.randomUUID(), "http://loinc.org", v, "STANDARD", "synthetic licence", List.of(new TerminologyService.Concept("1-8", "Synthetic", "en")), List.of()));
        assertEquals("2.78", terminology.releasesPage(principal(t, steward), null, search("2.78"), null, null).items().getFirst().version());
        assertEquals(2, terminology.releasesPage(principal(t, steward), null, TODAY_ONLY, null, null).items().size());
        assertTrue(terminology.releasesPage(principal(t, steward), null, UNTIL_YESTERDAY, null, null).items().isEmpty());

        for (String[] n : new String[][] { { "Synthone", "Alpha" }, { "Quartzik", "Beta" } })
            immunisation.registerPerson(principal(t, epi), new ImmunisationService.PersonCommand(UUID.randomUUID(), n[0], n[1], LocalDate.of(2026, 1, n[0].length()), "female", null), null);
        assertEquals("Quartzik", immunisation.searchPeople(principal(t, epi), search("beta quart"), null, null).items().getFirst().familyName(), "given then family name");
        assertEquals(1, immunisation.searchPeople(principal(t, epi), search("synthone alpha"), null, null).items().size(), "family then given name");
        assertEquals(2, immunisation.searchPeople(principal(t, epi), TODAY_ONLY, null, null).items().size());
        assertTrue(immunisation.searchPeople(principal(t, epi), UNTIL_YESTERDAY, null, null).items().isEmpty());
        assertTrue(immunisation.searchPeople(principal(t, epi), status("OVERDUE"), null, null).items().isEmpty(), "no schedule in force: nobody can be overdue");
        assertThrows(IllegalArgumentException.class, () -> immunisation.searchPeople(principal(t, epi), status("LATE"), null, null));
        assertTrue(immunisation.searchPeople(principal(other, foreign), search("beta"), null, null).items().isEmpty());
        assertThrows(FoundationExceptions.Denied.class, () -> immunisation.searchPeople(principal(t, steward), search("beta"), null, null));
    }

    @Test void theViewScopeRepeatsOnlyTheCallersOwnAccess() {
        UUID t = UUID.randomUUID(); String all = subject("all"), one = subject("one"), district = subject("district");
        UUID f = facility(t, "SYN-ALPHA", "CE-01", "ACTIVATED"); facility(t, "SYN-BETA", "CE-01", "ACTIVATED");
        grant(t, all, "surveillance_officer", "disease_surveillance"); grant(t, one, "surveillance_officer", "disease_surveillance", "facility:" + f);
        grant(t, one, "analyst", "facility_performance", "facility:" + f); grant(t, district, "district_data_officer", "area_dashboard", "area:CE-01");
        assertTrue(scopes.of(principal(t, all), "surveillance.cases.read").wholeOrganisation());
        var v = scopes.of(principal(t, one), "surveillance.cases.read");
        assertFalse(v.wholeOrganisation()); assertEquals(List.of("SYN-ALPHA"), v.facilities());
        assertEquals(List.of(), scopes.of(principal(t, one), "reports.facility-performance.read").facilities(), "a facility grant opens nothing on a page that needs the whole organisation");
        assertEquals(List.of("CE-01"), scopes.of(principal(t, district), "dashboard.district.read").areas());
        assertEquals(List.of(), scopes.of(principal(t, district), "surveillance.cases.read").areas());
        assertThrows(IllegalArgumentException.class, () -> scopes.of(principal(t, all), "anything"));
    }

    @Test void facilityNamesRepeatOnlyTheCallersOwnAccess() {
        UUID t = UUID.randomUUID(), other = UUID.randomUUID(); String all = subject("all"), one = subject("one"), none = subject("none");
        UUID f = facility(t, "SYN-ALPHA", "CE-01", "ACTIVATED"); facility(t, "SYN-BETA", "CE-01", "ACTIVATED"); facility(other, "SYN-FOREIGN", "CE-01", "ACTIVATED");
        grant(t, all, "logistics_officer", "commodity_monitoring"); grant(t, one, "logistics_officer", "commodity_monitoring", "facility:" + f); grant(t, none, "auditor", "audit_review");
        assertEquals(List.of("SYN-ALPHA", "SYN-BETA"), scopes.facilityNames(principal(t, all), "logistics.commodities.read").stream().map(ViewScopeService.FacilityName::name).toList());
        assertEquals(List.of(new ViewScopeService.FacilityName(f, "SYN-ALPHA")), scopes.facilityNames(principal(t, one), "logistics.commodities.read"));
        assertEquals(List.of(), scopes.facilityNames(principal(t, none), "logistics.commodities.read"));
        assertThrows(IllegalArgumentException.class, () -> scopes.facilityNames(principal(t, all), "anything"));
    }
}

package com.opeshealth.medisentria.reporting;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.civilregistration.CivilRegistrationService;
import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.surveillance.*;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Facility-scope sweep. Each module either honours facility scope on every read it offers (surveillance cases and notifications, civil registration notices, stock, programme records, One Health;
 * their own tests prove the rows and now also that a read outside the scope is audited) or has no facility on its records and is tenant-wide by design. For the second group a facility-scoped grant
 * of the module's own role and purpose must open nothing at all: every read is refused and audited, never answered with another facility's rows. Area grants (district and regional data
 * officers) open nothing outside the roll-up routes. Tenant-wide holders are unchanged. Synthetic data only.
 */
class FacilityScopeSweepIntegrationTest extends FoundationTestBase {
    @Autowired LaboratoryService lab;
    @Autowired ContactTracingService contacts;
    @Autowired OutbreakService outbreaks;
    @Autowired OutbreakResponseService response;
    @Autowired EpisodeService episodes;
    @Autowired MortalityService mortality;
    @Autowired SurveillanceService surveillance;
    @Autowired CivilRegistrationService civil;

    private UUID anyId() { return UUID.randomUUID(); }

    /** A facility-scoped holder is refused (and audited) on every read of a tenant-wide module; a tenant-wide holder is not. */
    private void tenantWideByDesign(String label, String role, String purpose, java.util.function.Function<Principal, java.util.List<org.junit.jupiter.api.function.Executable>> reads) {
        UUID t = UUID.randomUUID();
        UUID facility = UUID.randomUUID();
        String local = subject("loc"), area = subject("area"), wide = subject("wide");
        grant(t, local, role, purpose, "facility:" + facility);
        grant(t, area, "district_data_officer", "area_dashboard", "area:SYN-AREA-1");
        grant(t, wide, role, purpose);
        var denied = reads.apply(principal(t, local));
        long before = denials(t, "NO_ACTIVE_GRANT");
        for (var read : denied) assertThrows(FoundationExceptions.Denied.class, read, label + ": a facility-scoped grant opens nothing in a tenant-wide module");
        assertEquals(before + denied.size(), denials(t, "NO_ACTIVE_GRANT"), label + ": every refusal is audited");
        for (var read : reads.apply(principal(t, area))) assertThrows(FoundationExceptions.Denied.class, read, label + ": an area grant opens nothing outside the roll-up routes");
        // Tenant-wide holders: the list and report reads work (an unknown id is simply not found, not denied).
        for (var read : reads.apply(principal(t, wide))) {
            try { read.execute(); } catch (FoundationExceptions.Denied e) { fail(label + ": a tenant-wide holder must not be denied"); } catch (FoundationExceptions.Missing ignored) { /* unknown id */ } catch (Throwable other) { fail(label + ": " + other); }
        }
    }

    @Test void laboratoryIsTenantWide() { // MS-09: a result is keyed by specimen and has no facility
        tenantWideByDesign("laboratory", "lab_verifier", "laboratory_surveillance", p -> java.util.List.of(() -> lab.results(p), () -> lab.detail(p, anyId()), () -> lab.report(p, null)));
    }
    @Test void contactTracingIsTenantWide() { // MS-08: contacts belong to an incident, which spans facilities
        tenantWideByDesign("contact tracing", "incident_commander", "contact_tracing", p -> java.util.List.of(() -> contacts.sets(p), () -> contacts.detail(p, anyId()), () -> contacts.report(p), () -> contacts.purposes(p)));
    }
    @Test void outbreakDetectionIsTenantWide() { // MS-06/07: an alert is raised over areas and conditions, not over one facility
        tenantWideByDesign("outbreak detection", "epidemiologist", "outbreak_detection", p -> java.util.List.of(() -> outbreaks.detail(p, anyId()), () -> outbreaks.report(p)));
    }
    @Test void outbreakResponseIsTenantWide() { // MS-07
        tenantWideByDesign("outbreak response", "incident_commander", "outbreak_response", p -> java.util.List.of(() -> response.incidents(p), () -> response.detail(p, anyId()), () -> response.report(p)));
    }
    @Test void mortalityRegisterIsTenantWide() { // MS-24: records carry no facility (dashboards read an aggregate of the facility derived from the case signal)
        tenantWideByDesign("mortality", "mortality_officer", "mortality_surveillance", p -> java.util.List.of(() -> mortality.records(p, null), () -> mortality.detail(p, anyId()), () -> mortality.report(p, null, null)));
    }
    @Test void episodesAreTenantWideEvenThoughSignalsAreScoped() { // MS-04: signals and notifications are facility-scoped; episodes group signals across facilities
        tenantWideByDesign("episodes", "surveillance_officer", "disease_surveillance", p -> java.util.List.of(() -> episodes.list(p), () -> episodes.detail(p, anyId()), () -> episodes.report(p)));
    }
    @Test void civilReceiptsAreTenantWideWhileNoticesAreScoped() { // MS-25: only the registry's receipts have no facility
        tenantWideByDesign("civil receipts", "civil_liaison", "civil_registration", p -> java.util.List.of(() -> civil.quarantined(p)));
    }

    @Test void areaGrantsNeverOpenFacilityScopedModules() {
        UUID t = UUID.randomUUID();
        String d = subject("dd"), r = subject("rr");
        grant(t, d, "district_data_officer", "area_dashboard", "area:SYN-AREA-1");
        grant(t, r, "regional_data_officer", "area_dashboard", "area:SYN-AREA-2");
        long before = denials(t, "NO_ACTIVE_GRANT");
        for (String who : new String[] { d, r }) {
            Principal p = principal(t, who);
            assertThrows(FoundationExceptions.Denied.class, () -> surveillance.signals(p, null));
            assertThrows(FoundationExceptions.Denied.class, () -> surveillance.notifications(p));
            assertThrows(FoundationExceptions.Denied.class, () -> surveillance.signalDetail(p, anyId()));
            assertThrows(FoundationExceptions.Denied.class, () -> civil.notices(p, null));
            assertThrows(FoundationExceptions.Denied.class, () -> civil.detail(p, anyId()));
        }
        assertEquals(before + 10, denials(t, "NO_ACTIVE_GRANT"), "each refusal is audited");
    }

    @Test void aMissingIdOfAScopedModuleIsNotAnOutOfScopeDenial() {
        UUID t = UUID.randomUUID(), f = UUID.randomUUID();
        String local = subject("loc");
        grant(t, local, "surveillance_officer", "disease_surveillance", "facility:" + f);
        Principal p = principal(t, local);
        assertThrows(FoundationExceptions.Missing.class, () -> surveillance.signalDetail(p, anyId()));
        assertEquals(0, denials(t, "FACILITY_OUT_OF_SCOPE"), "an id that does not exist is not a scope violation");
    }
}

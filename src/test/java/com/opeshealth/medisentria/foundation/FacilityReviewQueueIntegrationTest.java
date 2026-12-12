package com.opeshealth.medisentria.foundation;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.facility.FacilityService;
import com.opeshealth.medisentria.foundation.facility.FacilityService.SubmitCommand;
import com.opeshealth.medisentria.foundation.geography.GeographyService;
import com.opeshealth.medisentria.foundation.geography.GeographyService.ImportCommand;
import com.opeshealth.medisentria.foundation.geography.GeographyService.UnitInput;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** CORE-03 gap closure: reviewer queue (pending states, cursor paged, filtered before the cap) and licence/representative references on the record. */
class FacilityReviewQueueIntegrationTest extends FoundationTestBase {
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
    private static SubmitCommand cmd(UUID ref, String code) {
        return new SubmitCommand(ref, 1, code, "licence:q-" + code, LocalDate.now(ZoneOffset.UTC).plusDays(200), "SYN-D1", "rep:q-" + code);
    }

    @Test void queueListsPendingStatesOldestFirstWithCursorAndStateFilter() { // CORE-03-T01
        Ctx c = ctx(); Principal reg = principal(c.tenant(), c.registrar()), stw = principal(c.tenant(), c.steward());
        UUID a = UUID.randomUUID(), b = UUID.randomUUID(), dup = UUID.randomUUID(), done = UUID.randomUUID();
        facilities.submit(reg, cmd(a, "SYN-Q1"));
        facilities.submit(reg, cmd(b, "SYN-Q2"));
        facilities.submit(reg, cmd(dup, "SYN-Q1"));
        facilities.submit(reg, cmd(done, "SYN-Q3"));
        facilities.approve(stw, b);
        facilities.approve(stw, done); facilities.activate(stw, done);
        // Cursor pages of one walk the whole queue without repeats; the activated facility is not pending.
        List<UUID> seen = new ArrayList<>(); String cursor = null;
        do { var page = facilities.reviewQueue(stw, null, cursor, 1); page.items().forEach(f -> seen.add(f.facilityRef())); cursor = page.nextCursor(); } while (cursor != null);
        assertEquals(List.of(a, b, dup), seen, "oldest submission first, no repeats, activated excluded");
        var dupOnly = facilities.reviewQueue(stw, "DUPLICATE_FLAGGED", null, 1);
        assertEquals(List.of(dup), dupOnly.items().stream().map(FacilityService.FacilityView::facilityRef).toList());
        assertNull(dupOnly.nextCursor(), "filter applied before the cap");
        assertEquals(List.of(b), facilities.reviewQueue(principal(c.tenant(), c.reviewer()), "APPROVED", null, 50).items().stream().map(FacilityService.FacilityView::facilityRef).toList());
        assertThrows(IllegalArgumentException.class, () -> facilities.reviewQueue(stw, "ACTIVATED", null, 50));
        assertThrows(IllegalArgumentException.class, () -> facilities.reviewQueue(stw, null, "not-a-cursor", 50));
        var record = facilities.get(stw, a);
        assertEquals("licence:q-SYN-Q1", record.licenceRef()); assertEquals("rep:q-SYN-Q1", record.representativeRef());
    }

    @Test void queueIsTenantIsolatedAndDeniedToRegistrars() { // CORE-03-T03
        Ctx c = ctx(), other = ctx();
        facilities.submit(principal(c.tenant(), c.registrar()), cmd(UUID.randomUUID(), "SYN-Q9"));
        assertEquals(0, facilities.reviewQueue(principal(other.tenant(), other.steward()), null, null, 50).items().size(), "no cross-tenant rows");
        assertThrows(FoundationExceptions.Denied.class, () -> facilities.reviewQueue(principal(c.tenant(), c.registrar()), null, null, 50));
    }
}

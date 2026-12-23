package com.opeshealth.medisentria.foundation;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.geography.GeographyService;
import com.opeshealth.medisentria.foundation.geography.GeographyService.ImportCommand;
import com.opeshealth.medisentria.foundation.geography.GeographyService.UnitInput;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** CORE-01-T01 .. T03 (component proofs; scenarios remain PARTIAL). Synthetic codes only; not the official Cameroon registry. */
class GeographyServiceIntegrationTest extends FoundationTestBase {
    @Autowired GeographyService geography;

    static final LocalDate D2024 = LocalDate.of(2024, 1, 1), D2025 = LocalDate.of(2025, 1, 1);

    static List<UnitInput> units(String districtName) {
        return List.of(new UnitInput("REGION", "SYN-R1", "Region One", null, D2020(), null),
            new UnitInput("DISTRICT", "SYN-D1", districtName, "SYN-R1", D2020(), null),
            new UnitInput("HEALTH_AREA", "SYN-H1", "Area One", "SYN-D1", D2020(), null));
    }
    static LocalDate D2020() { return LocalDate.of(2020, 1, 1); }

    private record Actors(UUID tenant, String steward, String reviewer) {}
    private Actors actors() {
        UUID tenant = UUID.randomUUID(); String steward = subject("stw"), reviewer = subject("rev");
        grant(tenant, steward, "registry_steward", "registry_management");
        grant(tenant, reviewer, "government_reviewer", "registry_management");
        return new Actors(tenant, steward, reviewer);
    }

    @Test void importCompareAndPublishWithHistoricalBoundariesRetained() { // CORE-01-T01
        Actors a = actors(); UUID v1 = UUID.randomUUID(), v2 = UUID.randomUUID();
        var imported = geography.importVersion(principal(a.tenant(), a.steward()), new ImportCommand(v1, "CM", "authority:synthetic-1", D2024, units("District One")));
        assertEquals("DRAFT", imported.status()); assertEquals(3, imported.unitCount());
        assertEquals("PUBLISHED", geography.publish(principal(a.tenant(), a.reviewer()), v1, "approval:g1").status());
        var second = geography.importVersion(principal(a.tenant(), a.steward()), new ImportCommand(v2, "CM", "authority:synthetic-2", D2025, units("District One Renamed")));
        var comparison = geography.compare(principal(a.tenant(), a.steward()), v2);
        assertEquals(v1, comparison.againstVersionId()); assertEquals(List.of("SYN-D1"), comparison.changed());
        geography.publish(principal(a.tenant(), a.reviewer()), v2, "approval:g2");
        assertEquals("District One", geography.asOf(principal(a.tenant(), a.steward()), LocalDate.of(2024, 6, 1)).stream().filter(u -> u.code().equals("SYN-D1")).findFirst().orElseThrow().name(), "previous boundaries retained");
        assertEquals("District One Renamed", geography.asOf(principal(a.tenant(), a.steward()), LocalDate.of(2025, 6, 1)).stream().filter(u -> u.code().equals("SYN-D1")).findFirst().orElseThrow().name());
        assertTrue(geography.asOf(principal(a.tenant(), a.steward()), LocalDate.of(2019, 1, 1)).isEmpty());
        assertEquals(2, geography.report(principal(a.tenant(), a.steward())).versions().size());
        assertEquals(List.of(v1), geography.report(principal(a.tenant(), a.steward()), new com.opeshealth.medisentria.foundation.ListFilter(D2024.toString(), D2024.toString(), null, null)).versions().stream().map(v -> v.versionId()).toList(), "takes effect on the day, both ends included");
        assertNotNull(second);
    }

    @Test void orphanedParentsCountrySwitchingAndOverlappingVersionsAreRejected() { // CORE-01-T02
        Actors a = actors(); Principal steward = principal(a.tenant(), a.steward());
        var orphan = List.of(new UnitInput("DISTRICT", "SYN-D9", "Orphan", "SYN-NONE", D2020(), null));
        assertThrows(FoundationExceptions.Rejected.class, () -> geography.importVersion(steward, new ImportCommand(UUID.randomUUID(), "CM", "authority:x", D2024, orphan)));
        assertEquals(1, denials(a.tenant(), "ORPHANED_PARENT"));
        var wrongLevel = List.of(new UnitInput("REGION", "SYN-R2", "R2", null, D2020(), null), new UnitInput("HEALTH_AREA", "SYN-H9", "H9", "SYN-R2", D2020(), null));
        assertThrows(FoundationExceptions.Rejected.class, () -> geography.importVersion(steward, new ImportCommand(UUID.randomUUID(), "CM", "authority:x", D2024, wrongLevel)));
        assertThrows(FoundationExceptions.Rejected.class, () -> geography.importVersion(steward, new ImportCommand(UUID.randomUUID(), "NG", "authority:x", D2024, units("D"))));
        assertEquals(1, denials(a.tenant(), "COUNTRY_NOT_PERMITTED"));
        var duplicate = List.of(new UnitInput("REGION", "SYN-R1", "A", null, D2020(), null), new UnitInput("REGION", "SYN-R1", "B", null, D2020(), null));
        assertThrows(FoundationExceptions.Rejected.class, () -> geography.importVersion(steward, new ImportCommand(UUID.randomUUID(), "CM", "authority:x", D2024, duplicate)));
        UUID v1 = UUID.randomUUID(), v2 = UUID.randomUUID();
        geography.importVersion(steward, new ImportCommand(v1, "CM", "authority:a", D2025, units("D")));
        geography.importVersion(steward, new ImportCommand(v2, "CM", "authority:b", D2025, units("D2")));
        Principal reviewer = principal(a.tenant(), a.reviewer());
        geography.publish(reviewer, v1, "approval:1");
        assertThrows(FoundationExceptions.Rejected.class, () -> geography.publish(reviewer, v2, "approval:2"));
        assertEquals(1, denials(a.tenant(), "OVERLAPPING_EFFECTIVE_VERSION"));
        assertTrue(geography.report(steward).versions().stream().anyMatch(v -> v.versionId().equals(v2) && v.status().equals("DRAFT")), "prior effective state retained");
    }

    @Test void stewardCannotPublishOwnImportAndReplayIsIdempotent() { // CORE-01-T03
        UUID tenant = UUID.randomUUID(); String both = subject("both");
        grant(tenant, both, "registry_steward", "registry_management");
        UUID v = UUID.randomUUID(); var command = new ImportCommand(v, "CM", "authority:z", D2024, units("D"));
        var first = geography.importVersion(principal(tenant, both), command);
        assertEquals(first, geography.importVersion(principal(tenant, both), command));
        assertThrows(FoundationExceptions.Conflict.class, () -> geography.importVersion(principal(tenant, both), new ImportCommand(v, "CM", "authority:z", D2024, units("Different"))));
        assertThrows(FoundationExceptions.Denied.class, () -> geography.publish(principal(tenant, both), v, "approval:x"), "no reviewer role");
        // Another tenant can neither see nor publish it.
        UUID other = UUID.randomUUID(); String reviewer = subject("rev"); grant(other, reviewer, "government_reviewer", "registry_management");
        assertThrows(FoundationExceptions.Missing.class, () -> geography.publish(principal(other, reviewer), v, "approval:x"));
        assertTrue(geography.asOf(principal(other, reviewer), LocalDate.of(2030, 1, 1)).isEmpty());
        String stranger = subject("str");
        assertThrows(FoundationExceptions.Denied.class, () -> geography.asOf(principal(tenant, stranger), LocalDate.of(2030, 1, 1)));
        assertEquals(2, denials(tenant, "NO_ACTIVE_GRANT"));
    }

    @Test void exportReflectsBoundariesInForceOnTheDateAndIsAudited() { // CORE-01-T01 / T03: governed export
        Actors a = actors(); Actors other = actors(); UUID v1 = UUID.randomUUID(), v2 = UUID.randomUUID();
        geography.importVersion(principal(a.tenant(), a.steward()), new ImportCommand(v1, "CM", "authority:synthetic-1", D2024, units("District, One")));
        geography.publish(principal(a.tenant(), a.reviewer()), v1, "approval:g1");
        geography.importVersion(principal(a.tenant(), a.steward()), new ImportCommand(v2, "CM", "authority:synthetic-2", D2025, units("District Two")));
        geography.publish(principal(a.tenant(), a.reviewer()), v2, "approval:g2");
        String old = geography.exportCsv(principal(a.tenant(), a.steward()), LocalDate.of(2024, 6, 1));
        String[] lines = old.split("\n");
        assertEquals("level,code,name,parent_code,valid_from,valid_to", lines[0]);
        assertEquals(4, lines.length);
        assertTrue(old.contains("\"District, One\""), "commas are quoted");
        assertTrue(geography.exportCsv(principal(a.tenant(), a.reviewer()), LocalDate.of(2025, 6, 1)).contains("District Two"));
        assertEquals(2, adminCount("select count(*) from audit_event where tenant_id=? and action='GEOGRAPHY_EXPORT'", a.tenant()));
        assertEquals(1, geography.exportCsv(principal(other.tenant(), other.steward()), LocalDate.of(2025, 6, 1)).split("\n").length, "other tenant sees nothing");
        assertThrows(FoundationExceptions.Denied.class, () -> geography.exportCsv(principal(a.tenant(), subject("nobody")), LocalDate.of(2025, 6, 1)));
    }

    @Test void aReviewerSeesTheAreasOfAnUnpublishedVersion() {
        Actors a = actors(), other = actors(); UUID v = UUID.randomUUID();
        geography.importVersion(principal(a.tenant(), a.steward()), new ImportCommand(v, "CM", "authority:synthetic-1", D2024, units("District One")));
        var reviewer = principal(a.tenant(), a.reviewer());
        assertEquals(List.of("SYN-D1", "SYN-H1", "SYN-R1"), geography.versionUnits(reviewer, v, null, 0).stream().map(GeographyService.UnitView::code).toList());
        var one = geography.versionUnits(reviewer, v, "district ONE", 0).getFirst();
        assertEquals("SYN-R1", one.parentCode()); assertEquals(D2020(), one.validFrom()); assertNull(one.validTo());
        assertTrue(geography.versionUnits(reviewer, v, null, 1).isEmpty()); assertTrue(geography.versionUnits(reviewer, v, "%", 0).isEmpty(), "wildcards are plain text");
        assertThrows(FoundationExceptions.Missing.class, () -> geography.versionUnits(principal(other.tenant(), other.reviewer()), v, null, 0), "another organisation's version does not exist here");
        assertThrows(FoundationExceptions.Denied.class, () -> geography.versionUnits(principal(a.tenant(), subject("none")), v, null, 0));
        assertThrows(IllegalArgumentException.class, () -> geography.versionUnits(reviewer, v, null, -1));
    }
}

package com.opeshealth.medisentria.foundation;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.geography.GeographyService;
import com.opeshealth.medisentria.foundation.terminology.CodeSystems;
import com.opeshealth.medisentria.foundation.terminology.TerminologyService;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** CORE-01 / CORE-09 gap closure: administrative-area version and code-set release detail by id, tenant-scoped and role-gated. */
class RegistryDetailIntegrationTest extends FoundationTestBase {
    @Autowired GeographyService geography;
    @Autowired TerminologyService terminology;

    @Test void geographyVersionByIdIsScopedAndGated() { // CORE-01-T01, CORE-01-T03
        UUID tenant = UUID.randomUUID(), other = UUID.randomUUID();
        String steward = subject("stw"), reviewer = subject("rev"), otherSteward = subject("stw"), outsider = subject("out");
        grant(tenant, steward, "registry_steward", "registry_management"); grant(tenant, reviewer, "government_reviewer", "registry_management");
        grant(other, otherSteward, "registry_steward", "registry_management"); grant(tenant, outsider, "data_clerk", "audit_review");
        UUID v = UUID.randomUUID();
        geography.importVersion(principal(tenant, steward), new GeographyService.ImportCommand(v, "CM", "authority:synthetic-d", GeographyServiceIntegrationTest.D2024, GeographyServiceIntegrationTest.units("District One")));
        var draft = geography.versionById(principal(tenant, steward), v);
        assertEquals("DRAFT", draft.status()); assertEquals(3, draft.unitCount()); assertEquals("authority:synthetic-d", draft.authorityRef());
        geography.publish(principal(tenant, reviewer), v, "approval:d1");
        assertEquals("PUBLISHED", geography.versionById(principal(tenant, reviewer), v).status());
        assertThrows(FoundationExceptions.Missing.class, () -> geography.versionById(principal(other, otherSteward), v), "other tenant cannot see it");
        assertThrows(FoundationExceptions.Denied.class, () -> geography.versionById(principal(tenant, outsider), v));
        assertThrows(FoundationExceptions.Missing.class, () -> geography.versionById(principal(tenant, steward), UUID.randomUUID()));
    }

    @Test void terminologyReleaseByIdIsScopedAndGated() { // CORE-09-T01, CORE-09-T03
        UUID tenant = UUID.randomUUID(), other = UUID.randomUUID();
        String steward = subject("tst"), reviewer = subject("clr"), otherSteward = subject("tst"), outsider = subject("out");
        grant(tenant, steward, "terminology_steward", "terminology_management"); grant(tenant, reviewer, "clinical_reviewer", "terminology_management");
        grant(other, otherSteward, "terminology_steward", "terminology_management"); grant(tenant, outsider, "data_clerk", "audit_review");
        UUID r = UUID.randomUUID();
        terminology.importRelease(principal(tenant, steward), new TerminologyService.ImportCommand(r, CodeSystems.ICD10_WHO, "2019", "WHO_ICD10", "synthetic-licence:test",
            List.of(new TerminologyService.Concept("B50.9", "Malaria", "en")), List.of()));
        assertEquals("IMPORTED", terminology.releaseById(principal(tenant, steward), r).status());
        terminology.publish(principal(tenant, reviewer), r, "approval:r1");
        var active = terminology.releaseById(principal(tenant, steward), r);
        assertEquals("ACTIVE", active.status()); assertEquals("2019", active.version());
        assertThrows(FoundationExceptions.Missing.class, () -> terminology.releaseById(principal(other, otherSteward), r), "other tenant cannot see it");
        assertThrows(FoundationExceptions.Denied.class, () -> terminology.releaseById(principal(tenant, outsider), r));
    }
}

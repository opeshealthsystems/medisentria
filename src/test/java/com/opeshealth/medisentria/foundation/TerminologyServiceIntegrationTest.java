package com.opeshealth.medisentria.foundation;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.terminology.CodeSystems;
import com.opeshealth.medisentria.foundation.terminology.TerminologyService;
import com.opeshealth.medisentria.foundation.terminology.TerminologyService.Concept;
import com.opeshealth.medisentria.foundation.terminology.TerminologyService.ImportCommand;
import com.opeshealth.medisentria.foundation.terminology.TerminologyService.Mapping;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** CORE-09-T01 .. T03 and the product part of G14-T01 (component proofs; scenarios remain PARTIAL). Synthetic licence text only. */
class TerminologyServiceIntegrationTest extends FoundationTestBase {
    @Autowired TerminologyService terminology;

    private record Ctx(UUID tenant, String steward, String reviewer) {}
    private Ctx ctx() {
        UUID tenant = UUID.randomUUID(); String steward = subject("tst"), reviewer = subject("clr");
        grant(tenant, steward, "terminology_steward", "terminology_management");
        grant(tenant, reviewer, "clinical_reviewer", "terminology_management");
        return new Ctx(tenant, steward, reviewer);
    }
    private ImportCommand who(UUID id, String version, String display, List<Mapping> mappings) {
        return new ImportCommand(id, CodeSystems.ICD10_WHO, version, "WHO_ICD10", "synthetic-licence:test",
            List.of(new Concept("B50.9", display, "en"), new Concept("B50.9", "Paludisme (synthetique)", "fr"), new Concept("A00.0", "Cholera", "en")), mappings);
    }

    @Test void importValidateReviewPublishAndRollbackKeepHistory() { // CORE-09-T01 and G14-T01 (product part)
        Ctx c = ctx(); UUID r1 = UUID.randomUUID(), r2 = UUID.randomUUID();
        Principal steward = principal(c.tenant(), c.steward()), reviewer = principal(c.tenant(), c.reviewer());
        assertEquals("IMPORTED", terminology.importRelease(steward, who(r1, "2019", "Malaria", List.of())).status());
        var published = terminology.publish(reviewer, r1, "approval:t1");
        assertEquals("ACTIVE", published.status()); assertEquals("DIGEST_ONLY_NO_ASYMMETRIC_SIGNATURE", published.integrity());
        terminology.importRelease(steward, who(r2, "2020", "Malaria (revised)", List.of(new Mapping("B50.9", CodeSystems.SNOMED, "61462000", "evidence:source-map-1"))));
        var impact = terminology.impact(steward, r2);
        assertEquals(r1, impact.activeReleaseId()); assertEquals(List.of("B50.9|en"), impact.displayChanged()); assertTrue(impact.unmappedCodes().contains("A00.0"));
        assertEquals("ACTIVE", terminology.publish(reviewer, r2, "approval:t2").status());
        assertEquals("Malaria (revised)", terminology.lookup(steward, CodeSystems.ICD10_WHO, "B50.9", null).stream().filter(k -> k.language().equals("en")).findFirst().orElseThrow().display());
        assertEquals("Malaria", terminology.lookup(steward, CodeSystems.ICD10_WHO, "B50.9", r1).stream().filter(k -> k.language().equals("en")).findFirst().orElseThrow().display(), "historic version retained");
        var rolledBack = terminology.rollback(reviewer, CodeSystems.ICD10_WHO, "approval:t3");
        assertEquals(r1, rolledBack.releaseId()); assertEquals("ACTIVE", rolledBack.status());
        assertEquals(2, terminology.releases(steward).size(), "nothing deleted");
        assertEquals("Malaria", terminology.lookup(steward, CodeSystems.ICD10_WHO, "B50.9", null).stream().filter(k -> k.language().equals("en")).findFirst().orElseThrow().display());
        assertEquals(1, adminCount("select count(*) from audit_event where tenant_id=? and action='TERMINOLOGY_ROLLBACK' and decision='ALLOW'", c.tenant()));
    }

    @Test void missingSystemWhoIcd10ConflationAndInferredMappingsAreRejected() { // CORE-09-T02
        Ctx c = ctx(); Principal steward = principal(c.tenant(), c.steward());
        var noSystem = new ImportCommand(UUID.randomUUID(), null, "1", "STANDARD", "lic", List.of(new Concept("718-7", "Hemoglobin", "en")), List.of());
        assertThrows(FoundationExceptions.Rejected.class, () -> terminology.importRelease(steward, noSystem));
        assertEquals(1, denials(c.tenant(), "MISSING_OR_UNKNOWN_CODE_SYSTEM"));
        var cmCodeUnderWho = new ImportCommand(UUID.randomUUID(), CodeSystems.ICD10_WHO, "1", "WHO_ICD10", "lic", List.of(new Concept("S52.521A", "Fracture (CM style)", "en")), List.of());
        assertThrows(FoundationExceptions.Rejected.class, () -> terminology.importRelease(steward, cmCodeUnderWho));
        var whoEditionOnCm = new ImportCommand(UUID.randomUUID(), CodeSystems.ICD10_CM, "1", "WHO_ICD10", "lic", List.of(new Concept("S52.521A", "x", "en")), List.of());
        assertThrows(FoundationExceptions.Rejected.class, () -> terminology.importRelease(steward, whoEditionOnCm));
        assertEquals(2, denials(c.tenant(), "CODE_SYSTEM_EDITION_CONFLATION"));
        var ok = new ImportCommand(UUID.randomUUID(), CodeSystems.ICD10_CM, "FY2025", "ICD10_CM", "lic", List.of(new Concept("S52.521A", "Fracture", "en")), List.of());
        assertEquals("IMPORTED", terminology.importRelease(steward, ok).status());
        var inferred = who(UUID.randomUUID(), "2021", "x", List.of(new Mapping("B50.9", CodeSystems.LOINC, "718-7", null)));
        assertThrows(FoundationExceptions.Rejected.class, () -> terminology.importRelease(steward, inferred));
        assertEquals(1, denials(c.tenant(), "MAPPING_EVIDENCE_REQUIRED"));
        var badFormat = new ImportCommand(UUID.randomUUID(), CodeSystems.LOINC, "1", "STANDARD", "lic", List.of(new Concept("not-a-loinc", "x", "en")), List.of());
        assertThrows(FoundationExceptions.Rejected.class, () -> terminology.importRelease(steward, badFormat));
        assertEquals(1, denials(c.tenant(), "INVALID_CODE_FORMAT"));
    }

    @Test void releasesAreImmutableReplaySafeAndTenantScoped() { // CORE-09-T03
        Ctx a = ctx(), b = ctx(); UUID id = UUID.randomUUID();
        Principal steward = principal(a.tenant(), a.steward());
        var first = terminology.importRelease(steward, who(id, "2019", "Malaria", List.of()));
        assertEquals(first, terminology.importRelease(steward, who(id, "2019", "Malaria", List.of())));
        assertThrows(FoundationExceptions.Conflict.class, () -> terminology.importRelease(steward, who(id, "2019", "Changed", List.of())));
        assertThrows(FoundationExceptions.Conflict.class, () -> terminology.importRelease(steward, who(UUID.randomUUID(), "2019", "Other", List.of())), "same version cannot be replaced");
        assertThrows(FoundationExceptions.Missing.class, () -> terminology.publish(principal(b.tenant(), b.reviewer()), id, "approval:x"));
        assertTrue(terminology.releases(principal(b.tenant(), b.steward())).isEmpty());
        assertThrows(org.springframework.dao.DataAccessException.class, () -> db.update("update terminology_code set display='x' where tenant_id=?", a.tenant()));
        // Importer cannot publish their own release (clinical_reviewer role needed; steward is denied).
        assertThrows(FoundationExceptions.Denied.class, () -> terminology.publish(steward, id, "approval:x"));
        assertThrows(FoundationExceptions.Denied.class, () -> terminology.publish(principal(a.tenant(), subject("nobody")), id, "approval:x"));
        assertThrows(FoundationExceptions.Rejected.class, () -> terminology.rollback(principal(a.tenant(), a.reviewer()), CodeSystems.ICD10_WHO, "approval:r"), "nothing to roll back to");
    }

    @Test void aReviewerSeesTheCodesOfAnUnpublishedRelease() {
        Ctx c = ctx(), other = ctx(); UUID r = UUID.randomUUID();
        terminology.importRelease(principal(c.tenant(), c.steward()), who(r, "2019", "Malaria", List.of()));
        Principal reviewer = principal(c.tenant(), c.reviewer());
        assertEquals(List.of("A00.0|en", "B50.9|en", "B50.9|fr"), terminology.concepts(reviewer, r, null, 0).stream().map(k -> k.code() + "|" + k.language()).toList());
        assertEquals(List.of("Paludisme (synthetique)"), terminology.concepts(reviewer, r, "PALUD", 0).stream().map(TerminologyService.ConceptView::display).toList());
        assertThrows(FoundationExceptions.Missing.class, () -> terminology.concepts(principal(other.tenant(), other.reviewer()), r, null, 0));
        assertThrows(FoundationExceptions.Denied.class, () -> terminology.concepts(principal(c.tenant(), subject("none")), r, null, 0));
    }
}

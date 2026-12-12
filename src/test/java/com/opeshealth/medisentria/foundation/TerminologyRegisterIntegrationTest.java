package com.opeshealth.medisentria.foundation;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.terminology.CodeSystems;
import com.opeshealth.medisentria.foundation.terminology.TerminologyService;
import com.opeshealth.medisentria.foundation.terminology.TerminologyService.Concept;
import com.opeshealth.medisentria.foundation.terminology.TerminologyService.ImportCommand;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** CORE-09-P01..P03: filtered release register, publication history with rollback pointers, governed impact export. Synthetic data only. */
class TerminologyRegisterIntegrationTest extends FoundationTestBase {
    @Autowired TerminologyService terminology;

    private ImportCommand who(UUID id, String version, String display) {
        return new ImportCommand(id, CodeSystems.ICD10_WHO, version, "WHO_ICD10", "synthetic-licence:test",
            List.of(new Concept("B50.9", display, "en"), new Concept("A00.0", "Cholera", "en")), List.of());
    }

    @Test void registerFiltersBySystemAndStatus() { // CORE-09-T01
        UUID tenant = UUID.randomUUID(); String steward = subject("tst"), reviewer = subject("clr");
        grant(tenant, steward, "terminology_steward", "terminology_management");
        grant(tenant, reviewer, "clinical_reviewer", "terminology_management");
        UUID r1 = UUID.randomUUID(), r2 = UUID.randomUUID();
        terminology.importRelease(principal(tenant, steward), who(r1, "2019", "Malaria"));
        terminology.importRelease(principal(tenant, steward), who(r2, "2020", "Malaria (rev)"));
        terminology.publish(principal(tenant, reviewer), r1, "approval:p1");
        assertEquals(List.of(r1), terminology.releases(principal(tenant, steward), CodeSystems.ICD10_WHO, "ACTIVE").stream().map(TerminologyService.ReleaseView::releaseId).toList());
        assertEquals(List.of(r2), terminology.releases(principal(tenant, steward), null, "IMPORTED").stream().map(TerminologyService.ReleaseView::releaseId).toList());
        assertTrue(terminology.releases(principal(tenant, steward), CodeSystems.SNOMED, null).isEmpty());
        assertThrows(IllegalArgumentException.class, () -> terminology.releases(principal(tenant, steward), null, "BOGUS"));
    }

    @Test void filtersApplyBeforeTheListLimitSoOldActiveReleasesStayVisible() { // CORE-09-T01 (review finding)
        UUID tenant = UUID.randomUUID(); String steward = subject("tst"), reviewer = subject("clr");
        grant(tenant, steward, "terminology_steward", "terminology_management");
        grant(tenant, reviewer, "clinical_reviewer", "terminology_management");
        UUID old = UUID.randomUUID();
        terminology.importRelease(principal(tenant, steward), who(old, "1990", "Malaria"));
        terminology.publish(principal(tenant, reviewer), old, "approval:old");
        for (int i = 0; i < 205; i++) {
            UUID id = UUID.randomUUID();
            adminSql("insert into terminology_release(tenant_id,release_id,system_uri,version,edition,source_licence,content_sha256,imported_by,imported_at) values (?,?,?,?,?,?,?,?,now()+interval '1 minute')",
                tenant, id, CodeSystems.SNOMED, "synthetic-" + i, "INTERNATIONAL", "synthetic-licence:test", "0".repeat(64), steward);
        }
        assertEquals(List.of(old), terminology.releases(principal(tenant, steward), CodeSystems.ICD10_WHO, "ACTIVE").stream().map(TerminologyService.ReleaseView::releaseId).toList());
        assertEquals(List.of(old), terminology.releases(principal(tenant, steward), null, "ACTIVE").stream().map(TerminologyService.ReleaseView::releaseId).toList());
    }

    @Test void publicationHistoryKeepsEveryPointerWithApprovalAndPrevious() { // CORE-09-T02
        UUID tenant = UUID.randomUUID(); String steward = subject("tst"), reviewer = subject("clr");
        grant(tenant, steward, "terminology_steward", "terminology_management");
        grant(tenant, reviewer, "clinical_reviewer", "terminology_management");
        UUID r1 = UUID.randomUUID(), r2 = UUID.randomUUID();
        terminology.importRelease(principal(tenant, steward), who(r1, "2019", "Malaria"));
        terminology.importRelease(principal(tenant, steward), who(r2, "2020", "Malaria (rev)"));
        terminology.publish(principal(tenant, reviewer), r1, "approval:h1");
        terminology.publish(principal(tenant, reviewer), r2, "approval:h2");
        terminology.rollback(principal(tenant, reviewer), CodeSystems.ICD10_WHO, "approval:h3");
        var h = terminology.history(principal(tenant, steward), CodeSystems.ICD10_WHO);
        assertEquals(List.of("PUBLISH", "PUBLISH", "ROLLBACK"), h.stream().map(TerminologyService.Pointer::action).toList());
        assertEquals(r1, h.get(1).previousReleaseId());
        assertEquals(r1, h.get(2).releaseId());
        assertEquals("approval:h3", h.get(2).approvalRef());
        assertEquals(reviewer, h.get(2).actor());
    }

    @Test void impactExportNeedsStepUpIsAuditedAndRoleDenied() { // CORE-09-T03
        UUID tenant = UUID.randomUUID(), other = UUID.randomUUID(); String steward = subject("tst"), reviewer = subject("clr"), registry = subject("reg"), otherSteward = subject("ots");
        grant(tenant, steward, "terminology_steward", "terminology_management");
        grant(tenant, reviewer, "clinical_reviewer", "terminology_management");
        grant(tenant, registry, "registry_steward", "registry_management");
        grant(other, otherSteward, "terminology_steward", "terminology_management");
        UUID r1 = UUID.randomUUID(), r2 = UUID.randomUUID();
        terminology.importRelease(principal(tenant, steward), who(r1, "2019", "Malaria"));
        terminology.publish(principal(tenant, reviewer), r1, "approval:x1");
        terminology.importRelease(principal(tenant, steward), who(r2, "2020", "Malaria (rev)"));
        assertThrows(FoundationExceptions.Denied.class, () -> terminology.exportImpactCsv(principal(tenant, steward, false), r2), "step-up");
        String csv = terminology.exportImpactCsv(principal(tenant, steward), r2);
        assertTrue(csv.startsWith("change,code_and_language\n"));
        assertTrue(csv.contains("DISPLAY_CHANGED,B50.9|en"));
        assertTrue(csv.contains("UNMAPPED,A00.0"));
        assertEquals(1, adminCount("select count(*) from audit_event where tenant_id=? and action='TERMINOLOGY_EXPORT' and decision='ALLOW'", tenant));
        assertThrows(FoundationExceptions.Denied.class, () -> terminology.exportImpactCsv(principal(tenant, registry), r2), "readers cannot export");
        assertThrows(FoundationExceptions.Missing.class, () -> terminology.exportImpactCsv(principal(other, otherSteward), r2), "other tenant");
        assertTrue(terminology.history(principal(other, otherSteward), CodeSystems.ICD10_WHO).isEmpty());
    }
}

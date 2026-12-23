package com.opeshealth.medisentria.foundation;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.access.AccessService;
import com.opeshealth.medisentria.foundation.access.AccessService.RequestCommand;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** CORE-07-P01..P03: filtered, paged grant register; grant detail with decision timeline; governed export. Synthetic data only. */
class AccessRegisterIntegrationTest extends FoundationTestBase {
    @Autowired AccessService access;

    private RequestCommand req(String subject, String role) {
        return new RequestCommand(UUID.randomUUID(), subject, role, "tenant", "registry_management", Instant.now().minusSeconds(60), Instant.now().plusSeconds(10L * 86400));
    }

    @Test void registerFiltersByStateRoleAndSubjectWithCursorPaging() { // CORE-07-T01
        UUID tenant = UUID.randomUUID(); String requester = subject("req"), approver = subject("app"), alpha = "alpha-" + UUID.randomUUID().toString().substring(0, 6);
        grant(tenant, requester, "tenant_admin", "foundation_administration");
        grant(tenant, approver, "security_admin", "foundation_administration");
        var g1 = access.request(principal(tenant, requester), req(alpha, "registry_steward"));
        var g2 = access.request(principal(tenant, requester), req(subject("beta"), "facility_registrar"));
        access.decide(principal(tenant, approver), g1.grantId(), "APPROVE", "approval:r1");

        var approved = access.register(principal(tenant, approver), "APPROVED", null, null, null, 50);
        assertTrue(approved.items().stream().anyMatch(g -> g.grantId().equals(g1.grantId())));
        assertTrue(approved.items().stream().noneMatch(g -> g.grantId().equals(g2.grantId())));
        assertEquals(1, access.register(principal(tenant, approver), "REQUESTED", "facility_registrar", null, null, 50).items().size());
        assertEquals(java.util.List.of(g1.grantId()), access.register(principal(tenant, approver), null, null, "alpha", null, 50).items().stream().map(AccessService.GrantView::grantId).toList());

        var p1 = access.register(principal(tenant, approver), null, null, null, null, 1);
        assertEquals(1, p1.items().size()); assertNotNull(p1.nextCursor());
        var p2 = access.register(principal(tenant, approver), null, null, null, p1.nextCursor(), 1);
        assertEquals(1, p2.items().size());
        assertNotEquals(p1.items().getFirst().grantId(), p2.items().getFirst().grantId());
        assertThrows(IllegalArgumentException.class, () -> access.register(principal(tenant, approver), "NOPE", null, null, null, 10));
        assertThrows(IllegalArgumentException.class, () -> access.register(principal(tenant, approver), null, null, null, "not-a-cursor", 10));
    }

    @Test void detailShowsDecisionTimelineWithApprovalReferences() { // CORE-07-T01
        UUID tenant = UUID.randomUUID(); String requester = subject("req"), approver = subject("app");
        grant(tenant, requester, "tenant_admin", "foundation_administration");
        grant(tenant, approver, "security_admin", "foundation_administration");
        var g = access.request(principal(tenant, requester), req(subject("u"), "registry_steward"));
        access.decide(principal(tenant, approver), g.grantId(), "APPROVE", "approval:d1");
        access.decide(principal(tenant, approver), g.grantId(), "REVOKE", "approval:d2");
        var d = access.detail(principal(tenant, approver), g.grantId());
        assertEquals("REVOKED", d.grant().state());
        assertEquals(java.util.List.of("APPROVED", "REVOKED"), d.decisions().stream().map(AccessService.Decision::state).toList());
        assertEquals("approval:d1", d.decisions().getFirst().approvalRef());
        assertEquals(approver, d.decisions().getFirst().actor());
        assertThrows(FoundationExceptions.Missing.class, () -> access.detail(principal(tenant, approver), UUID.randomUUID()));
    }

    @Test void exportIsGovernedStepUpAndAudited() { // CORE-07-T02
        UUID tenant = UUID.randomUUID(); String requester = subject("req"), approver = subject("app"), privacy = subject("prv");
        grant(tenant, requester, "tenant_admin", "foundation_administration");
        grant(tenant, approver, "security_admin", "foundation_administration");
        grant(tenant, privacy, "privacy_officer", "audit_review");
        var g = access.request(principal(tenant, requester), req(subject("u"), "registry_steward"));
        access.decide(principal(tenant, approver), g.grantId(), "APPROVE", "approval:e1");
        assertThrows(FoundationExceptions.Denied.class, () -> access.exportCsv(principal(tenant, privacy, false)), "step-up required");
        String csv = access.exportCsv(principal(tenant, privacy));
        assertTrue(csv.startsWith("grant_id,subject,role,resource_scope,purpose,valid_from,valid_to,state,approval_ref\n"));
        assertTrue(csv.contains(g.grantId() + ","));
        assertTrue(csv.contains("approval:e1"));
        assertEquals(1, adminCount("select count(*) from audit_event where tenant_id=? and action='ACCESS_EXPORT' and decision='ALLOW'", tenant));
        assertThrows(FoundationExceptions.Denied.class, () -> access.exportCsv(principal(tenant, requester)), "tenant_admin cannot export");
        assertTrue(access.exportCsv(principal(tenant, privacy), new com.opeshealth.medisentria.foundation.ListFilter(java.time.LocalDate.now().minusDays(1).toString(), java.time.LocalDate.now().plusDays(1).toString(), null, null)).contains(g.grantId() + ","), "asked for in the period");
        assertEquals(1, access.exportCsv(principal(tenant, privacy), new com.opeshealth.medisentria.foundation.ListFilter("2020-01-01", "2020-12-31", null, null)).lines().count(), "only the heading");
        assertFalse(access.report(principal(tenant, privacy), new com.opeshealth.medisentria.foundation.ListFilter(java.time.LocalDate.now().minusDays(1).toString(), java.time.LocalDate.now().plusDays(1).toString(), null, null)).deniedAccessesByReason().isEmpty());
        assertTrue(access.report(principal(tenant, privacy), new com.opeshealth.medisentria.foundation.ListFilter("2020-01-01", "2020-12-31", null, null)).deniedAccessesByReason().isEmpty());
    }

    @Test void registerAndDetailAreTenantIsolatedAndDeniedWithoutGrant() { // CORE-07-T03
        UUID tenantA = UUID.randomUUID(), tenantB = UUID.randomUUID(); String reqA = subject("ra"), appA = subject("aa"), appB = subject("ab"), nobody = subject("n");
        grant(tenantA, reqA, "tenant_admin", "foundation_administration");
        grant(tenantA, appA, "security_admin", "foundation_administration");
        grant(tenantB, appB, "security_admin", "foundation_administration");
        var g = access.request(principal(tenantA, reqA), req(subject("u"), "registry_steward"));
        assertTrue(access.register(principal(tenantB, appB), null, null, null, null, 50).items().stream().noneMatch(x -> x.grantId().equals(g.grantId())));
        assertThrows(FoundationExceptions.Missing.class, () -> access.detail(principal(tenantB, appB), g.grantId()));
        assertThrows(FoundationExceptions.Denied.class, () -> access.register(principal(tenantA, nobody), null, null, null, null, 50));
        assertThrows(FoundationExceptions.Denied.class, () -> access.detail(principal(tenantA, reqA), g.grantId()), "tenant_admin is not a reviewer");
        assertTrue(denials(tenantA, "NO_ACTIVE_GRANT") >= 2);
    }
}

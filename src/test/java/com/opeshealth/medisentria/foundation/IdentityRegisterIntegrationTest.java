package com.opeshealth.medisentria.foundation;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.identity.IdentityService;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** CORE-06-P01..P03: account register, per-account timeline, period-filtered report and governed export. Synthetic data only. */
class IdentityRegisterIntegrationTest extends FoundationTestBase {
    @Autowired IdentityService identity;

    @Test void accountRegisterDerivesStatusMfaAndFiltersWithCursorPaging() { // CORE-06-T01
        UUID tenant = UUID.randomUUID(); String admin = subject("adm"), alpha = "alpha-" + UUID.randomUUID().toString().substring(0, 6), beta = "beta-" + UUID.randomUUID().toString().substring(0, 6);
        grant(tenant, admin, "security_admin", "foundation_administration");
        identity.invite(principal(tenant, admin), alpha, "invitation:a");
        identity.invite(principal(tenant, admin), beta, "invitation:b");
        identity.enrollMfa(principal(tenant, alpha));
        identity.setSuspended(principal(tenant, admin), beta, true);

        var all = identity.accounts(principal(tenant, admin), null, null, null, 50);
        var a = all.items().stream().filter(x -> x.subject().equals(alpha)).findFirst().orElseThrow();
        assertEquals("ACTIVE", a.status()); assertEquals("ENROLLED", a.mfaStatus());
        var b = all.items().stream().filter(x -> x.subject().equals(beta)).findFirst().orElseThrow();
        assertEquals("SUSPENDED", b.status()); assertEquals("NOT_ENROLLED", b.mfaStatus());

        assertEquals(java.util.List.of(beta), identity.accounts(principal(tenant, admin), "SUSPENDED", null, null, 50).items().stream().map(IdentityService.Account::subject).toList());
        assertEquals(java.util.List.of(alpha), identity.accounts(principal(tenant, admin), null, "alpha", null, 50).items().stream().map(IdentityService.Account::subject).toList());

        var page1 = identity.accounts(principal(tenant, admin), null, null, null, 1);
        assertEquals(1, page1.items().size()); assertNotNull(page1.nextCursor());
        var page2 = identity.accounts(principal(tenant, admin), null, null, page1.nextCursor(), 1);
        assertNotEquals(page1.items().getFirst().subject(), page2.items().getFirst().subject());
        assertThrows(IllegalArgumentException.class, () -> identity.accounts(principal(tenant, admin), "BOGUS", null, null, 10));
    }

    @Test void accountTimelineShowsEveryEventInOrderAndUnknownIsMissing() { // CORE-06-T01
        UUID tenant = UUID.randomUUID(); String admin = subject("adm"), user = subject("user");
        grant(tenant, admin, "security_admin", "foundation_administration");
        identity.invite(principal(tenant, admin), user, "invitation:t");
        identity.enrollMfa(principal(tenant, user));
        identity.registerSession(principal(tenant, user), "audit_review", Instant.now().plusSeconds(600));
        var d = identity.account(principal(tenant, admin), user);
        assertEquals(java.util.List.of("INVITED", "MFA_ENROLLED", "SESSION_ISSUED"), d.timeline().stream().map(IdentityService.EventView::eventType).toList());
        assertNotNull(d.account().sessionExpiry());
        assertThrows(FoundationExceptions.Missing.class, () -> identity.account(principal(tenant, admin), subject("nobody")));
    }

    @Test void reportIsPeriodFilteredAndExportIsGovernedAndAudited() { // CORE-06-T02
        UUID tenant = UUID.randomUUID(); String admin = subject("adm"), user = subject("user");
        grant(tenant, admin, "security_admin", "foundation_administration");
        identity.setSuspended(principal(tenant, admin), user, true);
        assertEquals(1, identity.report(principal(tenant, admin), Instant.now().minusSeconds(3600), Instant.now().plusSeconds(60)).revocationsAndSuspensions().size());
        assertEquals(0, identity.report(principal(tenant, admin), Instant.now().plusSeconds(3600), null).revocationsAndSuspensions().size());
        assertThrows(IllegalArgumentException.class, () -> identity.report(principal(tenant, admin), Instant.now(), Instant.now().minusSeconds(10)));

        assertThrows(FoundationExceptions.Denied.class, () -> identity.exportCsv(principal(tenant, admin, false), null, null), "export needs step-up");
        String csv = identity.exportCsv(principal(tenant, admin), null, null);
        assertTrue(csv.startsWith("seq,event_type,subject,"));
        assertTrue(csv.contains("SUSPENDED," + user));
        assertEquals(1, adminCount("select count(*) from audit_event where tenant_id=? and action='IDENTITY_EXPORT' and decision='ALLOW'", tenant));
    }

    @Test void outstandingSuspensionWinsOverLaterSubjectRevocationLikeEnforcement() { // CORE-06-T02 (review finding)
        UUID tenant = UUID.randomUUID(); String admin = subject("adm"), user = subject("user");
        grant(tenant, admin, "security_admin", "foundation_administration");
        identity.setSuspended(principal(tenant, admin), user, true);
        identity.revoke(principal(tenant, admin), new IdentityService.Revocation("SUBJECT", user));
        assertEquals("SUSPENDED", identity.account(principal(tenant, admin), user).account().status());
        assertThrows(FoundationExceptions.Denied.class, () -> identity.enrollMfa(principal(tenant, user)), "enforcement agrees: still suspended");
        identity.setSuspended(principal(tenant, admin), user, false);
        assertEquals("ACTIVE", identity.account(principal(tenant, admin), user).account().status(), "reactivation after revocation lets new logins in");
        identity.revoke(principal(tenant, admin), new IdentityService.Revocation("SUBJECT", user));
        assertEquals("REVOKED", identity.account(principal(tenant, admin), user).account().status());
    }

    @Test void reportDenialCountsUseTheSamePeriod() { // CORE-06-T02 (review finding)
        UUID tenant = UUID.randomUUID(); String admin = subject("adm"), nobody = subject("n");
        grant(tenant, admin, "security_admin", "foundation_administration");
        assertThrows(FoundationExceptions.Denied.class, () -> identity.accounts(principal(tenant, nobody), null, null, null, 10));
        java.time.Instant now = java.time.Instant.now();
        assertEquals(1L, identity.report(principal(tenant, admin), now.minusSeconds(3600), now.plusSeconds(60)).deniedByReason().get("NO_ACTIVE_GRANT"));
        assertTrue(identity.report(principal(tenant, admin), now.plusSeconds(3600), null).deniedByReason().isEmpty());
    }

    @Test void registerIsTenantIsolatedAndRoleDenied() { // CORE-06-T03
        UUID tenantA = UUID.randomUUID(), tenantB = UUID.randomUUID(); String adminA = subject("a"), adminB = subject("b"), tenantAdmin = subject("ta"), user = subject("user");
        grant(tenantA, adminA, "security_admin", "foundation_administration");
        grant(tenantB, adminB, "security_admin", "foundation_administration");
        grant(tenantA, tenantAdmin, "tenant_admin", "foundation_administration");
        identity.invite(principal(tenantA, adminA), user, "invitation:iso");
        assertTrue(identity.accounts(principal(tenantB, adminB), null, null, null, 50).items().isEmpty());
        assertThrows(FoundationExceptions.Missing.class, () -> identity.account(principal(tenantB, adminB), user));
        assertThrows(FoundationExceptions.Denied.class, () -> identity.accounts(principal(tenantA, tenantAdmin), null, null, null, 50), "tenant_admin cannot read the security register");
        assertThrows(FoundationExceptions.Denied.class, () -> identity.exportCsv(principal(tenantA, tenantAdmin), null, null));
        assertThrows(FoundationExceptions.Denied.class, () -> identity.account(principal(tenantA, user), user), "no grant, no read");
        assertTrue(denials(tenantA, "NO_ACTIVE_GRANT") >= 3);
    }
}

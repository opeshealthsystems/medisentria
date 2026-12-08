package com.opeshealth.medisentria.foundation;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.Scope;
import com.opeshealth.medisentria.foundation.identity.IdentityService;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** CORE-06-T01 .. T03 and the application part of G22-T01 (component proofs; scenarios remain PARTIAL). */
class IdentityServiceIntegrationTest extends FoundationTestBase {
    @Autowired IdentityService identity;

    private Principal withIssued(UUID tenant, String subject, Instant issuedAt, String device) {
        return new Principal(new Scope(tenant, FACILITY, subject), "jti-" + UUID.randomUUID(), issuedAt, Instant.now(), Set.of("pwd", "mfa"), device);
    }

    @Test void inviteEnrolMfaRegisterSessionAndRevoke() { // CORE-06-T01
        UUID tenant = UUID.randomUUID(); String admin = subject("adm"), user = subject("user");
        grant(tenant, admin, "security_admin", "foundation_administration");
        var invited = identity.invite(principal(tenant, admin), user, "invitation:synthetic-1");
        assertEquals("INVITED", invited.eventType());
        assertEquals(invited, identity.invite(principal(tenant, admin), user, "invitation:synthetic-1"), "replay is idempotent");
        assertThrows(FoundationExceptions.Conflict.class, () -> identity.invite(principal(tenant, admin), user, "invitation:other"));
        Principal session = principal(tenant, user);
        assertEquals("MFA_ENROLLED", identity.enrollMfa(session).eventType());
        assertEquals("SESSION_ISSUED", identity.registerSession(session, "audit_review", Instant.now().plusSeconds(600)).eventType());
        var revoked = identity.revoke(principal(tenant, admin), new IdentityService.Revocation("SESSION", session.jti()));
        assertEquals("SESSION_REVOKED", revoked.eventType());
        assertThrows(FoundationExceptions.Denied.class, () -> identity.enrollMfa(session), "revoked session is refused");
        assertEquals(1, denials(tenant, "SESSION_REVOKED"));
        var report = identity.report(principal(tenant, admin));
        assertEquals(1, report.registeredSessions()); assertFalse(report.revocationsAndSuspensions().isEmpty());
    }

    @Test void stolenTokenAndDeviceAreContainedWhileNewSessionsWork() { // G22-T01 (application part) and CORE-06-T02
        UUID tenant = UUID.randomUUID(); String admin = subject("adm"), user = subject("user");
        grant(tenant, admin, "security_admin", "foundation_administration");
        Instant before = Instant.now().minusSeconds(30);
        Principal stolen = withIssued(tenant, user, before, "device-1");
        identity.enrollMfa(stolen); // works before containment
        identity.revoke(principal(tenant, admin), new IdentityService.Revocation("SUBJECT", user));
        assertThrows(FoundationExceptions.Denied.class, () -> identity.enrollMfa(stolen));
        assertThrows(FoundationExceptions.Denied.class, () -> identity.enrollMfa(withIssued(tenant, user, before, "device-2")), "older tokens for the subject are dead");
        Principal fresh = withIssued(tenant, user, Instant.now().plusSeconds(5), "device-3");
        assertDoesNotThrow(() -> identity.enrollMfa(fresh), "a later login works");
        // Device containment: a token minted earlier on a now-revoked device is refused.
        String second = subject("user2");
        Principal onDevice = withIssued(tenant, second, Instant.now().minusSeconds(30), "device-9");
        assertDoesNotThrow(() -> identity.enrollMfa(onDevice));
        identity.revoke(principal(tenant, admin), new IdentityService.Revocation("DEVICE", "device-9"));
        assertThrows(FoundationExceptions.Denied.class, () -> identity.enrollMfa(withIssued(tenant, second, Instant.now().minusSeconds(30), "device-9")));
        assertEquals(1, denials(tenant, "DEVICE_REVOKED"));
    }

    @Test void highRiskActionsNeedStepUpAndMfaMustBeAssertedByTheIssuer() { // CORE-06-T02
        UUID tenant = UUID.randomUUID(); String admin = subject("adm"), user = subject("user");
        grant(tenant, admin, "security_admin", "foundation_administration");
        assertThrows(FoundationExceptions.Denied.class, () -> identity.revoke(principal(tenant, admin, false), new IdentityService.Revocation("SUBJECT", user)));
        assertEquals(1, denials(tenant, "STEP_UP_REQUIRED"));
        assertThrows(FoundationExceptions.Rejected.class, () -> identity.enrollMfa(principal(tenant, user, false)));
        assertEquals(1, denials(tenant, "MFA_NOT_ASSERTED_BY_ISSUER"));
        Principal stale = new Principal(new Scope(tenant, FACILITY, admin), "jti-x", Instant.now().minusSeconds(5), Instant.now().minusSeconds(3600), Set.of("mfa"), null);
        assertThrows(FoundationExceptions.Denied.class, () -> identity.revoke(stale, new IdentityService.Revocation("SUBJECT", user)), "old authentication does not count as step-up");
    }

    @Test void suspendedSubjectIsDeniedUntilReactivated() {
        UUID tenant = UUID.randomUUID(); String admin = subject("adm"), user = subject("user");
        grant(tenant, admin, "security_admin", "foundation_administration");
        identity.setSuspended(principal(tenant, admin), user, true);
        assertThrows(FoundationExceptions.Denied.class, () -> identity.enrollMfa(principal(tenant, user)));
        assertEquals(1, denials(tenant, "SUBJECT_SUSPENDED"));
        identity.setSuspended(principal(tenant, admin), user, false);
        assertDoesNotThrow(() -> identity.enrollMfa(principal(tenant, user)));
        assertThrows(FoundationExceptions.Rejected.class, () -> identity.setSuspended(principal(tenant, admin), admin, true), "no self-suspension");
    }

    @Test void identityEventsAreTenantScopedAndNotRewritable() { // CORE-06-T03
        UUID tenantA = UUID.randomUUID(), tenantB = UUID.randomUUID(); String adminA = subject("a"), adminB = subject("b"), user = subject("user");
        grant(tenantA, adminA, "security_admin", "foundation_administration");
        grant(tenantB, adminB, "security_admin", "foundation_administration");
        identity.invite(principal(tenantA, adminA), user, "invitation:a");
        // Revoking in tenant B does not affect tenant A.
        identity.revoke(principal(tenantB, adminB), new IdentityService.Revocation("SUBJECT", user));
        assertDoesNotThrow(() -> identity.enrollMfa(principal(tenantA, user)));
        assertTrue(identity.report(principal(tenantA, adminA)).revocationsAndSuspensions().stream().noneMatch(e -> "SUBJECT_REVOKED".equals(e.eventType())));
        assertThrows(org.springframework.dao.DataAccessException.class, () -> db.update("update identity_event set actor='x' where tenant_id=?", tenantA));
        assertThrows(FoundationExceptions.Denied.class, () -> identity.invite(principal(tenantA, user), subject("u"), "invitation:z"), "unauthorised actor");
    }
}

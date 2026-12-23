package com.opeshealth.medisentria.portal;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.portal.PortalService.*;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** CORE-15-T01..T03 against PostgreSQL. Synthetic clients and secrets only. */
class PortalServiceIntegrationTest extends FoundationTestBase {
    @Autowired PortalService svc;

    private record Ctx(UUID tenant, String partner, String admin, String admin2, String gateway) { Principal as(String who) { return principal(tenant, who); } }
    private Ctx ctx() {
        UUID t = UUID.randomUUID();
        Ctx c = new Ctx(t, subject("par"), subject("adm"), subject("adm2"), subject("gwy"));
        grant(t, c.partner(), "partner_developer", "api_access"); grant(t, c.admin(), "integration_admin", "api_access"); grant(t, c.admin2(), "integration_admin", "api_access"); grant(t, c.gateway(), "api_gateway", "api_access");
        return c;
    }
    private static final String FP = "ab".repeat(32);

    @Test void sandboxClientGetsASecretShownOnceAndGatewayVerifiesIt() { // CORE-15-T01
        Ctx c = ctx(); UUID id = UUID.randomUUID();
        var v = svc.register(c.as(c.partner()), id, "Synthetic partner sandbox", "SANDBOX", "v1", null, 60, List.of("sandbox.write", "sandbox.read"));
        assertEquals("SANDBOX_ACTIVE", v.state()); assertEquals(List.of("sandbox.read", "sandbox.write"), v.scopes());
        assertEquals(v, svc.register(c.as(c.partner()), id, "Synthetic partner sandbox", "SANDBOX", "v1", null, 60, List.of("sandbox.read", "sandbox.write")), "replay changes nothing");
        UUID cred = UUID.randomUUID();
        var issued = svc.issue(c.as(c.partner()), id, cred);
        assertTrue(issued.secret().startsWith("mss_")); assertEquals("SHOWN_ONCE", issued.note());
        var again = svc.issue(c.as(c.partner()), id, cred);
        assertNull(again.secret(), "the secret is never shown again"); 
        assertEquals(0, adminCount("select count(*) from api_credential where tenant_id=? and secret_hash=?", c.tenant(), issued.secret()), "the secret itself is not stored");
        assertEquals(1, adminCount("select count(*) from api_credential where tenant_id=? and secret_hash=?", c.tenant(), PortalService.sha256(issued.secret())), "only its hash is");
        var ok = svc.verify(c.as(c.gateway()), id, issued.secret());
        assertTrue(ok.allowed()); assertEquals("SANDBOX", ok.environment()); assertEquals(60, ok.rateLimitPerMinute()); assertEquals(List.of("sandbox.read", "sandbox.write"), ok.scopes());
        assertFalse(svc.verify(c.as(c.gateway()), id, "mss_wrong").allowed());
        var rep = svc.report(c.as(c.admin()));
        assertEquals(1L, rep.usageByOutcome().get("ALLOWED")); assertEquals(1L, rep.usageByOutcome().get("BAD_SECRET"));
    }

    @Test void liveAccessNeedsConformanceFingerprintAndAnotherPersonAndRevocationWorks() { // CORE-15-T02
        Ctx c = ctx(); UUID id = UUID.randomUUID();
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.register(c.as(c.partner()), UUID.randomUUID(), "bad", "SANDBOX", "v1", null, 60, List.of("report.read")), "a sandbox client cannot hold a live scope");
        assertEquals(1, denials(c.tenant(), "SCOPE_NOT_FOR_SANDBOX"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.register(c.as(c.partner()), UUID.randomUUID(), "bad", "LIVE", "v1", FP, 60, List.of("sandbox.read")), "a live client cannot use sandbox scopes");
        assertEquals(1, denials(c.tenant(), "SCOPE_NOT_ALLOWED_LIVE"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.register(c.as(c.partner()), UUID.randomUUID(), "bad", "LIVE", "v1", null, 60, List.of("report.read")));
        assertEquals(1, denials(c.tenant(), "CERT_FINGERPRINT_REQUIRED"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.register(c.as(c.partner()), UUID.randomUUID(), "wildcard", "LIVE", "v1", FP, 60, List.of("*")), "scopes come from a fixed list");
        var live = svc.register(c.as(c.partner()), id, "Synthetic live partner", "LIVE", "v1", FP, 120, List.of("report.read"));
        assertEquals("PENDING", live.state());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.issue(c.as(c.partner()), id, UUID.randomUUID()), "no live credential from self-sign-up");
        assertEquals(1, denials(c.tenant(), "LIVE_CLIENT_NOT_APPROVED"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decide(c.as(c.admin()), id, "APPROVE", "approval:1"), "approval needs a passed conformance run");
        assertEquals(1, denials(c.tenant(), "CONFORMANCE_NOT_PASSED"));
        assertTrue(svc.recordConformance(c.as(c.admin()), id, true, "suite:sandbox-1").conformancePassed());
        String both = subject("both"); grant(c.tenant(), both, "partner_developer", "api_access"); grant(c.tenant(), both, "integration_admin", "api_access");
        UUID own = UUID.randomUUID(); svc.register(c.as(both), own, "Own live", "LIVE", "v1", FP.replace('a', 'c'), 10, List.of("report.read")); svc.recordConformance(c.as(c.admin()), own, true, "suite:own");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decide(c.as(both), own, "APPROVE", "approval:self"));
        assertEquals(1, denials(c.tenant(), "SELF_APPROVAL_OF_CLIENT"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decide(principal(c.tenant(), c.admin(), false), id, "APPROVE", "approval:nomfa"), "approval needs recent multi-factor authentication");
        var today = java.time.LocalDate.now();
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decide(c.as(c.admin()), id, "APPROVE", "approval:2"), "no live access without a signed agreement"); // X-F-P01-T2
        assertEquals(1, denials(c.tenant(), "AGREEMENT_REQUIRED"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decide(c.as(c.admin()), id, "APPROVE", "approval:2", "agreement:1", today.minusDays(1)));
        assertEquals(1, denials(c.tenant(), "AGREEMENT_ENDED"));
        assertEquals("APPROVED", svc.decide(c.as(c.admin()), id, "APPROVE", "approval:2", "agreement:1", today).state());
        var issued = svc.issue(c.as(c.partner()), id, UUID.randomUUID());
        assertTrue(issued.secret().startsWith("msl_")); assertTrue(svc.verify(c.as(c.gateway()), id, issued.secret()).allowed());
        adminSql("insert into api_client_agreement(tenant_id,client_id,agreement_ref,valid_to,actor) values (?,?,'agreement:old',current_date-2,'fixture')", c.tenant(), id);
        assertFalse(svc.verify(c.as(c.gateway()), id, issued.secret()).allowed(), "access stops by itself when the agreement has ended");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.renewAgreement(c.as(c.partner()), id, "agreement:2", today.plusYears(1)));
        assertEquals("agreement:2", svc.renewAgreement(c.as(c.admin()), id, "agreement:2", today.plusYears(1)).agreementRef());
        assertTrue(svc.verify(c.as(c.gateway()), id, issued.secret()).allowed());
        // Rotation: a second credential, then the first is revoked and refused while the second keeps working.
        UUID firstCred = UUID.randomUUID(); var first = svc.issue(c.as(c.partner()), id, firstCred);
        var second = svc.issue(c.as(c.partner()), id, UUID.randomUUID());
        assertEquals(3, svc.detail(c.as(c.admin()), id).activeCredentials());
        svc.revokeCredential(c.as(c.admin()), firstCred, "reason:rotation");
        assertFalse(svc.verify(c.as(c.gateway()), id, first.secret()).allowed()); assertTrue(svc.verify(c.as(c.gateway()), id, second.secret()).allowed());
        // Revoking the client stops every credential.
        assertEquals("REVOKED", svc.decide(c.as(c.admin()), id, "REVOKE", "approval:revoke").state());
        var refused = svc.verify(c.as(c.gateway()), id, second.secret());
        assertFalse(refused.allowed()); assertTrue(refused.scopes().isEmpty());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.issue(c.as(c.partner()), id, UUID.randomUUID()));
        var rep = svc.report(c.as(c.admin()));
        assertEquals(2L, rep.usageByOutcome().get("CLIENT_NOT_ACTIVE"), "one after the agreement ended, one after revocation"); assertTrue(rep.liveReadiness().containsKey("CONFORMANT_AWAITING_APPROVAL"));
    }

    private UUID facility(Ctx c, String code, String state) {
        UUID f = UUID.randomUUID();
        adminSql("insert into facility_submission(tenant_id,facility_ref,revision,official_code,authority_ref,registry_basis,licence_ref,licence_expiry,geography_code,representative_ref,submitted_by) values (?,?,1,?,'authority:syn','SYNTHETIC','lic:syn',current_date+365,'geo:syn','rep:syn','fixture')", c.tenant(), f, code);
        if (state != null) adminSql("insert into facility_event(tenant_id,facility_ref,revision,state,actor) values (?,?,1,?,'fixture')", c.tenant(), f, state);
        return f;
    }

    @Test void aFacilitySystemKeepsLiveAccessOnlyWhileItsFacilityIsOpen() { // X-F-P01-T1
        Ctx c = ctx(); UUID open = facility(c, "SYN-P1", "ACTIVATED"), id = UUID.randomUUID(); facility(c, "SYN-P2", null);
        for (String code : List.of("SYN-P2", "SYN-UNKNOWN"))
            assertThrows(FoundationExceptions.Rejected.class, () -> svc.register(c.as(c.partner()), UUID.randomUUID(), "Hospital system", "LIVE", "v1", FP, 60, List.of("exchange.send"), code));
        assertEquals(2, denials(c.tenant(), "FACILITY_NOT_ACTIVE"), "unknown and not open read the same");
        var v = svc.register(c.as(c.partner()), id, "Hospital system", "LIVE", "v1", FP, 60, List.of("exchange.send"), "SYN-P1");
        assertEquals("SYN-P1", v.facilityCode()); assertEquals(v, svc.register(c.as(c.partner()), id, "Hospital system", "LIVE", "v1", FP, 60, List.of("exchange.send"), "SYN-P1"));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.register(c.as(c.partner()), id, "Hospital system", "LIVE", "v1", FP, 60, List.of("exchange.send"), null), "the facility is part of the registration");
        svc.recordConformance(c.as(c.admin()), id, true, "suite:1"); svc.decide(c.as(c.admin()), id, "APPROVE", "approval:1", "agreement:1", java.time.LocalDate.now().plusYears(1));
        var secret = svc.issue(c.as(c.partner()), id, UUID.randomUUID()).secret();
        assertTrue(svc.verify(c.as(c.gateway()), id, secret).allowed());
        adminSql("insert into facility_event(tenant_id,facility_ref,revision,state,actor) values (?,?,1,'SUSPENDED','fixture')", c.tenant(), open);
        assertFalse(svc.verify(c.as(c.gateway()), id, secret).allowed(), "access stops with the facility"); assertEquals(Boolean.FALSE, svc.detail(c.as(c.admin()), id).facilityActive());
        UUID late = UUID.randomUUID(), shut = facility(c, "SYN-P3", "ACTIVATED"); svc.register(c.as(c.partner()), late, "Second system", "LIVE", "v1", FP.replace('a', 'd'), 60, List.of("exchange.send"), "SYN-P3"); svc.recordConformance(c.as(c.admin()), late, true, "suite:2");
        adminSql("insert into facility_event(tenant_id,facility_ref,revision,state,actor) values (?,?,1,'SUSPENDED','fixture')", c.tenant(), shut);
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decide(c.as(c.admin()), late, "APPROVE", "approval:2", "agreement:2", java.time.LocalDate.now().plusYears(1)), "a facility that closed meanwhile gets no access");
    }

    @Test void replaysAreIdempotentRolesAreSeparatedAndTenantsAreIsolated() { // CORE-15-T03
        Ctx a = ctx(), b = ctx(); UUID id = UUID.randomUUID();
        svc.register(a.as(a.partner()), id, "Synthetic sandbox", "SANDBOX", "v1", null, 10, List.of("sandbox.read"));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.register(a.as(a.partner()), id, "Renamed", "SANDBOX", "v1", null, 10, List.of("sandbox.read")));
        var issued = svc.issue(a.as(a.partner()), id, UUID.randomUUID());
        assertThrows(FoundationExceptions.Missing.class, () -> svc.detail(b.as(b.admin()), id));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.verify(b.as(b.gateway()), id, issued.secret()), "another tenant cannot verify this client's secret");
        assertThrows(FoundationExceptions.Missing.class, () -> svc.issue(b.as(b.partner()), id, UUID.randomUUID()));
        assertTrue(svc.list(b.as(b.admin())).isEmpty());
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decide(a.as(a.partner()), id, "REVOKE", "approval:x"), "a partner cannot approve or revoke");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.list(a.as(a.gateway())), "the gateway verifies, it does not browse");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.verify(a.as(a.partner()), id, issued.secret()), "a partner cannot test its own secret through the gateway route");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.list(a.as(subject("none"))));
        assertTrue(denials(a.tenant(), "NO_ACTIVE_GRANT") >= 1);
    }
}

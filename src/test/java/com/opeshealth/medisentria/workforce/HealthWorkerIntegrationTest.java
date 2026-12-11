package com.opeshealth.medisentria.workforce;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.workforce.HealthWorkerService.*;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** CORE-04-T01..T03 against PostgreSQL. Practitioner, licence, appointment and facility references are synthetic opaque references. */
class HealthWorkerIntegrationTest extends FoundationTestBase {
    @Autowired HealthWorkerService svc;

    private record Ctx(UUID tenant, String admin, String admin2, String steward, String both) { Principal as(String who) { return principal(tenant, who); } }
    private Ctx ctx() {
        UUID t = UUID.randomUUID();
        Ctx c = new Ctx(t, subject("fa"), subject("fa"), subject("rs"), subject("both"));
        grant(t, c.admin(), "facility_admin", "workforce_registry"); grant(t, c.admin2(), "facility_admin", "workforce_registry");
        grant(t, c.steward(), "registry_steward", "workforce_registry");
        grant(t, c.both(), "facility_admin", "workforce_registry"); grant(t, c.both(), "registry_steward", "workforce_registry");
        return c;
    }
    private static LocalDate d(int days) { return LocalDate.now().plusDays(days); }
    private WorkerView invite(Ctx c, String by) { return svc.invite(c.as(by), UUID.randomUUID(), "prac:" + UUID.randomUUID().toString().substring(0, 8), "facility:syn-1", "NURSE"); }

    @Test void inviteVerifyGrantAndRevokeOnDeparture() { // CORE-04-T01
        Ctx c = ctx();
        UUID id = UUID.randomUUID();
        var inv = svc.invite(c.as(c.admin()), id, "prac:syn-0001", "facility:syn-1", "NURSE");
        assertEquals("INVITED", inv.status()); assertEquals("UNVERIFIED", inv.licenceStatus()); assertEquals(c.admin(), inv.invitedBy());
        var ver = svc.verify(c.as(c.steward()), id, "licence:syn-0001", d(365), "appointment:syn-0001");
        assertEquals("VERIFIED", ver.status()); assertEquals("VALID", ver.licenceStatus()); assertEquals(c.steward(), ver.verifiedBy());
        var act = svc.grantScope(c.as(c.admin()), id, "scope:ward-a", d(0), d(90));
        assertEquals("ACTIVE", act.status()); assertEquals("scope:ward-a", act.scopeRef()); assertEquals(d(90), act.assignmentEnd());
        assertTrue(svc.authority(c.as(c.steward()), id, "RESTRICTED_SIGNATURE").allowed());
        assertEquals(1, svc.workers(c.as(c.steward()), "ACTIVE", "syn-0001").size());
        assertEquals(0, svc.workers(c.as(c.steward()), "INVITED", null).size());
        var rev = svc.revokeAssignment(c.as(c.admin2()), id, "DEPARTED");
        assertEquals("REVOKED", rev.status()); assertEquals("DEPARTED", rev.revokeReason()); assertEquals(4, rev.timeline().size());
        assertEquals(rev, svc.detail(c.as(c.steward()), id));
        assertFalse(svc.authority(c.as(c.admin()), id, "EMERGENCY_ESCALATION").allowed(), "a departed worker has no authority");
        var rep = svc.report(c.as(c.admin()));
        assertEquals(1, rep.workers()); assertEquals(1, rep.revoked()); assertEquals(0, rep.active()); assertNotNull(rep.sourceWatermark());
        assertEquals(3, adminCount("select count(*) from hw_event where tenant_id=?", c.tenant()));
    }

    @Test void invitationIsNotVerificationAndInvalidLicenceBlocksSignatureNotEscalation() { // CORE-04-T02
        Ctx c = ctx();
        UUID id = invite(c, c.both()).workerId();
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.grantScope(c.as(c.admin()), id, "scope:w", d(0), d(30)), "an invitation is not verification");
        assertEquals(1, denials(c.tenant(), "NOT_VERIFIED"));
        assertEquals("NOT_VERIFIED", svc.authority(c.as(c.admin()), id, "EMERGENCY_ESCALATION").reasonCode());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.verify(c.as(c.both()), id, "licence:l1", d(100), "appointment:a1"), "the inviter cannot verify");
        assertEquals(1, denials(c.tenant(), "VERIFIER_IS_INVITER"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.verify(principal(c.tenant(), c.steward(), false), id, "licence:l1", d(100), "appointment:a1"), "step-up");
        assertEquals(1, denials(c.tenant(), "STEP_UP_REQUIRED"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.verify(c.as(c.admin()), id, "licence:l1", d(100), "appointment:a1"), "an administrator is not a steward");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.verify(c.as(c.steward()), id, "licence:l1", d(-1), "appointment:a1"));
        assertEquals(1, denials(c.tenant(), "LICENCE_EXPIRED"));
        assertThrows(IllegalArgumentException.class, () -> svc.verify(c.as(c.steward()), id, null, d(100), "appointment:a1"));
        assertEquals("INVITED", svc.detail(c.as(c.admin()), id).status(), "every refusal leaves the record unchanged");
        svc.verify(c.as(c.steward()), id, "licence:l1", d(20), "appointment:a1");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.grantScope(c.as(c.admin()), id, "scope:w", d(0), d(60)));
        assertEquals(1, denials(c.tenant(), "ASSIGNMENT_BEYOND_LICENCE"));
        assertThrows(IllegalArgumentException.class, () -> svc.grantScope(c.as(c.admin()), id, "scope:w", d(10), d(5)));
        svc.grantScope(c.as(c.admin()), id, "scope:w", d(0), d(15));
        // The worker cannot grant themselves permissions.
        String self = subject("self"); grant(c.tenant(), self, "facility_admin", "workforce_registry");
        UUID own = svc.invite(c.as(c.admin()), UUID.randomUUID(), self, "facility:syn-1", "NURSE").workerId();
        svc.verify(c.as(c.steward()), own, "licence:l2", d(100), "appointment:a2");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.grantScope(c.as(self), own, "scope:w", d(0), d(10)));
        assertEquals(1, denials(c.tenant(), "SELF_GRANT"));
        // Licence revocation blocks restricted signatures but not essential emergency escalation.
        var rep0 = svc.report(c.as(c.steward()));
        assertEquals(1, rep0.licenceExpiringSoon()); assertEquals(1, rep0.assignmentsExpiringSoon()); assertEquals(1, rep0.verified(), "one verified worker without an assignment");
        var lr = svc.revokeLicence(c.as(c.steward()), id, "REGULATOR_SUSPENSION");
        assertEquals("REVOKED", lr.licenceStatus()); assertEquals("ACTIVE", lr.status());
        var sig = svc.authority(c.as(c.admin()), id, "RESTRICTED_SIGNATURE");
        assertFalse(sig.allowed()); assertEquals("LICENCE_NOT_VALID", sig.reasonCode());
        assertTrue(svc.authority(c.as(c.admin()), id, "EMERGENCY_ESCALATION").allowed());
        assertThrows(IllegalArgumentException.class, () -> svc.authority(c.as(c.admin()), id, "ANYTHING"));
        var rep = svc.report(c.as(c.steward()));
        assertEquals(1, rep.licenceRevoked()); assertEquals(1, rep.activeWithInvalidLicence());
        // A revoked assignment is final.
        svc.revokeAssignment(c.as(c.admin()), id, "DEPARTED");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.grantScope(c.as(c.admin()), id, "scope:w", d(0), d(10)));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.verify(c.as(c.steward()), id, "licence:l9", d(100), "appointment:a9"));
    }

    @Test void replaysConflictsRolesAndTenantIsolation() { // CORE-04-T03
        Ctx a = ctx(), b = ctx();
        UUID id = UUID.randomUUID();
        var inv = svc.invite(a.as(a.admin()), id, "prac:p1", "facility:f1", "MIDWIFE");
        assertEquals(inv, svc.invite(a.as(a.admin()), id, "prac:p1", "facility:f1", "MIDWIFE"), "replay returns the stored record");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.invite(a.as(a.admin()), id, "prac:p1", "facility:f1", "NURSE"), "same id, different content");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.invite(a.as(a.admin()), UUID.randomUUID(), "prac:p1", "facility:f1", "MIDWIFE"), "one link per practitioner and facility");
        var ver = svc.verify(a.as(a.steward()), id, "licence:l1", d(200), "appointment:a1");
        assertEquals(ver, svc.verify(a.as(a.steward()), id, "licence:l1", d(200), "appointment:a1"), "verify replay");
        var act = svc.grantScope(a.as(a.admin()), id, "scope:s1", d(0), d(30));
        assertEquals(act, svc.grantScope(a.as(a.admin()), id, "scope:s1", d(0), d(30)), "grant replay");
        var lr = svc.revokeLicence(a.as(a.steward()), id, "SUSPENDED");
        assertEquals(lr, svc.revokeLicence(a.as(a.steward()), id, "SUSPENDED"));
        var rv = svc.revokeAssignment(a.as(a.admin()), id, "DEPARTED");
        assertEquals(rv, svc.revokeAssignment(a.as(a.admin()), id, "DEPARTED"));
        assertEquals(4, adminCount("select count(*) from hw_event where tenant_id=?", a.tenant()), "replays add no events");
        // Roles.
        assertThrows(FoundationExceptions.Denied.class, () -> svc.invite(a.as(a.steward()), UUID.randomUUID(), "prac:p2", "facility:f1", "NURSE"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.revokeLicence(a.as(a.admin()), id, "X"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.revokeAssignment(a.as(a.steward()), id, "X"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.workers(a.as(subject("none")), null, null));
        assertTrue(denials(a.tenant(), "NO_ACTIVE_GRANT") >= 1);
        assertThrows(IllegalArgumentException.class, () -> svc.workers(a.as(a.admin()), "UNKNOWN", null));
        // Tenant isolation.
        assertThrows(FoundationExceptions.Missing.class, () -> svc.detail(b.as(b.steward()), id));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.verify(b.as(b.steward()), id, "licence:x", d(10), "appointment:x"));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.revokeAssignment(b.as(b.admin()), id, "X"));
        assertTrue(svc.workers(b.as(b.admin()), null, null).isEmpty());
        var empty = svc.report(b.as(b.admin()));
        assertEquals(0, empty.workers()); assertNull(empty.sourceWatermark(), "nothing recorded: no watermark rather than a zero time");
        assertEquals("INVITED", svc.invite(b.as(b.admin()), UUID.randomUUID(), "prac:p1", "facility:f1", "MIDWIFE").status(), "the same practitioner in another tenant is independent");
    }
}

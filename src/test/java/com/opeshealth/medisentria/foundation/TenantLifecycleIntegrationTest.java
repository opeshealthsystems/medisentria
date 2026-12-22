package com.opeshealth.medisentria.foundation;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.tenancy.TenantLifecycleService;
import com.opeshealth.medisentria.foundation.tenancy.TenantLifecycleService.*;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** CORE-02-T01..T03 against PostgreSQL. Synthetic organisations and references only. */
class TenantLifecycleIntegrationTest extends FoundationTestBase {
    @Autowired TenantLifecycleService svc;

    private record Ctx(UUID tenant, String registrar, String reviewer, String admin, String admin2, String both) { Principal as(String who) { return principal(tenant, who); } }
    private Ctx ctx() {
        UUID t = UUID.randomUUID();
        designatePlatformRegister(t); // only the configured register may suspend, reactivate or offboard
        Ctx c = new Ctx(t, subject("reg"), subject("rev"), subject("adm"), subject("adm"), subject("both"));
        grant(t, c.registrar(), "tenant_registrar", "tenant_lifecycle"); grant(t, c.reviewer(), "government_reviewer", "tenant_lifecycle");
        grant(t, c.admin(), "tenant_admin", "tenant_lifecycle"); grant(t, c.admin2(), "tenant_admin", "tenant_lifecycle");
        grant(t, c.both(), "tenant_registrar", "tenant_lifecycle"); grant(t, c.both(), "tenant_admin", "tenant_lifecycle");
        return c;
    }
    private static final List<String> SCOPES = List.of("surveillance", "reporting", "analytics");
    private TenancyView req(Ctx c, String who) {
        String s = UUID.randomUUID().toString().substring(0, 8);
        return svc.request(c.as(who), UUID.randomUUID(), "org:syn-" + s, "reg:syn-" + s, UUID.randomUUID(), "controller:syn-" + s, SCOPES);
    }
    private TenancyView active(Ctx c) {
        var v = req(c, c.registrar());
        svc.verify(c.as(c.reviewer()), v.requestId(), "authority:syn", "legal:syn");
        return svc.approve(c.as(c.admin()), v.requestId(), "approval:syn", List.of("surveillance"));
    }

    @Test void requestVerifyApproveSuspendReactivateOffboardWithPipelineReport() { // CORE-02-T01
        Ctx c = ctx();
        UUID id = UUID.randomUUID(), tenant = UUID.randomUUID();
        var r = svc.request(c.as(c.registrar()), id, "org:syn-health-district", "reg:syn-001", tenant, "controller:syn-moh", SCOPES);
        assertEquals("REQUESTED", r.status()); assertEquals(tenant, r.tenantId()); assertEquals(List.of("analytics", "reporting", "surveillance"), r.requestedEntitlements()); assertTrue(r.productEntitlements().isEmpty());
        assertEquals(r, svc.request(c.as(c.registrar()), id, "org:syn-health-district", "reg:syn-001", tenant, "controller:syn-moh", List.of("reporting", "surveillance", "analytics")), "replay");
        var v = svc.verify(c.as(c.reviewer()), id, "authority:syn-decree", "legal:syn-entity");
        assertEquals("VERIFIED", v.status()); assertEquals(c.reviewer(), v.verifiedBy());
        var a = svc.approve(c.as(c.admin()), id, "approval:syn-1", List.of("surveillance", "reporting"));
        assertEquals("ACTIVE", a.status()); assertEquals(List.of("reporting", "surveillance"), a.productEntitlements()); assertEquals(c.admin(), a.approvedBy());
        var amended = svc.amend(c.as(c.admin()), id, List.of("surveillance", "reporting", "analytics"), null);
        assertEquals(3, amended.productEntitlements().size()); assertEquals("ACTIVE", amended.status());
        var s = svc.suspend(c.as(c.admin()), id, "CONTRACT_LAPSED", "continuity:syn-essential");
        assertEquals("SUSPENDED", s.status()); assertEquals("continuity:syn-essential", s.continuityRef());
        assertEquals("ACTIVE", svc.reactivate(c.as(c.admin2()), id, "approval:syn-2").status());
        var off = svc.offboard(c.as(c.admin()), id, "export:syn-1", "revocation:syn-1");
        assertEquals("OFFBOARDED", off.status()); assertTrue(off.productEntitlements().isEmpty());
        assertEquals(6, off.timeline().size(), "every event is retained");
        assertEquals(off, svc.detail(c.as(c.registrar()), id));
        req(c, c.registrar());
        assertEquals(2, svc.tenancies(c.as(c.reviewer()), null, null).size());
        assertEquals(1, svc.tenancies(c.as(c.reviewer()), "OFFBOARDED", null).size());
        assertEquals(1, svc.tenancies(c.as(c.reviewer()), null, "SYN-HEALTH").size());
        var rep = svc.report(c.as(c.reviewer()));
        assertEquals(2, rep.tenancies()); assertEquals(1, rep.offboarded()); assertEquals(1, rep.requested()); assertEquals(1, rep.awaitingDecision());
        assertNotNull(rep.meanHoursRequestToActive()); assertNotNull(rep.sourceWatermark());
    }

    @Test void noSelfApprovalNoCrossTenantMembershipAndSuspendedWritesRefused() { // CORE-02-T02
        Ctx c = ctx();
        // The requester cannot verify or approve their own request, even holding the administrator role.
        var own = req(c, c.both());
        svc.verify(c.as(c.reviewer()), own.requestId(), "authority:a", "legal:a");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.approve(c.as(c.both()), own.requestId(), "approval:self", List.of("surveillance")));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.reject(c.as(c.both()), own.requestId(), "SELF"));
        assertEquals(2, denials(c.tenant(), "SELF_APPROVAL"));
        assertEquals("VERIFIED", svc.detail(c.as(c.reviewer()), own.requestId()).status(), "refusals leave state unchanged");
        // Approval needs prior verification, step-up and only requested scopes.
        var r = req(c, c.registrar());
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.approve(c.as(c.admin()), r.requestId(), "approval:x", List.of("surveillance")), "not yet verified");
        svc.verify(c.as(c.reviewer()), r.requestId(), "authority:b", "legal:b");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.approve(principal(c.tenant(), c.admin(), false), r.requestId(), "approval:x", List.of("surveillance")));
        assertEquals(1, denials(c.tenant(), "STEP_UP_REQUIRED"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.approve(c.as(c.admin()), r.requestId(), "approval:x", List.of("pharmacy")));
        assertEquals(1, denials(c.tenant(), "ENTITLEMENT_NOT_REQUESTED"));
        assertThrows(IllegalArgumentException.class, () -> svc.approve(c.as(c.admin()), r.requestId(), "approval:x", List.of()));
        // Cross-tenant membership: a provisioned tenant belongs to one organisation; an organisation holds one tenancy; the register's own tenant cannot be provisioned.
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.request(c.as(c.registrar()), UUID.randomUUID(), "org:other", "reg:other", r.tenantId(), "controller:x", SCOPES));
        assertEquals(1, denials(c.tenant(), "CROSS_TENANT_MEMBERSHIP"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.request(c.as(c.registrar()), UUID.randomUUID(), r.organisationRef(), "reg:other", UUID.randomUUID(), "controller:x", SCOPES));
        assertEquals(1, denials(c.tenant(), "ORGANISATION_ALREADY_REGISTERED"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.request(c.as(c.registrar()), UUID.randomUUID(), "org:self", "reg:self", c.tenant(), "controller:x", SCOPES));
        assertEquals(1, denials(c.tenant(), "TENANT_IS_REGISTER"));
        // Suspended writes are refused except on the continuity path named at suspension.
        var a = active(c);
        svc.suspend(c.as(c.admin()), a.requestId(), "NON_PAYMENT", null);
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.amend(c.as(c.admin()), a.requestId(), SCOPES, null));
        var b = active(c);
        svc.suspend(c.as(c.admin()), b.requestId(), "INVESTIGATION", "continuity:syn-cold-chain");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.amend(c.as(c.admin()), b.requestId(), SCOPES, "continuity:wrong"));
        assertEquals(2, denials(c.tenant(), "TENANT_SUSPENDED"));
        var cont = svc.amend(c.as(c.admin()), b.requestId(), List.of("surveillance", "reporting"), "continuity:syn-cold-chain");
        assertEquals("SUSPENDED", cont.status()); assertEquals(List.of("reporting", "surveillance"), cont.productEntitlements());
        // Offboarding needs export and revocation references; nothing can be deleted or rewritten.
        assertThrows(IllegalArgumentException.class, () -> svc.offboard(c.as(c.admin()), a.requestId(), "export:x", null));
        svc.offboard(c.as(c.admin()), a.requestId(), "export:x", "revocation:x");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.reactivate(c.as(c.admin()), a.requestId(), "approval:back"));
        assertThrows(RuntimeException.class, () -> adminSql("delete from tl_event where tenant_id=?", c.tenant()));
        assertThrows(RuntimeException.class, () -> adminSql("update tl_request set organisation_ref='x' where tenant_id=?", c.tenant()));
        assertTrue(adminCount("select count(*) from tl_event where tenant_id=? and request_id=?", c.tenant(), a.requestId()) >= 4, "data retained after offboarding");
    }

    @Test void replaysConflictsRolesAndTenantIsolation() { // CORE-02-T03
        Ctx b = ctx(), a = ctx(); // the last one created is the platform register
        UUID id = UUID.randomUUID(), tenant = UUID.randomUUID();
        svc.request(a.as(a.registrar()), id, "org:syn-a", "reg:syn-a", tenant, "controller:a", SCOPES);
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.request(a.as(a.registrar()), id, "org:syn-a", "reg:syn-a2", tenant, "controller:a", SCOPES), "same id, different content");
        var v = svc.verify(a.as(a.reviewer()), id, "authority:a", "legal:a");
        assertEquals(v, svc.verify(a.as(a.reviewer()), id, "authority:a", "legal:a"), "verify replay");
        var ap = svc.approve(a.as(a.admin()), id, "approval:a", List.of("surveillance"));
        assertEquals(ap, svc.approve(a.as(a.admin()), id, "approval:a", List.of("surveillance")), "approve replay");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.approve(a.as(a.admin2()), id, "approval:b", List.of("surveillance")), "already active");
        var s = svc.suspend(a.as(a.admin()), id, "AUDIT", null);
        assertEquals(s, svc.suspend(a.as(a.admin()), id, "AUDIT", null), "suspend replay");
        // Roles.
        assertThrows(FoundationExceptions.Denied.class, () -> svc.request(a.as(a.reviewer()), UUID.randomUUID(), "org:r", "reg:r", UUID.randomUUID(), "controller:r", SCOPES));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.verify(a.as(a.admin()), id, "authority:x", "legal:x"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.reactivate(a.as(a.reviewer()), id, "approval:x"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.offboard(a.as(a.registrar()), id, "export:x", "revocation:x"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.tenancies(a.as(subject("none")), null, null));
        assertTrue(denials(a.tenant(), "NO_ACTIVE_GRANT") >= 5);
        assertThrows(IllegalArgumentException.class, () -> svc.tenancies(a.as(a.reviewer()), "DELETED", null));
        // Tenant isolation: the other register sees nothing and cannot act.
        assertThrows(FoundationExceptions.Missing.class, () -> svc.detail(b.as(b.reviewer()), id));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.reactivate(b.as(b.admin()), id, "approval:x"));
        assertTrue(svc.tenancies(b.as(b.reviewer()), null, null).isEmpty());
        var empty = svc.report(b.as(b.reviewer()));
        assertEquals(0, empty.tenancies()); assertNull(empty.meanHoursRequestToActive(), "missing is never zero"); assertNull(empty.sourceWatermark());
        assertEquals(1, svc.tenancies(a.as(a.registrar()), null, null).size());
    }
}

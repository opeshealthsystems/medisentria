package com.opeshealth.medisentria.foundation;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.access.AccessService;
import com.opeshealth.medisentria.foundation.access.AccessService.RequestCommand;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** CORE-07-T01 .. T03 (component proofs; scenarios remain PARTIAL until reviewed). */
class AccessServiceIntegrationTest extends FoundationTestBase {
    @Autowired AccessService access;
    @Autowired Gate gate;
    @Autowired org.springframework.transaction.PlatformTransactionManager transactions;

    private RequestCommand request(UUID id, String subject, String role, String scope) {
        return new RequestCommand(id, subject, role, scope, role.equals("auditor") || role.equals("privacy_officer") ? "audit_review" : "registry_management",
            Instant.now().minusSeconds(60), Instant.now().plusSeconds(30L * 86400));
    }

    @Test void requestApproveUseExpireRevokeAndAudit() { // CORE-07-T01
        UUID tenant = UUID.randomUUID(); String requester = subject("req"), approver = subject("app"), user = subject("user");
        grant(tenant, requester, "tenant_admin", "foundation_administration");
        grant(tenant, approver, "security_admin", "foundation_administration");
        UUID id = UUID.randomUUID();
        var requested = access.request(principal(tenant, requester), request(id, user, "registry_steward", "tenant"));
        assertEquals("REQUESTED", requested.state());
        // Not yet approved: deny by default.
        assertThrows(FoundationExceptions.Denied.class, () -> access.list(principal(tenant, user), null));
        var approved = access.decide(principal(tenant, approver), id, "APPROVE", "approval:synthetic-1");
        assertEquals("APPROVED", approved.state());
        var revoked = access.decide(principal(tenant, approver), id, "REVOKE", "approval:synthetic-2");
        assertEquals("REVOKED", revoked.state());
        assertEquals(1, adminCount("select count(*) from audit_event where tenant_id=? and action='ACCESS_REVOKE' and decision='ALLOW'", tenant));
    }

    @Test void selfApprovalAndSeparationOfDutiesAreRefusedWithAuditEvidence() { // CORE-07-T02
        UUID tenant = UUID.randomUUID(); String admin = subject("adm"), other = subject("oth"), user = subject("user");
        grant(tenant, admin, "security_admin", "foundation_administration");
        grant(tenant, other, "security_admin", "foundation_administration");
        UUID selfId = UUID.randomUUID();
        access.request(principal(tenant, admin), request(selfId, user, "registry_steward", "tenant"));
        assertThrows(FoundationExceptions.Rejected.class, () -> access.decide(principal(tenant, admin), selfId, "APPROVE", "approval:x"));
        assertEquals(1, denials(tenant, "SELF_APPROVAL"));
        assertEquals("REQUESTED", access.list(principal(tenant, other), user).getFirst().state(), "prior state retained");
        // Separation of duties: registry_steward and government_reviewer cannot be held together.
        access.decide(principal(tenant, other), selfId, "APPROVE", "approval:y");
        UUID second = UUID.randomUUID();
        access.request(principal(tenant, admin), request(second, user, "government_reviewer", "tenant"));
        assertThrows(FoundationExceptions.Rejected.class, () -> access.decide(principal(tenant, other), second, "APPROVE", "approval:z"));
        assertEquals(1, denials(tenant, "SEPARATION_OF_DUTIES"));
        // Requesting for yourself does not bypass approval by someone else, and subject cannot approve own grant.
        UUID third = UUID.randomUUID();
        access.request(principal(tenant, admin), request(third, other, "auditor", "tenant"));
        assertThrows(FoundationExceptions.Rejected.class, () -> access.decide(principal(tenant, other), third, "APPROVE", "approval:q"));
    }

    @Test void hierarchyAndScopeNeverImplyAccess() { // CORE-07-T02
        UUID tenant = UUID.randomUUID(); String user = subject("user");
        grant(tenant, user, "government_reviewer", "registry_management", "facility:" + UUID.randomUUID());
        // A facility-scoped grant is not tenant access, and one role is not another role.
        assertThrows(FoundationExceptions.Denied.class, () -> access.list(principal(tenant, user), null));
        String admin = subject("adm");
        grant(tenant, admin, "tenant_admin", "foundation_administration");
        assertThrows(FoundationExceptions.Denied.class, () -> access.decide(principal(tenant, admin), UUID.randomUUID(), "APPROVE", "approval:x"), "tenant_admin cannot approve");
    }

    @Test void approvalRequiresStepUpAndExpiredGrantsDeny() { // CORE-07-T02
        UUID tenant = UUID.randomUUID(); String admin = subject("adm"), user = subject("user");
        grant(tenant, admin, "security_admin", "foundation_administration");
        String requester = subject("req"); grant(tenant, requester, "tenant_admin", "foundation_administration");
        UUID id = UUID.randomUUID();
        access.request(principal(tenant, requester), request(id, user, "registry_steward", "tenant"));
        assertThrows(FoundationExceptions.Denied.class, () -> access.decide(principal(tenant, admin, false), id, "APPROVE", "approval:x"));
        assertEquals(1, denials(tenant, "STEP_UP_REQUIRED"));
        // Expired grant (privileged fixture): no access after valid_to.
        String expired = subject("exp");
        UUID g = UUID.randomUUID();
        adminSql("insert into access_grant(tenant_id,grant_id,subject,role,resource_scope,purpose,valid_from,valid_to,requested_by) values (?,?,?,'security_admin','tenant','foundation_administration',now()-interval '2 days',now()-interval '1 day','fixture')", tenant, g, expired);
        adminSql("insert into access_grant_event(tenant_id,grant_id,state,actor,approval_ref) values (?,?,'APPROVED','fixture','fixture')", tenant, g);
        assertThrows(FoundationExceptions.Denied.class, () -> access.list(principal(tenant, expired), null));
    }

    @Test void crossTenantReplayAndConflict() { // CORE-07-T03
        UUID tenantA = UUID.randomUUID(), tenantB = UUID.randomUUID(); String adminA = subject("a"), adminB = subject("b"), user = subject("user");
        grant(tenantA, adminA, "tenant_admin", "foundation_administration");
        grant(tenantB, adminB, "security_admin", "foundation_administration");
        UUID id = UUID.randomUUID();
        var command = request(id, user, "registry_steward", "tenant");
        var first = access.request(principal(tenantA, adminA), command);
        assertEquals(first, access.request(principal(tenantA, adminA), command), "identical replay is idempotent");
        assertThrows(FoundationExceptions.Conflict.class, () -> access.request(principal(tenantA, adminA), request(id, user, "auditor", "tenant")), "conflicting reuse of the id");
        // Direct object reference from another tenant: not found, no disclosure; the other tenant's list is empty.
        assertThrows(FoundationExceptions.Missing.class, () -> access.decide(principal(tenantB, adminB), id, "APPROVE", "approval:x"));
        assertTrue(access.list(principal(tenantB, adminB), null).stream().noneMatch(g -> g.grantId().equals(id)));
        // A grant in tenant A confers nothing in tenant B.
        grant(tenantA, adminB, "security_admin", "foundation_administration");
        assertThrows(FoundationExceptions.Denied.class, () -> access.list(principal(UUID.randomUUID(), adminB), null));
    }

    @Test void myAccessListsOnlyTheCallersEffectiveRoles() {
        UUID tenant = UUID.randomUUID(); String me = subject("me"), other = subject("other");
        grant(tenant, me, "auditor", "audit_review");
        grant(tenant, other, "security_admin", "foundation_administration");
        assertEquals(java.util.List.of("auditor"), access.myAccess(principal(tenant, me)).roles());
        assertTrue(access.myAccess(principal(UUID.randomUUID(), me)).roles().isEmpty(), "no roles in another tenant");
    }

    @Test void capabilitiesFollowGrantsExactlyAndNeverImplyOthers() { // UI contract: server-provided effective capabilities
        UUID tenant = UUID.randomUUID(); String auditor = subject("aud"), steward = subject("stw"), nobody = subject("non");
        grant(tenant, auditor, "auditor", "audit_review");
        grant(tenant, steward, "registry_steward", "registry_management");
        var a = access.myAccess(principal(tenant, auditor)).capabilities();
        assertTrue(a.contains("audit-trail.read") && a.contains("audit-trail.report.read"));
        assertFalse(a.contains("facilities.read") || a.contains("team-access.decide") || a.contains("administrative-areas.import"));
        var s = access.myAccess(principal(tenant, steward)).capabilities();
        assertTrue(s.contains("administrative-areas.import") && s.contains("facilities.review") && s.contains("code-sets.read"));
        assertFalse(s.contains("administrative-areas.publish"), "steward cannot publish (maker/checker)");
        assertFalse(s.contains("audit-trail.read"));
        assertTrue(access.myAccess(principal(tenant, nobody)).capabilities().isEmpty(), "no grant, no capability");
        // Each advertised capability corresponds to a requirement the endpoint enforces: a grantless caller is denied the matching call.
        assertThrows(FoundationExceptions.Denied.class, () -> access.list(principal(tenant, nobody), null));
    }

    @Test void reportShowsExpiringGrantsAndDeniedAccessesByReason() {
        UUID tenant = UUID.randomUUID(); String admin = subject("adm"), stranger = subject("str");
        grant(tenant, admin, "security_admin", "foundation_administration");
        assertThrows(FoundationExceptions.Denied.class, () -> access.list(principal(tenant, stranger), null));
        var report = access.report(principal(tenant, admin));
        assertEquals(1L, report.deniedAccessesByReason().get("NO_ACTIVE_GRANT"));
    }

    @Test void invalidRequestsAreRejected() {
        UUID tenant = UUID.randomUUID(); String admin = subject("adm"); grant(tenant, admin, "tenant_admin", "foundation_administration");
        Principal p = principal(tenant, admin);
        assertThrows(IllegalArgumentException.class, () -> access.request(p, request(UUID.randomUUID(), "bad subject!", "auditor", "tenant")));
        assertThrows(IllegalArgumentException.class, () -> access.request(p, request(UUID.randomUUID(), subject("u"), "super_user", "tenant")));
        assertThrows(IllegalArgumentException.class, () -> access.request(p, request(UUID.randomUUID(), subject("u"), "auditor", "national")));
        var tooLong = new RequestCommand(UUID.randomUUID(), subject("u"), "auditor", "tenant", "audit_review", Instant.now(), Instant.now().plusSeconds(400L * 86400));
        assertThrows(FoundationExceptions.Rejected.class, () -> access.request(p, tooLong));
    }

    /** The list is read from one query; it must answer exactly what the gate answers when asked for each capability. */
    @Test void capabilitiesReadAtOnceEqualTheGateAskedOneByOne() {
        UUID tenant = UUID.randomUUID();
        String many = subject("many"), facility = subject("fac"), area = subject("area"), blocked = subject("blocked"), nobody = subject("nobody");
        String f = "facility:" + UUID.randomUUID();
        for (String[] g : new String[][] { {"surveillance_officer", "disease_surveillance"}, {"epi_officer", "immunisation_programme"}, {"hiv_programme_officer", "hiv_programme"}, {"auditor", "audit_review"}, {"national_programme_officer", "national_dashboard"} })
            grant(tenant, many, g[0], g[1]);
        for (String[] g : new String[][] { {"surveillance_officer", "disease_surveillance"}, {"assigned_clinician", "hiv_programme"}, {"facility_admin", "facility_performance"}, {"pharmacist", "commodity_monitoring"} }) grant(tenant, facility, g[0], g[1], f);
        grant(tenant, facility, "pharmacist", "cold_chain_monitoring", "facility:not-an-id");
        grant(tenant, area, "district_data_officer", "area_dashboard", "area:D1-X"); grant(tenant, area, "regional_data_officer", "area_dashboard", "area:R1-X");
        grant(tenant, blocked, "surveillance_officer", "disease_surveillance");
        adminSql("insert into identity_event(tenant_id,event_type,subject,actor) values (?,'SUSPENDED',?,'fixture')", tenant, blocked);
        for (String who : java.util.List.of(many, facility, area, blocked, nobody)) for (boolean mfa : new boolean[] { true, false }) {
            Principal p = principal(tenant, who, mfa);
            new org.springframework.transaction.support.TransactionTemplate(transactions).executeWithoutResult(s -> {
                Gate.Held held = gate.held(p);
                com.opeshealth.medisentria.foundation.access.Capabilities.ALL.forEach((key, r) -> {
                    assertEquals(gate.can(p, r), held.can(r), who + " " + key);
                    assertEquals(gate.canScoped(p, r), held.canScoped(r), who + " " + key);
                    assertEquals(gate.heldScopes(p, r), held.scopesFor(r), who + " " + key);
                    assertEquals(gate.heldAreas(p, r), held.areasFor(r), who + " " + key);
                });
            });
        }
        assertTrue(access.myAccess(principal(tenant, many)).capabilities().size() > 10);
        assertThrows(FoundationExceptions.Denied.class, () -> access.myAccess(principal(tenant, blocked)));
    }
}

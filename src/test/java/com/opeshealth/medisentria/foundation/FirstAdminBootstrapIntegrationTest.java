package com.opeshealth.medisentria.foundation;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.bootstrap.FirstAdminBootstrap;
import com.opeshealth.medisentria.foundation.access.AccessService;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import java.sql.Connection;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** The first-administrator tool against PostgreSQL with forced row security. Synthetic tenants only. */
class FirstAdminBootstrapIntegrationTest extends FoundationTestBase {
    @Autowired AuditService audit;
    @Autowired AccessService access;

    private static FirstAdminBootstrap.Request request(UUID tenant) {
        return new FirstAdminBootstrap.Request(tenant, "admin-one", "admin-two", "operator-a", "witness-b", "approval:syn-1");
    }
    private void run(FirstAdminBootstrap.Request r) throws Exception { try (Connection c = admin()) { FirstAdminBootstrap.run(c, r); } }

    @Test void createsTwoAdministratorsWhoCanApproveEachOtherAndLeavesAVerifiableTrail() throws Exception {
        UUID t = UUID.randomUUID();
        run(request(t));
        assertEquals(4, adminCount("select count(*) from access_grant where tenant_id=?", t));
        assertEquals(2, adminCount("select count(*) from audit_event where tenant_id=? and action='FIRST_ADMIN_BOOTSTRAP'", t));
        var chain = audit.verify(principal(t, "admin-one").scope());
        assertTrue(chain.valid(), String.valueOf(chain.problem()));
        UUID id = UUID.randomUUID();
        access.request(principal(t, "admin-one"), new AccessService.RequestCommand(id, "newcomer", "facility_registrar", "tenant", "registry_management", Instant.now(), Instant.now().plusSeconds(3600)));
        access.decide(principal(t, "admin-two"), id, "APPROVE", "approval:syn-2");
        assertTrue(audit.verify(principal(t, "admin-one").scope()).valid(), "the application's own entries continue the same chain");
    }

    @Test void refusesATenantThatAlreadyHasAccessAndChangesNothing() throws Exception {
        UUID t = UUID.randomUUID();
        run(request(t));
        assertThrows(IllegalStateException.class, () -> run(new FirstAdminBootstrap.Request(t, "intruder-one", "intruder-two", "operator-a", "witness-b", "approval:syn-3")));
        assertEquals(4, adminCount("select count(*) from access_grant where tenant_id=?", t));
        assertEquals(2, adminCount("select count(*) from audit_event where tenant_id=?", t));
    }

    @Test void refusesSelfApprovalAndSinglePersonShortcuts() {
        UUID t = UUID.randomUUID();
        assertThrows(IllegalArgumentException.class, () -> new FirstAdminBootstrap.Request(t, "a", "a", "op", "wit", "r:1"));
        assertThrows(IllegalArgumentException.class, () -> new FirstAdminBootstrap.Request(t, "a", "b", "op", "op", "r:1"));
        assertThrows(IllegalArgumentException.class, () -> new FirstAdminBootstrap.Request(t, "a", "b", "op", "a", "r:1"));
        assertThrows(IllegalArgumentException.class, () -> new FirstAdminBootstrap.Request(t, "a b", "c", "op", "wit", "r:1"));
        assertThrows(IllegalArgumentException.class, () -> new FirstAdminBootstrap.Request(new UUID(0, 0), "a", "b", "op", "wit", "r:1"));
    }
}

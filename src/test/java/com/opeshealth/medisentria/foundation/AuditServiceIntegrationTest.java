package com.opeshealth.medisentria.foundation;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.access.AccessService;
import com.opeshealth.medisentria.foundation.audit.AuditReviewService;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** CORE-17-T01 .. T03 (component proofs; the scenarios remain PARTIAL until reviewed). */
class AuditServiceIntegrationTest extends FoundationTestBase {
    @Autowired AuditService audit;
    @Autowired AuditReviewService review;
    @Autowired AccessService access;
    @Autowired PlatformTransactionManager transactions;

    private void record(Principal p, String action, String purpose) {
        new TransactionTemplate(transactions).executeWithoutResult(s -> audit.record(p, action, "synthetic", "ref-1", purpose, "OK"));
    }

    @Test void chainCapturesActionsVerifiesAndExportsScopedEvidence() { // CORE-17-T01
        UUID tenant = UUID.randomUUID(); String auditor = subject("aud");
        grant(tenant, auditor, "auditor", "audit_review");
        Principal actor = principal(tenant, subject("actor"));
        record(actor, "SYNTHETIC_A", "audit_review"); record(actor, "SYNTHETIC_B", "audit_review"); record(actor, "SYNTHETIC_C", "audit_review");
        Principal reviewer = principal(tenant, auditor);
        var verification = review.verify(reviewer);
        assertTrue(verification.valid()); assertEquals(3, verification.verifiedCount());
        var rows = review.export(reviewer, 0, 100);
        assertEquals(3, rows.size());
        assertEquals(AuditService.GENESIS, rows.getFirst().prevHash());
        assertEquals(rows.get(0).hash(), rows.get(1).prevHash());
        var coverage = review.coverage(reviewer);
        assertEquals(3, coverage.total()); assertEquals(3, coverage.allowed()); assertTrue(coverage.integrity().valid());
        assertEquals(2, review.export(reviewer, 1, 100).size());
    }

    @Test void tamperingIsDetectedAndRuntimeCannotRewriteHistory() throws Exception { // CORE-17-T02
        UUID tenant = UUID.randomUUID(); Principal actor = principal(tenant, subject("actor"));
        record(actor, "SYNTHETIC_A", "audit_review"); record(actor, "SYNTHETIC_B", "audit_review");
        assertThrows(DataAccessException.class, () -> db.update("update audit_event set action='X' where tenant_id=?", tenant));
        assertThrows(DataAccessException.class, () -> db.update("delete from audit_event where tenant_id=?", tenant));
        // Privileged tamper simulation: disable the trigger, change a stored value, restore the trigger.
        try {
            adminSql("alter table audit_event disable trigger immutable_audit_event");
            adminSql("update audit_event set action='TAMPERED' where tenant_id=? and seq=1", tenant);
        } finally { adminSql("alter table audit_event enable trigger immutable_audit_event"); }
        var verification = audit.verify(actor.scope());
        assertFalse(verification.valid()); assertEquals(1L, verification.brokenAtSeq());
    }

    /** Events of both kinds share one chain: those that name a record version and those (including every event written before versions existed) that do not. */
    @Test void recordVersionsJoinTheChainWithoutChangingEventsThatHaveNone() {
        UUID tenant = UUID.randomUUID(); Principal actor = principal(tenant, subject("actor"));
        record(actor, "SYNTHETIC_A", "audit_review");
        new TransactionTemplate(transactions).executeWithoutResult(s -> { audit.record(actor, "SYNTHETIC_B", "synthetic", "ref:2", "audit_review", "OK", "3"); audit.record(actor, "SYNTHETIC_C", "synthetic", "ref:3", "audit_review", "OK", "Jane Doe v1"); });
        record(actor, "SYNTHETIC_D", "audit_review");
        var rows = audit.export(actor.scope(), 0, 10);
        assertNull(rows.get(0).resourceVersion()); assertEquals("3", rows.get(1).resourceVersion()); assertTrue(rows.get(2).resourceVersion().startsWith("redacted:"));
        var old = rows.getFirst();
        assertEquals(old.hash(), AuditService.hash(old.prevHash(), tenant.toString(), old.seq(), old.actor(), old.action(), old.resourceType(), old.resourceRef(), old.decision(), old.purpose(), old.reasonCode(), old.correlationId(), old.occurredAt()), "an event without a version keeps the original rule");
        assertTrue(audit.verify(actor.scope()).valid()); assertEquals(4, audit.verify(actor.scope()).verifiedCount());
        // Each privileged change below is undone before the next, so each one is what breaks the chain.
        for (String[] change : new String[][] { { "2", "'4'", "'3'" }, { "2", "null", "'3'" }, { "4", "'1'", "null" } }) {
            try {
                adminSql("alter table audit_event disable trigger immutable_audit_event");
                adminSql("update audit_event set resource_version=" + change[1] + " where tenant_id=? and seq=" + change[0], tenant);
                var v = audit.verify(actor.scope());
                assertFalse(v.valid(), "version changed to " + change[1]); assertEquals(Long.valueOf(change[0]), v.brokenAtSeq());
                adminSql("update audit_event set resource_version=" + change[2] + " where tenant_id=? and seq=" + change[0], tenant);
            } finally { adminSql("alter table audit_event enable trigger immutable_audit_event"); }
        }
        assertTrue(audit.verify(actor.scope()).valid());
    }

    @Test void noRawIdentifiersOrFreeTextInStoredEvents() { // CORE-17-T02 (no raw PHI)
        UUID tenant = UUID.randomUUID();
        Principal emailActor = principal(tenant, "jane.doe@example.org");
        new TransactionTemplate(transactions).executeWithoutResult(s -> audit.record(emailActor, "SYNTHETIC", "synthetic", "jane.doe@example.org", "audit_review", "free text with PHI"));
        var row = audit.export(emailActor.scope(), 0, 10).getFirst();
        assertTrue(row.actor().startsWith("redacted:")); assertTrue(row.resourceRef().startsWith("redacted:"));
        assertEquals("UNSPECIFIED", row.reasonCode());
        assertFalse(row.toString().contains("jane.doe"));
    }

    @Test void auditUnavailabilityFailsRestrictedOperationsSafely() { // CORE-17-T02
        UUID tenant = UUID.randomUUID(); String admin = subject("adm");
        grant(tenant, admin, "security_admin", "foundation_administration");
        Principal p = principal(tenant, admin); UUID request = UUID.randomUUID();
        var command = new AccessService.RequestCommand(request, subject("sub"), "auditor", "tenant", "audit_review", Instant.now(), Instant.now().plusSeconds(86400));
        adminSql("create or replace function fail_audit() returns trigger language plpgsql as $$ begin raise exception 'audit store unavailable'; end; $$");
        try {
            adminSql("create trigger zz_fail_audit before insert on audit_event for each row execute function fail_audit()");
            assertThrows(Exception.class, () -> access.request(p, command));
        } finally { adminSql("drop trigger if exists zz_fail_audit on audit_event"); }
        assertEquals(0, adminCount("select count(*) from access_grant where tenant_id=? and grant_id=?", tenant, request), "operation must roll back when audit is unavailable");
    }

    @Test void auditIsTenantScopedAndDeniedWithoutGrant() { // CORE-17-T03
        UUID tenantA = UUID.randomUUID(), tenantB = UUID.randomUUID();
        record(principal(tenantA, subject("a")), "SYNTHETIC_A", "audit_review");
        String auditorB = subject("audB"); grant(tenantB, auditorB, "auditor", "audit_review");
        assertEquals(0, review.export(principal(tenantB, auditorB), 0, 100).size(), "no cross-tenant disclosure");
        String nobody = subject("nobody");
        assertThrows(FoundationExceptions.Denied.class, () -> review.export(principal(tenantA, nobody), 0, 100));
        assertEquals(1, denials(tenantA, "NO_ACTIVE_GRANT"), "denial recorded");
        assertThrows(IllegalArgumentException.class, () -> review.export(principal(tenantB, auditorB), 0, 100000));
    }

    @Test void concurrentAppendsKeepASingleChain() throws Exception {
        UUID tenant = UUID.randomUUID(); Principal actor = principal(tenant, subject("actor"));
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(4)) {
            var futures = new java.util.ArrayList<java.util.concurrent.Future<?>>();
            for (int i = 0; i < 12; i++) { int n = i; futures.add(pool.submit(() -> record(actor, "SYNTHETIC_" + n, "audit_review"))); }
            for (var f : futures) f.get(30, java.util.concurrent.TimeUnit.SECONDS);
        }
        var v = audit.verify(actor.scope());
        assertTrue(v.valid()); assertEquals(12, v.verifiedCount());
    }
}

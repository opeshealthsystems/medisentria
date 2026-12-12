package com.opeshealth.medisentria.foundation;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.audit.AuditEvidenceService;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** CORE-17 gap closure: newest-first audit register with SQL-side filters and a cursor, and event detail by sequence. */
class AuditRegisterIntegrationTest extends FoundationTestBase {
    @Autowired AuditService audit;
    @Autowired AuditEvidenceService evidence;
    @Autowired PlatformTransactionManager transactions;

    private void record(Principal p, String action, String type) {
        new TransactionTemplate(transactions).executeWithoutResult(s -> audit.record(p, action, type, "ref-1", "audit_review", "OK"));
    }

    @Test void registerIsNewestFirstCursorPagedAndFilteredBeforeTheCap() { // CORE-17-T01
        UUID tenant = UUID.randomUUID(); String aud = subject("aud"); grant(tenant, aud, "auditor", "audit_review");
        String actorA = subject("a"), actorB = subject("b");
        Principal a = principal(tenant, actorA), b = principal(tenant, actorB);
        for (int i = 0; i < 5; i++) record(a, "SYNTHETIC_A", "facility");
        record(b, "SYNTHETIC_B", "grant");
        Principal reviewer = principal(tenant, aud);
        long head = adminCount("select max(seq) from audit_event where tenant_id=?", tenant);
        var first = evidence.register(reviewer, null, null, null, null, null, null, null, 2);
        assertEquals(2, first.items().size());
        assertTrue(first.items().get(0).seq() > first.items().get(1).seq(), "newest first");
        assertEquals(head, first.items().get(0).seq());
        assertNotNull(first.nextBeforeSeq());
        var second = evidence.register(reviewer, null, null, null, null, null, null, first.nextBeforeSeq(), 2);
        assertTrue(second.items().getFirst().seq() < first.nextBeforeSeq(), "cursor continues below the last shown");
        // Filter applied in SQL before the cap: the single actor-B event is found although newer reads were audited.
        var byActor = evidence.register(reviewer, null, null, actorB, null, null, null, null, 1);
        assertEquals(1, byActor.items().size()); assertEquals("SYNTHETIC_B", byActor.items().getFirst().action()); assertNull(byActor.nextBeforeSeq());
        var byAction = evidence.register(reviewer, null, null, null, "SYNTHETIC_A", null, null, null, 3);
        assertEquals(3, byAction.items().size()); assertNotNull(byAction.nextBeforeSeq());
        assertTrue(byAction.items().stream().allMatch(r -> r.action().equals("SYNTHETIC_A")));
        assertEquals(1, evidence.register(reviewer, null, null, null, null, "grant", null, null, 50).items().size());
        Instant from = Instant.now().minus(1, ChronoUnit.HOURS), to = Instant.now().plus(1, ChronoUnit.HOURS);
        assertEquals(5, evidence.register(reviewer, from, to, actorA, null, null, "ALLOW", null, 50).items().size());
        assertEquals(0, evidence.register(reviewer, to, to.plusSeconds(60), null, null, null, null, null, 50).items().size());
        assertThrows(FoundationExceptions.Rejected.class, () -> evidence.register(reviewer, from, null, null, null, null, null, null, 50));
        assertThrows(IllegalArgumentException.class, () -> evidence.register(reviewer, null, null, "bad actor!", null, null, null, null, 50));
        var one = evidence.event(reviewer, 1);
        assertEquals(1L, one.seq()); assertEquals("ref-1", one.resourceRef()); assertNotNull(one.correlationId());
        assertTrue(adminCount("select count(*) from audit_event where tenant_id=? and action='AUDIT_SEARCH'", tenant) >= 8, "each read audited");
    }

    @Test void registerIsTenantIsolatedAndDeniedWithoutTheReviewRole() { // CORE-17-T03
        UUID tenantA = UUID.randomUUID(), tenantB = UUID.randomUUID();
        String audB = subject("audB"), clerk = subject("clerk");
        grant(tenantB, audB, "auditor", "audit_review"); grant(tenantA, clerk, "data_clerk", "audit_review");
        record(principal(tenantA, subject("x")), "SYNTHETIC_A", "facility");
        var other = evidence.register(principal(tenantB, audB), null, null, null, "SYNTHETIC_A", null, null, null, 50);
        assertEquals(0, other.items().size(), "no cross-tenant rows");
        assertThrows(FoundationExceptions.Missing.class, () -> evidence.event(principal(tenantB, audB), 999_999));
        assertThrows(FoundationExceptions.Denied.class, () -> evidence.register(principal(tenantA, clerk), null, null, null, null, null, null, null, 50));
        assertThrows(FoundationExceptions.Denied.class, () -> evidence.event(principal(tenantA, clerk), 1));
    }
}

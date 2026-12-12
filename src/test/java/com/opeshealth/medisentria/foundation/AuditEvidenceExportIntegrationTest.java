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

/** CORE-17 gap closure: filtered audit search and governed, independently approved evidence export with an integrity manifest. */
class AuditEvidenceExportIntegrationTest extends FoundationTestBase {
    @Autowired AuditService audit;
    @Autowired AuditEvidenceService evidence;
    @Autowired PlatformTransactionManager transactions;

    private void record(Principal p, String action) {
        new TransactionTemplate(transactions).executeWithoutResult(s -> audit.record(p, action, "synthetic", "ref-1", "audit_review", "OK"));
    }
    private static Instant from() { return Instant.now().minus(1, ChronoUnit.HOURS); }
    private static Instant to() { return Instant.now().plus(1, ChronoUnit.HOURS); }

    @Test void searchFiltersByPeriodAndDecisionAndIsAudited() { // CORE-17-T01
        UUID tenant = UUID.randomUUID(); String aud = subject("aud"); grant(tenant, aud, "auditor", "audit_review");
        Principal actor = principal(tenant, subject("actor"));
        record(actor, "SYNTHETIC_A");
        new TransactionTemplate(transactions).executeWithoutResult(s -> audit.recordDenial(actor, "SYNTHETIC_B", "synthetic", "ref-2", "audit_review", "NO_ACTIVE_GRANT"));
        Principal reviewer = principal(tenant, aud);
        var denied = evidence.search(reviewer, from(), to(), "DENY", 0, 50);
        assertEquals(1, denied.size()); assertEquals("SYNTHETIC_B", denied.getFirst().action());
        assertEquals(0, evidence.search(reviewer, to(), to().plusSeconds(60), null, 0, 50).size(), "outside the period");
        assertEquals(2, adminCount("select count(*) from audit_event where tenant_id=? and action='AUDIT_SEARCH'", tenant), "each search audited");
        assertThrows(FoundationExceptions.Rejected.class, () -> evidence.search(reviewer, to(), from(), null, 0, 50));
    }

    @Test void exportIsApprovedByAnotherReviewerBeforeReleaseAndCarriesAnIntegrityManifest() { // CORE-17-T01
        UUID tenant = UUID.randomUUID(); String aud = subject("aud"), po = subject("po");
        grant(tenant, aud, "auditor", "audit_review"); grant(tenant, po, "privacy_officer", "audit_review");
        Principal actor = principal(tenant, subject("actor"));
        record(actor, "SYNTHETIC_A"); record(actor, "SYNTHETIC_B");
        Principal requester = principal(tenant, aud), approver = principal(tenant, po);
        UUID id = UUID.randomUUID(); Instant start = from(), end = to();
        var view = evidence.requestExport(requester, id, start, end, "regulator-1");
        assertEquals("REQUESTED", view.state()); assertEquals(1L, view.firstSeq()); assertEquals(2L, view.lastSeq());
        assertEquals(view, evidence.requestExport(requester, id, start, end, "regulator-1"), "idempotent replay");
        assertThrows(FoundationExceptions.Conflict.class, () -> evidence.requestExport(requester, id, start, end, "regulator-2"));
        assertThrows(FoundationExceptions.Rejected.class, () -> evidence.download(requester, id), "not released before approval");
        assertThrows(FoundationExceptions.Rejected.class, () -> evidence.decide(requester, id, "APPROVE", "approval-1"), "requester never approves own export");
        assertTrue(denials(tenant, "AUDIT_REQUESTER_CANNOT_APPROVE_EXPORT") >= 1);
        assertThrows(FoundationExceptions.Denied.class, () -> evidence.decide(principal(tenant, po, false), id, "APPROVE", "approval-1"), "step-up required");
        var approved = evidence.decide(approver, id, "APPROVE", "approval-1");
        assertEquals("APPROVED", approved.state()); assertEquals(po, approved.decidedBy());
        var file = evidence.download(requester, id);
        assertEquals(com.opeshealth.medisentria.reporting.ExportService.sha256(file.content()), file.contentHash());
        assertTrue(file.content().contains("SYNTHETIC_A")); assertTrue(file.content().contains("SYNTHETIC_B"));
        assertTrue(file.content().contains("chain_head_hash"), "manifest carries the chain head");
        assertEquals(1, adminCount("select count(*) from audit_event where tenant_id=? and action='AUDIT_EXPORT_DOWNLOAD' and decision='ALLOW'", tenant), "one release audited");
    }

    @Test void brokenChainEmptyPeriodAndRejectionRefuseRelease() throws Exception { // CORE-17-T02
        UUID tenant = UUID.randomUUID(); String aud = subject("aud"), po = subject("po");
        grant(tenant, aud, "auditor", "audit_review"); grant(tenant, po, "privacy_officer", "audit_review");
        Principal requester = principal(tenant, aud), approver = principal(tenant, po);
        assertThrows(FoundationExceptions.Rejected.class, () -> evidence.requestExport(requester, UUID.randomUUID(), from(), to(), "regulator-1"), "no events");
        assertThrows(FoundationExceptions.Rejected.class, () -> evidence.requestExport(requester, UUID.randomUUID(), from(), from().plus(400, ChronoUnit.DAYS), "regulator-1"), "period too long");
        Principal actor = principal(tenant, subject("actor"));
        record(actor, "SYNTHETIC_A");
        UUID rejected = UUID.randomUUID();
        evidence.requestExport(requester, rejected, from(), to(), "regulator-1");
        assertEquals("REJECTED", evidence.decide(approver, rejected, "REJECT", "approval-2").state());
        assertThrows(FoundationExceptions.Rejected.class, () -> evidence.download(requester, rejected));
        assertThrows(FoundationExceptions.Conflict.class, () -> evidence.decide(approver, rejected, "APPROVE", "approval-3"));
        try {
            adminSql("alter table audit_event disable trigger immutable_audit_event");
            adminSql("update audit_event set action='TAMPERED' where tenant_id=? and seq=1", tenant);
        } finally { adminSql("alter table audit_event enable trigger immutable_audit_event"); }
        assertThrows(FoundationExceptions.Rejected.class, () -> evidence.requestExport(requester, UUID.randomUUID(), from(), to(), "regulator-1"), "broken chain is never exported");
        assertTrue(denials(tenant, "AUDIT_CHAIN_BROKEN") >= 1);
        assertThrows(Exception.class, () -> db.update("update audit_export set recipient_ref='x' where tenant_id=?", tenant), "export is append-only");
    }

    @Test void exportsAreTenantScopedAndRoleGated() { // CORE-17-T03
        UUID tenantA = UUID.randomUUID(), tenantB = UUID.randomUUID();
        String audA = subject("aud"), audB = subject("aud"), poB = subject("po");
        grant(tenantA, audA, "auditor", "audit_review"); grant(tenantB, audB, "auditor", "audit_review"); grant(tenantB, poB, "privacy_officer", "audit_review");
        record(principal(tenantA, subject("actor")), "SYNTHETIC_A");
        UUID id = UUID.randomUUID();
        evidence.requestExport(principal(tenantA, audA), id, from(), to(), "regulator-1");
        assertEquals(0, evidence.exports(principal(tenantB, audB)).size(), "no cross-tenant listing");
        assertThrows(FoundationExceptions.Missing.class, () -> evidence.decide(principal(tenantB, poB), id, "APPROVE", "approval-1"));
        assertThrows(FoundationExceptions.Missing.class, () -> evidence.download(principal(tenantB, audB), id));
        String clerk = subject("clerk"); grant(tenantA, clerk, "data_clerk", "audit_review");
        assertThrows(FoundationExceptions.Denied.class, () -> evidence.exports(principal(tenantA, clerk)));
        assertThrows(FoundationExceptions.Denied.class, () -> evidence.search(principal(tenantA, clerk), from(), to(), null, 0, 10));
        assertTrue(denials(tenantA, "NO_ACTIVE_GRANT") >= 2);
    }

    @Test void exportManifestCoversEveryFrozenRowUnderConcurrentAppends() throws Exception { // CORE-17-T02 (consistent capture)
        UUID tenant = UUID.randomUUID(); String aud = subject("aud"); grant(tenant, aud, "auditor", "audit_review");
        Principal actor = principal(tenant, subject("actor")), requester = principal(tenant, aud);
        record(actor, "SYNTHETIC_SEED");
        Instant start = from(), end = to();
        var ids = new java.util.ArrayList<UUID>();
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(6)) {
            var futures = new java.util.ArrayList<java.util.concurrent.Future<?>>();
            for (int i = 0; i < 20; i++) { int n = i; futures.add(pool.submit(() -> record(actor, "SYNTHETIC_" + n))); }
            for (int i = 0; i < 6; i++) { UUID id = UUID.randomUUID(); ids.add(id); futures.add(pool.submit(() -> evidence.requestExport(requester, id, start, end, "regulator-1"))); }
            for (var f : futures) f.get(60, java.util.concurrent.TimeUnit.SECONDS);
        }
        for (UUID id : ids) {
            long[] r = adminRow(tenant, id);
            assertEquals(r[2], r[1], "frozen rows end exactly at the manifest chain head");
            assertEquals(r[1] - r[0] + 1, r[3], "no gaps and nothing beyond the head");
        }
    }

    private long[] adminRow(UUID tenant, UUID id) {
        try (var c = admin(); var ps = c.prepareStatement("select first_seq,last_seq,chain_head_seq,content from audit_export where tenant_id=? and export_id=?")) {
            ps.setObject(1, tenant); ps.setObject(2, id);
            try (var rs = ps.executeQuery()) { rs.next(); return new long[]{rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getString(4).lines().count() - 2}; }
        } catch (java.sql.SQLException e) { throw new IllegalStateException(e); }
    }
}

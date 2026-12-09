package com.opeshealth.medisentria.documents;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.documents.DocumentService.*;
import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** CORE-14-T01..T03 against PostgreSQL with the labelled TEST scanner. Synthetic documents only. */
class DocumentServiceIntegrationTest extends FoundationTestBase {
    @Autowired DocumentService svc;

    private record Ctx(UUID tenant, String officer, String privacy) { Principal as(String who) { return principal(tenant, who); } }
    private Ctx ctx() {
        UUID t = UUID.randomUUID();
        Ctx c = new Ctx(t, subject("doc"), subject("prv"));
        grant(t, c.officer(), "document_officer", "document_management"); grant(t, c.privacy(), "privacy_officer", "document_management");
        return c;
    }
    private static final byte[] PDF = "%PDF-1.7 synthetic evidence".getBytes(StandardCharsets.ISO_8859_1);
    private DocumentView up(Ctx c, UUID id, byte[] content, String type) { return svc.upload(c.as(c.officer()), id, "case:syn-1", "RESTRICTED", type, LocalDate.now().plusYears(1), content); }

    @Test void uploadQuarantineScanAttachReadAndAuditedAccess() { // CORE-14-T01
        Ctx c = ctx(); UUID id = UUID.randomUUID();
        var d = up(c, id, PDF, "application/pdf");
        assertEquals("QUARANTINED", d.state()); assertEquals(64, d.sha256().length()); assertEquals(PDF.length, d.sizeBytes());
        assertEquals(d, up(c, id, PDF, "application/pdf"), "a retried upload is not stored twice");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.read(c.as(c.officer()), id), "nothing is readable before a clean scan");
        assertEquals(1, denials(c.tenant(), "NOT_SCANNED_CLEAN"));
        assertEquals("CLEAN", svc.scan(c.as(c.officer()), id).state());
        var content = svc.read(c.as(c.privacy()), id);
        assertArrayEquals(PDF, content.bytes()); assertEquals(d.sha256(), content.sha256());
        assertEquals(1, adminCount("select count(*) from doc_access where tenant_id=? and doc_id=?", c.tenant(), id), "every read is recorded");
        assertEquals(1, svc.list(c.as(c.officer()), "case:syn-1").size()); assertEquals(0, svc.list(c.as(c.officer()), "case:other").size());
        var rep = svc.report(c.as(c.privacy())); assertEquals(1L, rep.byState().get("CLEAN")); assertEquals(0, rep.quarantined());
    }

    @Test void maliciousOrMislabelledUploadsAreRefusedInfectionsStayUnreadableAndHoldsPrevail() { // CORE-14-T02
        Ctx c = ctx();
        assertThrows(FoundationExceptions.Rejected.class, () -> up(c, UUID.randomUUID(), "MZ program".getBytes(StandardCharsets.ISO_8859_1), "application/pdf"));
        assertEquals(1, denials(c.tenant(), "EXECUTABLE_CONTENT"));
        assertThrows(FoundationExceptions.Rejected.class, () -> up(c, UUID.randomUUID(), "plain text".getBytes(StandardCharsets.ISO_8859_1), "application/pdf"));
        assertEquals(1, denials(c.tenant(), "CONTENT_TYPE_MISMATCH"));
        assertThrows(IllegalArgumentException.class, () -> up(c, UUID.randomUUID(), PDF, "application/zip"));
        assertEquals(0, svc.list(c.as(c.officer()), null).size(), "nothing refused is stored");
        UUID bad = UUID.randomUUID(); up(c, bad, "X5O!P%@AP EICAR-STANDARD-ANTIVIRUS-TEST-FILE".getBytes(StandardCharsets.ISO_8859_1), "text/plain");
        assertEquals("INFECTED", svc.scan(c.as(c.officer()), bad).state());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.read(c.as(c.privacy()), bad));
        assertEquals(1, svc.report(c.as(c.privacy())).infected());
        // Retention and legal hold.
        UUID id = UUID.randomUUID(); up(c, id, PDF, "application/pdf"); svc.scan(c.as(c.officer()), id);
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.dispose(c.as(c.privacy()), id, "approval:early"), "retention has not expired");
        assertEquals(1, denials(c.tenant(), "RETENTION_NOT_EXPIRED"));
        LocalDate future = LocalDate.now().plusYears(2);
        assertTrue(svc.hold(c.as(c.privacy()), id, true, "legal:case-77").legalHold());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.dispose(c.as(c.privacy()), id, "approval:held", future), "a legal hold prevails even after retention");
        assertEquals(1, denials(c.tenant(), "LEGAL_HOLD"));
        assertFalse(svc.hold(c.as(c.privacy()), id, false, "legal:released").legalHold());
        assertThrows(FoundationExceptions.Denied.class, () -> svc.dispose(principal(c.tenant(), c.privacy(), false), id, "approval:nomfa", future), "disposal needs recent multi-factor authentication");
        var gone = svc.dispose(c.as(c.privacy()), id, "approval:ok", future);
        assertEquals("DISPOSED", gone.state()); assertEquals(gone, svc.dispose(c.as(c.privacy()), id, "approval:ok", future));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.read(c.as(c.privacy()), id), "a disposed document is not readable");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.hold(c.as(c.privacy()), id, true, "legal:late"));
        assertEquals(1, svc.report(c.as(c.privacy())).byState().get("DISPOSED"));
    }

    @Test void replaysConflictsRolesAndTenantIsolation() { // CORE-14-T03
        Ctx a = ctx(), b = ctx(); UUID id = UUID.randomUUID();
        up(a, id, PDF, "application/pdf"); svc.scan(a.as(a.officer()), id);
        assertThrows(FoundationExceptions.Conflict.class, () -> up(a, id, "%PDF-1.7 different".getBytes(StandardCharsets.ISO_8859_1), "application/pdf"));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.detail(b.as(b.officer()), id));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.read(b.as(b.privacy()), id));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.hold(b.as(b.privacy()), id, true, "legal:x"));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.scan(b.as(b.officer()), id));
        assertTrue(svc.list(b.as(b.officer()), null).isEmpty());
        assertThrows(FoundationExceptions.Denied.class, () -> svc.hold(a.as(a.officer()), id, true, "legal:x"), "only the privacy officer places holds");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.upload(a.as(a.privacy()), UUID.randomUUID(), "case:x", "INTERNAL", "application/pdf", LocalDate.now().plusYears(1), PDF), "the privacy officer does not upload");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.read(a.as(subject("none")), id));
        assertTrue(denials(a.tenant(), "NO_ACTIVE_GRANT") >= 1);
    }
}

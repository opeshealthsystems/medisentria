package com.opeshealth.medisentria.foundation;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.operations.BackupRecoveryService;
import com.opeshealth.medisentria.operations.BackupRecoveryService.*;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** CORE-23-T01..T03 against PostgreSQL. Synthetic services, keys and checksums only. */
class BackupRecoveryIntegrationTest extends FoundationTestBase {
    @Autowired BackupRecoveryService svc;

    private record Ctx(UUID tenant, String sre, String sre2, String sec, String auditor) { Principal as(String who) { return principal(tenant, who); } }
    private Ctx ctx() {
        UUID t = UUID.randomUUID();
        Ctx c = new Ctx(t, subject("sre"), subject("sre"), subject("sec"), subject("aud"));
        grant(t, c.sre(), "sre", "backup_recovery"); grant(t, c.sre2(), "sre", "backup_recovery");
        grant(t, c.sec(), "security_admin", "backup_recovery"); grant(t, c.auditor(), "auditor", "backup_recovery");
        return c;
    }
    private static final Instant WM = Instant.now().minus(30, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.SECONDS);
    private BackupView sched(Ctx c, UUID id, String ref) { return svc.schedule(c.as(c.sre()), id, ref, "service:syn-ledger", "cm-yaounde-1", "key:syn-kms-1", WM, "sha256:abc", 120L); }
    private BackupView restored(Ctx c) {
        UUID id = UUID.randomUUID();
        sched(c, id, "backup:syn-" + id.toString().substring(0, 8));
        svc.validate(c.as(c.sec()), id, "sha256:abc", 120L, "evidence:inv");
        Instant end = Instant.now().minusSeconds(60);
        return svc.restore(c.as(c.sre()), id, "isolated:syn-drill", end.minusSeconds(900), end, "evidence:restore");
    }

    @Test void scheduleValidateRestoreExerciseWithRpoRtoReport() { // CORE-23-T01
        Ctx c = ctx();
        UUID id = UUID.randomUUID();
        var s = sched(c, id, "backup:syn-2026-12-11");
        assertEquals("SCHEDULED", s.status()); assertEquals("key:syn-kms-1", s.encryptionKeyRef()); assertNotNull(s.rpoMinutes());
        assertEquals(s, sched(c, id, "backup:syn-2026-12-11"), "replay");
        var v = svc.validate(c.as(c.sec()), id, "sha256:abc", 120L, "evidence:inventory");
        assertEquals("VALIDATED", v.status()); assertEquals(c.sec(), v.validatedBy());
        Instant end = Instant.now().minusSeconds(30).truncatedTo(ChronoUnit.SECONDS);
        var r = svc.restore(c.as(c.sre2()), id, "isolated:syn-dr-site", end.minusSeconds(1200), end, "evidence:restore-log");
        assertEquals("RESTORED", r.status()); assertEquals(20.0, r.rtoMinutes()); assertEquals(end, r.restoreTime()); assertEquals("isolated:syn-dr-site", r.restoreTarget());
        var x = svc.exercise(c.as(c.sec()), id, 5000L, 5000L, true, "evidence:failover-drill");
        assertEquals("PASSED", x.status()); assertEquals(3, x.timeline().size());
        assertEquals(x, svc.detail(c.as(c.auditor()), id));
        assertEquals(1, svc.backups(c.as(c.auditor()), "PASSED", null, null, null).size());
        assertEquals(1, svc.backups(c.as(c.auditor()), null, "SYN-2026", null, null).size());
        assertEquals(0, svc.backups(c.as(c.auditor()), null, null, Instant.now().plusSeconds(3600), null).size());
        var rep = svc.report(c.as(c.auditor()));
        assertEquals(1, rep.backups()); assertEquals(1, rep.passed()); assertEquals(100.0, rep.restoreSuccessRate()); assertEquals(20.0, rep.meanRtoMinutes());
        assertNotNull(rep.meanRpoMinutes()); assertEquals(0, rep.unresolvedExceptions()); assertNotNull(rep.sourceWatermark());
    }

    @Test void approvedStorageIsolatedRestoreAndReplayConsistencyEnforced() { // CORE-23-T02
        Ctx c = ctx();
        // Cameroon-approved storage and encryption are mandatory.
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.schedule(c.as(c.sre()), UUID.randomUUID(), "backup:x1", "service:a", "eu-west-1", "key:k", WM, "sha256:a", 1L));
        assertEquals(1, denials(c.tenant(), "STORAGE_NOT_APPROVED"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.schedule(c.as(c.sre()), UUID.randomUUID(), "backup:x2", "service:a", "cm-douala-1", null, WM, "sha256:a", 1L));
        assertEquals(1, denials(c.tenant(), "UNENCRYPTED_BACKUP"));
        assertEquals(0, adminCount("select count(*) from br_backup where tenant_id=?", c.tenant()), "no side effect");
        // Checksum mismatch quarantines; a quarantined backup cannot be restored; no self-validation.
        UUID bad = UUID.randomUUID();
        sched(c, bad, "backup:bad");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.validate(c.as(c.sre()), bad, "sha256:abc", 120L, "evidence:self"));
        assertEquals(1, denials(c.tenant(), "SELF_VALIDATION"));
        var q = svc.validate(c.as(c.sec()), bad, "sha256:tampered", 120L, "evidence:inv");
        assertEquals("QUARANTINED", q.status()); assertEquals("CHECKSUM_MISMATCH", q.reasonCode());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.restore(c.as(c.sre()), bad, "isolated:x", Instant.now().minusSeconds(600), Instant.now().minusSeconds(60), "evidence:r"));
        assertEquals(1, denials(c.tenant(), "BACKUP_QUARANTINED"));
        // Test restore never overwrites production.
        UUID ok = UUID.randomUUID();
        sched(c, ok, "backup:ok");
        svc.validate(c.as(c.sec()), ok, "sha256:abc", 120L, "evidence:inv");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.restore(c.as(c.sre()), ok, "service:syn-ledger", Instant.now().minusSeconds(600), Instant.now().minusSeconds(60), "evidence:r"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.restore(c.as(c.sre()), ok, "prod:syn-ledger", Instant.now().minusSeconds(600), Instant.now().minusSeconds(60), "evidence:r"));
        assertEquals(2, denials(c.tenant(), "RESTORE_TARGETS_PRODUCTION"));
        assertEquals("VALIDATED", svc.detail(c.as(c.auditor()), ok).status(), "prior state retained");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.restore(principal(c.tenant(), c.sre(), false), ok, "isolated:x", Instant.now().minusSeconds(600), Instant.now().minusSeconds(60), "evidence:r"));
        assertEquals(1, denials(c.tenant(), "STEP_UP_REQUIRED"));
        // Ledger/event replay inconsistency fails the exercise with a clear reason.
        var r = restored(c);
        var f = svc.exercise(c.as(c.sec()), r.backupId(), 5000L, 4998L, true, "evidence:drill");
        assertEquals("FAILED", f.status()); assertEquals("REPLAY_INCONSISTENT", f.reasonCode());
        var r2 = restored(c);
        assertEquals("LEDGER_INCONSISTENT", svc.exercise(c.as(c.sec()), r2.backupId(), 10L, 10L, false, "evidence:drill").reasonCode());
        var rep = svc.report(c.as(c.auditor()));
        assertEquals(0.0, rep.restoreSuccessRate()); assertEquals(3, rep.unresolvedExceptions());
        // Append-only.
        assertThrows(RuntimeException.class, () -> adminSql("delete from br_event where tenant_id=?", c.tenant()));
        assertThrows(RuntimeException.class, () -> adminSql("update br_backup set storage_region='eu-west-1' where tenant_id=?", c.tenant()));
    }

    @Test void replaysConflictsRolesAndTenantIsolation() { // CORE-23-T03
        Ctx a = ctx(), b = ctx();
        UUID id = UUID.randomUUID();
        sched(a, id, "backup:syn-a");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.schedule(a.as(a.sre()), id, "backup:syn-a", "service:syn-ledger", "cm-douala-1", "key:syn-kms-1", WM, "sha256:abc", 120L));
        assertThrows(FoundationExceptions.Rejected.class, () -> sched(a, UUID.randomUUID(), "backup:syn-a"));
        assertEquals(1, denials(a.tenant(), "BACKUP_REF_EXISTS"));
        var v = svc.validate(a.as(a.sec()), id, "sha256:abc", 120L, "evidence:i");
        assertEquals(v, svc.validate(a.as(a.sec()), id, "sha256:abc", 120L, "evidence:i"), "validate replay");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.validate(a.as(a.sre2()), id, "sha256:other", 120L, "evidence:i"));
        Instant end = Instant.now().minusSeconds(60);
        var r = svc.restore(a.as(a.sre2()), id, "isolated:a", end.minusSeconds(60), end, "evidence:r");
        assertEquals(r, svc.restore(a.as(a.sre2()), id, "isolated:a", end.minusSeconds(60), end, "evidence:r"), "restore replay");
        var x = svc.exercise(a.as(a.sec()), id, 7L, 7L, true, "evidence:x");
        assertEquals(x, svc.exercise(a.as(a.sec()), id, 7L, 7L, true, "evidence:x"), "exercise replay");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.exercise(a.as(a.sec()), id, 8L, 8L, true, "evidence:y"));
        // Roles.
        assertThrows(FoundationExceptions.Denied.class, () -> sched(new Ctx(a.tenant(), a.auditor(), a.sre2(), a.sec(), a.auditor()), UUID.randomUUID(), "backup:aud"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.validate(a.as(a.auditor()), id, "sha256:abc", 120L, "evidence:i"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.restore(a.as(a.sec()), id, "isolated:a", end.minusSeconds(60), end, "evidence:r"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.exercise(a.as(a.sre()), id, 7L, 7L, true, "evidence:x"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.backups(a.as(subject("none")), null, null, null, null));
        assertTrue(denials(a.tenant(), "NO_ACTIVE_GRANT") >= 5);
        assertThrows(IllegalArgumentException.class, () -> svc.backups(a.as(a.auditor()), "DELETED", null, null, null));
        // Tenant isolation.
        assertThrows(FoundationExceptions.Missing.class, () -> svc.detail(b.as(b.auditor()), id));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.validate(b.as(b.sec()), id, "sha256:abc", 120L, "evidence:i"));
        assertTrue(svc.backups(b.as(b.auditor()), null, null, null, null).isEmpty());
        var empty = svc.report(b.as(b.auditor()));
        assertEquals(0, empty.backups()); assertNull(empty.restoreSuccessRate(), "missing is never zero"); assertNull(empty.meanRtoMinutes()); assertNull(empty.sourceWatermark());
    }
}

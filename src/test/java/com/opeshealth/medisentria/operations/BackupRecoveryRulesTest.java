package com.opeshealth.medisentria.operations;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.operations.BackupRecoveryService.Event;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class BackupRecoveryRulesTest {
    private static Event e(String s) { return new Event(s, "ev", null, null, null, null, null, null, "x", Instant.now()); }

    @Test void stateIsTheLatestEvent() {
        assertEquals("SCHEDULED", BackupRecoveryService.state(List.of()));
        assertEquals("RESTORED", BackupRecoveryService.state(List.of(e("VALIDATED"), e("RESTORED"))));
    }

    @Test void restoreTargetMustBeIsolatedAndNotTheService() {
        assertTrue(BackupRecoveryService.isolatedTarget("isolated:dr-1", "service:ledger"));
        assertFalse(BackupRecoveryService.isolatedTarget("service:ledger", "service:ledger"));
        assertFalse(BackupRecoveryService.isolatedTarget("isolated:", "service:ledger"));
        assertFalse(BackupRecoveryService.isolatedTarget("prod:ledger", "service:ledger"));
    }

    @Test void minutesAreNullWhenMissing() {
        Instant t = Instant.parse("2026-12-11T10:00:00Z");
        assertEquals(15.0, BackupRecoveryService.minutes(t, t.plusSeconds(900)));
        assertNull(BackupRecoveryService.minutes(null, t));
    }
}

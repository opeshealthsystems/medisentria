package com.opeshealth.medisentria.foundation.tenancy;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.tenancy.TenantLifecycleService.Event;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class TenantLifecycleRulesTest {
    private static Event e(String s) { return new Event(s, null, null, null, null, "x", Instant.now()); }

    @Test void stateIsTheLatestNonAmendmentEvent() {
        assertEquals("REQUESTED", TenantLifecycleService.state(List.of()));
        assertEquals("ACTIVE", TenantLifecycleService.state(List.of(e("VERIFIED"), e("ACTIVE"), e("AMENDED"))));
        assertEquals("SUSPENDED", TenantLifecycleService.state(List.of(e("VERIFIED"), e("ACTIVE"), e("SUSPENDED"), e("AMENDED"))));
    }

    @Test void entitlementsAreValidatedSortedAndDeduplicated() {
        assertEquals(List.of("a", "b"), TenantLifecycleService.entitlements(List.of("b", "a", "b")));
        assertThrows(IllegalArgumentException.class, () -> TenantLifecycleService.entitlements(List.of()));
        assertThrows(IllegalArgumentException.class, () -> TenantLifecycleService.entitlements(null));
        assertThrows(IllegalArgumentException.class, () -> TenantLifecycleService.entitlements(List.of("a,b")));
        assertThrows(IllegalArgumentException.class, () -> TenantLifecycleService.entitlements(List.of("{x}")));
    }
}

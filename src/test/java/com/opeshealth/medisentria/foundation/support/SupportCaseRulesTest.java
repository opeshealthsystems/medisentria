package com.opeshealth.medisentria.foundation.support;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.support.SupportCaseService.Event;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class SupportCaseRulesTest {
    private static Event e(String type, Integer minutes, Instant at) { return new Event(type, null, null, null, "s", minutes, "x", at); }

    @Test void stateAndAccessAreDerivedFromEvents() {
        Instant now = Instant.now();
        assertEquals("OPENED", SupportCaseService.state(List.of()));
        assertEquals("CLASSIFIED", SupportCaseService.state(List.of(e("CLASSIFIED", null, now), e("ACCESS_REQUESTED", 5, now))));
        assertEquals("NONE", SupportCaseService.access(List.of(), now));
        assertEquals("GRANTED", SupportCaseService.access(List.of(e("ACCESS_REQUESTED", 5, now), e("ACCESS_GRANTED", 5, now)), now));
        assertEquals("EXPIRED", SupportCaseService.access(List.of(e("ACCESS_GRANTED", 5, now.minusSeconds(600))), now));
        assertEquals("REVOKED", SupportCaseService.access(List.of(e("ACCESS_GRANTED", 5, now), e("ACCESS_REVOKED", null, now)), now));
    }

    @Test void redactionAndImpersonationGuards() {
        assertTrue(SupportCaseService.looksIdentifying("id 1234567"));
        assertTrue(SupportCaseService.looksIdentifying("mail a.b@example.org"));
        assertFalse(SupportCaseService.looksIdentifying("Export of week 12 failed"));
        assertTrue(SupportCaseService.unrestricted("tenant:*"));
        assertTrue(SupportCaseService.unrestricted("ALL"));
        assertFalse(SupportCaseService.unrestricted("facility:syn-01/dashboard"));
    }
}

package com.opeshealth.medisentria.reporting;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.reporting.Disclosure.Figure;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** MS-01-T01/T02: the disclosure and freshness rules, as pure rules. */
class DisclosureTest {
    private static Figure get(List<Figure> l, String k) { return l.stream().filter(f -> f.key().equals(k)).findFirst().orElseThrow(); }

    @Test void smallCountsAreSuppressedZeroAndMissingAreNeverConfused() {
        Map<String, Long> raw = new LinkedHashMap<>();
        raw.put("MALARIA_CONFIRMED_CASES", 4L); raw.put("MALARIA_DEATHS", 0L); raw.put("IMMUNISATION_PEOPLE", 5L); raw.put("IMMUNISATION_ACTIVE_DOSES", null);
        var out = Disclosure.apply(raw, 5);
        assertEquals("SUPPRESSED", get(out, "MALARIA_CONFIRMED_CASES").status()); assertNull(get(out, "MALARIA_CONFIRMED_CASES").value(), "a suppressed value is not even sent");
        assertEquals("OK", get(out, "MALARIA_DEATHS").status()); assertEquals(0L, get(out, "MALARIA_DEATHS").value(), "a configured zero is a real zero");
        assertEquals("OK", get(out, "IMMUNISATION_PEOPLE").status()); assertEquals(5L, get(out, "IMMUNISATION_PEOPLE").value(), "the threshold itself is publishable");
        assertEquals("NOT_CONFIGURED", get(out, "IMMUNISATION_ACTIVE_DOSES").status()); assertNull(get(out, "IMMUNISATION_ACTIVE_DOSES").value(), "missing is not zero");
    }

    @Test void aSuppressedFigureCannotBeRecoveredBySubtraction() {
        Map<String, Long> raw = new LinkedHashMap<>();
        raw.put("MALARIA_TESTED", 120L); raw.put("MALARIA_TESTED_POSITIVE", 3L);
        raw.put("SURVEILLANCE_NOTIFICATIONS_ON_TIME", 50L); raw.put("SURVEILLANCE_NOTIFICATIONS_OVERDUE", 60L);
        var out = Disclosure.apply(raw, 5);
        assertEquals("SUPPRESSED", get(out, "MALARIA_TESTED_POSITIVE").status());
        assertEquals("SUPPRESSED", get(out, "MALARIA_TESTED").status(), "the total would reveal the suppressed part");
        assertEquals("OK", get(out, "SURVEILLANCE_NOTIFICATIONS_ON_TIME").status(), "an unrelated group is untouched");
        assertEquals("OK", get(out, "SURVEILLANCE_NOTIFICATIONS_OVERDUE").status());
    }

    @Test void silentAndStaleFeedsAreNotMistakenForNoCases() {
        Instant now = Instant.parse("2026-12-09T00:00:00Z");
        assertEquals("NO_DATA", Disclosure.freshness(null, now));
        assertEquals("FRESH", Disclosure.freshness(now.minus(Duration.ofDays(6)), now));
        assertEquals("FRESH", Disclosure.freshness(now.minus(Disclosure.STALE_AFTER), now));
        assertEquals("STALE", Disclosure.freshness(now.minus(Disclosure.STALE_AFTER).minusSeconds(1), now));
    }
}

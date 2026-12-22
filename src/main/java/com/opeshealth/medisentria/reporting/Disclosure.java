package com.opeshealth.medisentria.reporting;

import java.time.Duration;
import java.time.Instant;
import java.util.*;

/**
 * Disclosure controls for aggregate figures, as pure rules so they are testable without a database.
 * 1. A figure that is not configured at its source is NOT_CONFIGURED (never zero).
 * 2. A small non-zero count (below the threshold) is SUPPRESSED.
 * 3. Differencing: where a total and its part are both published, a suppressed one would be recoverable from the other, so the group is suppressed together.
 */
public final class Disclosure {
    private Disclosure() {}
    public static final int DEFAULT_THRESHOLD = 5;
    public static final Duration STALE_AFTER = Duration.ofDays(7);
    /** Figures from which one can be derived by subtracting the other. */
    static final List<List<String>> GROUPS = List.of(
        List.of("MALARIA_TESTED", "MALARIA_TESTED_POSITIVE"),
        List.of("SURVEILLANCE_NOTIFICATIONS_ON_TIME", "SURVEILLANCE_NOTIFICATIONS_OVERDUE"),
        List.of("MORTALITY_DEATHS", "MORTALITY_DEATHS_CAUSE_CODED", "MORTALITY_DEATHS_AWAITING_CODING"),
        List.of("CIVIL_DEATHS_REPORTED", "CIVIL_DEATHS_NOTIFIED", "CIVIL_DEATHS_REGISTERED"),
        List.of("ONE_HEALTH_SIGNALS", "ONE_HEALTH_SIGNALS_VALIDATED", "ONE_HEALTH_SIGNALS_REJECTED", "ONE_HEALTH_SIGNALS_AWAITING_VALIDATION"),
        List.of("CONTACTS", "CONTACTS_ASSIGNED", "CONTACTS_FOLLOWED_UP", "CONTACTS_UNREACHABLE"),
        List.of("CONTACT_ESCALATIONS", "CONTACT_ESCALATIONS_ACKNOWLEDGED"));

    public record Figure(String key, Long value, String status) {}

    public static List<Figure> apply(Map<String, Long> raw, int threshold) {
        Map<String, String> status = new LinkedHashMap<>();
        raw.forEach((k, v) -> status.put(k, v == null ? "NOT_CONFIGURED" : v > 0 && v < threshold ? "SUPPRESSED" : "OK"));
        for (List<String> g : GROUPS) {
            boolean anySuppressed = g.stream().anyMatch(k -> "SUPPRESSED".equals(status.get(k)));
            if (anySuppressed) for (String k : g) if ("OK".equals(status.get(k))) status.put(k, "SUPPRESSED");
        }
        List<Figure> out = new ArrayList<>();
        status.forEach((k, s) -> out.add(new Figure(k, "OK".equals(s) ? raw.get(k) : null, s)));
        return out;
    }

    /** A feed that never delivered is NO_DATA, not "no cases"; one silent for longer than the limit is STALE. */
    public static String freshness(Instant lastReceived, Instant now) { return freshness(lastReceived, now, STALE_AFTER); }

    public static String freshness(Instant lastReceived, Instant now, Duration staleAfter) {
        if (lastReceived == null) return "NO_DATA";
        return Duration.between(lastReceived, now).compareTo(staleAfter) > 0 ? "STALE" : "FRESH";
    }
}

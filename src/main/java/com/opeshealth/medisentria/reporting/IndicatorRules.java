package com.opeshealth.medisentria.reporting;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

/**
 * MS-33 indicator rules as pure functions, testable without a database.
 * 1. A missing, zero or fully excluded denominator (or a missing numerator) is UNDEFINED, never zero and never a percentage.
 * 2. The result is numerator / (denominator minus exclusions) times the scale, rounded to one decimal.
 * 3. Approved disclosure control applies to a snapshot: if the numerator, denominator or an exclusion is a small non-zero count the snapshot is SUPPRESSED and shows no figures.
 */
public final class IndicatorRules {
    private IndicatorRules() {}
    public static final Set<String> SCALES = Set.of("PERCENT", "PER_1000");
    public static final int MAX_EXCLUSIONS = 5;

    public record Result(String status, BigDecimal value) {}
    public record Formula(String key, int version, String numeratorKey, String denominatorKey, List<String> exclusionKeys, String scale, String unit) {}
    public record Fixture(Long numerator, Long denominator, long exclusions, String expectedStatus, BigDecimal expectedValue) {}
    public record Outcome(String status, Long numerator, Long denominator, Long excluded, BigDecimal value) {}

    static long multiplier(String scale) { return "PER_1000".equals(scale) ? 1000 : 100; }

    public static Result compute(String scale, Long numerator, Long denominator, Long excluded) {
        if (numerator == null || denominator == null || excluded == null) return new Result("UNDEFINED", null);
        long effective = denominator - excluded;
        if (effective <= 0) return new Result("UNDEFINED", null);
        return new Result("VALUE", BigDecimal.valueOf(numerator).multiply(BigDecimal.valueOf(multiplier(scale))).divide(BigDecimal.valueOf(effective), 1, RoundingMode.HALF_UP));
    }

    public static boolean passes(String scale, Fixture f) {
        Result r = compute(scale, f.numerator(), f.denominator(), f.exclusions());
        if (!r.status().equals(f.expectedStatus())) return false;
        return r.value() == null ? f.expectedValue() == null : f.expectedValue() != null && r.value().compareTo(f.expectedValue().setScale(1, RoundingMode.HALF_UP)) == 0;
    }

    /** Applies the formula to the governed figures (null = not configured at its source) under the disclosure policy. */
    public static Outcome snapshot(Formula f, Map<String, Long> raw, int threshold) {
        Long num = raw.get(f.numeratorKey()), den = raw.get(f.denominatorKey());
        Long excluded = 0L;
        for (String k : f.exclusionKeys()) { Long v = raw.get(k); if (v == null) { excluded = null; break; } excluded += v; }
        Result r = compute(f.scale(), num, den, excluded);
        if (r.status().equals("UNDEFINED")) return new Outcome("UNDEFINED", null, null, null, null);
        Map<String, Long> shown = new LinkedHashMap<>();
        shown.put(f.numeratorKey(), num); shown.put(f.denominatorKey(), den);
        for (String k : f.exclusionKeys()) shown.put(k, raw.get(k));
        boolean suppressed = Disclosure.apply(shown, threshold).stream().anyMatch(x -> "SUPPRESSED".equals(x.status()));
        if (suppressed) return new Outcome("SUPPRESSED", null, null, null, null);
        return new Outcome("VALUE", num, den, excluded, r.value());
    }

    /** The hash of the formula: same hash, same computation. Any change must be a new version. */
    public static String formulaHash(Formula f) {
        List<String> ex = new ArrayList<>(f.exclusionKeys()); Collections.sort(ex);
        return sha256(f.key() + "|" + f.version() + "|" + f.numeratorKey() + "|" + f.denominatorKey() + "|" + String.join(",", ex) + "|" + f.scale() + "|" + f.unit());
    }
    /** The hash a snapshot was computed under: the formula plus the disclosure policy. */
    public static String snapshotHash(String formulaHash, int threshold) { return sha256(formulaHash + "|threshold=" + threshold + "|groups=" + Disclosure.GROUPS); }

    static String sha256(String s) {
        try { StringBuilder b = new StringBuilder(); for (byte x : MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8))) b.append(String.format("%02x", x)); return b.toString(); }
        catch (Exception e) { throw new IllegalStateException(e); }
    }
}

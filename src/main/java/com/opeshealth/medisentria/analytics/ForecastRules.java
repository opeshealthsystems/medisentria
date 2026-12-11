package com.opeshealth.medisentria.analytics;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;

/** Pure rules for forecasts: storage codec for series, accuracy of past forecasts against what happened, and content hashing. */
public final class ForecastRules {
    private ForecastRules() {}

    /** Values joined by commas; a missing value is an empty field (never zero). */
    public static String encode(List<Double> values) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < values.size(); i++) { if (i > 0) b.append(','); if (values.get(i) != null) b.append(values.get(i).doubleValue()); }
        return b.toString();
    }
    public static List<Double> decode(String text) {
        List<Double> out = new ArrayList<>();
        if (text == null) return out;
        for (String s : text.split(",", -1)) out.add(s.isEmpty() ? null : Double.valueOf(s));
        return out;
    }
    public static long missing(List<Double> values) { return values.stream().filter(x -> x == null).count(); }
    /** Share of periods that have a value, as a percentage with one decimal; null for an empty series (not 0 and not 100). */
    public static Double completenessPercent(List<Double> values) {
        if (values.isEmpty()) return null;
        return Math.round((values.size() - missing(values)) * 1000.0 / values.size()) / 10.0;
    }
    public static boolean finite(List<Double> values) { return values.stream().allMatch(x -> x == null || (!x.isNaN() && !x.isInfinite())); }

    /** Mean absolute error of the point estimates against what was observed. Both lists must be the same, non-zero length. */
    public static double meanAbsoluteError(List<Double> point, List<Double> actual) {
        if (point.size() != actual.size() || point.isEmpty()) throw new IllegalArgumentException("Invalid actuals");
        double s = 0;
        for (int i = 0; i < point.size(); i++) s += Math.abs(point.get(i) - actual.get(i));
        return s / point.size();
    }
    /** Percentage of observed values that fell inside their prediction interval. */
    public static double intervalCoverage(List<Double> lower, List<Double> upper, List<Double> actual) {
        if (lower.size() != actual.size() || upper.size() != actual.size() || actual.isEmpty()) throw new IllegalArgumentException("Invalid actuals");
        int inside = 0;
        for (int i = 0; i < actual.size(); i++) if (actual.get(i) >= lower.get(i) && actual.get(i) <= upper.get(i)) inside++;
        return inside * 100.0 / actual.size();
    }
    /** A model is flagged when its error on past forecasts is above the tolerance approved with it. */
    public static boolean exceedsTolerance(double mae, double tolerance) { return mae > tolerance; }

    public static String sha256(String... parts) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(String.join("\u001f", parts).getBytes(StandardCharsets.UTF_8));
            StringBuilder b = new StringBuilder();
            for (byte x : d) b.append(String.format("%02x", x));
            return b.toString();
        } catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
}

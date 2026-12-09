package com.opeshealth.medisentria.logistics;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;

/**
 * Cold chain rules as pure functions, testable without a database. There is NO built-in temperature range: limits exist only as an approved per-product policy handed in by the caller.
 * 1. A reading from a sensor that is not registered is UNKNOWN, and from one with no calibration valid on the day of the reading is UNCALIBRATED. Both raise an alert and never conclude an excursion.
 * 2. With no approved policy for the product the reading is NOT assessed: stored, but no excursion is concluded.
 * 3. Outside the approved limits is an excursion only once it has lasted the policy's tolerance; before that it is recorded as out of limits within tolerance.
 * 4. The state of an excursion is derived from what people did; nothing here releases, discards or quarantines stock.
 */
public final class ColdChainRules {
    private ColdChainRules() {}

    public static final String UNKNOWN_SENSOR = "ALERT_UNKNOWN_SENSOR", UNCALIBRATED_SENSOR = "ALERT_UNCALIBRATED_SENSOR", NO_POLICY = "NO_APPROVED_POLICY", WITHIN = "WITHIN_LIMITS",
        TOLERATED = "OUT_OF_LIMITS_WITHIN_TOLERANCE", EXCURSION = "EXCURSION";
    public static final String DETECTED = "DETECTED", QUARANTINE_REQUESTED = "QUARANTINE_REQUESTED", QUARANTINED = "QUARANTINED", QUARANTINE_DECLINED = "QUARANTINE_DECLINED",
        RETEST_PENDING = "RETEST_PENDING", RELEASED = "RELEASED", DISCARDED = "DISCARDED", RECONCILED = "RECONCILED";
    public static final Duration SILENT_AFTER = Duration.ofHours(1);

    public enum SensorState { UNKNOWN, UNCALIBRATED, CALIBRATED }
    /** Approved limits for one product. Either bound may be absent (for example a "keep below" product), never both. */
    public record Limits(BigDecimal min, BigDecimal max, int maxMinutesOutside) {}

    public static boolean validLimits(BigDecimal min, BigDecimal max, int maxMinutesOutside) {
        if (min == null && max == null) return false;
        BigDecimal lo = BigDecimal.valueOf(-100), hi = BigDecimal.valueOf(100);
        if (min != null && (min.compareTo(lo) < 0 || min.compareTo(hi) > 0)) return false;
        if (max != null && (max.compareTo(lo) < 0 || max.compareTo(hi) > 0)) return false;
        if (min != null && max != null && min.compareTo(max) >= 0) return false;
        return maxMinutesOutside >= 0 && maxMinutesOutside <= 10080;
    }

    /** calibrationFrom/calibrationUntil describe the calibration covering the reading day, or are null when none does. */
    public static SensorState sensorState(boolean registered, LocalDate observedDay, LocalDate calibrationFrom, LocalDate calibrationUntil) {
        if (!registered) return SensorState.UNKNOWN;
        if (calibrationFrom == null || calibrationUntil == null || observedDay.isBefore(calibrationFrom) || observedDay.isAfter(calibrationUntil)) return SensorState.UNCALIBRATED;
        return SensorState.CALIBRATED;
    }

    /** outsideSince is when the unbroken run of out-of-limit calibrated readings for this sensor and lot began, or null when this reading starts it. */
    public static String assess(SensorState state, Limits limits, BigDecimal reading, Instant observedAt, Instant outsideSince) {
        if (state == SensorState.UNKNOWN) return UNKNOWN_SENSOR;
        if (state == SensorState.UNCALIBRATED) return UNCALIBRATED_SENSOR;
        if (limits == null) return NO_POLICY;
        boolean outside = (limits.min() != null && reading.compareTo(limits.min()) < 0) || (limits.max() != null && reading.compareTo(limits.max()) > 0);
        if (!outside) return WITHIN;
        Instant start = outsideSince == null || outsideSince.isAfter(observedAt) ? observedAt : outsideSince;
        return Duration.between(start, observedAt).compareTo(Duration.ofMinutes(limits.maxMinutesOutside())) >= 0 ? EXCURSION : TOLERATED;
    }

    public static boolean isAlert(String assessment) { return UNKNOWN_SENSOR.equals(assessment) || UNCALIBRATED_SENSOR.equals(assessment); }
    public static boolean continuesOutsideRun(String assessment) { return TOLERATED.equals(assessment) || EXCURSION.equals(assessment); }

    /** quarantine: null, REQUESTED, CONFIRMED or DECLINED (latest request); disposition: null, RELEASE, DISCARD or RETEST (latest). */
    public static String state(String quarantine, String disposition, boolean reconciled) {
        if (reconciled) return RECONCILED;
        if (disposition != null) return switch (disposition) { case "RELEASE" -> RELEASED; case "DISCARD" -> DISCARDED; default -> RETEST_PENDING; };
        if (quarantine == null) return DETECTED;
        return switch (quarantine) { case "REQUESTED" -> QUARANTINE_REQUESTED; case "CONFIRMED" -> QUARANTINED; default -> QUARANTINE_DECLINED; };
    }

    /** A quarantine is open from the request until a final disposition: requested, in force, or waiting for a retest. */
    public static boolean openQuarantine(String state) { return QUARANTINE_REQUESTED.equals(state) || QUARANTINED.equals(state) || RETEST_PENDING.equals(state); }
    public static boolean awaitingDisposition(String state) { return QUARANTINED.equals(state) || RETEST_PENDING.equals(state); }
    public static boolean finalDisposition(String state) { return RELEASED.equals(state) || DISCARDED.equals(state); }

    /** A sensor that never reported is NO_DATA, not "fine"; one silent for longer than the limit is SILENT. */
    public static String freshness(Instant lastReceived, Instant now) {
        if (lastReceived == null) return "NO_DATA";
        return Duration.between(lastReceived, now).compareTo(SILENT_AFTER) > 0 ? "SILENT" : "FRESH";
    }

    /** Whole minutes from detection to the first final disposition; null (not zero) when there is none yet. */
    public static Long minutesToDisposition(Instant detectedAt, Instant finalDispositionAt) {
        if (detectedAt == null || finalDispositionAt == null) return null;
        return Math.max(0, Duration.between(detectedAt, finalDispositionAt).toMinutes());
    }
}

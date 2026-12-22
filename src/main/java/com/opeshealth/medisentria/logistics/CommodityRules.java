package com.opeshealth.medisentria.logistics;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;

/**
 * Medical commodity rules as pure functions, testable without a database. Adapted in concept (not code) from HealthCore pharmacy-inventory: first-expiry-first-out ordering and a stock-health
 * horizon. The ledger is not ported: here the source system's snapshot is the authority and nothing computes a balance from movements.
 * 1. A quantity is normalised only through an approved conversion for that product and unit; otherwise it is stored and NOT counted (UNIT_NOT_APPROVED), never treated as zero.
 * 2. Status precedence: UNIT_NOT_APPROVED, STALE (snapshot older than the freshness window), STOCKOUT, EXPIRED, EXPIRY_RISK, OK.
 * 3. Days of stock is null (missing) when there is no consumption figure; it is never assumed.
 */
public final class CommodityRules {
    private CommodityRules() {}

    public static final String NORMALIZED = "NORMALIZED", UNIT_NOT_APPROVED = "UNIT_NOT_APPROVED";
    public static final String STALE = "STALE", STOCKOUT = "STOCKOUT", EXPIRED = "EXPIRED", EXPIRY_RISK = "EXPIRY_RISK", OK = "OK";
    public static final String UNDERSTOCK = "UNDERSTOCK", ADEQUATE = "ADEQUATE", OVERSTOCK = "OVERSTOCK", UNKNOWN = "UNKNOWN";
    public static final String REQUESTED = "REQUESTED", ACCEPTED = "ACCEPTED", DECLINED = "DECLINED", RECONCILED = "RECONCILED", DISCREPANCY = "DISCREPANCY";
    public static final Duration STALE_AFTER = Duration.ofDays(35);
    public static final int EXPIRY_RISK_DAYS = 90, MIN_DAYS = 30, MAX_DAYS = 180;
    public static final String DEFINITION_VERSION = "commodity-stock-v1";

    /** The windows in force for one organisation; {@link #DEFAULTS} are the values used until another is approved. */
    public record Limits(int staleDays, int expiryRiskDays, int minDays, int maxDays) {}
    public static final Limits DEFAULTS = new Limits((int) STALE_AFTER.toDays(), EXPIRY_RISK_DAYS, MIN_DAYS, MAX_DAYS);

    public static BigDecimal normalize(BigDecimal quantity, BigDecimal factor) {
        if (quantity == null || factor == null) return null;
        return quantity.multiply(factor).setScale(6, RoundingMode.HALF_UP);
    }

    public static Long daysOfStock(BigDecimal baseQuantity, BigDecimal avgDailyUse) {
        if (baseQuantity == null || avgDailyUse == null || avgDailyUse.signum() <= 0) return null;
        return baseQuantity.divide(avgDailyUse, 0, RoundingMode.DOWN).longValue();
    }

    public static String status(String normalization, BigDecimal baseQuantity, Instant observedAt, LocalDate expiry, Long daysOfStock, Instant now) {
        return status(normalization, baseQuantity, observedAt, expiry, daysOfStock, now, DEFAULTS);
    }

    public static String status(String normalization, BigDecimal baseQuantity, Instant observedAt, LocalDate expiry, Long daysOfStock, Instant now, Limits limits) {
        if (!NORMALIZED.equals(normalization)) return UNIT_NOT_APPROVED;
        if (observedAt.isBefore(now.minus(Duration.ofDays(limits.staleDays())))) return STALE;
        if (baseQuantity.signum() == 0) return STOCKOUT;
        LocalDate today = LocalDate.ofInstant(now, java.time.ZoneId.systemDefault());
        if (expiry != null) {
            if (expiry.isBefore(today)) return EXPIRED;
            long toExpiry = ChronoUnit.DAYS.between(today, expiry);
            if (toExpiry <= limits.expiryRiskDays() || (daysOfStock != null && daysOfStock > toExpiry)) return EXPIRY_RISK;
        }
        return OK;
    }

    /** Stock-health horizon (HealthCore concept): below MIN_DAYS is under, above MAX_DAYS is over; unknown when days of stock is missing. */
    public static String health(Long daysOfStock) { return health(daysOfStock, DEFAULTS); }

    public static String health(Long daysOfStock, Limits limits) {
        if (daysOfStock == null) return UNKNOWN;
        return daysOfStock < limits.minDays() ? UNDERSTOCK : daysOfStock > limits.maxDays() ? OVERSTOCK : ADEQUATE;
    }

    /** Receipt reconciles when the received quantity equals the requested one; otherwise it is a discrepancy, never silently adjusted. */
    public static String receipt(BigDecimal requested, BigDecimal received) { return requested.compareTo(received) == 0 ? RECONCILED : DISCREPANCY; }

    public static String redistributionState(String response, String receipt) { return receipt != null ? receipt : response != null ? response : REQUESTED; }

    /** First-expiry-first-out: earliest expiry first, items without an expiry last, then by reference for a stable order. */
    public static <T> List<T> fefo(List<T> items, java.util.function.Function<T, String> ref, java.util.function.Function<T, LocalDate> expiry) {
        return items.stream().sorted(Comparator.comparing(expiry, Comparator.nullsLast(Comparator.<LocalDate>naturalOrder())).thenComparing(ref)).toList();
    }

    /** Median, or null when there is nothing to take it from (missing is not zero). */
    public static Long median(List<Long> values) {
        if (values.isEmpty()) return null;
        List<Long> s = values.stream().sorted().toList();
        int n = s.size();
        return n % 2 == 1 ? s.get(n / 2) : (s.get(n / 2 - 1) + s.get(n / 2)) / 2;
    }
}

package com.opeshealth.medisentria.reporting;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

/**
 * MS-29 pure rules for a map cell, testable without a database.
 * - A rate needs a real (positive) approved denominator; without one it is UNDEFINED, never zero.
 * - An area with no reporting facility linked to it has no numerator: NOT_AVAILABLE, never zero.
 * - A small non-zero count is SUPPRESSED (Disclosure) and so is its rate, because the rate and the denominator would reveal it.
 * - A denominator below the threshold is itself withheld, so the rate is undefined.
 */
public final class MapRules {
    private MapRules() {}
    public static final Set<String> LEVELS = Set.of("REGION", "DISTRICT", "HEALTH_AREA");
    /** Anything that would place a person on a map. Refused outright; the product only maps administrative areas. */
    public static final Set<String> PRECISE_LEVELS = Set.of("POINT", "ADDRESS", "COORDINATES", "RESIDENCE", "HOUSEHOLD", "VILLAGE_POINT");
    public static final Set<String> INDICATORS = Set.of("CASE_SIGNALS_CLASSIFIED");
    public static final long PER = 100_000L;

    public record Cell(String areaCode, String areaName, Long numerator, Long denominator, UUID denominatorRef, BigDecimal ratePer100k, int reportingFacilities, String status) {}

    /** numerator is null when the area has no reporting facility; denominator is null when no approved estimate exists. */
    public static Cell cell(String code, String name, Long numerator, int facilities, Long denominator, UUID denominatorRef, int threshold) {
        Long d = denominator == null || denominator <= 0 || denominator < threshold ? null : denominator;
        UUID ref = d == null ? null : denominatorRef;
        if (numerator == null || facilities == 0) return new Cell(code, name, null, d, ref, null, facilities, "NOT_AVAILABLE");
        if (Disclosure.apply(Map.of(code, numerator), threshold).getFirst().value() == null) return new Cell(code, name, null, d, ref, null, facilities, "SUPPRESSED");
        if (d == null) return new Cell(code, name, numerator, null, null, null, facilities, "UNDEFINED");
        return new Cell(code, name, numerator, d, ref, rate(numerator, d), facilities, "OK");
    }

    public static BigDecimal rate(long numerator, long denominator) {
        return BigDecimal.valueOf(numerator).multiply(BigDecimal.valueOf(PER)).divide(BigDecimal.valueOf(denominator), 2, RoundingMode.HALF_UP);
    }

    /** For every area code, its ancestor (or itself) at the requested level, following parent links; areas with no ancestor at that level are left out. */
    public static Map<String, String> ancestorAtLevel(Map<String, String> parentOf, Map<String, String> levelOf, String level) {
        Map<String, String> out = new HashMap<>();
        for (String code : levelOf.keySet()) {
            String cur = code; int guard = 0;
            while (cur != null && !level.equals(levelOf.get(cur)) && guard++ < 10) cur = parentOf.get(cur);
            if (cur != null && level.equals(levelOf.get(cur))) out.put(code, cur);
        }
        return out;
    }
}

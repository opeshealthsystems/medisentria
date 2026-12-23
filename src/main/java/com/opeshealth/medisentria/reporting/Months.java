package com.opeshealth.medisentria.reporting;

import com.opeshealth.medisentria.foundation.Check;
import java.time.YearMonth;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** Reporting months as text (2026-01), the way every monthly report stores them. */
final class Months {
    static final int MOST = 12;
    private static final Pattern MONTH = Pattern.compile("[0-9]{4}-(0[1-9]|1[0-2])");
    private Months() {}

    static String optional(String v, String field) { return v == null || v.isBlank() ? null : Check.match(v, MONTH, field); }
    /** Refuses a range that ends before it starts. */
    static void between(String first, String last) { if (last.compareTo(first) < 0) throw new IllegalArgumentException("Invalid periodEnd"); }
    /** Every month from first to last, both included; more than a year is refused, not cut off. */
    static List<String> range(String first, String last) {
        between(Check.match(first, MONTH, "period"), Check.match(last, MONTH, "periodEnd"));
        List<String> out = Stream.iterate(YearMonth.parse(first), m -> m.plusMonths(1)).limit(MOST + 1L).takeWhile(m -> !m.isAfter(YearMonth.parse(last))).map(YearMonth::toString).toList();
        if (out.size() > MOST) throw new IllegalArgumentException("Invalid periodEnd");
        return out;
    }
}

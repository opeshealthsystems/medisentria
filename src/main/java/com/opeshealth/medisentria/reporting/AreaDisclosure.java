package com.opeshealth.medisentria.reporting;

import java.util.*;

/**
 * Disclosure controls for roll-ups (a total and the rows it is made of), as pure rules so they are testable without a database.
 * 1. A row or total without data stays NO_DATA (never zero).
 * 2. A small non-zero count (below the threshold) is SUPPRESSED, in rows and in the total.
 * 3. Differencing: a total that is shown together with its rows would reveal a suppressed row (total minus the visible rows) or, for two of them, pin both when
 *    their sum is at an extreme. So whenever any row is suppressed the total is withheld too (LINKED), exactly as the national disclosure rule withholds a whole group.
 */
public final class AreaDisclosure {
    private AreaDisclosure() {}
    public static final String OK = "OK", SUPPRESSED = "SUPPRESSED", LINKED = "LINKED", NO_DATA = "NO_DATA";

    /** A figure after the rules: value is null whenever status is not OK. */
    public record Cell(Long value, String status) {}
    public record Result(Cell total, List<Cell> rows) {}

    public static boolean small(long v, int threshold) { return v > 0 && v < threshold; }

    /** Apply the rules to one metric. {@code rows} and {@code total} use null for "no data". */
    public static Result apply(Long total, List<Long> rows, int threshold) {
        int n = rows.size();
        String[] st = new String[n];
        for (int i = 0; i < n; i++) st[i] = rows.get(i) == null ? NO_DATA : small(rows.get(i), threshold) ? SUPPRESSED : OK;
        String totalStatus = total == null ? NO_DATA : small(total, threshold) ? SUPPRESSED : OK;
        if (OK.equals(totalStatus) && Arrays.stream(st).anyMatch(SUPPRESSED::equals)) totalStatus = LINKED;
        List<Cell> cells = new ArrayList<>();
        for (int i = 0; i < n; i++) cells.add(new Cell(OK.equals(st[i]) ? rows.get(i) : null, st[i]));
        return new Result(new Cell(OK.equals(totalStatus) ? total : null, totalStatus), cells);
    }
}

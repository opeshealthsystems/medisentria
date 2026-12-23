package com.opeshealth.medisentria.foundation;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.Locale;

/**
 * The shared filters of a work list: a period (whole days on the country's clock, both ends included), a status and a text search. Bound from the query parameters from, to, status and search.
 * Bad values are refused (400), never ignored, so a filtered list can not silently show everything. Authorisation and scope stay in each service.
 */
public record ListFilter(String from, String to, String status, String search) {
    public static final ListFilter NONE = new ListFilter(null, null, null, null);

    public ListFilter {
        LocalDate a = day(from, "from"), b = day(to, "to");
        if (a != null && b != null && b.isBefore(a)) throw new IllegalArgumentException("Invalid to");
        status = blank(status) ? null : Check.match(status, Check.CODE, "status");
        search = blank(search) ? null : Check.text(search, 100, "search").toLowerCase(Locale.ROOT);
    }
    private static boolean blank(String v) { return v == null || v.isBlank(); }
    private static LocalDate day(String v, String field) {
        if (blank(v)) return null;
        try { return LocalDate.parse(v); } catch (java.time.format.DateTimeParseException e) { throw new IllegalArgumentException("Invalid " + field); }
    }
    private static Timestamp start(LocalDate d) { return d == null ? null : Timestamp.from(d.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant()); }

    /** Period predicate on one timestamp column (starts with " and "); bind with periodBinds(). */
    public static String period(String column) { return " and (?::timestamptz is null or " + column + ">=?::timestamptz) and (?::timestamptz is null or " + column + "<?::timestamptz) "; }
    public Object[] periodBinds() {
        LocalDate b = day(to, "to");
        Timestamp lo = start(day(from, "from")), hi = start(b == null ? null : b.plusDays(1));
        return new Object[] { lo, lo, hi, hi };
    }
    /** The binds of a statement whose first values are given and whose period predicate comes last. */
    public Object[] binds(Object... first) {
        Object[] period = periodBinds(), out = java.util.Arrays.copyOf(first, first.length + period.length, Object[].class);
        System.arraycopy(period, 0, out, first.length, period.length);
        return out;
    }
    /** True when a row must be built before it can be tested. */
    public boolean scans() { return status != null || search != null; }
    /** Status equals the row's (NONE finds rows without one) and some text contains the search. */
    public boolean keep(String rowStatus, String... texts) {
        if (status != null && !status.equals(rowStatus == null ? "NONE" : rowStatus)) return false;
        if (search == null) return true;
        for (String t : texts) if (t != null && t.toLowerCase(Locale.ROOT).contains(search)) return true;
        return false;
    }
}

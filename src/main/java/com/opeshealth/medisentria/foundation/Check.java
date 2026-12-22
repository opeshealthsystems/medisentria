package com.opeshealth.medisentria.foundation;

import java.util.regex.Pattern;

/** Small input validators. Failures raise IllegalArgumentException, which the API maps to HTTP 400. */
public final class Check {
    private Check() {}
    public static final Pattern OPAQUE = Pattern.compile("[A-Za-z0-9_.:-]{1,255}");
    public static final Pattern REF = Pattern.compile("[A-Za-z0-9_.:/#-]{1,200}");
    public static final Pattern CODE = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_.-]{0,59}");

    public static String match(String value, Pattern pattern, String field) {
        if (value == null || !pattern.matcher(value).matches()) throw new IllegalArgumentException("Invalid " + field);
        return value;
    }
    public static String text(String value, int max, String field) {
        if (value == null || value.isBlank() || value.length() > max) throw new IllegalArgumentException("Invalid " + field);
        return value.trim();
    }
    public static <T> T required(T value, String field) {
        if (value == null) throw new IllegalArgumentException("Missing " + field);
        return value;
    }
    public static String in(String value, java.util.Set<String> allowed, String field) {
        if (value == null || !allowed.contains(value)) throw new IllegalArgumentException("Invalid " + field);
        return value;
    }
    /** A 0-based page number within a sane bound. */
    public static int page(int page) { if (page < 0 || page > 100_000) throw new IllegalArgumentException("Invalid page"); return page; }
    public static String placeholders(int count) { return String.join(",", java.util.Collections.nCopies(count, "?")); }
}

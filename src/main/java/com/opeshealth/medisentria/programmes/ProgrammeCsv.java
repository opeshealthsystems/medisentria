package com.opeshealth.medisentria.programmes;

import java.util.List;

/**
 * Aggregate-only CSV export for programme reports (MS-15..MS-18). Rows come from the already-suppressed report, so a withheld small cell is
 * written as the word SUPPRESSED, never as a number. Values are quoted when needed and cells that start with a formula character are
 * prefixed with an apostrophe so a spreadsheet does not evaluate them.
 */
final class ProgrammeCsv {
    private ProgrammeCsv() {}

    static String of(List<String> header, List<List<Object>> rows) {
        StringBuilder sb = new StringBuilder();
        line(sb, header.stream().map(x -> (Object) x).toList());
        for (List<Object> r : rows) line(sb, r);
        return sb.toString();
    }

    static Object cell(Long value, boolean suppressed) { return suppressed ? "SUPPRESSED" : value; }

    private static void line(StringBuilder sb, List<Object> values) {
        for (int i = 0; i < values.size(); i++) { if (i > 0) sb.append(','); sb.append(escape(values.get(i))); }
        sb.append("\r\n");
    }

    static String escape(Object v) {
        if (v == null) return "";
        String s = v.toString();
        if (!s.isEmpty() && "=+-@\t\r".indexOf(s.charAt(0)) >= 0 && !(v instanceof Number)) s = "'" + s;
        if (s.contains(",") || s.contains("\"") || s.contains("\n") || s.contains("\r")) s = '"' + s.replace("\"", "\"\"") + '"';
        return s;
    }
}

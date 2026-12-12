package com.opeshealth.medisentria.imports;

import java.util.ArrayList;
import java.util.List;

/**
 * Minimal RFC 4180 CSV reading and writing for the import centre. Reading strips a UTF-8 byte-order mark and accepts comma or semicolon
 * separators (French-locale spreadsheets save with semicolons). Writing always adds the byte-order mark (so spreadsheet software opens
 * UTF-8 correctly) and neutralises cells that a spreadsheet would execute as a formula (CSV injection).
 */
public final class ImportCsv {
    private ImportCsv() {}
    public static final String BOM = "﻿";

    /** Parses the whole text into rows of cells. Throws IllegalArgumentException on an unterminated quote. */
    public static List<List<String>> parse(String text) {
        if (text == null) throw new IllegalArgumentException("Missing content");
        if (text.startsWith(BOM)) text = text.substring(1);
        var rows = parse(text, separator(text));
        rows.removeIf(r -> r.stream().allMatch(String::isBlank));
        return rows;
    }

    private static List<List<String>> parse(String text, char sep) {
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false, any = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < text.length() && text.charAt(i + 1) == '"') { cell.append('"'); i++; } else quoted = false;
                } else cell.append(c);
                continue;
            }
            if (c == '"' && cell.isEmpty()) { quoted = true; any = true; }
            else if (c == sep) { row.add(cell.toString()); cell.setLength(0); any = true; }
            else if (c == '\r') { /* handled with \n */ }
            else if (c == '\n') { row.add(cell.toString()); cell.setLength(0); rows.add(row); row = new ArrayList<>(); any = false; }
            else { cell.append(c); any = true; }
        }
        if (quoted) throw new IllegalArgumentException("Invalid CSV quoting");
        if (any || !cell.isEmpty()) { row.add(cell.toString()); rows.add(row); }
        return rows;
    }

    private static char separator(String text) {
        int nl = text.indexOf('\n');
        String first = nl < 0 ? text : text.substring(0, nl);
        long commas = first.chars().filter(ch -> ch == ',').count(), semis = first.chars().filter(ch -> ch == ';').count();
        return semis > commas ? ';' : ',';
    }

    /** A cell made safe for spreadsheets: leading formula characters are prefixed with an apostrophe, then quoted when needed. */
    public static String cell(String value) {
        if (value == null) return "";
        String v = value;
        if (!v.isEmpty() && "=+-@\t\r".indexOf(v.charAt(0)) >= 0 && !v.matches("-?[0-9]+(\\.[0-9]+)?")) v = "'" + v;
        if (v.contains(",") || v.contains(";") || v.contains("\"") || v.contains("\n") || v.contains("\r")) v = "\"" + v.replace("\"", "\"\"") + "\"";
        return v;
    }

    public static String line(List<String> cells) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < cells.size(); i++) { if (i > 0) b.append(','); b.append(cell(cells.get(i))); }
        return b.toString();
    }

    /** Stored form of one staged row: plain CSV quoting without formula neutralisation, so the value round-trips exactly. */
    static String store(List<String> cells) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < cells.size(); i++) {
            if (i > 0) b.append(',');
            String v = cells.get(i) == null ? "" : cells.get(i);
            b.append('"').append(v.replace("\"", "\"\"")).append('"');
        }
        return b.toString();
    }
    static List<String> restore(String line) {
        var rows = parse(line, ',');
        return rows.isEmpty() ? List.of() : rows.getFirst();
    }

    public static String document(List<List<String>> rows) {
        StringBuilder b = new StringBuilder(BOM);
        for (List<String> r : rows) b.append(line(r)).append("\r\n");
        return b.toString();
    }
}

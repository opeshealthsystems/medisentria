package com.opeshealth.medisentria.reporting;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Disclosure-safe CSV export of an already-authorised, already-suppressed module report.
 * The caller must obtain the report through the module service (which enforces the gate, scope and small-cell
 * suppression); this class only re-serialises that same object as a flat "field,value" CSV so no extra data
 * can leak through the export path. Cells are neutralised against spreadsheet formula injection.
 */
public final class ReportCsv {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private ReportCsv() {}

    public static String toCsv(Object report) {
        StringBuilder out = new StringBuilder("field,value\n");
        flatten("", JSON.valueToTree(report), out);
        return out.toString();
    }

    /** The same file, opening with what it is: report name, when and in which time zone it was made, and that it shows the position at that moment. */
    public static String toCsv(Object report, Map<String, String> about) {
        StringBuilder out = new StringBuilder("field,value\n");
        about.forEach((k, v) -> row("about." + k, v, out));
        flatten("", JSON.valueToTree(report), out);
        return out.toString();
    }

    public static ResponseEntity<byte[]> response(String filename, Object report, Map<String, String> about) { return file(filename, toCsv(report, about)); }
    public static ResponseEntity<byte[]> response(String filename, Object report) { return file(filename, toCsv(report)); }
    private static ResponseEntity<byte[]> file(String filename, String csv) {
        if (!filename.matches("[a-z0-9-]{1,60}")) throw new IllegalArgumentException("Invalid export name");
        return ResponseEntity.ok()
            .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + ".csv\"")
            .header(HttpHeaders.CACHE_CONTROL, "no-store")
            .body(csv.getBytes(StandardCharsets.UTF_8));
    }

    private static void flatten(String path, JsonNode n, StringBuilder out) {
        if (n == null || n.isNull()) { row(path, "", out); return; }
        if (n.isObject()) {
            for (Map.Entry<String, JsonNode> e : n.properties()) flatten(path.isEmpty() ? e.getKey() : path + "." + e.getKey(), e.getValue(), out);
        } else if (n.isArray()) {
            if (n.isEmpty()) row(path, "", out);
            for (int i = 0; i < n.size(); i++) flatten(path + "[" + i + "]", n.get(i), out);
        } else row(path, n.asString(), out);
    }

    private static void row(String k, String v, StringBuilder out) { out.append(cell(k)).append(',').append(cell(v)).append('\n'); }

    static String cell(String v) {
        String s = v == null ? "" : v;
        if (!s.isEmpty() && "=+-@\t\r".indexOf(s.charAt(0)) >= 0 && !s.matches("-?\\d+(\\.\\d+)?")) s = "'" + s;
        return "\"" + s.replace("\"", "\"\"") + "\"";
    }
}

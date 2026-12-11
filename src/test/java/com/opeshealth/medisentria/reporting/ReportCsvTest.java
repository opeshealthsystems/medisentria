package com.opeshealth.medisentria.reporting;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Export shape for MS-19..MS-27 report exports: flat, quoted, formula-neutralised. */
class ReportCsvTest {
    record Row(String code, Long count, boolean suppressed) {}
    record Rep(String scope, List<Row> rows, List<String> none) {}

    @Test void flattensNestedReportIntoQuotedFieldValueRows() {
        String csv = ReportCsv.toCsv(new Rep("tenant", List.of(new Row("A\"B", 7L, false), new Row("=cmd()", null, true)), List.of()));
        String[] lines = csv.split("\n");
        assertEquals("field,value", lines[0]);
        assertTrue(csv.contains("\"rows[0].code\",\"A\"\"B\""));
        assertTrue(csv.contains("\"rows[0].count\",\"7\""));
        assertTrue(csv.contains("\"rows[1].code\",\"'=cmd()\""), "formula injection is neutralised");
        assertTrue(csv.contains("\"rows[1].count\",\"\""), "suppressed (null) cells export as empty, never as a value");
        assertTrue(csv.contains("\"none\",\"\""));
    }

    @Test void negativeNumbersAreNotTreatedAsFormulas() { assertEquals("\"-3\"", ReportCsv.cell("-3")); assertEquals("\"'-x\"", ReportCsv.cell("-x")); }

    @Test void responseIsAttachmentWithNoStoreAndSafeName() {
        var r = ReportCsv.response("one-health-report", new Rep("t", List.of(), List.of()));
        assertEquals("attachment; filename=\"one-health-report.csv\"", r.getHeaders().getFirst("Content-Disposition"));
        assertEquals("no-store", r.getHeaders().getCacheControl());
        assertTrue(new String(r.getBody(), StandardCharsets.UTF_8).startsWith("field,value"));
        assertThrows(IllegalArgumentException.class, () -> ReportCsv.response("../x", new Rep("t", List.of(), List.of())));
    }
}

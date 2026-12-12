package com.opeshealth.medisentria.imports;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

class ImportCsvTest {
    @Test void parsesQuotesSemicolonsAndBom() {
        assertEquals(List.of(List.of("a", "b,c", "d\"e"), List.of("1", "", "3")), ImportCsv.parse("﻿a,\"b,c\",\"d\"\"e\"\r\n1,,3\r\n\r\n"));
        assertEquals(List.of(List.of("a", "b"), List.of("1,5", "2")), ImportCsv.parse("a;b\n1,5;2\n"));
        assertThrows(IllegalArgumentException.class, () -> ImportCsv.parse("a\n\"b\n"));
    }
    @Test void neutralisesFormulasAndRoundTripsStoredRows() {
        assertEquals("'=1+1", ImportCsv.cell("=1+1"));
        assertEquals("'@SUM(A1)", ImportCsv.cell("@SUM(A1)"));
        assertEquals("-5", ImportCsv.cell("-5"));
        assertEquals("\"a,b\"", ImportCsv.cell("a,b"));
        List<String> row = List.of("", "x;y", "q\"t", "");
        assertEquals(row, ImportCsv.restore(ImportCsv.store(row)));
    }
    @Test void typeChecks() {
        var col = ImportDatasets.col("d", "D", "D", ImportDatasets.Type.DATE, true, "", "", "");
        assertEquals("REQUIRED", ImportDatasets.typeProblem(col, " "));
        assertEquals("INVALID_DATE", ImportDatasets.typeProblem(col, "31/01/2026"));
        assertNull(ImportDatasets.typeProblem(col, "2026-01-31"));
    }
}

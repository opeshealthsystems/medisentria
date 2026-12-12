package com.opeshealth.medisentria.programmes;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class ProgrammeCsvTest {
    @Test void suppressedCellsStayWithheldAndValuesAreEscaped() {
        String csv = ProgrammeCsv.of(List.of("section", "name", "value"), List.of(
            Arrays.asList("indicator", "SMALL", ProgrammeCsv.cell(null, true)),
            Arrays.asList("indicator", "ZERO", ProgrammeCsv.cell(0L, false)),
            Arrays.asList("summary", "a,b \"q\"", null),
            Arrays.asList("summary", "=cmd()", -3L)));
        assertEquals("section,name,value\r\nindicator,SMALL,SUPPRESSED\r\nindicator,ZERO,0\r\nsummary,\"a,b \"\"q\"\"\",\r\nsummary,'=cmd(),-3\r\n", csv);
    }
}

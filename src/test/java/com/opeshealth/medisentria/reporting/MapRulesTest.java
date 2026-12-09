package com.opeshealth.medisentria.reporting;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class MapRulesTest {
    private static final UUID REF = UUID.randomUUID();

    @Test void rateNeedsARealDenominatorAndIsNeverZeroWhenMissing() {
        var ok = MapRules.cell("A", "Area A", 10L, 2, 50000L, REF, 5);
        assertEquals("OK", ok.status()); assertEquals(0, new BigDecimal("20.00").compareTo(ok.ratePer100k())); assertEquals(REF, ok.denominatorRef());
        var none = MapRules.cell("A", "Area A", 10L, 2, null, null, 5);
        assertEquals("UNDEFINED", none.status()); assertNull(none.ratePer100k()); assertNull(none.denominator());
        assertEquals("UNDEFINED", MapRules.cell("A", "Area A", 10L, 2, 0L, REF, 5).status(), "a zero denominator is treated as missing");
        assertEquals("UNDEFINED", MapRules.cell("A", "Area A", 10L, 2, 3L, REF, 5).status(), "a denominator under the threshold is withheld");
    }

    @Test void noReportingFacilityMeansNotAvailableNotZero() {
        var c = MapRules.cell("A", "Area A", null, 0, 50000L, REF, 5);
        assertEquals("NOT_AVAILABLE", c.status()); assertNull(c.numerator()); assertNull(c.ratePer100k());
        assertEquals("NOT_AVAILABLE", MapRules.cell("A", "Area A", 0L, 0, 50000L, REF, 5).status(), "no facility, so a zero would be invented");
    }

    @Test void smallCountsAreSuppressedWithTheirRateAndZeroIsReal() {
        var s = MapRules.cell("A", "Area A", 4L, 1, 50000L, REF, 5);
        assertEquals("SUPPRESSED", s.status()); assertNull(s.numerator()); assertNull(s.ratePer100k());
        assertEquals("OK", MapRules.cell("A", "Area A", 5L, 1, 50000L, REF, 5).status());
        var z = MapRules.cell("A", "Area A", 0L, 1, 50000L, REF, 5);
        assertEquals("OK", z.status()); assertEquals(0L, z.numerator()); assertEquals(0, BigDecimal.ZERO.compareTo(z.ratePer100k()));
    }

    @Test void areasRollUpThroughParentsToTheRequestedLevel() {
        Map<String, String> level = Map.of("R", "REGION", "D", "DISTRICT", "H", "HEALTH_AREA", "X", "HEALTH_AREA");
        Map<String, String> parent = Map.of("D", "R", "H", "D");
        var up = MapRules.ancestorAtLevel(parent, level, "DISTRICT");
        assertEquals("D", up.get("H")); assertEquals("D", up.get("D")); assertNull(up.get("R")); assertNull(up.get("X"), "an area with no parent at that level is left out");
        assertEquals("R", MapRules.ancestorAtLevel(parent, level, "REGION").get("H"));
    }

    @Test void pointLevelsAreRefused() {
        for (String p : new String[] { "POINT", "ADDRESS", "COORDINATES", "RESIDENCE", "HOUSEHOLD" }) assertTrue(MapRules.PRECISE_LEVELS.contains(p));
        assertFalse(MapRules.LEVELS.contains("POINT"));
    }
}

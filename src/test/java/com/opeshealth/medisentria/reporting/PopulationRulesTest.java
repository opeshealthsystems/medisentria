package com.opeshealth.medisentria.reporting;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.reporting.PopulationRules.Cell;
import java.util.List;
import org.junit.jupiter.api.Test;

/** MS-02 pure rules. */
class PopulationRulesTest {
    private static Cell c(String area, String band, String sex, long pop) { return new Cell(area, band, sex, pop, Math.max(0, pop - 3), pop + 3); }

    @Test void bandsAreParsedAndInvalidOnesRefused() {
        assertArrayEquals(new int[] { 0, 4 }, PopulationRules.range("0-4"));
        assertArrayEquals(new int[] { 65, 150 }, PopulationRules.range("65+"));
        assertTrue(PopulationRules.validBand("all"));
        for (String bad : new String[] { "5-4", "x", "0-200", "", "-3", "1-2-3" }) assertFalse(PopulationRules.validBand(bad), bad);
    }

    @Test void structuralProblemsAreNamed() {
        assertNull(PopulationRules.problem(List.of(c("A", "0-4", "female", 100), c("A", "5-14", "female", 90), c("A", "all", "female", 190), c("A", "0-4", "all", 200))));
        assertEquals("overlap", PopulationRules.problem(List.of(c("A", "0-4", "male", 10), c("A", "3-9", "male", 10))));
        assertNull(PopulationRules.problem(List.of(c("A", "0-4", "male", 10), c("A", "3-9", "female", 10))), "different sex does not overlap");
        assertEquals("duplicate", PopulationRules.problem(List.of(c("A", "0-4", "male", 10), c("A", "0-4", "male", 11))));
        assertEquals("population", PopulationRules.problem(List.of(c("A", "0-4", "male", 0))), "a zero estimate is never stored");
        assertEquals("interval", PopulationRules.problem(List.of(new Cell("A", "0-4", "male", 10, 11, 20))));
        assertEquals("interval", PopulationRules.problem(List.of(new Cell("A", "0-4", "male", 10, 5, 9))));
        assertEquals("sex", PopulationRules.problem(List.of(c("A", "0-4", "other", 10))));
    }

    @Test void smallCellsAndTheTotalsThatWouldRevealThemAreSuppressed() {
        var shown = PopulationRules.disclose(List.of(c("A", "0-4", "female", 3), c("A", "5-14", "female", 400), c("A", "all", "female", 403), c("B", "0-4", "female", 50), c("B", "all", "all", 50)), Disclosure.DEFAULT_THRESHOLD);
        assertTrue(shown.get(0).suppressed()); assertNull(shown.get(0).population()); assertNull(shown.get(0).ciLower());
        assertFalse(shown.get(1).suppressed(), "a large part of the same area stays visible");
        assertTrue(shown.get(2).suppressed(), "the total of an area with a hidden cell is hidden too");
        assertFalse(shown.get(3).suppressed()); assertFalse(shown.get(4).suppressed(), "another area is unaffected");
        assertEquals(400L, shown.get(1).population());
    }

    @Test void staleMeansOlderThanTheLimit() {
        assertFalse(PopulationRules.stale(2021, 2026, 5)); assertTrue(PopulationRules.stale(2020, 2026, 5));
    }

    @Test void hashDoesNotDependOnOrder() {
        var a = c("A", "0-4", "male", 10); var b = c("B", "0-4", "male", 11);
        assertEquals(PopulationRules.contentHash("h", List.of(a, b)), PopulationRules.contentHash("h", List.of(b, a)));
        assertNotEquals(PopulationRules.contentHash("h", List.of(a, b)), PopulationRules.contentHash("h2", List.of(a, b)));
    }
}

package com.opeshealth.medisentria.programmes;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.programmes.ChildHealthRules.Rule;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class ChildHealthRulesTest {
    static final List<Rule> RULES = List.of(new Rule(1, "MUAC", "mm", "TAPE", 6, 59, null, new BigDecimal("115"), "SYN_A"),
        new Rule(2, "MUAC", "mm", "TAPE", 6, 59, new BigDecimal("115"), new BigDecimal("125"), "SYN_B"));

    @Test void ageInCompletedMonths() {
        LocalDate b = LocalDate.of(2024, 1, 31);
        assertEquals(0, ChildHealthRules.ageMonths(b, LocalDate.of(2024, 2, 29)));
        assertEquals(1, ChildHealthRules.ageMonths(b, LocalDate.of(2024, 3, 1)));
        assertEquals(-1, ChildHealthRules.ageMonths(b, LocalDate.of(2023, 12, 1)));
    }

    @Test void evaluatesOnlyMatchingKindUnitMethodAndAge() {
        assertEquals("SYN_A", ChildHealthRules.evaluate(RULES, "MUAC", "mm", "TAPE", 10, new BigDecimal("114.9")).classification());
        assertEquals("SYN_B", ChildHealthRules.evaluate(RULES, "MUAC", "mm", "TAPE", 10, new BigDecimal("115")).classification(), "lower bound inclusive");
        assertEquals(ChildHealthRules.NONE_MET, ChildHealthRules.evaluate(RULES, "MUAC", "mm", "TAPE", 10, new BigDecimal("125")).classification(), "upper bound exclusive");
        assertFalse(ChildHealthRules.evaluate(RULES, "MUAC", "cm", "TAPE", 10, new BigDecimal("11")).applicable(), "no unit conversion");
        assertFalse(ChildHealthRules.evaluate(RULES, "MUAC", "mm", "TAPE", 3, new BigDecimal("100")).applicable(), "outside the approved age range");
        assertFalse(ChildHealthRules.evaluate(RULES, "WEIGHT", "kg", "SCALE", 10, new BigDecimal("8")).applicable());
    }

    @Test void rejectsStructurallyUnsafeRules() {
        assertNull(ChildHealthRules.problem(RULES));
        assertEquals("rules", ChildHealthRules.problem(List.of()));
        assertEquals("unit", ChildHealthRules.problem(List.of(new Rule(1, "MUAC", "kg", "TAPE", 6, 59, null, BigDecimal.ONE, "X_A"))));
        assertEquals("bounds", ChildHealthRules.problem(List.of(new Rule(1, "MUAC", "mm", "TAPE", 6, 59, null, null, "X_A"))));
        assertEquals("ageRange", ChildHealthRules.problem(List.of(new Rule(1, "MUAC", "mm", "TAPE", 60, 6, null, BigDecimal.ONE, "X_A"))));
        assertEquals("classification", ChildHealthRules.problem(List.of(new Rule(1, "MUAC", "mm", "TAPE", 6, 59, null, BigDecimal.ONE, ChildHealthRules.NONE_MET))));
    }

    @Test void smallCellsSuppressedZeroShown() {
        assertEquals(new ChildHealthRules.Cell("X", 0L, false), ChildHealthRules.cell("X", 0));
        assertEquals(new ChildHealthRules.Cell("X", null, true), ChildHealthRules.cell("X", 4));
        assertEquals(new ChildHealthRules.Cell("X", 5L, false), ChildHealthRules.cell("X", 5));
    }
}

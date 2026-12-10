package com.opeshealth.medisentria.reporting;

import static org.junit.jupiter.api.Assertions.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.SortedSet;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

/** MS-32 identifier rules: the 18 categories, as a pure rule list. Synthetic strings only. */
class SafeHarborRulesTest {
    private static SortedSet<Integer> set(Integer... n) { return new TreeSet<>(List.of(n)); }

    @Test void listHasExactlyEighteenNumberedCategories() {
        assertEquals(18, SafeHarborRules.CATEGORIES.size());
        for (int i = 0; i < 18; i++) { assertEquals(i + 1, SafeHarborRules.CATEGORIES.get(i).number()); assertFalse(SafeHarborRules.CATEGORIES.get(i).label().isBlank()); }
        assertEquals(18, SafeHarborRules.CATEGORIES.stream().map(SafeHarborRules.Category::code).distinct().count());
    }

    @Test void everyCategoryIsDetectedInAVariableName() {
        Map<Integer, String> names = Map.ofEntries(Map.entry(1, "patientName"), Map.entry(2, "street_address"), Map.entry(3, "date_of_birth"), Map.entry(4, "PHONE_NUMBER"), Map.entry(5, "faxNumber"), Map.entry(6, "contact_email"),
            Map.entry(7, "national_id"), Map.entry(8, "mrn"), Map.entry(9, "health_plan_number"), Map.entry(10, "bank_account"), Map.entry(11, "licence_number"), Map.entry(12, "licencePlate"), Map.entry(13, "device_serial"),
            Map.entry(14, "profile_url"), Map.entry(15, "client_ip"), Map.entry(16, "fingerprint"), Map.entry(17, "face_photo"), Map.entry(18, "unique_code"));
        assertEquals(18, names.size());
        names.forEach((n, name) -> assertTrue(SafeHarborRules.categoriesInName(name).contains(n), name + " should signal category " + n));
    }

    @Test void governedIndicatorKeysAndAggregateWordsAreNotIdentifiers() {
        for (String k : Indicators.KEYS) assertTrue(SafeHarborRules.categoriesInName(k).isEmpty(), k);
        for (String k : List.of("MALARIA_DEATHS", "positivity_rate", "tested_count", "ageBand", "districtTotal", "year", "period")) assertTrue(SafeHarborRules.categoriesInName(k).isEmpty(), k);
        assertTrue(SafeHarborRules.violations(Indicators.KEYS, List.of("Compare uptake before and after the 2025 campaign in the northern districts.")).isEmpty());
    }

    @Test void freeTextValuesAreDetected() {
        assertEquals(set(6), SafeHarborRules.categoriesInText("write to jane.doe@example.org"));
        assertEquals(set(14), SafeHarborRules.categoriesInText("see https://example.org/patients/7"));
        assertEquals(set(15), SafeHarborRules.categoriesInText("from 10.20.30.40"));
        assertEquals(set(7), SafeHarborRules.categoriesInText("ref 123-45-6789"));
        assertEquals(set(4), SafeHarborRules.categoriesInText("call +237 6 12 34 56 78"));
        assertEquals(set(3), SafeHarborRules.categoriesInText("admitted 2025-03-14"));
        assertEquals(set(3), SafeHarborRules.categoriesInText("a woman aged 93"));
        assertEquals(set(18), SafeHarborRules.categoriesInText("number 1234567890123"));
    }

    @Test void yearsMonthsAndRangesAreAllowed() {
        assertTrue(SafeHarborRules.categoriesInText("2025").isEmpty());
        assertTrue(SafeHarborRules.categoriesInText("between 2025-01 and 2025-06").isEmpty());
        assertTrue(SafeHarborRules.categoriesInText("2025-01 - 2025-06").isEmpty());
        assertTrue(SafeHarborRules.categoriesInText("aged 45 to 60").isEmpty());
        assertTrue(SafeHarborRules.categoriesInText(null).isEmpty());
    }

    @Test void ageOver89IsGeneralisedAndDatesReducedToYear() {
        assertEquals("89", SafeHarborRules.generaliseAge(89)); assertEquals("90+", SafeHarborRules.generaliseAge(90)); assertEquals("90+", SafeHarborRules.generaliseAge(104));
        assertThrows(IllegalArgumentException.class, () -> SafeHarborRules.generaliseAge(-1));
        assertEquals(2024, SafeHarborRules.reduceDateToYear(LocalDate.of(2024, 5, 17)));
    }

    @Test void violationsCombineNamesAndText() {
        assertEquals(set(1, 6), SafeHarborRules.violations(List.of("MALARIA_TESTED", "patient_name"), List.of("contact a@b.org")));
        assertTrue(SafeHarborRules.violations(null, null).isEmpty());
    }
}

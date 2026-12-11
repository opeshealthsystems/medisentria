package com.opeshealth.medisentria.administration;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class LocalisationRulesTest {
    @Test void onlyCameroonJurisdictionIsSupported() {
        assertNull(LocalisationRules.jurisdictionViolation(null, null, null));
        assertNull(LocalisationRules.jurisdictionViolation("CM", "Africa/Douala", "XAF"));
        assertEquals("UNSUPPORTED_JURISDICTION", LocalisationRules.jurisdictionViolation("FR", null, null));
        assertEquals("UNSUPPORTED_TIMEZONE", LocalisationRules.jurisdictionViolation(null, "Europe/Paris", null));
        assertEquals("UNSUPPORTED_TIMEZONE", LocalisationRules.jurisdictionViolation(null, "UTC", null));
        assertEquals("UNSUPPORTED_CURRENCY", LocalisationRules.jurisdictionViolation(null, null, "EUR"));
    }

    @Test void missingTranslationsAreListedNeverFilled() {
        assertEquals(java.util.List.of("a", "c"), LocalisationRules.missingTranslations(Map.of("c", Set.of("fr-CM"), "b", Set.of("en-CM", "fr-CM"), "a", Set.of("en-CM"))));
        assertTrue(LocalisationRules.missingTranslations(Map.of()).isEmpty());
    }

    @Test void xafIsPostedAsWholeFrancs() {
        assertEquals(1500, LocalisationRules.xafPosting(new BigDecimal("1500")));
        assertEquals(1500, LocalisationRules.xafPosting(new BigDecimal("1500.00")));
        assertThrows(IllegalArgumentException.class, () -> LocalisationRules.xafPosting(new BigDecimal("1500.5")), "never rounded");
        assertThrows(IllegalArgumentException.class, () -> LocalisationRules.xafPosting(null));
    }

    @Test void utcInstantsAreDisplayedInDouala() {
        assertEquals("2026-05-20 09:30", LocalisationRules.displayDouala(Instant.parse("2026-05-20T08:30:00Z")));
        assertEquals("2027-01-01 00:15", LocalisationRules.displayDouala(Instant.parse("2026-12-31T23:15:00Z")), "the local date can differ from the UTC date");
        assertNull(LocalisationRules.displayDouala(null));
    }

    @Test void statusAndEditability() {
        assertEquals("DRAFT", LocalisationRules.status(null));
        assertTrue(LocalisationRules.editable("DRAFT")); assertTrue(LocalisationRules.editable("RETURNED"));
        assertFalse(LocalisationRules.editable("SUBMITTED")); assertFalse(LocalisationRules.editable("APPROVED")); assertFalse(LocalisationRules.editable("ACTIVE"));
    }
}

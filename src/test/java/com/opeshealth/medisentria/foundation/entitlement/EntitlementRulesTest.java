package com.opeshealth.medisentria.foundation.entitlement;

import static org.junit.jupiter.api.Assertions.*;

import java.time.LocalDate;
import java.util.Set;
import org.junit.jupiter.api.Test;

class EntitlementRulesTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 11);

    @Test void featureCatalogue() {
        assertNull(EntitlementRules.featureRefusal("api_access"));
        assertEquals("PROTECTED_CHANNEL_NOT_LICENSABLE", EntitlementRules.featureRefusal("statutory_reporting"));
        assertEquals("CLINICAL_BENEFIT_NOT_ENTITLEMENT", EntitlementRules.featureRefusal("patient_coverage"));
        assertThrows(IllegalArgumentException.class, () -> EntitlementRules.featureRefusal("other"));
    }

    @Test void access() {
        Set<String> f = Set.of("api_access");
        LocalDate from = TODAY.minusDays(1), to = TODAY.plusDays(1);
        assertEquals("ALLOWED", EntitlementRules.access("api_access", "ACTIVE", false, from, to, f, TODAY));
        assertEquals("PAYMENT_LAPSED", EntitlementRules.access("api_access", "ACTIVE", true, from, to, f, TODAY));
        assertEquals("OUTSIDE_VALIDITY", EntitlementRules.access("api_access", "ACTIVE", false, from, TODAY.minusDays(1), f, TODAY));
        assertEquals("NOT_ACTIVE", EntitlementRules.access("api_access", "EXPIRED", false, from, to, f, TODAY));
        assertEquals("NO_ENTITLEMENT", EntitlementRules.access("api_access", null, false, null, null, Set.of(), TODAY));
        assertEquals("FEATURE_NOT_INCLUDED", EntitlementRules.access("bulk_export", "ACTIVE", false, from, to, f, TODAY));
        for (String ch : EntitlementRules.PROTECTED) {
            assertEquals("PROTECTED_CHANNEL", EntitlementRules.access(ch, "EXPIRED", true, from, to, Set.of(), TODAY));
            assertEquals("PROTECTED_CHANNEL", EntitlementRules.access(ch, null, false, null, null, Set.of(), TODAY));
        }
        assertTrue(EntitlementRules.allowed("PROTECTED_CHANNEL")); assertFalse(EntitlementRules.allowed("PAYMENT_LAPSED"));
    }

    @Test void expiringWindow() {
        assertTrue(EntitlementRules.expiringWithin(TODAY.plusDays(30), TODAY, 30));
        assertFalse(EntitlementRules.expiringWithin(TODAY.plusDays(31), TODAY, 30));
        assertFalse(EntitlementRules.expiringWithin(null, TODAY, 30));
    }
}

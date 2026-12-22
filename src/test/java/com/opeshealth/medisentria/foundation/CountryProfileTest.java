package com.opeshealth.medisentria.foundation;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.settings.CountryProfile;
import java.util.*;
import org.junit.jupiter.api.Test;

class CountryProfileTest {
    @Test void nothingSetIsTheSpecifiedCameroonProfile() {
        var p = CountryProfile.read(k -> null);
        assertEquals("CM", p.countryCode()); assertEquals("Africa/Douala", p.timezone()); assertEquals("XAF", p.currency());
        assertEquals(List.of("cm-yaounde-1", "cm-douala-1"), p.backupStorageRegions()); assertEquals(CountryProfile.UnverifiedFacility.FLAG, p.unverifiedFacilityNotifications());
        assertEquals("", p.dataControllerName(), "never guessed");
    }
    @Test void anotherCountryIsConfiguredAndNothingCameroonLeaksIntoIt() {
        Map<String, String> env = new HashMap<>(Map.of("MEDISENTRIA_COUNTRY_CODE", "KE", "MEDISENTRIA_COUNTRY_NAME_EN", "Kenya", "MEDISENTRIA_COUNTRY_NAME_FR", "Kenya",
            "MEDISENTRIA_TIMEZONE", "Africa/Nairobi", "MEDISENTRIA_CURRENCY", "KES", "MEDISENTRIA_BACKUP_REGIONS", "ke-nairobi-1", "MEDISENTRIA_DATA_CONTROLLER_NAME", "Example Ltd"));
        var p = CountryProfile.read(env::get);
        assertEquals(List.of("en-KE", "fr-KE"), p.locales()); assertEquals("", p.privacyLawName()); assertEquals("Example Ltd", p.dataControllerName()); assertEquals(2, p.currencyMinorUnits());
        env.remove("MEDISENTRIA_TIMEZONE");
        assertThrows(IllegalStateException.class, () -> CountryProfile.read(env::get), "a new country must state its own time zone");
        env.put("MEDISENTRIA_TIMEZONE", "Mars/Base");
        assertThrows(IllegalStateException.class, () -> CountryProfile.read(env::get));
    }
}

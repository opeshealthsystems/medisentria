package com.opeshealth.medisentria.foundation.settings;

import java.time.ZoneId;
import java.util.*;
import java.util.regex.Pattern;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * The decisions that differ between the countries and buyers this platform is installed for. The operator sets them once per installation
 * (environment variables, docs/release/country-profile.md); they are read at start-up and an unusable value stops the application.
 * With nothing set, the profile is the Cameroon one the product was specified for. Safeguards (audit, tenant separation, no self-approval) are deliberately not here.
 */
@Component
public class CountryProfile {
    public enum UnverifiedFacility { FLAG, BLOCK }

    public record Profile(String countryCode, String countryNameEn, String countryNameFr, String timezone, String currency, int currencyMinorUnits,
                          String dataControllerName, String dataControllerContact, String dataProtectionOfficerContact, String privacyLawName, String privacyAuthorityName,
                          String healthAuthorityName, List<String> backupStorageRegions, UnverifiedFacility unverifiedFacilityNotifications) {
        public List<String> locales() { return List.of("en-" + countryCode, "fr-" + countryCode); }
    }

    private static final String P = "MEDISENTRIA_";
    private static volatile Profile current = read(k -> null);

    public CountryProfile(Environment env) { current = read(env::getProperty); }

    public static Profile current() { return current; }

    public static Profile read(java.util.function.Function<String, String> env) {
        String country = code(env, "COUNTRY_CODE", "CM", "[A-Z]{2}");
        boolean cm = country.equals("CM");
        String currency = code(env, "CURRENCY", cm ? "XAF" : null, "[A-Z]{3}");
        String zone = text(env, "TIMEZONE", cm ? "Africa/Douala" : null, 40);
        if (!ZoneId.getAvailableZoneIds().contains(zone)) throw new IllegalStateException(P + "TIMEZONE is not a known time zone");
        int minor = Integer.parseInt(code(env, "CURRENCY_MINOR_UNITS", cm ? "0" : "2", "[0-4]"));
        if ((currency.equals("XAF") || currency.equals("XOF")) && minor != 0) throw new IllegalStateException(P + "CURRENCY_MINOR_UNITS must be 0 for " + currency);
        List<String> regions = List.of(code(env, "BACKUP_REGIONS", cm ? "cm-yaounde-1,cm-douala-1" : null, "[a-z0-9-]{2,60}(,[a-z0-9-]{2,60})*").split(","));
        String unverified = code(env, "UNVERIFIED_FACILITY_NOTIFICATIONS", "FLAG", "FLAG|BLOCK");
        return new Profile(country, text(env, "COUNTRY_NAME_EN", cm ? "Cameroon" : null, 80), text(env, "COUNTRY_NAME_FR", cm ? "Cameroun" : null, 80), zone, currency, minor,
            text(env, "DATA_CONTROLLER_NAME", "", 200), text(env, "DATA_CONTROLLER_CONTACT", "", 200), text(env, "DPO_CONTACT", "", 200),
            text(env, "PRIVACY_LAW_NAME", cm ? "Law No. 2024/017 on personal data protection" : "", 200), text(env, "PRIVACY_AUTHORITY_NAME", "", 200),
            text(env, "HEALTH_AUTHORITY_NAME", "", 200), regions, UnverifiedFacility.valueOf(unverified));
    }

    private static String text(java.util.function.Function<String, String> env, String key, String fallback, int max) {
        String v = env.apply(P + key);
        if (v == null || v.isBlank()) v = fallback;
        if (v == null) throw new IllegalStateException(P + key + " must be set for this country");
        if (v.length() > max) throw new IllegalStateException(P + key + " is too long");
        return v.trim();
    }

    private static String code(java.util.function.Function<String, String> env, String key, String fallback, String pattern) {
        String v = text(env, key, fallback, 400);
        if (!Pattern.matches(pattern, v)) throw new IllegalStateException(P + key + " is not valid");
        return v;
    }
}

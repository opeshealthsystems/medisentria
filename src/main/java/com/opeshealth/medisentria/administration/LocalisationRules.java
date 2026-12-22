package com.opeshealth.medisentria.administration;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** Pure rules for the national policy release (CORE-24). */
public final class LocalisationRules {
    private LocalisationRules() {}
    private static com.opeshealth.medisentria.foundation.settings.CountryProfile.Profile profile() { return com.opeshealth.medisentria.foundation.settings.CountryProfile.current(); }
    public static String jurisdiction() { return profile().countryCode(); }
    public static String timezone() { return profile().timezone(); }
    public static String currency() { return profile().currency(); }
    public static int currencyMinorUnits() { return profile().currencyMinorUnits(); }
    public static List<String> locales() { return profile().locales(); }
    private static final DateTimeFormatter DISPLAY = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    /** Returns a reason code when the requested setting would switch away from the installation's country profile, otherwise null. Null inputs mean "use the profile value". */
    public static String jurisdictionViolation(String jurisdiction, String timezone, String currency) {
        if (jurisdiction != null && !jurisdiction().equals(jurisdiction)) return "UNSUPPORTED_JURISDICTION";
        if (timezone != null && !timezone().equals(timezone)) return "UNSUPPORTED_TIMEZONE";
        if (currency != null && !currency().equals(currency)) return "UNSUPPORTED_CURRENCY";
        return null;
    }

    /** Keys that lack an English or a French text, sorted. A key present in only one language is missing in the other; nothing is ever filled by fallback. */
    public static List<String> missingTranslations(Map<String, Set<String>> localesByKey) {
        List<String> out = new ArrayList<>();
        for (var e : new TreeMap<>(localesByKey).entrySet()) if (!e.getValue().containsAll(locales())) out.add(e.getKey());
        return out;
    }

    /** XAF has no minor unit: an amount is posted as a whole number of francs. A fractional amount is refused, never rounded. */
    public static long xafPosting(BigDecimal amount) {
        if (amount == null) throw new IllegalArgumentException("Missing amount");
        try { return amount.stripTrailingZeros().longValueExact(); } catch (ArithmeticException e) { throw new IllegalArgumentException("XAF_NOT_INTEGER"); }
    }

    /** Display of a stored UTC instant in Africa/Douala local time. Storage stays UTC. */
    public static String displayDouala(Instant instant) { return instant == null ? null : DISPLAY.format(instant.atZone(ZoneId.of(timezone()))); }

    /** Status from the latest event: DRAFT when none. */
    public static String status(String latestEvent) { return latestEvent == null ? "DRAFT" : latestEvent; }

    /** Labels and calendar days can only change while the release is being drafted or after it was returned. */
    public static boolean editable(String status) { return "DRAFT".equals(status) || "RETURNED".equals(status); }
}

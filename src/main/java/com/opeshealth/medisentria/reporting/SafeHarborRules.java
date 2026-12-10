package com.opeshealth.medisentria.reporting;

import java.util.*;
import java.util.regex.Pattern;

/**
 * MS-32 identifier rules as a pure, documented list. The idea of a "Safe Harbor" list of 18 identifier categories (the HIPAA de-identification method, 45 CFR 164.514(b)(2))
 * is adapted as our own rule set; no HealthCore code is copied. A research request or output that names one of these identifiers, as a variable name or in free text, is refused
 * before it can be approved: this module only ever releases aggregate figures. The matching is deliberately conservative (it refuses on a word, never guesses an intent) and is a
 * first line of control, not a substitute for the governance review. Nothing here touches a database.
 */
public final class SafeHarborRules {
    private SafeHarborRules() {}

    /** One of the 18 categories: a stable number, a code, a plain-language label, single words that signal it and word pairs that signal it together (written "a+b"). */
    public record Category(int number, String code, String label, Set<String> words, List<List<String>> pairs) {}

    private static Category c(int n, String code, String label, Set<String> words, String... pairs) {
        List<List<String>> p = new ArrayList<>();
        for (String x : pairs) p.add(List.of(x.split("\\+")));
        return new Category(n, code, label, words, List.copyOf(p));
    }

    public static final List<Category> CATEGORIES = List.of(
        c(1, "NAMES", "Names", Set.of("name", "names", "firstname", "lastname", "surname", "forename", "fullname", "givenname", "maidenname")),
        c(2, "SMALL_GEOGRAPHY", "Geographic subdivisions smaller than a state or region (street address, city, county, postal code)",
            Set.of("address", "street", "city", "town", "village", "county", "zip", "zipcode", "postcode", "postal", "gps", "latitude", "longitude", "coordinates", "geocode", "household"), "lat+long"),
        c(3, "DATES", "All elements of dates except the year that relate to an individual (birth, admission, discharge, death), and ages over 89",
            Set.of("dob", "birthdate", "birthday", "admitdate", "deathdate", "dod"), "date+birth", "date+admission", "date+admit", "date+discharge", "date+death", "date+visit", "date+onset", "date+service"),
        c(4, "TELEPHONE", "Telephone numbers", Set.of("phone", "telephone", "mobile", "cell", "msisdn", "tel")),
        c(5, "FAX", "Fax numbers", Set.of("fax")),
        c(6, "EMAIL", "Email addresses", Set.of("email", "emailaddress", "mail")),
        c(7, "NATIONAL_ID", "Social security or national identity numbers", Set.of("ssn", "nin", "nhid", "passport", "nationalid", "idcard"), "national+id", "social+security", "identity+number"),
        c(8, "MEDICAL_RECORD_NUMBER", "Medical record numbers", Set.of("mrn"), "medical+record", "patient+number", "hospital+number", "file+number"),
        c(9, "HEALTH_PLAN_NUMBER", "Health plan beneficiary numbers", Set.of("beneficiary", "policyholder", "insurer"), "health+plan", "insurance+number", "policy+number", "member+number"),
        c(10, "ACCOUNT_NUMBER", "Account numbers", Set.of("iban"), "account+number", "bank+account", "card+number"),
        c(11, "LICENCE_NUMBER", "Certificate or licence numbers", Set.of("licence", "license"), "certificate+number", "registration+number"),
        c(12, "VEHICLE", "Vehicle identifiers and licence plate numbers", Set.of("vin", "plate", "numberplate"), "vehicle+id"),
        c(13, "DEVICE_ID", "Device identifiers and serial numbers", Set.of("imei", "serial", "serialnumber", "macaddress", "udi"), "device+id", "device+identifier"),
        c(14, "URL", "Web universal resource locators", Set.of("url", "uri", "website", "weblink", "hyperlink")),
        c(15, "IP_ADDRESS", "Internet protocol address numbers", Set.of("ip", "ipv4", "ipv6", "ipaddress")),
        c(16, "BIOMETRIC", "Biometric identifiers, including finger and voice prints", Set.of("biometric", "fingerprint", "voiceprint", "retina", "iris", "dna", "genome", "genotype"), "finger+print", "voice+print"),
        c(17, "PHOTO", "Full-face photographs and comparable images", Set.of("photo", "photograph", "image", "picture", "selfie", "portrait")),
        c(18, "OTHER_UNIQUE_IDENTIFIER", "Any other unique identifying number, characteristic or code", Set.of("id", "ids", "uuid", "guid", "identifier", "pseudonym", "alias", "nickname", "token", "barcode", "qrcode"), "unique+code", "patient+code"));

    private static final Pattern SPLIT = Pattern.compile("[^a-z0-9]+");
    private static final Pattern CAMEL = Pattern.compile("(?<=[a-z0-9])(?=[A-Z])");

    /** The words of a variable name: split on camel case and any non-alphanumeric character, lower-cased. SURVEILLANCE_SIGNALS and patientName both split. */
    static List<String> words(String name) {
        if (name == null) return List.of();
        List<String> out = new ArrayList<>();
        for (String w : SPLIT.split(CAMEL.matcher(name).replaceAll("_").toLowerCase(Locale.ROOT))) if (!w.isEmpty()) out.add(w);
        return out;
    }

    /** Categories (by number) whose words or word pairs appear in a variable name. Empty means the name signals no identifier. */
    public static SortedSet<Integer> categoriesInName(String variableName) {
        List<String> list = words(variableName);
        Set<String> set = new HashSet<>(list);
        String joined = String.join("", list);
        SortedSet<Integer> hit = new TreeSet<>();
        for (Category cat : CATEGORIES) {
            if (set.stream().anyMatch(cat.words()::contains) || cat.words().contains(joined)) hit.add(cat.number());
            for (List<String> pair : cat.pairs()) if (set.containsAll(pair)) hit.add(cat.number());
        }
        return hit;
    }

    private static final Pattern EMAIL = Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");
    private static final Pattern URL = Pattern.compile("(?i)\\b(https?://|www\\.)\\S+");
    private static final Pattern IPV4 = Pattern.compile("\\b(?:(?:25[0-5]|2[0-4][0-9]|1?[0-9]{1,2})\\.){3}(?:25[0-5]|2[0-4][0-9]|1?[0-9]{1,2})\\b");
    private static final Pattern PHONE = Pattern.compile("(?<![0-9])\\+?[0-9][0-9 ().-]{7,}[0-9](?![0-9])");
    private static final Pattern NATIONAL = Pattern.compile("\\b[0-9]{3}-[0-9]{2}-[0-9]{4}\\b");
    private static final Pattern FULL_DATE = Pattern.compile("\\b([0-9]{4}[-/.](0?[1-9]|1[0-2])[-/.](0?[1-9]|[12][0-9]|3[01])|(0?[1-9]|[12][0-9]|3[01])[-/.](0?[1-9]|1[0-2])[-/.][0-9]{4})\\b");
    private static final Pattern LONG_NUMBER = Pattern.compile("(?<![0-9])[0-9]{9,}(?![0-9])");
    private static final Pattern ELDERLY = Pattern.compile("(?i)\\b(aged?|age of)\\s*(9[0-9]|1[0-9]{2})\\b");

    /** A run of digits and separators with at least 9 digits; a range of months such as "2025-01 - 2025-06" has 12 digits, so it also needs to not look like year-month pairs. */
    private static boolean phoneLike(String text) {
        var m = PHONE.matcher(text);
        while (m.find()) {
            String run = m.group();
            long digits = run.chars().filter(Character::isDigit).count();
            boolean separated = run.startsWith("+") || run.chars().anyMatch(ch -> !Character.isDigit(ch));
            if (digits >= 9 && separated && !YEAR_MONTH_RANGE.matcher(run).matches()) return true;
        }
        return false;
    }
    private static final Pattern YEAR_MONTH_RANGE = Pattern.compile("[0-9]{4}[-/.][0-9]{2}([ -]+[0-9]{4}[-/.][0-9]{2})+");

    /** Categories (by number) whose VALUES appear in free text: an email, URL, IP address, phone or long number, a full calendar date, or an age over 89. Years and months alone are allowed. */
    public static SortedSet<Integer> categoriesInText(String text) {
        SortedSet<Integer> hit = new TreeSet<>();
        if (text == null) return hit;
        if (EMAIL.matcher(text).find()) hit.add(6);
        if (URL.matcher(text).find()) hit.add(14);
        if (IPV4.matcher(text).find()) hit.add(15);
        if (NATIONAL.matcher(text).find()) hit.add(7);
        if (FULL_DATE.matcher(text).find() || ELDERLY.matcher(text).find()) hit.add(3);
        String rest = NATIONAL.matcher(IPV4.matcher(FULL_DATE.matcher(text).replaceAll(" ")).replaceAll(" ")).replaceAll(" ");
        if (phoneLike(rest)) hit.add(4);
        else if (LONG_NUMBER.matcher(rest).find()) hit.add(18);
        return hit;
    }

    /** Every category triggered by the given variable names and free-text fields. Empty means the request names no identifier. */
    public static SortedSet<Integer> violations(Collection<String> variableNames, Collection<String> freeText) {
        SortedSet<Integer> out = new TreeSet<>();
        if (variableNames != null) for (String n : variableNames) out.addAll(categoriesInName(n));
        if (freeText != null) for (String t : freeText) out.addAll(categoriesInText(t));
        return out;
    }

    /** An age above 89 is itself an identifier: it is reported only in the open-ended band 90+. */
    public static String generaliseAge(int years) {
        if (years < 0 || years > 130) throw new IllegalArgumentException("Invalid age");
        return years > 89 ? "90+" : String.valueOf(years);
    }

    /** A date is reduced to its year. */
    public static int reduceDateToYear(java.time.LocalDate date) { return date.getYear(); }
}

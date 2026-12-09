package com.opeshealth.medisentria.reporting;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * MS-02 population rules as pure functions, testable without a database.
 * 1. An age band is "all", "lo-hi" or "lo+"; within one area and sex the listed bands may not overlap (the band "all" and the sex "all" are totals).
 * 2. An estimate is positive and sits inside its own confidence interval; a zero or missing estimate is never a denominator.
 * 3. Disclosure: a cell under the small-count threshold is suppressed, and so is every total of that area, because a total minus the visible parts would give the hidden cell back.
 * 4. An approved version is stale when its reference year is more than N years before the current year.
 */
public final class PopulationRules {
    private PopulationRules() {}
    public static final Set<String> SEXES = Set.of("female", "male", "all");
    public static final String ALL = "all";
    static final Pattern BAND = Pattern.compile("all|([0-9]{1,3})-([0-9]{1,3})|([0-9]{1,3})\\+");
    static final int MAX_AGE = 150;

    public record Cell(String areaCode, String ageBand, String sex, long population, long ciLower, long ciUpper) {}
    public record Shown(String areaCode, String ageBand, String sex, Long population, Long ciLower, Long ciUpper, boolean suppressed) {}

    /** The inclusive age range of a band, or null for "all" or an invalid band. */
    public static int[] range(String band) {
        Matcher m = BAND.matcher(band == null ? "" : band);
        if (!m.matches() || band.equals(ALL)) return null;
        int lo = Integer.parseInt(m.group(1) != null ? m.group(1) : m.group(3));
        int hi = m.group(2) != null ? Integer.parseInt(m.group(2)) : MAX_AGE;
        return lo <= hi && hi <= MAX_AGE ? new int[] { lo, hi } : null;
    }
    public static boolean validBand(String band) { return ALL.equals(band) || range(band) != null; }

    /** The first structural problem (the name of the offending field), or null when the cells are sound. */
    public static String problem(List<Cell> cells) {
        Set<String> seen = new HashSet<>();
        Map<String, List<int[]>> bands = new HashMap<>();
        for (Cell c : cells) {
            if (!validBand(c.ageBand())) return "ageBand";
            if (!SEXES.contains(c.sex())) return "sex";
            if (c.population() < 1) return "population";
            if (c.ciLower() < 0 || c.ciLower() > c.population() || c.ciUpper() < c.population()) return "interval";
            if (!seen.add(c.areaCode() + "|" + c.ageBand() + "|" + c.sex())) return "duplicate";
            int[] r = range(c.ageBand());
            if (r != null) {
                var list = bands.computeIfAbsent(c.areaCode() + "|" + c.sex(), k -> new ArrayList<>());
                for (int[] o : list) if (r[0] <= o[1] && o[0] <= r[1]) return "overlap";
                list.add(r);
            }
        }
        return null;
    }

    public static List<Shown> disclose(List<Cell> cells, int threshold) {
        Set<String> areasWithHidden = new HashSet<>();
        for (Cell c : cells) if (c.population() < threshold) areasWithHidden.add(c.areaCode());
        List<Shown> out = new ArrayList<>();
        for (Cell c : cells) {
            boolean hide = c.population() < threshold || (areasWithHidden.contains(c.areaCode()) && (ALL.equals(c.ageBand()) || ALL.equals(c.sex())));
            out.add(hide ? new Shown(c.areaCode(), c.ageBand(), c.sex(), null, null, null, true) : new Shown(c.areaCode(), c.ageBand(), c.sex(), c.population(), c.ciLower(), c.ciUpper(), false));
        }
        return out;
    }

    public static boolean stale(int referenceYear, int currentYear, int olderThanYears) { return currentYear - referenceYear > olderThanYears; }

    public static String contentHash(String header, List<Cell> cells) {
        List<String> lines = new ArrayList<>();
        for (Cell c : cells) lines.add(String.join("|", c.areaCode(), c.ageBand(), c.sex(), String.valueOf(c.population()), String.valueOf(c.ciLower()), String.valueOf(c.ciUpper())));
        Collections.sort(lines);
        try {
            StringBuilder b = new StringBuilder();
            for (byte x : MessageDigest.getInstance("SHA-256").digest((header + "\n" + String.join("\n", lines)).getBytes(StandardCharsets.UTF_8))) b.append(String.format("%02x", x));
            return b.toString();
        } catch (Exception e) { throw new IllegalStateException(e); }
    }
}

package com.opeshealth.medisentria.programmes;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Period;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Pure rules for child health and nutrition. No clinical threshold lives here: classification thresholds only come from an approved criteria set.
 * The upstream HealthCore chw-homecare iCCM triage is excluded by the binding reuse review (hard-coded paediatric algorithm); nothing of it is copied.
 */
public final class ChildHealthRules {
    private ChildHealthRules() {}
    public static final int SUPPRESSION_THRESHOLD = com.opeshealth.medisentria.reporting.Disclosure.DEFAULT_THRESHOLD;
    public static final String NONE_MET = "NO_CRITERION_MET";
    /** Accepted units per measurement kind. Structural only (no conversion is ever applied): a rule matches only the exact unit it was approved for. */
    public static final Map<String, Set<String>> UNITS = Map.of(
        "WEIGHT", Set.of("kg", "g"),
        "LENGTH_HEIGHT", Set.of("cm"),
        "MUAC", Set.of("mm", "cm"),
        "HEAD_CIRCUMFERENCE", Set.of("cm"),
        "BILATERAL_OEDEMA", Set.of("grade"));

    public record Rule(int lineNo, String measurementCode, String unit, String method, int minAgeMonths, int maxAgeMonths, BigDecimal lowerBound, BigDecimal upperBound, String classification) {}
    public record Outcome(boolean applicable, Integer lineNo, String classification) {}

    /** Completed months between birth and the event; negative when the event precedes birth. */
    public static int ageMonths(LocalDate birth, LocalDate on) {
        if (on.isBefore(birth)) return -1;
        Period p = Period.between(birth, on);
        return p.getYears() * 12 + p.getMonths();
    }

    /**
     * Evaluate one measurement against the approved rules. Only rules for the same kind, unit, method and an age range including the age apply.
     * Not applicable when none apply (the caller refuses: no unvalidated classification). Bounds are lower-inclusive, upper-exclusive.
     */
    public static Outcome evaluate(List<Rule> rules, String code, String unit, String method, int ageMonths, BigDecimal value) {
        List<Rule> applicable = rules.stream().filter(r -> r.measurementCode().equals(code) && r.unit().equals(unit) && r.method().equals(method)
            && ageMonths >= r.minAgeMonths() && ageMonths <= r.maxAgeMonths()).toList();
        if (applicable.isEmpty()) return new Outcome(false, null, null);
        for (Rule r : applicable) {
            boolean lo = r.lowerBound() == null || value.compareTo(r.lowerBound()) >= 0;
            boolean hi = r.upperBound() == null || value.compareTo(r.upperBound()) < 0;
            if (lo && hi) return new Outcome(true, r.lineNo(), r.classification());
        }
        return new Outcome(true, null, NONE_MET);
    }

    /** The first structural problem of a proposed rule list (field name), or null. */
    public static String problem(List<Rule> rules) {
        if (rules == null || rules.isEmpty()) return "rules";
        for (Rule r : rules) {
            if (r.measurementCode() == null || !UNITS.containsKey(r.measurementCode())) return "measurementCode";
            if (!UNITS.get(r.measurementCode()).contains(r.unit())) return "unit";
            if (r.method() == null || !r.method().matches("[A-Z][A-Z0-9_]{1,59}")) return "method";
            if (r.minAgeMonths() < 0 || r.maxAgeMonths() > 216 || r.minAgeMonths() > r.maxAgeMonths()) return "ageRange";
            if (r.lowerBound() == null && r.upperBound() == null) return "bounds";
            if (r.lowerBound() != null && r.upperBound() != null && r.lowerBound().compareTo(r.upperBound()) >= 0) return "bounds";
            if (r.classification() == null || !r.classification().matches("[A-Z][A-Z0-9_]{1,59}") || r.classification().equals(NONE_MET)) return "classification";
        }
        return null;
    }

    public record Cell(String indicator, Long value, boolean suppressed) {}
    /** Small cells (1 to threshold-1) are withheld; zero is a true zero and is shown. */
    public static Cell cell(String name, long value) { return cell(name, value, SUPPRESSION_THRESHOLD); }

    public static Cell cell(String name, long value, int threshold) {
        boolean small = value > 0 && value < threshold;
        return new Cell(name, small ? null : value, small);
    }
}

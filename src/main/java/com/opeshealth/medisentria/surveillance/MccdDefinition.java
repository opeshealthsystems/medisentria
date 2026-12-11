package com.opeshealth.medisentria.surveillance;

import java.util.List;
import java.util.Set;

/**
 * Reference data: the field structure of the WHO international form of medical certificate of cause of death (Part I causal sequence lines a to d with the interval from onset to death,
 * Part II other significant conditions, manner of death, pregnancy status, autopsy). Adapted as definitions only from the structure of the HealthCore crvs-mortuary starter and the public WHO
 * form; no upstream code is used and no custody workflow is imported. The definition is versioned so a certificate can say which structure it follows. It carries no clinical rule.
 */
public final class MccdDefinition {
    private MccdDefinition() {}
    public static final String VERSION = "who-mccd-reference-1";
    public static final Set<String> SECTIONS = Set.of("PART1", "PART2");
    public static final Set<String> UNITS = Set.of("MINUTES", "HOURS", "DAYS", "WEEKS", "MONTHS", "YEARS");
    public static final Set<String> MANNERS = Set.of("DISEASE", "ACCIDENT", "INTENTIONAL_SELF_HARM", "ASSAULT", "LEGAL_INTERVENTION", "WAR", "PENDING_INVESTIGATION", "COULD_NOT_BE_DETERMINED");
    public static final Set<String> PREGNANCY = Set.of("NOT_APPLICABLE", "NOT_PREGNANT", "PREGNANT_AT_DEATH", "WITHIN_42_DAYS", "DAYS_43_TO_1_YEAR", "UNKNOWN");
    public static final Set<String> AUTOPSY = Set.of("NOT_DONE", "DONE_FINDINGS_USED", "DONE_FINDINGS_PENDING", "UNKNOWN");

    public record Field(String section, int lineNo, String key, boolean required, boolean hasInterval) {}
    public record Definition(String version, String source, List<Field> fields, Set<String> manners, Set<String> pregnancy, Set<String> autopsy, Set<String> intervalUnits) {}

    public static Definition definition() {
        return new Definition(VERSION, "WHO medical certificate of cause of death structure; field list adapted as reference data only",
            List.of(new Field("PART1", 1, "immediate_cause", true, true), new Field("PART1", 2, "due_to_antecedent_1", false, true), new Field("PART1", 3, "due_to_antecedent_2", false, true),
                new Field("PART1", 4, "underlying_cause_last_line", false, true), new Field("PART2", 1, "other_significant_condition_1", false, false), new Field("PART2", 2, "other_significant_condition_2", false, false)),
            MANNERS, PREGNANCY, AUTOPSY, UNITS);
    }
}

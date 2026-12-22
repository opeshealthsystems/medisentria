package com.opeshealth.medisentria.surveillance;

import java.util.*;

/**
 * MS-24 mortality rules as pure functions, testable without a database.
 * 1. Death is never assumed from loss to follow-up: a DIED outcome needs death evidence (a facility death record, a medical certificate or a civil registration receipt), and an outcome of
 *    LOST_TO_FOLLOW_UP can only rest on a follow-up attempt log. Discharge outcomes cannot rest on death evidence.
 * 2. The certificate structure (WHO medical certificate of cause of death, Part I lines 1 to 4 in causal order and Part II) is checked, not interpreted: nothing here codes a cause.
 * 3. A cause-of-death code may only come from a code system that is meant for causes of death; the system is taken from the named release, never defaulted.
 * 4. Disclosure for cause counts: a small non-zero cell is suppressed, and when exactly one cell would be hidden the smallest visible cell is hidden too so the total cannot give it back.
 */
public final class MortalityRules {
    private MortalityRules() {}
    public static final Set<String> OUTCOMES = Set.of("DISCHARGED_ALIVE", "TRANSFERRED", "DIED", "LOST_TO_FOLLOW_UP");
    public static final Set<String> DEATH_EVIDENCE = Set.of("FACILITY_DEATH_RECORD", "MEDICAL_CERTIFICATE", "CIVIL_REGISTRATION_RECEIPT");
    public static final Set<String> DISCHARGE_EVIDENCE = Set.of("FACILITY_DISCHARGE_RECORD");
    public static final String FOLLOW_UP_EVIDENCE = "FOLLOW_UP_ATTEMPT_LOG";
    public static final Set<String> EVIDENCE_KINDS = Set.of("FACILITY_DISCHARGE_RECORD", "FACILITY_DEATH_RECORD", "MEDICAL_CERTIFICATE", "CIVIL_REGISTRATION_RECEIPT", FOLLOW_UP_EVIDENCE);
    public static final Set<String> FINDINGS = Set.of("NO_DISCREPANCY", "DISCREPANCY_RESOLVED", "DISCREPANCY_REFERRED");
    /** Code systems that can classify causes of death. Others (LOINC, SNOMED, drugs, vaccines, units) cannot. */
    public static final Set<String> CAUSE_SYSTEMS = Set.of("http://hl7.org/fhir/sid/icd-10", "http://hl7.org/fhir/sid/icd-10-cm", "http://id.who.int/icd/release/11/mms");
    public static final int MAX_CONTRIBUTING = 8;
    public static final int SMALL_CELL = com.opeshealth.medisentria.reporting.Disclosure.DEFAULT_THRESHOLD;

    /** @return null when the outcome and its evidence agree, otherwise the reason code. */
    public static String outcomeProblem(String outcome, String evidenceKind) {
        if (outcome.equals("DIED")) {
            if (FOLLOW_UP_EVIDENCE.equals(evidenceKind)) return "DEATH_NOT_ASSUMED_FROM_LOSS_TO_FOLLOW_UP";
            return DEATH_EVIDENCE.contains(evidenceKind) ? null : "DEATH_EVIDENCE_REQUIRED";
        }
        if (outcome.equals("LOST_TO_FOLLOW_UP")) return FOLLOW_UP_EVIDENCE.equals(evidenceKind) ? null : "LOSS_TO_FOLLOW_UP_NEEDS_ATTEMPT_LOG";
        return DISCHARGE_EVIDENCE.contains(evidenceKind) ? null : "EVIDENCE_DOES_NOT_MATCH_OUTCOME";
    }

    public record Line(String section, int lineNo, String text, Integer intervalValue, String intervalUnit) {}

    /** @return null when acceptable. Part I needs line 1 and no gaps; Part II has no interval; an interval needs both value and a defined unit. */
    public static String certificateProblem(List<Line> lines) {
        if (lines == null || lines.isEmpty() || lines.size() > 8) return "CERTIFICATE_LINES_INVALID";
        Set<String> seen = new HashSet<>();
        int part1 = 0, part2 = 0;
        for (Line l : lines) {
            if (l == null || l.text() == null || l.text().isBlank() || l.text().length() > 300) return "CERTIFICATE_LINES_INVALID";
            if (!MccdDefinition.SECTIONS.contains(l.section()) || l.lineNo() < 1 || l.lineNo() > 4) return "CERTIFICATE_LINES_INVALID";
            if (!seen.add(l.section() + l.lineNo())) return "CERTIFICATE_LINES_INVALID";
            boolean hasValue = l.intervalValue() != null, hasUnit = l.intervalUnit() != null;
            if (hasValue != hasUnit) return "INTERVAL_INCOMPLETE";
            if (hasValue && (l.intervalValue() < 0 || !MccdDefinition.UNITS.contains(l.intervalUnit()))) return "INTERVAL_INVALID";
            if (l.section().equals("PART2")) { part2++; if (hasValue) return "PART2_HAS_NO_INTERVAL"; } else part1++;
        }
        if (part1 == 0) return "IMMEDIATE_CAUSE_REQUIRED";
        for (int i = 1; i <= part1; i++) if (!seen.contains("PART1" + i)) return "PART1_LINES_NOT_CONTIGUOUS";
        for (int i = 1; i <= part2; i++) if (!seen.contains("PART2" + i)) return "PART2_LINES_NOT_CONTIGUOUS";
        return null;
    }

    /** Open exceptions for a record, from its current state only. */
    public static List<String> discrepancies(String outcome, boolean hasCertificate, boolean certificateCoded) {
        List<String> out = new ArrayList<>();
        if ("DIED".equals(outcome) && !hasCertificate) out.add("DEATH_WITHOUT_CERTIFICATE");
        if (hasCertificate && !"DIED".equals(outcome)) out.add("CERTIFICATE_WITHOUT_DEATH_OUTCOME");
        if (hasCertificate && !certificateCoded) out.add("CERTIFICATE_NOT_CODED");
        return out;
    }

    /** Derived stage of a record. REVIEWED needs a review recorded after the last change and no open exception. */
    public static String status(String outcome, boolean hasCertificate, boolean certificateCoded, boolean reviewedAfterLastChange, boolean anyDiscrepancy) {
        if (!"DIED".equals(outcome) && !hasCertificate) return "OUTCOME_RECORDED";
        if (!hasCertificate) return "AWAITING_CERTIFICATE";
        if (!certificateCoded) return "AWAITING_CODING";
        if (reviewedAfterLastChange && !anyDiscrepancy) return "REVIEWED";
        return "CODED";
    }

    /** Small-cell suppression for counts by cause. A value of null means "suppressed". Zero stays zero only when the cell exists; absent cells are not invented. */
    public static Map<String, Long> suppress(Map<String, Long> cells, int threshold) {
        Map<String, Long> out = new TreeMap<>(cells);
        List<String> hidden = new ArrayList<>();
        cells.forEach((k, v) -> { if (v > 0 && v < threshold) hidden.add(k); });
        if (hidden.size() == 1) {
            cells.entrySet().stream().filter(e -> !hidden.contains(e.getKey()) && e.getValue() > 0).min(Comparator.comparing((Map.Entry<String, Long> e) -> e.getValue()).thenComparing(e -> e.getKey())).ifPresent(e -> hidden.add(e.getKey()));
        }
        hidden.forEach(k -> out.put(k, null));
        return out;
    }

    /** Three-character category of an ICD code (for example "A00.1" is "A00"); other systems keep the whole code. */
    public static String category(String systemUri, String code) {
        return systemUri.contains("icd-10") && code.length() >= 3 ? code.substring(0, 3) : code;
    }
}

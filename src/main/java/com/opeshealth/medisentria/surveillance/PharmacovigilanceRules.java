package com.opeshealth.medisentria.surveillance;

import java.util.Set;

/** Small pure rules for MS-23 pharmacovigilance. No I/O, so they are unit tested on their own. */
public final class PharmacovigilanceRules {
    private PharmacovigilanceRules() {}

    public static final Set<String> ADR_FINDINGS = Set.of("CONSISTENT_WITH_MEDICINE", "INDETERMINATE", "COINCIDENTAL", "UNCLASSIFIABLE");
    public static final Set<String> QUALITY_FINDINGS = Set.of("DEFECT_CONFIRMED", "DEFECT_NOT_CONFIRMED", "INCONCLUSIVE");

    /** The reason code when the actor may not assess a report because they submitted or triaged it; null when independent. */
    public static String independenceViolation(String actor, String submitter, String triager) {
        if (actor == null) return "ASSESSOR_REQUIRED";
        if (actor.equals(submitter)) return "ASSESSOR_IS_SUBMITTER";
        if (actor.equals(triager)) return "ASSESSOR_IS_TRIAGER";
        return null;
    }

    /** A signal is raised for review only when the distinct patients reach the approved minimum. It is never a safety conclusion. */
    public static String signalOutcome(int patients, int minPatients) { return patients >= minPatients ? "SIGNAL_FOR_REVIEW" : "BELOW_THRESHOLD"; }

    /** Note that always accompanies an evaluation. */
    public static String signalNote(String outcome) { return outcome.equals("SIGNAL_FOR_REVIEW") ? "SIGNAL_FOR_REVIEW_NOT_A_SAFETY_CONCLUSION" : "BELOW_THRESHOLD_REPORTS_ONLY_NOT_PROOF_OF_SAFETY"; }

    public static boolean findingMatchesType(String reportType, String finding) { return (reportType.equals("ADR") ? ADR_FINDINGS : QUALITY_FINDINGS).contains(finding); }
}

package com.opeshealth.medisentria.surveillance;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class PharmacovigilanceRulesTest {
    @Test void independenceRefusesSubmitterAndTriager() {
        assertEquals("ASSESSOR_IS_SUBMITTER", PharmacovigilanceRules.independenceViolation("a", "a", "b"));
        assertEquals("ASSESSOR_IS_TRIAGER", PharmacovigilanceRules.independenceViolation("b", "a", "b"));
        assertEquals("ASSESSOR_REQUIRED", PharmacovigilanceRules.independenceViolation(null, "a", "b"));
        assertNull(PharmacovigilanceRules.independenceViolation("c", "a", "b"));
        assertNull(PharmacovigilanceRules.independenceViolation("c", "a", null), "no triager yet is not a violation");
    }

    @Test void signalOnlyAtOrAboveThresholdAndNeverASafetyConclusion() {
        assertEquals("BELOW_THRESHOLD", PharmacovigilanceRules.signalOutcome(2, 3));
        assertEquals("SIGNAL_FOR_REVIEW", PharmacovigilanceRules.signalOutcome(3, 3));
        assertEquals("SIGNAL_FOR_REVIEW_NOT_A_SAFETY_CONCLUSION", PharmacovigilanceRules.signalNote("SIGNAL_FOR_REVIEW"));
        assertEquals("BELOW_THRESHOLD_REPORTS_ONLY_NOT_PROOF_OF_SAFETY", PharmacovigilanceRules.signalNote("BELOW_THRESHOLD"));
    }

    @Test void findingsMustFitTheReportType() {
        assertTrue(PharmacovigilanceRules.findingMatchesType("ADR", "COINCIDENTAL"));
        assertFalse(PharmacovigilanceRules.findingMatchesType("ADR", "DEFECT_CONFIRMED"));
        assertTrue(PharmacovigilanceRules.findingMatchesType("QUALITY", "DEFECT_NOT_CONFIRMED"));
        assertFalse(PharmacovigilanceRules.findingMatchesType("QUALITY", "CONSISTENT_WITH_MEDICINE"));
    }
}

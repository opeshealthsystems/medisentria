package com.opeshealth.medisentria.surveillance;

import static com.opeshealth.medisentria.surveillance.MortalityRules.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Pure rules; every figure is a synthetic fixture. */
class MortalityRulesTest {
    @Test void deathNeedsDeathEvidenceAndIsNeverAssumedFromLossToFollowUp() {
        assertNull(outcomeProblem("DIED", "FACILITY_DEATH_RECORD")); assertNull(outcomeProblem("DIED", "MEDICAL_CERTIFICATE")); assertNull(outcomeProblem("DIED", "CIVIL_REGISTRATION_RECEIPT"));
        assertEquals("DEATH_NOT_ASSUMED_FROM_LOSS_TO_FOLLOW_UP", outcomeProblem("DIED", "FOLLOW_UP_ATTEMPT_LOG"));
        assertEquals("DEATH_EVIDENCE_REQUIRED", outcomeProblem("DIED", "FACILITY_DISCHARGE_RECORD"));
        assertNull(outcomeProblem("LOST_TO_FOLLOW_UP", "FOLLOW_UP_ATTEMPT_LOG"));
        assertEquals("LOSS_TO_FOLLOW_UP_NEEDS_ATTEMPT_LOG", outcomeProblem("LOST_TO_FOLLOW_UP", "FACILITY_DEATH_RECORD"));
        assertNull(outcomeProblem("DISCHARGED_ALIVE", "FACILITY_DISCHARGE_RECORD")); assertNull(outcomeProblem("TRANSFERRED", "FACILITY_DISCHARGE_RECORD"));
        assertEquals("EVIDENCE_DOES_NOT_MATCH_OUTCOME", outcomeProblem("DISCHARGED_ALIVE", "FACILITY_DEATH_RECORD"));
    }

    @Test void certificateStructureFollowsTheWhoLayoutWithoutInterpretingAnyCause() {
        Line a = new Line("PART1", 1, "Septic shock", 2, "DAYS"), b = new Line("PART1", 2, "Pneumonia", 5, "DAYS"), p2 = new Line("PART2", 1, "Diabetes", null, null);
        assertNull(certificateProblem(List.of(a))); assertNull(certificateProblem(List.of(a, b, p2)));
        assertEquals("CERTIFICATE_LINES_INVALID", certificateProblem(null)); assertEquals("CERTIFICATE_LINES_INVALID", certificateProblem(List.of()));
        assertEquals("IMMEDIATE_CAUSE_REQUIRED", certificateProblem(List.of(p2)));
        assertEquals("PART1_LINES_NOT_CONTIGUOUS", certificateProblem(List.of(b)));
        assertEquals("PART2_LINES_NOT_CONTIGUOUS", certificateProblem(List.of(a, new Line("PART2", 2, "x", null, null))));
        assertEquals("CERTIFICATE_LINES_INVALID", certificateProblem(List.of(a, a)), "a line number is used once");
        assertEquals("INTERVAL_INCOMPLETE", certificateProblem(List.of(new Line("PART1", 1, "x", 3, null))));
        assertEquals("INTERVAL_INVALID", certificateProblem(List.of(new Line("PART1", 1, "x", -1, "DAYS")))); assertEquals("INTERVAL_INVALID", certificateProblem(List.of(new Line("PART1", 1, "x", 1, "FORTNIGHTS"))));
        assertEquals("PART2_HAS_NO_INTERVAL", certificateProblem(List.of(a, new Line("PART2", 1, "x", 1, "DAYS"))));
        assertEquals("CERTIFICATE_LINES_INVALID", certificateProblem(List.of(new Line("PART1", 1, " ", null, null)))); assertEquals("CERTIFICATE_LINES_INVALID", certificateProblem(List.of(new Line("PART3", 1, "x", null, null))));
    }

    @Test void exceptionsAndStageComeFromTheCurrentStateOnly() {
        assertEquals(List.of("DEATH_WITHOUT_CERTIFICATE"), discrepancies("DIED", false, false));
        assertEquals(List.of("CERTIFICATE_NOT_CODED"), discrepancies("DIED", true, false));
        assertEquals(List.of("CERTIFICATE_WITHOUT_DEATH_OUTCOME", "CERTIFICATE_NOT_CODED"), discrepancies("DISCHARGED_ALIVE", true, false));
        assertEquals(List.of(), discrepancies("DIED", true, true)); assertEquals(List.of(), discrepancies("LOST_TO_FOLLOW_UP", false, false));
        assertEquals("OUTCOME_RECORDED", status("LOST_TO_FOLLOW_UP", false, false, false, false));
        assertEquals("AWAITING_CERTIFICATE", status("DIED", false, false, false, true)); assertEquals("AWAITING_CODING", status("DIED", true, false, false, true));
        assertEquals("CODED", status("DIED", true, true, false, false)); assertEquals("CODED", status("DIED", true, true, true, true), "an open exception blocks REVIEWED");
        assertEquals("REVIEWED", status("DIED", true, true, true, false));
    }

    @Test void onlyCauseOfDeathSystemsAreAcceptedAndIcdCategoriesAreThreeCharacters() {
        assertTrue(CAUSE_SYSTEMS.contains("http://hl7.org/fhir/sid/icd-10")); assertTrue(CAUSE_SYSTEMS.contains("http://id.who.int/icd/release/11/mms"));
        assertFalse(CAUSE_SYSTEMS.contains("http://loinc.org")); assertFalse(CAUSE_SYSTEMS.contains("http://snomed.info/sct"));
        assertEquals("A41", category("http://hl7.org/fhir/sid/icd-10", "A41.9")); assertEquals("1A00", category("http://id.who.int/icd/release/11/mms", "1A00"));
    }

    @Test void smallCellsAreSuppressedAndAHiddenCellCannotBeRecoveredFromTheTotal() {
        assertEquals(Map.of("A41", 9L, "B50", 12L), suppress(Map.of("A41", 9L, "B50", 12L), 5));
        var one = suppress(Map.of("A41", 2L, "B50", 12L, "J18", 7L), 5);
        assertNull(one.get("A41")); assertNull(one.get("J18"), "the smallest visible cell is hidden as well"); assertEquals(12L, one.get("B50"));
        var two = suppress(Map.of("A41", 2L, "B50", 3L, "J18", 40L), 5);
        assertNull(two.get("A41")); assertNull(two.get("B50")); assertEquals(40L, two.get("J18"));
        assertNull(suppress(Map.of("A41", 1L), 5).get("A41"));
        assertEquals(0L, suppress(Map.of("A41", 0L, "B50", 9L), 5).get("A41"), "a real zero stays zero");
    }
}

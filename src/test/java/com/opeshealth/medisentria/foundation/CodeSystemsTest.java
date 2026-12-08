package com.opeshealth.medisentria.foundation;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.terminology.CodeSystems;
import org.junit.jupiter.api.Test;

/** Unit tests for the adapted HealthCore code-format rules and the added edition guard. No database needed. */
class CodeSystemsTest {
    @Test void acceptsWellFormedCodes() {
        assertNull(CodeSystems.problem(CodeSystems.ICD10_WHO, "WHO_ICD10", "B50.9"));
        assertNull(CodeSystems.problem(CodeSystems.ICD10_WHO, "WHO_ICD10", "A00"));
        assertNull(CodeSystems.problem(CodeSystems.LOINC, "STANDARD", "718-7"));
        assertNull(CodeSystems.problem(CodeSystems.SNOMED, "STANDARD", "61462000"));
        assertNull(CodeSystems.problem(CodeSystems.CVX, "STANDARD", "19"));
        assertNull(CodeSystems.problem(CodeSystems.ICD10_CM, "ICD10_CM", "S52.521A"));
    }
    @Test void rejectsMissingUnknownAndConflatedSystems() {
        assertEquals("MISSING_OR_UNKNOWN_CODE_SYSTEM", CodeSystems.problem(null, "STANDARD", "718-7"));
        assertEquals("MISSING_OR_UNKNOWN_CODE_SYSTEM", CodeSystems.problem("urn:unknown", "STANDARD", "718-7"));
        assertEquals("CODE_SYSTEM_EDITION_CONFLATION", CodeSystems.problem(CodeSystems.ICD10_WHO, "ICD10_CM", "B50.9"));
        assertEquals("CODE_SYSTEM_EDITION_CONFLATION", CodeSystems.problem(CodeSystems.ICD10_CM, "WHO_ICD10", "B50.9"));
        assertEquals("CODE_SYSTEM_EDITION_CONFLATION", CodeSystems.problem(CodeSystems.ICD10_WHO, "WHO_ICD10", "S52.521A"));
    }
    @Test void rejectsMalformedCodes() {
        assertEquals("INVALID_CODE_FORMAT", CodeSystems.problem(CodeSystems.LOINC, "STANDARD", "7187"));
        assertEquals("INVALID_CODE_FORMAT", CodeSystems.problem(CodeSystems.ICD10_WHO, "WHO_ICD10", "U07.1X"));
        assertEquals("INVALID_CODE_FORMAT", CodeSystems.problem(CodeSystems.SNOMED, "STANDARD", null));
    }
}

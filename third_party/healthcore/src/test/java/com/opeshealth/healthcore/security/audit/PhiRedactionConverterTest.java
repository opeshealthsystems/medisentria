package com.opeshealth.healthcore.security.audit;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

/** MEDISENTRIA-authored tests for the verbatim upstream converter (no upstream test exists). */
class PhiRedactionConverterTest {
    @Test void redactsBearerTokenEmailAndMrn() {
        String out = PhiRedactionConverter.redact(
            "Authorization: Bearer aaa.bbb.ccc contact jane.doe@example.org mrn=AB-12345");
        assertFalse(out.contains("aaa.bbb.ccc"));
        assertFalse(out.contains("jane.doe@example.org"));
        assertFalse(out.contains("AB-12345"));
        assertTrue(out.contains("[REDACTED_JWT]"));
        assertTrue(out.contains("[REDACTED_EMAIL]"));
        assertTrue(out.contains("[REDACTED_MRN]"));
    }
    @Test void redactsCameroonPhoneNumber() {
        String out = PhiRedactionConverter.redact("call +237 677 123 456 now");
        assertFalse(out.contains("677 123 456"));
        assertTrue(out.contains("[REDACTED_PHONE]"));
    }
    @Test void nullAndBlankPassThrough() {
        assertNull(PhiRedactionConverter.redact(null));
        assertEquals(" ", PhiRedactionConverter.redact(" "));
    }
    @Test void plainOperationalTextIsUnchanged() {
        assertEquals("geography version published", PhiRedactionConverter.redact("geography version published"));
    }
}

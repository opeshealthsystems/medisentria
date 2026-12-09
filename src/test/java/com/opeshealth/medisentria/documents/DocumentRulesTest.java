package com.opeshealth.medisentria.documents;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

/** CORE-14: a file must be what it says it is, on a short allow-list, and never an executable. */
class DocumentRulesTest {
    private static byte[] b(String s) { return s.getBytes(StandardCharsets.ISO_8859_1); }

    @Test void genuineFilesPass() {
        assertNull(DocumentRules.check("application/pdf", b("%PDF-1.7 synthetic")));
        assertNull(DocumentRules.check("image/png", new byte[] { (byte) 0x89, 'P', 'N', 'G', 1, 2, 3 }));
        assertNull(DocumentRules.check("image/jpeg", new byte[] { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0 }));
        assertNull(DocumentRules.check("text/plain", b("plain synthetic note")));
    }

    @Test void disguisedOrDangerousFilesAreRefused() {
        assertEquals("EXECUTABLE_CONTENT", DocumentRules.check("application/pdf", b("MZ\u0090\u0000 windows program")), "a program renamed as a PDF");
        assertEquals("EXECUTABLE_CONTENT", DocumentRules.check("text/plain", new byte[] { 0x7F, 'E', 'L', 'F', 2 }));
        assertEquals("EXECUTABLE_CONTENT", DocumentRules.check("text/plain", b("#!/bin/sh\nrm -rf /")));
        assertEquals("CONTENT_TYPE_MISMATCH", DocumentRules.check("application/pdf", b("not really a pdf")));
        assertEquals("CONTENT_TYPE_MISMATCH", DocumentRules.check("image/png", new byte[] { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF }), "a JPEG labelled as PNG");
        assertEquals("CONTENT_TYPE_MISMATCH", DocumentRules.check("text/plain", new byte[] { 'a', 0, 'b' }), "binary labelled as text");
        assertEquals("CONTENT_TYPE_NOT_ALLOWED", DocumentRules.check("application/zip", b("PK\u0003\u0004")));
        assertEquals("EMPTY_FILE", DocumentRules.check("application/pdf", new byte[0]));
        assertEquals("FILE_TOO_LARGE", DocumentRules.check("text/plain", new byte[DocumentRules.MAX_BYTES + 1]));
    }
}

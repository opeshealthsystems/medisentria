package com.opeshealth.medisentria.documents;

import java.nio.charset.StandardCharsets;
import org.springframework.stereotype.Component;

/** TEST scanner, not a real antivirus: flags only the standard EICAR test string. */
@Component
class MockDocumentScanner implements DocumentScanner {
    private static final String EICAR = "EICAR-STANDARD-ANTIVIRUS-TEST-FILE";
    @Override public boolean infected(byte[] content) { return new String(content, StandardCharsets.ISO_8859_1).contains(EICAR); }
}

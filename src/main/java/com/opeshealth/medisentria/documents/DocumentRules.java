package com.opeshealth.medisentria.documents;

import java.util.Map;

/** Pure content checks: a file must be what it claims to be, from a short allow-list, and never an executable. */
public final class DocumentRules {
    private DocumentRules() {}
    public static final int MAX_BYTES = 1_048_576;
    static final Map<String, byte[]> MAGIC = Map.of("application/pdf", new byte[] { '%', 'P', 'D', 'F', '-' }, "image/png", new byte[] { (byte) 0x89, 'P', 'N', 'G' }, "image/jpeg", new byte[] { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF });

    private static boolean startsWith(byte[] b, byte[] p) { if (b.length < p.length) return false; for (int i = 0; i < p.length; i++) if (b[i] != p[i]) return false; return true; }

    /** Returns the first problem with an upload, or null. */
    public static String check(String contentType, byte[] content) {
        if (content == null || content.length == 0) return "EMPTY_FILE";
        if (content.length > MAX_BYTES) return "FILE_TOO_LARGE";
        if (startsWith(content, new byte[] { 'M', 'Z' }) || startsWith(content, new byte[] { 0x7F, 'E', 'L', 'F' }) || startsWith(content, new byte[] { '#', '!' }) || startsWith(content, new byte[] { (byte) 0xCA, (byte) 0xFE, (byte) 0xBA, (byte) 0xBE })) return "EXECUTABLE_CONTENT";
        if (contentType.equals("text/plain")) { for (byte x : content) if (x == 0) return "CONTENT_TYPE_MISMATCH"; return null; }
        byte[] magic = MAGIC.get(contentType);
        if (magic == null) return "CONTENT_TYPE_NOT_ALLOWED";
        return startsWith(content, magic) ? null : "CONTENT_TYPE_MISMATCH";
    }
}

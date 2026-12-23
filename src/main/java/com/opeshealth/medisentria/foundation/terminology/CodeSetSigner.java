package com.opeshealth.medisentria.foundation.terminology;

import com.opeshealth.medisentria.foundation.SigningKey;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Who signs code-set releases (docs/release/code-set-signing.md). off: nobody. platform: this server, with the configured key. external: another body holds the private key and this server
 * only checks. Anything incomplete, unusable or contradictory stops start-up.
 */
@Component
public class CodeSetSigner {
    public enum Mode { OFF, PLATFORM, EXTERNAL }
    private static final String WHAT = "code-set releases";
    private final Mode mode;
    private final SigningKey key;

    CodeSetSigner(@Value("${app.code-sets.signing.mode:}") String mode, @Value("${app.code-sets.signing.private-key-file:}") String privateFile, @Value("${app.code-sets.signing.public-key-file:}") String publicFile) {
        boolean secret = !privateFile.isBlank(), open = !publicFile.isBlank();
        switch (mode.trim()) {
            case "", "off" -> {
                if (secret || open) throw new IllegalStateException("Signing of " + WHAT + " is off, but a key file is set: choose platform or external, or remove the key files");
                this.mode = Mode.OFF; key = null;
            }
            case "platform" -> {
                if (!secret || !open) throw new IllegalStateException("Signing of " + WHAT + " by the platform needs the private key file and the public key file");
                this.mode = Mode.PLATFORM; key = SigningKey.pair(WHAT, privateFile, publicFile);
            }
            case "external" -> {
                if (!open) throw new IllegalStateException("External signing of " + WHAT + " needs the public key file");
                if (secret) throw new IllegalStateException("With external signing of " + WHAT + " the private key must not be on this server: remove its setting");
                this.mode = Mode.EXTERNAL; key = SigningKey.checking(WHAT, publicFile);
            }
            default -> throw new IllegalStateException("Signing of " + WHAT + " must be off, platform or external");
        }
    }
    Mode mode() { return mode; }
    /** Null when signing is off. */
    SigningKey key() { return key; }

    /**
     * The file that is signed. It names the organisation and the release, so a signature cannot be moved to another one, and holds the digest of every code and mapping.
     * Text from people is escaped, so it can never add a line.
     */
    static byte[] statement(UUID tenant, TerminologyService.ReleaseView r) {
        return ("MEDISENTRIA code set release, format 1\norganisation: " + tenant + "\nrelease: " + r.releaseId() + "\nsystem: " + r.systemUri() + "\nversion: " + line(r.version()) + "\nedition: " + line(r.edition())
            + "\nlicence: " + line(r.sourceLicence()) + "\ncontent-sha256: " + r.contentSha256() + "\n").getBytes(StandardCharsets.UTF_8);
    }
    private static String line(String s) {
        var out = new StringBuilder();
        for (char c : s.toCharArray()) { if (c == '\\' || Character.isISOControl(c) || c == '\u2028' || c == '\u2029') out.append(String.format("\\u%04x", (int) c)); else out.append(c); }
        return out.toString();
    }
}

package com.opeshealth.medisentria.programmes;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.*;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * The key that signs vaccination certificates (docs/release/vaccination-certificates.md). Off unless the operator sets both key files and the issuing organisation; anything unusable stops
 * start-up. Only a test stage exists: every certificate carries a claim from WHO's development range and a country code no country has, so no other system can take it for a real one.
 */
@Component
public class CertificateSigner {
    private final UUID tenant;
    private final PrivateKey secret;
    private final byte[] open, kid;

    CertificateSigner(@Value("${app.certificates.tenant-id:}") String tenantId, @Value("${app.certificates.signing-key-file:}") String keyFile, @Value("${app.certificates.public-key-file:}") String publicFile) {
        if (tenantId.isBlank() && keyFile.isBlank() && publicFile.isBlank()) { tenant = null; secret = null; open = null; kid = null; return; }
        if (tenantId.isBlank() || keyFile.isBlank() || publicFile.isBlank()) throw new IllegalStateException("Vaccination certificates need the issuing organisation, the signing key file and the public key file together");
        try {
            tenant = UUID.fromString(tenantId.trim());
            KeyFactory ec = KeyFactory.getInstance("EC");
            secret = ec.generatePrivate(new PKCS8EncodedKeySpec(pem(keyFile, "PRIVATE KEY")));
            PublicKey pub = ec.generatePublic(new X509EncodedKeySpec(pem(publicFile, "PUBLIC KEY")));
            if (((ECPrivateKey) secret).getParams().getOrder().bitLength() != 256 || ((ECPublicKey) pub).getParams().getOrder().bitLength() != 256) throw new IllegalStateException("The certificate key must be P-256");
            open = pub.getEncoded(); kid = Arrays.copyOf(MessageDigest.getInstance("SHA-256").digest(open), 8);
            byte[] probe = "probe".getBytes();
            Signature check = Signature.getInstance("SHA256withECDSAinP1363Format"); check.initVerify(pub); check.update(probe);
            if (!check.verify(sign(probe))) throw new IllegalStateException("The certificate signing key and public key do not belong together");
        } catch (GeneralSecurityException | java.io.IOException | IllegalArgumentException ex) { throw new IllegalStateException("The vaccination certificate keys cannot be used", ex); }
    }
    private static byte[] pem(String file, String kind) throws java.io.IOException {
        String text = Files.readString(Path.of(file.trim()));
        String begin = "-----BEGIN " + kind + "-----", end = "-----END " + kind + "-----";
        if (!text.contains(begin) || !text.contains(end)) throw new IllegalStateException("Expected a PEM file with a " + kind.toLowerCase(java.util.Locale.ROOT));
        return Base64.getMimeDecoder().decode(text.substring(text.indexOf(begin) + begin.length(), text.indexOf(end)));
    }
    final byte[] sign(byte[] content) {
        try { Signature s = Signature.getInstance("SHA256withECDSAinP1363Format"); s.initSign(secret); s.update(content); return s.sign(); }
        catch (GeneralSecurityException ex) { throw new IllegalStateException(ex); }
    }
    boolean configured() { return tenant != null; }
    boolean issuesFor(UUID t) { return tenant != null && tenant.equals(t); }
    UUID tenant() { return tenant; }
    byte[] kid() { return kid.clone(); }
    String keyId() { return HexFormat.of().formatHex(kid); }
    String publicKey() { return Base64.getEncoder().encodeToString(open); }
}

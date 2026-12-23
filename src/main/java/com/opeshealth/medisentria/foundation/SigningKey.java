package com.opeshealth.medisentria.foundation;

import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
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

/**
 * One P-256 key read from PEM files, for signing (ES256) or only for checking. The one place that reads signing keys: vaccination certificates and code-set releases both use it.
 * A file that cannot be used, or two halves that do not belong together, is an IllegalStateException, which stops start-up.
 */
public final class SigningKey {
    private static final String RAW = "SHA256withECDSAinP1363Format", DER = "SHA256withECDSA";
    private final PrivateKey secret;
    private final PublicKey open;

    private SigningKey(PrivateKey secret, PublicKey open) { this.secret = secret; this.open = open; }

    /** @param what the key in words, for the message at start-up */
    public static SigningKey pair(String what, String privateFile, String publicFile) {
        SigningKey checking = checking(what, publicFile);
        try {
            PrivateKey secret = KeyFactory.getInstance("EC").generatePrivate(new PKCS8EncodedKeySpec(pem(privateFile, "PRIVATE KEY")));
            if (((ECPrivateKey) secret).getParams().getOrder().bitLength() != 256) throw new IllegalStateException("The key for " + what + " must be P-256");
            SigningKey both = new SigningKey(secret, checking.open);
            byte[] probe = "probe".getBytes(java.nio.charset.StandardCharsets.UTF_8);
            if (!both.verifies(probe, both.sign(probe))) throw new IllegalStateException("The signing key and the public key for " + what + " do not belong together");
            return both;
        } catch (GeneralSecurityException | java.io.IOException | IllegalArgumentException ex) { throw unusable(what, ex); }
    }
    /** A key that can only check: the private half is held elsewhere. */
    public static SigningKey checking(String what, String publicFile) {
        try { return of(what, pem(publicFile, "PUBLIC KEY")); } catch (java.io.IOException | IllegalArgumentException ex) { throw unusable(what, ex); }
    }
    /** From the text {@link #publicKey()} gives. */
    public static SigningKey stored(String publicKey) { return of("a stored signature", Base64.getDecoder().decode(publicKey)); }
    private static SigningKey of(String what, byte[] encoded) {
        try {
            PublicKey pub = KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(encoded));
            if (((ECPublicKey) pub).getParams().getOrder().bitLength() != 256) throw new IllegalStateException("The key for " + what + " must be P-256");
            return new SigningKey(null, pub);
        } catch (GeneralSecurityException ex) { throw unusable(what, ex); }
    }
    private static IllegalStateException unusable(String what, Exception ex) { return new IllegalStateException("The keys for " + what + " cannot be used", ex); }
    private static byte[] pem(String file, String kind) throws java.io.IOException {
        String text = Files.readString(Path.of(file.trim()));
        String begin = "-----BEGIN " + kind + "-----", end = "-----END " + kind + "-----";
        if (!text.contains(begin) || !text.contains(end)) throw new IllegalStateException("Expected a PEM file with a " + kind.toLowerCase(java.util.Locale.ROOT));
        return Base64.getMimeDecoder().decode(text.substring(text.indexOf(begin) + begin.length(), text.indexOf(end)));
    }

    /** ES256 as COSE and JOSE write it: r and s, 32 bytes each. */
    public byte[] sign(byte[] content) {
        if (secret == null) throw new IllegalStateException("This key can only check signatures");
        try { Signature s = Signature.getInstance(RAW); s.initSign(secret); s.update(content); return s.sign(); }
        catch (GeneralSecurityException ex) { throw new IllegalStateException(ex); }
    }
    /** Accepts both ways of writing a signature: r and s, or the DER form that openssl writes. */
    public boolean verifies(byte[] content, byte[] signature) { return (signature.length == 64 && verifies(RAW, content, signature)) || verifies(DER, content, signature); }
    private boolean verifies(String form, byte[] content, byte[] signature) {
        try { Signature s = Signature.getInstance(form); s.initVerify(open); s.update(content); return s.verify(signature); }
        catch (SignatureException ex) { return false; } // not a signature at all
        catch (GeneralSecurityException ex) { throw new IllegalStateException(ex); }
    }
    /** The DER form of r and s, which openssl can check. */
    public static byte[] der(byte[] raw) {
        var body = new ByteArrayOutputStream();
        for (int i = 0; i < 2; i++) { byte[] n = new BigInteger(1, Arrays.copyOfRange(raw, i * 32, i * 32 + 32)).toByteArray(); body.write(2); body.write(n.length); body.writeBytes(n); }
        var out = new ByteArrayOutputStream(); out.write(0x30); out.write(body.size()); out.writeBytes(body.toByteArray());
        return out.toByteArray();
    }
    /** The first 8 bytes of the SHA-256 of the public key. */
    public byte[] kid() {
        try { return Arrays.copyOf(MessageDigest.getInstance("SHA-256").digest(open.getEncoded()), 8); } catch (NoSuchAlgorithmException ex) { throw new IllegalStateException(ex); }
    }
    public String keyId() { return HexFormat.of().formatHex(kid()); }
    public String publicKey() { return Base64.getEncoder().encodeToString(open.getEncoded()); }
}

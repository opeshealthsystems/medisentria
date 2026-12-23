package com.opeshealth.medisentria.foundation;

import java.nio.file.*;
import java.security.*;
import java.security.spec.ECGenParameterSpec;
import java.util.Base64;

/** Throw-away P-256 keys in PEM files, made for each run. */
public record TestKeys(KeyPair pair, String privateFile, String publicFile) {
    public static TestKeys make() { return make("secp256r1"); }
    public static TestKeys make(String curve) {
        try {
            var g = KeyPairGenerator.getInstance("EC"); g.initialize(new ECGenParameterSpec(curve)); var k = g.generateKeyPair(); Path dir = Files.createTempDirectory("keys"); var m = Base64.getMimeEncoder();
            Path secret = dir.resolve("key.pem"), open = dir.resolve("pub.pem");
            Files.writeString(secret, "-----BEGIN PRIVATE KEY-----\n" + m.encodeToString(k.getPrivate().getEncoded()) + "\n-----END PRIVATE KEY-----\n");
            Files.writeString(open, "-----BEGIN PUBLIC KEY-----\n" + m.encodeToString(k.getPublic().getEncoded()) + "\n-----END PUBLIC KEY-----\n");
            return new TestKeys(k, secret.toString(), open.toString());
        } catch (Exception ex) { throw new IllegalStateException(ex); }
    }
    /** As another body signs a file with its own software: DER, as openssl writes it, or r and s. */
    public byte[] sign(byte[] content, String algorithm) {
        try { var s = Signature.getInstance(algorithm); s.initSign(pair.getPrivate()); s.update(content); return s.sign(); } catch (GeneralSecurityException ex) { throw new IllegalStateException(ex); }
    }
}

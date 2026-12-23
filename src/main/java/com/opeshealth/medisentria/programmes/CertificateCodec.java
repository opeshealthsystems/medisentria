package com.opeshealth.medisentria.programmes;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.zip.Deflater;

/**
 * The WHO health certificate container (HCERT 1.1.1): CBOR, one COSE signature, zlib, base45 and the prefix "HC1:". Only what issuing needs; reading and checking happen in the browser
 * of whoever checks. Text is normalised (NFC) as the specification asks.
 */
final class CertificateCodec {
    private CertificateCodec() {}
    private static final String BASE45 = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ $%*+-./:";

    static byte[] cbor(Object o) { var out = new ByteArrayOutputStream(); write(out, o); return out.toByteArray(); }
    private static void head(ByteArrayOutputStream out, int major, long n) {
        int m = major << 5;
        if (n < 24) out.write(m | (int) n);
        else if (n < 0x100) { out.write(m | 24); out.write((int) n); }
        else if (n < 0x10000) { out.write(m | 25); bytes(out, n, 2); }
        else if (n < 0x100000000L) { out.write(m | 26); bytes(out, n, 4); }
        else { out.write(m | 27); bytes(out, n, 8); }
    }
    private static void bytes(ByteArrayOutputStream out, long n, int count) { for (int i = count - 1; i >= 0; i--) out.write((int) (n >>> (8 * i)) & 0xff); }
    private static void write(ByteArrayOutputStream out, Object o) {
        switch (o) {
            case Integer i -> write(out, i.longValue());
            case Long n -> { if (n >= 0) head(out, 0, n); else head(out, 1, -1 - n); }
            case byte[] b -> { head(out, 2, b.length); out.writeBytes(b); }
            case String s -> { byte[] b = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFC).getBytes(StandardCharsets.UTF_8); head(out, 3, b.length); out.writeBytes(b); }
            case List<?> l -> { head(out, 4, l.size()); l.forEach(x -> write(out, x)); }
            case Map<?, ?> m -> { head(out, 5, m.size()); m.forEach((k, v) -> { write(out, k); write(out, v); }); }
            default -> throw new IllegalArgumentException("Unsupported value");
        }
    }

    interface Signer { byte[] sign(byte[] content); }
    /** The text of the QR code for these claims. kid travels in the protected header; the signature is raw r and s, as COSE wants it. */
    static String encode(Map<?, ?> claims, byte[] kid, Signer signer) {
        var header = new java.util.LinkedHashMap<Integer, Object>(); header.put(1, -7); header.put(4, kid);
        byte[] guarded = cbor(header), payload = cbor(claims);
        byte[] signature = signer.sign(cbor(List.of("Signature1", guarded, new byte[0], payload)));
        var out = new ByteArrayOutputStream(); out.write(0xd2); // COSE_Sign1
        out.writeBytes(cbor(List.of(guarded, Map.of(), payload, signature)));
        return "HC1:" + base45(zlib(out.toByteArray()));
    }
    private static byte[] zlib(byte[] in) {
        var d = new Deflater(Deflater.BEST_COMPRESSION); d.setInput(in); d.finish();
        var out = new ByteArrayOutputStream(); byte[] buffer = new byte[1024];
        while (!d.finished()) out.write(buffer, 0, d.deflate(buffer));
        d.end();
        return out.toByteArray();
    }
    static String base45(byte[] in) {
        var s = new StringBuilder();
        for (int i = 0; i < in.length; i += 2) {
            boolean pair = i + 1 < in.length;
            int n = pair ? (in[i] & 0xff) * 256 + (in[i + 1] & 0xff) : in[i] & 0xff;
            s.append(BASE45.charAt(n % 45)).append(BASE45.charAt(n / 45 % 45));
            if (pair) s.append(BASE45.charAt(n / 2025));
        }
        return s.toString();
    }
}

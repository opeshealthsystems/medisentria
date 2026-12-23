package com.opeshealth.medisentria.programmes;

import com.opeshealth.medisentria.foundation.SigningKey;
import java.util.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * The key that signs vaccination certificates, and the stage and issuer they carry (docs/release/vaccination-certificates.md). Off unless the operator sets the issuing organisation and both
 * key files; anything unusable stops start-up. In the test stage every certificate carries a country code no country has, so no other system can take it for a real one. The live stage
 * starts only when every condition is met, and never on a demonstration.
 */
@Component
public class CertificateSigner {
    enum Stage { TEST, LIVE }
    record Issuer(String nameEn, String nameFr, String country, String approvalRef) {}

    /** The operator writes this, word for word, to confirm that real certificates will be issued. */
    static final String CONFIRMATION = "ISSUE REAL VACCINATION CERTIFICATES";
    static final String TEST_COUNTRY = "XX";
    static final int DEFAULT_YEARS = 2, MAX_YEARS = 10, MAX_NAME = 80;
    private static final String PREFIX = "app.certificates.";

    private final UUID tenant;
    private final SigningKey key;
    private final List<SigningKey> earlier;
    private final Stage stage;
    private final Issuer issuer;
    private final int years;

    @Autowired CertificateSigner(Environment env) { this(env::getProperty); }

    CertificateSigner(java.util.function.UnaryOperator<String> setting) {
        java.util.function.UnaryOperator<String> get = name -> { String v = setting.apply(PREFIX + name); return v == null ? "" : v.trim(); };
        String tenantId = get.apply("tenant-id"), keyFile = get.apply("signing-key-file"), publicFile = get.apply("public-key-file");
        stage = switch (get.apply("stage")) { case "", "test" -> Stage.TEST; case "live" -> Stage.LIVE; default -> throw new IllegalStateException("The vaccination certificate stage must be test or live"); };
        years = years(get.apply("signature-years"));
        String en = get.apply("issuer-name-en"), fr = get.apply("issuer-name-fr"), country = get.apply("issuer-country"), approval = get.apply("issuer-approval-ref");
        for (String name : List.of(en, fr)) if (name.length() > MAX_NAME || name.chars().anyMatch(Character::isISOControl)) throw new IllegalStateException("The name of the certificate issuer must be one line of at most " + MAX_NAME + " characters");
        if (!country.isEmpty() && !Set.of(Locale.getISOCountries()).contains(country)) throw new IllegalStateException("The certificate issuer's country must be a two-letter ISO 3166 code, for example CM");
        if (!approval.isEmpty() && !com.opeshealth.medisentria.foundation.Check.REF.matcher(approval).matches()) throw new IllegalStateException("The reference of the issuer's approval may hold letters, digits and _ . : / # - only");
        if (stage == Stage.LIVE) {
            String demonstration = setting.apply("app.demonstration"), signIn = setting.apply("app.auth.issuer");
            if (demonstration != null && !demonstration.isBlank() && !demonstration.trim().equalsIgnoreCase("false")) throw new IllegalStateException("A demonstration can never issue live vaccination certificates");
            if (signIn == null || signIn.replaceAll("/+$", "").endsWith("/synthetic")) throw new IllegalStateException("The invented sign-in of the demonstration is in use, so live vaccination certificates are refused");
            var missing = new ArrayList<String>();
            if (tenantId.isEmpty() || keyFile.isEmpty() || publicFile.isEmpty()) missing.add("the issuing organisation with its signing key file and public key file");
            if (en.isEmpty()) missing.add("the issuer's name in English");
            if (fr.isEmpty()) missing.add("the issuer's name in French");
            if (country.isEmpty()) missing.add("the issuer's country");
            if (approval.isEmpty()) missing.add("the reference of the issuer's written approval");
            if (!CONFIRMATION.equals(get.apply("live-confirmation"))) missing.add("the confirmation, written exactly as in the guide");
            if (!missing.isEmpty()) throw new IllegalStateException("Live vaccination certificates also need: " + String.join("; ", missing));
        }
        issuer = stage == Stage.LIVE ? new Issuer(en, fr, country, approval) : null;
        String old = get.apply("earlier-public-key-files");
        if (tenantId.isEmpty() && keyFile.isEmpty() && publicFile.isEmpty()) {
            if (!old.isEmpty()) throw new IllegalStateException("Earlier certificate keys were given, but no key to sign with");
            tenant = null; key = null; earlier = List.of(); return;
        }
        if (tenantId.isEmpty() || keyFile.isEmpty() || publicFile.isEmpty()) throw new IllegalStateException("Vaccination certificates need the issuing organisation, the signing key file and the public key file together");
        try { tenant = UUID.fromString(tenantId); } catch (IllegalArgumentException ex) { throw new IllegalStateException("The issuing organisation of vaccination certificates is not a valid number", ex); }
        key = SigningKey.pair("vaccination certificates", keyFile, publicFile);
        earlier = old.isEmpty() ? List.of() : Arrays.stream(old.split(",", -1)).map(f -> SigningKey.checking("earlier vaccination certificates", f)).toList();
        if (earlier.stream().map(SigningKey::keyId).distinct().count() != earlier.size() || earlier.stream().anyMatch(k -> k.keyId().equals(key.keyId()))) throw new IllegalStateException("The same certificate key is given twice");
    }
    private static int years(String value) {
        if (value.isEmpty()) return DEFAULT_YEARS;
        if (!value.matches("[0-9]{1,2}") || Integer.parseInt(value) < 1 || Integer.parseInt(value) > MAX_YEARS) throw new IllegalStateException("A certificate signature lasts 1 to " + MAX_YEARS + " years");
        return Integer.parseInt(value);
    }

    byte[] sign(byte[] content) { return key.sign(content); }
    boolean configured() { return tenant != null; }
    boolean issuesFor(UUID t) { return tenant != null && tenant.equals(t); }
    UUID tenant() { return tenant; }
    byte[] kid() { return key.kid(); }
    String keyId() { return key.keyId(); }
    String publicKey() { return key.publicKey(); }
    /** Keys no longer used for signing whose certificates must still pass the check. */
    List<SigningKey> earlier() { return earlier; }
    Stage stage() { return stage; }
    boolean live() { return stage == Stage.LIVE; }
    /** Null in the test stage. */
    Issuer issuer() { return issuer; }
    /** The country inside the signed content: how every check knows a test from a live certificate. */
    String signedCountry() { return live() ? issuer.country() : TEST_COUNTRY; }
    /** How long a signature lasts; the vaccination itself may count for longer, and the holder then gets a fresh code. */
    java.time.Period signatureLasts() { return java.time.Period.ofYears(years); }
}

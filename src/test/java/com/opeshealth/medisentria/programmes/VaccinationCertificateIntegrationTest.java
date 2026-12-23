package com.opeshealth.medisentria.programmes;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.programmes.VaccinationCertificateService.*;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.KeyFactory;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.security.spec.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** MS-11 vaccination certificates (SPEC.md V1 to V4). Invented people; a throw-away key made for each run. */
class VaccinationCertificateIntegrationTest extends FoundationTestBase {
    static final UUID TENANT = UUID.randomUUID();
    @DynamicPropertySource static void keys(DynamicPropertyRegistry r) throws Exception {
        var g = KeyPairGenerator.getInstance("EC"); g.initialize(new ECGenParameterSpec("secp256r1")); var k = g.generateKeyPair(); Path dir = Files.createTempDirectory("cert");
        var m = Base64.getMimeEncoder();
        Files.writeString(dir.resolve("key.pem"), "-----BEGIN PRIVATE KEY-----\n" + m.encodeToString(k.getPrivate().getEncoded()) + "\n-----END PRIVATE KEY-----\n");
        Files.writeString(dir.resolve("pub.pem"), "-----BEGIN PUBLIC KEY-----\n" + m.encodeToString(k.getPublic().getEncoded()) + "\n-----END PUBLIC KEY-----\n");
        r.add("app.certificates.tenant-id", TENANT::toString); r.add("app.certificates.signing-key-file", () -> dir.resolve("key.pem").toString()); r.add("app.certificates.public-key-file", () -> dir.resolve("pub.pem").toString());
    }
    @Autowired VaccinationCertificateService svc;
    @Autowired ImmunisationService imm;

    private record Ctx(UUID t, String gov, String gov2, String epi, String vac) { Principal as(String who) { return principal(t, who); } }
    private Ctx ctx(UUID t) {
        Ctx c = new Ctx(t, subject("g1"), subject("g2"), subject("epi"), subject("vac"));
        for (String g : List.of(c.gov, c.gov2)) grant(t, g, "government_reviewer", "immunisation_programme");
        grant(t, c.epi, "epi_officer", "immunisation_programme"); grant(t, c.vac, "vaccinator", "immunisation_programme");
        return c;
    }
    private static final Product P1 = new Product("YellowFeverProduct223330a7c15da86b21cc363f591de002", "Stabilized Yellow Fever Vaccine", "Institut Pasteur de Dakar");
    private RuleCommand rule(String vaccine, int doses, int after, Integer days) { return new RuleCommand(UUID.randomUUID(), "YELLOW_FEVER", vaccine, doses, after, days, true, "basis:ihr", List.of(P1)); }
    private void approve(Ctx c, RuleCommand r) { svc.propose(c.as(c.gov), r); assertTrue(svc.decide(c.as(c.gov2), r.ruleId(), "APPROVE", "approval:syn").inForce()); }
    private String vaccine() { return "YF" + UUID.randomUUID().toString().substring(0, 6); }
    private UUID facility(Ctx c, String code) {
        UUID f = UUID.randomUUID();
        adminSql("insert into facility_submission(tenant_id,facility_ref,revision,official_code,authority_ref,registry_basis,licence_ref,licence_expiry,geography_code,representative_ref,submitted_by) values (?,?,1,?,'authority:syn','SYNTHETIC','lic:syn',current_date+365,'geo:syn','rep:syn','fixture')", c.t, f, code);
        adminSql("insert into facility_event(tenant_id,facility_ref,revision,state,actor) values (?,?,1,'ACTIVATED','fixture')", c.t, f);
        return f;
    }
    /** A dose given some days ago, recorded by the vaccinator. */
    private UUID dose(Ctx c, String vaccine, int daysAgo, String batch, String facilityRef) {
        UUID person = UUID.randomUUID(), sch = UUID.randomUUID(), dose = UUID.randomUUID();
        adminSql("insert into imm_schedule(tenant_id,schedule_id,name,version_label,proposed_by) values (?,?,'syn',?,'fixture')", c.t, sch, "v-" + sch);
        adminSql("insert into imm_person(tenant_id,person_id,family_name,given_name,birth_date,gender,family_key,created_by) values (?,?,'Exemple','Amina',date '1994-05-04','female','E251','fixture')", c.t, person);
        adminSql("insert into imm_dose(tenant_id,dose_id,person_id,schedule_id,vaccine_code,dose_number,administered_at,batch_ref,facility_ref,source,evidence_ref,recorded_by) values (?,?,?,?,?,1,now()-make_interval(days=>?),?,?,'ADMINISTERED','card:syn',?)", c.t, dose, person, sch, vaccine, daysAgo, batch, facilityRef, c.vac);
        return dose;
    }
    private static IssueCommand cmd(UUID dose) { return new IssueCommand(UUID.randomUUID(), dose, P1.productId(), "Demonstration Health Centre 1", "Dr Exemple", "CMR", "PASSPORT", "SPECIMEN-0001", null); }

    // A small reader, written apart from the encoder, so a mistake in one is not hidden by the other.
    private static byte[] unBase45(String s) {
        String a = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ $%*+-./:"; var out = new java.io.ByteArrayOutputStream();
        for (int i = 0; i < s.length(); i += 3) { int n = a.indexOf(s.charAt(i)) + 45 * a.indexOf(s.charAt(i + 1)); if (i + 2 < s.length()) { n += 2025 * a.indexOf(s.charAt(i + 2)); out.write(n >> 8); } out.write(n & 255); }
        return out.toByteArray();
    }
    private static Object read(java.nio.ByteBuffer b) {
        int h = b.get() & 255, major = h >> 5, x = h & 31; long n = x < 24 ? x : x == 24 ? b.get() & 255 : x == 25 ? b.getShort() & 0xffff : x == 26 ? b.getInt() & 0xffffffffL : b.getLong();
        return switch (major) {
            case 0 -> n; case 1 -> -1 - n;
            case 2 -> { byte[] v = new byte[(int) n]; b.get(v); yield v; }
            case 3 -> { byte[] v = new byte[(int) n]; b.get(v); yield new String(v, StandardCharsets.UTF_8); }
            case 4 -> { var l = new ArrayList<Object>(); for (long i = 0; i < n; i++) l.add(read(b)); yield l; }
            case 5 -> { var m = new LinkedHashMap<Object, Object>(); for (long i = 0; i < n; i++) m.put(read(b), read(b)); yield m; }
            default -> read(b); // a tag
        };
    }

    @Test void aSignedCertificateFollowsTheWhoFormatAndAnyoneCanCheckIt() throws Exception { // V1, V3, V4
        Ctx c = ctx(TENANT); String v = vaccine(); approve(c, rule(v, 1, 10, null)); UUID f = facility(c, "SYN-C1-" + v);
        var issue = cmd(dose(c, v, 30, "YF-1", "facility:" + f)); var cert = svc.issue(c.as(c.epi), issue);
        assertEquals(cert, svc.issue(c.as(c.epi), issue), "a repeat changes nothing");
        assertEquals("VALID", cert.state()); assertNull(cert.validTo(), "for life"); assertEquals(cert.givenOn().plusDays(10), cert.validFrom()); assertTrue(cert.test()); assertEquals("EXEMPLE Amina", cert.holderName()); assertEquals("SYN-C1-" + v, cert.institutionCode());
        assertTrue(cert.signedText().startsWith("HC1:")); assertTrue(cert.signedText().substring(4).matches("[0-9A-Z $%*+\\-./:]+"));
        byte[] cose = new java.util.zip.InflaterInputStream(new ByteArrayInputStream(unBase45(cert.signedText().substring(4)))).readAllBytes();
        var parts = (List<?>) read(java.nio.ByteBuffer.wrap(cose)); byte[] guarded = (byte[]) parts.get(0), payload = (byte[]) parts.get(2), sig = (byte[]) parts.get(3);
        var header = (Map<?, ?>) read(java.nio.ByteBuffer.wrap(guarded)); assertEquals(-7L, header.get(1L), "ES256"); assertEquals(cert.keyId(), HexFormat.of().formatHex((byte[]) header.get(4L)));
        var key = KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(svc.trust().keys().getFirst().publicKey())));
        var toSign = new java.io.ByteArrayOutputStream(); toSign.write(0x84); toSign.write(0x6a); toSign.writeBytes("Signature1".getBytes()); toSign.write(0x40 | guarded.length); toSign.writeBytes(guarded); toSign.write(0x40);
        if (payload.length < 256) { toSign.write(0x58); toSign.write(payload.length); } else { toSign.write(0x59); toSign.write(payload.length >> 8); toSign.write(payload.length); } toSign.writeBytes(payload);
        var s = Signature.getInstance("SHA256withECDSAinP1363Format"); s.initVerify(key); s.update(toSign.toByteArray()); assertTrue(s.verify(sig));
        var claims = (Map<?, ?>) read(java.nio.ByteBuffer.wrap(payload)); assertEquals("XX", claims.get(1L), "no country has this code"); assertTrue((Long) claims.get(4L) > (Long) claims.get(6L));
        var body = (Map<?, ?>) ((Map<?, ?>) claims.get(-260L)).get(-1L); assertNotNull(body, "WHO's development range: never taken for a real certificate");
        // The browser's own checker is tested against text signed here (apps/web/src/certificates/fixture.json was copied from this file).
        Files.writeString(Path.of("build/certificate-fixture.json"), "{\"text\":\"" + cert.signedText() + "\",\"publicKey\":\"" + svc.trust().keys().getFirst().publicKey() + "\",\"keyId\":\"" + cert.keyId() + "\",\"fingerprint\":\"" + cert.fingerprint() + "\"}\n");
        assertEquals("1994-05-04", body.get("dob")); assertEquals("CMR", body.get("ntl")); assertEquals("PPN", body.get("ndt"));
        var vax = (Map<?, ?>) ((List<?>) body.get("v")).getFirst(); assertEquals(P1.productId(), vax.get("vp")); assertEquals("YF-1", vax.get("bo")); assertEquals(cert.validFrom().toString(), vax.get("vls")); assertFalse(vax.containsKey("vle"));
    }

    @Test void onlyASoundDoseUnderAnApprovedRuleAndByAnotherPersonGetsACertificate() { // V1, V4
        Ctx c = ctx(TENANT); String v = vaccine(); UUID f = facility(c, "SYN-C2-" + v); UUID good = dose(c, v, 30, "YF-1", "facility:" + f);
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.issue(c.as(c.epi), cmd(good))); assertEquals(1, denials(c.t, "NO_APPROVED_CERTIFICATE_RULE"));
        var r = rule(v, 1, 10, null); svc.propose(c.as(c.gov), r); assertThrows(FoundationExceptions.Rejected.class, () -> svc.decide(c.as(c.gov), r.ruleId(), "APPROVE", "approval:self"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.issue(c.as(c.epi), cmd(good)), "a proposed rule is not a rule"); svc.decide(c.as(c.gov2), r.ruleId(), "APPROVE", "approval:syn");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.issue(c.as(c.epi), cmd(dose(c, v, 30, null, "facility:" + f)))); assertEquals(1, denials(c.t, "BATCH_MISSING"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.issue(c.as(c.epi), cmd(dose(c, v, 30, "YF-1", "facility:nowhere")))); assertEquals(1, denials(c.t, "INSTITUTION_NOT_REGISTERED"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.issue(c.as(c.vac), cmd(good)), "a vaccinator does not issue"); grant(c.t, c.vac, "epi_officer", "immunisation_programme");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.issue(c.as(c.vac), cmd(good))); assertEquals(1, denials(c.t, "SELF_ISSUE"));
        var x = cmd(good); assertThrows(IllegalArgumentException.class, () -> svc.issue(c.as(c.epi), new IssueCommand(x.certificateId(), good, x.productId(), "Centre", "Dr", "ZZZ", null, null, null)));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.issue(c.as(c.epi), new IssueCommand(x.certificateId(), good, "other:product", "Centre", "Dr", null, null, null, null)));
        svc.issue(c.as(c.epi), x); assertThrows(FoundationExceptions.Conflict.class, () -> svc.issue(c.as(c.epi), cmd(good)), "one certificate for a dose at a time");
        Ctx o = ctx(UUID.randomUUID()); assertThrows(FoundationExceptions.Rejected.class, () -> svc.issue(o.as(o.epi), cmd(UUID.randomUUID())), "only the organisation that holds the key issues"); assertEquals(1, denials(o.t, "CERTIFICATES_NOT_CONFIGURED"));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.detail(o.as(o.epi), x.certificateId())); assertTrue(svc.page(o.as(o.epi), null, null, null).items().isEmpty());
    }

    @Test void cancellingOrWithdrawingTheDoseReachesEveryCheckerWithoutNamingAnyone() { // V2
        Ctx c = ctx(TENANT); String v = vaccine(); approve(c, rule(v, 1, 10, 365)); UUID f = facility(c, "SYN-C3-" + v);
        var a = svc.issue(c.as(c.epi), cmd(dose(c, v, 30, "YF-1", "facility:" + f))); UUID d = dose(c, v, 3, "YF-1", "SYN-C3-" + v); var b = svc.issue(c.as(c.epi), cmd(d));
        assertEquals("NOT_YET_VALID", b.state(), "three days after the dose"); assertNotNull(b.validTo()); assertEquals("VALID", svc.status(a.number().toLowerCase())); assertEquals("NOT_YET_VALID", svc.status(b.number())); assertEquals("UNKNOWN", svc.status("MS-2222-2222")); assertEquals("UNKNOWN", svc.status("' or 1=1"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.cancel(c.as(c.vac), a.certificateId(), "LOST"));
        assertEquals("CANCELLED", svc.cancel(c.as(c.epi), a.certificateId(), "LOST").state()); assertEquals("LOST", svc.cancel(c.as(c.epi), a.certificateId(), "OTHER").cancelReason(), "the first reason stays");
        imm.voidDose(c.as(c.epi), d, "WRONG_PERSON"); assertEquals("DOSE_WITHDRAWN", svc.detail(c.as(c.epi), b.certificateId()).cancelReason());
        var trust = svc.trust(); assertTrue(trust.cancelled().containsAll(List.of(a.fingerprint().substring(0, 32), b.fingerprint().substring(0, 32))));
        String all = trust.toString(); for (String personal : List.of("EXEMPLE", "Amina", "1994", "SPECIMEN-0001", a.number())) assertFalse(all.contains(personal), personal);
        assertEquals("VALID", svc.issue(c.as(c.epi), cmd(a.doseId())).state(), "a lost certificate can be replaced"); assertEquals("CANCELLED", svc.status(a.number()));
        String old = vaccine(); approve(c, rule(old, 1, 0, 10)); assertThrows(FoundationExceptions.Rejected.class, () -> svc.issue(c.as(c.epi), cmd(dose(c, old, 60, "YF-1", "facility:" + f)))); assertEquals(1, denials(c.t, "VACCINATION_NO_LONGER_COUNTS"));
    }
}

package com.opeshealth.medisentria.programmes;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import com.opeshealth.medisentria.programmes.VaccinationCertificateService.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.*;
import org.springframework.core.io.support.ResourcePropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** MS-11: test and live certificates. Every issuer, approval and person here is invented, and the "live" ones exist only in the test database. */
class CertificateStageIntegrationTest extends FoundationTestBase {
    @Autowired Gate gate;
    @Autowired AuditService audit;
    @Autowired PlatformTransactionManager tx;
    private <T> T in(Supplier<T> work) { return new TransactionTemplate(tx).execute(s -> work.get()); }

    private static final Product P1 = new Product("SyntheticProduct1", "Synthetic vaccine", "Synthetic maker");
    static final String EN = "Invented Ministry of Health", FR = "Ministère inventé de la Santé";

    private static Map<String, String> base(UUID tenant, TestKeys k) {
        return new HashMap<>(Map.of("app.auth.issuer", "https://sign-in.example.org/realms/x", "app.certificates.tenant-id", tenant.toString(), "app.certificates.signing-key-file", k.privateFile(), "app.certificates.public-key-file", k.publicFile()));
    }
    private static Map<String, String> live(UUID tenant, TestKeys k) {
        var m = base(tenant, k); m.putAll(Map.of("app.certificates.stage", "live", "app.certificates.issuer-name-en", EN, "app.certificates.issuer-name-fr", FR, "app.certificates.issuer-country", "CM", "app.certificates.issuer-approval-ref", "letter:invented-1",
            "app.certificates.live-confirmation", "ISSUE REAL VACCINATION CERTIFICATES")); return m;
    }
    private static CertificateSigner signer(Map<String, String> m) { return new CertificateSigner(m::get); }
    private static Map<String, String> with(Map<String, String> m, String k, String v) { var c = new HashMap<>(m); c.put(k, v); return c; }
    private VaccinationCertificateService service(CertificateSigner s) { return new VaccinationCertificateService(db, gate, audit, s); }
    private static String stopped(Map<String, String> m) { return assertThrows(IllegalStateException.class, () -> signer(m)).getMessage(); }

    @Test void testIsTheDefaultWithTheSameTwoYears() {
        var s = signer(base(UUID.randomUUID(), TestKeys.make())); assertFalse(s.live()); assertEquals("XX", s.signedCountry()); assertEquals(java.time.Period.ofYears(2), s.signatureLasts()); assertNull(s.issuer());
        assertFalse(signer(Map.of()).configured()); assertFalse(signer(Map.of()).live());
        var named = with(base(UUID.randomUUID(), TestKeys.make()), "app.certificates.issuer-country", "CM"); assertEquals("XX", signer(named).signedCountry(), "a country alone never makes a certificate look real");
        assertEquals(java.time.Period.ofYears(5), signer(with(base(UUID.randomUUID(), TestKeys.make()), "app.certificates.signature-years", "5")).signatureLasts());
    }

    @Test void liveNeedsEveryConditionAndSaysWhichIsMissing() {
        UUID t = UUID.randomUUID(); var good = live(t, TestKeys.make()); assertTrue(signer(good).live()); assertEquals("CM", signer(good).signedCountry());
        for (var missing : Map.of("issuer-name-en", "English", "issuer-name-fr", "French", "issuer-country", "country", "issuer-approval-ref", "approval", "live-confirmation", "confirmation", "tenant-id", "organisation", "signing-key-file", "signing key", "public-key-file", "public key").entrySet()) {
            var m = new HashMap<>(good); m.remove("app.certificates." + missing.getKey()); assertTrue(stopped(m).contains(missing.getValue()), missing.getKey()); assertTrue(stopped(with(good, "app.certificates." + missing.getKey(), "  ")).contains(missing.getValue()));
        }
        for (String phrase : List.of("yes", "true", "issue real vaccination certificates", "ISSUE REAL VACCINATION CERTIFICATES.")) assertTrue(stopped(with(good, "app.certificates.live-confirmation", phrase)).contains("confirmation"));
        assertTrue(stopped(Map.of("app.certificates.stage", "live")).contains("issuer") || stopped(Map.of("app.certificates.stage", "live")).contains("sign-in"));
    }

    @Test void unusableValuesStopStartUpInEveryStage() {
        for (var good : List.of(base(UUID.randomUUID(), TestKeys.make()), live(UUID.randomUUID(), TestKeys.make()))) for (String[] bad : new String[][]{{"issuer-country", "XX"}, {"issuer-country", "ZZ"}, {"issuer-country", "cm"}, {"issuer-country", "CMR"}, {"signature-years", "0"}, {"signature-years", "11"},
            {"signature-years", "-1"}, {"signature-years", "two"}, {"stage", "LIVE"}, {"stage", "production"}, {"issuer-name-en", "x".repeat(81)}, {"issuer-name-fr", "a\nb"}, {"issuer-approval-ref", "see the letter"}, {"earlier-public-key-files", "/nowhere.pem"}, {"tenant-id", "x"}, {"signing-key-file", TestKeys.make().privateFile()}})
            stopped(with(good, "app.certificates." + bad[0], bad[1]));
        var good = base(UUID.randomUUID(), TestKeys.make()); stopped(with(good, "app.certificates.earlier-public-key-files", good.get("app.certificates.public-key-file")));
        stopped(Map.of("app.certificates.earlier-public-key-files", TestKeys.make().publicFile())); stopped(Map.of("app.certificates.signing-key-file", TestKeys.make().privateFile()));
    }

    @Test void aDemonstrationCanNeverBeLive() {
        var good = live(UUID.randomUUID(), TestKeys.make());
        for (String on : List.of("true", "1", "yes", "anything")) assertTrue(stopped(with(good, "app.demonstration", on)).contains("demonstration"));
        for (String issuer : List.of("https://demo.example.org/synthetic", "https://demo.example.org/synthetic/")) assertTrue(stopped(with(good, "app.auth.issuer", issuer)).contains("demonstration"), "even when the marker was removed");
        assertTrue(signer(with(good, "app.demonstration", "false")).live()); assertFalse(signer(with(base(UUID.randomUUID(), TestKeys.make()), "app.demonstration", "true")).live(), "tests go on");
    }

    @Test void everyDocumentedVariableReachesItsSetting() throws Exception {
        var env = new StandardEnvironment(); var vars = new HashMap<String, Object>(); var m = live(UUID.randomUUID(), TestKeys.make()); TestKeys old = TestKeys.make();
        vars.put("APP_AUTH_ISSUER", m.get("app.auth.issuer")); vars.put("APP_CERTIFICATES_EARLIER_PUBLIC_KEY_FILES", old.publicFile()); vars.put("APP_CERTIFICATES_SIGNATURE_YEARS", "3");
        m.forEach((k, v) -> { if (k.startsWith("app.certificates.")) vars.put(k.toUpperCase(Locale.ROOT).replace('.', '_').replace('-', '_'), v); });
        env.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME); env.getPropertySources().addFirst(new MapPropertySource("vars", vars)); env.getPropertySources().addLast(new ResourcePropertySource("classpath:application.properties"));
        var s = new CertificateSigner(env); assertTrue(s.live()); assertEquals(FR, s.issuer().nameFr()); assertEquals("letter:invented-1", s.issuer().approvalRef()); assertEquals(java.time.Period.ofYears(3), s.signatureLasts()); assertEquals(1, s.earlier().size());
        vars.put("APP_DEMONSTRATION", "true"); assertThrows(IllegalStateException.class, () -> new CertificateSigner(env));
        String demo = Files.readString(Path.of("deploy/demo/compose.demo.yaml")); assertTrue(demo.contains("APP_DEMONSTRATION: \"true\""), "the demonstration package sets the marker");
    }

    // ------------------------------------------------------------------ issuing
    private final class Ctx {
        final UUID t = UUID.randomUUID(); final String epi = subject("epi"), vaccine = "YF" + t.toString().substring(0, 6), code = "SYN-" + t.toString().substring(0, 8);
        Ctx() {
            grant(t, epi, "epi_officer", "immunisation_programme"); String g1 = subject("g1"), g2 = subject("g2"); for (String g : List.of(g1, g2)) grant(t, g, "government_reviewer", "immunisation_programme");
            var svc = service(signer(Map.of())); var r = new RuleCommand(UUID.randomUUID(), "YELLOW_FEVER", vaccine, 1, 10, null, true, "basis:syn", List.of(P1)); in(() -> svc.propose(principal(t, g1), r)); in(() -> svc.decide(principal(t, g2), r.ruleId(), "APPROVE", "approval:syn"));
            UUID f = UUID.randomUUID();
            adminSql("insert into facility_submission(tenant_id,facility_ref,revision,official_code,authority_ref,registry_basis,licence_ref,licence_expiry,geography_code,representative_ref,submitted_by) values (?,?,1,?,'authority:syn','SYNTHETIC','lic:syn',current_date+365,'geo:syn','rep:syn','fixture')", t, f, code);
            adminSql("insert into facility_event(tenant_id,facility_ref,revision,state,actor) values (?,?,1,'ACTIVATED','fixture')", t, f);
        }
        Principal epi() { return principal(t, epi); }
        UUID dose() {
            UUID person = UUID.randomUUID(), sch = UUID.randomUUID(), dose = UUID.randomUUID();
            adminSql("insert into imm_schedule(tenant_id,schedule_id,name,version_label,proposed_by) values (?,?,'syn',?,'fixture')", t, sch, "v-" + sch);
            adminSql("insert into imm_person(tenant_id,person_id,family_name,given_name,birth_date,gender,family_key,created_by) values (?,?,'Exemple','Amina',date '1994-05-04','female','E251','fixture')", t, person);
            adminSql("insert into imm_dose(tenant_id,dose_id,person_id,schedule_id,vaccine_code,dose_number,administered_at,batch_ref,facility_ref,source,evidence_ref,recorded_by) values (?,?,?,?,?,1,now()-interval '30 days','YF-1',?,'ADMINISTERED','card:syn','fixture')", t, dose, person, sch, vaccine, code);
            return dose;
        }
    }
    private static IssueCommand cmd(UUID dose) { return new IssueCommand(UUID.randomUUID(), dose, P1.productId(), "Synthetic Health Centre", "Dr Exemple", null, null, null, null); }

    @Test void eachCertificateKeepsTheStageItWasIssuedInAndTheListNamesBothKeys() throws Exception {
        Ctx c = new Ctx(); TestKeys trial = TestKeys.make(), real = TestKeys.make(); UUID dose = c.dose();
        var before = service(signer(base(c.t, trial))); var test = in(() -> before.issue(c.epi(), cmd(dose)));
        assertTrue(test.test()); assertNull(test.issuerNameEn()); assertTrue(in(before::trust).test()); assertNull(in(() -> before.numberState(test.number())).test(), "the answer is the same as before this change");
        assertEquals("{\"state\":\"VALID\"}", tools.jackson.databind.json.JsonMapper.builder().build().writeValueAsString(in(() -> before.numberState(test.number()))));
        var after = service(signer(with(with(live(c.t, real), "app.certificates.earlier-public-key-files", trial.publicFile()), "app.certificates.signature-years", "3")));
        var cert = in(() -> after.issue(c.epi(), cmd(dose))); // a test never stands in the way of a real one
        assertFalse(cert.test()); assertEquals(EN, cert.issuerNameEn()); assertEquals(FR, cert.issuerNameFr()); assertEquals("CM", cert.issuerCountry()); assertEquals(LocalDate.now().plusYears(3), cert.signatureEnds());
        assertThrows(FoundationExceptions.Conflict.class, () -> in(() -> after.issue(c.epi(), cmd(dose))), "one live certificate for a dose");
        assertEquals(1, adminCount("select count(*) from cert_certificate where tenant_id=? and stage='LIVE' and issuer_approval_ref='letter:invented-1'", c.t));
        assertTrue(in(() -> after.detail(c.epi(), test.certificateId())).test(), "a test stays a test on a live platform"); assertFalse(in(() -> before.detail(c.epi(), cert.certificateId())).test());
        assertEquals(new NumberState("VALID", true), in(() -> after.numberState(test.number()))); assertEquals(new NumberState("VALID", false), in(() -> after.numberState(cert.number())));
        var trust = in(after::trust); assertFalse(trust.test()); assertEquals(List.of(false, true), trust.keys().stream().map(Key::test).toList()); assertEquals(EN, trust.keys().get(0).issuerNameEn()); assertNull(trust.keys().get(1).issuerNameEn());
        assertFalse(trust.toString().contains("letter:invented-1"), "the approval reference is not public");
        // The browser's checker is tested against this live text (apps/web/src/certificates/fixture.live.json was copied from this file).
        Files.writeString(Path.of("build/certificate-live-fixture.json"), "{\"text\":\"" + cert.signedText() + "\",\"publicKey\":\"" + trust.keys().get(0).publicKey() + "\",\"keyId\":\"" + cert.keyId() + "\",\"fingerprint\":\"" + cert.fingerprint() + "\"}\n");
        var next = service(signer(with(live(c.t, TestKeys.make()), "app.certificates.earlier-public-key-files", real.publicFile()))); var old = in(next::trust).keys().get(1); assertFalse(old.test()); assertEquals(FR, old.issuerNameFr(), "an earlier live key keeps its issuer");
    }

    @Test void oneKeyNeverSignsBothTestsAndLiveCertificates() {
        Ctx c = new Ctx(), other = new Ctx(); TestKeys k = TestKeys.make(), fresh = TestKeys.make(); in(() -> service(signer(base(c.t, k))).issue(c.epi(), cmd(c.dose())));
        assertDoesNotThrow(() -> new CertificateStageGuard(db, signer(base(c.t, k))).afterPropertiesSet()); assertDoesNotThrow(() -> new CertificateStageGuard(db, signer(live(c.t, fresh))).afterPropertiesSet()); assertDoesNotThrow(() -> new CertificateStageGuard(db, signer(Map.of())).afterPropertiesSet());
        for (UUID t : List.of(c.t, other.t)) assertTrue(assertThrows(IllegalStateException.class, () -> new CertificateStageGuard(db, signer(live(t, k))).afterPropertiesSet()).getMessage().contains("already signed test"), "also when another organisation used it");
        assertThrows(org.springframework.dao.DataIntegrityViolationException.class, () -> in(() -> service(signer(live(other.t, k))).issue(other.epi(), cmd(other.dose()))), "the database refuses it too");
        in(() -> service(signer(live(c.t, fresh))).issue(c.epi(), cmd(c.dose()))); assertThrows(IllegalStateException.class, () -> new CertificateStageGuard(db, signer(base(c.t, fresh))).afterPropertiesSet());
        assertThrows(IllegalStateException.class, () -> adminSql("update cert_key_stage set stage='LIVE' where key_id=?", signer(base(c.t, k)).keyId()));
    }
}

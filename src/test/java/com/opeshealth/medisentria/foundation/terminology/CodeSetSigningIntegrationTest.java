package com.opeshealth.medisentria.foundation.terminology;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import com.opeshealth.medisentria.foundation.terminology.TerminologyService.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** CORE-09: signed code-set releases in each signing mode, against the real database. Synthetic codes; throw-away keys. */
class CodeSetSigningIntegrationTest extends FoundationTestBase {
    @Autowired TerminologyService standard;
    @Autowired Gate gate;
    @Autowired AuditService audit;
    @Autowired PlatformTransactionManager tx;

    private <T> T in(Supplier<T> work) { return new TransactionTemplate(tx).execute(s -> work.get()); }
    private TerminologyService with(String mode, String secret, String open) { return new TerminologyService(db, gate, audit, new CodeSetSigner(mode, secret, open)); }
    private static final TestKeys KEYS = TestKeys.make(), OTHER = TestKeys.make();

    private final class Ctx {
        final UUID tenant = UUID.randomUUID(); final String steward = subject("tst"), reviewer = subject("clr");
        Ctx() { grant(tenant, steward, "terminology_steward", "terminology_management"); grant(tenant, reviewer, "clinical_reviewer", "terminology_management"); }
        Principal steward() { return principal(tenant, steward); }
        Principal reviewer() { return principal(tenant, reviewer); }
        UUID release(String version) {
            UUID id = UUID.randomUUID();
            standard.importRelease(steward(), new ImportCommand(id, CodeSystems.ICD10_WHO, version, "WHO_ICD10", "synthetic-licence:test\nrelease: forged",
                List.of(new Concept("B50.9", "Malaria", "en"), new Concept("A00.0", "Choléra", "fr")), List.of(new Mapping("A00.0", CodeSystems.ICD11, "1A00", "evidence:syn"))));
            return id;
        }
    }
    private void refused(String reason, Ctx c, org.junit.jupiter.api.function.Executable work) {
        long before = denials(c.tenant, reason);
        assertEquals(reason, assertThrows(FoundationExceptions.Rejected.class, work).getMessage());
        assertEquals(before + 1, denials(c.tenant, reason), "the refusal is audited");
    }

    @Test void offIsTheDefaultAndPublishingWorksAsBeforeWithoutASignature() {
        Ctx c = new Ctx(); UUID r = c.release("2019");
        var published = standard.publish(c.reviewer(), r, "approval:1");
        assertEquals("ACTIVE", published.status()); assertEquals("DIGEST_ONLY_NO_ASYMMETRIC_SIGNATURE", published.integrity());
        var s = standard.signature(c.steward(), r); assertEquals(CodeSetSigner.Mode.OFF, s.mode()); assertNull(s.keyId()); assertNull(s.trustedKeyId()); assertNull(s.result(), "nobody asked for a check");
        assertEquals(SignatureResult.NOT_SIGNED, standard.verifySignature(c.steward(), r).result());
        refused("SIGNING_NOT_SET_UP", c, () -> standard.sign(c.reviewer(), r, null));
        assertEquals(0, adminCount("select count(*) from terminology_release_signature where tenant_id=?", c.tenant));
    }

    @Test void thePlatformSignsWhatItPublishesAndAnyoneCanCheckItWithOtherSoftware() throws Exception {
        Ctx c = new Ctx(); UUID r = c.release("2019"); var t = with("platform", KEYS.privateFile(), KEYS.publicFile());
        refused("PUBLISH_BEFORE_SIGNING", c, () -> in(() -> t.sign(c.reviewer(), r, null)));
        assertEquals("SIGNED_ES256", in(() -> t.publish(c.reviewer(), r, "approval:1")).integrity());
        var s = in(() -> t.verifySignature(c.steward(), r));
        assertEquals(SignatureResult.VALID, s.result()); assertEquals(s.trustedKeyId(), s.keyId()); assertEquals("PLATFORM", s.custody()); assertEquals(c.reviewer, s.signedBy());
        byte[] file = in(() -> t.statement(c.steward(), r)); String text = new String(file, StandardCharsets.UTF_8);
        assertTrue(text.contains("content-sha256: " + standard.releaseById(c.steward(), r).contentSha256())); assertTrue(text.contains("organisation: " + c.tenant)); assertEquals(8, text.lines().count(), "typed text can never add a line");
        var check = java.security.Signature.getInstance("SHA256withECDSA"); check.initVerify(KEYS.pair().getPublic()); check.update(file); assertTrue(check.verify(Base64.getDecoder().decode(s.signature())));
        assertEquals(1, adminCount("select count(*) from audit_event where tenant_id=? and action='TERMINOLOGY_SIGN' and decision='ALLOW'", c.tenant));
        assertEquals(1, adminCount("select count(*) from audit_event where tenant_id=? and action='TERMINOLOGY_SIGNATURE_VERIFY' and reason_code='VALID'", c.tenant));
        refused("SIGNED_BY_THE_PLATFORM", c, () -> in(() -> t.sign(c.reviewer(), r, "AAAA")));
        assertThrows(FoundationExceptions.Denied.class, () -> in(() -> t.sign(c.steward(), r, null)), "a steward does not sign");
        assertThrows(FoundationExceptions.Denied.class, () -> in(() -> t.sign(principal(c.tenant, c.reviewer, false), r, null)), "a recent two-step sign-in is needed");
        Ctx o = new Ctx(); assertThrows(FoundationExceptions.Missing.class, () -> in(() -> t.verifySignature(o.steward(), r)), "another organisation sees nothing");
    }

    @Test void changedContentIsFoundAndNeverSigned() {
        Ctx c = new Ctx(); var t = with("platform", KEYS.privateFile(), KEYS.publicFile()); UUID signed = c.release("2019"), fresh = c.release("2020");
        in(() -> t.publish(c.reviewer(), signed, "approval:1"));
        for (UUID r : List.of(signed, fresh)) adminSql("insert into terminology_code(tenant_id,release_id,code,language,display) values (?,?,'Z99','en','Slipped in')", c.tenant, r);
        assertEquals(SignatureResult.CONTENT_CHANGED, in(() -> t.verifySignature(c.steward(), signed)).result());
        refused("CONTENT_CHANGED", c, () -> in(() -> t.publish(c.reviewer(), fresh, "approval:2")));
        refused("CONTENT_CHANGED", c, () -> in(() -> t.statement(c.steward(), fresh)));
        assertEquals("IMPORTED", standard.releaseById(c.steward(), fresh).status());
    }

    @Test void withExternalSigningNothingIsPublishedUntilTheRightKeySignedTheRightRelease() {
        Ctx c = new Ctx(); UUID r = c.release("2019"), second = c.release("2020"); var t = with("external", "", KEYS.publicFile());
        refused("SIGNATURE_REQUIRED", c, () -> in(() -> t.publish(c.reviewer(), r, "approval:1")));
        byte[] file = in(() -> t.statement(c.steward(), r)), otherFile = in(() -> t.statement(c.steward(), second));
        var b64 = Base64.getEncoder(); String der = "SHA256withECDSA", raw = "SHA256withECDSAinP1363Format";
        for (String bad : Arrays.asList(null, "", "not base64!", "AAAA", "A".repeat(500), b64.encodeToString(OTHER.sign(file, der)), b64.encodeToString(KEYS.sign(otherFile, der))))
            refused("SIGNATURE_INVALID", c, () -> in(() -> t.sign(c.reviewer(), r, bad)));
        assertEquals(0, adminCount("select count(*) from terminology_release_signature where tenant_id=?", c.tenant));
        var s = in(() -> t.sign(c.reviewer(), r, b64.encodeToString(KEYS.sign(file, der))));
        assertEquals(SignatureResult.VALID, s.result()); assertEquals("EXTERNAL", s.custody()); assertEquals("IMPORTED", standard.releaseById(c.steward(), r).status(), "a signature alone publishes nothing");
        assertEquals("ACTIVE", in(() -> t.publish(c.reviewer(), r, "approval:1")).status());
        assertEquals(SignatureResult.VALID, in(() -> t.sign(c.reviewer(), second, b64.encodeToString(KEYS.sign(otherFile, raw)))).result(), "r and s are accepted too");
        in(() -> t.publish(c.reviewer(), second, "approval:2")); assertEquals("ACTIVE", in(() -> t.rollback(c.reviewer(), CodeSystems.ICD10_WHO, "approval:3")).status());
    }

    @Test void theSamePersonNeverImportsAndSigns() {
        Ctx c = new Ctx(); UUID r = c.release("2019"); var t = with("external", "", KEYS.publicFile()); grant(c.tenant, c.steward, "clinical_reviewer", "terminology_management");
        String good = Base64.getEncoder().encodeToString(KEYS.sign(in(() -> t.statement(c.steward(), r)), "SHA256withECDSA"));
        refused("SELF_APPROVAL", c, () -> in(() -> t.sign(c.steward(), r, good)));
    }

    @Test void aReleasePublishedBeforeSigningOrWithAnEarlierKeyCanBeSignedAgain() {
        Ctx c = new Ctx(); UUID a = c.release("2019"), b = c.release("2020"); standard.publish(c.reviewer(), a, "approval:1"); standard.publish(c.reviewer(), b, "approval:2");
        var t = with("platform", KEYS.privateFile(), KEYS.publicFile()); assertEquals(SignatureResult.VALID, in(() -> t.sign(c.reviewer(), b, null)).result());
        in(() -> t.rollback(c.reviewer(), CodeSystems.ICD10_WHO, "approval:3")); assertEquals(SignatureResult.VALID, in(() -> t.verifySignature(c.steward(), a)).result(), "going back signs too");
        var next = with("platform", OTHER.privateFile(), OTHER.publicFile()); var old = in(() -> next.verifySignature(c.steward(), b));
        assertEquals(SignatureResult.EARLIER_KEY, old.result()); assertNotEquals(old.trustedKeyId(), old.keyId());
        assertEquals(SignatureResult.VALID, in(() -> next.sign(c.reviewer(), b, null)).result()); assertEquals(SignatureResult.EARLIER_KEY, standard.verifySignature(c.steward(), a).result(), "with signing off no key is trusted");
        var elsewhere = with("external", "", TestKeys.make().publicFile()); refused("SIGNATURE_REQUIRED", c, () -> in(() -> elsewhere.rollback(c.reviewer(), CodeSystems.ICD10_WHO, "approval:4")));
    }

    @Test void aSignatureIsNeverChangedAndOtherOrganisationsCannotSeeIt() {
        Ctx c = new Ctx(); UUID r = c.release("2019"); in(() -> with("platform", KEYS.privateFile(), KEYS.publicFile()).publish(c.reviewer(), r, "approval:1"));
        assertThrows(IllegalStateException.class, () -> adminSql("update terminology_release_signature set signature='x' where tenant_id=?", c.tenant)); assertThrows(IllegalStateException.class, () -> adminSql("delete from terminology_release_signature where tenant_id=?", c.tenant));
        assertEquals(0L, in(() -> { com.opeshealth.medisentria.DatabaseScope.bind(db, principal(UUID.randomUUID(), "x").scope()); return db.queryForObject("select count(*) from terminology_release_signature", Long.class); }));
    }

    @Test void anIncompleteOrContradictorySettingStopsStartUp() throws Exception {
        String k = KEYS.privateFile(), p = KEYS.publicFile(); Path junk = Files.createTempFile("junk", ".pem"); TestKeys big = TestKeys.make("secp384r1");
        for (String[] bad : new String[][]{{"", k, p}, {"off", "", p}, {"platform", "", ""}, {"platform", k, ""}, {"platform", "", p}, {"platform", k, OTHER.publicFile()}, {"platform", junk.toString(), p}, {"platform", k, "/nowhere/pub.pem"},
            {"platform", big.privateFile(), big.publicFile()}, {"external", "", ""}, {"external", k, p}, {"external", "", k}, {"Platform", k, p}, {"on", k, p}})
            assertThrows(IllegalStateException.class, () -> new CodeSetSigner(bad[0], bad[1], bad[2]), String.join(",", bad));
        assertEquals(CodeSetSigner.Mode.OFF, new CodeSetSigner("", "", "").mode()); assertEquals(CodeSetSigner.Mode.OFF, new CodeSetSigner("off", "", "").mode());
    }
}

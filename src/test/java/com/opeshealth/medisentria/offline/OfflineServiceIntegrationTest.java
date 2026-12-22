package com.opeshealth.medisentria.offline;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.healthcore.sync.clock.HybridLogicalClock.HlcStamp;
import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.offline.OfflineService.*;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.Signature;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** CORE-19-T01..T03 against PostgreSQL with real Ed25519 device signatures and the HealthCore hybrid logical clock. Synthetic data only. */
class OfflineServiceIntegrationTest extends FoundationTestBase {
    @Autowired OfflineService svc;
    @Autowired com.opeshealth.medisentria.foundation.settings.SettingsService settings;

    private record Ctx(UUID tenant, String admin, String officer, String operator) { Principal as(String who) { return principal(tenant, who); } }
    private Ctx ctx() {
        UUID t = UUID.randomUUID();
        Ctx c = new Ctx(t, subject("adm"), subject("fio"), subject("op"));
        grant(t, c.admin(), "device_admin", "offline_operations"); grant(t, c.officer(), "facility_integration_officer", "offline_operations"); grant(t, c.operator(), "device_operator", "offline_operations");
        return c;
    }
    private record Dev(UUID ref, KeyPair keys, String keyId, String pub) {}
    private Dev enroll(Ctx c, String operator) throws Exception {
        KeyPair kp = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        String pub = Base64.getEncoder().encodeToString(kp.getPublic().getEncoded());
        UUID ref = UUID.randomUUID();
        var v = svc.enroll(c.as(c.admin()), ref, "Synthetic tablet", operator, pub, Instant.now().plus(Duration.ofDays(30)));
        return new Dev(ref, kp, v.keyId(), pub);
    }
    private static String digest(String s) throws Exception { StringBuilder b = new StringBuilder(); for (byte x : MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8))) b.append(String.format("%02x", x)); return b.toString(); }
    private Tx tx(Dev d, long seq, String subject, int base, String content, long capturedMs, int counter) throws Exception { return tx(d, seq, subject, base, "DRAFT", content, capturedMs, counter, capturedMs); }
    private Tx tx(Dev d, long seq, String subject, int base, String finality, String content, long capturedMs, int counter, long hlcPhysical) throws Exception {
        String hlc = new HlcStamp(hlcPhysical, counter, d.keyId()).format();
        Tx unsigned = new Tx(seq, subject, base, finality, digest(content), capturedMs, hlc, "");
        Signature s = Signature.getInstance("Ed25519"); s.initSign(d.keys().getPrivate()); s.update(OfflineService.signingText(d.ref(), unsigned).getBytes(StandardCharsets.UTF_8));
        return new Tx(seq, subject, base, finality, unsigned.contentDigest(), capturedMs, hlc, Base64.getEncoder().encodeToString(s.sign()));
    }

    @Test void enrolDownloadCaptureReconnectAndReport() throws Exception { // CORE-19-T01
        Ctx c = ctx(); Dev d = enroll(c, c.operator());
        var ref = svc.referenceData(c.as(c.operator()), d.ref());
        assertEquals(64, ref.digest().length()); assertTrue(ref.validUntil().isBefore(Instant.now().plus(Duration.ofDays(8))));
        long now = System.currentTimeMillis(), twoDaysAgo = now - Duration.ofDays(2).toMillis();
        var r = svc.sync(c.as(c.operator()), d.ref(), List.of(tx(d, 1, "subject:a", 0, "a1", twoDaysAgo, 0), tx(d, 2, "subject:a", 1, "a2", twoDaysAgo + 1000, 0), tx(d, 3, "subject:b", 0, "b1", twoDaysAgo + 2000, 0)));
        assertEquals(3, r.acceptedThrough()); assertTrue(r.results().stream().allMatch(x -> x.outcome().equals("APPLIED")));
        assertEquals(List.of(1, 2, 1), r.results().stream().map(TxResult::appliedVersion).toList());
        var tv = svc.transactions(c.as(c.officer()), d.ref());
        assertEquals(3, tv.size());
        assertEquals(twoDaysAgo, tv.stream().filter(t -> t.localSeq() == 1).findFirst().get().capturedAt().toEpochMilli(), "queued records retain their source timestamp");
        assertTrue(tv.stream().allMatch(t -> HlcStamp.parse(t.serverHlc()) != null && HlcStamp.parse(t.deviceHlc()) != null));
        var sorted = tv.stream().sorted(java.util.Comparator.comparingLong(TxView::localSeq)).toList();
        assertTrue(HlcStamp.parse(sorted.get(2).serverHlc()).compareTo(HlcStamp.parse(sorted.get(0).serverHlc())) > 0, "the server clock follows what it has merged");
        var rep = svc.report(c.as(c.officer()));
        assertEquals(3, rep.applied()); assertEquals(0, rep.conflictsOpen()); assertTrue(rep.maxBacklogSeconds() >= Duration.ofDays(2).toSeconds() - 5, "backlog age is measured from the source timestamp");
        assertEquals(1L, rep.devicesByState().get("ENROLLED"));
    }

    @Test void repeatingAnEnrolmentStillSucceedsAfterTheLimitIsLowered() throws Exception {
        Ctx c = ctx();
        String pub = Base64.getEncoder().encodeToString(KeyPairGenerator.getInstance("Ed25519").generateKeyPair().getPublic().getEncoded());
        UUID ref = UUID.randomUUID(), change = UUID.randomUUID();
        Instant expires = Instant.now().plus(Duration.ofDays(30));
        var first = svc.enroll(c.as(c.admin()), ref, "Synthetic tablet", c.operator(), pub, expires);
        String proposer = subject("sec"), approver = subject("sec2");
        grant(c.tenant(), proposer, "security_admin", "foundation_administration"); grant(c.tenant(), approver, "security_admin", "foundation_administration");
        settings.propose(c.as(proposer), change, "offline.max-enrolment-days", 7L, "Synthetic reason");
        settings.decide(c.as(approver), change, "APPROVE", "Synthetic approval");
        assertEquals(first.expiresAt(), svc.enroll(c.as(c.admin()), ref, "Synthetic tablet", c.operator(), pub, expires).expiresAt());
        assertThrows(IllegalArgumentException.class, () -> svc.enroll(c.as(c.admin()), UUID.randomUUID(), "Synthetic tablet", c.operator(), pub, expires), "a new enrolment obeys the lowered limit");
    }

    @Test void unsafeOrAmbiguousOfflineActionsAreRejectedOrQuarantinedWithPriorStateKept() throws Exception { // CORE-19-T02
        Ctx c = ctx(); Dev d = enroll(c, c.operator());
        long now = System.currentTimeMillis();
        // Nothing final is decided offline.
        var r1 = svc.sync(c.as(c.operator()), d.ref(), List.of(tx(d, 1, "subject:x", 0, "FINAL", "x1", now - 5000, 0, now - 5000)));
        assertEquals("REJECTED", r1.results().getFirst().outcome()); assertEquals("OFFLINE_FINAL_NOT_ALLOWED", r1.results().getFirst().reason());
        // A device clock far in the future is quarantined and cannot drag the server clock forward.
        long future = now + Duration.ofDays(400).toMillis();
        var r2 = svc.sync(c.as(c.operator()), d.ref(), List.of(tx(d, 2, "subject:x", 0, "DRAFT", "x2", now - 4000, 0, future)));
        assertEquals("CLOCK_SKEW", r2.results().getFirst().reason());
        assertTrue(HlcStamp.parse(r2.results().getFirst().serverHlc()).physicalMs() < now + Duration.ofMinutes(5).toMillis(), "the server clock was not moved by the bad stamp");
        // A slow or long-offline clock is not skew: the record keeps its old source time and is applied.
        long old = now - Duration.ofDays(20).toMillis();
        var r3 = svc.sync(c.as(c.operator()), d.ref(), List.of(tx(d, 3, "subject:x", 0, "x3", old, 0)));
        assertEquals("APPLIED", r3.results().getFirst().outcome()); assertEquals(1, r3.results().getFirst().appliedVersion());
        // A stamp that does not belong to this device is refused.
        Dev other = enroll(c, subject("op2"));
        var forged = svc.sync(c.as(c.operator()), d.ref(), List.of(withStamp(d, tx(d, 4, "subject:y", 0, "y1", now - 3000, 0), new HlcStamp(now - 3000, 0, other.keyId()).format())));
        assertEquals("BAD_STAMP", forged.results().getFirst().reason());
        // Two devices edit the same record from the same base: the second is a conflict, never a silent overwrite, and a clock cannot pick the winner.
        Dev second = enroll(c, c.operator());
        var base = svc.sync(c.as(c.operator()), d.ref(), List.of(tx(d, 5, "subject:z", 0, "z-first", now - 2000, 0)));
        assertEquals(1, base.results().getFirst().appliedVersion());
        var clash = svc.sync(c.as(c.operator()), second.ref(), List.of(tx(second, 1, "subject:z", 0, "z-second-claims-earlier-clock", now - 10_000, 0)));
        assertEquals("CONFLICT", clash.results().getFirst().outcome(), "even with an earlier clock stamp the second edit does not overwrite");
        assertEquals(1, svc.report(c.as(c.officer())).conflictsOpen());
        assertThrows(FoundationExceptions.Denied.class, () -> svc.resolve(c.as(c.operator()), second.ref(), 1, "ACCEPT_DEVICE", "review:1"), "an operator is not a resolver");
        String both = subject("both"); grant(c.tenant(), both, "facility_integration_officer", "offline_operations"); grant(c.tenant(), both, "device_operator", "offline_operations");
        var selfOp = enroll(c, both);
        var own = svc.sync(c.as(both), selfOp.ref(), List.of(tx(selfOp, 1, "subject:z", 0, "z-own", now - 1000, 0)));
        assertEquals("CONFLICT", own.results().getFirst().outcome());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.resolve(c.as(both), selfOp.ref(), 1, "KEEP_SERVER", "review:2"), "nobody resolves their own device's conflict");
        assertEquals(1, denials(c.tenant(), "SELF_RESOLVE"));
        var resolved = svc.resolve(c.as(c.officer()), second.ref(), 1, "ACCEPT_DEVICE", "review:3");
        assertEquals("ACCEPT_DEVICE", resolved.resolution()); assertEquals(resolved, svc.resolve(c.as(c.officer()), second.ref(), 1, "ACCEPT_DEVICE", "review:3"));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.resolve(c.as(c.officer()), second.ref(), 1, "KEEP_SERVER", "review:4"));
        // Revocation: the device is refused afterwards, earlier state is kept, and the wipe is confirmed separately.
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.confirmWipe(c.as(c.admin()), d.ref(), "wipe:early"), "a wipe cannot be confirmed before revocation");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.revoke(principal(c.tenant(), c.admin(), false), d.ref(), "reason:lost"), "revocation needs recent multi-factor authentication");
        assertEquals("REVOKED", svc.revoke(c.as(c.admin()), d.ref(), "reason:lost").state());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.sync(c.as(c.operator()), d.ref(), List.of(tx(d, 6, "subject:z", 1, "late", now, 0))));
        assertEquals(1, denials(c.tenant(), "DEVICE_NOT_ACTIVE"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.referenceData(c.as(c.operator()), d.ref()));
        assertEquals(2, svc.transactions(c.as(c.officer()), d.ref()).stream().filter(t -> t.appliedVersion() != null).count(), "earlier applied state is retained");
        assertEquals(1, svc.report(c.as(c.officer())).wipeOutstanding());
        assertEquals("WIPE_CONFIRMED", svc.confirmWipe(c.as(c.admin()), d.ref(), "wipe:done").state());
        assertEquals(0, svc.report(c.as(c.officer())).wipeOutstanding());
        assertTrue(svc.report(c.as(c.officer())).rejectedDevices().contains(d.ref()));
        // Sequence gap: the server stops at the gap and says how far it got.
        var gap = svc.sync(c.as(c.operator()), second.ref(), List.of(tx(second, 2, "subject:q", 0, "q1", now, 0), tx(second, 4, "subject:q", 1, "q3", now, 0)));
        assertEquals(2, gap.acceptedThrough()); assertEquals(1, gap.results().size());
    }
    private Tx withStamp(Dev d, Tx t, String hlc) throws Exception {
        Tx unsigned = new Tx(t.localSeq(), t.subjectRef(), t.baseVersion(), t.finality(), t.contentDigest(), t.capturedAtMs(), hlc, "");
        Signature s = Signature.getInstance("Ed25519"); s.initSign(d.keys().getPrivate()); s.update(OfflineService.signingText(d.ref(), unsigned).getBytes(StandardCharsets.UTF_8));
        return new Tx(t.localSeq(), t.subjectRef(), t.baseVersion(), t.finality(), t.contentDigest(), t.capturedAtMs(), hlc, Base64.getEncoder().encodeToString(s.sign()));
    }

    @Test void replaysAreIdempotentConflictingReuseIsRefusedAndTenantsAreIsolated() throws Exception { // CORE-19-T03
        Ctx a = ctx(), b = ctx(); Dev d = enroll(a, a.operator());
        long now = System.currentTimeMillis();
        var batch = List.of(tx(d, 1, "subject:r", 0, "r1", now - 3000, 0), tx(d, 2, "subject:r", 1, "r2", now - 2000, 0));
        var first = svc.sync(a.as(a.operator()), d.ref(), batch);
        var again = svc.sync(a.as(a.operator()), d.ref(), batch); // timeout, then retry of the same batch
        assertEquals(first, again, "a replayed batch returns the same outcomes and creates nothing new");
        assertEquals(2, adminCount("select count(*) from offline_subject_version where tenant_id=? and subject_ref='subject:r'", a.tenant()));
        assertEquals(2, adminCount("select count(*) from offline_tx where tenant_id=? and device_ref=?", a.tenant(), d.ref()));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.sync(a.as(a.operator()), d.ref(), List.of(tx(d, 2, "subject:r", 1, "different content", now - 2000, 0))), "same sequence number, different content");
        assertEquals(1, denials(a.tenant(), "SEQ_REUSED"));
        // A tampered transaction fails its signature and nothing from the batch is stored.
        Tx good = tx(d, 3, "subject:r", 2, "r3", now - 1000, 0);
        Tx tampered = new Tx(4, "subject:r", 3, "DRAFT", digest("evil"), now, good.hlc(), good.signature());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.sync(a.as(a.operator()), d.ref(), List.of(good, tampered)));
        assertEquals(2, adminCount("select count(*) from offline_tx where tenant_id=? and device_ref=?", a.tenant(), d.ref()), "a bad signature stores nothing");
        assertEquals(1, denials(a.tenant(), "BAD_SIGNATURE"));
        // Only the enrolled operator may sync this device; another person with the same role is refused.
        String stranger = subject("stranger"); grant(a.tenant(), stranger, "device_operator", "offline_operations");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.sync(a.as(stranger), d.ref(), List.of(good)));
        assertEquals(1, denials(a.tenant(), "NOT_DEVICE_OPERATOR"));
        // Enrolment replay and key reuse.
        UUID ref2 = UUID.randomUUID(); Instant exp = Instant.now().plus(Duration.ofDays(10));
        String pub2 = Base64.getEncoder().encodeToString(KeyPairGenerator.getInstance("Ed25519").generateKeyPair().getPublic().getEncoded());
        var e1 = svc.enroll(a.as(a.admin()), ref2, "tab", a.operator(), pub2, exp);
        assertEquals(e1, svc.enroll(a.as(a.admin()), ref2, "tab", a.operator(), pub2, exp), "identical enrolment replay changes nothing");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.enroll(a.as(a.admin()), UUID.randomUUID(), "clone", a.operator(), d.pub(), exp), "one key, one device");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.enroll(a.as(a.admin()), ref2, "renamed", a.operator(), pub2, exp));
        assertEquals(e1.deviceRef(), ref2);
        assertThrows(IllegalArgumentException.class, () -> svc.enroll(a.as(a.admin()), UUID.randomUUID(), "bad key", a.operator(), "not-a-key", exp));
        // Another tenant sees and changes nothing.
        assertThrows(FoundationExceptions.Missing.class, () -> svc.detail(b.as(b.officer()), d.ref()));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.sync(b.as(b.operator()), d.ref(), List.of(good)));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.revoke(b.as(b.admin()), d.ref(), "reason:x"));
        assertTrue(svc.list(b.as(b.officer())).isEmpty()); assertEquals(0, svc.report(b.as(b.officer())).transactions());
        assertThrows(FoundationExceptions.Denied.class, () -> svc.list(a.as(a.operator())), "an operator may sync, not browse the device register");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.enroll(a.as(a.officer()), UUID.randomUUID(), "x", a.operator(), d.pub(), exp));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.list(a.as(subject("none"))));
        assertTrue(denials(a.tenant(), "NO_ACTIVE_GRANT") >= 1);
    }

    @Test void enrolmentReplayIsIdempotentWhateverTheSubMicrosecondPartOfTheExpiry() throws Exception { // CORE-19-T03 regression: PostgreSQL rounds nanoseconds to microseconds
        Ctx a = ctx();
        String pub = Base64.getEncoder().encodeToString(KeyPairGenerator.getInstance("Ed25519").generateKeyPair().getPublic().getEncoded());
        // 999,999,999 ns rounds up to the next second in PostgreSQL; the old millisecond comparison then saw a different expiry and refused the replay.
        Instant exp = Instant.now().plus(Duration.ofDays(10)).truncatedTo(java.time.temporal.ChronoUnit.SECONDS).plusNanos(999_999_999);
        UUID ref = UUID.randomUUID();
        var e1 = svc.enroll(a.as(a.admin()), ref, "tab", a.operator(), pub, exp);
        assertEquals(e1, svc.enroll(a.as(a.admin()), ref, "tab", a.operator(), pub, exp));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.enroll(a.as(a.admin()), ref, "tab", a.operator(), pub, exp.plusSeconds(1)));
    }
}

package com.opeshealth.medisentria.community;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.community.CommunityHealthService.*;
import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.offline.OfflineService;
import com.opeshealth.medisentria.workforce.HealthWorkerService;
import java.security.KeyPairGenerator;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Base64;
import java.util.UUID;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** MS-21-T01..T03 against PostgreSQL, reusing the real CORE-04 worker registry and CORE-19 device registry. All references are synthetic. */
class CommunityHealthIntegrationTest extends FoundationTestBase {
    @Autowired CommunityHealthService svc;
    @Autowired HealthWorkerService hw;
    @Autowired OfflineService offline;

    private record Ctx(UUID tenant, String sup, String sup2, String chw, String chw2, String fa, String rs, String dev) { Principal as(String who) { return principal(tenant, who); } }
    private Ctx ctx() {
        UUID t = UUID.randomUUID();
        Ctx c = new Ctx(t, subject("sup"), subject("sup"), subject("chw"), subject("chw"), subject("fa"), subject("rs"), subject("da"));
        grant(t, c.sup(), "chw_supervisor", "community_health"); grant(t, c.sup2(), "chw_supervisor", "community_health");
        grant(t, c.chw(), "chw", "community_health"); grant(t, c.chw2(), "chw", "community_health");
        grant(t, c.fa(), "facility_admin", "workforce_registry"); grant(t, c.rs(), "registry_steward", "workforce_registry");
        grant(t, c.dev(), "device_admin", "offline_operations");
        geography(t);
        return c;
    }
    /** A published synthetic geography: catchments are real areas of it. */
    private void geography(UUID t) {
        UUID v = UUID.randomUUID();
        adminSql("insert into geography_version(tenant_id,version_id,country_code,authority_ref,effective_from,source_hash,imported_by) values (?,?,'CM','authority:fixture','2020-01-01',?,'fixture')", t, v, "a".repeat(64));
        adminSql("insert into geography_unit(tenant_id,version_id,code,level,name,parent_code,valid_from) values (?,?,'CHW-R1','REGION','Fixture region',null,'2020-01-01'),(?,?,'CHW-D1','DISTRICT','Fixture district','CHW-R1','2020-01-01'),(?,?,'CHW-H1','HEALTH_AREA','Fixture health area','CHW-D1','2020-01-01')", t, v, t, v, t, v);
        adminSql("insert into geography_event(tenant_id,version_id,state,actor,approval_ref) values (?,?,'PUBLISHED','fixture','fixture:approval')", t, v);
    }
    private final java.util.Map<UUID, java.security.PrivateKey> keys = new java.util.concurrent.ConcurrentHashMap<>();
    private String sign(UUID task, Instant visit, Instant captured, UUID dev, String outcome) {
        java.security.PrivateKey k = keys.get(dev);
        if (k == null) return Base64.getEncoder().encodeToString(new byte[64]);
        try {
            var s = java.security.Signature.getInstance("Ed25519"); s.initSign(k);
            s.update(CommunityHealthService.visitSigningText(task, visit, captured, dev, outcome).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(s.sign());
        } catch (Exception e) { throw new IllegalStateException(e); }
    }
    /** Captures as the enrolled device would: the values are signed with that device's private key. */
    private TaskView capture(Principal p, UUID task, Instant visit, Instant captured, UUID dev, String outcome) {
        return svc.captureVisit(p, task, visit, captured, dev, outcome, outcome == null || visit == null || captured == null ? "x" : sign(task, visit, captured, dev, outcome));
    }
    private static LocalDate d(int days) { return LocalDate.now().plusDays(days); }
    /** Registers the subject as an ACTIVE community health worker through the real registry. */
    private UUID worker(Ctx c, String subject, boolean activate) {
        UUID id = hw.invite(c.as(c.fa()), UUID.randomUUID(), subject, "facility:syn-chw", "CHW").workerId();
        hw.verify(c.as(c.rs()), id, "licence:" + subject, d(365), "appointment:" + subject);
        if (activate) hw.grantScope(c.as(c.fa()), id, "scope:catchment-1", d(0), d(180));
        return id;
    }
    private UUID device(Ctx c, String operator) throws Exception {
        var pair = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        String pub = Base64.getEncoder().encodeToString(pair.getPublic().getEncoded());
        UUID ref = UUID.randomUUID();
        keys.put(ref, pair.getPrivate());
        offline.enroll(c.as(c.dev()), ref, "Synthetic phone", operator, pub, Instant.now().plus(Duration.ofDays(30)));
        return ref;
    }
    private TaskView task(Ctx c, UUID worker) { return svc.assign(c.as(c.sup()), UUID.randomUUID(), worker, "geo:CHW-H1", "household:" + UUID.randomUUID().toString().substring(0, 8), d(3)); }

    @Test void assignCaptureOfflineReferAndReview() throws Exception { // MS-21-T01
        Ctx c = ctx(); UUID w = worker(c, c.chw(), true); UUID dev = device(c, c.chw());
        UUID id = UUID.randomUUID();
        var a = svc.assign(c.as(c.sup()), id, w, "geo:CHW-H1", "household:syn-0001", d(2));
        assertEquals("ASSIGNED", a.status()); assertEquals(c.chw(), a.workerRef());
        Instant visit = Instant.now().minus(Duration.ofHours(3)), cap = Instant.now().minus(Duration.ofHours(2));
        var v = capture(c.as(c.chw()), id, visit, cap, dev, "FOLLOW_UP_NEEDED");
        assertEquals("VISITED", v.status()); assertTrue(v.syncLagSeconds() >= 7000, "sync lag is receipt minus device capture time");
        var r = svc.refer(c.as(c.chw()), id, "referral:syn-0001", "SMS_FALLBACK");
        assertEquals(1, r.referrals().size()); assertFalse(r.referrals().getFirst().acknowledged());
        var k = svc.acknowledge(c.as(c.sup()), id, "referral:syn-0001");
        assertTrue(k.referrals().getFirst().acknowledged());
        var rv = svc.review(c.as(c.sup2()), id, "ACCEPTED");
        assertEquals("REVIEWED", rv.status()); assertEquals(c.sup2(), rv.reviewedBy()); assertEquals(5, rv.timeline().size());
        assertEquals(rv, svc.detail(c.as(c.chw()), id));
        assertEquals(1, svc.tasks(c.as(c.sup()), "REVIEWED", "syn-0001").size());
        var rep = svc.report(c.as(c.sup()));
        assertEquals(1, rep.tasks()); assertEquals(1, rep.visitsCompleted()); assertEquals(1, rep.referralsAcknowledged()); assertEquals(1, rep.referralsByFallback());
        assertNotNull(rep.maxSyncLagSeconds()); assertNotNull(rep.sourceWatermark());
        assertEquals(4, adminCount("select count(*) from chw_event where tenant_id=?", c.tenant()));
    }

    @Test void invariantsMinimumDataTrustedDeviceAndUrgentReferralNeverDelayed() throws Exception { // MS-21-T02
        Ctx c = ctx(); UUID w = worker(c, c.chw(), true); UUID dev = device(c, c.chw());
        // Only an ACTIVE registered worker can be assigned.
        UUID inactive = worker(c, c.chw2(), false);
        assertThrows(FoundationExceptions.Rejected.class, () -> task(c, inactive));
        assertEquals(1, denials(c.tenant(), "WORKER_NOT_ACTIVE"));
        assertThrows(IllegalArgumentException.class, () -> svc.assign(c.as(c.sup()), UUID.randomUUID(), w, "geo:CHW-H1", "Jane Doe, 3 children", d(1)), "household is an opaque link, not member details");
        assertThrows(IllegalArgumentException.class, () -> svc.assign(c.as(c.sup()), UUID.randomUUID(), w, "geo:CHW-H1", "household:h", d(-1)));
        UUID id = task(c, w).taskId();
        // Urgent referral is accepted before any capture, sync or review.
        var r = svc.refer(c.as(c.chw()), id, "referral:urgent-1", "PHONE_FALLBACK");
        assertEquals("ASSIGNED", r.status()); assertEquals(1, r.referrals().size());
        assertThrows(IllegalArgumentException.class, () -> svc.refer(c.as(c.chw()), id, "referral:x", "CARRIER_PIGEON"));
        Instant now = Instant.now();
        assertThrows(IllegalArgumentException.class, () -> capture(c.as(c.chw()), id, now, now, dev, "free text notes"), "outcome is a code only");
        // Only the assigned worker, on their own enrolled, unrevoked device.
        UUID other = device(c, c.chw2());
        assertThrows(FoundationExceptions.Rejected.class, () -> capture(c.as(c.chw2()), id, now, now, other, "VISIT_COMPLETED"));
        assertEquals(1, denials(c.tenant(), "NOT_ASSIGNED_WORKER"));
        assertThrows(FoundationExceptions.Rejected.class, () -> capture(c.as(c.chw()), id, now, now, other, "VISIT_COMPLETED"));
        assertThrows(FoundationExceptions.Rejected.class, () -> capture(c.as(c.chw()), id, now, now, UUID.randomUUID(), "VISIT_COMPLETED"));
        assertEquals(2, denials(c.tenant(), "DEVICE_NOT_ENROLLED"));
        UUID lost = device(c, c.chw());
        offline.revoke(c.as(c.dev()), lost, "report:lost-device");
        assertThrows(FoundationExceptions.Rejected.class, () -> capture(c.as(c.chw()), id, now, now, lost, "VISIT_COMPLETED"));
        assertEquals(1, denials(c.tenant(), "DEVICE_NOT_TRUSTED"));
        assertThrows(IllegalArgumentException.class, () -> capture(c.as(c.chw()), id, now, now.plus(Duration.ofHours(1)), dev, "VISIT_COMPLETED"), "capture time in the future");
        assertThrows(IllegalArgumentException.class, () -> capture(c.as(c.chw()), id, now, now.minusSeconds(60), dev, "VISIT_COMPLETED"), "capture before the visit");
        assertEquals("ASSIGNED", svc.detail(c.as(c.sup()), id).status(), "every refusal leaves the task unchanged");
        // Review needs a captured visit and a reviewer other than the capturer.
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.review(c.as(c.sup()), id, "ACCEPTED"));
        String dual = subject("dual"); grant(c.tenant(), dual, "chw", "community_health"); grant(c.tenant(), dual, "chw_supervisor", "community_health");
        UUID dw = worker(c, dual, true); UUID dd = device(c, dual);
        UUID own = task(c, dw).taskId();
        capture(c.as(dual), own, now.minusSeconds(30), now, dd, "VISIT_COMPLETED");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.review(c.as(dual), own, "ACCEPTED"));
        assertEquals(1, denials(c.tenant(), "REVIEWER_IS_CAPTURER"));
        svc.refer(c.as(dual), own, "referral:dual-1", "APP");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.acknowledge(c.as(dual), own, "referral:dual-1"));
        assertEquals(1, denials(c.tenant(), "SELF_ACKNOWLEDGEMENT"));
        // A returned visit can be captured again; a referral is still accepted after review.
        capture(c.as(c.chw()), id, now.minusSeconds(30), now, dev, "NOT_AT_HOME");
        assertEquals("RETURNED", svc.review(c.as(c.sup()), id, "RETURNED").status());
        assertEquals("VISITED", capture(c.as(c.chw()), id, now.minusSeconds(10), now, dev, "VISIT_COMPLETED").status());
        assertEquals("REVIEWED", svc.review(c.as(c.sup()), id, "ACCEPTED").status());
        assertThrows(FoundationExceptions.Conflict.class, () -> capture(c.as(c.chw()), id, now.minusSeconds(5), now, dev, "VISIT_COMPLETED"));
        assertEquals(2, svc.refer(c.as(c.chw()), id, "referral:urgent-2", "APP").referrals().size());
        var rep = svc.report(c.as(c.chw()));
        assertEquals(3, rep.referrals()); assertEquals(3, rep.referralsUnacknowledged());
    }

    @Test void replaysConflictsRolesTenantIsolationAndMissingIsNotZero() throws Exception { // MS-21-T03
        Ctx a = ctx(), b = ctx();
        var empty = svc.report(a.as(a.sup()));
        assertNull(empty.maxSyncLagSeconds()); assertNull(empty.sourceWatermark());
        UUID w = worker(a, a.chw(), true); UUID dev = device(a, a.chw());
        UUID id = UUID.randomUUID();
        var t = svc.assign(a.as(a.sup()), id, w, "geo:CHW-H1", "household:h1", d(1));
        assertEquals(t, svc.assign(a.as(a.sup()), id, w, "geo:CHW-H1", "household:h1", d(1)), "replay returns the stored record");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.assign(a.as(a.sup()), id, w, "geo:CHW-H1", "household:h2", d(1)));
        Instant now = Instant.now();
        var v = capture(a.as(a.chw()), id, now.minusSeconds(60), now.minusSeconds(30), dev, "VISIT_COMPLETED");
        assertEquals(v, capture(a.as(a.chw()), id, now.minusSeconds(60), now.minusSeconds(30), dev, "VISIT_COMPLETED"), "offline replay");
        assertThrows(FoundationExceptions.Conflict.class, () -> capture(a.as(a.chw()), id, now.minusSeconds(60), now.minusSeconds(30), dev, "NOT_AT_HOME"));
        var r = svc.refer(a.as(a.chw()), id, "referral:r1", "APP");
        assertEquals(r, svc.refer(a.as(a.chw()), id, "referral:r1", "APP"));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.refer(a.as(a.chw()), id, "referral:r1", "SMS_FALLBACK"));
        var k = svc.acknowledge(a.as(a.sup()), id, "referral:r1");
        assertEquals(k, svc.acknowledge(a.as(a.sup()), id, "referral:r1"));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.acknowledge(a.as(a.sup()), id, "referral:none"));
        var rv = svc.review(a.as(a.sup()), id, "ACCEPTED");
        assertEquals(rv, svc.review(a.as(a.sup()), id, "ACCEPTED"));
        assertEquals(4, adminCount("select count(*) from chw_event where tenant_id=?", a.tenant()), "replays add no events");
        // Roles: a worker cannot assign or review; a supervisor cannot capture; no grant, no read; a worker sees only their own tasks.
        assertThrows(FoundationExceptions.Denied.class, () -> task(new Ctx(a.tenant(), a.chw(), null, null, null, null, null, null), w));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.review(a.as(a.chw()), id, "ACCEPTED"));
        assertThrows(FoundationExceptions.Denied.class, () -> capture(a.as(a.sup()), id, now, now, dev, "VISIT_COMPLETED"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.tasks(a.as(subject("none")), null, null));
        assertTrue(denials(a.tenant(), "NO_ACTIVE_GRANT") >= 4);
        assertEquals(0, svc.tasks(a.as(a.chw2()), null, null).size());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.detail(a.as(a.chw2()), id));
        assertThrows(IllegalArgumentException.class, () -> svc.tasks(a.as(a.sup()), "UNKNOWN", null));
        // Tenant isolation: neither the task nor the other tenant's worker is visible.
        assertThrows(FoundationExceptions.Missing.class, () -> svc.detail(b.as(b.sup()), id));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.refer(b.as(b.chw()), id, "referral:b1", "APP"));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.assign(b.as(b.sup()), UUID.randomUUID(), w, "geo:CHW-H1", "household:h1", d(1)));
        assertEquals(0, svc.tasks(b.as(b.sup()), null, null).size());
    }

    @Test void referralOwnershipConcurrentCaptureAndListFiltersBeforeLimit() throws Exception { // MS-21-T03 review fixes
        Ctx a = ctx();
        UUID w = worker(a, a.chw(), true), w2 = worker(a, a.chw2(), true); UUID dev = device(a, a.chw());
        UUID id = task(a, w).taskId();
        // A worker cannot refer (or read through a replay) another worker's task; the denial is audited.
        svc.refer(a.as(a.chw()), id, "referral:own-1", "APP");
        long before = denials(a.tenant(), "NOT_ASSIGNED_WORKER");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.refer(a.as(a.chw2()), id, "referral:other-1", "APP"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.refer(a.as(a.chw2()), id, "referral:own-1", "APP"), "replay does not leak the task");
        assertEquals(before + 2, denials(a.tenant(), "NOT_ASSIGNED_WORKER"));
        assertEquals(1, svc.detail(a.as(a.sup()), id).referrals().size());
        assertEquals(2, svc.refer(a.as(a.sup()), id, "referral:sup-1", "PHONE_FALLBACK").referrals().size(), "a supervisor may still refer");
        // Concurrent different captures: the per-task lock lets exactly one through.
        Instant now = Instant.now();
        ExecutorService ex = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch go = new CountDownLatch(1);
            var f1 = ex.submit(() -> { go.await(); return capture(a.as(a.chw()), id, now.minusSeconds(60), now.minusSeconds(30), dev, "VISIT_COMPLETED"); });
            var f2 = ex.submit(() -> { go.await(); return capture(a.as(a.chw()), id, now.minusSeconds(50), now.minusSeconds(20), dev, "NOT_AT_HOME"); });
            go.countDown();
            int ok = 0, conflict = 0;
            for (var f : java.util.List.of(f1, f2)) {
                try { f.get(60, TimeUnit.SECONDS); ok++; } catch (ExecutionException e) { if (e.getCause() instanceof FoundationExceptions.Conflict) conflict++; else throw e; }
            }
            assertEquals(1, ok); assertEquals(1, conflict);
        } finally { ex.shutdownNow(); }
        assertEquals(1, adminCount("select count(*) from chw_event where tenant_id=? and task_id=? and kind='VISIT_CAPTURED'", a.tenant(), id));
        // 600 newer tasks of another worker do not hide this worker's task or an older search/status match behind the limit.
        adminSql("insert into chw_task(tenant_id,task_id,worker_id,catchment_ref,household_link,due_date,assigned_by,created_at) select ?,gen_random_uuid(),?,'catchment:bulk','household:b'||g,current_date+1,?,clock_timestamp()+g*interval '1 second' from generate_series(1,600) g",
            a.tenant(), w2, a.sup());
        var mine = svc.tasks(a.as(a.chw()), null, null);
        assertEquals(1, mine.size()); assertEquals(id, mine.getFirst().taskId());
        assertEquals(id, svc.tasks(a.as(a.sup()), "VISITED", null).getFirst().taskId());
        assertEquals(1, svc.tasks(a.as(a.sup()), null, "geo:CHW-H1").size());
        var firstPage = svc.tasksPage(a.as(a.sup()), "ASSIGNED", null, null, null);
        assertEquals(200, firstPage.items().size()); assertNotNull(firstPage.nextCursor());
        assertEquals(600, svc.tasks(a.as(a.sup()), "ASSIGNED", null).size(), "every page, none lost or repeated");
        assertEquals(600, new java.util.HashSet<>(svc.tasks(a.as(a.sup()), "ASSIGNED", null).stream().map(t -> t.taskId()).toList()).size());
    }

    @Test void aCaptureMustBeSignedByTheEnrolledDeviceAndCatchmentsArePublishedAreas() throws Exception { // MS-21 signed offline capture, catchment model
        Ctx c = ctx(); UUID w = worker(c, c.chw(), true); UUID dev = device(c, c.chw()); UUID other = device(c, c.chw());
        UUID id = task(c, w).taskId();
        Instant visit = Instant.now().minusSeconds(120), cap = Instant.now().minusSeconds(60);
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.captureVisit(c.as(c.chw()), id, visit, cap, dev, "VISIT_COMPLETED", sign(id, visit, cap, other, "VISIT_COMPLETED")), "signed by another device");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.captureVisit(c.as(c.chw()), id, visit, cap, dev, "VISIT_COMPLETED", sign(id, visit, cap, dev, "NOT_AT_HOME")), "outcome altered after signing");
        assertThrows(IllegalArgumentException.class, () -> svc.captureVisit(c.as(c.chw()), id, visit, cap, dev, "VISIT_COMPLETED", null), "unsigned");
        assertEquals(2, denials(c.tenant(), "BAD_SIGNATURE"));
        assertEquals(0, adminCount("select count(*) from chw_event where tenant_id=? and task_id=? and kind='VISIT_CAPTURED'", c.tenant(), id), "nothing stored from a bad signature");
        assertEquals("VISITED", capture(c.as(c.chw()), id, visit, cap, dev, "VISIT_COMPLETED").status());
        assertEquals(1, adminCount("select count(*) from chw_event where tenant_id=? and task_id=? and device_signature is not null", c.tenant(), id), "the signature is kept as evidence");
        // Catchments: only a published area below region level.
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.assign(c.as(c.sup()), UUID.randomUUID(), w, "catchment:free-text", "household:h", d(1)));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.assign(c.as(c.sup()), UUID.randomUUID(), w, "geo:NOWHERE", "household:h", d(1)));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.assign(c.as(c.sup()), UUID.randomUUID(), w, "geo:CHW-R1", "household:h", d(1)));
        assertEquals("ASSIGNED", svc.assign(c.as(c.sup()), UUID.randomUUID(), w, "geo:CHW-D1", "household:h", d(1)).status());
        assertEquals(1, denials(c.tenant(), "CATCHMENT_TOO_COARSE"));
    }

    @Test void anIdenticalCaptureReplayAtANanosecondEdgeIsNotARequestIdReuse() throws Exception { // replay precision regression
        // PostgreSQL keeps microseconds and rounds anything finer, so a time ending in 999,999,999 ns used to land in the next
        // millisecond and the identical replay was refused as REQUEST_ID_REUSED.
        Ctx c = ctx(); UUID w = worker(c, c.chw(), true); UUID dev = device(c, c.chw());
        UUID id = task(c, w).taskId();
        Instant visit = Instant.now().minus(Duration.ofHours(3)).truncatedTo(java.time.temporal.ChronoUnit.SECONDS).plusNanos(999_999_999);
        Instant cap = Instant.now().minus(Duration.ofHours(2)).truncatedTo(java.time.temporal.ChronoUnit.SECONDS).plusNanos(999_999_999);
        var first = capture(c.as(c.chw()), id, visit, cap, dev, "VISIT_COMPLETED");
        assertEquals(first, capture(c.as(c.chw()), id, visit, cap, dev, "VISIT_COMPLETED"), "identical replay is accepted unchanged");
        assertEquals(1, adminCount("select count(*) from chw_event where tenant_id=? and kind='VISIT_CAPTURED'", c.tenant()));
    }

}

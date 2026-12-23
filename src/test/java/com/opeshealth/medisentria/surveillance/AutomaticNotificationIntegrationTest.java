package com.opeshealth.medisentria.surveillance;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.surveillance.NotificationAutomationService.*;
import com.opeshealth.medisentria.surveillance.SurveillanceService.*;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Function;
import java.util.stream.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.*;

/** MS-04: notifications the system prepares by itself and corrections it sends by itself, against a local synthetic recipient. Synthetic data only. */
class AutomaticNotificationIntegrationTest extends FoundationTestBase {
    static final String SYSTEM = "ICD-10-WHO", VERSION = "2019", CODE = "A00", RECIPIENT = "authority:national", SELF = NotificationAutomationService.ACTOR;
    private static final Queue<UUID> NAMED = IntStream.range(0, 30).mapToObj(i -> UUID.randomUUID()).collect(Collectors.toCollection(ConcurrentLinkedQueue::new));
    private static final String NAMED_TEXT = NAMED.stream().map(UUID::toString).collect(Collectors.joining(","));
    private static final List<Map<String, String>> RECEIVED = new CopyOnWriteArrayList<>();
    private static volatile Function<Map<String, String>, Object[]> answer; // message -> status, body, delay
    private static final HttpServer SERVER = server();
    @Autowired SurveillanceService svc;
    @Autowired EpisodeService episodes;
    @Autowired NotificationAutomationService automation;
    @Autowired NotificationCorrectionService corrections;
    @Autowired NotificationDeliveryService delivery;
    @Autowired NotificationDispatcher dispatcher;
    @Autowired SurveillanceWorkService work;

    private static HttpServer server() {
        try {
            HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            s.setExecutor(Executors.newCachedThreadPool());
            s.createContext("/notifications", ex -> {
                var m = NotificationContract.read(ex.getRequestBody().readAllBytes());
                RECEIVED.add(m);
                Object[] a = answer.apply(m);
                try { if (a.length > 2) Thread.sleep((Integer) a[2]); byte[] b = ((String) a[1]).getBytes(StandardCharsets.UTF_8); ex.sendResponseHeaders((Integer) a[0], b.length == 0 ? -1 : b.length); ex.getResponseBody().write(b); }
                catch (Exception gone) { /* the sender hung up */ } finally { ex.close(); }
            });
            s.start();
            return s;
        } catch (Exception ex) { throw new ExceptionInInitializerError(ex); }
    }
    @DynamicPropertySource static void properties(DynamicPropertyRegistry r) {
        r.add("app.notify.mode", () -> "https"); r.add("app.notify.url", () -> "http://127.0.0.1:" + SERVER.getAddress().getPort() + "/notifications"); r.add("app.notify.bearer", () -> "synthetic-token");
        r.add("app.notify.organisations", () -> NAMED_TEXT); r.add("app.notify.allow-loopback-http", () -> "true"); r.add("app.notify.allow-private-network", () -> "true"); r.add("app.notify.timeout-seconds", () -> "1");
        r.add("app.notify.max-attempts", () -> "2"); r.add("app.notify.first-retry-seconds", () -> "3600"); r.add("app.notify.interval-seconds", () -> "3600");
    }
    @AfterAll static void stop() { SERVER.stop(0); }
    private static Object[] says(Map<String, String> m, String status) { String k = m.get("idempotencyKey"); return new Object[] { 200, HttpsNotificationSenderTest.receipt(k, status, status.equals("ACCEPTED") ? "NAT-" + k.substring(0, 8) : null) }; }
    @BeforeEach void accepting() { answer = m -> says(m, "ACCEPTED"); }

    private record Ctx(UUID tenant, String officer, String district, String proposer, String approver) { Principal as(String who) { return principal(tenant, who); } }
    private Ctx ctx(UUID tenant, boolean facility) {
        Ctx c = new Ctx(tenant, subject("off"), subject("dis"), subject("pol"), subject("apr"));
        for (String g : List.of(c.proposer(), c.approver())) grant(tenant, g, "government_reviewer", "disease_surveillance");
        grant(tenant, c.officer(), "surveillance_officer", "disease_surveillance"); grant(tenant, c.district(), "district_officer", "disease_surveillance"); grant(tenant, NotificationDispatcher.ACTOR, "notification_dispatcher", "disease_surveillance");
        UUID id = UUID.randomUUID();
        svc.proposePolicy(c.as(c.proposer()), new PolicyCommand(id, SYSTEM, VERSION, CODE, 24, "synthetic-legal-basis", 21));
        svc.decidePolicy(c.as(c.approver()), id, "APPROVE", "approval:syn");
        if (facility) {
            adminSql("insert into facility_submission(tenant_id,facility_ref,revision,official_code,authority_ref,registry_basis,licence_ref,licence_expiry,geography_code,representative_ref,submitted_by) values (?,?,1,'SYN-F1','SYN-AUTH','SYNTHETIC_MOCK','lic',current_date+90,'CM','rep','fixture')", tenant, FACILITY);
            adminSql("insert into facility_event(tenant_id,facility_ref,revision,state,actor) values (?,?,1,'ACTIVATED','fixture')", tenant, FACILITY);
        }
        return c;
    }
    private Ctx named() { return ctx(NAMED.remove(), true); }
    private static SettingCommand rule(String mode) { return new SettingCommand(UUID.randomUUID(), "RULE", SYSTEM, VERSION, CODE, mode, mode.equals("OFF") ? null : RECIPIENT); }
    private static SettingCommand recipient(String mode) { return new SettingCommand(UUID.randomUUID(), "RECIPIENT", null, null, null, mode, RECIPIENT); }
    private SettingView approve(Ctx c, SettingCommand s) { automation.propose(c.as(c.proposer()), s); return automation.decide(c.as(c.approver()), s.settingId(), "APPROVE", "approval:syn"); }
    private Ctx set(Ctx c, String mode, String correctionMode) { approve(c, recipient(correctionMode)); approve(c, rule(mode)); return c; }
    private UUID signal(Ctx c) { return svc.ingest(c.as(c.officer()), new IngestCommand(UUID.randomUUID(), "evidence:" + UUID.randomUUID(), "v1", "link:" + UUID.randomUUID(), SYSTEM, VERSION, CODE, Instant.now().minusSeconds(3600))).signalId(); }
    private SignalView classified(Ctx c, String as) { UUID s = signal(c); return svc.classify(c.as(c.district()), s, as); }
    private NotificationView read(Ctx c, UUID id) { return svc.notificationDetail(c.as(c.district()), id); }
    private UUID episode(Ctx c, UUID signal) { return episodes.attach(c.as(c.district()), new EpisodeService.AttachCommand(UUID.randomUUID(), signal, null)).episodeId(); }
    private NotificationCorrectionService.CorrectionView correction(Ctx c, UUID notification) { return corrections.page(c.as(c.officer()), notification, null, null).items().getFirst(); }
    private static List<Map<String, String>> sentAbout(UUID notification) { return RECEIVED.stream().filter(m -> notification.toString().equals(m.get("notificationReference"))).toList(); }
    private long audited(Ctx c, String action, String actor) { return adminCount("select count(*) from audit_event where tenant_id=? and action=? and actor=? and decision='ALLOW'", c.tenant(), action, actor); }
    /** Time passes (privileged fixture): whatever was waiting is due now. */
    private void later(Ctx c) {
        for (String t : List.of("notification_transmission_event", "notification_correction_transmission_event")) {
            adminSql("alter table " + t + " disable trigger immutable_" + t);
            try { adminSql("update " + t + " set next_at=now()-interval '1 second' where tenant_id=? and next_at is not null", c.tenant()); } finally { adminSql("alter table " + t + " enable trigger immutable_" + t); }
        }
    }
    private static String reason(org.junit.jupiter.api.function.Executable x) { return assertThrows(FoundationExceptions.Rejected.class, x).reason(); }

    // ---------- settings ----------
    @Test void nothingIsAutomaticUntilASettingIsApprovedByASecondPerson() {
        Ctx c = named();
        assertNull(classified(c, "CONFIRMED").notificationId(), "off is the default");
        assertEquals("RECIPIENT_NOT_APPROVED", reason(() -> automation.propose(c.as(c.proposer()), rule("PREPARE"))));
        var r = recipient("BY_HAND"); automation.propose(c.as(c.proposer()), r);
        assertEquals("RECIPIENT_NOT_APPROVED", reason(() -> automation.propose(c.as(c.proposer()), rule("PREPARE"))), "a proposal is not an approval");
        automation.decide(c.as(c.approver()), r.settingId(), "APPROVE", "approval:syn");
        assertEquals("NO_APPROVED_POLICY", reason(() -> automation.propose(c.as(c.proposer()), new SettingCommand(UUID.randomUUID(), "RULE", SYSTEM, VERSION, "Z99", "PREPARE", RECIPIENT))));
        var s = rule("PREPARE_AND_SEND"); var proposed = automation.propose(c.as(c.proposer()), s);
        assertEquals(proposed, automation.propose(c.as(c.proposer()), s)); assertFalse(proposed.inForce());
        assertNull(classified(c, "CONFIRMED").notificationId(), "a proposal changes nothing");
        assertEquals("SELF_APPROVAL", reason(() -> automation.decide(c.as(c.proposer()), s.settingId(), "APPROVE", "approval:syn")));
        assertEquals("STEP_UP_REQUIRED", assertThrows(FoundationExceptions.Denied.class, () -> automation.decide(principal(c.tenant(), c.approver(), false), s.settingId(), "APPROVE", "approval:syn")).reason());
        for (String who : List.of(c.officer(), c.district())) {
            assertThrows(FoundationExceptions.Denied.class, () -> automation.propose(c.as(who), rule("OFF"))); assertThrows(FoundationExceptions.Denied.class, () -> automation.decide(c.as(who), s.settingId(), "APPROVE", "approval:syn"));
        }
        assertThrows(IllegalArgumentException.class, () -> automation.propose(c.as(c.proposer()), rule("AUTOMATIC")));
        Ctx other = named();
        assertThrows(FoundationExceptions.Missing.class, () -> automation.decide(other.as(other.approver()), s.settingId(), "APPROVE", "approval:syn"));
        assertTrue(automation.page(other.as(other.officer()), null, null).items().isEmpty());
        assertTrue(automation.decide(c.as(c.approver()), s.settingId(), "APPROVE", "approval:syn").inForce());
        assertEquals("QUEUED", read(c, classified(c, "CONFIRMED").notificationId()).delivery().state());
        assertTrue(approve(c, rule("OFF")).inForce());
        assertNull(classified(c, "CONFIRMED").notificationId(), "the latest approval counts");
        assertEquals(1, automation.page(c.as(c.officer()), null, null).items().stream().filter(v -> v.kind().equals("RULE") && v.inForce()).count());
        assertThrows(RuntimeException.class, () -> db.update("update notification_setting set mode='PREPARE'"), "append only");
    }

    // ---------- preparing ----------
    @Test void aDraftIsPreparedByTheSystemAndSentByAnOfficer() {
        Ctx c = set(named(), "PREPARE", "BY_HAND");
        var s = classified(c, "PROBABLE"); var n = read(c, s.notificationId());
        assertEquals("DRAFT", n.state()); assertTrue(n.preparedBySystem()); assertEquals(SELF, n.createdBy()); assertEquals(RECIPIENT, n.recipientRef()); assertEquals("synthetic-legal-basis", n.legalBasis());
        assertEquals(s.eventTime().plus(Duration.ofHours(24)), n.deadline()); assertNull(n.delivery(), "a person sends it"); assertNull(n.sentBy());
        assertEquals(1, audited(c, "NOTIFICATION_PREPARE", SELF)); assertEquals(0, audited(c, "NOTIFICATION_PREPARE", c.district()));
        assertEquals(s, svc.classify(c.as(c.district()), s.signalId(), "PROBABLE"));
        assertEquals("NOTIFICATION_EXISTS", assertThrows(FoundationExceptions.Conflict.class, () -> svc.prepare(c.as(c.officer()), new PrepareCommand(UUID.randomUUID(), s.signalId(), "authority:other"))).reason());
        dispatcher.sendFor(c.tenant()); assertTrue(sentAbout(n.notificationId()).isEmpty());
        assertEquals(c.officer(), svc.send(c.as(c.officer()), n.notificationId(), "DIRECT").sentBy());
        dispatcher.sendFor(c.tenant());
        var done = read(c, n.notificationId());
        assertEquals("ACKNOWLEDGED", done.state()); assertEquals(c.officer(), done.sentBy()); assertEquals("PROBABLE", sentAbout(n.notificationId()).getFirst().get("classification"));
        var hand = classified(c, "CONFIRMED").notificationId();
        assertEquals(c.officer(), svc.send(c.as(c.officer()), hand, "FACILITY").sentBy());
    }

    @Test void prepareAndSendGoesOutByItselfAndStaysWithStaffWhenItCannot() {
        Ctx c = set(named(), "PREPARE_AND_SEND", "BY_HAND");
        UUID n = classified(c, "CONFIRMED").notificationId();
        assertEquals("QUEUED", read(c, n).delivery().state()); assertEquals(SELF, read(c, n).sentBy());
        dispatcher.sendFor(c.tenant()); dispatcher.sendFor(c.tenant());
        assertEquals("ACKNOWLEDGED", read(c, n).state()); assertEquals(1, sentAbout(n).size());
        Ctx unnamed = set(ctx(UUID.randomUUID(), true), "PREPARE_AND_SEND", "BY_HAND");
        var held = read(unnamed, classified(unnamed, "CONFIRMED").notificationId());
        assertEquals("DRAFT", held.state()); assertNull(held.delivery()); assertEquals("NOTIFICATION_SENDING_NOT_CONFIGURED", held.heldBackReason());
        Ctx noFacility = set(ctx(NAMED.remove(), false), "PREPARE_AND_SEND", "BY_HAND");
        var h = read(noFacility, classified(noFacility, "CONFIRMED").notificationId());
        assertEquals("FACILITY_CODE_MISSING", h.heldBackReason()); assertEquals(1, work.workPage(noFacility.as(noFacility.officer()), null, null).items().size(), "it is on the list with its deadline");
        assertNull(svc.send(noFacility.as(noFacility.officer()), h.notificationId(), "OHN").heldBackReason());
    }

    @Test void neverTwoNotificationsForOneCaseEvenWhenEverybodyActsAtOnce() throws Exception {
        Ctx c = set(named(), "PREPARE", "BY_HAND");
        String second = subject("dis"); grant(c.tenant(), second, "district_officer", "disease_surveillance");
        for (int round = 0; round < 5; round++) {
            UUID s = signal(c);
            try (var pool = Executors.newFixedThreadPool(6)) {
                var start = new CountDownLatch(1);
                var runs = IntStream.range(0, 6).mapToObj(i -> pool.submit(() -> { start.await(); try {
                    if (i < 4) svc.classify(c.as(i % 2 == 0 ? c.district() : second), s, "CONFIRMED"); else svc.prepare(c.as(c.officer()), new PrepareCommand(UUID.randomUUID(), s, RECIPIENT));
                } catch (FoundationExceptions.Conflict | FoundationExceptions.Rejected expected) { /* too early or too late */ } return null; })).toList();
                start.countDown(); for (var f : runs) f.get(30, TimeUnit.SECONDS);
            }
            assertEquals(1, adminCount("select count(*) from notification where signal_id=?", s)); assertEquals(1, adminCount("select count(*) from case_signal_event where signal_id=? and state='CLASSIFIED'", s));
            for (int version : new int[] { 1, 2 }) assertThrows(IllegalStateException.class, () -> adminSql("insert into notification(tenant_id,notification_id,signal_id,recipient_ref,legal_basis,deadline,notification_version,created_by) values (?,?,?,'x','x',now(),?,'fixture')", c.tenant(), UUID.randomUUID(), s, version), "the database refuses it too");
        }
    }

    @Test void aDraftIsWithdrawnWithAReasonWhenTheCaseIsRetractedOrReclassified() {
        Ctx c = set(named(), "PREPARE_AND_SEND", "AUTOMATIC");
        var gone = classified(c, "CONFIRMED"); svc.retract(c.as(c.district()), gone.signalId(), "ENTERED_IN_ERROR");
        var w = read(c, gone.notificationId()); assertEquals("WITHDRAWN", w.state()); assertEquals("SIGNAL_RETRACTED", w.withdrawnReason());
        var s = classified(c, "SUSPECTED"); UUID ep = episode(c, s.signalId());
        episodes.correct(c.as(c.district()), ep, "CONFIRMED", "LAB_REVIEW");
        assertEquals("SIGNAL_RECLASSIFIED", read(c, s.notificationId()).withdrawnReason());
        var now = svc.signalDetail(c.as(c.district()), s.signalId());
        assertNotEquals(s.notificationId(), now.notificationId()); assertEquals("DRAFT", now.notificationState());
        assertEquals(2, read(c, now.notificationId()).version()); assertEquals(1, svc.signalsPage(c.as(c.district()), "SUSPECTED", null, null).items().size(), "a second version does not repeat the case in the list");
        assertTrue(corrections.page(c.as(c.officer()), null, null, null).items().isEmpty(), "nothing went out, so nothing is owed");
        dispatcher.sendFor(c.tenant());
        assertTrue(sentAbout(gone.notificationId()).isEmpty()); assertTrue(sentAbout(s.notificationId()).isEmpty());
        assertEquals("CONFIRMED", sentAbout(now.notificationId()).getFirst().get("classification"), "the new draft carries the new facts");
        assertEquals(1, audited(c, "NOTIFICATION_WITHDRAW", c.district()) - 1);
    }

    @Test void aFailureNeverBlocksTheClassificationAndStaffSeeIt() {
        Ctx c = named(); approve(c, recipient("BY_HAND")); approve(c, rule("PREPARE"));
        UUID setting = automation.page(c.as(c.officer()), null, null).items().stream().filter(v -> v.kind().equals("RECIPIENT")).findFirst().orElseThrow().settingId();
        automation.decide(c.as(c.approver()), setting, "END", "approval:end");
        var s = classified(c, "CONFIRMED");
        assertEquals("CLASSIFIED", s.state()); assertNull(s.notificationId()); assertEquals("RECIPIENT_NOT_APPROVED", s.notificationProblem());
        var item = work.workPage(c.as(c.officer()), null, null).items().getFirst();
        assertEquals("NOTIFICATION_NOT_PREPARED", item.kind()); assertEquals(s.signalId(), item.id()); assertEquals("RECIPIENT_NOT_APPROVED", item.reason()); assertEquals(s.eventTime().plus(Duration.ofHours(24)), item.deadline());
        assertEquals(1, audited(c, "NOTIFICATION_PREPARE_FAILED", SELF));
        svc.prepare(c.as(c.officer()), new PrepareCommand(UUID.randomUUID(), s.signalId(), RECIPIENT));
        assertNull(svc.signalDetail(c.as(c.officer()), s.signalId()).notificationProblem()); assertEquals("NOTIFICATION", work.workPage(c.as(c.officer()), null, null).items().getFirst().kind());
        // A fault in the database itself, not a refusal.
        approve(c, recipient("BY_HAND"));
        adminSql("create function synthetic_fault() returns trigger language plpgsql as $$ begin if new.tenant_id='" + c.tenant() + "' then raise exception 'synthetic fault'; end if; return new; end $$");
        adminSql("create trigger synthetic_fault before insert on notification for each row execute function synthetic_fault()");
        try {
            var f = classified(c, "CONFIRMED");
            assertEquals("CLASSIFIED", f.state()); assertEquals("PREPARATION_ERROR", f.notificationProblem());
            svc.retract(c.as(c.district()), f.signalId(), "ENTERED_IN_ERROR");
            assertNull(svc.signalDetail(c.as(c.officer()), f.signalId()).notificationProblem(), "a withdrawn case needs no notification");
        } finally { adminSql("drop trigger synthetic_fault on notification"); adminSql("drop function synthetic_fault()"); }
    }

    // ---------- corrections ----------
    /** A case with an episode whose notification went out and was confirmed by the recipient. */
    private record Sent(SignalView signal, UUID episode, UUID notification) {}
    private Sent sent(Ctx c) { var s = classified(c, "SUSPECTED"); UUID e = episode(c, s.signalId()); dispatcher.sendFor(c.tenant()); assertEquals("ACKNOWLEDGED", read(c, s.notificationId()).state()); return new Sent(s, e, s.notificationId()); }

    @Test void aCorrectionGoesOutByItselfAndRefersToTheOriginalReceipt() {
        Ctx c = set(named(), "PREPARE_AND_SEND", "AUTOMATIC"); Sent x = sent(c);
        episodes.correct(c.as(c.district()), x.episode(), "CONFIRMED", "LAB_REVIEW"); episodes.correct(c.as(c.district()), x.episode(), "CONFIRMED", "LAB_REVIEW");
        var q = correction(c, x.notification());
        assertEquals("TO_SEND", q.state()); assertEquals("QUEUED", q.delivery().state()); assertEquals(SELF, q.sentBy()); assertEquals(read(c, x.notification()).receiptRef(), q.originalReceiptRef());
        var item = work.workPage(c.as(c.officer()), null, null).items().getFirst(); assertEquals("CORRECTION", item.kind()); assertEquals("QUEUED", item.status()); assertEquals(x.notification(), item.recordRef()); assertNull(item.deadline());
        answer = m -> { Object[] a = says(m, "ACCEPTED"); return new Object[] { a[0], ((String) a[1]).replace("\"1.0\"", "\"1.1\"") }; };
        dispatcher.sendFor(c.tenant()); dispatcher.sendFor(c.tenant());
        var done = correction(c, x.notification());
        assertEquals("ACKNOWLEDGED", done.state()); assertEquals("DIRECT", done.route()); assertNotNull(done.receiptRef()); assertEquals("DELIVERED", done.delivery().state());
        var messages = sentAbout(x.notification()); assertEquals(2, messages.size());
        var m = messages.getLast();
        assertEquals("CORRECTION", m.get("messageType")); assertEquals("1.1", m.get("contractVersion")); assertEquals("RECLASSIFIED", m.get("correctionKind")); assertEquals("CONFIRMED", m.get("classification")); assertEquals("1", m.get("correctionNumber"));
        assertEquals(read(c, x.notification()).receiptRef(), m.get("originalReceiptRef")); assertEquals(messages.getFirst().get("idempotencyKey"), m.get("originalIdempotencyKey")); assertEquals("SYN-F1", m.get("facilityOfficialCode"));
        assertFalse(m.toString().contains("LAB_REVIEW"), "what a person typed as the reason stays here"); assertFalse(m.toString().contains("link:"));
        svc.retract(c.as(c.district()), x.signal().signalId(), "SOURCE_RETRACTED"); dispatcher.sendFor(c.tenant());
        var last = sentAbout(x.notification()).getLast(); assertEquals("WITHDRAWN", last.get("correctionKind")); assertEquals("2", last.get("correctionNumber")); assertNull(last.get("classification"));
        assertTrue(work.workPage(c.as(c.officer()), null, null).items().isEmpty()); assertEquals(2, audited(c, "NOTIFICATION_CORRECTION_DELIVERY", NotificationDispatcher.ACTOR));
    }

    @Test void byHandIsTheDefaultAndAPersonMayStillUseTheConnection() {
        Ctx c = set(named(), "PREPARE_AND_SEND", "BY_HAND"); Sent x = sent(c);
        episodes.correct(c.as(c.district()), x.episode(), "PROBABLE", "LAB_REVIEW"); dispatcher.sendFor(c.tenant());
        var v = correction(c, x.notification()); assertEquals("TO_SEND", v.state()); assertNull(v.delivery()); assertTrue(v.sendingPossible()); assertEquals(1, sentAbout(x.notification()).size());
        assertThrows(FoundationExceptions.Denied.class, () -> corrections.send(c.as(c.district()), v.correctionId(), "DIRECT"));
        var q = corrections.send(c.as(c.officer()), v.correctionId(), "DIRECT"); assertEquals(q, corrections.send(c.as(c.officer()), v.correctionId(), "DIRECT")); assertEquals(c.officer(), q.sentBy());
        assertEquals(1, delivery.sendWaiting(c.as(c.officer())).delivered()); assertEquals("ACKNOWLEDGED", correction(c, x.notification()).state());
        // Delivered by hand: the connection never carried the notification, so it does not carry the correction either.
        approve(c, recipient("AUTOMATIC"));
        var s = classified(c, "CONFIRMED"); svc.send(c.as(c.officer()), s.notificationId(), "FACILITY"); svc.acknowledge(c.as(c.district()), s.notificationId(), "receipt:paper"); svc.retract(c.as(c.district()), s.signalId(), "SOURCE_RETRACTED");
        var hand = correction(c, s.notificationId()); assertNull(hand.delivery()); assertFalse(hand.sendingPossible()); assertEquals("receipt:paper", hand.originalReceiptRef());
        assertEquals("ORIGINAL_NOT_CONFIRMED", reason(() -> corrections.send(c.as(c.officer()), hand.correctionId(), "DIRECT")));
        assertEquals("SENT", corrections.send(c.as(c.officer()), hand.correctionId(), "FACILITY").state());
    }

    @Test void aCorrectionIsNeverDeliveredBeforeItsOriginal() {
        Ctx c = set(named(), "PREPARE_AND_SEND", "AUTOMATIC"); var s = classified(c, "SUSPECTED"); UUID e = episode(c, s.signalId()), n = s.notificationId();
        answer = m -> new Object[] { 503, "" }; dispatcher.sendFor(c.tenant());
        episodes.correct(c.as(c.district()), e, "CONFIRMED", "LAB_REVIEW");
        assertEquals("DRAFT", read(c, n).state(), "the recipient may already have it, so it is not withdrawn"); assertNull(correction(c, n).delivery());
        assertEquals("ORIGINAL_NOT_CONFIRMED", reason(() -> corrections.send(c.as(c.officer()), correction(c, n).correctionId(), "DIRECT")));
        accepting(); later(c); dispatcher.sendFor(c.tenant()); dispatcher.sendFor(c.tenant());
        assertEquals("ACKNOWLEDGED", correction(c, n).state());
        assertEquals(Arrays.asList(null, null, "CORRECTION"), sentAbout(n).stream().map(m -> m.get("messageType")).toList());
        assertEquals("SUSPECTED", sentAbout(n).get(1).get("classification"), "the original is repeated unchanged");
    }

    @Test void aCaseWithdrawnWhileTheAnswerIsUnknownStillOwesACorrection() throws Exception {
        Ctx c = set(named(), "PREPARE_AND_SEND", "AUTOMATIC"); var s = classified(c, "CONFIRMED"); UUID n = s.notificationId();
        var arrived = new CountDownLatch(1); var release = new CountDownLatch(1);
        answer = m -> { if (m.get("messageType") == null) { arrived.countDown(); try { release.await(900, TimeUnit.MILLISECONDS); } catch (InterruptedException ex) { Thread.currentThread().interrupt(); } } return says(m, "ACCEPTED"); };
        try (var pool = Executors.newSingleThreadExecutor()) {
            var run = pool.submit(() -> dispatcher.sendFor(c.tenant()));
            assertTrue(arrived.await(10, TimeUnit.SECONDS));
            svc.retract(c.as(c.district()), s.signalId(), "ENTERED_IN_ERROR");
            assertEquals("WITHDRAWN", correction(c, n).kind()); assertNull(correction(c, n).delivery());
            release.countDown(); run.get(20, TimeUnit.SECONDS);
        }
        assertEquals("WITHDRAWN", read(c, n).state());
        dispatcher.sendFor(c.tenant());
        assertEquals("ACKNOWLEDGED", correction(c, n).state()); assertEquals("WITHDRAWN", sentAbout(n).getLast().get("correctionKind"));
    }

    @Test void anUnansweredCorrectionIsRepeatedWithTheSameKeyThenWaitsForAPerson() {
        Ctx c = set(named(), "PREPARE_AND_SEND", "AUTOMATIC"); Sent x = sent(c);
        answer = m -> new Object[] { 503, "" };
        svc.retract(c.as(c.district()), x.signal().signalId(), "SOURCE_RETRACTED"); dispatcher.sendFor(c.tenant());
        var v = correction(c, x.notification()); assertEquals("RETRY", v.delivery().state()); assertNotNull(v.delivery().nextAttemptAt()); assertEquals("TO_SEND", v.state(), "an unclear outcome is never shown as sent");
        dispatcher.sendFor(c.tenant()); assertEquals(2, sentAbout(x.notification()).size(), "not before the wait is over");
        later(c); dispatcher.sendFor(c.tenant()); later(c); dispatcher.sendFor(c.tenant());
        assertEquals("FAILED", correction(c, x.notification()).delivery().state()); assertEquals("FAILED", work.workPage(c.as(c.officer()), null, null).items().getFirst().status());
        answer = m -> new Object[] { 422, "{\"error\":\"REJECTED\",\"reason\":\"UNSUPPORTED_CONTRACT\"}" };
        corrections.send(c.as(c.officer()), v.correctionId(), "DIRECT"); dispatcher.sendFor(c.tenant());
        assertEquals("REFUSED", correction(c, x.notification()).delivery().state()); assertEquals("UNSUPPORTED_CONTRACT", correction(c, x.notification()).delivery().authorityReason());
        accepting(); corrections.send(c.as(c.officer()), v.correctionId(), "DIRECT"); dispatcher.sendFor(c.tenant());
        assertEquals("ACKNOWLEDGED", correction(c, x.notification()).state());
        var m = sentAbout(x.notification()); assertEquals(5, m.size()); assertEquals(1, Set.copyOf(m.subList(1, 5)).size(), "every attempt is the same message under one key");
    }

    @Test void correctionsKeepTheirOrderAndALaterOneReplacesOneWithoutAClearAnswer() {
        Ctx c = set(named(), "PREPARE_AND_SEND", "AUTOMATIC"); Sent x = sent(c);
        answer = m -> new Object[] { 503, "" };
        episodes.correct(c.as(c.district()), x.episode(), "PROBABLE", "LAB_REVIEW"); dispatcher.sendFor(c.tenant());
        accepting(); episodes.correct(c.as(c.district()), x.episode(), "CONFIRMED", "LAB_REVIEW"); later(c); dispatcher.sendFor(c.tenant()); later(c); dispatcher.sendFor(c.tenant());
        assertEquals(List.of("ACKNOWLEDGED", "REPLACED"), corrections.page(c.as(c.officer()), x.notification(), null, null).items().stream().map(NotificationCorrectionService.CorrectionView::state).toList());
        assertEquals(Arrays.asList(null, "1", "2"), sentAbout(x.notification()).stream().map(m -> m.get("correctionNumber")).toList());
        // Under review at the recipient: the next correction waits for the decision.
        answer = m -> says(m, "HELD"); episodes.correct(c.as(c.district()), x.episode(), "PROBABLE", "SECOND_REVIEW"); dispatcher.sendFor(c.tenant());
        svc.retract(c.as(c.district()), x.signal().signalId(), "SOURCE_RETRACTED"); dispatcher.sendFor(c.tenant());
        assertEquals("3", sentAbout(x.notification()).getLast().get("correctionNumber")); assertEquals("QUEUED", correction(c, x.notification()).delivery().state());
        accepting(); later(c); dispatcher.sendFor(c.tenant()); dispatcher.sendFor(c.tenant());
        assertEquals(Arrays.asList(null, "1", "2", "3", "3", "4"), sentAbout(x.notification()).stream().map(m -> m.get("correctionNumber")).toList());
        assertTrue(corrections.page(c.as(c.officer()), null, null, null).items().isEmpty());
    }

    @Test void twoRunsAndTwoReviewersAtOnceMakeOneCorrectionAndSendItOnce() throws Exception {
        Ctx c = set(named(), "PREPARE_AND_SEND", "AUTOMATIC"); Sent x = sent(c);
        answer = m -> { Object[] a = says(m, "ACCEPTED"); return new Object[] { a[0], a[1], 300 }; };
        try (var pool = Executors.newFixedThreadPool(4)) {
            for (var f : IntStream.range(0, 4).mapToObj(i -> pool.submit(() -> episodes.correct(c.as(c.district()), x.episode(), "CONFIRMED", "LAB_REVIEW"))).toList()) f.get(30, TimeUnit.SECONDS);
            assertEquals(1, corrections.page(c.as(c.officer()), x.notification(), null, null).items().size());
            for (var f : IntStream.range(0, 4).mapToObj(i -> pool.submit(() -> dispatcher.sendFor(c.tenant()))).toList()) f.get(30, TimeUnit.SECONDS);
        }
        assertEquals(2, sentAbout(x.notification()).size()); assertEquals("ACKNOWLEDGED", correction(c, x.notification()).state());
    }

    @Test void anotherFacilityOrOrganisationNeitherSeesNorSendsIt() {
        Ctx c = set(named(), "PREPARE_AND_SEND", "AUTOMATIC"), other = named(); Sent x = sent(c);
        svc.retract(c.as(c.district()), x.signal().signalId(), "SOURCE_RETRACTED"); UUID id = correction(c, x.notification()).correctionId();
        String elsewhere = subject("fac"); grant(c.tenant(), elsewhere, "surveillance_officer", "disease_surveillance", "facility:" + UUID.randomUUID());
        for (Principal p : List.of(c.as(elsewhere), other.as(other.officer()))) {
            assertEquals(new NotificationDeliveryService.RunResult(0, 0, 0, 0, 0, 0), delivery.sendWaiting(p)); assertTrue(work.workPage(p, null, null).items().isEmpty());
            assertThrows(FoundationExceptions.Missing.class, () -> corrections.send(p, id, "DIRECT"));
        }
        assertEquals(1, delivery.sendWaiting(c.as(c.officer())).delivered());
    }
}

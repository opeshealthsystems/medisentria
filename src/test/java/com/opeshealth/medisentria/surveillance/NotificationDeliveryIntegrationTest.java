package com.opeshealth.medisentria.surveillance;

import static org.junit.jupiter.api.Assertions.*;

import com.nimbusds.jose.*;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.*;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.*;
import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.surveillance.SurveillanceService.*;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.stream.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.*;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.*;

/**
 * MS-04 delivery to the authority and the national intake, with sending configured against a local synthetic receiver that keeps what it was sent by idempotency key, as a real authority must.
 * Synthetic data only.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class NotificationDeliveryIntegrationTest extends FoundationTestBase {
    static final String SYSTEM = "ICD-10-WHO", VERSION = "2019", CODE = "A00", ISSUER = "https://synthetic.invalid/medisentria-delivery";
    /** Organisations the operator named, one per test. */
    private static final Queue<UUID> NAMED = IntStream.range(0, 20).mapToObj(i -> UUID.randomUUID()).collect(Collectors.toCollection(ConcurrentLinkedQueue::new));
    private static final String NAMED_TEXT = NAMED.stream().map(UUID::toString).collect(Collectors.joining(","));
    private static final RSAKey KEY = key();
    private static final Map<String, List<String>> RECEIVED = new ConcurrentHashMap<>(); // idempotency key -> bodies
    private static volatile Function<String, Object[]> answer; // key -> status, body, delay
    private static final HttpServer SERVER = server();
    @Autowired SurveillanceService svc;
    @Autowired NotificationDeliveryService delivery;
    @Autowired NotificationDispatcher dispatcher;
    @Autowired NotificationIntakeService intake;
    @Autowired NotificationAutomationService automation;
    @Autowired NotificationCorrectionService corrections;
    @Autowired EpisodeService episodes;
    @Value("${local.server.port}") int port;

    private static RSAKey key() { try { return new RSAKeyGenerator(2048).keyID("synthetic").generate(); } catch (JOSEException ex) { throw new ExceptionInInitializerError(ex); } }
    private static HttpServer server() {
        try {
            HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            s.setExecutor(Executors.newCachedThreadPool());
            byte[] jwks = new JWKSet(KEY.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
            s.createContext("/jwks", ex -> { ex.getResponseHeaders().set("Content-Type", "application/json"); ex.sendResponseHeaders(200, jwks.length); ex.getResponseBody().write(jwks); ex.close(); });
            s.createContext("/notifications", ex -> {
                String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8), k = ex.getRequestHeaders().getFirst("Idempotency-Key");
                RECEIVED.computeIfAbsent(k, x -> new CopyOnWriteArrayList<>()).add(body);
                Object[] a = answer.apply(k);
                try { if (a.length > 2) Thread.sleep((Integer) a[2]); byte[] b = ((String) a[1]).getBytes(StandardCharsets.UTF_8); ex.sendResponseHeaders((Integer) a[0], b.length == 0 ? -1 : b.length); ex.getResponseBody().write(b); }
                catch (Exception gone) { /* the sender hung up */ } finally { ex.close(); }
            });
            s.start();
            return s;
        } catch (Exception ex) { throw new ExceptionInInitializerError(ex); }
    }
    @DynamicPropertySource static void properties(DynamicPropertyRegistry r) {
        String base = "http://127.0.0.1:" + SERVER.getAddress().getPort();
        r.add("app.auth.issuer", () -> ISSUER); r.add("app.auth.jwks-uri", () -> base + "/jwks");
        r.add("app.notify.mode", () -> "https"); r.add("app.notify.url", () -> base + "/notifications"); r.add("app.notify.bearer", () -> "synthetic-token"); r.add("app.notify.organisations", () -> NAMED_TEXT);
        r.add("app.notify.allow-loopback-http", () -> "true"); r.add("app.notify.allow-private-network", () -> "true"); r.add("app.notify.timeout-seconds", () -> "1");
        r.add("app.notify.max-attempts", () -> "2"); r.add("app.notify.first-retry-seconds", () -> "3600"); r.add("app.notify.interval-seconds", () -> "3600");
    }
    @AfterAll static void stop() { SERVER.stop(0); }
    @BeforeEach void accepting() { answer = k -> new Object[] { 200, HttpsNotificationSenderTest.receipt(k, "ACCEPTED", "NAT-" + k.substring(0, 8)) }; }

    private record Ctx(UUID tenant, String officer, String district) { Principal as(String who) { return principal(tenant, who); } }
    private Ctx ctx(UUID tenant) {
        Ctx c = new Ctx(tenant, subject("off"), subject("dis"));
        String a = subject("pol"), b = subject("apr");
        grant(tenant, a, "government_reviewer", "disease_surveillance"); grant(tenant, b, "government_reviewer", "disease_surveillance");
        grant(tenant, c.officer(), "surveillance_officer", "disease_surveillance"); grant(tenant, c.district(), "district_officer", "disease_surveillance");
        UUID id = UUID.randomUUID();
        svc.proposePolicy(principal(tenant, a), new PolicyCommand(id, SYSTEM, VERSION, CODE, 24, "synthetic-legal-basis", 21));
        svc.decidePolicy(principal(tenant, b), id, "APPROVE", "approval:syn");
        return c;
    }
    private void facility(UUID tenant, UUID ref, String code) {
        adminSql("insert into facility_submission(tenant_id,facility_ref,revision,official_code,authority_ref,registry_basis,licence_ref,licence_expiry,geography_code,representative_ref,submitted_by) values (?,?,1,?,'SYN-AUTH','SYNTHETIC_MOCK','lic',current_date+90,'CM','rep','fixture')", tenant, ref, code);
        adminSql("insert into facility_event(tenant_id,facility_ref,revision,state,actor) values (?,?,1,'ACTIVATED','fixture')", tenant, ref);
    }
    private Ctx named() { Ctx c = ctx(NAMED.remove()); facility(c.tenant(), FACILITY, "SYN-F1"); return c; }
    private UUID prepared(Ctx c) {
        var s = svc.ingest(c.as(c.officer()), new IngestCommand(UUID.randomUUID(), "evidence:" + UUID.randomUUID(), "v1", "link:secret-person", SYSTEM, VERSION, CODE, Instant.now().minusSeconds(3600)));
        svc.classify(c.as(c.district()), s.signalId(), "CONFIRMED");
        UUID id = UUID.randomUUID();
        svc.prepare(c.as(c.officer()), new PrepareCommand(id, s.signalId(), "authority:national"));
        return id;
    }
    private NotificationView queue(Ctx c, UUID id) { return svc.send(c.as(c.officer()), id, "DIRECT"); }
    private NotificationView read(Ctx c, UUID id) { return svc.notificationDetail(c.as(c.district()), id); }
    /** Time passes (privileged fixture): whatever was waiting is due now. */
    private void later(UUID id) {
        adminSql("alter table notification_transmission_event disable trigger immutable_notification_transmission_event");
        try { adminSql("update notification_transmission_event set next_at=now()-interval '1 second' where notification_id=? and next_at is not null", id); }
        finally { adminSql("alter table notification_transmission_event enable trigger immutable_notification_transmission_event"); }
    }
    private String keyOf(UUID id) { try (var c = admin(); var s = c.prepareStatement("select idempotency_key from notification_transmission where notification_id=?")) { s.setObject(1, id); var rs = s.executeQuery(); rs.next(); return rs.getString(1); } catch (java.sql.SQLException ex) { throw new IllegalStateException(ex); } }

    @Test void aQueuedNotificationIsSentOnceAndTheAuthoritysReceiptAcknowledgesIt() {
        Ctx c = named(); UUID id = prepared(c);
        var q = queue(c, id);
        assertEquals("DRAFT", q.state(), "queued is not sent"); assertEquals("QUEUED", q.delivery().state()); assertTrue(q.sendingConfigured());
        assertEquals(q, queue(c, id), "asking twice queues once");
        assertEquals(1, svc.notificationsPage(c.as(c.district()), new ListFilter(null, null, "WAITING_TO_SEND", null), null, null).items().size());
        var r = delivery.sendWaiting(c.as(c.officer()));
        assertEquals(new NotificationDeliveryService.RunResult(1, 1, 0, 0, 0, 0), r);
        var v = read(c, id);
        assertEquals("ACKNOWLEDGED", v.state()); assertEquals("NAT-" + keyOf(id).substring(0, 8), v.receiptRef()); assertEquals("DIRECT", v.route()); assertEquals("DELIVERED", v.delivery().state());
        assertEquals(0, delivery.sendWaiting(c.as(c.officer())).attempted());
        String body = RECEIVED.get(keyOf(id)).getFirst();
        assertEquals(1, RECEIVED.get(keyOf(id)).size());
        assertEquals(new TreeSet<>(NotificationContract.FIELDS), new TreeSet<>(NotificationContract.read(body.getBytes(StandardCharsets.UTF_8)).keySet()));
        assertFalse(body.contains("secret-person"), "no link to a person leaves the system"); assertTrue(body.contains("SYN-F1"));
        assertEquals(1, adminCount("select count(*) from audit_event where tenant_id=? and action='NOTIFICATION_DELIVERY' and reason_code='DELIVERED'", c.tenant()));
    }

    @Test void anUnansweredAttemptIsRepeatedWithTheSameKeyThenStopsAndAPersonCanTryAgain() {
        Ctx c = named(); UUID id = prepared(c); queue(c, id);
        answer = k -> new Object[] { 200, HttpsNotificationSenderTest.receipt(k, "ACCEPTED", "NAT-LATE"), 2500 }; // the authority has it, but the answer comes too late
        assertEquals(1, delivery.sendWaiting(c.as(c.officer())).unanswered());
        var v = read(c, id);
        assertEquals("DRAFT", v.state(), "an unclear outcome is never shown as sent"); assertEquals("RETRY", v.delivery().state()); assertEquals("TIMED_OUT", v.delivery().reason()); assertNotNull(v.delivery().nextAttemptAt());
        assertEquals(0, delivery.sendWaiting(c.as(c.officer())).attempted(), "not before the wait is over");
        answer = k -> new Object[] { 503, "" };
        later(id); delivery.sendWaiting(c.as(c.officer()));
        v = read(c, id);
        assertEquals("FAILED", v.delivery().state()); assertEquals(2, v.delivery().attempts()); assertEquals(503, v.delivery().httpStatus());
        assertEquals(1, svc.notificationsPage(c.as(c.district()), new ListFilter(null, null, "NOT_DELIVERED", null), null, null).items().size());
        accepting();
        assertEquals("QUEUED", queue(c, id).delivery().state());
        assertEquals(1, delivery.sendWaiting(c.as(c.officer())).delivered());
        assertEquals("ACKNOWLEDGED", read(c, id).state());
        var bodies = RECEIVED.get(keyOf(id));
        assertEquals(3, bodies.size()); assertEquals(1, Set.copyOf(bodies).size(), "every attempt is the same message under one key");
    }

    @Test void aRefusalIsFinalUntilAPersonActsAndManualDeliveryStaysPossible() {
        Ctx c = named(); UUID id = prepared(c); queue(c, id);
        answer = k -> new Object[] { 422, "{\"error\":\"REJECTED\",\"reason\":\"UNSUPPORTED_CONTRACT\"}" };
        assertEquals(1, delivery.sendWaiting(c.as(c.officer())).refused());
        var v = read(c, id);
        assertEquals("REFUSED", v.delivery().state()); assertEquals("UNSUPPORTED_CONTRACT", v.delivery().authorityReason()); assertEquals("DRAFT", v.state());
        assertEquals(0, delivery.sendWaiting(c.as(c.officer())).attempted(), "a refusal is not repeated by itself");
        assertEquals("SENT", svc.send(c.as(c.officer()), id, "FACILITY").state());
        assertThrows(FoundationExceptions.Conflict.class, () -> queue(c, id), "delivered by hand: never sent a second time");
    }

    @Test void deliveringByHandStopsTheQueueAndARetractedCaseIsNotSent() {
        Ctx c = named(); UUID byHand = prepared(c), retracted = prepared(c); queue(c, byHand); queue(c, retracted);
        assertEquals("CANCELLED", svc.send(c.as(c.officer()), byHand, "FACILITY").delivery().state());
        svc.retract(c.as(c.district()), read(c, retracted).signalId(), "ENTERED_IN_ERROR");
        assertEquals(0, delivery.sendWaiting(c.as(c.officer())).attempted());
        assertEquals("CANCELLED", read(c, retracted).delivery().state());
        assertFalse(RECEIVED.containsKey(keyOf(byHand))); assertFalse(RECEIVED.containsKey(keyOf(retracted)));
    }

    @Test void aMessageHeldByTheAuthorityIsAskedAboutAgainUntilItIsDecided() {
        Ctx c = named(); UUID id = prepared(c); queue(c, id);
        answer = k -> new Object[] { 200, HttpsNotificationSenderTest.receipt(k, "HELD", null) };
        for (int i = 0; i < 3; i++) { later(id); assertEquals(1, delivery.sendWaiting(c.as(c.officer())).held(), "waiting for a person at the authority does not use up attempts"); }
        var v = read(c, id);
        assertEquals("SENT", v.state()); assertNull(v.receiptRef()); assertEquals("HELD", v.delivery().state()); assertEquals("CONDITION_UNKNOWN", v.delivery().authorityReason());
        accepting(); later(id); delivery.sendWaiting(c.as(c.officer()));
        assertEquals("ACKNOWLEDGED", read(c, id).state());
        assertEquals(1, adminCount("select count(*) from notification_event where notification_id=? and state='SENT'", id));
    }

    @Test void twoSendersAtOnceNeverSendTheSameMessageTwice() throws Exception {
        Ctx c = named(); UUID id = prepared(c); queue(c, id);
        answer = k -> new Object[] { 200, HttpsNotificationSenderTest.receipt(k, "ACCEPTED", "NAT-1"), 400 };
        try (var pool = Executors.newFixedThreadPool(4)) {
            var runs = IntStream.range(0, 4).mapToObj(i -> pool.submit(() -> delivery.sendWaiting(c.as(c.officer())).attempted())).toList();
            int total = 0; for (var f : runs) total += f.get();
            assertEquals(1, total);
        }
        assertEquals(1, RECEIVED.get(keyOf(id)).size());
    }

    @Test void theBackgroundSenderNeedsItsOwnRightAndLeavesAnAuditTrail() {
        Ctx c = named(); UUID id = prepared(c); queue(c, id);
        dispatcher.sendFor(c.tenant()); dispatcher.sendFor(c.tenant());
        assertEquals("QUEUED", read(c, id).delivery().state());
        assertEquals(1, adminCount("select count(*) from audit_event where tenant_id=? and actor=? and decision='DENY'", c.tenant(), NotificationDispatcher.ACTOR), "refused once, then it pauses");
        Ctx d = named(); UUID ok = prepared(d); queue(d, ok);
        grant(d.tenant(), NotificationDispatcher.ACTOR, "notification_dispatcher", "disease_surveillance");
        dispatcher.sendFor(d.tenant());
        assertEquals("ACKNOWLEDGED", read(d, ok).state());
        assertEquals("QUEUED", read(c, id).delivery().state(), "another organisation's queue is untouched");
        assertEquals(1, adminCount("select count(*) from audit_event where tenant_id=? and actor=? and action='NOTIFICATION_DELIVERY'", d.tenant(), NotificationDispatcher.ACTOR));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.notifications(principal(d.tenant(), NotificationDispatcher.ACTOR)), "it can do nothing else");
    }

    @Test void refusedRoleOtherOrganisationOtherFacilityAndUnconfiguredOrganisation() {
        Ctx c = named(); UUID id = prepared(c);
        assertThrows(FoundationExceptions.Denied.class, () -> svc.send(c.as(c.district()), id, "DIRECT"));
        assertThrows(FoundationExceptions.Denied.class, () -> delivery.sendWaiting(c.as(c.district())));
        Ctx other = named();
        assertThrows(FoundationExceptions.Missing.class, () -> queue(other, id));
        queue(c, id);
        assertEquals(0, delivery.sendWaiting(other.as(other.officer())).attempted());
        String elsewhere = subject("fac"); grant(c.tenant(), elsewhere, "surveillance_officer", "disease_surveillance", "facility:" + UUID.randomUUID());
        assertEquals(new NotificationDeliveryService.RunResult(0, 0, 0, 0, 0, 0), delivery.sendWaiting(c.as(elsewhere)), "another facility's queue is neither sent nor counted");
        Ctx unnamed = ctx(UUID.randomUUID()); facility(unnamed.tenant(), FACILITY, "SYN-F1"); UUID u = prepared(unnamed);
        assertFalse(read(unnamed, u).sendingConfigured());
        assertEquals("NOTIFICATION_SENDING_NOT_CONFIGURED", assertThrows(FoundationExceptions.Rejected.class, () -> queue(unnamed, u)).reason());
        assertEquals("SENT", svc.send(unnamed.as(unnamed.officer()), u, "FACILITY").state(), "recording by hand is unchanged");
        Ctx noCode = ctx(NAMED.remove()); UUID n = prepared(noCode);
        assertEquals("FACILITY_CODE_MISSING", assertThrows(FoundationExceptions.Rejected.class, () -> queue(noCode, n)).reason());
    }

    // ---------- national intake ----------
    private static Map<String, String> message(String facility, String code) {
        Map<String, String> m = new TreeMap<>(Map.of("contractVersion", "1.0", "idempotencyKey", UUID.randomUUID().toString(), "notificationReference", "ref-" + UUID.randomUUID(), "codeSystem", SYSTEM, "codeVersion", VERSION,
            "conditionCode", code, "facilityOfficialCode", facility, "eventTime", Instant.now().minusSeconds(60).toString(), "classification", "CONFIRMED", "deadline", Instant.now().plusSeconds(3600).toString()));
        m.put("legalBasis", "Synthetic law, article 1");
        return m;
    }
    private static byte[] bytes(Map<String, String> m) { return NotificationContract.write(m).getBytes(StandardCharsets.UTF_8); }
    private static Map<String, String> with(Map<String, String> m, String k, String v) { var x = new TreeMap<>(m); if (v == null) x.remove(k); else x.put(k, v); return x; }
    private record National(Ctx c, String client) { Principal sender() { return principal(c.tenant(), client); } Principal reviewer() { return principal(c.tenant(), c.district()); } }
    private National national() { Ctx c = ctx(UUID.randomUUID()); facility(c.tenant(), UUID.randomUUID(), "NAT-F1"); String client = subject("client"); grant(c.tenant(), client, "exchange_client", "disease_surveillance"); return new National(c, client); }

    @Test void aValidNotificationIsReceivedOnceAndGetsAReceipt() {
        National n = national(); var m = message("NAT-F1", CODE);
        var r = intake.receive(n.sender(), bytes(m));
        assertEquals("ACCEPTED", r.status()); assertNotNull(r.receiptRef());
        assertEquals(r, intake.receive(n.sender(), bytes(m)), "a repeat gets the same receipt");
        assertEquals(1, adminCount("select count(*) from notification_intake where tenant_id=?", n.c().tenant()));
        assertEquals("IDEMPOTENCY_KEY_REUSED", assertThrows(FoundationExceptions.Rejected.class, () -> intake.receive(n.sender(), bytes(with(m, "classification", "SUSPECTED")))).reason());
        assertEquals(1, intake.page(n.reviewer(), "ACCEPTED", null, null).items().size());
        assertThrows(FoundationExceptions.Denied.class, () -> intake.receive(n.reviewer(), bytes(m)));
        assertThrows(FoundationExceptions.Denied.class, () -> intake.page(n.sender(), null, null, null));
        National other = national();
        assertTrue(intake.page(other.reviewer(), null, null, null).items().isEmpty());
    }

    @Test void whatIsNotTheContractIsRefusedAndNothingOfItIsKept() {
        National n = national(); var m = message("NAT-F1", CODE);
        assertEquals("UNEXPECTED_FIELD", assertThrows(FoundationExceptions.Rejected.class, () -> intake.receive(n.sender(), bytes(with(m, "patientName", "Synthetic Person")))).reason());
        assertEquals("UNSUPPORTED_CONTRACT", assertThrows(FoundationExceptions.Rejected.class, () -> intake.receive(n.sender(), bytes(with(m, "contractVersion", "2.0")))).reason());
        for (String bad : List.of("", "x", "[]", "{\"a\":1}", "{\"a\":\"1\",\"a\":\"2\"}", "{} {}", "{\"a\":\"" + "x".repeat(20_000) + "\"}"))
            assertThrows(IllegalArgumentException.class, () -> intake.receive(n.sender(), bad.getBytes(StandardCharsets.UTF_8)), bad.substring(0, Math.min(20, bad.length())));
        assertThrows(IllegalArgumentException.class, () -> intake.receive(n.sender(), bytes(with(m, "idempotencyKey", null))));
        assertEquals(0, adminCount("select count(*) from notification_intake where tenant_id=?", n.c().tenant()));
        assertEquals(1, denials(n.c().tenant(), "UNEXPECTED_FIELD"));
    }

    @Test void aProblemHoldsTheMessageUntilASecondPersonDecides() {
        National n = national();
        var unknown = message("NOT-REGISTERED", "Z99");
        assertEquals("HELD", intake.receive(n.sender(), bytes(unknown)).status());
        var held = intake.page(n.reviewer(), "HELD", null, null).items().getFirst();
        assertEquals(List.of("FACILITY_UNKNOWN", "CONDITION_UNKNOWN"), held.problems()); assertTrue(held.correctable()); assertNull(held.receiptRef());
        assertEquals("INTAKE_STILL_UNRESOLVED", assertThrows(FoundationExceptions.Rejected.class, () -> intake.decide(n.reviewer(), held.intakeId(), new NotificationIntakeService.DecisionCommand("ACCEPT", "CONFIRMED", "NAT-F1", null))).reason());
        var fix = new NotificationIntakeService.DecisionCommand("ACCEPT", "CONFIRMED", "NAT-F1", CODE);
        assertThrows(FoundationExceptions.Denied.class, () -> intake.decide(n.sender(), held.intakeId(), fix));
        String both = n.client(); grant(n.c().tenant(), both, "district_officer", "disease_surveillance");
        assertEquals("SELF_REVIEW_INTAKE", assertThrows(FoundationExceptions.Rejected.class, () -> intake.decide(n.sender(), held.intakeId(), fix)).reason());
        assertThrows(FoundationExceptions.Missing.class, () -> { National o = national(); intake.decide(o.reviewer(), held.intakeId(), fix); });
        var done = intake.decide(n.reviewer(), held.intakeId(), fix);
        assertEquals("ACCEPTED", done.state()); assertEquals("NAT-F1", done.facilityOfficialCode());
        assertEquals(done, intake.decide(n.reviewer(), held.intakeId(), fix), "replay");
        assertThrows(FoundationExceptions.Conflict.class, () -> intake.decide(n.reviewer(), held.intakeId(), new NotificationIntakeService.DecisionCommand("REJECT", "WRONG", null, null)));
        assertEquals("ACCEPTED", intake.receive(n.sender(), bytes(unknown)).status(), "the sender asks again and gets the decision"); 
        // Invalid values are named but not stored, and cannot be accepted.
        var bad = with(with(message("NAT-F1", CODE), "conditionCode", "Mr Synthetic Person"), "eventTime", "yesterday");
        assertEquals("HELD", intake.receive(n.sender(), bytes(bad)).status());
        var v = intake.page(n.reviewer(), "HELD", null, null).items().getFirst();
        assertEquals(List.of("INVALID_CONDITION", "INVALID_EVENT_TIME"), v.problems()); assertNull(v.conditionCode()); assertFalse(v.correctable());
        assertEquals("INTAKE_MESSAGE_INVALID", assertThrows(FoundationExceptions.Rejected.class, () -> intake.decide(n.reviewer(), v.intakeId(), fix)).reason());
        intake.decide(n.reviewer(), v.intakeId(), new NotificationIntakeService.DecisionCommand("REJECT", "INVALID_MESSAGE", null, null));
        var again = intake.receive(n.sender(), bytes(bad));
        assertEquals("REJECTED", again.status()); assertEquals("INVALID_MESSAGE", again.reason()); assertNull(again.receiptRef());
        // The same notification under a new key is held, and a sender limited to one facility cannot speak for another.
        var first = message("NAT-F1", CODE); intake.receive(n.sender(), bytes(first));
        assertEquals("REFERENCE_REPEATED", intake.receive(n.sender(), bytes(with(first, "idempotencyKey", UUID.randomUUID().toString()))).reason());
        String limited = subject("limited"); grant(n.c().tenant(), limited, "exchange_client", "disease_surveillance", "facility:" + UUID.randomUUID());
        assertEquals("FACILITY_NOT_ALLOWED_FOR_SENDER", intake.receive(principal(n.c().tenant(), limited), bytes(message("NAT-F1", CODE))).reason());
    }

    private String token(UUID tenant, String subject, String scope) throws Exception {
        var claims = new JWTClaimsSet.Builder().issuer(ISSUER).audience("medisentria").subject(subject).jwtID("jti-" + UUID.randomUUID()).issueTime(Date.from(Instant.now().minusSeconds(5))).expirationTime(Date.from(Instant.now().plusSeconds(300)))
            .claim("tenant_id", tenant.toString()).claim("facility_id", FACILITY.toString()).claim("scope", scope).build();
        var jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("synthetic").build(), claims); jwt.sign(new RSASSASigner(KEY)); return jwt.serialize();
    }

    @Test void whatWeSendIsWhatOurOwnIntakeReceivesOverHttp() throws Exception {
        Ctx c = named(); UUID id = prepared(c); queue(c, id); delivery.sendWaiting(c.as(c.officer()));
        String payload = RECEIVED.get(keyOf(id)).getFirst(), url = "http://127.0.0.1:" + port + "/api/v1/surveillance/notification-intake";
        National n = national(); facility(n.c().tenant(), UUID.randomUUID(), "SYN-F1");
        var sender = new HttpsNotificationSender(url, Set.of(c.tenant()), new HttpsNotificationSender.Credentials(token(n.c().tenant(), n.client(), "surveillance:write"), "", "", "", ""), Duration.ofSeconds(20), true, true);
        var first = sender.send(keyOf(id), payload);
        assertEquals(NotificationSender.Kind.DELIVERED, first.kind(), first.toString()); assertEquals(first, sender.send(keyOf(id), payload));
        assertEquals(1, adminCount("select count(*) from notification_intake where tenant_id=?", n.c().tenant()));
        var anonymous = HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create(url)).header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(payload)).build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(401, anonymous.statusCode());
        var run = HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1/surveillance/notification-deliveries")).header("Authorization", "Bearer " + token(c.tenant(), c.officer(), "surveillance:write")).POST(HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(200, run.statusCode()); assertTrue(run.body().contains("\"stillWaiting\":0"), run.body());
    }

    // ---------- corrections received (version 1.1) ----------
    private static Map<String, String> correctionOf(Map<String, String> original, String receipt, int number, String classification) {
        Map<String, String> m = new TreeMap<>();
        for (String f : List.of("notificationReference", "codeSystem", "codeVersion", "conditionCode", "facilityOfficialCode", "eventTime")) m.put(f, original.get(f));
        m.put("contractVersion", "1.1"); m.put("messageType", "CORRECTION"); m.put("idempotencyKey", UUID.randomUUID().toString()); m.put("correctionReference", UUID.randomUUID().toString()); m.put("correctionNumber", String.valueOf(number));
        m.put("correctionKind", classification == null ? "WITHDRAWN" : "RECLASSIFIED"); m.put("originalIdempotencyKey", original.get("idempotencyKey")); m.put("originalReceiptRef", receipt);
        if (classification != null) m.put("classification", classification);
        return m;
    }
    private String refused(Principal sender, Map<String, String> m) { return assertThrows(FoundationExceptions.Rejected.class, () -> intake.receive(sender, bytes(m))).reason(); }
    private void setting(UUID tenant, String key, int value) {
        UUID id = UUID.randomUUID();
        adminSql("insert into policy_setting_proposal(tenant_id,proposal_id,setting_key,value,previous_value,reason,proposed_by) values (?,?,?,?,'1','synthetic','fixture')", tenant, id, key, String.valueOf(value));
        adminSql("insert into policy_setting_event(tenant_id,proposal_id,state,actor,reason) values (?,?,'APPROVED','fixture','synthetic')", tenant, id);
    }

    @Test void aReceivedCorrectionIsKeptBesideTheOriginalAndOnlyTheCorrectedFactsCount() {
        National n = national(); var m = message("NAT-F1", CODE); String receipt = intake.receive(n.sender(), bytes(m)).receiptRef();
        assertEquals(Map.of("CONFIRMED", 1L), intake.summary(n.reviewer()).byClassification());
        var first = correctionOf(m, receipt, 2, "PROBABLE");
        var r = intake.receive(n.sender(), bytes(first)); assertEquals("ACCEPTED", r.status()); assertEquals("1.1", r.contractVersion()); assertNotEquals(receipt, r.receiptRef());
        assertEquals(r, intake.receive(n.sender(), bytes(first)), "a repeat gets the same receipt");
        assertEquals("IDEMPOTENCY_KEY_REUSED", refused(n.sender(), with(first, "classification", "SUSPECTED"))); assertEquals("IDEMPOTENCY_KEY_REUSED", refused(n.sender(), with(message("NAT-F1", CODE), "idempotencyKey", first.get("idempotencyKey"))));
        var v = intake.page(n.reviewer(), "ACCEPTED", null, null).items(); assertEquals(1, v.size());
        assertEquals("CONFIRMED", v.getFirst().classification()); assertEquals("PROBABLE", v.getFirst().classificationNow()); assertEquals(List.of(r.receiptRef()), v.getFirst().corrections().stream().map(NotificationIntakeService.CorrectionView::receiptRef).toList());
        assertEquals(new NotificationIntakeService.Summary(1, Map.of("PROBABLE", 1L), 1, 0, 0), intake.summary(n.reviewer()));
        assertEquals("CORRECTION_OUT_OF_ORDER", refused(n.sender(), correctionOf(m, receipt, 1, "SUSPECTED"))); assertEquals("CORRECTION_OUT_OF_ORDER", refused(n.sender(), correctionOf(m, receipt, 2, "SUSPECTED")));
        intake.receive(n.sender(), bytes(correctionOf(m, receipt, 4, null)));
        assertEquals(new NotificationIntakeService.Summary(0, Map.of(), 0, 1, 0), intake.summary(n.reviewer())); assertTrue(intake.page(n.reviewer(), null, null, null).items().getFirst().withdrawn());
        assertThrows(IllegalStateException.class, () -> adminSql("update notification_intake_correction set classification='CONFIRMED' where tenant_id=?", n.c().tenant()), "append only");
        assertThrows(FoundationExceptions.Denied.class, () -> intake.summary(n.sender()));
        assertEquals(0, intake.summary(national().reviewer()).withdrawn());
    }

    @Test void aCorrectionThatDoesNotFitItsOriginalIsRefusedWithTheReason() {
        National n = national(); var m = message("NAT-F1", CODE); String receipt = intake.receive(n.sender(), bytes(m)).receiptRef(); var ok = correctionOf(m, receipt, 1, "PROBABLE");
        for (String unknown : List.of("receipt:" + UUID.randomUUID(), "paper-7")) assertEquals("ORIGINAL_UNKNOWN", refused(n.sender(), with(ok, "originalReceiptRef", unknown)));
        String second = subject("client"); grant(n.c().tenant(), second, "exchange_client", "disease_surveillance");
        assertEquals("ORIGINAL_FROM_ANOTHER_SENDER", refused(principal(n.c().tenant(), second), ok));
        National other = national(); assertEquals("ORIGINAL_UNKNOWN", refused(other.sender(), ok), "another organisation does not know it");
        for (var x : Map.of("conditionCode", "B54", "facilityOfficialCode", "NAT-F2", "eventTime", "2026-01-01T00:00:00Z", "notificationReference", "ref-other", "originalIdempotencyKey", "other-key-1").entrySet()) assertEquals("ORIGINAL_DIFFERENT", refused(n.sender(), with(ok, x.getKey(), x.getValue())));
        for (var x : Map.of("correctionNumber", "0", "correctionKind", "DELETED", "messageType", "OTHER", "classification", "MAYBE", "correctionReference", "Mr Person").entrySet()) assertEquals("INVALID_CORRECTION", refused(n.sender(), with(ok, x.getKey(), x.getValue())));
        assertEquals("INVALID_CORRECTION", refused(n.sender(), with(ok, "correctionKind", "WITHDRAWN")), "a withdrawal has no classification"); assertEquals("INVALID_CORRECTION", refused(n.sender(), with(ok, "classification", null)));
        assertEquals("UNEXPECTED_FIELD", refused(n.sender(), with(ok, "patientName", "Synthetic Person"))); assertEquals("UNSUPPORTED_CONTRACT", refused(n.sender(), with(ok, "contractVersion", "1.2")));
        var held = message("NOT-REGISTERED", CODE); intake.receive(n.sender(), bytes(held)); UUID h = intake.page(n.reviewer(), "HELD", null, null).items().getFirst().intakeId();
        assertEquals("ORIGINAL_UNKNOWN", refused(n.sender(), correctionOf(held, "receipt:" + h, 1, "PROBABLE")), "a held message has no receipt yet");
        intake.decide(n.reviewer(), h, new NotificationIntakeService.DecisionCommand("ACCEPT", "CONFIRMED", "NAT-F1", null));
        assertEquals("ACCEPTED", intake.receive(n.sender(), bytes(correctionOf(held, "receipt:" + h, 1, "PROBABLE"))).status(), "matched as it was sent, not as it was put right here");
        assertEquals(1, adminCount("select count(*) from notification_intake_correction where tenant_id=?", n.c().tenant())); assertEquals(1, denials(n.c().tenant(), "ORIGINAL_FROM_ANOTHER_SENDER"));
    }

    @Test void theOrganisationDecidesWhichVersionsItAccepts() {
        National n = national(); var m = message("NAT-F1", CODE); var receipt = intake.receive(n.sender(), bytes(m)); var c = correctionOf(m, receipt.receiptRef(), 1, "PROBABLE");
        setting(n.c().tenant(), "notification-intake.accept-version-1-1", 0);
        assertEquals("UNSUPPORTED_CONTRACT", refused(n.sender(), c)); assertEquals("ACCEPTED", intake.receive(n.sender(), bytes(message("NAT-F1", CODE))).status());
        setting(n.c().tenant(), "notification-intake.accept-version-1-1", 1); setting(n.c().tenant(), "notification-intake.accept-version-1-0", 0);
        assertEquals("ACCEPTED", intake.receive(n.sender(), bytes(c)).status()); assertEquals("UNSUPPORTED_CONTRACT", refused(n.sender(), message("NAT-F1", CODE)));
        assertEquals(receipt, intake.receive(n.sender(), bytes(m)), "what was already received is still answered");
    }

    @Test void theSameCorrectionArrivingTwiceAtOnceIsKeptOnce() throws Exception {
        National n = national(); var m = message("NAT-F1", CODE); var c = correctionOf(m, intake.receive(n.sender(), bytes(m)).receiptRef(), 1, "PROBABLE");
        try (var pool = Executors.newFixedThreadPool(4)) {
            var runs = IntStream.range(0, 4).mapToObj(i -> pool.submit(() -> intake.receive(n.sender(), bytes(c)))).toList();
            var receipts = new HashSet<>(); for (var f : runs) receipts.add(f.get(30, TimeUnit.SECONDS));
            assertEquals(1, receipts.size());
        }
    }

    @Test void anAutomaticCorrectionOfOurSenderIsReceivedByOurOwnIntake() throws Exception {
        National n = national(); facility(n.c().tenant(), UUID.randomUUID(), "SYN-F1");
        String bearer = token(n.c().tenant(), n.client(), "surveillance:write");
        // The recipient hands every message on to the real intake over HTTP and returns its answer unchanged.
        answer = k -> { try {
            var r = HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1/surveillance/notification-intake")).header("Authorization", "Bearer " + bearer).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(RECEIVED.get(k).getLast())).build(), HttpResponse.BodyHandlers.ofString());
            return new Object[] { r.statusCode(), r.body() };
        } catch (Exception ex) { return new Object[] { 503, "" }; } };
        Ctx c = named(); String a = subject("pol"), b = subject("apr"); grant(c.tenant(), a, "government_reviewer", "disease_surveillance"); grant(c.tenant(), b, "government_reviewer", "disease_surveillance"); grant(c.tenant(), NotificationDispatcher.ACTOR, "notification_dispatcher", "disease_surveillance");
        for (var s : List.of(new NotificationAutomationService.SettingCommand(UUID.randomUUID(), "RECIPIENT", null, null, null, "AUTOMATIC", "authority:national"), new NotificationAutomationService.SettingCommand(UUID.randomUUID(), "RULE", SYSTEM, VERSION, CODE, "PREPARE_AND_SEND", "authority:national"))) {
            automation.propose(c.as(a), s); automation.decide(c.as(b), s.settingId(), "APPROVE", "approval:syn");
        }
        var s = svc.ingest(c.as(c.officer()), new IngestCommand(UUID.randomUUID(), "evidence:" + UUID.randomUUID(), "v1", "link:1", SYSTEM, VERSION, CODE, Instant.now().minusSeconds(3600)));
        UUID id = svc.classify(c.as(c.district()), s.signalId(), "SUSPECTED").notificationId();
        UUID ep = episodes.attach(c.as(c.district()), new EpisodeService.AttachCommand(UUID.randomUUID(), s.signalId(), null)).episodeId();
        dispatch(c); assertEquals("ACKNOWLEDGED", read(c, id).state());
        episodes.correct(c.as(c.district()), ep, "CONFIRMED", "LAB_REVIEW"); dispatch(c);
        var sent = corrections.page(c.as(c.officer()), id, null, null).items().getFirst(); assertEquals("ACKNOWLEDGED", sent.state());
        var got = intake.page(n.reviewer(), "ACCEPTED", null, null).items(); assertEquals(1, got.size());
        assertEquals("SUSPECTED", got.getFirst().classification()); assertEquals("CONFIRMED", got.getFirst().classificationNow()); assertEquals(sent.receiptRef(), got.getFirst().corrections().getFirst().receiptRef());
        svc.retract(c.as(c.district()), s.signalId(), "SOURCE_RETRACTED"); dispatch(c);
        assertEquals(new NotificationIntakeService.Summary(0, Map.of(), 0, 1, 0), intake.summary(n.reviewer()));
    }
    private void dispatch(Ctx c) { dispatcher.sendFor(c.tenant()); }
}

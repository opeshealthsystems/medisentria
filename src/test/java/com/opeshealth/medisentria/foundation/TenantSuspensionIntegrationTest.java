package com.opeshealth.medisentria.foundation;

import static org.junit.jupiter.api.Assertions.*;

import com.nimbusds.jose.*;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import com.opeshealth.medisentria.foundation.identity.IdentityService;
import com.opeshealth.medisentria.foundation.tenancy.TenantLifecycleService;
import com.opeshealth.medisentria.notifications.NotificationService;
import com.opeshealth.medisentria.surveillance.SurveillanceService;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/** Request-time enforcement of tenant suspension over signed-bearer HTTP against PostgreSQL. Synthetic tenants only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class TenantSuspensionIntegrationTest extends FoundationTestBase {
    private static final String ISSUER = "https://synthetic.invalid/medisentria-suspension";
    private static final RSAKey KEY = key();
    private static final HttpServer JWKS = server();
    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private static final String REF = "continuity:syn-statutory";
    @Value("${local.server.port}") int port;
    @Autowired TenantLifecycleService lifecycle;
    @Autowired SurveillanceService surveillance;
    @Autowired NotificationService notifications;
    @Autowired IdentityService identity;
    @Autowired Gate gate;
    @Autowired PlatformTransactionManager transactions;
    @Autowired @Qualifier("requestMappingHandlerMapping") RequestMappingHandlerMapping mappings;
    private SuspensionPolicy.Rules original;

    private static RSAKey key() {
        try { return new RSAKeyGenerator(2048).keyID("synthetic-suspension-key").generate(); }
        catch (JOSEException ex) { throw new ExceptionInInitializerError(ex); }
    }
    private static HttpServer server() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            byte[] bytes = new JWKSet(KEY.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
            server.createContext("/jwks", ex -> {
                try { ex.getResponseHeaders().set("Content-Type", "application/json"); ex.sendResponseHeaders(200, bytes.length); ex.getResponseBody().write(bytes); }
                finally { ex.close(); }
            });
            server.start();
            return server;
        } catch (Exception ex) { throw new ExceptionInInitializerError(ex); }
    }
    @DynamicPropertySource static void properties(DynamicPropertyRegistry registry) {
        registry.add("app.auth.issuer", () -> ISSUER);
        registry.add("app.auth.jwks-uri", () -> "http://127.0.0.1:" + JWKS.getAddress().getPort() + "/jwks");
    }
    @AfterAll static void stop() { JWKS.stop(0); }
    @BeforeEach void remember() { original = suspensionPolicy.rules(); }
    @AfterEach void restore() { SuspensionPolicyTestAccess.set(suspensionPolicy, original); }

    private void policy(SuspensionPolicy.Mode mode, Set<ReportingAction> allowed, boolean requireRef) {
        SuspensionPolicyTestAccess.set(suspensionPolicy, new SuspensionPolicy.Rules(mode, allowed, requireRef, suspensionPolicy.rules().platformRegister()));
    }

    /** A register, and an organisation tenant it has activated, with surveillance people inside the organisation. */
    private final class World {
        final UUID register = UUID.randomUUID(), org = UUID.randomUUID(), tenancy = UUID.randomUUID();
        final String reg = subject("reg"), rev = subject("rev"), adm = subject("adm");
        final String officer = subject("off"), second = subject("sec"), district = subject("dst"), author = subject("aut"), approver = subject("app");
        final String code = "SYN-" + UUID.randomUUID().toString().substring(0, 8);

        World() {
            designatePlatformRegister(register);
            activate(register, reg, rev, adm, tenancy, org);
            for (String s : List.of(officer, second)) grant(org, s, "surveillance_officer", "disease_surveillance");
            grant(org, district, "district_officer", "disease_surveillance");
            for (String s : List.of(author, approver)) grant(org, s, "government_reviewer", "disease_surveillance");
            UUID policy = UUID.randomUUID();
            surveillance.proposePolicy(principal(org, author), new SurveillanceService.PolicyCommand(policy, "urn:synthetic:codes", "1", code, 24, "synthetic:law", 14));
            surveillance.decidePolicy(principal(org, approver), policy, "APPROVE", "approval:syn");
        }
        void suspend(String continuityRef) { lifecycle.suspend(principal(register, adm), tenancy, "INVESTIGATION", continuityRef); }
        void reactivate() { lifecycle.reactivate(principal(register, adm), tenancy, "approval:back"); }
        String signalBody(UUID id) {
            return "{\"signalId\":\"" + id + "\",\"evidenceRef\":\"evidence:" + id + "\",\"sourceVersion\":\"1\",\"patientLink\":\"patient:syn\",\"codeSystem\":\"urn:synthetic:codes\",\"codeVersion\":\"1\",\"conditionCode\":\""
                + code + "\",\"eventTime\":\"" + Instant.now().minusSeconds(60) + "\"}";
        }
    }
    private void activate(UUID register, String reg, String rev, String adm, UUID tenancy, UUID org) {
        grant(register, reg, "tenant_registrar", "tenant_lifecycle"); grant(register, rev, "government_reviewer", "tenant_lifecycle"); grant(register, adm, "tenant_admin", "tenant_lifecycle");
        lifecycle.request(principal(register, reg), tenancy, "org:syn-" + tenancy, "reg:syn", org, "controller:syn", List.of("surveillance"));
        lifecycle.verify(principal(register, rev), tenancy, "authority:syn", "legal:syn");
        lifecycle.approve(principal(register, adm), tenancy, "approval:syn", List.of("surveillance"));
    }

    private HttpResponse<String> call(UUID tenant, String subject, String method, String path, String body) {
        try {
            var claims = new JWTClaimsSet.Builder().issuer(ISSUER).audience("medisentria").subject(subject).jwtID("jti-" + UUID.randomUUID())
                .issueTime(Date.from(Instant.now().minusSeconds(5))).expirationTime(Date.from(Instant.now().plusSeconds(300)))
                .claim("scope", path.startsWith("/api/v1/my-health") ? "citizen:self" : "surveillance:read surveillance:write foundation:read foundation:write") // a sign-in is one or the other
                .claim("tenant_id", tenant.toString()).claim("facility_id", FACILITY.toString())
                .claim("amr", List.of("pwd", "mfa")).claim("auth_time", Instant.now().getEpochSecond()).build();
            var jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(KEY.getKeyID()).build(), claims);
            jwt.sign(new RSASSASigner(KEY));
            var req = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).header("Authorization", "Bearer " + jwt.serialize()).header("Content-Type", "application/json")
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
            return HTTP.send(req.build(), HttpResponse.BodyHandlers.ofString());
        } catch (Exception ex) { throw new IllegalStateException(ex); }
    }
    private static boolean suspendedRefusal(HttpResponse<String> r) { return r.statusCode() == 403 && r.body().contains("\"TENANT_SUSPENDED\""); }
    private void refused(HttpResponse<String> r) { assertTrue(suspendedRefusal(r), r.statusCode() + " " + r.body()); }
    private static void ok(HttpResponse<String> r) { assertEquals(200, r.statusCode(), r.body()); }

    private static final String SIGNALS = "/api/v1/surveillance/signals", NOTES = "/api/v1/surveillance/notifications";
    private static String evidenceBody() {
        return "{\"eventId\":\"" + UUID.randomUUID() + "\",\"revision\":1,\"codeSystem\":\"urn:synthetic:codes\",\"codeVersion\":\"1\",\"diseaseCode\":\"A\",\"recordedClassification\":\"CONFIRMED\",\"evidenceRef\":\"" + UUID.randomUUID() + "\",\"retracted\":false}";
    }

    @Test void suspendedTenantIsRefusedEverywhereOthersAreNotAndReactivationRestores() {
        World w = new World(), other = new World();
        designatePlatformRegister(w.register);
        UUID episode = UUID.randomUUID(), kept = UUID.randomUUID();
        ok(call(w.org, w.officer, "POST", "/api/v1/episodes/" + episode + "/evidence", evidenceBody()));
        ok(call(w.org, w.officer, "POST", SIGNALS, w.signalBody(kept)));
        List<String[]> requests = List.of(
            new String[] {"GET", SIGNALS, null}, new String[] {"POST", SIGNALS, w.signalBody(UUID.randomUUID())},
            new String[] {"GET", "/api/v1/reports/exports", null}, new String[] {"GET", "/api/v1/episodes/" + episode, null},
            new String[] {"GET", "/api/v1/snapshot", null}, new String[] {"POST", "/api/v1/episodes/" + UUID.randomUUID() + "/evidence", evidenceBody()},
            new String[] {"GET", "/api/v1/foundation/access/me", null});
        w.suspend(null);
        for (String[] r : requests) refused(call(w.org, w.officer, r[0], r[1], r[2]));
        assertEquals(1, adminCount("select count(*) from case_signal where tenant_id=?", w.org), "nothing written while suspended");
        assertEquals(1, adminCount("select count(*) from episode_evidence where tenant_id=?", w.org));
        assertEquals(requests.size(), denials(w.org, "TENANT_SUSPENDED:BLOCK_ALL_EXCEPT_REPORTING"), "each refusal is audited with the mode, in the affected tenant");
        // The other organisation and the register itself are unaffected.
        ok(call(other.org, other.officer, "GET", SIGNALS, null));
        ok(call(w.register, w.rev, "GET", "/api/v1/administration/organisations/report", null));
        w.reactivate();
        ok(call(w.org, w.officer, "GET", SIGNALS + "/" + kept, null));
        ok(call(w.org, w.officer, "GET", "/api/v1/episodes/" + episode, null));
        ok(call(w.org, w.officer, "GET", "/api/v1/snapshot", null));
        w.suspend(null);
        refused(call(w.org, w.officer, "GET", SIGNALS, null));
    }

    @Test void legalReportingWorksOnlyWithAContinuityReferenceAndIsAudited() {
        World w = new World();
        UUID signal = UUID.randomUUID(), note = UUID.randomUUID();
        w.suspend(REF);
        ok(call(w.org, w.officer, "POST", SIGNALS, w.signalBody(signal)));
        ok(call(w.org, w.second, "POST", SIGNALS + "/" + signal + "/classification", "{\"classification\":\"CONFIRMED\"}"));
        ok(call(w.org, w.officer, "GET", SIGNALS + "/" + signal, null));
        ok(call(w.org, w.officer, "POST", NOTES, "{\"notificationId\":\"" + note + "\",\"signalId\":\"" + signal + "\",\"recipientRef\":\"authority:syn\"}"));
        ok(call(w.org, w.officer, "POST", NOTES + "/" + note + "/dispatch", "{\"route\":\"OHN\"}"));
        ok(call(w.org, w.district, "POST", NOTES + "/" + note + "/receipt", "{\"receiptRef\":\"receipt:syn\"}"));
        ok(call(w.org, w.officer, "GET", NOTES + "/" + note, null));
        assertEquals(7, adminCount("select count(*) from audit_event where tenant_id=? and decision='ALLOW' and reason_code='SUSPENSION_EXCEPTION:BLOCK_ALL_EXCEPT_REPORTING'", w.org));
        for (String path : List.of(SIGNALS, NOTES, "/api/v1/surveillance/report", "/api/v1/snapshot")) refused(call(w.org, w.officer, "GET", path, null));
        refused(call(w.org, w.second, "POST", SIGNALS + "/" + signal + "/retraction", "{\"reasonCode\":\"ERROR\"}"));

        World none = new World();
        none.suspend(null);
        UUID id = UUID.randomUUID();
        for (ReportingAction a : ReportingAction.values())
            refused(call(none.org, none.officer, a.method(), a.route().replace("{id}", id.toString()), a.method().equals("POST") ? none.signalBody(id) : null));
        assertEquals(0, adminCount("select count(*) from case_signal where tenant_id=?", none.org));
    }

    @Test void inProcessCallsAreRefusedByTheGateAndNamesakeActionsDoNotLeakThrough() {
        World w = new World();
        String sessionRef = "session:" + UUID.randomUUID();
        new TransactionTemplate(transactions).executeWithoutResult(s -> {
            var issuer = principal(w.org, w.officer);
            com.opeshealth.medisentria.DatabaseScope.bind(db, issuer.scope());
            identity.issueSupportSession(issuer, w.officer, sessionRef, "scope:syn", Instant.now().plusSeconds(600));
        });
        w.suspend(REF);
        var officer = principal(w.org, w.officer);
        assertEquals("TENANT_SUSPENDED", assertThrows(FoundationExceptions.Denied.class, () -> surveillance.report(officer)).reason());
        // CORE-12 has a NOTIFICATION_READ action too; its purpose is not disease surveillance, so it is not exempt.
        grant(w.org, w.officer, "notification_admin", "communication");
        assertEquals("TENANT_SUSPENDED", assertThrows(FoundationExceptions.Denied.class, () -> notifications.detail(officer, UUID.randomUUID(), "en")).reason());
        var tx = new TransactionTemplate(transactions);
        assertFalse(tx.<Boolean>execute(s -> gate.can(officer, SurveillanceService.INGEST)), "display of capabilities shows nothing");
        assertFalse(tx.<Boolean>execute(s -> identity.supportSessionActive(officer, sessionRef, Instant.now())));
        w.reactivate();
        assertTrue(tx.<Boolean>execute(s -> identity.supportSessionActive(officer, sessionRef, Instant.now())));
    }

    @Test void everyControllerMappingIsBlockedUnlessItIsACatalogueEntry() {
        World w = new World(), ref = new World();
        designatePlatformRegister(w.register);
        w.suspend(null);
        Set<String> routes = mappings.getHandlerMethods().entrySet().stream()
            .filter(e -> e.getValue().getBeanType().getName().startsWith("com.opeshealth.medisentria"))
            .flatMap(e -> {
                var methods = e.getKey().getMethodsCondition().getMethods();
                assertFalse(methods.isEmpty(), "a mapping without a method: " + e.getKey());
                return methods.stream().flatMap(m -> e.getKey().getPatternValues().stream().map(p -> m.name() + " " + p));
            }).collect(Collectors.toCollection(TreeSet::new));
        assertTrue(routes.size() > 300, "enumeration looks incomplete: " + routes.size());
        Set<String> catalogue = Arrays.stream(ReportingAction.values()).map(a -> a.method() + " " + a.route()).collect(Collectors.toSet());
        Set<String> normalised = routes.stream().map(r -> r.replaceAll("\\{[^}]+}", "{id}")).collect(Collectors.toSet());
        assertTrue(normalised.containsAll(catalogue), "every catalogue entry is a real route");
        for (String route : routes) {
            String[] r = route.split(" ");
            assertTrue(r[1].startsWith("/api/v1/"), "outside the filtered and secured prefix: " + route);
            assertTrue(r[0].equals("GET") || r[0].equals("POST"), route);
            String path = r[1].replaceAll("\\{[^}]+}", "00000000-0000-4000-8000-000000000001");
            refused(call(w.org, w.officer, r[0], path, r[0].equals("POST") ? "{}" : null));
        }
        designatePlatformRegister(ref.register);
        ref.suspend(REF);
        for (String route : routes) {
            String[] r = route.split(" ");
            var response = call(ref.org, ref.officer, r[0], r[1].replaceAll("\\{[^}]+}", "00000000-0000-4000-8000-000000000001"), r[0].equals("POST") ? "{}" : null);
            assertEquals(!catalogue.contains(route.replaceAll("\\{[^}]+}", "{id}")), suspendedRefusal(response), route + " " + response.statusCode() + " " + response.body());
        }
    }

    @Test void onlyThePlatformRegisterHasAnyEffect() {
        World w = new World();
        // Another organisation registers the same tenant id in its own register and tries to lock it out.
        UUID intruder = UUID.randomUUID(), tenancy = UUID.randomUUID();
        String adm = subject("adm");
        activate(intruder, subject("reg"), subject("rev"), adm, tenancy, w.org);
        assertEquals("NOT_PLATFORM_REGISTER", assertThrows(FoundationExceptions.Rejected.class, () -> lifecycle.suspend(principal(intruder, adm), tenancy, "HOSTILE", null)).reason());
        assertThrows(FoundationExceptions.Rejected.class, () -> lifecycle.offboard(principal(intruder, adm), tenancy, "export:x", "revocation:x"));
        assertThrows(FoundationExceptions.Rejected.class, () -> lifecycle.reactivate(principal(intruder, adm), tenancy, "approval:x"));
        assertEquals(3, denials(intruder, "NOT_PLATFORM_REGISTER"));
        // Even a forged projection row under the intruder's own id changes nothing, and it cannot write one under the platform register's id.
        adminSql("insert into tenant_access_state(tenant_id,register_tenant_id,state) values (?,?,'SUSPENDED')", w.org, intruder);
        ok(call(w.org, w.officer, "GET", SIGNALS, null));
        var tx = new TransactionTemplate(transactions);
        assertThrows(org.springframework.dao.DataAccessException.class, () -> tx.executeWithoutResult(s -> {
            com.opeshealth.medisentria.DatabaseScope.bind(db, principal(intruder, adm).scope());
            db.update("insert into tenant_access_state(tenant_id,register_tenant_id,state) values (?,?,'SUSPENDED')", w.org, w.register);
        }));
        // A platform administrator cannot be locked out: the register is exempt, even from a row naming it.
        adminSql("insert into tenant_access_state(tenant_id,register_tenant_id,state) values (?,?,'SUSPENDED')", w.register, w.register);
        ok(call(w.register, w.rev, "GET", "/api/v1/administration/organisations/report", null));
        // A suspension by the platform register cannot be lifted by the intruder's later ACTIVE row.
        w.suspend(null);
        adminSql("insert into tenant_access_state(tenant_id,register_tenant_id,state) values (?,?,'ACTIVE')", w.org, intruder);
        refused(call(w.org, w.officer, "GET", SIGNALS, null));
        // Unset: nobody can suspend, reactivate or offboard.
        designatePlatformRegister(null);
        assertEquals("PLATFORM_REGISTER_NOT_CONFIGURED", assertThrows(FoundationExceptions.Rejected.class,
            () -> lifecycle.reactivate(principal(w.register, w.adm), w.tenancy, "approval:x")).reason());
    }

    @Test void eachModeAndSettingBehavesAsDocumented() {
        World w = new World();
        UUID signal = UUID.randomUUID();
        ok(call(w.org, w.officer, "POST", SIGNALS, w.signalBody(signal)));
        w.suspend(REF);
        var all = EnumSet.allOf(ReportingAction.class);

        policy(SuspensionPolicy.Mode.BLOCK_ALL, all, true);
        refused(call(w.org, w.officer, "GET", SIGNALS + "/" + signal, null));
        refused(call(w.org, w.officer, "POST", SIGNALS, w.signalBody(UUID.randomUUID())));
        assertTrue(denials(w.org, "TENANT_SUSPENDED:BLOCK_ALL") >= 2);

        policy(SuspensionPolicy.Mode.BLOCK_WRITES, all, true);
        ok(call(w.org, w.officer, "GET", SIGNALS, null));
        refused(call(w.org, w.officer, "POST", SIGNALS, w.signalBody(UUID.randomUUID())));
        assertEquals(1, adminCount("select count(*) from audit_event where tenant_id=? and reason_code='SUSPENSION_EXCEPTION:BLOCK_WRITES'", w.org));

        policy(SuspensionPolicy.Mode.BLOCK_ALL_EXCEPT_REPORTING, EnumSet.of(ReportingAction.READ_CASE), true);
        ok(call(w.org, w.officer, "GET", SIGNALS + "/" + signal, null));
        refused(call(w.org, w.officer, "POST", SIGNALS, w.signalBody(UUID.randomUUID())));

        World none = new World();
        none.suspend(null);
        policy(SuspensionPolicy.Mode.BLOCK_ALL_EXCEPT_REPORTING, all, false);
        ok(call(none.org, none.officer, "POST", SIGNALS, none.signalBody(UUID.randomUUID())));
        refused(call(none.org, none.officer, "GET", SIGNALS, null));

        // Offboarded tenants get nothing, whatever the mode.
        lifecycle.offboard(principal(none.register, none.adm), none.tenancy, "export:x", "revocation:x");
        for (var mode : SuspensionPolicy.Mode.values()) {
            policy(mode, all, false);
            refused(call(none.org, none.officer, "GET", SIGNALS, null));
            refused(call(none.org, none.officer, "POST", SIGNALS, none.signalBody(UUID.randomUUID())));
        }
    }

    @Test void suspendedAndRevokedPeopleAreRefusedOnEvidenceEndpoints() {
        UUID tenant = UUID.randomUUID();
        for (String type : List.of("SUSPENDED", "SUBJECT_REVOKED")) {
            String who = subject("usr");
            grant(tenant, who, "surveillance_officer", "disease_surveillance");
            ok(call(tenant, who, "GET", "/api/v1/snapshot", null));
            adminSql("insert into identity_event(tenant_id,event_type,subject,actor,occurred_at) values (?,?,?,'fixture',now()+interval '1 minute')", tenant, type, who);
            assertEquals(403, call(tenant, who, "GET", "/api/v1/snapshot", null).statusCode());
            assertEquals(403, call(tenant, who, "GET", "/api/v1/episodes/" + UUID.randomUUID(), null).statusCode());
            assertEquals(403, call(tenant, who, "POST", "/api/v1/episodes/" + UUID.randomUUID() + "/evidence", evidenceBody()).statusCode());
        }
        assertEquals(0, adminCount("select count(*) from episode_evidence where tenant_id=?", tenant));
    }

    @Test void statusChangesToOneTenancyRunOneAtATime() throws Exception {
        World w = new World();
        w.suspend(REF);
        var held = new java.util.concurrent.CountDownLatch(1);
        var release = new java.util.concurrent.CountDownLatch(1);
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var holder = pool.submit(() -> new TransactionTemplate(transactions).executeWithoutResult(s -> {
                db.query("select pg_advisory_xact_lock(hashtextextended(?,0))", rs -> null, "tenancy:" + w.register + ":" + w.tenancy);
                held.countDown();
                try { release.await(30, java.util.concurrent.TimeUnit.SECONDS); } catch (InterruptedException ex) { throw new IllegalStateException(ex); }
            }));
            assertTrue(held.await(10, java.util.concurrent.TimeUnit.SECONDS));
            var offboard = pool.submit(() -> lifecycle.offboard(principal(w.register, w.adm), w.tenancy, "export:syn", "revocation:syn"));
            try {
                assertThrows(java.util.concurrent.TimeoutException.class, () -> offboard.get(1, java.util.concurrent.TimeUnit.SECONDS));
            } finally { release.countDown(); }
            holder.get(10, java.util.concurrent.TimeUnit.SECONDS);
            assertEquals("OFFBOARDED", offboard.get(10, java.util.concurrent.TimeUnit.SECONDS).status());
        }
        assertThrows(FoundationExceptions.Conflict.class, w::reactivate);
    }

    @Test void anUnreadableTenantStatusRefusesTheRequest() {
        World w = new World();
        adminSql("revoke select on public.tenant_access_state from medisentria_runtime");
        try {
            var r = call(w.org, w.officer, "GET", SIGNALS, null);
            assertEquals(503, r.statusCode(), r.body());
        } finally {
            adminSql("grant select on public.tenant_access_state to medisentria_runtime");
        }
        ok(call(w.org, w.officer, "GET", SIGNALS, null));
    }
}

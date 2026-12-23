package com.opeshealth.medisentria;

import static org.junit.jupiter.api.Assertions.*;

import com.nimbusds.jose.*;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.*;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.*;
import com.sun.net.httpserver.HttpServer;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.*;

/** Staff and citizens from two issuers, over HTTP: each reaches its own addresses only. Invented keys and people. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class CitizenSignInHttpTest {
    private static final String STAFF = "https://synthetic.invalid/staff", CITIZENS = "https://synthetic.invalid/citizens";
    private static final RSAKey STAFF_KEY = key("staff"), CITIZEN_KEY = key("citizens");
    private static final HttpServer KEYS = server();
    @Value("${local.server.port}") int port;
    private final String tenant = UUID.randomUUID().toString();

    private static RSAKey key(String id) { try { return new RSAKeyGenerator(2048).keyID(id).generate(); } catch (JOSEException ex) { throw new ExceptionInInitializerError(ex); } }
    private static HttpServer server() {
        try {
            HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            for (RSAKey k : List.of(STAFF_KEY, CITIZEN_KEY)) {
                byte[] b = new JWKSet(k.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
                s.createContext("/" + k.getKeyID(), ex -> { try (ex) { ex.getResponseHeaders().set("Content-Type", "application/json"); ex.sendResponseHeaders(200, b.length); ex.getResponseBody().write(b); } });
            }
            s.start(); return s;
        } catch (java.io.IOException ex) { throw new ExceptionInInitializerError(ex); }
    }
    @DynamicPropertySource static void properties(DynamicPropertyRegistry r) {
        String at = "http://127.0.0.1:" + KEYS.getAddress().getPort();
        r.add("app.auth.issuer", () -> STAFF); r.add("app.auth.jwks-uri", () -> at + "/staff");
        r.add("app.auth.citizen-issuer", () -> CITIZENS); r.add("app.auth.citizen-jwks-uri", () -> at + "/citizens");
        r.add("app.auth.citizen-claim", () -> "realm_access.roles"); r.add("app.auth.citizen-value", () -> "citizen");
    }
    @AfterAll static void stop() { KEYS.stop(0); }

    private int get(String path, String issuer, RSAKey key, String scope, String... roles) throws Exception {
        var claims = new JWTClaimsSet.Builder().issuer(issuer).audience("medisentria").subject("somebody").issueTime(new Date()).expirationTime(Date.from(Instant.now().plusSeconds(300)))
            .claim("tenant_id", tenant).claim("facility_id", UUID.randomUUID().toString()).claim("scope", scope).claim("realm_access", Map.of("roles", List.of(roles))).build();
        var jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(key.getKeyID()).build(), claims); jwt.sign(new RSASSASigner(key));
        return raw(path, jwt.serialize());
    }
    private int raw(String path, String token) throws Exception {
        try (var http = HttpClient.newHttpClient()) { return http.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).header("Authorization", "Bearer " + token).build(), HttpResponse.BodyHandlers.discarding()).statusCode(); }
    }
    private static final String MINE = "/api/v1/my-health", ME = "/api/v1/foundation/access/me";
    private static final List<String> STAFF_PAGES = List.of(ME, "/api/v1/community/citizen-requests/inbox", "/api/v1/surveillance/signals", "/api/v1/programmes/immunisation/people");

    @Test void eachKindReachesItsOwnAddressesOnly() throws Exception {
        assertEquals(200, get(MINE, CITIZENS, CITIZEN_KEY, "", "citizen"));
        for (String p : STAFF_PAGES) assertEquals(403, get(p, CITIZENS, CITIZEN_KEY, "", "citizen"), p);
        assertEquals(200, get(ME, STAFF, STAFF_KEY, "foundation:read"));
        assertEquals(403, get(MINE, STAFF, STAFF_KEY, "foundation:read surveillance:read"));
    }
    @Test void aSignInThatMatchesBothOrComesFromTheWrongIssuerReachesNothing() throws Exception {
        List<String> all = new ArrayList<>(STAFF_PAGES); all.add(MINE); String everything = "foundation:read foundation:write surveillance:read surveillance:write";
        for (String p : all) {
            assertEquals(403, get(p, STAFF, STAFF_KEY, everything, "citizen"), "both, staff issuer: " + p);
            assertEquals(403, get(p, CITIZENS, CITIZEN_KEY, everything, "citizen"), "both, citizen issuer: " + p);
            assertEquals(403, get(p, CITIZENS, CITIZEN_KEY, everything), "staff permissions from the citizen issuer: " + p);
            assertEquals(403, get(p, STAFF, STAFF_KEY, "", "citizen"), "citizen from the staff issuer: " + p);
            assertEquals(403, get(p, CITIZENS, CITIZEN_KEY, "citizen:self"), "not the configured mark: " + p);
        }
    }
    @Test void anUnknownIssuerOrTheOtherIssuersKeyIsRefused() throws Exception {
        assertEquals(401, get(MINE, "https://synthetic.invalid/unknown", CITIZEN_KEY, "", "citizen"));
        assertEquals(401, get(MINE, CITIZENS, STAFF_KEY, "", "citizen"));
        assertEquals(401, get(ME, STAFF, CITIZEN_KEY, "foundation:read"));
        assertEquals(401, raw(MINE, "not-a-token"));
    }
}

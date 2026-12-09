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
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Signed-bearer HTTP proof for the foundation API: ephemeral key and local JWKS server, synthetic identities only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class FoundationHttpSecurityTest {
    private static final String ISSUER = "https://synthetic.invalid/medisentria-foundation";
    private static final RSAKey KEY = key(), FOREIGN_KEY = key();
    private static final HttpServer JWKS = server();
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    @Value("${local.server.port}") int port;
    @Value("${APP_DB_URL}") String url;
    @Value("${TEST_MIGRATION_DB_USER}") String adminUser;
    @Value("${TEST_MIGRATION_DB_PASSWORD}") String adminPassword;

    private static RSAKey key() {
        try { return new RSAKeyGenerator(2048).keyID("synthetic-foundation-key").generate(); }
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

    private String token(RSAKey signingKey, UUID tenant, String subject, String scope, boolean mfa, Instant issuedAt) throws Exception {
        var claims = new JWTClaimsSet.Builder().issuer(ISSUER).audience("medisentria").subject(subject).jwtID("jti-" + UUID.randomUUID())
            .issueTime(Date.from(issuedAt)).expirationTime(Date.from(Instant.now().plusSeconds(300))).claim("scope", scope)
            .claim("tenant_id", tenant.toString()).claim("facility_id", UUID.randomUUID().toString());
        if (mfa) claims.claim("amr", List.of("pwd", "mfa")).claim("auth_time", Instant.now().getEpochSecond());
        var jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(KEY.getKeyID()).build(), claims.build());
        jwt.sign(new RSASSASigner(signingKey));
        return jwt.serialize();
    }
    private HttpResponse<String> call(String method, String path, String jwt, String body, UUID spoofTenant) throws Exception {
        var req = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).timeout(Duration.ofSeconds(10));
        if (jwt != null) req.header("Authorization", "Bearer " + jwt);
        if (spoofTenant != null) req.header("X-Tenant-Id", spoofTenant.toString());
        if (body != null) req.header("Content-Type", "application/json");
        req.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        return HTTP.send(req.build(), HttpResponse.BodyHandlers.ofString());
    }
    private void seed(UUID tenant, String subject, String role) throws Exception {
        UUID id = UUID.randomUUID();
        try (Connection c = DriverManager.getConnection(url, adminUser, adminPassword)) {
            try (PreparedStatement s = c.prepareStatement("insert into access_grant(tenant_id,grant_id,subject,role,resource_scope,purpose,valid_from,valid_to,requested_by) values (?,?,?,?,'tenant','foundation_administration',now()-interval '1 hour',now()+interval '30 days','fixture')")) {
                s.setObject(1, tenant); s.setObject(2, id); s.setString(3, subject); s.setString(4, role); s.execute();
            }
            try (PreparedStatement s = c.prepareStatement("insert into access_grant_event(tenant_id,grant_id,state,actor,approval_ref) values (?,?,'APPROVED','fixture','fixture')")) {
                s.setObject(1, tenant); s.setObject(2, id); s.execute();
            }
        }
    }

    @Test void scopesGrantsStepUpAndSpoofingAreEnforcedOverHttp() throws Exception {
        UUID tenant = UUID.randomUUID(), other = UUID.randomUUID(); String admin = "admin-" + UUID.randomUUID().toString().substring(0, 8);
        seed(tenant, admin, "security_admin");
        Instant past = Instant.now().minusSeconds(30);
        String invite = "{\"subject\":\"user-1\",\"invitationRef\":\"invitation:http-1\"}";
        // Authentication: missing token, foreign key, wrong application scope.
        assertEquals(401, call("GET", "/api/v1/foundation/identity/report", null, null, null).statusCode());
        assertEquals(401, call("GET", "/api/v1/foundation/identity/report", token(FOREIGN_KEY, tenant, admin, "foundation:read", true, past), null, null).statusCode());
        assertEquals(403, call("GET", "/api/v1/foundation/identity/report", token(KEY, tenant, admin, "surveillance:read", true, past), null, null).statusCode());
        // Read-only token cannot write; write works for a granted administrator.
        assertEquals(403, call("POST", "/api/v1/foundation/identity/invitations", token(KEY, tenant, admin, "foundation:read", true, past), invite, null).statusCode());
        var created = call("POST", "/api/v1/foundation/identity/invitations", token(KEY, tenant, admin, "foundation:write", true, past), invite, null);
        assertEquals(200, created.statusCode());
        assertEquals(200, call("POST", "/api/v1/foundation/identity/invitations", token(KEY, tenant, admin, "foundation:write", true, past), invite, null).statusCode(), "idempotent replay");
        assertEquals(409, call("POST", "/api/v1/foundation/identity/invitations", token(KEY, tenant, admin, "foundation:write", true, past), "{\"subject\":\"user-1\",\"invitationRef\":\"invitation:other\"}", null).statusCode());
        // Spoofed tenant header is ignored: the token's own tenant has no grant for this subject.
        var spoof = call("GET", "/api/v1/foundation/identity/report", token(KEY, other, admin, "foundation:read", true, past), null, tenant);
        assertEquals(403, spoof.statusCode()); assertTrue(spoof.body().contains("NO_ACTIVE_GRANT")); assertFalse(spoof.body().contains(tenant.toString()));
        assertEquals(200, call("GET", "/api/v1/foundation/identity/report", token(KEY, tenant, admin, "foundation:read", true, past), null, other).statusCode());
        // Step-up: revocation without an MFA assertion is refused, with it it succeeds, and the old token is then dead.
        String revoke = "{\"kind\":\"SUBJECT\",\"target\":\"user-1\"}";
        assertEquals(403, call("POST", "/api/v1/foundation/identity/revocations", token(KEY, tenant, admin, "foundation:write", false, past), revoke, null).statusCode());
        String victim = token(KEY, tenant, "user-1", "foundation:read", true, past);
        seed(tenant, "user-1", "auditor");
        assertEquals(200, call("POST", "/api/v1/foundation/identity/revocations", token(KEY, tenant, admin, "foundation:write", true, past), revoke, null).statusCode());
        var after = call("GET", "/api/v1/foundation/identity/report", victim, null, null);
        assertEquals(403, after.statusCode()); assertTrue(after.body().contains("SESSION_REVOKED"));
        assertEquals(400, call("POST", "/api/v1/foundation/identity/invitations", token(KEY, tenant, admin, "foundation:write", true, Instant.now().plusSeconds(2)), "{\"subject\":\"bad subject!\",\"invitationRef\":\"x\"}", null).statusCode());
    }
}

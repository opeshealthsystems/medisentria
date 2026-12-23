package com.opeshealth.medisentria.reporting;

import static org.junit.jupiter.api.Assertions.*;

import com.nimbusds.jose.*;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.sun.net.httpserver.HttpServer;
import java.lang.reflect.Method;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Governed CSV download of the administration and analytics reports, through the real HTTP routes. Synthetic identities only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AdminReportDownloadHttpTest extends FoundationTestBase {
    private static final String ISSUER = "https://synthetic.invalid/medisentria-downloads";
    private static final RSAKey KEY = key();
    private static final HttpServer JWKS = server();
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    @Value("${local.server.port}") int port;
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

    private String token(UUID tenant, String subject) throws Exception {
        var claims = new JWTClaimsSet.Builder().issuer(ISSUER).audience("medisentria").subject(subject).jwtID("jti-" + UUID.randomUUID())
            .issueTime(new Date()).expirationTime(Date.from(Instant.now().plusSeconds(300))).claim("scope", "surveillance:read foundation:read")
            .claim("tenant_id", tenant.toString()).claim("facility_id", FACILITY.toString())
            .claim("amr", List.of("pwd", "mfa")).claim("auth_time", Instant.now().getEpochSecond());
        var jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(KEY.getKeyID()).build(), claims.build());
        jwt.sign(new RSASSASigner(KEY));
        return jwt.serialize();
    }
    private HttpResponse<String> get(String path, UUID tenant, String subject) throws Exception { return get(path, tenant, subject, "recipient:synthetic"); }
    private HttpResponse<String> get(String path, UUID tenant, String subject, String recipient) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1" + path)).timeout(Duration.ofSeconds(20));
        if (recipient != null) request.header(ReportExporter.RECIPIENT, recipient);
        return HTTP.send(request.header("Authorization", "Bearer " + token(tenant, subject)).build(), HttpResponse.BodyHandlers.ofString());
    }

    static Stream<Arguments> reports() {
        return Stream.of(
            Arguments.of("/reports/programme-definitions", "programme-definitions-report", "programme_steward", "programme_definitions"),
            Arguments.of("/synchronisation", "synchronisation-report", "device_admin", "offline_operations"),
            Arguments.of("/identity/patients", "identity-patients-report", "registration_officer", "patient_identity"),
            Arguments.of("/reports/data-quality", "data-quality-report", "data_steward", "data_quality"),
            Arguments.of("/administration/notifications", "notifications-report", "notification_admin", "communication"),
            Arguments.of("/administration/languages", "languages-report", "localisation_steward", "localisation"),
            Arguments.of("/administration/health-workers", "health-workers-report", "facility_admin", "workforce_registry"),
            Arguments.of("/administration/subscriptions", "subscriptions-report", "subscription_admin", "subscription_licensing"),
            Arguments.of("/administration/workflows", "workflows-report", "workflow_admin", "workflow_operations"),
            Arguments.of("/administration/forms", "forms-report", "form_admin", "form_collection"),
            Arguments.of("/integrations/exchanges", "exchanges-report", "integration_admin", "data_exchange"),
            Arguments.of("/integrations/developer-portal", "developer-portal-report", "integration_admin", "api_access"),
            Arguments.of("/reports/exports", "report-exports-report", "analyst", "report_export"),
            Arguments.of("/analytics/population", "population-report", "analyst", "population_denominators"),
            Arguments.of("/analytics/research", "research-report", "researcher", "research_evaluation"),
            Arguments.of("/analytics/maps", "maps-report", "epidemiologist", "geospatial_analysis"),
            Arguments.of("/analytics/forecasting", "forecasting-report", "epidemiologist", "forecasting"),
            Arguments.of("/analytics/indicators", "indicators-report", "analyst", "national_indicators"),
            Arguments.of("/foundation/facilities", "facilities-report", "registry_steward", "registry_management"),
            Arguments.of("/operations/backups", "backups-report", "auditor", "backup_recovery"),
            Arguments.of("/administration/organisations", "organisations-report", "tenant_registrar", "tenant_lifecycle"),
            Arguments.of("/support/incidents", "support-incidents-report", "support_agent", "support_operations"),
            Arguments.of("/operations/monitoring", "monitoring-report", "sre", "system_monitoring"),
            Arguments.of("/documents", "documents-report", "document_officer", "document_management"));
    }

    @ParameterizedTest(name = "{1}") @MethodSource("reports")
    void downloadNeedsTheReportPermissionAndIsAudited(String base, String name, String role, String purpose) throws Exception {
        UUID t = UUID.randomUUID();
        String reader = subject("reader"), wrongRole = subject("wrong"), outsider = subject("none");
        grant(t, reader, role, purpose); grant(t, wrongRole, "chw", purpose);
        for (String who : new String[] { outsider, wrongRole }) {
            assertEquals(403, get(base + "/report/export", t, who).statusCode(), name + ": refused without the report permission");
            assertEquals(0, adminCount("select count(*) from audit_event where tenant_id=? and action='REPORT_EXPORT' and actor=?", t, who));
        }
        var response = get(base + "/report/export", t, reader);
        assertEquals(200, response.statusCode(), name + ": " + response.body() + response.headers().map());
        assertTrue(response.headers().firstValue("Content-Disposition").orElse("").contains(name + ".csv"));
        assertTrue(response.body().startsWith("field,value\n"));
        assertEquals(1, adminCount("select count(*) from audit_event where tenant_id=? and action='REPORT_EXPORT' and decision='ALLOW' and resource_ref=? and actor=?", t, name, reader));
    }

    @Test void fileSaysWhoReceivesItAndOnlyThePeriodTheReportUsed() throws Exception {
        UUID t = UUID.randomUUID();
        String officer = subject("officer"), analyst = subject("analyst");
        grant(t, officer, "surveillance_officer", "disease_surveillance"); grant(t, analyst, "analyst", "facility_performance");
        assertEquals(422, get("/surveillance/report/export", t, officer, null).statusCode(), "nobody named");
        assertEquals(422, get("/surveillance/report/export", t, officer, "two words").statusCode());
        String all = get("/surveillance/report/export", t, officer).body();
        assertTrue(all.contains("\"about.recipient\",\"recipient:synthetic\"") && all.contains("\"about.scope\",\"Whole organisation\"") && all.contains("None chosen"), all);
        String month = get("/surveillance/report/export?from=2026-11-01&to=2026-11-30", t, officer).body();
        assertTrue(month.contains("\"about.period.from\",\"2026-11-01\"") && month.contains("\"about.period.to\",\"2026-11-30\""), month);
        String episodes = get("/surveillance/episode-report/export?from=2026-11-01", t, officer).body();
        assertTrue(episodes.contains("\"about.period.from\",\"2026-11-01\""), episodes);
        assertEquals(400, get("/surveillance/report/export?from=2026-11-30&to=2026-11-01", t, officer).statusCode());
        String performance = get("/reports/performance/report/export?period=2026-10", t, analyst).body();
        assertTrue(performance.contains("\"about.period\",\"2026-10\"") && performance.contains("No approved rule in force"), performance);
        String register = subject("steward"); grant(t, register, "registry_steward", "registry_management");
        String ignored = get("/foundation/facilities/export?from=2026-11-01", t, register).body();
        assertTrue(ignored.contains("# period: All dates\n") && !ignored.contains("2026-11-01"), "a parameter the report ignores is never claimed: " + ignored);
        assertTrue(get("/foundation/facilities/export", t, register).body().startsWith("# report: facility-register\n# recipient: recipient:synthetic\n"));
        assertEquals(2, adminCount("select count(*) from audit_event where tenant_id=? and action='REPORT_EXPORT_RECIPIENT' and reason_code='FACILITY-REGISTER'", t));
    }

    private static String file(String controller, Object report) throws Exception {
        Method m = Stream.of(Class.forName("com.opeshealth.medisentria." + controller).getDeclaredMethods()).filter(x -> x.getName().equals("forExport")).findFirst().orElseThrow();
        m.setAccessible(true);
        return ReportCsv.toCsv(m.invoke(null, report));
    }

    @Test void filesLeaveOutNamesSubjectsAndDevices() throws Exception {
        UUID id = UUID.randomUUID();
        String packs = file("reporting.PackController", new PackService.Report(1, Map.of(), List.of(), List.of(new PackService.ApprovalRow(id, "programme:syn", "v1", "person:clinical", "person:authority", "approval:syn")), 0, 0));
        assertTrue(packs.contains("approval:syn"));
        assertFalse(packs.contains("person:"), packs);
        String flows = file("workflow.WorkflowController", new com.opeshealth.medisentria.workflow.WorkflowService.Report(1, 0,
            List.of(new com.opeshealth.medisentria.workflow.WorkflowService.Stuck(id, "flow", "case:subject", "OPEN", 5, 2)), Map.of()));
        assertTrue(flows.contains("flow"));
        assertFalse(flows.contains("case:subject") || flows.contains(id.toString()), flows);
        String sync = file("offline.OfflineController", new com.opeshealth.medisentria.offline.OfflineService.Report(Map.of(), 1, 0, 0, 0, Map.of(), 0, List.of(id)));
        assertFalse(sync.contains(id.toString()), sync);
        var facility = new com.opeshealth.medisentria.foundation.facility.FacilityService.FacilityView(id, 1, "CODE-SYN", "ACTIVATED", "basis", LocalDate.of(2030, 1, 1), 100, "CM-1", true, "person:submitter", "licence:syn", "person:representative");
        String facilities = file("foundation.facility.FacilityController", new com.opeshealth.medisentria.foundation.facility.FacilityService.Report(List.of(facility), List.of()));
        assertTrue(facilities.contains("CODE-SYN"));
        assertFalse(facilities.contains("person:") || facilities.contains("licence:syn"), facilities);
    }
}

package com.opeshealth.medisentria.foundation.ohn;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Unit and loopback tests. They prove adapter behaviour against the PROPOSED synthetic contract only.
 * They are not partner conformance evidence and do not close REL-06.
 */
class OhnAdaptersTest {
    static Map<String, Object> command(String eventId, String hash) {
        Map<String, Object> m = new HashMap<>();
        m.put("event_id", eventId); m.put("event_type", "lab.result.verified.v1"); m.put("schema_version", "1.0");
        m.put("source_namespace", "synthetic"); m.put("source_record_ref", "rec-1"); m.put("source_version", 1);
        m.put("aggregate_ref", "agg-1"); m.put("aggregate_version", 1); m.put("tenant_ref", "tenant-1");
        m.put("purpose", "public_health_reporting"); m.put("classification", "SYNTHETIC");
        m.put("occurred_at", "2026-12-01T00:00:00Z"); m.put("recorded_at", "2026-12-01T00:00:01Z");
        m.put("correlation_id", "c1"); m.put("payload_hash", hash); m.put("authority_epoch", 1); m.put("synthetic", true); m.put("payload", Map.of());
        return m;
    }
    static final String H1 = "a".repeat(64), H2 = "b".repeat(64);

    @Test void disabledFailsClosed() {
        var adapter = new DisabledOhnAdapter();
        assertEquals(OhnEvidencePort.Mode.DISABLED, adapter.mode());
        assertThrows(FoundationExceptions.Unavailable.class, () -> adapter.submit(command("e1", H1)));
        assertThrows(FoundationExceptions.Unavailable.class, () -> adapter.receipt("x"));
    }

    @Test void mockIsLabelledValidatesAndIsIdempotent() {
        var adapter = new MockOhnAdapter();
        assertEquals(OhnEvidencePort.Mode.MOCK, adapter.mode());
        var first = adapter.submit(command("e1", H1));
        assertEquals("MOCK_RECORDED", first.status()); assertEquals(OhnEvidencePort.Mode.MOCK, first.mode());
        assertEquals(first, adapter.submit(command("e1", H1)));
        assertThrows(FoundationExceptions.Conflict.class, () -> adapter.submit(command("e1", H2)));
        assertEquals(first, adapter.receipt(first.receiptId()).orElseThrow());
        var missing = command("e2", H1); missing.remove("tenant_ref");
        assertThrows(FoundationExceptions.Rejected.class, () -> adapter.submit(missing));
        var live = command("e3", H1); live.put("classification", "LIVE");
        assertThrows(FoundationExceptions.Rejected.class, () -> adapter.submit(live));
        assertThrows(FoundationExceptions.Rejected.class, () -> adapter.submit(command("e4", "not-a-hash")));
    }

    @Test void securedAdapterRefusesInsecureOrUnconfiguredEndpoints() {
        assertThrows(IllegalStateException.class, () -> new SecuredOhnAdapter("http://ohn.example.org", "token", false));
        assertThrows(IllegalStateException.class, () -> new SecuredOhnAdapter("https://ohn.example.invalid", "token", false));
        assertThrows(IllegalStateException.class, () -> new SecuredOhnAdapter("https://ohn.example.org", "", false));
        assertThrows(IllegalStateException.class, () -> new SecuredOhnAdapter("http://127.0.0.1:1", "token", false), "loopback http needs the explicit test flag");
        assertDoesNotThrow(() -> new SecuredOhnAdapter("https://ohn.example.org", "token", false));
    }

    @Test void securedAdapterSendsBearerAndTreatsTransportSuccessAsNotAcceptance() throws Exception {
        var seenAuth = new String[1];
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/integration/v1/ohn/events", ex -> {
            seenAuth[0] = ex.getRequestHeaders().getFirst("Authorization");
            String path = ex.getRequestURI().getPath();
            byte[] body = path.endsWith("/receipts/r1")
                ? "{\"receipt_id\":\"r1\",\"status\":\"RECORDED\"}".getBytes(StandardCharsets.UTF_8)
                : "{\"unexpected\":true}".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(path.endsWith("/receipts/r404") ? 404 : 200, body.length);
            ex.getResponseBody().write(body); ex.close();
        });
        server.start();
        try {
            var adapter = new SecuredOhnAdapter("http://127.0.0.1:" + server.getAddress().getPort(), "synthetic-token", true);
            assertEquals(OhnEvidencePort.Mode.SECURED_API, adapter.mode());
            assertThrows(FoundationExceptions.Unavailable.class, () -> adapter.submit(command("e1", H1)), "HTTP 200 without a well-formed receipt is not acceptance");
            assertEquals("Bearer synthetic-token", seenAuth[0]);
            assertEquals("RECORDED", adapter.receipt("r1").orElseThrow().status());
            assertTrue(adapter.receipt("r404").isEmpty());
            assertThrows(IllegalArgumentException.class, () -> adapter.receipt("../x"));
        } finally { server.stop(0); }
    }
}

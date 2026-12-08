package com.opeshealth.medisentria.foundation.ohn;

import com.opeshealth.medisentria.foundation.FoundationExceptions;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import tools.jackson.databind.json.JsonMapper;

/**
 * Authenticated HTTPS client for the proposed OHN evidence contract. Not verified against a real partner: the contract
 * is a proposal, so this adapter is only enabled by explicit configuration and its use needs the authorisation
 * listed in contracts/README.md. HTTPS is mandatory (loopback HTTP only for local conformance tests).
 */
final class SecuredOhnAdapter implements OhnEvidencePort {
    private final URI base;
    private final String bearer;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).followRedirects(HttpClient.Redirect.NEVER).build();
    private final JsonMapper json = JsonMapper.builder().build();

    SecuredOhnAdapter(String baseUrl, String bearerToken, boolean allowLoopbackHttp) {
        URI uri;
        try { uri = URI.create(baseUrl); } catch (RuntimeException ex) { throw new IllegalStateException("Invalid OHN base URL"); }
        boolean loopback = uri.getHost() != null && (uri.getHost().equals("127.0.0.1") || uri.getHost().equals("localhost"));
        boolean https = "https".equalsIgnoreCase(uri.getScheme());
        if (uri.getHost() == null || uri.getHost().endsWith(".invalid") || !(https || (allowLoopbackHttp && loopback && "http".equalsIgnoreCase(uri.getScheme())))) {
            throw new IllegalStateException("OHN base URL must be a real HTTPS endpoint");
        }
        if (bearerToken == null || bearerToken.isBlank()) throw new IllegalStateException("OHN credential not configured");
        this.base = uri; this.bearer = bearerToken;
    }
    @Override public Mode mode() { return Mode.SECURED_API; }
    @Override public Receipt submit(Map<String, Object> command) {
        try {
            HttpRequest request = HttpRequest.newBuilder(base.resolve("/api/integration/v1/ohn/events")).timeout(Duration.ofSeconds(10))
                .header("Authorization", "Bearer " + bearer).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(command))).build();
            return parse(http.send(request, HttpResponse.BodyHandlers.ofString()), 200, 201, 202);
        } catch (IOException | InterruptedException ex) {
            if (ex instanceof InterruptedException) Thread.currentThread().interrupt();
            throw new FoundationExceptions.Unavailable("OHN_UNREACHABLE");
        }
    }
    @Override public Optional<Receipt> receipt(String receiptId) {
        if (receiptId == null || !receiptId.matches("[A-Za-z0-9_.-]{1,100}")) throw new IllegalArgumentException("Invalid receiptId");
        try {
            HttpRequest request = HttpRequest.newBuilder(base.resolve("/api/integration/v1/ohn/events/receipts/" + receiptId)).timeout(Duration.ofSeconds(10))
                .header("Authorization", "Bearer " + bearer).GET().build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 404) return Optional.empty();
            return Optional.of(parse(response, 200));
        } catch (IOException | InterruptedException ex) {
            if (ex instanceof InterruptedException) Thread.currentThread().interrupt();
            throw new FoundationExceptions.Unavailable("OHN_UNREACHABLE");
        }
    }
    /** Transport success is not acceptance: only a well-formed receipt body counts, and the status is passed through. */
    private Receipt parse(HttpResponse<String> response, int... ok) {
        boolean accepted = false;
        for (int code : ok) accepted |= response.statusCode() == code;
        if (!accepted) throw new FoundationExceptions.Unavailable("OHN_HTTP_" + response.statusCode());
        try {
            var node = json.readTree(response.body());
            String id = node.path("receipt_id").asString("");
            String status = node.path("status").asString("");
            if (id.isBlank() || status.isBlank()) throw new FoundationExceptions.Unavailable("OHN_MALFORMED_RECEIPT");
            return new Receipt(id, status, Mode.SECURED_API);
        } catch (FoundationExceptions.Unavailable ex) { throw ex;
        } catch (RuntimeException ex) { throw new FoundationExceptions.Unavailable("OHN_MALFORMED_RECEIPT"); }
    }
}

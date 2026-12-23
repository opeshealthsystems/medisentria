package com.opeshealth.medisentria.surveillance;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.OutboundAddress;
import com.opeshealth.medisentria.surveillance.HttpsNotificationSender.Credentials;
import com.opeshealth.medisentria.surveillance.NotificationSender.Kind;
import com.sun.net.httpserver.*;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.KeyStore;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import javax.net.ssl.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The HTTPS sender against a local synthetic receiver. Synthetic addresses, keys and tokens only. */
class HttpsNotificationSenderTest {
    static final UUID TENANT = UUID.randomUUID();
    static final String KEY = "11111111-1111-4111-8111-111111111111";
    static final Credentials TOKEN = new Credentials("synthetic-token", "", "", "", "");

    private static HttpsNotificationSender sender(String url, Credentials c, boolean loopback) { return new HttpsNotificationSender(url, Set.of(TENANT), c, Duration.ofSeconds(1), loopback, loopback); }
    static String receipt(String key, String status, String ref) {
        return "{\"contractVersion\":\"1.0\",\"idempotencyKey\":\"" + key + "\",\"status\":\"" + status + "\"" + (ref == null ? "" : ",\"receiptRef\":\"" + ref + "\"") + ",\"reason\":" + (status.equals("ACCEPTED") ? "null" : "\"CONDITION_UNKNOWN\"") + "}";
    }
    private static NotificationSender.Outcome answer(int status, String body, Map<String, String> headers) throws Exception {
        HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        s.createContext("/", ex -> { ex.getRequestBody().readAllBytes(); headers.forEach(ex.getResponseHeaders()::set); byte[] b = body.getBytes(StandardCharsets.UTF_8); ex.sendResponseHeaders(status, b.length == 0 ? -1 : b.length); ex.getResponseBody().write(b); ex.close(); });
        s.start();
        try { return sender("http://127.0.0.1:" + s.getAddress().getPort() + "/n", TOKEN, true).send(KEY, "{}"); } finally { s.stop(0); }
    }

    @Test void startUpStopsOnAnAddressOrCredentialThatCannotBeUsed() {
        for (String bad : List.of("", "http://authority.example/x", "ftp://authority.example", "https://user:secret@authority.example/x", "https://", "not a url", "https://authority.invalid/x"))
            assertThrows(IllegalStateException.class, () -> sender(bad, TOKEN, false), bad);
        assertThrows(IllegalStateException.class, () -> sender("http://127.0.0.1/x", TOKEN, false), "plain HTTP even to this machine is for tests only");
        assertThrows(IllegalStateException.class, () -> sender("https://authority.example/x", new Credentials("", "", "", "", ""), false), "no credential");
        assertThrows(IllegalStateException.class, () -> sender("https://authority.example/x", new Credentials("", "/no/such/file", "", "", ""), false));
        assertThrows(IllegalStateException.class, () -> sender("https://authority.example/x", new Credentials("", "", "/no/such/file", "", ""), false));
        assertThrows(IllegalStateException.class, () -> new HttpsNotificationSender("https://authority.example/x", Set.of(), TOKEN, Duration.ofSeconds(1), false, false), "no organisation named");
        var ok = sender("https://authority.example/x", TOKEN, false);
        assertTrue(ok.configured(TENANT)); assertFalse(ok.configured(UUID.randomUUID()), "another organisation never uses this credential");
    }

    @Test void privateAddressesAreRefusedBeforeConnecting() throws Exception {
        for (String host : List.of("127.0.0.1", "10.1.2.3", "172.16.0.1", "192.168.1.1", "169.254.169.254", "100.64.0.1", "0.0.0.0", "224.0.0.1", "::1", "fd00::1", "fe80::1", "::ffff:10.0.0.1", "64:ff9b::a00:1", "2002:a00:1::1"))
            assertFalse(OutboundAddress.isPublic(host), host);
        assertTrue(OutboundAddress.isPublic("8.8.8.8")); assertTrue(OutboundAddress.isPublic("2001:4860:4860::8888"));
        var o = new HttpsNotificationSender("https://169.254.169.254/latest", Set.of(TENANT), TOKEN, Duration.ofSeconds(1), false, false).send(KEY, "{}");
        assertEquals("ADDRESS_NOT_ALLOWED", o.reason()); assertEquals(Kind.RETRY, o.kind());
    }

    @Test void onlyAWellFormedReceiptForThisMessageCountsAsDelivered() throws Exception {
        var ok = answer(200, receipt(KEY, "ACCEPTED", "NAT/2026/1"), Map.of());
        assertEquals(Kind.DELIVERED, ok.kind()); assertEquals("NAT/2026/1", ok.receiptRef());
        assertEquals(Kind.HELD, answer(202, receipt(KEY, "HELD", null), Map.of()).kind());
        var no = answer(200, receipt(KEY, "REJECTED", null), Map.of());
        assertEquals(Kind.REFUSED, no.kind()); assertEquals("CONDITION_UNKNOWN", no.authorityReason());
        for (String bad : List.of("", "OK", "{}", receipt("another-key-of-ours", "ACCEPTED", "R1"), receipt(KEY, "ACCEPTED", null), receipt(KEY, "ACCEPTED", "R<script>"), receipt(KEY, "MAYBE", "R1"), "[" + receipt(KEY, "ACCEPTED", "R1") + "]"))
            { var o = answer(200, bad, Map.of()); assertEquals(Kind.RETRY, o.kind(), bad); assertEquals("INVALID_RECEIPT", o.reason()); }
        assertEquals("INVALID_RECEIPT", answer(200, "x".repeat(100_000), Map.of()).reason(), "an answer that is too large is dropped");
    }

    @Test void aRefusalIsPermanentAndEverythingUnclearIsTriedAgain() throws Exception {
        var refused = answer(422, "{\"error\":\"REJECTED\",\"reason\":\"UNEXPECTED_FIELD\"}", Map.of());
        assertEquals(Kind.REFUSED, refused.kind()); assertEquals("UNEXPECTED_FIELD", refused.authorityReason());
        assertEquals(Kind.REFUSED, answer(400, "<html>", Map.of()).kind());
        assertEquals(new NotificationSender.Outcome(Kind.RETRY, 503, null, "AUTHORITY_UNAVAILABLE", null), answer(503, "", Map.of()));
        assertEquals("AUTHORITY_UNAVAILABLE", answer(429, "", Map.of()).reason());
        assertEquals("CREDENTIAL_REFUSED", answer(401, "", Map.of()).reason());
        assertEquals("UNEXPECTED_ANSWER", answer(404, "", Map.of()).reason());
        assertEquals("REDIRECTED", answer(307, "", Map.of("Location", "http://127.0.0.1:1/elsewhere")).reason());
        assertEquals("AUTHORITY_UNREACHABLE", sender("http://127.0.0.1:1/x", TOKEN, true).send(KEY, "{}").reason());
    }

    @Test void aSlowAnswerIsCutOffEvenWhenItTricklesIn(@TempDir Path dir) throws Exception {
        HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        s.setExecutor(java.util.concurrent.Executors.newCachedThreadPool());
        AtomicInteger calls = new AtomicInteger(); List<String> auth = Collections.synchronizedList(new ArrayList<>());
        s.createContext("/", ex -> {
            auth.add(ex.getRequestHeaders().getFirst("Authorization")); calls.incrementAndGet();
            ex.sendResponseHeaders(200, 0);
            try { for (int i = 0; i < 50; i++) { ex.getResponseBody().write(' '); ex.getResponseBody().flush(); Thread.sleep(100); } } catch (Exception gone) { /* the sender hung up */ } finally { ex.close(); }
        });
        s.start();
        try {
            Path token = Files.writeString(dir.resolve("token"), "first\n");
            var sender = sender("http://127.0.0.1:" + s.getAddress().getPort(), new Credentials("", token.toString(), "", "", ""), true);
            long before = System.nanoTime();
            assertEquals("TIMED_OUT", sender.send(KEY, "{}").reason());
            assertTrue(Duration.ofNanos(System.nanoTime() - before).toMillis() < 4000);
            Files.writeString(token, "renewed\n");
            sender.send(KEY, "{}");
            assertEquals(List.of("Bearer first", "Bearer renewed"), auth, "a renewed token is used without a restart");
            Files.delete(token);
            assertEquals("CREDENTIAL_MISSING", sender.send(KEY, "{}").reason()); assertEquals(2, calls.get());
        } finally { s.stop(0); }
    }

    @Test void aClientCertificateIdentifiesTheSender(@TempDir Path dir) throws Exception {
        for (String who : List.of("server", "client")) {
            keytool(dir, "-genkeypair", "-alias", who, "-keyalg", "EC", "-dname", "CN=" + who + ".synthetic", "-ext", "san=ip:127.0.0.1", "-validity", "2", "-storetype", "PKCS12", "-keystore", who + ".p12", "-storepass", "synthetic");
            keytool(dir, "-exportcert", "-rfc", "-alias", who, "-keystore", who + ".p12", "-storepass", "synthetic", "-file", who + ".pem");
        }
        keytool(dir, "-importcert", "-noprompt", "-alias", "client", "-file", "client.pem", "-storetype", "PKCS12", "-keystore", "trust.p12", "-storepass", "synthetic");
        var kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()); kmf.init(store(dir.resolve("server.p12")), "synthetic".toCharArray());
        var tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()); tmf.init(store(dir.resolve("trust.p12")));
        SSLContext ctx = SSLContext.getInstance("TLS"); ctx.init(kmf.getKeyManagers(), tmf.getTrustManagers(), null);
        HttpsServer s = HttpsServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        s.setHttpsConfigurator(new HttpsConfigurator(ctx) { @Override public void configure(HttpsParameters p) { SSLParameters q = ctx.getDefaultSSLParameters(); q.setNeedClientAuth(true); p.setSSLParameters(q); } });
        s.createContext("/", ex -> { ex.getRequestBody().readAllBytes(); byte[] b = receipt(KEY, "ACCEPTED", ((HttpsExchange) ex).getSSLSession().getPeerPrincipal().getName().contains("client.synthetic") ? "R-client" : "R-other").getBytes(StandardCharsets.UTF_8); ex.sendResponseHeaders(200, b.length); ex.getResponseBody().write(b); ex.close(); });
        s.start();
        try {
            String url = "https://127.0.0.1:" + s.getAddress().getPort() + "/n", pass = Files.writeString(dir.resolve("pass"), "synthetic\n").toString(), ca = dir.resolve("server.pem").toString();
            // The first secure connection of a process takes seconds on a busy machine; how short waits behave is tested on its own.
            var sent = new HttpsNotificationSender(url, Set.of(TENANT), new Credentials("", "", dir.resolve("client.p12").toString(), pass, ca), Duration.ofSeconds(20), true, true).send(KEY, "{}");
            assertEquals("R-client", sent.receiptRef(), sent.toString());
            assertEquals(Kind.RETRY, sender(url, new Credentials("t", "", "", "", ca), true).send(KEY, "{}").kind(), "without the certificate the authority does not answer");
            assertEquals("SECURE_CONNECTION_FAILED", new HttpsNotificationSender(url, Set.of(TENANT), TOKEN, Duration.ofSeconds(20), true, true).send(KEY, "{}").reason(), "an authority we cannot verify is never sent anything");
        } finally { s.stop(0); }
    }
    private static KeyStore store(Path p) throws Exception { KeyStore k = KeyStore.getInstance("PKCS12"); try (InputStream in = Files.newInputStream(p)) { k.load(in, "synthetic".toCharArray()); } return k; }
    private static void keytool(Path dir, String... args) throws Exception {
        List<String> cmd = new ArrayList<>(List.of(Path.of(System.getProperty("java.home"), "bin", "keytool").toString())); cmd.addAll(List.of(args));
        Process p = new ProcessBuilder(cmd).directory(dir.toFile()).redirectErrorStream(true).start();
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertEquals(0, p.waitFor(), out);
    }
}

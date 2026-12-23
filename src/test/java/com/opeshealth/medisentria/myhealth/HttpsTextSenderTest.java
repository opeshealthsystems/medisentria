package com.opeshealth.medisentria.myhealth;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.myhealth.HttpsTextSender.Provider;
import com.opeshealth.medisentria.myhealth.TextSender.Kind;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.atomic.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

/** The configurable provider against an invented one on this machine. */
class HttpsTextSenderTest {
    @TempDir static Path dir;
    private static HttpServer server;
    private static final AtomicReference<String> BODY = new AtomicReference<>(), KEY = new AtomicReference<>(), KIND = new AtomicReference<>(), METHOD = new AtomicReference<>();
    private static final AtomicInteger STATUS = new AtomicInteger(200), ELSEWHERE = new AtomicInteger();
    private static volatile String answer = "", wait = "";
    private static Path secret;
    private final UUID org = UUID.randomUUID(), id = UUID.randomUUID();

    @BeforeAll static void start() throws IOException {
        secret = Files.writeString(dir.resolve("key"), "Bearer invented-key\n");
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(java.util.concurrent.Executors.newCachedThreadPool(r -> { Thread t = new Thread(r); t.setDaemon(true); return t; }));
        server.createContext("/elsewhere", ex -> { ELSEWHERE.incrementAndGet(); ex.sendResponseHeaders(200, -1); ex.close(); });
        server.createContext("/send", ex -> { try (ex) {
            BODY.set(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)); KEY.set(ex.getRequestHeaders().getFirst("X-Key")); KIND.set(ex.getRequestHeaders().getFirst("Content-Type")); METHOD.set(ex.getRequestMethod());
            if (!wait.isEmpty()) try { Thread.sleep(3000); } catch (InterruptedException ignored) { return; }
            if (STATUS.get() >= 300 && STATUS.get() < 400) ex.getResponseHeaders().set("Location", "/elsewhere");
            byte[] b = answer.getBytes(StandardCharsets.UTF_8); ex.sendResponseHeaders(STATUS.get(), b.length == 0 ? -1 : b.length); if (b.length > 0) ex.getResponseBody().write(b);
        } });
        server.start();
    }
    @AfterAll static void stop() { server.stop(0); }
    @BeforeEach void reset() { STATUS.set(200); answer = "{\"messages\":[{\"id\":\"m-1\"}]}"; wait = ""; ELSEWHERE.set(0); }

    private String url() { return "http://127.0.0.1:" + server.getAddress().getPort() + "/send"; }
    private static final String JSON = "{\"to\":\"{number}\",\"from\":\"{sender}\",\"body\":\"{text}\",\"ref\":\"{id}\",\"plain\":{digits}}";
    private HttpsTextSender make(String url, String method, String header, String file, String format, String body, String ok, String pointer, String sender) { return new HttpsTextSender(new Provider(url, method, header, file, format, body, ok, pointer, sender), Set.of(org), Duration.ofSeconds(1), false, true); }
    private HttpsTextSender json() { return make(url(), "POST", "X-Key", secret.toString(), "json", JSON, "200,202", "/messages/0/id", "HEALTH"); }

    @Test void theMessageIsBuiltFromTheTemplateAndTheProvidersNumberIsKept() {
        var o = json().send("+237670000001", "Say \"hello\"\\ {id} é", id);
        assertEquals(new TextSender.Outcome(Kind.SENT, 200, null, "m-1"), o);
        assertEquals("{\"to\":\"+237670000001\",\"from\":\"HEALTH\",\"body\":\"Say \\\"hello\\\"\\\\ {id} é\",\"ref\":\"" + id + "\",\"plain\":237670000001}", BODY.get());
        assertEquals("Bearer invented-key", KEY.get()); assertEquals("application/json", KIND.get());
        assertTrue(json().configured(org)); assertFalse(json().configured(UUID.randomUUID()));
        answer = "42";
        assertEquals("42", make(url(), "PUT", "X-Key", secret.toString(), "form", "to={number}&m={text}&k=1", "200", "", "").send("+237670000001", "a&b=c d", id).kind() == Kind.SENT ? answer : "no");
        assertEquals("to=%2B237670000001&m=a%26b%3Dc+d&k=1", BODY.get()); assertEquals("PUT", METHOD.get());
    }
    @Test void unclearAnswersAreRepeatedAndRefusalsAreNot() {
        for (int s : new int[] {500, 503, 408, 429, 401}) { STATUS.set(s); assertEquals(Kind.RETRY, json().send("+237670000001", "x", id).kind(), "" + s); }
        for (int s : new int[] {400, 404, 422, 201}) { STATUS.set(s); assertEquals(Kind.FAILED, json().send("+237670000001", "x", id).kind(), "" + s); }
        STATUS.set(200); answer = "{\"error\":\"bad number\"}"; assertEquals("NO_MESSAGE_ID", json().send("+237670000001", "x", id).reason());
        answer = "x".repeat(20_000); assertEquals("SMS_UNEXPECTED_ANSWER", json().send("+237670000001", "x", id).reason());
        STATUS.set(307); answer = ""; assertEquals("SMS_REDIRECTED", json().send("+237670000001", "x", id).reason()); assertEquals(0, ELSEWHERE.get());
        STATUS.set(200); wait = "yes"; assertEquals("SMS_TIMED_OUT", json().send("+237670000001", "x", id).reason());
    }
    @Test void aPrivateAddressIsRefusedUnlessAllowed() {
        var o = new HttpsTextSender(new Provider("https://127.0.0.1:9/x", "POST", "X-Key", secret.toString(), "json", JSON, "200", "", "H"), Set.of(org), Duration.ofSeconds(1), false, false).send("+237670000001", "x", id);
        assertEquals("SMS_ADDRESS_NOT_ALLOWED", o.reason());
    }
    @Test void anUnusableSettingStopsStartUp() {
        String s = secret.toString(), u = url();
        List<org.junit.jupiter.api.function.Executable> bad = List.of(
            () -> make("http://example.org/send", "POST", "X-Key", s, "json", JSON, "200", "", "H"), () -> make("", "POST", "X-Key", s, "json", JSON, "200", "", "H"),
            () -> make(u, "GET", "X-Key", s, "json", JSON, "200", "", "H"), () -> make(u, "POST", "", s, "json", JSON, "200", "", "H"), () -> make(u, "POST", "Host", s, "json", JSON, "200", "", "H"),
            () -> make(u, "POST", "X-Key", dir.resolve("none").toString(), "json", JSON, "200", "", "H"), () -> make(u, "POST", "X-Key", "", "json", JSON, "200", "", "H"), () -> make(u, "POST", "X-Key", s, "xml", JSON, "200", "", "H"),
            () -> make(u, "POST", "X-Key", s, "json", "{\"to\":\"{number}\"}", "200", "", ""), () -> make(u, "POST", "X-Key", s, "json", "{\"to\":\"{number}\",\"m\":\"{text}\",\"x\":\"{name}\"}", "200", "", ""), () -> make(u, "POST", "X-Key", s, "json", "{\"to\":\"{number}\",\"m\":\"{text}\"", "200", "", ""),
            () -> make(u, "POST", "X-Key", s, "json", JSON, "200", "", ""), () -> make(u, "POST", "X-Key", s, "json", JSON, "ok", "", "H"), () -> make(u, "POST", "X-Key", s, "json", JSON, "302", "", "H"), () -> make(u, "POST", "X-Key", s, "json", JSON, "200", "messages", "H"),
            () -> make(u, "POST", "X-Key", s, "form", "{number} {text}", "200", "", ""));
        for (int i = 0; i < bad.size(); i++) assertThrows(IllegalStateException.class, bad.get(i), "case " + i);
        for (String[] x : new String[][] {{"https", "", "", "10"}, {"https", "not-an-id", "+237", "10"}, {"off", "", "237", "10"}, {"off", "", "", "99"}}) assertThrows(IllegalStateException.class, () -> new TextMessageSettings(x[0], x[1], x[2], x[3], "5", "60", "300"), String.join("|", x));
    }
}

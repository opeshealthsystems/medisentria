package com.opeshealth.medisentria.reporting;

import com.sun.net.httpserver.*;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** A stand-in for the DHIS2 dataValueSets resource on this machine: answers in the documented shape and stores values. Not DHIS2; it proves nothing about a real installation. */
final class SyntheticDhis2 implements AutoCloseable {
    static final String TOKEN = "d2pat_synthetic0000000000000000000000000000";
    enum Mode { OK, CONFLICT_DRY, CONFLICT_IMPORT, REFUSE_TOKEN, REDIRECT, HANG_BEFORE_STORING, HANG_AFTER_STORING, MALFORMED, ASYNC, ERROR_500, HUGE, DOWN_FOR_READING }
    volatile Mode mode = Mode.OK;
    volatile boolean plain; // the answer shape before 2.38
    final Map<String, String> held = new ConcurrentHashMap<>();
    final List<String> requests = new CopyOnWriteArrayList<>(), bodies = new CopyOnWriteArrayList<>(), keys = new CopyOnWriteArrayList<>();
    private final HttpServer server;
    private final ExecutorService pool = Executors.newCachedThreadPool();
    private final JsonMapper json = JsonMapper.builder().build();

    SyntheticDhis2() {
        try { server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0); } catch (IOException e) { throw new IllegalStateException(e); }
        server.createContext("/dhis/api/dataValueSets", x -> { try (x) { handle(x); } }); server.setExecutor(pool); server.start();
    }
    String url() { return "http://127.0.0.1:" + server.getAddress().getPort() + "/dhis"; }
    @Override public void close() { server.stop(0); pool.shutdownNow(); }
    void reset(Mode m) { mode = m; requests.clear(); bodies.clear(); keys.clear(); held.clear(); }

    private static void answer(HttpExchange x, int status, String body) throws IOException { byte[] b = body.getBytes(StandardCharsets.UTF_8); x.sendResponseHeaders(status, b.length); x.getResponseBody().write(b); }
    private void hang() { try { Thread.sleep(3000); } catch (InterruptedException e) { Thread.currentThread().interrupt(); } }
    private String key(JsonNode v, JsonNode set) { return set.path("orgUnit").asString("") + "/" + set.path("period").asString("") + "/" + v.path("dataElement").asString("") + "/" + v.path("categoryOptionCombo").asString("HllvX50cXC0"); }

    private void handle(HttpExchange x) throws IOException {
        String query = String.valueOf(x.getRequestURI().getQuery()); requests.add(x.getRequestMethod() + " " + query);
        if (mode == Mode.REFUSE_TOKEN || !("ApiToken " + TOKEN).equals(x.getRequestHeaders().getFirst("Authorization"))) { answer(x, 401, "{\"httpStatus\":\"Unauthorized\",\"status\":\"ERROR\",\"message\":\"bad token " + TOKEN + "\"}"); return; }
        if (mode == Mode.REDIRECT) { x.getResponseHeaders().add("Location", url() + "/elsewhere"); answer(x, 302, ""); return; }
        if (x.getRequestMethod().equals("GET")) { read(x, query); return; }
        boolean dry = query.contains("dryRun=true");
        String body = new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8); bodies.add(body); keys.add(x.getRequestHeaders().getFirst("Idempotency-Key"));
        JsonNode set = json.readTree(body); int n = set.path("dataValues").size();
        if (dry) { if (mode == Mode.CONFLICT_DRY) summary(x, 409, "WARNING", 0, 0, 1, true); else summary(x, 200, "SUCCESS", n, 0, 0, false); return; }
        switch (mode) {
            case HANG_BEFORE_STORING -> hang();
            case HANG_AFTER_STORING -> { store(set, 0); hang(); }
            case CONFLICT_IMPORT -> { store(set, 1); summary(x, 409, "WARNING", n - 1, 0, 1, true); }
            case MALFORMED -> { store(set, 0); answer(x, 200, "<html>Login</html>"); }
            case ASYNC -> answer(x, 200, "{\"httpStatus\":\"OK\",\"status\":\"OK\",\"response\":{\"responseType\":\"JobConfigurationWebMessageResponse\"}}");
            case ERROR_500 -> answer(x, 500, "{\"status\":\"ERROR\",\"message\":\"down\"}");
            case HUGE -> answer(x, 200, "[" + "1,".repeat(800_000) + "1]");
            default -> { int same = store(set, 0); summary(x, 200, "SUCCESS", n - same, 0, same, false); }
        }
    }
    private int store(JsonNode set, int skip) {
        int same = 0, i = 0;
        for (JsonNode v : set.path("dataValues")) if (i++ >= skip) { String value = v.path("value").asString(""); if (value.equals(held.put(key(v, set), value))) same++; }
        return same;
    }
    private void summary(HttpExchange x, int http, String status, int imported, int updated, int ignored, boolean conflict) throws IOException {
        String s = "{\"responseType\":\"ImportSummary\",\"status\":\"" + status + "\",\"importCount\":{\"imported\":" + imported + ",\"updated\":" + updated + ",\"ignored\":" + ignored + ",\"deleted\":0},\"conflicts\":["
            + (conflict ? "{\"object\":\"fbfJHSPpUQD\",\"value\":\"Data element not in data set\",\"errorCode\":\"E7643\"}" : "") + "],\"dataSetComplete\":\"false\"}";
        answer(x, http, plain ? s : "{\"httpStatus\":\"" + (http == 200 ? "OK" : "Conflict") + "\",\"httpStatusCode\":" + http + ",\"status\":\"" + (http == 200 ? "OK" : "WARNING") + "\",\"message\":\"Import\",\"response\":" + s + "}");
    }
    private void read(HttpExchange x, String query) throws IOException {
        if (mode == Mode.DOWN_FOR_READING) { answer(x, 503, ""); return; }
        String org = query.replaceAll(".*orgUnit=([^&]*).*", "$1"), period = query.replaceAll(".*period=([^&]*).*", "$1");
        var rows = held.entrySet().stream().filter(e -> e.getKey().startsWith(org + "/" + period + "/")).map(e -> { String[] k = e.getKey().split("/"); return "{\"dataElement\":\"" + k[2] + "\",\"categoryOptionCombo\":\"" + k[3] + "\",\"period\":\"" + period + "\",\"orgUnit\":\"" + org + "\",\"value\":\"" + e.getValue() + "\"}"; }).toList();
        answer(x, 200, rows.isEmpty() ? "{}" : "{\"dataValues\":[" + String.join(",", rows) + "]}");
    }
}

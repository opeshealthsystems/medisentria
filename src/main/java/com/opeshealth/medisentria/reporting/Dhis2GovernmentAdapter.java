package com.opeshealth.medisentria.reporting;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.*;
import java.net.http.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * DHIS2 Web API dataValueSets: a dry run, then the import, then (at reconciliation) a read of what DHIS2 now holds. DHIS2 has no receipt number and no idempotency key of its own: the same
 * figures imported twice overwrite themselves, and the reference kept here is a digest of what was sent. Proven against a synthetic server only; a real DHIS2 has not confirmed it.
 * One national credential serves one named organisation. The token is never logged, returned or put in an exception.
 */
public final class Dhis2GovernmentAdapter implements GovernmentReportingAdapter {
    public static final String RECIPIENT = "dhis2:national";
    private static final Pattern UID = Pattern.compile("[A-Za-z][A-Za-z0-9]{10}"), ELEMENT = Pattern.compile(UID.pattern() + "(\\." + UID.pattern() + ")?");
    private static final int MAX_BODY = 1_000_000, MAX_NOTES = 20;

    public record Settings(String baseUrl, String token, String dataSet, Duration timeout, UUID tenant, boolean allowPrivateAddress) {
        @Override public String toString() { return "Settings[" + baseUrl + "]"; } // never the token
    }

    private final Settings settings;
    private final String endpoint, host;
    private final HttpClient http;
    private final JsonMapper json = JsonMapper.builder().build();

    public Dhis2GovernmentAdapter(Settings s) { this(s, false); }

    /** loopbackHttp exists for the synthetic test server and cannot be reached from configuration. */
    Dhis2GovernmentAdapter(Settings s, boolean loopbackHttp) {
        URI u;
        try { u = new URI(s.baseUrl() == null ? "" : s.baseUrl().trim()); } catch (URISyntaxException e) { throw new IllegalStateException("The DHIS2 address is not valid"); }
        boolean ok = "https".equalsIgnoreCase(u.getScheme()) || loopbackHttp && "http".equalsIgnoreCase(u.getScheme()) && "127.0.0.1".equals(u.getHost());
        if (!ok || u.getHost() == null || u.getRawUserInfo() != null || u.getRawQuery() != null || u.getRawFragment() != null) throw new IllegalStateException("The DHIS2 address must be a plain https address");
        if (s.token() == null || !s.token().matches("[\\x21-\\x7E]{10,500}")) throw new IllegalStateException("The DHIS2 access token is missing or not valid");
        if (s.dataSet() == null || !UID.matcher(s.dataSet()).matches()) throw new IllegalStateException("The DHIS2 data set must be an 11-character DHIS2 identifier");
        if (s.tenant() == null) throw new IllegalStateException("The organisation allowed to use the DHIS2 connection must be named");
        if (s.timeout() == null || s.timeout().compareTo(Duration.ofMillis(100)) < 0 || s.timeout().compareTo(Duration.ofSeconds(60)) > 0) throw new IllegalStateException("The DHIS2 time limit must be at most 60 seconds");
        this.settings = s; this.host = u.getHost(); this.endpoint = u.toString().replaceAll("/+$", "") + "/api/dataValueSets";
        this.http = HttpClient.newBuilder().connectTimeout(s.timeout()).followRedirects(HttpClient.Redirect.NEVER).build();
    }

    @Override public boolean supports(String recipientRef) { return RECIPIENT.equals(recipientRef); }
    @Override public List<String> recipients(UUID tenant) { return settings.tenant().equals(tenant) ? List.of(RECIPIENT) : List.of(); }
    @Override public boolean test() { return false; }
    @Override public boolean requiresOrgUnitMap() { return true; }
    @Override public boolean validElement(String ref) { return ref != null && ELEMENT.matcher(ref).matches(); }
    @Override public boolean validOrgUnit(String ref) { return ref != null && UID.matcher(ref).matches(); }

    private record Answer(int status, String body) {}
    /** The request certainly did not reach the receiver. */
    private static final class NotSent extends Exception { NotSent(String m) { super(m, null, false, false); } }
    /** The request left, and what happened to it is not known. */
    private static final class NoAnswer extends Exception { NoAnswer(String m) { super(m, null, false, false); } }
    private record Summary(String status, int imported, int updated, int ignored, int conflicts, List<String> notes) {}

    @Override public Response submit(Submission s) {
        if (!validOrgUnit(s.externalOrgUnit()) || s.valuesByElement().isEmpty() || !s.valuesByElement().keySet().stream().allMatch(this::validElement) || s.valuesByElement().values().stream().anyMatch(Objects::isNull))
            return refused(0, null, List.of("The report cannot be written as DHIS2 data values"));
        String body = payload(s), receipt = "sha256:" + digest(body).substring(0, 32);
        // 1. Dry run: DHIS2 checks everything and stores nothing. Anything but a clean answer means nothing is sent.
        Answer dry;
        try { dry = post(body, s.idempotencyKey(), true); }
        catch (NotSent | NoAnswer e) { return refused(0, null, List.of("Trial run: " + e.getMessage())); }
        Summary check = summary(dry.body());
        if (!ok(dry.status()) || check == null || !check.status().equals("SUCCESS") || check.conflicts() > 0) {
            List<String> notes = new ArrayList<>(); notes.add("Trial run refused; nothing was stored"); if (check != null) notes.addAll(check.notes()); else notes.add(plain(dry));
            return refused(dry.status(), check, notes);
        }
        // 2. The import itself.
        Answer a;
        try { a = post(body, s.idempotencyKey(), false); }
        catch (NotSent e) { return refused(0, null, List.of(e.getMessage())); }
        catch (NoAnswer e) { return new Response(0, null, null, null, null, null, Outcome.UNKNOWN, List.of(e.getMessage())); }
        Summary r = summary(a.body());
        if (r == null) {
            boolean refusal = a.status() >= 300 && a.status() < 500 && a.status() != 408 && a.status() != 409;
            return new Response(a.status(), null, null, null, null, null, refusal ? Outcome.REFUSED : Outcome.UNKNOWN, List.of(plain(a)));
        }
        // DHIS2 stores the good values of a set and leaves out the bad ones, also when it answers 409.
        boolean nothingStored = r.imported() + r.updated() == 0 && (r.conflicts() > 0 || r.status().equals("ERROR"));
        Outcome o = nothingStored ? Outcome.REFUSED : ok(a.status()) || a.status() == 409 ? Outcome.SENT : Outcome.UNKNOWN;
        return new Response(a.status(), o == Outcome.SENT ? receipt : null, r.imported(), r.updated(), r.ignored(), r.conflicts(), o, r.notes());
    }

    @Override public ReadBack readBack(Submission s) {
        Answer a;
        try { a = exchange(HttpRequest.newBuilder(URI.create(endpoint + "?dataSet=" + settings.dataSet() + "&period=" + period(s) + "&orgUnit=" + s.externalOrgUnit())).GET()); }
        catch (NotSent | NoAnswer e) { return new ReadBack(Match.UNAVAILABLE, List.of(e.getMessage())); }
        JsonNode root = a.status() == 200 ? tree(a.body()) : null;
        if (root == null || !root.isObject() || !root.isEmpty() && !root.has("dataValues") && !root.has("dataSet") && !root.has("orgUnit") || root.has("dataValues") && !root.path("dataValues").isArray())
            return new ReadBack(Match.UNAVAILABLE, List.of(plain(a)));
        List<JsonNode> held = new ArrayList<>();
        for (JsonNode v : root.path("dataValues")) if (v.path("orgUnit").asString(s.externalOrgUnit()).equals(s.externalOrgUnit()) && v.path("period").asString(period(s)).equals(period(s)) && !v.path("deleted").asBoolean(false)) held.add(v);
        int same = 0, found = 0;
        List<String> notes = new ArrayList<>();
        for (var e : s.valuesByElement().entrySet()) {
            String[] id = e.getKey().split("\\.");
            var values = held.stream().filter(v -> v.path("dataElement").asString("").equals(id[0]) && (id.length == 1 || v.path("categoryOptionCombo").asString("").equals(id[1]))).map(v -> v.path("value").asString("")).toList();
            if (!values.isEmpty()) found++;
            if (values.size() == 1 && equal(values.getFirst(), e.getValue())) same++;
            else note(notes, e.getKey() + (values.isEmpty() ? " is not held by the receiver" : " differs at the receiver"));
        }
        return new ReadBack(same == s.valuesByElement().size() ? Match.SAME : found == 0 ? Match.NONE : Match.DIFFERENT, List.copyOf(notes));
    }
    private static boolean equal(String held, Long sent) { try { return new BigDecimal(held).compareTo(BigDecimal.valueOf(sent)) == 0; } catch (NumberFormatException e) { return false; } }

    private static String period(Submission s) { return s.period().replace("-", ""); }

    /** completeDate is never set: declaring a data set complete is a decision for the people who own it in DHIS2. */
    private String payload(Submission s) {
        List<Map<String, Object>> values = new ArrayList<>();
        new TreeMap<>(s.valuesByElement()).forEach((ref, value) -> {
            String[] id = ref.split("\\.");
            Map<String, Object> v = new LinkedHashMap<>();
            v.put("dataElement", id[0]); if (id.length == 2) v.put("categoryOptionCombo", id[1]);
            v.put("value", value.toString()); if (s.label() != null) v.put("comment", s.label());
            values.add(v);
        });
        Map<String, Object> set = new LinkedHashMap<>();
        set.put("dataSet", settings.dataSet()); set.put("period", period(s)); set.put("orgUnit", s.externalOrgUnit()); set.put("dataValues", values);
        return json.writeValueAsString(set);
    }

    private Answer post(String body, String key, boolean dryRun) throws NotSent, NoAnswer {
        return exchange(HttpRequest.newBuilder(URI.create(endpoint + "?importStrategy=CREATE_AND_UPDATE&dryRun=" + dryRun)).header("Content-Type", "application/json")
            .header("Idempotency-Key", key + (dryRun ? ":dry" : "")).POST(HttpRequest.BodyPublishers.ofString(body)));
    }

    private Answer exchange(HttpRequest.Builder b) throws NotSent, NoAnswer {
        checkAddress();
        HttpRequest q = b.timeout(settings.timeout()).header("Accept", "application/json").header("Authorization", "ApiToken " + settings.token()).build();
        var call = http.sendAsync(q, i -> new Limited());
        try {
            var r = call.get(settings.timeout().toMillis(), TimeUnit.MILLISECONDS); // covers the body too, not only the headers
            return new Answer(r.statusCode(), new String(r.body(), StandardCharsets.UTF_8));
        } catch (TimeoutException e) { call.cancel(true); throw new NoAnswer("No answer within the time limit");
        } catch (InterruptedException e) { call.cancel(true); Thread.currentThread().interrupt(); throw new NoAnswer("Interrupted while waiting for the answer");
        } catch (ExecutionException e) {
            Throwable c = e.getCause();
            if (c instanceof ConnectException || c instanceof HttpConnectTimeoutException || c instanceof javax.net.ssl.SSLHandshakeException) throw new NotSent("The receiver could not be reached");
            throw new NoAnswer(c instanceof HttpTimeoutException ? "No answer within the time limit" : "The connection was lost before a complete answer arrived");
        }
    }

    /** Checked on every request: an address that later points inside our own network must not receive the token or the figures. */
    private void checkAddress() throws NotSent {
        if (settings.allowPrivateAddress()) return;
        try { for (InetAddress a : InetAddress.getAllByName(host)) if (isPrivate(a)) throw new NotSent("The receiver's address is a private network address, which is not allowed"); }
        catch (UnknownHostException e) { throw new NotSent("The receiver's address could not be found"); }
    }
    static boolean isPrivate(InetAddress a) {
        byte[] b = a.getAddress();
        return a.isAnyLocalAddress() || a.isLoopbackAddress() || a.isLinkLocalAddress() || a.isSiteLocalAddress() || a.isMulticastAddress()
            || (b.length == 4 ? b[0] == 0 || (b[0] & 0xFF) == 100 && (b[1] & 0xC0) == 64 || (b[0] & 0xF0) == 0xF0 : (b[0] & 0xFE) == 0xFC);
    }

    /** Reads at most MAX_BODY bytes; a longer answer is an error, not something to hold in memory. */
    private static final class Limited implements HttpResponse.BodySubscriber<byte[]> {
        private final HttpResponse.BodySubscriber<byte[]> all = HttpResponse.BodySubscribers.ofByteArray();
        private java.util.concurrent.Flow.Subscription subscription;
        private long size;
        private boolean stopped;
        @Override public CompletionStage<byte[]> getBody() { return all.getBody(); }
        @Override public void onSubscribe(java.util.concurrent.Flow.Subscription s) { subscription = s; all.onSubscribe(s); }
        @Override public void onNext(List<ByteBuffer> item) {
            if (stopped) return;
            for (ByteBuffer b : item) size += b.remaining();
            if (size > MAX_BODY) { stopped = true; subscription.cancel(); all.onError(new IOException("Answer too long")); } else all.onNext(item);
        }
        @Override public void onError(Throwable t) { if (!stopped) all.onError(t); }
        @Override public void onComplete() { if (!stopped) all.onComplete(); }
    }

    private static boolean ok(int status) { return status >= 200 && status < 300; }
    private static Response refused(int status, Summary s, List<String> notes) {
        return new Response(status, null, s == null ? null : 0, s == null ? null : 0, s == null ? null : s.ignored(), s == null ? null : s.conflicts(), Outcome.REFUSED, notes);
    }

    private JsonNode tree(String body) { try { return json.readTree(body); } catch (RuntimeException e) { return null; } }

    /** The import summary, on its own (before DHIS2 2.38) or inside "response" (since). Null when the answer is not one: it is then never read as success. */
    private Summary summary(String body) {
        JsonNode root = tree(body);
        if (root == null) return null;
        JsonNode s = root.path("response").isObject() ? root.path("response") : root, n = s.path("importCount");
        String status = s.path("status").asString("");
        for (String k : List.of("imported", "updated", "ignored")) if (!n.path(k).isInt() || n.path(k).asInt() < 0) return null;
        if (!Set.of("SUCCESS", "WARNING", "ERROR").contains(status) || s.has("conflicts") && !s.path("conflicts").isArray()) return null;
        List<String> notes = new ArrayList<>();
        for (JsonNode c : s.path("conflicts")) note(notes, c.path("value").asString(c.path("errorCode").asString("Conflict")) + (c.path("object").asString("").isBlank() ? "" : " (" + c.path("object").asString("") + ")"));
        if (!status.equals("SUCCESS") && notes.isEmpty()) note(notes, s.path("description").asString("The receiver reported a problem"));
        return new Summary(status, n.path("imported").asInt(), n.path("updated").asInt(), n.path("ignored").asInt(), s.path("conflicts").size(), List.copyOf(notes));
    }

    private String plain(Answer a) {
        if (a.status() == 401 || a.status() == 403) return "The receiver refused the access token (HTTP " + a.status() + ")";
        if (a.status() >= 300 && a.status() < 400) return "The receiver redirected the request, which is not followed (HTTP " + a.status() + ")";
        JsonNode r = tree(a.body());
        String m = r == null ? "" : r.path("message").asString("");
        return clean(m.isBlank() ? "The answer is not an import summary (HTTP " + a.status() + ")" : m + " (HTTP " + a.status() + ")");
    }
    private void note(List<String> notes, String text) { if (notes.size() < MAX_NOTES) notes.add(clean(text)); }
    /** The receiver's words are shown to people: plain text, short, and never with our token if it is echoed back. */
    private String clean(String s) { String t = s.replace(settings.token(), "***").replaceAll("[\\p{Cntrl}<>]", " ").trim(); return t.length() > 250 ? t.substring(0, 250) : t; }

    private static String digest(String s) { try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8))); } catch (Exception e) { throw new IllegalStateException(e); } }
}

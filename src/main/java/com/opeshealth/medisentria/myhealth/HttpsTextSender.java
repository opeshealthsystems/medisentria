package com.opeshealth.medisentria.myhealth;

import com.opeshealth.medisentria.foundation.BoundedBody;
import com.opeshealth.medisentria.foundation.OutboundAddress;
import java.io.IOException;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.*;
import java.util.stream.Collectors;
import tools.jackson.core.JsonPointer;
import tools.jackson.databind.json.JsonMapper;

/**
 * Any provider that takes one HTTPS request for one message (docs/release/text-messages.md). Address, header, body and the shape of the answer come from the environment. Redirects are refused, private
 * addresses are refused unless the operator allows them, and the time and size of the answer are bounded.
 */
final class HttpsTextSender implements TextSender {
    record Provider(String url, String method, String headerName, String headerSecretFile, String bodyFormat, String body, String successStatus, String messageIdPointer, String sender) {}
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Pattern HOLE = Pattern.compile("\\{([a-z]+)}");
    private static final Set<String> HOLES = Set.of("number", "digits", "text", "id", "sender");
    /** Set by the program or by the network; not the operator's to choose. */
    private static final Set<String> RESERVED = Set.of("host", "content-length", "content-type", "connection", "transfer-encoding", "upgrade", "expect");
    private static final int LARGEST_ANSWER = 16_384;

    private final URI endpoint;
    private final Provider p;
    private final Set<UUID> organisations;
    private final Set<Integer> success;
    private final JsonPointer idAt;
    private final Duration timeout;
    private final boolean form, allowPrivate;
    private final HttpClient http;

    HttpsTextSender(Provider p, Set<UUID> organisations, Duration timeout, boolean allowPrivate, boolean allowLoopbackHttp) {
        try { endpoint = OutboundAddress.https(p.url(), allowLoopbackHttp); } catch (IllegalStateException ex) { throw new IllegalStateException("MEDISENTRIA_SMS_URL: " + ex.getMessage()); }
        if (organisations.isEmpty()) throw new IllegalStateException("MEDISENTRIA_SMS_ORGANISATIONS must name the organisations that send text messages");
        // GET is refused: it would put telephone numbers in addresses, which are written to logs on the way.
        if (!Set.of("POST", "PUT").contains(p.method())) throw new IllegalStateException("MEDISENTRIA_SMS_METHOD must be POST or PUT");
        if (!p.headerName().matches("[A-Za-z0-9-]{1,60}") || RESERVED.contains(p.headerName().toLowerCase(Locale.ROOT))) throw new IllegalStateException("MEDISENTRIA_SMS_HEADER_NAME must name the header that carries the provider's key");
        this.p = p; this.organisations = organisations; this.timeout = timeout; this.allowPrivate = allowPrivate;
        try { secret(); } catch (IOException | RuntimeException ex) { throw new IllegalStateException("MEDISENTRIA_SMS_HEADER_SECRET_FILE cannot be read or holds no usable value"); }
        form = switch (p.bodyFormat()) { case "form" -> true; case "json" -> false; default -> throw new IllegalStateException("MEDISENTRIA_SMS_BODY_FORMAT must be json or form"); };
        Set<String> holes = HOLE.matcher(p.body()).results().map(m -> m.group(1)).collect(Collectors.toSet());
        if (!HOLES.containsAll(holes) || !holes.contains("text") || !(holes.contains("number") || holes.contains("digits"))) throw new IllegalStateException("MEDISENTRIA_SMS_BODY needs {number} or {digits}, and {text}; {id} and {sender} are optional and nothing else is known");
        if (holes.contains("sender") != !p.sender().isBlank()) throw new IllegalStateException("MEDISENTRIA_SMS_SENDER and {sender} in MEDISENTRIA_SMS_BODY belong together");
        if (!form) try { JSON.readTree(body("+10000000", "\"x\"", UUID.randomUUID())); } catch (RuntimeException ex) { throw new IllegalStateException("MEDISENTRIA_SMS_BODY is not valid JSON"); }
        if (form && !p.body().matches("[^\\s=&]+=[^\\s&]*(&[^\\s=&]+=[^\\s&]*)*")) throw new IllegalStateException("MEDISENTRIA_SMS_BODY is not a valid form: write name={number}&other={text}");
        try { success = Arrays.stream(p.successStatus().split(",")).map(x -> Integer.valueOf(x.trim())).collect(Collectors.toUnmodifiableSet()); } catch (NumberFormatException ex) { throw new IllegalStateException("MEDISENTRIA_SMS_SUCCESS_STATUS must be numbers separated by commas"); }
        if (success.stream().anyMatch(x -> x < 200 || x > 299)) throw new IllegalStateException("MEDISENTRIA_SMS_SUCCESS_STATUS must be between 200 and 299");
        try { idAt = p.messageIdPointer().isBlank() ? null : JsonPointer.compile(p.messageIdPointer().trim()); } catch (IllegalArgumentException ex) { throw new IllegalStateException("MEDISENTRIA_SMS_MESSAGE_ID_POINTER must start with /, for example /messages/0/id"); }
        http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).connectTimeout(timeout).followRedirects(HttpClient.Redirect.NEVER).build();
    }

    /** Read at every sending, so a renewed key is used without a restart. The whole value of the header, for example "Bearer abc". */
    private String secret() throws IOException {
        String v = Files.readString(Path.of(p.headerSecretFile())).strip();
        if (!v.matches("[\\x20-\\x7e]{1,8000}")) throw new IOException("No usable value");
        return v;
    }
    private String body(String number, String text, UUID id) {
        Map<String, String> v = Map.of("number", number, "digits", number.substring(1), "text", text, "id", id.toString(), "sender", p.sender());
        return HOLE.matcher(p.body()).replaceAll(m -> Matcher.quoteReplacement(form ? URLEncoder.encode(v.get(m.group(1)), StandardCharsets.UTF_8) : inside(v.get(m.group(1)))));
    }
    /** The text as it stands between the quotation marks of a JSON value. */
    private static String inside(String v) { String quoted = JSON.writeValueAsString(v); return quoted.substring(1, quoted.length() - 1); }

    @Override public boolean configured(UUID tenant) { return organisations.contains(tenant); }

    @Override public Outcome send(String number, String text, UUID id) {
        HttpRequest request;
        try {
            request = HttpRequest.newBuilder(endpoint).timeout(timeout).header("Content-Type", form ? "application/x-www-form-urlencoded" : "application/json").header("Accept", "application/json")
                .header(p.headerName(), secret()).method(p.method(), HttpRequest.BodyPublishers.ofString(body(number, text, id))).build();
        } catch (IOException ex) { return Outcome.retry(null, "SMS_KEY_MISSING"); }
        try { if (!allowPrivate && !loopbackTest() && !OutboundAddress.isPublic(endpoint.getHost())) return Outcome.retry(null, "SMS_ADDRESS_NOT_ALLOWED"); } catch (UnknownHostException ex) { return Outcome.retry(null, "PROVIDER_UNREACHABLE"); }
        CompletableFuture<HttpResponse<byte[]>> call = http.sendAsync(request, info -> new BoundedBody(LARGEST_ANSWER));
        try { return read(call.get(timeout.toMillis() + 500, TimeUnit.MILLISECONDS));
        } catch (TimeoutException ex) { call.cancel(true); return Outcome.retry(null, "SMS_TIMED_OUT");
        } catch (InterruptedException ex) { call.cancel(true); Thread.currentThread().interrupt(); return Outcome.retry(null, "SMS_NO_ANSWER");
        } catch (ExecutionException ex) {
            for (Throwable t = ex.getCause(); t != null; t = t.getCause()) {
                if (t instanceof HttpTimeoutException) return Outcome.retry(null, "SMS_TIMED_OUT");
                if (t instanceof BoundedBody.TooLarge) return Outcome.failed(null, "SMS_UNEXPECTED_ANSWER");
            }
            return Outcome.retry(null, "PROVIDER_UNREACHABLE");
        }
    }
    /** Only reachable when the test property let a plain http loopback address through at start-up. */
    private boolean loopbackTest() { return "http".equalsIgnoreCase(endpoint.getScheme()); }

    private Outcome read(HttpResponse<byte[]> r) {
        int s = r.statusCode();
        if (success.contains(s)) {
            if (idAt == null) return new Outcome(Kind.SENT, s, null, null);
            try {
                var id = JSON.readTree(r.body()).at(idAt);
                if (id.isString() || id.isIntegralNumber()) { String v = id.asString(); if (v.matches("[\\x21-\\x7e]{1,200}")) return new Outcome(Kind.SENT, s, null, v); }
            } catch (RuntimeException ignored) { /* not the agreed answer */ }
            // Some providers answer 200 to a refusal. Not repeated: the message may have gone.
            return Outcome.failed(s, "NO_MESSAGE_ID");
        }
        if (s == 401 || s == 403) return Outcome.retry(s, "SMS_KEY_REFUSED");
        if (s >= 500 || s == 408 || s == 425 || s == 429) return Outcome.retry(s, "PROVIDER_UNAVAILABLE");
        return Outcome.failed(s, s >= 300 && s < 400 ? "SMS_REDIRECTED" : "REFUSED_BY_PROVIDER");
    }
}

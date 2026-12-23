package com.opeshealth.medisentria.surveillance;

import com.opeshealth.medisentria.foundation.OutboundAddress;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.*;
import java.nio.ByteBuffer;
import java.nio.file.*;
import java.security.KeyStore;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import javax.net.ssl.*;

/**
 * Sends the notification contract over HTTPS to the one endpoint the operator configured, with a bearer secret, a client certificate, or both. Redirects are refused, private
 * addresses are refused unless the operator allows them, and the time and the size of the answer are bounded. Secrets are never logged and never appear in an outcome.
 */
final class HttpsNotificationSender implements NotificationSender {
    record Credentials(String bearer, String bearerFile, String certificateFile, String certificatePasswordFile, String trustedAuthorityFile) {}
    private static final Set<Integer> REFUSED = Set.of(400, 409, 410, 413, 415, 422);

    private final URI endpoint;
    private final Set<UUID> organisations;
    private final Credentials credentials;
    private final boolean allowPrivate;
    private final Duration timeout;
    private final HttpClient http;

    HttpsNotificationSender(String url, Set<UUID> organisations, Credentials c, Duration timeout, boolean allowPrivate, boolean allowLoopbackHttp) {
        try { this.endpoint = OutboundAddress.https(url, allowLoopbackHttp); } catch (IllegalStateException ex) { throw new IllegalStateException("MEDISENTRIA_NOTIFY_URL: " + ex.getMessage()); }
        if (organisations.isEmpty()) throw new IllegalStateException("MEDISENTRIA_NOTIFY_ORGANISATIONS must name the organisations whose notifications are sent");
        if (blank(c.bearer()) && blank(c.bearerFile()) && blank(c.certificateFile())) throw new IllegalStateException("Sending notifications needs MEDISENTRIA_NOTIFY_BEARER_FILE, MEDISENTRIA_NOTIFY_BEARER or MEDISENTRIA_NOTIFY_CLIENT_CERTIFICATE_FILE");
        this.organisations = organisations; this.credentials = c; this.timeout = timeout; this.allowPrivate = allowPrivate;
        if (!blank(c.bearer()) || !blank(c.bearerFile())) try { bearer(); } catch (IOException ex) { throw new IllegalStateException("MEDISENTRIA_NOTIFY_BEARER_FILE cannot be read or is not a token"); }
        var b = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).connectTimeout(timeout).followRedirects(HttpClient.Redirect.NEVER);
        if (!blank(c.certificateFile()) || !blank(c.trustedAuthorityFile())) b.sslContext(tls(c));
        this.http = b.build();
    }

    private static boolean blank(String s) { return s == null || s.isBlank(); }
    /** The file is read at every sending, so a renewed token is used without a restart. */
    private String bearer() throws IOException {
        String t = (blank(credentials.bearerFile()) ? credentials.bearer() : Files.readString(Path.of(credentials.bearerFile()))).trim();
        if (!t.matches("[\\x21-\\x7e]{1,8000}")) throw new IOException("No usable token");
        return t;
    }

    private static SSLContext tls(Credentials c) {
        try {
            char[] password = blank(c.certificatePasswordFile()) ? new char[0] : Files.readString(Path.of(c.certificatePasswordFile())).strip().toCharArray();
            KeyManager[] keys = null; TrustManager[] trust = null;
            if (!blank(c.certificateFile())) {
                KeyStore ks = KeyStore.getInstance("PKCS12");
                try (InputStream in = Files.newInputStream(Path.of(c.certificateFile()))) { ks.load(in, password); }
                if (ks.size() == 0) throw new IOException("Empty certificate file");
                var f = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()); f.init(ks, password); keys = f.getKeyManagers();
            }
            if (!blank(c.trustedAuthorityFile())) {
                KeyStore ts = KeyStore.getInstance(KeyStore.getDefaultType()); ts.load(null, null);
                int i = 0;
                try (InputStream in = Files.newInputStream(Path.of(c.trustedAuthorityFile()))) {
                    for (var cert : java.security.cert.CertificateFactory.getInstance("X.509").generateCertificates(in)) ts.setCertificateEntry("authority-" + i++, cert);
                }
                if (i == 0) throw new IOException("No certificate in file");
                var f = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()); f.init(ts); trust = f.getTrustManagers();
            }
            SSLContext ctx = SSLContext.getInstance("TLS"); ctx.init(keys, trust, null); return ctx;
        } catch (IOException | java.security.GeneralSecurityException ex) { throw new IllegalStateException("The client certificate or trusted authority file for notifications cannot be used"); }
    }

    @Override public boolean configured(UUID tenant) { return organisations.contains(tenant); }

    @Override public Outcome send(String key, String payload) {
        HttpRequest.Builder request = HttpRequest.newBuilder(endpoint).timeout(timeout).header("Content-Type", "application/json").header("Accept", "application/json").header("Idempotency-Key", key)
            .POST(HttpRequest.BodyPublishers.ofString(payload));
        if (!blank(credentials.bearer()) || !blank(credentials.bearerFile())) {
            try { request.header("Authorization", "Bearer " + bearer()); } catch (IOException ex) { return Outcome.retry(null, "CREDENTIAL_MISSING"); }
        }
        try { if (!allowPrivate && !OutboundAddress.isPublic(endpoint.getHost())) return Outcome.retry(null, "ADDRESS_NOT_ALLOWED"); } catch (UnknownHostException ex) { return Outcome.retry(null, "AUTHORITY_UNREACHABLE"); }
        // The request timeout stops at the answer's headers; the wait on the future also bounds an answer that trickles in.
        CompletableFuture<HttpResponse<byte[]>> call = http.sendAsync(request.build(), info -> new Bounded());
        try { return read(call.get(timeout.toMillis() + 500, TimeUnit.MILLISECONDS), key);
        } catch (TimeoutException ex) { call.cancel(true); return Outcome.retry(null, "TIMED_OUT");
        } catch (InterruptedException ex) { call.cancel(true); Thread.currentThread().interrupt(); return Outcome.retry(null, "NO_ANSWER");
        } catch (ExecutionException ex) {
            for (Throwable t = ex.getCause(); t != null; t = t.getCause()) {
                if (t instanceof HttpTimeoutException) return Outcome.retry(null, "TIMED_OUT");
                if (t instanceof TooLarge) return Outcome.retry(null, "INVALID_RECEIPT");
                if (t instanceof SSLException) return Outcome.retry(null, "SECURE_CONNECTION_FAILED");
            }
            return Outcome.retry(null, "AUTHORITY_UNREACHABLE");
        }
    }

    private static Outcome read(HttpResponse<byte[]> r, String key) {
        int s = r.statusCode();
        if (s >= 200 && s < 300) {
            var receipt = NotificationContract.receipt(r.body(), key).orElse(null);
            if (receipt == null) return Outcome.retry(s, "INVALID_RECEIPT");
            return switch (NotificationContract.Answer.valueOf(receipt.status())) {
                case ACCEPTED -> new Outcome(Kind.DELIVERED, s, receipt.receiptRef(), null, null);
                case HELD -> new Outcome(Kind.HELD, s, null, "HELD_BY_AUTHORITY", receipt.reason());
                case REJECTED -> new Outcome(Kind.REFUSED, s, receipt.receiptRef(), "REFUSED_BY_AUTHORITY", receipt.reason());
            };
        }
        if (s >= 300 && s < 400) return Outcome.retry(s, "REDIRECTED");
        if (s == 401 || s == 403) return Outcome.retry(s, "CREDENTIAL_REFUSED");
        if (REFUSED.contains(s)) return new Outcome(Kind.REFUSED, s, null, "REFUSED_BY_AUTHORITY", NotificationContract.refusalReason(r.body()));
        return Outcome.retry(s, s >= 500 || s == 408 || s == 425 || s == 429 ? "AUTHORITY_UNAVAILABLE" : "UNEXPECTED_ANSWER");
    }

    private static final class TooLarge extends IOException { TooLarge() { super("Answer too large"); } }
    /** Collects at most MAX_BYTES of the answer, then gives up. */
    private static final class Bounded implements HttpResponse.BodySubscriber<byte[]> {
        private final CompletableFuture<byte[]> done = new CompletableFuture<>();
        private final ByteArrayOutputStream out = new ByteArrayOutputStream();
        private Flow.Subscription subscription;
        @Override public CompletionStage<byte[]> getBody() { return done; }
        @Override public void onSubscribe(Flow.Subscription s) { subscription = s; s.request(Long.MAX_VALUE); }
        @Override public void onNext(List<ByteBuffer> items) {
            for (ByteBuffer b : items) {
                if (done.isDone()) return;
                if (out.size() + b.remaining() > NotificationContract.MAX_BYTES) { subscription.cancel(); done.completeExceptionally(new TooLarge()); return; }
                byte[] chunk = new byte[b.remaining()]; b.get(chunk); out.write(chunk, 0, chunk.length);
            }
        }
        @Override public void onError(Throwable t) { done.completeExceptionally(t); }
        @Override public void onComplete() { done.complete(out.toByteArray()); }
    }
}

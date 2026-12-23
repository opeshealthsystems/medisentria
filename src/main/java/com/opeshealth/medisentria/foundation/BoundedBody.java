package com.opeshealth.medisentria.foundation;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.concurrent.*;

/** Reads the answer of an outside service up to a limit, then gives up. */
public final class BoundedBody implements HttpResponse.BodySubscriber<byte[]> {
    public static final class TooLarge extends IOException { TooLarge() { super("Answer too large"); } }
    private final int limit;
    private final CompletableFuture<byte[]> done = new CompletableFuture<>();
    private final ByteArrayOutputStream out = new ByteArrayOutputStream();
    private Flow.Subscription subscription;
    public BoundedBody(int limit) { this.limit = limit; }
    @Override public CompletionStage<byte[]> getBody() { return done; }
    @Override public void onSubscribe(Flow.Subscription s) { subscription = s; s.request(Long.MAX_VALUE); }
    @Override public void onNext(List<ByteBuffer> items) {
        for (ByteBuffer b : items) {
            if (done.isDone()) return;
            if (out.size() + b.remaining() > limit) { subscription.cancel(); done.completeExceptionally(new TooLarge()); return; }
            byte[] chunk = new byte[b.remaining()]; b.get(chunk); out.write(chunk, 0, chunk.length);
        }
    }
    @Override public void onError(Throwable t) { done.completeExceptionally(t); }
    @Override public void onComplete() { done.complete(out.toByteArray()); }
}

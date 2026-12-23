package com.opeshealth.medisentria.surveillance;

import java.util.UUID;

/** The one way a disease notification leaves this system for the health authority. Never called inside a database transaction. */
public interface NotificationSender {
    enum Kind { DELIVERED, HELD, REFUSED, RETRY }
    /** RETRY covers every answer that leaves it unknown whether the authority has the message: it is sent again with the same idempotency key. */
    record Outcome(Kind kind, Integer httpStatus, String receiptRef, String reason, String authorityReason) {
        static Outcome retry(Integer status, String reason) { return new Outcome(Kind.RETRY, status, null, reason, null); }
    }
    /** Whether the operator set up sending for this organisation. */
    boolean configured(UUID tenant);
    Outcome send(String idempotencyKey, String payload);

    /** The default: nothing is transmitted, and people deliver notifications themselves. */
    final class Disabled implements NotificationSender {
        @Override public boolean configured(UUID tenant) { return false; }
        @Override public Outcome send(String idempotencyKey, String payload) { throw new IllegalStateException("Sending is not configured"); }
    }
}

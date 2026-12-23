package com.opeshealth.medisentria.myhealth;

import java.util.UUID;

/** Sends one short text to one telephone. The provider is configuration only; nothing here knows any particular one. */
interface TextSender {
    enum Kind { SENT, RETRY, FAILED }
    /** reason and providerRef never hold the number, the text or a secret. */
    record Outcome(Kind kind, Integer httpStatus, String reason, String providerRef) {
        static Outcome retry(Integer status, String reason) { return new Outcome(Kind.RETRY, status, reason, null); }
        static Outcome failed(Integer status, String reason) { return new Outcome(Kind.FAILED, status, reason, null); }
    }
    boolean configured(UUID tenant);
    /** Repeated with the same id after an unclear answer, so that a provider that recognises it does not send twice. */
    Outcome send(String number, String text, UUID id);

    /** The default: nothing is sent and the app says that text messages are not available. */
    final class Off implements TextSender {
        @Override public boolean configured(UUID tenant) { return false; }
        @Override public Outcome send(String number, String text, UUID id) { return Outcome.failed(null, "NOT_CONFIGURED"); }
    }
}

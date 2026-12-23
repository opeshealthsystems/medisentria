package com.opeshealth.medisentria.surveillance;

import com.opeshealth.medisentria.foundation.Check;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The disease notification contract, version 1.0 (docs/release/notification-delivery.md): what is sent to the authority, and the answer it gives. The same contract is received by
 * the national intake. Version 1.1 is a correction of a notification that was already received: our own proposal, which each authority must agree to.
 * No person is named or linked: condition, facility, time, classification, deadline and legal basis only.
 */
final class NotificationContract {
    private NotificationContract() {}
    static final String VERSION = "1.0";
    /** Corrections only. An authority answers either message with the same receipt, under either version number. */
    static final String CORRECTION_VERSION = "1.1";
    static final int MAX_BYTES = 16_384;
    static final List<String> FIELDS = List.of("contractVersion", "idempotencyKey", "notificationReference", "codeSystem", "codeVersion", "conditionCode", "facilityOfficialCode",
        "eventTime", "classification", "deadline", "legalBasis");
    static final List<String> CORRECTION_FIELDS = List.of("contractVersion", "messageType", "idempotencyKey", "correctionReference", "correctionNumber", "correctionKind", "originalIdempotencyKey", "originalReceiptRef",
        "notificationReference", "codeSystem", "codeVersion", "conditionCode", "facilityOfficialCode", "eventTime", "classification");
    private static final JsonMapper JSON = JsonMapper.builder().enable(tools.jackson.core.StreamReadFeature.STRICT_DUPLICATE_DETECTION)
        .enable(tools.jackson.databind.DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();

    enum Answer { ACCEPTED, HELD, REJECTED }
    /** ACCEPTED carries the receipt reference. HELD: received, a person at the authority must look at it; sending the same key again returns the current answer. */
    record Receipt(String contractVersion, String idempotencyKey, String status, String receiptRef, String reason, String receivedAt) {}

    static String write(Map<String, String> message) { return JSON.writeValueAsString(message); }

    /** A JSON object of text values only; anything else is refused. */
    static Map<String, String> read(byte[] body) {
        if (body == null || body.length == 0 || body.length > MAX_BYTES) throw new IllegalArgumentException("Invalid message");
        JsonNode node;
        try { node = JSON.readTree(body); } catch (RuntimeException ex) { throw new IllegalArgumentException("Invalid message"); }
        if (!node.isObject()) throw new IllegalArgumentException("Invalid message");
        Map<String, String> out = new TreeMap<>();
        for (var e : node.properties()) {
            if (e.getValue().isNull()) continue;
            if (!e.getValue().isString()) throw new IllegalArgumentException("Invalid message");
            out.put(e.getKey(), e.getValue().stringValue());
        }
        return out;
    }

    /** The authority's answer, or empty when it is not a well-formed answer to this very message (then nothing is assumed about what happened). */
    static Optional<Receipt> receipt(byte[] body, String expectedKey) {
        Map<String, String> m;
        try { m = read(body); } catch (IllegalArgumentException ex) { return Optional.empty(); }
        String status = m.get("status"), ref = m.get("receiptRef");
        if (!Set.of(VERSION, CORRECTION_VERSION).contains(Objects.toString(m.get("contractVersion"), "")) || !expectedKey.equals(m.get("idempotencyKey")) || status == null || Arrays.stream(Answer.values()).noneMatch(a -> a.name().equals(status))) return Optional.empty();
        if (ref != null && !Check.REF.matcher(ref).matches()) return Optional.empty();
        if (status.equals("ACCEPTED") && ref == null) return Optional.empty();
        return Optional.of(new Receipt(m.get("contractVersion"), expectedKey, status, ref, code(m.get("reason")), m.get("receivedAt")));
    }
    /** The reason of a refusal, when the body has one we can safely keep. */
    static String refusalReason(byte[] body) { try { return code(read(body).get("reason")); } catch (IllegalArgumentException ex) { return null; } }
    private static String code(String v) { return v != null && v.matches("[A-Z][A-Z0-9_]{0,59}") ? v : null; }

    static String sha256(String s) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8))); } catch (java.security.NoSuchAlgorithmException ex) { throw new IllegalStateException(ex); }
    }
}

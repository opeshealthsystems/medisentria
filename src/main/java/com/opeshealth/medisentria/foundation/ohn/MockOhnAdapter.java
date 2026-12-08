package com.opeshealth.medisentria.foundation.ohn;

import com.opeshealth.medisentria.foundation.FoundationExceptions;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * SYNTHETIC MOCK. Validates the contract envelope shape, keeps receipts in memory and labels every receipt MOCK.
 * A MOCK receipt is not official acceptance and is not evidence of partner conformance (gate REL-06 remains open).
 */
final class MockOhnAdapter implements OhnEvidencePort {
    static final List<String> REQUIRED = List.of("event_id", "event_type", "schema_version", "source_namespace", "source_record_ref", "source_version",
        "aggregate_ref", "aggregate_version", "tenant_ref", "purpose", "classification", "occurred_at", "recorded_at", "correlation_id",
        "payload_hash", "authority_epoch", "synthetic", "payload");
    private final Map<String, Receipt> byEvent = new ConcurrentHashMap<>();
    private final Map<String, String> hashByEvent = new ConcurrentHashMap<>();
    private final Map<String, Receipt> byReceipt = new ConcurrentHashMap<>();

    @Override public Mode mode() { return Mode.MOCK; }
    @Override public synchronized Receipt submit(Map<String, Object> command) {
        for (String field : REQUIRED) if (command == null || !command.containsKey(field)) throw new FoundationExceptions.Rejected("MISSING_" + field.toUpperCase());
        if (!"SYNTHETIC".equals(command.get("classification")) || !Boolean.TRUE.equals(command.get("synthetic"))) throw new FoundationExceptions.Rejected("SYNTHETIC_ONLY");
        String hash = String.valueOf(command.get("payload_hash"));
        if (!hash.matches("[a-f0-9]{64}")) throw new FoundationExceptions.Rejected("INVALID_PAYLOAD_HASH");
        String eventId = String.valueOf(command.get("event_id"));
        Receipt old = byEvent.get(eventId);
        if (old != null) {
            if (hashByEvent.get(eventId).equals(hash)) return old;
            throw new FoundationExceptions.Conflict("EVENT_ID_REUSED_WITH_DIFFERENT_PAYLOAD");
        }
        Receipt receipt = new Receipt("mock-" + eventId, "MOCK_RECORDED", Mode.MOCK);
        byEvent.put(eventId, receipt); hashByEvent.put(eventId, hash); byReceipt.put(receipt.receiptId(), receipt);
        return receipt;
    }
    @Override public Optional<Receipt> receipt(String receiptId) { return Optional.ofNullable(byReceipt.get(receiptId)); }
}

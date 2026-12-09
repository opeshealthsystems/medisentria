package com.opeshealth.medisentria.foundation.ohn;

import java.util.Map;
import java.util.Optional;

/**
 * Product-side port for the OHN evidence exchange (proposed contract: docs/specifications/v3.14.0/contracts/ohn.openapi.json).
 * OHN stays an external, separately secured service reached only through authorised API calls; no OHN source or database
 * is used. The mode is always reported so a mock is never mistaken for verified partner integration.
 */
public interface OhnEvidencePort {
    enum Mode { DISABLED, MOCK, SECURED_API }
    record Receipt(String receiptId, String status, Mode mode) {}
    Mode mode();
    /** Submit a contract Command envelope. Never retried implicitly; duplicate identical events return the original receipt. */
    Receipt submit(Map<String, Object> command);
    Optional<Receipt> receipt(String receiptId);
}

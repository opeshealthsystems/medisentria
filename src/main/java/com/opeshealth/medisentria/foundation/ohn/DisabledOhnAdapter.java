package com.opeshealth.medisentria.foundation.ohn;

import com.opeshealth.medisentria.foundation.FoundationExceptions;
import java.util.Map;
import java.util.Optional;

/** Default. Fails closed: nothing leaves the product until an authorised mode is configured. */
final class DisabledOhnAdapter implements OhnEvidencePort {
    @Override public Mode mode() { return Mode.DISABLED; }
    @Override public Receipt submit(Map<String, Object> command) { throw new FoundationExceptions.Unavailable("OHN_NOT_CONFIGURED"); }
    @Override public Optional<Receipt> receipt(String receiptId) { throw new FoundationExceptions.Unavailable("OHN_NOT_CONFIGURED"); }
}

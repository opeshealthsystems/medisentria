package com.opeshealth.medisentria.foundation.facility;

import java.util.Optional;

/**
 * Authoritative facility registry (OHN-05 candidate). The product never mints national identifiers: an official code
 * is only accepted if the registry confirms it. No OHN facility-registry route exists in the proposed contracts yet,
 * so the only implementation is the synthetic mock below; it is labelled in every record it produces.
 */
public interface FacilityRegistryPort {
    record RegistryRecord(String officialCode, String authorityRef, String basis) {}
    Optional<RegistryRecord> lookup(String officialCode);
}

package com.opeshealth.medisentria.foundation.facility;

import java.util.Optional;
import org.springframework.stereotype.Component;

/** SYNTHETIC MOCK, not a verified partner integration. Accepts only codes starting with SYN- (synthetic fixtures). */
@Component
class MockFacilityRegistry implements FacilityRegistryPort {
    static final String BASIS = "SYNTHETIC_MOCK";
    @Override public Optional<RegistryRecord> lookup(String officialCode) {
        if (officialCode != null && officialCode.startsWith("SYN-")) return Optional.of(new RegistryRecord(officialCode, "mock-registry:" + officialCode, BASIS));
        return Optional.empty();
    }
}

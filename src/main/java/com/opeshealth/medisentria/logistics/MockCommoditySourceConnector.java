package com.opeshealth.medisentria.logistics;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * TEST infrastructure, not a real stock system: fixed synthetic positions, nothing is fetched from outside. Sources: mock:lmis (three synthetic positions at
 * store-mock-1, one of them in a unit without an approved conversion), mock:lmis-v2 (the same positions one source version later, quantity changed),
 * mock:down (unavailable).
 */
@Component
class MockCommoditySourceConnector implements CommoditySourceConnector {
    @Override public boolean supports(String sourceRef) { return sourceRef.startsWith("mock:"); }
    @Override public List<SourceRecord> fetch(String sourceRef, String contractVersion) {
        Instant at = Instant.now().truncatedTo(ChronoUnit.DAYS); // stable within a day, so a repeated pull carries identical records
        LocalDate exp = LocalDate.now(java.time.ZoneOffset.UTC).plusDays(400);
        return switch (sourceRef) {
            case "mock:lmis" -> List.of(
                new SourceRecord("SYN-RDT", "LOT-MOCK-1", "store-mock-1", new BigDecimal("40"), "KIT25", at, 1, exp, new BigDecimal("2")),
                new SourceRecord("SYN-ACT", "LOT-MOCK-2", "store-mock-1", new BigDecimal("0"), "BOX10", at, 1, exp, new BigDecimal("1")),
                new SourceRecord("SYN-ITN", "LOT-MOCK-3", "store-mock-1", new BigDecimal("12"), "BALE", at, 1, exp, null));
            case "mock:lmis-v2" -> List.of(
                new SourceRecord("SYN-RDT", "LOT-MOCK-1", "store-mock-1", new BigDecimal("30"), "KIT25", at, 2, exp, new BigDecimal("2")));
            default -> throw new SourceUnavailable("synthetic source unavailable");
        };
    }
}

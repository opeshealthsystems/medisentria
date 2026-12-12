package com.opeshealth.medisentria.logistics;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * The one inbound route from an authoritative stock source (an LMIS or a facility pharmacy system, e.g. OHN-58 or MEDICATRA) under a signed data-sharing contract.
 * It returns the source's current stock positions as snapshots; it never returns patient dispensing rows. A connector that cannot reach its source throws
 * SourceUnavailable rather than returning an empty list, so that "no answer" is never read as "no stock". No source here is real until a contract exists.
 */
public interface CommoditySourceConnector {
    record SourceRecord(String productCode, String lotRef, String locationRef, BigDecimal quantity, String unit, Instant observedAt, long sourceVersion, LocalDate expiryDate, BigDecimal avgDailyUse) {}
    final class SourceUnavailable extends RuntimeException { public SourceUnavailable(String m) { super(m); } }
    boolean supports(String sourceRef);
    List<SourceRecord> fetch(String sourceRef, String contractVersion);
}

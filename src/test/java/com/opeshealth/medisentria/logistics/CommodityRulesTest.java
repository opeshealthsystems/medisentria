package com.opeshealth.medisentria.logistics;

import static com.opeshealth.medisentria.logistics.CommodityRules.*;
import static org.junit.jupiter.api.Assertions.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Pure commodity rules; synthetic values only. */
class CommodityRulesTest {
    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");
    private static final LocalDate TODAY = LocalDate.parse("2026-12-11");

    @Test void normalisationAndDaysOfStockNeverInventAValue() {
        assertEquals(0, d("1200").compareTo(normalize(d("12"), d("100"))));
        assertNull(normalize(d("12"), null));
        assertNull(daysOfStock(d("100"), null), "no consumption figure: missing, not zero");
        assertNull(daysOfStock(d("100"), d("0")));
        assertEquals(33L, daysOfStock(d("100"), d("3")));
    }

    @Test void statusFollowsPrecedence() {
        Instant fresh = NOW.minus(1, ChronoUnit.DAYS), old = NOW.minus(40, ChronoUnit.DAYS);
        assertEquals(UNIT_NOT_APPROVED, status(UNIT_NOT_APPROVED, null, fresh, null, null, NOW));
        assertEquals(STALE, status(NORMALIZED, d("0"), old, null, null, NOW));
        assertEquals(STOCKOUT, status(NORMALIZED, d("0"), fresh, TODAY.minusDays(3), null, NOW));
        assertEquals(EXPIRED, status(NORMALIZED, d("5"), fresh, TODAY.minusDays(1), null, NOW));
        assertEquals(EXPIRY_RISK, status(NORMALIZED, d("5"), fresh, TODAY.plusDays(60), null, NOW));
        assertEquals(EXPIRY_RISK, status(NORMALIZED, d("5"), fresh, TODAY.plusDays(200), 300L, NOW), "stock outlasts its expiry");
        assertEquals(OK, status(NORMALIZED, d("5"), fresh, TODAY.plusDays(200), 100L, NOW));
        assertEquals(OK, status(NORMALIZED, d("5"), fresh, null, null, NOW));
    }

    @Test void healthHorizonFefoReceiptAndMedian() {
        assertEquals(UNKNOWN, health(null)); assertEquals(UNDERSTOCK, health(10L)); assertEquals(ADEQUATE, health(90L)); assertEquals(OVERSTOCK, health(400L));
        record L(String ref, LocalDate exp) {}
        var sorted = fefo(List.of(new L("C", null), new L("B", TODAY.plusDays(30)), new L("A", TODAY.plusDays(90)), new L("A0", TODAY.plusDays(30))), L::ref, L::exp);
        assertEquals(List.of("A0", "B", "A", "C"), sorted.stream().map(L::ref).toList());
        assertEquals(RECONCILED, receipt(d("10"), d("10.000"))); assertEquals(DISCREPANCY, receipt(d("10"), d("9")));
        assertEquals(REQUESTED, redistributionState(null, null)); assertEquals(ACCEPTED, redistributionState(ACCEPTED, null)); assertEquals(DISCREPANCY, redistributionState(ACCEPTED, DISCREPANCY));
        assertNull(median(List.of())); assertEquals(5L, median(List.of(9L, 1L, 5L))); assertEquals(4L, median(List.of(2L, 6L)));
    }
}

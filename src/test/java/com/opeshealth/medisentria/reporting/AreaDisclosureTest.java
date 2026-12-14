package com.opeshealth.medisentria.reporting;

import static org.junit.jupiter.api.Assertions.*;

import java.util.*;
import org.junit.jupiter.api.Test;

class AreaDisclosureTest {
    private static List<Long> rows(Long... v) { return Arrays.asList(v); }

    @Test void smallCountsAreSuppressedAndZeroIsNotMissing() {
        var r = AreaDisclosure.apply(9L, rows(0L, 3L, 6L), 5);
        assertEquals("OK", r.rows().get(0).status()); assertEquals(0L, r.rows().get(0).value());
        assertEquals("SUPPRESSED", r.rows().get(1).status()); assertNull(r.rows().get(1).value());
    }

    @Test void missingIsNoDataNeverZero() {
        var r = AreaDisclosure.apply(null, rows(null, null), 5);
        assertEquals("NO_DATA", r.total().status()); assertNull(r.total().value());
        r.rows().forEach(c -> { assertEquals("NO_DATA", c.status()); assertNull(c.value()); });
    }

    @Test void aSuppressedRowWithholdsTheTotalSoItCannotBeDifferenced() {
        var r = AreaDisclosure.apply(18L, rows(3L, 7L, 8L), 5);
        assertEquals("SUPPRESSED", r.rows().get(0).status());
        assertEquals("OK", r.rows().get(1).status()); assertEquals("OK", r.rows().get(2).status());
        assertEquals("LINKED", r.total().status()); assertNull(r.total().value());
    }

    @Test void twoSuppressedRowsAlsoWithholdTheTotal() {
        var r = AreaDisclosure.apply(10L, rows(1L, 1L, 8L), 5);
        assertEquals("SUPPRESSED", r.rows().get(0).status()); assertEquals("SUPPRESSED", r.rows().get(1).status());
        assertEquals("LINKED", r.total().status());
    }

    @Test void aSmallTotalIsSuppressedItself() {
        var r = AreaDisclosure.apply(4L, rows(4L, 0L), 5);
        assertEquals("SUPPRESSED", r.total().status());
    }

    @Test void totalsOfLargeOrZeroRowsAreShown() {
        var r = AreaDisclosure.apply(12L, rows(0L, 5L, 7L), 5);
        assertEquals("OK", r.total().status()); assertEquals(12L, r.total().value());
    }

    @Test void noDataRowsAreNotCountedAsSuppressed() {
        var r = AreaDisclosure.apply(12L, rows(null, 12L), 5);
        assertEquals("NO_DATA", r.rows().get(0).status()); assertEquals("OK", r.rows().get(1).status()); assertEquals("OK", r.total().status());
    }
}

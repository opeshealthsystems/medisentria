package com.opeshealth.medisentria.programmes;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

/** Pure disclosure rules of the malaria dashboard, reusing the NCD cell, complementary and total-protection rules. Synthetic figures only. */
class MalariaDashboardRulesTest {
    private static NcdService.Cell cell(MalariaService.Dashboard d, String name) { return d.cells().stream().filter(x -> x.indicator().equals(name)).findFirst().orElseThrow(); }
    private static MalariaService.Report report(long confirmed, long tested, long positive, long prevented) {
        return new MalariaService.Report(confirmed, 0, tested, positive, 0, 0, 0, prevented, null, 0);
    }

    @Test void primarySmallCountsAreWithheldAndZeroIsShown() {
        var d = MalariaService.publish(report(3, 0, 0, 0));
        assertTrue(cell(d, "CONFIRMED_CASES").suppressed()); assertNull(cell(d, "CONFIRMED_CASES").value());
        assertEquals(0L, cell(d, "TESTED").value());
        assertNull(d.interventionCoveragePercent());
    }

    @Test void aPartWhoseRemainderIsSmallIsWithheld() {
        var d = MalariaService.publish(report(20, 18, 18, 20));
        assertEquals(20L, cell(d, "CONFIRMED_CASES").value());
        assertTrue(cell(d, "TESTED").suppressed(), "20 - 18 = 2 untested would be revealed");
        assertTrue(cell(d, "TESTED_POSITIVE").suppressed(), "20 - 18 = 2 not positive would be revealed");
        assertEquals("100.0", d.interventionCoveragePercent());
    }

    @Test void positiveIsProtectedAgainstTestedToo() {
        var d = MalariaService.publish(report(40, 20, 17, 0));
        assertEquals(20L, cell(d, "TESTED").value());
        assertTrue(cell(d, "TESTED_POSITIVE").suppressed(), "20 tested - 17 positive = 3 negative would be revealed");
    }

    @Test void aTotalSplitIntoOnlySmallPartsIsWithheld() {
        var d = MalariaService.publish(report(7, 3, 0, 7));
        assertTrue(cell(d, "TESTED").suppressed()); assertTrue(cell(d, "CONFIRMED_CASES").suppressed());
        assertNull(d.interventionCoveragePercent(), "no percentage over a withheld total");
    }

    @Test void largeFiguresArePublishedUnchanged() {
        var d = MalariaService.publish(report(50, 30, 10, 25));
        assertEquals(50L, cell(d, "CONFIRMED_CASES").value()); assertEquals(30L, cell(d, "TESTED").value()); assertEquals(10L, cell(d, "TESTED_POSITIVE").value());
        assertEquals("50.0", d.interventionCoveragePercent());
        assertTrue(d.cells().stream().noneMatch(NcdService.Cell::suppressed));
    }

    @Test void theOutcomePartitionIsProtectedJointly() {
        var d = MalariaService.publish(new MalariaService.Report(20, 0, 20, 20, 20, 10, 9, 20, null, 0));
        assertEquals(20L, cell(d, "CONFIRMED_CASES").value()); assertEquals(10L, cell(d, "DEATHS").value());
        assertTrue(cell(d, "WITHOUT_OUTCOME").suppressed(), "20 - 10 - 9 = 1 other outcome would be revealed");
    }

}

package com.opeshealth.medisentria.logistics;

import static com.opeshealth.medisentria.logistics.ColdChainRules.*;
import static org.junit.jupiter.api.Assertions.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

/** Pure rules; the limits below are synthetic fixtures and no limit is built in. */
class ColdChainRulesTest {
    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static final Instant T0 = Instant.parse("2026-12-01T10:00:00Z");
    private static final Limits TWO_SIDED = new Limits(d("2"), d("8"), 30), BELOW_ONLY = new Limits(null, d("-15"), 0);

    @Test void limitsMustHaveABoundBeAnOrderedRangeAndAToleranceInRange() {
        assertFalse(validLimits(null, null, 0)); assertFalse(validLimits(d("8"), d("2"), 0)); assertFalse(validLimits(d("5"), d("5"), 0));
        assertFalse(validLimits(d("2"), d("8"), -1)); assertFalse(validLimits(d("2"), d("8"), 10081)); assertFalse(validLimits(d("-101"), d("8"), 0));
        assertTrue(validLimits(d("2"), d("8"), 0)); assertTrue(validLimits(null, d("-15"), 60)); assertTrue(validLimits(d("2"), null, 60));
    }
    @Test void sensorStateIsUnknownWhenNotRegisteredAndUncalibratedOutsideACalibrationWindow() {
        LocalDate day = LocalDate.of(2026, 12, 1);
        assertEquals(SensorState.UNKNOWN, sensorState(false, day, day.minusDays(1), day.plusDays(1)));
        assertEquals(SensorState.UNCALIBRATED, sensorState(true, day, null, null));
        assertEquals(SensorState.UNCALIBRATED, sensorState(true, day, day.plusDays(1), day.plusDays(9)));
        assertEquals(SensorState.UNCALIBRATED, sensorState(true, day, day.minusDays(9), day.minusDays(1)), "an expired calibration is not a calibration");
        assertEquals(SensorState.CALIBRATED, sensorState(true, day, day, day));
    }
    @Test void anUnknownOrUncalibratedSensorAlertsAndNeverConcludesAnExcursionEvenFarOutsideTheLimits() {
        assertEquals(UNKNOWN_SENSOR, assess(SensorState.UNKNOWN, TWO_SIDED, d("40"), T0, T0.minusSeconds(86400)));
        assertEquals(UNCALIBRATED_SENSOR, assess(SensorState.UNCALIBRATED, TWO_SIDED, d("40"), T0, T0.minusSeconds(86400)));
        assertEquals(UNKNOWN_SENSOR, assess(SensorState.UNKNOWN, null, d("5"), T0, null), "an alert is raised even where no policy exists");
        assertTrue(isAlert(UNKNOWN_SENSOR) && isAlert(UNCALIBRATED_SENSOR) && !isAlert(EXCURSION) && !isAlert(NO_POLICY));
    }
    @Test void withoutAnApprovedPolicyNothingIsConcludedWhateverTheTemperature() {
        for (String r : new String[] { "-50", "5", "99" }) assertEquals(NO_POLICY, assess(SensorState.CALIBRATED, null, d(r), T0, null));
    }
    @Test void thereIsNoUniversalRangeTheSameReadingDependsOnTheProductPolicy() {
        assertEquals(WITHIN, assess(SensorState.CALIBRATED, TWO_SIDED, d("5"), T0, null));
        assertEquals(WITHIN, assess(SensorState.CALIBRATED, BELOW_ONLY, d("-20"), T0, null));
        assertEquals(EXCURSION, assess(SensorState.CALIBRATED, BELOW_ONLY, d("5"), T0, null), "5 C is fine for one product and an excursion for another");
        assertEquals(WITHIN, assess(SensorState.CALIBRATED, TWO_SIDED, d("2"), T0, null), "bounds are inclusive"); assertEquals(WITHIN, assess(SensorState.CALIBRATED, TWO_SIDED, d("8"), T0, null));
    }
    @Test void outsideLimitsIsAnExcursionOnlyOnceTheToleranceHasPassed() {
        assertEquals(TOLERATED, assess(SensorState.CALIBRATED, TWO_SIDED, d("9"), T0, null));
        assertEquals(TOLERATED, assess(SensorState.CALIBRATED, TWO_SIDED, d("1"), T0.plusSeconds(29 * 60), T0));
        assertEquals(EXCURSION, assess(SensorState.CALIBRATED, TWO_SIDED, d("9"), T0.plusSeconds(30 * 60), T0));
        assertEquals(EXCURSION, assess(SensorState.CALIBRATED, BELOW_ONLY, d("-14.9"), T0, null), "a zero tolerance concludes at once");
        assertTrue(continuesOutsideRun(TOLERATED) && continuesOutsideRun(EXCURSION) && !continuesOutsideRun(WITHIN) && !continuesOutsideRun(UNCALIBRATED_SENSOR));
    }
    @Test void stateIsDerivedFromWhatPeopleDidAndNothingIsAutomatic() {
        assertEquals(DETECTED, state(null, null, false)); assertEquals(QUARANTINE_REQUESTED, state("REQUESTED", null, false)); assertEquals(QUARANTINED, state("CONFIRMED", null, false));
        assertEquals(QUARANTINE_DECLINED, state("DECLINED", null, false)); assertEquals(RETEST_PENDING, state("CONFIRMED", "RETEST", false));
        assertEquals(RELEASED, state("CONFIRMED", "RELEASE", false)); assertEquals(DISCARDED, state("CONFIRMED", "DISCARD", false)); assertEquals(RECONCILED, state("CONFIRMED", "RELEASE", true));
        assertTrue(openQuarantine(QUARANTINE_REQUESTED) && openQuarantine(QUARANTINED) && openQuarantine(RETEST_PENDING) && !openQuarantine(DETECTED) && !openQuarantine(RELEASED));
        assertTrue(awaitingDisposition(QUARANTINED) && awaitingDisposition(RETEST_PENDING) && !awaitingDisposition(QUARANTINE_REQUESTED) && !awaitingDisposition(DETECTED));
        assertTrue(finalDisposition(RELEASED) && finalDisposition(DISCARDED) && !finalDisposition(RETEST_PENDING));
    }
    @Test void aSensorThatNeverReportedIsNoDataNotFine() {
        Instant now = T0.plusSeconds(7200);
        assertEquals("NO_DATA", freshness(null, now)); assertEquals("FRESH", freshness(now.minusSeconds(3600), now)); assertEquals("SILENT", freshness(now.minusSeconds(3601), now));
    }
    @Test void timeToDispositionIsMissingNotZeroUntilThereIsADisposition() {
        assertNull(minutesToDisposition(T0, null)); assertEquals(90L, minutesToDisposition(T0, T0.plusSeconds(5400))); assertEquals(0L, minutesToDisposition(T0, T0.plusSeconds(10)));
    }
}

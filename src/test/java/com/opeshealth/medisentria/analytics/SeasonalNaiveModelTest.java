package com.opeshealth.medisentria.analytics;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.analytics.ForecastModel.NoForecast;
import com.opeshealth.medisentria.analytics.ForecastModel.Prediction;
import com.opeshealth.medisentria.analytics.ForecastModel.Series;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Pure tests of the baseline model and the forecast rules. Synthetic numbers only. */
class SeasonalNaiveModelTest {
    private final SeasonalNaiveModel model = new SeasonalNaiveModel();

    private static List<Double> ramp(int n) { List<Double> v = new ArrayList<>(); for (int i = 0; i < n; i++) v.add((double) i); return v; }

    @Test void identityAndLimits() {
        assertEquals("seasonal-naive", model.id()); assertEquals("1.0.0", model.version());
        assertFalse(model.requiredInputs().isEmpty());
        assertEquals(12, model.minimumHistory(4)); assertEquals(9, model.minimumHistory(1)); assertEquals(104, model.minimumHistory(52));
        assertEquals(4, model.maxHorizon(1)); assertEquals(12, model.maxHorizon(12));
    }

    @Test void repeatsTheLastSeasonWithAnEmpiricalInterval() {
        Prediction p = model.predict(new Series("WEEK", 4, ramp(12)), 4);
        assertEquals(List.of(8.0, 9.0, 10.0, 11.0), p.point()); // value one season earlier
        assertEquals(0.80, p.level());
        // Every seasonal difference is 4, so the interval sits 4 above the point and never below it.
        assertEquals(List.of(8.0, 9.0, 10.0, 11.0), p.lower());
        assertEquals(List.of(12.0, 13.0, 14.0, 15.0), p.upper());
    }

    @Test void intervalWidensWithSeasonsAhead() {
        Prediction p = model.predict(new Series("WEEK", 1, ramp(12)), 4);
        assertEquals(List.of(11.0, 11.0, 11.0, 11.0), p.point());
        assertEquals(12.0, p.upper().get(0), 1e-9);
        assertEquals(11.0 + Math.sqrt(2), p.upper().get(1), 1e-9);
        assertEquals(11.0 + 2.0, p.upper().get(3), 1e-9);
    }

    @Test void emptyIntervalOnAPerfectlyRepeatingSeriesAndLowerBoundNeverBelowZeroForCounts() {
        List<Double> v = new ArrayList<>();
        for (int i = 0; i < 16; i++) v.add(new double[] {10, 20, 30, 40}[i % 4]);
        Prediction p = model.predict(new Series("MONTH", 4, v), 4);
        assertEquals(p.point(), p.lower()); assertEquals(p.point(), p.upper());
        List<Double> noisy = new ArrayList<>(Arrays.asList(0.0, 9.0, 0.0, 9.0, 0.0, 9.0, 0.0, 9.0, 0.0, 9.0, 0.0, 9.0));
        noisy.set(5, 0.0); noisy.set(8, 7.0);
        Prediction q = model.predict(new Series("WEEK", 2, noisy), 2);
        q.lower().forEach(x -> assertTrue(x >= 0)); // a count series never gets a negative bound
        for (int i = 0; i < 2; i++) { assertTrue(q.lower().get(i) <= q.point().get(i)); assertTrue(q.point().get(i) <= q.upper().get(i)); }
    }

    @Test void missingValuesTooShortAndTooLongNeverProduceAForecast() {
        List<Double> gap = ramp(20); gap.set(7, null);
        assertEquals("SERIES_INCOMPLETE", assertThrows(NoForecast.class, () -> model.predict(new Series("WEEK", 4, gap), 2)).reason());
        List<Double> nan = ramp(20); nan.set(3, Double.NaN);
        assertEquals("SERIES_INCOMPLETE", assertThrows(NoForecast.class, () -> model.predict(new Series("WEEK", 4, nan), 2)).reason());
        assertEquals("HISTORY_TOO_SHORT", assertThrows(NoForecast.class, () -> model.predict(new Series("WEEK", 4, ramp(11)), 2)).reason());
        assertEquals("HISTORY_TOO_SHORT", assertThrows(NoForecast.class, () -> model.predict(new Series("WEEK", 4, List.of()), 2)).reason());
        assertEquals("HORIZON_TOO_LONG", assertThrows(NoForecast.class, () -> model.predict(new Series("WEEK", 4, ramp(20)), 5)).reason());
        assertEquals("SERIES_INVALID", assertThrows(NoForecast.class, () -> model.predict(new Series("WEEK", 0, ramp(20)), 2)).reason());
        assertEquals("SERIES_INVALID", assertThrows(NoForecast.class, () -> model.predict(new Series("WEEK", 4, ramp(20)), 0)).reason());
        assertEquals("SERIES_INVALID", assertThrows(NoForecast.class, () -> model.predict(new Series("WEEK", 61, ramp(200)), 2)).reason());
    }

    @Test void isDeterministicAndDoesNotChangeItsInput() {
        List<Double> v = ramp(24);
        Prediction a = model.predict(new Series("WEEK", 4, v), 3), b = model.predict(new Series("WEEK", 4, v), 3);
        assertEquals(a, b); assertEquals(ramp(24), v);
    }

    @Test void quantileInterpolates() {
        double[] s = {0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10};
        assertEquals(1.0, SeasonalNaiveModel.quantile(s, 0.1), 1e-9); assertEquals(9.0, SeasonalNaiveModel.quantile(s, 0.9), 1e-9); assertEquals(0.5, SeasonalNaiveModel.quantile(new double[] {0, 1}, 0.5), 1e-9);
    }

    @Test void codecKeepsMissingAsMissing() {
        List<Double> v = Arrays.asList(1.5, null, 3.0);
        assertEquals("1.5,,3.0", ForecastRules.encode(v));
        assertEquals(v, ForecastRules.decode("1.5,,3.0"));
        assertEquals(1, ForecastRules.missing(v)); assertEquals(66.7, ForecastRules.completenessPercent(v));
        assertNull(ForecastRules.completenessPercent(List.of()));
        assertEquals(Arrays.asList(null, 2.0), ForecastRules.decode(",2.0"));
    }

    @Test void accuracyAgainstWhatHappened() {
        List<Double> point = List.of(10.0, 20.0, 30.0), lower = List.of(8.0, 15.0, 25.0), upper = List.of(12.0, 25.0, 35.0), actual = List.of(11.0, 30.0, 28.0);
        assertEquals((1 + 10 + 2) / 3.0, ForecastRules.meanAbsoluteError(point, actual), 1e-9);
        assertEquals(200.0 / 3, ForecastRules.intervalCoverage(lower, upper, actual), 1e-9);
        assertTrue(ForecastRules.exceedsTolerance(4.34, 4.0)); assertFalse(ForecastRules.exceedsTolerance(4.0, 4.0));
        assertThrows(IllegalArgumentException.class, () -> ForecastRules.meanAbsoluteError(point, List.of(1.0)));
        assertThrows(IllegalArgumentException.class, () -> ForecastRules.intervalCoverage(lower, upper, List.of()));
        assertEquals(64, ForecastRules.sha256("a", "b").length()); assertNotEquals(ForecastRules.sha256("a", "b"), ForecastRules.sha256("ab"));
    }
}

package com.opeshealth.medisentria.analytics;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.analytics.ForecastModel.NoForecast;
import com.opeshealth.medisentria.analytics.ForecastModel.Prediction;
import com.opeshealth.medisentria.analytics.ForecastModel.Series;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Pure tests of the seasonal-mean model (MS-30 second model). Synthetic numbers only. */
class SeasonalMeanModelTest {
    private final SeasonalMeanModel model = new SeasonalMeanModel();

    @Test void identityAndLimits() {
        assertEquals("seasonal-mean", model.id()); assertEquals("1.0.0", model.version());
        assertFalse(model.requiredInputs().isEmpty());
        assertEquals(20, model.minimumHistory(4)); assertEquals(164, model.minimumHistory(52));
        assertEquals(4, model.maxHorizon(1)); assertEquals(12, model.maxHorizon(12));
    }

    @Test void averagesTheSamePeriodOverThreeSeasonsAndDampsASpike() {
        // Season of 4: a flat pattern 10,20,30,40 repeated, except one spike in the last season's first period.
        List<Double> v = new ArrayList<>();
        for (int s = 0; s < 5; s++) { v.add(10.0); v.add(20.0); v.add(30.0); v.add(40.0); }
        v.set(16, 70.0);
        Prediction p = model.predict(new Series("WEEK", 4, v), 4);
        assertEquals(30.0, p.point().get(0), 1e-9, "(70 + 10 + 10) / 3: the spike is damped, not repeated");
        assertEquals(List.of(20.0, 30.0, 40.0), p.point().subList(1, 4));
        assertEquals(0.80, p.level());
        for (int i = 0; i < 4; i++) { assertTrue(p.lower().get(i) <= p.point().get(i)); assertTrue(p.upper().get(i) >= p.point().get(i)); assertTrue(p.lower().get(i) >= 0); }
        // The baseline would have repeated the spike.
        assertEquals(70.0, new SeasonalNaiveModel().predict(new Series("WEEK", 4, v), 1).point().getFirst());
    }

    @Test void refusesInsteadOfInventing() {
        List<Double> shortSeries = new ArrayList<>(); for (int i = 0; i < 19; i++) shortSeries.add(1.0);
        assertEquals("HISTORY_TOO_SHORT", assertThrows(NoForecast.class, () -> model.predict(new Series("WEEK", 4, shortSeries), 1)).reason());
        List<Double> gap = new ArrayList<>(); for (int i = 0; i < 20; i++) gap.add(1.0); gap.set(5, null);
        assertEquals("SERIES_INCOMPLETE", assertThrows(NoForecast.class, () -> model.predict(new Series("WEEK", 4, gap), 1)).reason());
        List<Double> ok = new ArrayList<>(); for (int i = 0; i < 20; i++) ok.add(1.0);
        assertEquals("HORIZON_TOO_LONG", assertThrows(NoForecast.class, () -> model.predict(new Series("WEEK", 4, ok), 5)).reason());
        assertEquals("SERIES_INVALID", assertThrows(NoForecast.class, () -> model.predict(new Series("WEEK", 0, ok), 1)).reason());
    }
}

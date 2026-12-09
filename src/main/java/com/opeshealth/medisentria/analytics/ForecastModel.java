package com.opeshealth.medisentria.analytics;

import java.util.List;

/**
 * Stack-neutral port for a forecasting model. An implementation is a pure function of the series it is given: no I/O, no clock, no hidden state, so a run can be reproduced from the stored
 * series. A model never invents data: when the history is incomplete or too short it refuses with {@link NoForecast} (a missing forecast is never a zero forecast).
 * Another stack (for example a Python service) can sit behind this same interface later; see docs/engineering/adr-forecasting-stack.md.
 */
public interface ForecastModel {
    /** A regular series. A null value is a missing observation and is never treated as zero. */
    record Series(String unit, int seasonLength, List<Double> values) {}

    /** Point estimates with a prediction interval for each future period (same length as the horizon). level is the nominal coverage, for example 0.80. */
    record Prediction(double level, List<Double> point, List<Double> lower, List<Double> upper) {}

    /** Raised instead of a forecast. reason is one of SERIES_INCOMPLETE, HISTORY_TOO_SHORT, HORIZON_TOO_LONG, SERIES_INVALID. */
    class NoForecast extends RuntimeException {
        private final String reason;
        public NoForecast(String reason) { super(reason); this.reason = reason; }
        public String reason() { return reason; }
    }

    String id();
    String version();
    /** Plain names of what the model needs, shown to the person who proposes it. */
    List<String> requiredInputs();
    /** Fewest observations the model accepts for this season length. */
    int minimumHistory(int seasonLength);
    /** Longest horizon (periods ahead) the model will predict for this season length; beyond it the answer is no forecast, never a stretched one. */
    int maxHorizon(int seasonLength);
    Prediction predict(Series series, int horizon);
}

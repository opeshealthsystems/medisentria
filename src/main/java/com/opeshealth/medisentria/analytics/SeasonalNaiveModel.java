package com.opeshealth.medisentria.analytics;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Transparent baseline. Point estimate for a future period is the value observed one season earlier (season length 1 gives the plain last-value forecast). The prediction interval is
 * empirical: the 10th and 90th percentiles (80 percent level) of the in-sample seasonal differences y[t] - y[t-m], widened by the square root of the number of seasons ahead. The differences
 * mix two noisy observations, so the interval is deliberately a little wide rather than narrow. There is no trend, no learning of any kind, and no use of anything outside the series.
 * Known limit: it repeats the past, so it cannot anticipate a change in behaviour, an intervention or a new outbreak.
 */
@Component
public class SeasonalNaiveModel implements ForecastModel {
    public static final String ID = "seasonal-naive";
    public static final String VERSION = "1.0.0";
    public static final double LEVEL = 0.80;
    /** Fewest seasonal differences needed to take empirical percentiles. */
    public static final int MIN_DIFFERENCES = 8;
    public static final int MAX_SEASON = 60;

    @Override public String id() { return ID; }
    @Override public String version() { return VERSION; }
    @Override public List<String> requiredInputs() { return List.of("complete regular series with no missing period", "season length in periods", "at least two seasons and eight seasonal differences of history"); }
    @Override public int minimumHistory(int m) { return Math.max(2 * m, m + MIN_DIFFERENCES); }
    @Override public int maxHorizon(int m) { return Math.max(m, 4); }

    @Override
    public Prediction predict(Series series, int horizon) {
        if (series == null || series.values() == null || series.seasonLength() < 1 || series.seasonLength() > MAX_SEASON || horizon < 1) throw new NoForecast("SERIES_INVALID");
        int m = series.seasonLength();
        List<Double> v = series.values();
        for (Double x : v) if (x == null || x.isNaN() || x.isInfinite()) throw new NoForecast("SERIES_INCOMPLETE");
        if (v.size() < minimumHistory(m)) throw new NoForecast("HISTORY_TOO_SHORT");
        if (horizon > maxHorizon(m)) throw new NoForecast("HORIZON_TOO_LONG");
        int n = v.size();
        double[] diffs = new double[n - m];
        for (int t = m; t < n; t++) diffs[t - m] = v.get(t) - v.get(t - m);
        Arrays.sort(diffs);
        double alpha = (1 - LEVEL) / 2;
        double qLow = quantile(diffs, alpha), qHigh = quantile(diffs, 1 - alpha);
        boolean nonNegative = v.stream().allMatch(x -> x >= 0);
        List<Double> point = new ArrayList<>(), lower = new ArrayList<>(), upper = new ArrayList<>();
        for (int h = 1; h <= horizon; h++) {
            double p = v.get(n - m + ((h - 1) % m));
            double spread = Math.sqrt(Math.ceil(h / (double) m));
            double lo = Math.min(p, p + qLow * spread), hi = Math.max(p, p + qHigh * spread);
            if (nonNegative) lo = Math.max(0, lo);
            point.add(p); lower.add(lo); upper.add(hi);
        }
        return new Prediction(LEVEL, List.copyOf(point), List.copyOf(lower), List.copyOf(upper));
    }

    /** Linear interpolation between order statistics (type 7). sorted must be non-empty. */
    static double quantile(double[] sorted, double q) {
        double pos = q * (sorted.length - 1);
        int lo = (int) Math.floor(pos), hi = (int) Math.ceil(pos);
        return sorted[lo] + (sorted[hi] - sorted[lo]) * (pos - lo);
    }
}

package com.opeshealth.medisentria.analytics;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Second transparent model, for noisy series where repeating one season over-reacts to a single unusual period. The point estimate for a future period is the mean of the same period over the
 * last {@link #SEASONS} seasons. The 80 percent interval is empirical: the 10th and 90th percentiles of the in-sample errors y[t] - mean(y[t-m], ..., y[t-Km]), widened by the square root of
 * the number of seasons ahead. No trend, no learning, nothing outside the series. Known limits: it lags a sustained rise or fall by up to K seasons and, like the baseline, cannot anticipate a
 * change in behaviour, an intervention or a new outbreak. It needs K seasons of history plus enough errors to take percentiles.
 */
@Component
public class SeasonalMeanModel implements ForecastModel {
    public static final String ID = "seasonal-mean";
    public static final String VERSION = "1.0.0";
    public static final double LEVEL = 0.80;
    public static final int SEASONS = 3;
    public static final int MIN_ERRORS = 8;

    @Override public String id() { return ID; }
    @Override public String version() { return VERSION; }
    @Override public List<String> requiredInputs() { return List.of("complete regular series with no missing period", "season length in periods", "three seasons and eight in-sample errors of history"); }
    @Override public int minimumHistory(int m) { return SEASONS * m + MIN_ERRORS; }
    @Override public int maxHorizon(int m) { return Math.max(m, 4); }

    private static double seasonalMean(List<Double> v, int t, int m) {
        double s = 0;
        for (int k = 1; k <= SEASONS; k++) s += v.get(t - k * m);
        return s / SEASONS;
    }

    @Override
    public Prediction predict(Series series, int horizon) {
        if (series == null || series.values() == null || series.seasonLength() < 1 || series.seasonLength() > SeasonalNaiveModel.MAX_SEASON || horizon < 1) throw new NoForecast("SERIES_INVALID");
        int m = series.seasonLength();
        List<Double> v = series.values();
        for (Double x : v) if (x == null || x.isNaN() || x.isInfinite()) throw new NoForecast("SERIES_INCOMPLETE");
        if (v.size() < minimumHistory(m)) throw new NoForecast("HISTORY_TOO_SHORT");
        if (horizon > maxHorizon(m)) throw new NoForecast("HORIZON_TOO_LONG");
        int n = v.size();
        double[] errors = new double[n - SEASONS * m];
        for (int t = SEASONS * m; t < n; t++) errors[t - SEASONS * m] = v.get(t) - seasonalMean(v, t, m);
        Arrays.sort(errors);
        double alpha = (1 - LEVEL) / 2;
        double qLow = SeasonalNaiveModel.quantile(errors, alpha), qHigh = SeasonalNaiveModel.quantile(errors, 1 - alpha);
        boolean nonNegative = v.stream().allMatch(x -> x >= 0);
        List<Double> point = new ArrayList<>(), lower = new ArrayList<>(), upper = new ArrayList<>();
        for (int h = 1; h <= horizon; h++) {
            // The target period n-1+h has the same position in the season as n-1+h-m*ceil(h/m); average the last SEASONS observations at that position.
            int t = n - 1 + h;
            double s = 0;
            int base = t - m * (int) Math.ceil(h / (double) m);
            for (int k = 0; k < SEASONS; k++) s += v.get(base - k * m);
            double p = s / SEASONS;
            double spread = Math.sqrt(Math.ceil(h / (double) m));
            double lo = Math.min(p, p + qLow * spread), hi = Math.max(p, p + qHigh * spread);
            if (nonNegative) lo = Math.max(0, lo);
            point.add(p); lower.add(lo); upper.add(hi);
        }
        return new Prediction(LEVEL, List.copyOf(point), List.copyOf(lower), List.copyOf(upper));
    }
}

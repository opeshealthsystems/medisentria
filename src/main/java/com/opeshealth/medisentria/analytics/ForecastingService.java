package com.opeshealth.medisentria.analytics;

import com.opeshealth.medisentria.analytics.ForecastModel.NoForecast;
import com.opeshealth.medisentria.analytics.ForecastModel.Prediction;
import com.opeshealth.medisentria.analytics.ForecastModel.Series;
import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import com.opeshealth.medisentria.reporting.Indicators;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * MS-30 epidemiological forecasting. Invariants: only approved models produce visible forecasts (a model is proposed with purpose, inputs, assumptions, known limits and validation metrics on a
 * held-out window recorded by a person, and decided once by a different person with step-up; a suspended model shows no forecast values at all); a run stores the model version, the input
 * series (reproducible, hashed) with the source watermark taken from Indicators and its completeness, the horizon, the prediction intervals and a fixed disclaimer; a missing, incomplete
 * or too short history, or a horizon the model does not support, is no forecast (refused and audited, never zero and never stretched); monitoring compares a past run with what happened and a
 * model whose error is above its approved tolerance is flagged and can be suspended. A forecast is a labelled scenario: it is never a confirmed outbreak and never clinical or public-health guidance.
 * Gap: the series is supplied by the analyst from a reproducible extract; the platform does not yet build period series from the source modules, so the watermark shows how fresh the source was when the
 * series was registered, not that the values match it.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class ForecastingService {
    static final Set<String> PURPOSE = Set.of("forecasting");
    public static final Gate.Requirement PROPOSE = Gate.Requirement.of(Set.of("forecasting_analyst"), PURPOSE, false);
    public static final Gate.Requirement DECIDE = Gate.Requirement.of(Set.of("report_reviewer", "government_reviewer"), PURPOSE, true);
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("forecasting_analyst", "epidemiologist", "report_reviewer", "government_reviewer"), PURPOSE, false);
    public static final String DISCLAIMER_CODE = "NOT_GUIDANCE";
    public static final String DISCLAIMER_TEXT = "Scenario produced by an approved statistical model from past data. It is not a confirmed outbreak and not clinical or public-health guidance.";
    public static final int MAX_POINTS = 1000;

    public record SeriesCommand(UUID seriesId, String indicatorKey, String unit, int seasonLength, LocalDate firstPeriod, String description, List<Double> values) {}
    public record SeriesView(UUID seriesId, String indicatorKey, String source, String unit, int seasonLength, LocalDate firstPeriod, String description, List<Double> values, int pointCount, int missingCount,
                             double completenessPercent, Instant sourceWatermark, String contentHash, String createdBy, Instant createdAt) {}
    public record ModelCommand(UUID modelId, String modelKey, String indicatorKey, int seasonLength, int maxHorizon, String purpose, String inputs, String assumptions, String knownLimits,
                               LocalDate holdoutStart, LocalDate holdoutEnd, BigDecimal validationMae, BigDecimal validationCoverage, String validationNote, BigDecimal toleranceMae) {}
    public record MonitorCommand(UUID monitoringId, UUID runId, List<Double> actuals) {}
    public record RunCommand(UUID runId, UUID modelId, UUID seriesId, int horizon) {}
    public record MonitoringView(UUID monitoringId, UUID runId, List<Double> actuals, double mae, double intervalCoverage, double toleranceMae, boolean exceedsTolerance, String recordedBy, Instant recordedAt) {}
    public record ModelView(UUID modelId, String modelKey, String modelVersion, String indicatorKey, int seasonLength, int maxHorizon, String purpose, String inputs, String assumptions, String knownLimits,
                            LocalDate holdoutStart, LocalDate holdoutEnd, double validationMae, double validationCoverage, String validationNote, double toleranceMae, String state, boolean flagged,
                            String contentHash, String proposedBy, Instant proposedAt, String decidedBy, String suspensionReason, long runCount, List<MonitoringView> monitoring) {}
    public record RunView(UUID runId, UUID modelId, String modelKey, String modelVersion, String modelState, UUID seriesId, String indicatorKey, String unit, int horizon, double levelPercent, boolean visible,
                          String withheldReason, List<LocalDate> periods, List<Double> point, List<Double> lower, List<Double> upper, int inputPoints, double completenessPercent, Instant sourceWatermark,
                          String seriesHash, String disclaimerCode, String disclaimer, String createdBy, Instant createdAt, MonitoringView monitoring) {}
    public record RecordView(String kind, ModelView model, RunView run) {}
    public record ModelAccuracy(UUID modelId, String modelKey, String modelVersion, String state, boolean flagged, double toleranceMae, long runs, long monitoredRuns, Double meanAbsoluteError, Double meanIntervalCoverage, String knownLimits) {}
    public record Report(long models, Map<String, Long> modelsByState, long flaggedModels, long runs, long visibleRuns, long monitoredRuns, long unmonitoredRuns, List<ModelAccuracy> accuracy,
                         Map<String, Instant> sourceWatermarks, String disclaimerCode, String disclaimer) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    private final Indicators indicators;
    private final Map<String, ForecastModel> implementations = new LinkedHashMap<>();
    public ForecastingService(JdbcTemplate db, Gate gate, AuditService audit, Indicators indicators, List<ForecastModel> models) {
        this.db = db; this.gate = gate; this.audit = audit; this.indicators = indicators;
        for (ForecastModel m : models) implementations.put(m.id(), m);
    }

    public Set<String> modelKeys() { return implementations.keySet(); }

    private static String bd(BigDecimal x, int scale) { return x.setScale(scale, RoundingMode.HALF_UP).toPlainString(); }
    private static BigDecimal dec(double x, int scale) { return BigDecimal.valueOf(x).setScale(scale, RoundingMode.HALF_UP); }
    private static String sourceOf(String key) { return key.substring(0, key.indexOf('_')); }
    private static LocalDate advance(LocalDate start, String unit, long n) { return unit.equals("WEEK") ? start.plusWeeks(n) : start.plusMonths(n); }

    // ---- series -------------------------------------------------------------------------------------------------------------------------------------------------------------------------

    private static SeriesView seriesRow(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
        var wm = rs.getTimestamp(13);
        return new SeriesView(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getInt(5), rs.getObject(6, LocalDate.class), rs.getString(7), ForecastRules.decode(rs.getString(8)), rs.getInt(9), rs.getInt(10),
            rs.getBigDecimal(11).doubleValue(), wm == null ? null : wm.toInstant(), rs.getString(12), rs.getString(14), rs.getTimestamp(15).toInstant());
    }
    private static final String SERIES = "select series_id,indicator_key,source,unit,season_length,first_period,description,value_text,point_count,missing_count,completeness_percent,content_hash,source_watermark,created_by,created_at from fc_series ";
    private SeriesView series(UUID t, UUID id) {
        var rows = db.query(SERIES + "where tenant_id=? and series_id=?", ForecastingService::seriesRow, t, id);
        if (rows.isEmpty()) throw new FoundationExceptions.Missing();
        return rows.getFirst();
    }

    /** Registers a reproducible historical series. The source watermark is read from Indicators now; a missing value stays missing. Replay with the same identifier and content returns the stored series. */
    @Transactional
    public SeriesView registerSeries(Principal p, SeriesCommand c) {
        gate.require(p, "FORECAST_SERIES_REGISTER", PROPOSE);
        Check.required(c.seriesId(), "seriesId"); Check.required(c.firstPeriod(), "firstPeriod");
        Check.in(c.indicatorKey(), new HashSet<>(Indicators.KEYS), "indicatorKey"); Check.in(c.unit(), Set.of("WEEK", "MONTH"), "unit");
        Check.text(c.description(), 300, "description");
        if (c.seasonLength() < 1 || c.seasonLength() > SeasonalNaiveModel.MAX_SEASON) throw new IllegalArgumentException("Invalid seasonLength");
        if (c.values() == null || c.values().isEmpty() || c.values().size() > MAX_POINTS || !ForecastRules.finite(c.values())) throw new IllegalArgumentException("Invalid values");
        UUID t = p.scope().tenantId();
        String hash = ForecastRules.sha256(c.indicatorKey(), c.unit(), String.valueOf(c.seasonLength()), c.firstPeriod().toString(), c.description().trim(), ForecastRules.encode(c.values()));
        var prior = db.query("select content_hash from fc_series where tenant_id=? and series_id=?", (rs, n) -> rs.getString(1), t, c.seriesId());
        if (!prior.isEmpty()) { if (prior.getFirst().equals(hash)) return series(t, c.seriesId()); throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        String source = sourceOf(c.indicatorKey());
        Instant watermark = indicators.watermarks(p).get(source);
        long missing = ForecastRules.missing(c.values());
        db.update("insert into fc_series(tenant_id,series_id,indicator_key,source,unit,season_length,first_period,description,value_text,point_count,missing_count,completeness_percent,source_watermark,content_hash,created_by) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
            t, c.seriesId(), c.indicatorKey(), source, c.unit(), c.seasonLength(), c.firstPeriod(), c.description().trim(), ForecastRules.encode(c.values()), c.values().size(), (int) missing,
            BigDecimal.valueOf(ForecastRules.completenessPercent(c.values())), watermark == null ? null : java.sql.Timestamp.from(watermark), hash, p.actor());
        audit.record(p, "FORECAST_SERIES_REGISTER", "fc_series", c.seriesId().toString(), "forecasting", source);
        return series(t, c.seriesId());
    }

    /** Every series, read page by page; the web reads listSeriesPage. */
    @Transactional(readOnly = true)
    public List<SeriesView> listSeries(Principal p) { return Keyset.all((c, n) -> listSeriesPage(p, c, n)); }

    @Transactional(readOnly = true)
    public Keyset.Page<SeriesView> listSeriesPage(Principal p, String cursor, Integer limit) {
        gate.require(p, "FORECAST_LIST", READ);
        UUID t = p.scope().tenantId();
        return Keyset.ofIds(db, "fc_series", "series_id", "created_at", "", t, new Object[0], cursor, limit, i -> series(t, i));
    }

    // ---- models -------------------------------------------------------------------------------------------------------------------------------------------------------------------------

    private record ModelHead(UUID id, String key, String version, String indicator, int season, int maxHorizon, String purpose, String inputs, String assumptions, String limits, LocalDate hStart, LocalDate hEnd,
                             double mae, double coverage, String note, double tolerance, String hash, String createdBy, Instant createdAt, String state, boolean flagged, String decidedBy, String suspensionReason, long runs) {}
    private static final String MODEL_STATE = "coalesce((select e.state from fc_model_event e where e.tenant_id=m.tenant_id and e.model_id=m.model_id order by e.seq desc limit 1),'PROPOSED')";
    private static final String MODEL_HEAD = "select m.model_id,m.model_key,m.model_version,m.indicator_key,m.season_length,m.max_horizon,m.purpose,m.inputs,m.assumptions,m.known_limits,m.holdout_start,m.holdout_end,m.validation_mae,m.validation_coverage,"
        + "m.validation_note,m.tolerance_mae,m.content_hash,m.created_by,m.created_at," + MODEL_STATE + ","
        + "coalesce((select mo.exceeds_tolerance from fc_monitoring mo where mo.tenant_id=m.tenant_id and mo.model_id=m.model_id order by mo.recorded_at desc, mo.monitoring_id desc limit 1),false),"
        + "(select e.actor from fc_model_event e where e.tenant_id=m.tenant_id and e.model_id=m.model_id and e.state in ('APPROVED','REJECTED')),"
        + "(select e.reason from fc_model_event e where e.tenant_id=m.tenant_id and e.model_id=m.model_id and e.state='SUSPENDED'),"
        + "(select count(*) from fc_run r where r.tenant_id=m.tenant_id and r.model_id=m.model_id) from fc_model m ";
    private static ModelHead modelRow(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
        return new ModelHead(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getInt(5), rs.getInt(6), rs.getString(7), rs.getString(8), rs.getString(9), rs.getString(10),
            rs.getObject(11, LocalDate.class), rs.getObject(12, LocalDate.class), rs.getBigDecimal(13).doubleValue(), rs.getBigDecimal(14).doubleValue(), rs.getString(15), rs.getBigDecimal(16).doubleValue(), rs.getString(17),
            rs.getString(18), rs.getTimestamp(19).toInstant(), rs.getString(20), rs.getBoolean(21), rs.getString(22), rs.getString(23), rs.getLong(24));
    }
    private ModelHead model(UUID t, UUID id) {
        var rows = db.query(MODEL_HEAD + "where m.tenant_id=? and m.model_id=?", ForecastingService::modelRow, t, id);
        if (rows.isEmpty()) throw new FoundationExceptions.Missing();
        return rows.getFirst();
    }
    private List<MonitoringView> monitoring(UUID t, UUID modelId) {
        return db.query("select monitoring_id,run_id,actual_text,mae,interval_coverage,tolerance_mae,exceeds_tolerance,recorded_by,recorded_at from fc_monitoring where tenant_id=? and model_id=? order by recorded_at desc, monitoring_id",
            ForecastingService::monitoringRow, t, modelId);
    }
    private static MonitoringView monitoringRow(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
        return new MonitoringView(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), ForecastRules.decode(rs.getString(3)), rs.getBigDecimal(4).doubleValue(), rs.getBigDecimal(5).doubleValue(), rs.getBigDecimal(6).doubleValue(),
            rs.getBoolean(7), rs.getString(8), rs.getTimestamp(9).toInstant());
    }
    private ModelView modelView(UUID t, UUID id, boolean withMonitoring) {
        ModelHead h = model(t, id);
        return new ModelView(h.id(), h.key(), h.version(), h.indicator(), h.season(), h.maxHorizon(), h.purpose(), h.inputs(), h.assumptions(), h.limits(), h.hStart(), h.hEnd(), h.mae(), h.coverage(), h.note(), h.tolerance(), h.state(), h.flagged(),
            h.hash(), h.createdBy(), h.createdAt(), h.decidedBy(), h.suspensionReason(), h.runs(), withMonitoring ? monitoring(t, id) : List.of());
    }

    /** Proposes a model: documentation and the validation metrics on a held-out window, recorded by the proposer. Replay with the same identifier and content returns the stored model. */
    @Transactional
    public ModelView proposeModel(Principal p, ModelCommand c) {
        gate.require(p, "FORECAST_MODEL_PROPOSE", PROPOSE);
        Check.required(c.modelId(), "modelId");
        ForecastModel impl = implementations.get(c.modelKey());
        if (impl == null) throw new IllegalArgumentException("Invalid modelKey");
        Check.in(c.indicatorKey(), new HashSet<>(Indicators.KEYS), "indicatorKey");
        Check.text(c.purpose(), 500, "purpose"); Check.text(c.inputs(), 500, "inputs"); Check.text(c.assumptions(), 1000, "assumptions"); Check.text(c.knownLimits(), 1000, "knownLimits"); Check.text(c.validationNote(), 500, "validationNote");
        if (c.seasonLength() < 1 || c.seasonLength() > SeasonalNaiveModel.MAX_SEASON) throw new IllegalArgumentException("Invalid seasonLength");
        if (c.maxHorizon() < 1 || c.maxHorizon() > impl.maxHorizon(c.seasonLength())) throw new IllegalArgumentException("Invalid maxHorizon");
        if (c.holdoutStart() == null || c.holdoutEnd() == null || c.holdoutEnd().isBefore(c.holdoutStart())) throw new IllegalArgumentException("Invalid holdout");
        if (c.validationMae() == null || c.validationMae().signum() < 0 || c.validationMae().compareTo(new BigDecimal("1000000000")) > 0) throw new IllegalArgumentException("Invalid validationMae");
        if (c.validationCoverage() == null || c.validationCoverage().signum() < 0 || c.validationCoverage().compareTo(BigDecimal.valueOf(100)) > 0) throw new IllegalArgumentException("Invalid validationCoverage");
        if (c.toleranceMae() == null || c.toleranceMae().signum() <= 0 || c.toleranceMae().compareTo(new BigDecimal("1000000000")) > 0) throw new IllegalArgumentException("Invalid toleranceMae");
        UUID t = p.scope().tenantId();
        String hash = ForecastRules.sha256(c.modelKey(), impl.version(), c.indicatorKey(), String.valueOf(c.seasonLength()), String.valueOf(c.maxHorizon()), c.purpose().trim(), c.inputs().trim(), c.assumptions().trim(), c.knownLimits().trim(),
            c.holdoutStart().toString(), c.holdoutEnd().toString(), bd(c.validationMae(), 4), bd(c.validationCoverage(), 1), c.validationNote().trim(), bd(c.toleranceMae(), 4));
        var prior = db.query("select content_hash from fc_model where tenant_id=? and model_id=?", (rs, n) -> rs.getString(1), t, c.modelId());
        if (!prior.isEmpty()) { if (prior.getFirst().equals(hash)) return modelView(t, c.modelId(), true); throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        String ref = c.modelId().toString();
        if (c.holdoutEnd().isAfter(LocalDate.now(ZoneOffset.UTC))) throw gate.reject(p, "FORECAST_MODEL_PROPOSE", "fc_model", ref, "forecasting", "HOLDOUT_IN_FUTURE");
        db.update("insert into fc_model(tenant_id,model_id,model_key,model_version,indicator_key,season_length,max_horizon,purpose,inputs,assumptions,known_limits,holdout_start,holdout_end,validation_mae,validation_coverage,validation_note,tolerance_mae,content_hash,created_by) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
            t, c.modelId(), c.modelKey(), impl.version(), c.indicatorKey(), c.seasonLength(), c.maxHorizon(), c.purpose().trim(), c.inputs().trim(), c.assumptions().trim(), c.knownLimits().trim(), c.holdoutStart(), c.holdoutEnd(),
            c.validationMae().setScale(4, RoundingMode.HALF_UP), c.validationCoverage().setScale(1, RoundingMode.HALF_UP), c.validationNote().trim(), c.toleranceMae().setScale(4, RoundingMode.HALF_UP), hash, p.actor());
        audit.record(p, "FORECAST_MODEL_PROPOSE", "fc_model", ref, "forecasting", c.modelKey());
        return modelView(t, c.modelId(), true);
    }

    /**
     * Approves or rejects a proposed model (not by its proposer, with step-up), or suspends an approved one (a reason is required; any reviewer, including after monitoring flagged it).
     * A suspended model stays suspended: a corrected model is proposed again as a new record.
     */
    @Transactional
    public ModelView decide(Principal p, UUID modelId, String decision, String approvalRef, String reason) {
        gate.require(p, "FORECAST_MODEL_DECIDE", DECIDE);
        Check.in(decision, Set.of("APPROVE", "REJECT", "SUSPEND"), "decision"); Check.match(approvalRef, Check.REF, "approvalRef");
        boolean suspend = decision.equals("SUSPEND");
        if (suspend) Check.text(reason, 300, "reason");
        UUID t = p.scope().tenantId();
        ModelHead h = model(t, modelId);
        String target = switch (decision) { case "APPROVE" -> "APPROVED"; case "REJECT" -> "REJECTED"; default -> "SUSPENDED"; };
        if (h.state().equals(target)) return modelView(t, modelId, true);
        String needed = suspend ? "APPROVED" : "PROPOSED";
        if (!h.state().equals(needed)) throw new FoundationExceptions.Conflict("INVALID_STATE_" + h.state());
        String ref = modelId.toString();
        if (!suspend && p.actor().equals(h.createdBy())) throw gate.reject(p, "FORECAST_MODEL_DECIDE", "fc_model", ref, "forecasting", "SELF_REVIEW_MODEL");
        db.update("insert into fc_model_event(tenant_id,model_id,state,approval_ref,reason,actor) values (?,?,?,?,?,?)", t, modelId, target, approvalRef, suspend ? reason.trim() : null, p.actor());
        audit.record(p, "FORECAST_MODEL_DECIDE", "fc_model", ref, "forecasting", target);
        return modelView(t, modelId, true);
    }

    // ---- runs ---------------------------------------------------------------------------------------------------------------------------------------------------------------------------

    private static final String RUN_SELECT = "select r.run_id,r.model_id,r.model_key,r.model_version," + MODEL_STATE.replace("m.", "r.") + ",r.series_id,s.indicator_key,s.unit,s.first_period,s.point_count,r.horizon,r.level_percent,r.point_text,r.lower_text,r.upper_text,"
        + "r.input_points,r.completeness_percent,r.source_watermark,r.series_hash,r.disclaimer_code,r.created_by,r.created_at from fc_run r join fc_series s on s.tenant_id=r.tenant_id and s.series_id=r.series_id ";
    private RunView runView(UUID t, UUID id) {
        var rows = db.query(RUN_SELECT + "where r.tenant_id=? and r.run_id=?", (rs, n) -> {
            String state = rs.getString(5); boolean visible = state.equals("APPROVED");
            LocalDate first = rs.getObject(9, LocalDate.class); String unit = rs.getString(8); int existing = rs.getInt(10); int horizon = rs.getInt(11);
            List<LocalDate> periods = new ArrayList<>(); for (int i = 0; i < horizon; i++) periods.add(advance(first, unit, existing + i));
            var wm = rs.getTimestamp(18);
            return new RunView(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), state, rs.getObject(6, UUID.class), rs.getString(7), unit, horizon, rs.getBigDecimal(12).doubleValue(), visible,
                visible ? null : "MODEL_" + state, periods, visible ? ForecastRules.decode(rs.getString(13)) : null, visible ? ForecastRules.decode(rs.getString(14)) : null, visible ? ForecastRules.decode(rs.getString(15)) : null,
                rs.getInt(16), rs.getBigDecimal(17).doubleValue(), wm == null ? null : wm.toInstant(), rs.getString(19), rs.getString(20), DISCLAIMER_TEXT, rs.getString(21), rs.getTimestamp(22).toInstant(), null);
        }, t, id);
        if (rows.isEmpty()) throw new FoundationExceptions.Missing();
        var r = rows.getFirst();
        var mon = db.query("select monitoring_id,run_id,actual_text,mae,interval_coverage,tolerance_mae,exceeds_tolerance,recorded_by,recorded_at from fc_monitoring where tenant_id=? and run_id=?", ForecastingService::monitoringRow, t, id);
        return new RunView(r.runId(), r.modelId(), r.modelKey(), r.modelVersion(), r.modelState(), r.seriesId(), r.indicatorKey(), r.unit(), r.horizon(), r.levelPercent(), r.visible(), r.withheldReason(), r.periods(), r.point(), r.lower(), r.upper(),
            r.inputPoints(), r.completenessPercent(), r.sourceWatermark(), r.seriesHash(), r.disclaimerCode(), r.disclaimer(), r.createdBy(), r.createdAt(), mon.isEmpty() ? null : mon.getFirst());
    }

    /**
     * Runs an approved model on a registered series. No forecast (refused and audited, nothing stored) when the model is not approved, the series is not the one the model was approved for,
     * a period is missing, the history is too short, or the horizon is beyond what was approved.
     */
    @Transactional
    public RunView run(Principal p, RunCommand c) {
        gate.require(p, "FORECAST_RUN", PROPOSE);
        Check.required(c.runId(), "runId"); Check.required(c.modelId(), "modelId"); Check.required(c.seriesId(), "seriesId");
        if (c.horizon() < 1 || c.horizon() > 120) throw new IllegalArgumentException("Invalid horizon");
        UUID t = p.scope().tenantId();
        String hash = ForecastRules.sha256(c.modelId().toString(), c.seriesId().toString(), String.valueOf(c.horizon()));
        var prior = db.query("select content_hash from fc_run where tenant_id=? and run_id=?", (rs, n) -> rs.getString(1), t, c.runId());
        if (!prior.isEmpty()) { if (prior.getFirst().equals(hash)) return runView(t, c.runId()); throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        ModelHead m = model(t, c.modelId());
        SeriesView s = series(t, c.seriesId());
        String ref = c.runId().toString();
        if (!m.state().equals("APPROVED")) throw gate.reject(p, "FORECAST_RUN", "fc_run", ref, "forecasting", "MODEL_NOT_APPROVED");
        ForecastModel impl = implementations.get(m.key());
        if (impl == null || !impl.version().equals(m.version())) throw gate.reject(p, "FORECAST_RUN", "fc_run", ref, "forecasting", "MODEL_VERSION_UNAVAILABLE");
        if (!s.indicatorKey().equals(m.indicator()) || s.seasonLength() != m.season()) throw gate.reject(p, "FORECAST_RUN", "fc_run", ref, "forecasting", "SERIES_MISMATCH");
        if (c.horizon() > m.maxHorizon()) throw gate.reject(p, "FORECAST_RUN", "fc_run", ref, "forecasting", "HORIZON_TOO_LONG");
        Prediction pred;
        try {
            pred = impl.predict(new Series(s.unit(), s.seasonLength(), s.values()), c.horizon());
        } catch (NoForecast e) {
            throw gate.reject(p, "FORECAST_RUN", "fc_run", ref, "forecasting", e.reason());
        }
        db.update("insert into fc_run(tenant_id,run_id,model_id,series_id,model_key,model_version,horizon,level_percent,point_text,lower_text,upper_text,input_points,completeness_percent,source_watermark,series_hash,disclaimer_code,content_hash,created_by) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
            t, c.runId(), c.modelId(), c.seriesId(), m.key(), m.version(), c.horizon(), dec(pred.level() * 100, 1), ForecastRules.encode(pred.point()), ForecastRules.encode(pred.lower()), ForecastRules.encode(pred.upper()), s.pointCount(),
            dec(s.completenessPercent(), 1), s.sourceWatermark() == null ? null : java.sql.Timestamp.from(s.sourceWatermark()), s.contentHash(), DISCLAIMER_CODE, hash, p.actor());
        audit.record(p, "FORECAST_RUN", "fc_run", ref, "forecasting", m.key());
        return runView(t, c.runId());
    }

    /** Every row, read page by page (reports and in-process callers); the web reads listRunsPage. */
    @Transactional(readOnly = true)
    public List<RunView> listRuns(Principal p) { return Keyset.all((c, n) -> listRunsPage(p, c, n)); }

    @Transactional(readOnly = true)
    public Keyset.Page<RunView> listRunsPage(Principal p, String cursor, Integer limit) {
        gate.require(p, "FORECAST_LIST", READ);
        UUID t = p.scope().tenantId();
        return Keyset.ofIds(db, "fc_run", "run_id", "created_at", "", t, new Object[0], cursor, limit, i -> runView(t, i));
    }

    // ---- monitoring ---------------------------------------------------------------------------------------------------------------------------------------------------------------------

    /** Records what happened for a past run: the mean absolute error and interval coverage, against the tolerance approved with the model. One comparison per run; every observation of the horizon is required. */
    @Transactional
    public RunView monitor(Principal p, MonitorCommand c) {
        gate.require(p, "FORECAST_MONITOR", PROPOSE);
        Check.required(c.monitoringId(), "monitoringId"); Check.required(c.runId(), "runId");
        if (c.actuals() == null || c.actuals().isEmpty() || c.actuals().size() > 120 || !ForecastRules.finite(c.actuals())) throw new IllegalArgumentException("Invalid actuals");
        UUID t = p.scope().tenantId();
        String hash = ForecastRules.sha256(c.runId().toString(), ForecastRules.encode(c.actuals()));
        var prior = db.query("select content_hash,run_id from fc_monitoring where tenant_id=? and monitoring_id=?", (rs, n) -> List.of(rs.getString(1), rs.getString(2)), t, c.monitoringId());
        if (!prior.isEmpty()) { if (prior.getFirst().get(0).equals(hash)) return runView(t, c.runId()); throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        var runRow = db.query("select model_id,horizon,point_text,lower_text,upper_text from fc_run where tenant_id=? and run_id=?",
            (rs, n) -> new Object[] {rs.getObject(1, UUID.class), rs.getInt(2), rs.getString(3), rs.getString(4), rs.getString(5)}, t, c.runId());
        if (runRow.isEmpty()) throw new FoundationExceptions.Missing();
        UUID modelId = (UUID) runRow.getFirst()[0]; int horizon = (Integer) runRow.getFirst()[1];
        String ref = c.monitoringId().toString();
        if (c.actuals().size() != horizon) throw new IllegalArgumentException("Invalid actuals");
        if (c.actuals().stream().anyMatch(Objects::isNull)) throw gate.reject(p, "FORECAST_MONITOR", "fc_monitoring", ref, "forecasting", "ACTUALS_INCOMPLETE");
        if (db.queryForObject("select count(*) from fc_monitoring where tenant_id=? and run_id=?", Long.class, t, c.runId()) > 0) throw gate.reject(p, "FORECAST_MONITOR", "fc_monitoring", ref, "forecasting", "MONITORING_EXISTS");
        ModelHead m = model(t, modelId);
        List<Double> point = ForecastRules.decode((String) runRow.getFirst()[2]), lower = ForecastRules.decode((String) runRow.getFirst()[3]), upper = ForecastRules.decode((String) runRow.getFirst()[4]);
        double mae = ForecastRules.meanAbsoluteError(point, c.actuals()), coverage = ForecastRules.intervalCoverage(lower, upper, c.actuals());
        BigDecimal maeStored = dec(mae, 4);
        boolean exceeds = ForecastRules.exceedsTolerance(maeStored.doubleValue(), m.tolerance());
        db.update("insert into fc_monitoring(tenant_id,monitoring_id,run_id,model_id,actual_text,mae,interval_coverage,tolerance_mae,exceeds_tolerance,content_hash,recorded_by) values (?,?,?,?,?,?,?,?,?,?,?)",
            t, c.monitoringId(), c.runId(), modelId, ForecastRules.encode(c.actuals()), maeStored, dec(coverage, 1), dec(m.tolerance(), 4), exceeds, hash, p.actor());
        audit.record(p, "FORECAST_MONITOR", "fc_monitoring", ref, "forecasting", exceeds ? "FLAGGED" : "WITHIN_TOLERANCE");
        return runView(t, c.runId());
    }

    // ---- reads --------------------------------------------------------------------------------------------------------------------------------------------------------------------------

    /** Every row, read page by page (reports and in-process callers); the web reads listModelsPage. */
    @Transactional(readOnly = true)
    public List<ModelView> listModels(Principal p) { return Keyset.all((c, n) -> listModelsPage(p, c, n)); }

    @Transactional(readOnly = true)
    public Keyset.Page<ModelView> listModelsPage(Principal p, String cursor, Integer limit) {
        gate.require(p, "FORECAST_LIST", READ);
        UUID t = p.scope().tenantId();
        return Keyset.ofIds(db, "fc_model", "model_id", "created_at", "", t, new Object[0], cursor, limit, i -> modelView(t, i, false));
    }

    @Transactional(readOnly = true)
    public ModelView model(Principal p, UUID id) { gate.require(p, "FORECAST_READ", READ); return modelView(p.scope().tenantId(), id, true); }

    @Transactional(readOnly = true)
    public RunView runDetail(Principal p, UUID id) { gate.require(p, "FORECAST_READ", READ); return runView(p.scope().tenantId(), id); }

    @Transactional(readOnly = true)
    public SeriesView seriesDetail(Principal p, UUID id) { gate.require(p, "FORECAST_READ", READ); return series(p.scope().tenantId(), id); }

    /** One address for the record page: the identifier is a model or a run. */
    @Transactional(readOnly = true)
    public RecordView record(Principal p, UUID id) {
        gate.require(p, "FORECAST_READ", READ);
        UUID t = p.scope().tenantId();
        if (db.queryForObject("select count(*) from fc_model where tenant_id=? and model_id=?", Long.class, t, id) > 0) return new RecordView("MODEL", modelView(t, id, true), null);
        return new RecordView("RUN", null, runView(t, id));
    }

    @Transactional(readOnly = true)
    public Report report(Principal p) {
        gate.require(p, "FORECAST_REPORT", READ);
        UUID t = p.scope().tenantId();
        Map<String, Long> byState = new LinkedHashMap<>();
        for (String s : List.of("PROPOSED", "APPROVED", "REJECTED", "SUSPENDED")) byState.put(s, 0L);
        List<ModelAccuracy> acc = new ArrayList<>();
        long flagged = 0, runs = 0, visibleRuns = 0, monitored = 0, models = 0;
        // Totals cover every model of the tenant (one query, no limit); only the per-model accuracy detail is capped at 200 rows.
        Map<UUID, Object[]> mon = new java.util.HashMap<>();
        db.query("select model_id, count(*), avg(mae), avg(interval_coverage) from fc_monitoring where tenant_id=? group by model_id",
            (org.springframework.jdbc.core.RowCallbackHandler) rs -> mon.put(rs.getObject(1, UUID.class), new Object[] {rs.getLong(2), rs.getBigDecimal(3), rs.getBigDecimal(4)}), t);
        for (ModelHead h : db.query(MODEL_HEAD + "where m.tenant_id=? order by m.created_at, m.model_id", ForecastingService::modelRow, t)) {
            models++;
            byState.merge(h.state(), 1L, Long::sum);
            if (h.flagged()) flagged++;
            Object[] m = mon.getOrDefault(h.id(), new Object[] {0L, null, null});
            long mc = (Long) m[0];
            runs += h.runs(); monitored += mc; if (h.state().equals("APPROVED")) visibleRuns += h.runs();
            if (acc.size() < 200) acc.add(new ModelAccuracy(h.id(), h.key(), h.version(), h.state(), h.flagged(), h.tolerance(), h.runs(), mc, m[1] == null ? null : ((BigDecimal) m[1]).doubleValue(), m[2] == null ? null : ((BigDecimal) m[2]).doubleValue(), h.limits()));
        }
        return new Report(models, byState, flagged, runs, visibleRuns, monitored, runs - monitored, acc, indicators.watermarks(p), DISCLAIMER_CODE, DISCLAIMER_TEXT);
    }
}

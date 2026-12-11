package com.opeshealth.medisentria.analytics;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.analytics.ForecastingService.*;
import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** MS-30-T01..T03 against PostgreSQL. Synthetic series only. */
class ForecastingServiceIntegrationTest extends FoundationTestBase {
    @Autowired ForecastingService svc;

    private static final String KEY = "MALARIA_TESTED";
    private record Ctx(UUID tenant, String analyst, String reviewer, String epi) { Principal as(String who) { return principal(tenant, who); } }
    private Ctx ctx() {
        UUID t = UUID.randomUUID();
        Ctx c = new Ctx(t, subject("fca"), subject("fcr"), subject("fce"));
        grant(t, c.analyst(), "forecasting_analyst", "forecasting"); grant(t, c.reviewer(), "report_reviewer", "forecasting"); grant(t, c.epi(), "epidemiologist", "forecasting");
        return c;
    }
    private static List<Double> ramp(int n) { List<Double> v = new ArrayList<>(); for (int i = 0; i < n; i++) v.add(100.0 + i); return v; }
    private SeriesCommand ser(UUID id, List<Double> values) { return new SeriesCommand(id, KEY, "WEEK", 4, LocalDate.of(2025, 1, 6), "synthetic weekly tests", values); }
    private ModelCommand mod(UUID id) {
        return new ModelCommand(id, "seasonal-naive", KEY, 4, 4, "Baseline weekly outlook of tests", "complete weekly series", "next season repeats the last", "cannot anticipate a change in behaviour",
            LocalDate.of(2025, 6, 1), LocalDate.of(2025, 8, 31), new BigDecimal("3.5"), new BigDecimal("78"), "held-out window of 13 synthetic weeks", new BigDecimal("5"));
    }
    private ModelView approvedModel(Ctx c, UUID id) { svc.proposeModel(c.as(c.analyst()), mod(id)); return svc.decide(c.as(c.reviewer()), id, "APPROVE", "approval:model", null); }

    @Test void proposedApprovedRunMonitoredFlaggedAndSuspended() { // MS-30-T01
        Ctx c = ctx(); UUID modelId = UUID.randomUUID(), seriesId = UUID.randomUUID(), runId = UUID.randomUUID();
        var m = svc.proposeModel(c.as(c.analyst()), mod(modelId));
        assertEquals("PROPOSED", m.state()); assertEquals("1.0.0", m.modelVersion()); assertEquals(c.analyst(), m.proposedBy()); assertFalse(m.flagged()); assertEquals(64, m.contentHash().length());
        assertEquals(m, svc.proposeModel(c.as(c.analyst()), mod(modelId)), "replay returns the stored model");
        var s = svc.registerSeries(c.as(c.analyst()), ser(seriesId, ramp(16)));
        assertEquals("MALARIA", s.source()); assertEquals(100.0, s.completenessPercent()); assertEquals(16, s.pointCount()); assertNull(s.sourceWatermark(), "no source data yet, so no watermark is invented");
        assertEquals(s, svc.registerSeries(c.as(c.analyst()), ser(seriesId, ramp(16))));
        var a = svc.decide(c.as(c.reviewer()), modelId, "APPROVE", "approval:model", null);
        assertEquals("APPROVED", a.state()); assertEquals(c.reviewer(), a.decidedBy()); assertEquals(a, svc.decide(c.as(c.reviewer()), modelId, "APPROVE", "approval:model", null), "replay");
        var r = svc.run(c.as(c.analyst()), new RunCommand(runId, modelId, seriesId, 4));
        assertTrue(r.visible()); assertNull(r.withheldReason()); assertEquals("1.0.0", r.modelVersion()); assertEquals(seriesId, r.seriesId()); assertEquals(s.contentHash(), r.seriesHash()); assertEquals(100.0, r.completenessPercent());
        assertEquals(List.of(112.0, 113.0, 114.0, 115.0), r.point()); assertEquals(r.point(), r.lower()); assertEquals(List.of(116.0, 117.0, 118.0, 119.0), r.upper());
        assertEquals(80.0, r.levelPercent()); assertEquals("NOT_GUIDANCE", r.disclaimerCode()); assertTrue(r.disclaimer().contains("not a confirmed outbreak")); assertEquals(LocalDate.of(2025, 4, 28), r.periods().getFirst());
        assertEquals(r, svc.run(c.as(c.analyst()), new RunCommand(runId, modelId, seriesId, 4)), "replay");
        // Readers who may not change anything can still see the forecast, with its label.
        assertEquals(r, svc.runDetail(c.as(c.epi()), runId)); assertEquals("RUN", svc.record(c.as(c.epi()), runId).kind()); assertEquals("MODEL", svc.record(c.as(c.epi()), modelId).kind());
        assertEquals(1, svc.listRuns(c.as(c.epi())).size()); assertEquals(1, svc.listModels(c.as(c.epi())).size()); assertEquals(1, svc.listSeries(c.as(c.epi())).size());
        // What happened: close to the forecast is within tolerance, far from it flags the model.
        var good = svc.monitor(c.as(c.analyst()), new MonitorCommand(UUID.randomUUID(), runId, List.of(112.0, 114.0, 114.0, 116.0)));
        assertEquals(0.5, good.monitoring().mae(), 1e-9); assertFalse(good.monitoring().exceedsTolerance()); assertEquals(100.0, good.monitoring().intervalCoverage());
        assertFalse(svc.model(c.as(c.epi()), modelId).flagged());
        UUID run2 = UUID.randomUUID(); svc.run(c.as(c.analyst()), new RunCommand(run2, modelId, seriesId, 2));
        var bad = svc.monitor(c.as(c.analyst()), new MonitorCommand(UUID.randomUUID(), run2, List.of(150.0, 160.0)));
        assertTrue(bad.monitoring().exceedsTolerance()); assertEquals(0.0, bad.monitoring().intervalCoverage());
        var flagged = svc.model(c.as(c.epi()), modelId);
        assertTrue(flagged.flagged()); assertEquals("APPROVED", flagged.state(), "flagging alone does not suspend"); assertEquals(2, flagged.monitoring().size());
        var rep = svc.report(c.as(c.epi()));
        assertEquals(1, rep.models()); assertEquals(1, rep.flaggedModels()); assertEquals(2, rep.runs()); assertEquals(2, rep.monitoredRuns()); assertEquals(0, rep.unmonitoredRuns()); assertEquals("NOT_GUIDANCE", rep.disclaimerCode());
        // Suspension hides every forecast of the model, old ones included, and stops new runs.
        var sus = svc.decide(c.as(c.reviewer()), modelId, "SUSPEND", "approval:suspend", "error above tolerance");
        assertEquals("SUSPENDED", sus.state()); assertEquals("error above tolerance", sus.suspensionReason());
        var hidden = svc.runDetail(c.as(c.epi()), runId);
        assertFalse(hidden.visible()); assertEquals("MODEL_SUSPENDED", hidden.withheldReason()); assertNull(hidden.point()); assertNull(hidden.lower()); assertNull(hidden.upper()); assertNotNull(hidden.disclaimer());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.run(c.as(c.analyst()), new RunCommand(UUID.randomUUID(), modelId, seriesId, 1)));
        assertEquals(1, denials(c.tenant(), "MODEL_NOT_APPROVED"));
    }

    @Test void invariantNegatives() { // MS-30-T02
        Ctx c = ctx(); Principal analyst = c.as(c.analyst()); UUID modelId = UUID.randomUUID(), seriesId = UUID.randomUUID();
        svc.registerSeries(analyst, ser(seriesId, ramp(16)));
        svc.proposeModel(analyst, mod(modelId));
        // Unapproved model: no forecast.
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.run(analyst, new RunCommand(UUID.randomUUID(), modelId, seriesId, 4)));
        assertEquals(1, denials(c.tenant(), "MODEL_NOT_APPROVED"));
        // Not by the proposer even with the approver role; step-up required; the analyst role cannot decide.
        String dual = subject("dual"); grant(c.tenant(), dual, "forecasting_analyst", "forecasting"); grant(c.tenant(), dual, "report_reviewer", "forecasting");
        UUID own = UUID.randomUUID(); svc.proposeModel(c.as(dual), mod(own));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decide(c.as(dual), own, "APPROVE", "approval:x", null));
        assertEquals(1, denials(c.tenant(), "SELF_REVIEW_MODEL"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decide(principal(c.tenant(), c.reviewer(), false), modelId, "APPROVE", "approval:x", null));
        assertEquals(1, denials(c.tenant(), "STEP_UP_REQUIRED"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decide(analyst, modelId, "APPROVE", "approval:x", null));
        assertEquals("PROPOSED", svc.model(analyst, modelId).state());
        // A suspension needs a reason and an approved model; a rejected model stays rejected.
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.decide(c.as(c.reviewer()), modelId, "SUSPEND", "approval:x", "why"));
        svc.decide(c.as(c.reviewer()), modelId, "APPROVE", "approval:model", null);
        assertThrows(IllegalArgumentException.class, () -> svc.decide(c.as(c.reviewer()), modelId, "SUSPEND", "approval:x", " "));
        svc.decide(c.as(c.reviewer()), own, "REJECT", "approval:no", null);
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.decide(c.as(c.reviewer()), own, "APPROVE", "approval:late", null));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.run(analyst, new RunCommand(UUID.randomUUID(), own, seriesId, 4)));
        // Missing or too short history, or a horizon beyond the approval: no forecast, nothing stored (never zero).
        List<Double> gap = ramp(16); gap.set(5, null);
        UUID gapId = UUID.randomUUID(); var gs = svc.registerSeries(analyst, ser(gapId, gap));
        assertEquals(1, gs.missingCount()); assertEquals(93.8, gs.completenessPercent()); assertTrue(gs.values().contains(null));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.run(analyst, new RunCommand(UUID.randomUUID(), modelId, gapId, 4)));
        assertEquals(1, denials(c.tenant(), "SERIES_INCOMPLETE"));
        UUID shortId = UUID.randomUUID(); svc.registerSeries(analyst, ser(shortId, ramp(8)));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.run(analyst, new RunCommand(UUID.randomUUID(), modelId, shortId, 4)));
        assertEquals(1, denials(c.tenant(), "HISTORY_TOO_SHORT"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.run(analyst, new RunCommand(UUID.randomUUID(), modelId, seriesId, 5)));
        assertEquals(1, denials(c.tenant(), "HORIZON_TOO_LONG"));
        UUID otherSeries = UUID.randomUUID(); svc.registerSeries(analyst, new SeriesCommand(otherSeries, "MALARIA_DEATHS", "WEEK", 4, LocalDate.of(2025, 1, 6), "another indicator", ramp(16)));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.run(analyst, new RunCommand(UUID.randomUUID(), modelId, otherSeries, 4)));
        assertEquals(1, denials(c.tenant(), "SERIES_MISMATCH"));
        assertEquals(0, adminCount("select count(*) from fc_run where tenant_id=?", c.tenant()), "refused runs store nothing");
        // Invalid proposals: unknown model, no held-out window, future window, no tolerance, missing documentation.
        assertThrows(IllegalArgumentException.class, () -> svc.proposeModel(analyst, new ModelCommand(UUID.randomUUID(), "unknown", KEY, 4, 4, "p", "i", "a", "l", LocalDate.of(2025, 6, 1), LocalDate.of(2025, 8, 31), BigDecimal.ONE, BigDecimal.TEN, "n", BigDecimal.ONE)));
        assertThrows(IllegalArgumentException.class, () -> svc.proposeModel(analyst, new ModelCommand(UUID.randomUUID(), "seasonal-naive", KEY, 4, 4, "p", "i", "a", "l", LocalDate.of(2025, 9, 1), LocalDate.of(2025, 8, 31), BigDecimal.ONE, BigDecimal.TEN, "n", BigDecimal.ONE)));
        assertThrows(IllegalArgumentException.class, () -> svc.proposeModel(analyst, new ModelCommand(UUID.randomUUID(), "seasonal-naive", KEY, 4, 4, "p", "i", "a", "l", LocalDate.of(2025, 6, 1), LocalDate.of(2025, 8, 31), BigDecimal.ONE, BigDecimal.TEN, "n", BigDecimal.ZERO)));
        assertThrows(IllegalArgumentException.class, () -> svc.proposeModel(analyst, new ModelCommand(UUID.randomUUID(), "seasonal-naive", KEY, 4, 4, " ", "i", "a", "l", LocalDate.of(2025, 6, 1), LocalDate.of(2025, 8, 31), BigDecimal.ONE, BigDecimal.TEN, "n", BigDecimal.ONE)));
        assertThrows(IllegalArgumentException.class, () -> svc.proposeModel(analyst, new ModelCommand(UUID.randomUUID(), "seasonal-naive", KEY, 4, 9, "p", "i", "a", "l", LocalDate.of(2025, 6, 1), LocalDate.of(2025, 8, 31), BigDecimal.ONE, BigDecimal.TEN, "n", BigDecimal.ONE)));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.proposeModel(analyst, new ModelCommand(UUID.randomUUID(), "seasonal-naive", KEY, 4, 4, "p", "i", "a", "l", LocalDate.of(2025, 6, 1), LocalDate.now().plusDays(3), BigDecimal.ONE, BigDecimal.TEN, "n", BigDecimal.ONE)));
        assertEquals(1, denials(c.tenant(), "HOLDOUT_IN_FUTURE"));
        assertThrows(IllegalArgumentException.class, () -> svc.registerSeries(analyst, new SeriesCommand(UUID.randomUUID(), "NOT_AN_INDICATOR", "WEEK", 4, LocalDate.of(2025, 1, 6), "d", ramp(16))));
        assertThrows(IllegalArgumentException.class, () -> svc.registerSeries(analyst, ser(UUID.randomUUID(), List.of())));
        // Monitoring needs every observation, exists once per run, and never for an unknown run.
        UUID runId = UUID.randomUUID(); svc.run(analyst, new RunCommand(runId, modelId, seriesId, 2));
        assertThrows(IllegalArgumentException.class, () -> svc.monitor(analyst, new MonitorCommand(UUID.randomUUID(), runId, List.of(1.0))));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.monitor(analyst, new MonitorCommand(UUID.randomUUID(), runId, java.util.Arrays.asList(1.0, null))));
        assertEquals(1, denials(c.tenant(), "ACTUALS_INCOMPLETE"));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.monitor(analyst, new MonitorCommand(UUID.randomUUID(), UUID.randomUUID(), List.of(1.0, 2.0))));
        svc.monitor(analyst, new MonitorCommand(UUID.randomUUID(), runId, List.of(110.0, 111.0)));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.monitor(analyst, new MonitorCommand(UUID.randomUUID(), runId, List.of(110.0, 112.0))));
        assertEquals(1, denials(c.tenant(), "MONITORING_EXISTS"));
        // Records are append-only.
        assertThrows(Exception.class, () -> adminSql("update fc_run set horizon=1 where tenant_id=?", c.tenant()));
        assertThrows(Exception.class, () -> adminSql("delete from fc_model_event where tenant_id=?", c.tenant()));
        assertThrows(Exception.class, () -> adminSql("update fc_model set tolerance_mae=1000 where tenant_id=?", c.tenant()));
        assertThrows(Exception.class, () -> adminSql("insert into fc_run(tenant_id,run_id,model_id,series_id,model_key,model_version,horizon,level_percent,point_text,lower_text,upper_text,input_points,completeness_percent,series_hash,disclaimer_code,content_hash,created_by) values (?,?,?,?,'k','v',1,80,'1','1','1',16,93.8,'h','NOT_GUIDANCE','h','x')",
            c.tenant(), UUID.randomUUID(), modelId, gapId));
    }

    @Test void replayConflictIsolationAndRoleDenial() { // MS-30-T03
        Ctx c = ctx(); Principal analyst = c.as(c.analyst()); UUID modelId = UUID.randomUUID(), seriesId = UUID.randomUUID();
        svc.proposeModel(analyst, mod(modelId));
        var changed = new ModelCommand(modelId, "seasonal-naive", KEY, 4, 4, "A different purpose", "complete weekly series", "a", "l", LocalDate.of(2025, 6, 1), LocalDate.of(2025, 8, 31), new BigDecimal("3.5"), new BigDecimal("78"), "n", new BigDecimal("5"));
        assertEquals("REQUEST_ID_REUSED", assertThrows(FoundationExceptions.Conflict.class, () -> svc.proposeModel(analyst, changed)).getMessage());
        svc.registerSeries(analyst, ser(seriesId, ramp(16)));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.registerSeries(analyst, ser(seriesId, ramp(17))));
        svc.decide(c.as(c.reviewer()), modelId, "APPROVE", "approval:model", null);
        UUID runId = UUID.randomUUID(); svc.run(analyst, new RunCommand(runId, modelId, seriesId, 3));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.run(analyst, new RunCommand(runId, modelId, seriesId, 4)));
        UUID monId = UUID.randomUUID(); svc.monitor(analyst, new MonitorCommand(monId, runId, List.of(112.0, 113.0, 114.0)));
        assertEquals(svc.runDetail(analyst, runId), svc.monitor(analyst, new MonitorCommand(monId, runId, List.of(112.0, 113.0, 114.0))), "replay");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.monitor(analyst, new MonitorCommand(monId, runId, List.of(1.0, 2.0, 3.0))));
        // Another tenant sees nothing and cannot use these identifiers.
        Ctx other = ctx();
        assertThrows(FoundationExceptions.Missing.class, () -> svc.model(other.as(other.analyst()), modelId));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.runDetail(other.as(other.analyst()), runId));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.record(other.as(other.analyst()), runId));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.run(other.as(other.analyst()), new RunCommand(UUID.randomUUID(), modelId, seriesId, 2)));
        assertEquals(0, svc.listModels(other.as(other.epi())).size()); assertEquals(0, svc.report(other.as(other.epi())).models());
        // Roles: the epidemiologist reads only; the reviewer does not run or propose; an unrelated purpose gives no access.
        assertThrows(FoundationExceptions.Denied.class, () -> svc.proposeModel(c.as(c.epi()), mod(UUID.randomUUID())));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.run(c.as(c.epi()), new RunCommand(UUID.randomUUID(), modelId, seriesId, 2)));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.monitor(c.as(c.epi()), new MonitorCommand(UUID.randomUUID(), runId, List.of(1.0, 2.0, 3.0))));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.registerSeries(c.as(c.reviewer()), ser(UUID.randomUUID(), ramp(16))));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decide(c.as(c.epi()), modelId, "SUSPEND", "approval:x", "why"));
        String stranger = subject("str"); grant(c.tenant(), stranger, "forecasting_analyst", "outbreak_detection");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.listModels(c.as(stranger)));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.report(c.as(subject("none"))));
        assertTrue(denials(c.tenant(), "NO_ACTIVE_GRANT") >= 5);
    }

    @Test void reportTotalsCoverMoreThanTwoHundredModels() { // Codex review: totals not capped by the detail limit
        Ctx c = ctx();
        adminSql("insert into fc_model(tenant_id,model_id,model_key,model_version,indicator_key,season_length,max_horizon,purpose,inputs,assumptions,known_limits,holdout_start,holdout_end,validation_mae,validation_coverage,validation_note,tolerance_mae,content_hash,created_by) "
            + "select ?,gen_random_uuid(),'seasonal_naive','1.0.'||g,'synthetic_indicator',4,4,'synthetic','synthetic','synthetic','synthetic',date '2025-01-01',date '2025-03-01',1,80,'synthetic',2,md5(g::text)||md5(g::text),'fixture' from generate_series(1,250) g", c.tenant());
        var rep = svc.report(c.as(c.epi()));
        assertEquals(250, rep.models()); assertEquals(250L, rep.modelsByState().get("PROPOSED")); assertEquals(200, rep.accuracy().size(), "only the detail list is capped");
    }
}

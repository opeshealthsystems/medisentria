package com.opeshealth.medisentria.reporting;

import com.opeshealth.medisentria.foundation.settings.Settings;
import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import com.opeshealth.medisentria.reporting.Disclosure.Figure;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * MS-01 national dashboard. Aggregates only, tenant-wide (geographic scoping is not available yet, so regional and district roles are not granted).
 * Figures come from the owning modules via Indicators; disclosure controls apply before anything is shown; every figure carries its source feed and
 * that feed's freshness. An export is a stored snapshot that a different person approved; approving over a stale or silent feed needs an explicit acknowledgement.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class DashboardService {
    static final Set<String> PURPOSE = Set.of("national_dashboard");
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("national_programme_officer", "report_reviewer", "analyst"), PURPOSE, false);
    public static final Gate.Requirement GENERATE = Gate.Requirement.of(Set.of("national_programme_officer"), PURPOSE, false);
    public static final Gate.Requirement REVIEW = Gate.Requirement.of(Set.of("report_reviewer"), PURPOSE, true);
    public static final Gate.Requirement EXPORT = Gate.Requirement.of(Set.of("national_programme_officer"), PURPOSE, true);

    public record FigureView(String key, Long value, String status, String source, String freshness) {}
    public record FeedView(String source, Instant lastReceived, String freshness) {}
    public record Dashboard(List<FigureView> figures, List<FeedView> feeds, int smallCellThreshold, Instant generatedAt) {}
    public record SnapshotView(UUID snapshotId, String definitionVersion, String recipientRef, int smallCellThreshold, String generatedBy, String state, boolean limitsAcknowledged,
                               boolean hasStaleOrSilentFeed, List<FigureView> figures, List<FeedView> feeds, int exports,
                               Selection selection, String indicatorVersion) {}
    /** What a snapshot covers: whole months, one programme (null for all) and one area (null for the whole country). No selection means all dates and the whole country. */
    public record Selection(String from, String to, String programme, String area, String areaName) {
        boolean none() { return blank(from) && blank(to) && blank(programme) && blank(area); }
        private static boolean blank(String v) { return v == null || v.isBlank(); }
    }
    /** The meaning of the figures in this release; raise it when a figure is counted differently. */
    static final String INDICATORS = "national-figures-1";

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    private final Indicators indicators;
    private final DashboardExploreService explore;
    public DashboardService(JdbcTemplate db, Gate gate, AuditService audit, Indicators indicators, DashboardExploreService explore) { this.explore = explore; this.db = db; this.gate = gate; this.audit = audit; this.indicators = indicators; }

    private static String source(String key) { return key.substring(0, key.indexOf('_')); }

    private List<FeedView> feeds(Principal p, Instant now) {
        return indicators.watermarks(p).entrySet().stream().map(e -> new FeedView(e.getKey(), e.getValue(), Disclosure.freshness(e.getValue(), now, Settings.feedStaleAfter(db, p.scope().tenantId())))).toList();
    }
    private List<FigureView> figures(Principal p, List<FeedView> feeds, int threshold) { return figures(indicators.current(p), feeds, threshold); }
    private static List<FigureView> figures(Map<String, Long> current, List<FeedView> feeds, int threshold) {
        Map<String, String> fresh = new HashMap<>(); feeds.forEach(f -> fresh.put(f.source(), f.freshness()));
        return Disclosure.apply(current, threshold).stream().map(f -> new FigureView(f.key(), f.value(), f.status(), source(f.key()), fresh.get(source(f.key())))).toList();
    }

    @Transactional(readOnly = true)
    public Dashboard dashboard(Principal p) {
        gate.require(p, "DASHBOARD_READ", READ);
        Instant now = Instant.now();
        List<FeedView> feeds = feeds(p, now);
        int threshold = Settings.smallCountThreshold(db, p.scope().tenantId());
        var counted = KeptFigures.at(p, "national", () -> indicators.current(p));
        return new Dashboard(figures(counted.value(), feeds, threshold), feeds, threshold, counted.at());
    }

    @Transactional
    public SnapshotView generate(Principal p, UUID snapshotId, String definitionVersion, String recipientRef) { return generate(p, snapshotId, definitionVersion, recipientRef, null); }
    /** With a selection the snapshot freezes the totals of the period and place view, under the same rounding of small counts. */
    @Transactional
    public SnapshotView generate(Principal p, UUID snapshotId, String definitionVersion, String recipientRef, Selection asked) {
        gate.require(p, "DASHBOARD_GENERATE", GENERATE);
        Check.required(snapshotId, "snapshotId"); Check.match(definitionVersion, Check.CODE, "definitionVersion"); Check.match(recipientRef, Check.REF, "recipientRef");
        var prior = db.query("select definition_version,recipient_ref from dash_snapshot where tenant_id=? and snapshot_id=?", (rs, i) -> new String[] { rs.getString(1), rs.getString(2) }, p.scope().tenantId(), snapshotId);
        if (!prior.isEmpty()) {
            if (prior.getFirst()[0].equals(definitionVersion) && prior.getFirst()[1].equals(recipientRef) && same(asked, snapshot(p, snapshotId).selection())) return snapshot(p, snapshotId);
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        Instant now = Instant.now();
        List<FeedView> feeds = feeds(p, now);
        int threshold = Settings.smallCountThreshold(db, p.scope().tenantId());
        List<FigureView> figs;
        Selection chosen = null;
        if (asked == null || asked.none()) figs = figures(p, feeds, threshold);
        else {
            var e = explore.explore(p, asked.from(), asked.to(), asked.programme(), asked.area());
            chosen = new Selection(e.from(), e.to(), e.programme(), e.area() == null ? null : e.area().code(), e.area() == null ? null : e.area().name());
            threshold = e.smallCellThreshold();
            figs = e.measures().stream().map(m -> new FigureView(m.key(), m.total().value(), m.total().status(), m.source(), m.freshness())).toList();
            Set<String> sources = new HashSet<>(); figs.forEach(f -> sources.add(f.source()));
            feeds = feeds.stream().filter(f -> sources.contains(f.source())).toList();
        }
        db.update("insert into dash_snapshot(tenant_id,snapshot_id,definition_version,recipient_ref,small_cell_threshold,generated_by,period_from,period_to,programme,area_code,area_name,indicator_version) values (?,?,?,?,?,?,?,?,?,?,?,?)",
            p.scope().tenantId(), snapshotId, definitionVersion, recipientRef, threshold, p.actor(), chosen == null ? null : chosen.from(), chosen == null ? null : chosen.to(), chosen == null ? null : chosen.programme(),
            chosen == null ? null : chosen.area(), chosen == null ? null : chosen.areaName(), INDICATORS);
        for (FigureView f : figs) db.update("insert into dash_snapshot_figure(tenant_id,snapshot_id,indicator_key,figure_value,status) values (?,?,?,?,?)", p.scope().tenantId(), snapshotId, f.key(), f.value(), f.status());
        for (FeedView f : feeds) db.update("insert into dash_snapshot_feed(tenant_id,snapshot_id,source,last_received,freshness) values (?,?,?,?,?)", p.scope().tenantId(), snapshotId, f.source(), f.lastReceived() == null ? null : java.sql.Timestamp.from(f.lastReceived()), f.freshness());
        audit.record(p, "DASHBOARD_GENERATE", "dash_snapshot", snapshotId.toString(), "national_dashboard", "GENERATED");
        return snapshot(p, snapshotId);
    }

    private static final String STATE = "coalesce((select e.state from dash_snapshot_event e where e.tenant_id=s.tenant_id and e.snapshot_id=s.snapshot_id order by e.seq desc limit 1),'DRAFT')";

    /** Whether a repeated request asks for what is stored; an end that was left out matches whatever was filled in for it. */
    private static boolean same(Selection asked, Selection held) {
        if (asked == null || asked.none()) return held == null;
        return held != null && fits(asked.from(), held.from()) && fits(asked.to(), held.to()) && Objects.equals(text(asked.programme()), held.programme()) && Objects.equals(text(asked.area()), held.area());
    }
    private static String text(String v) { return Selection.blank(v) ? null : v; }
    private static boolean fits(String asked, String held) { return Selection.blank(asked) || asked.equals(held); }

    private SnapshotView snapshot(Principal p, UUID id) {
        var h = db.query("select s.definition_version,s.recipient_ref,s.small_cell_threshold,s.generated_by," + STATE + " as st,"
            + "coalesce((select e.limits_acknowledged from dash_snapshot_event e where e.tenant_id=s.tenant_id and e.snapshot_id=s.snapshot_id order by e.seq desc limit 1),false) as ack,"
            + "(select count(*) from dash_export x where x.tenant_id=s.tenant_id and x.snapshot_id=s.snapshot_id) as ex,s.period_from,s.period_to,s.programme,s.area_code,s.area_name,s.indicator_version from dash_snapshot s where s.tenant_id=? and s.snapshot_id=?",
            (rs, i) -> new Object[] { rs.getString(1), rs.getString(2), rs.getInt(3), rs.getString(4), rs.getString("st"), rs.getBoolean("ack"), rs.getInt("ex"),
                rs.getString("period_from") == null ? null : new Selection(rs.getString("period_from"), rs.getString("period_to"), rs.getString("programme"), rs.getString("area_code"), rs.getString("area_name")), rs.getString("indicator_version") }, p.scope().tenantId(), id);
        if (h.isEmpty()) throw new FoundationExceptions.Missing();
        List<FeedView> feeds = db.query("select source,last_received,freshness from dash_snapshot_feed where tenant_id=? and snapshot_id=? order by source",
            (rs, i) -> new FeedView(rs.getString(1), rs.getTimestamp(2) == null ? null : rs.getTimestamp(2).toInstant(), rs.getString(3)), p.scope().tenantId(), id);
        Map<String, String> fresh = new HashMap<>(); feeds.forEach(f -> fresh.put(f.source(), f.freshness()));
        List<FigureView> figs = db.query("select indicator_key,figure_value,status from dash_snapshot_figure where tenant_id=? and snapshot_id=? order by indicator_key",
            (rs, i) -> new FigureView(rs.getString(1), (Long) rs.getObject(2), rs.getString(3), source(rs.getString(1)), fresh.get(source(rs.getString(1)))), p.scope().tenantId(), id);
        Object[] r = h.getFirst();
        return new SnapshotView(id, (String) r[0], (String) r[1], (Integer) r[2], (String) r[3], (String) r[4], (Boolean) r[5], feeds.stream().anyMatch(f -> !f.freshness().equals("FRESH")), figs, feeds, (Integer) r[6], (Selection) r[7], (String) r[8]);
    }

    @Transactional(readOnly = true)
    public SnapshotView detail(Principal p, UUID id) { gate.require(p, "DASHBOARD_SNAPSHOT_READ", READ); return snapshot(p, id); }

    /** Every row, read page by page (reports and in-process callers); the web reads listPage. */
    @Transactional(readOnly = true)
    public List<SnapshotView> list(Principal p) { return Keyset.all((c, n) -> listPage(p, c, n)); }

    @Transactional(readOnly = true)
    public Keyset.Page<SnapshotView> listPage(Principal p, String cursor, Integer limit) { return listPage(p, ListFilter.NONE, cursor, limit); }

    /** The list narrowed by period, status and search; the filter only narrows what the caller may already read. */
    @Transactional(readOnly = true)
    public Keyset.Page<SnapshotView> listPage(Principal p, ListFilter filter, String cursor, Integer limit) {
        gate.require(p, "DASHBOARD_SNAPSHOT_LIST", READ);
        Keyset.Where w = Keyset.Where.start();
        if (filter.status() != null) w = w.and(STATE.replace("s.", "dash_snapshot.") + "=?", filter.status());
        if (filter.search() != null) w = w.and("position(? in lower(concat_ws(chr(10),dash_snapshot.definition_version,dash_snapshot.recipient_ref,dash_snapshot.programme,dash_snapshot.area_name)))>0", filter.search());
        return Keyset.filteredIds(db, "dash_snapshot", "snapshot_id", "created_at", "dash_snapshot.created_at", p.scope().tenantId(), filter, w, cursor, limit, id -> snapshot(p, id));
    }

    @Transactional
    public SnapshotView decide(Principal p, UUID id, String decision, String approvalRef, boolean acknowledgeLimits) {
        gate.require(p, "DASHBOARD_REVIEW", REVIEW);
        Check.in(decision, Set.of("APPROVE", "REJECT"), "decision"); Check.match(approvalRef, Check.REF, "approvalRef");
        SnapshotView s = snapshot(p, id);
        String target = decision.equals("APPROVE") ? "APPROVED" : "REJECTED";
        if (s.state().equals(target)) return s;
        if (!s.state().equals("DRAFT")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + s.state());
        if (p.actor().equals(s.generatedBy())) throw gate.reject(p, "DASHBOARD_REVIEW", "dash_snapshot", id.toString(), "national_dashboard", "SELF_REVIEW_SNAPSHOT");
        if (target.equals("APPROVED") && s.hasStaleOrSilentFeed() && !acknowledgeLimits) throw gate.reject(p, "DASHBOARD_REVIEW", "dash_snapshot", id.toString(), "national_dashboard", "STALE_NOT_ACKNOWLEDGED");
        if (target.equals("APPROVED")) requireCurrentThreshold(p, "DASHBOARD_REVIEW", s);
        db.update("insert into dash_snapshot_event(tenant_id,snapshot_id,state,limits_acknowledged,approval_ref,actor) values (?,?,?,?,?,?)", p.scope().tenantId(), id, target, acknowledgeLimits, approvalRef, p.actor());
        audit.record(p, "DASHBOARD_REVIEW", "dash_snapshot", id.toString(), "national_dashboard", target);
        return snapshot(p, id);
    }

    private void requireCurrentThreshold(Principal p, String action, SnapshotView s) {
        if (s.smallCellThreshold() < Settings.smallCountThreshold(db, p.scope().tenantId())) throw gate.reject(p, action, "dash_snapshot", s.snapshotId().toString(), "national_dashboard", "SMALL_COUNT_THRESHOLD_RAISED");
    }

    /** Releases exactly the approved, disclosure-controlled snapshot and records who took it. */
    @Transactional
    public SnapshotView export(Principal p, UUID id) {
        gate.require(p, "DASHBOARD_EXPORT", EXPORT);
        SnapshotView s = snapshot(p, id);
        if (!s.state().equals("APPROVED")) throw gate.reject(p, "DASHBOARD_EXPORT", "dash_snapshot", id.toString(), "national_dashboard", "NOT_APPROVED_FOR_EXPORT");
        requireCurrentThreshold(p, "DASHBOARD_EXPORT", s);
        db.update("insert into dash_export(tenant_id,snapshot_id,exported_by) values (?,?,?)", p.scope().tenantId(), id, p.actor());
        audit.record(p, "DASHBOARD_EXPORT", "dash_snapshot", id.toString(), "national_dashboard", "EXPORTED");
        return snapshot(p, id);
    }
}

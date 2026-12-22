package com.opeshealth.medisentria.reporting;

import com.opeshealth.medisentria.foundation.settings.Settings;
import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import com.opeshealth.medisentria.reporting.MapRules.Cell;
import com.opeshealth.medisentria.reporting.PopulationService.Denominator;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * MS-29 geospatial epidemiology. Workflow: select an approved (published) geography version and a period, compute authorised rates, apply disclosure, export an aggregated snapshot.
 * Invariants: only approved administrative areas are mapped and only aggregates are stored (a request for points, addresses or coordinates is refused, and there is no column to hold one);
 * the snapshot records the exact geography version it used and keeps its own copy of area codes and names, so boundary history is retained; numerators come only from facilities
 * that are active and linked to an area (an area with none is NOT_AVAILABLE, never zero); denominators come only from the approved population registry, and a missing one leaves
 * the rate UNDEFINED, never zero; small counts are suppressed (Disclosure) before anything is stored; an export is approved by a different person with step-up and is aggregate only.
 * Gap: no PostGIS and no boundary geometry; the choropleth is a table of areas, not a drawn polygon map. Complementary suppression across areas is not applied because no totals are published.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class MapService {
    static final Set<String> PURPOSE = Set.of("geospatial_analysis");
    public static final Gate.Requirement CREATE = Gate.Requirement.of(Set.of("geospatial_analyst"), PURPOSE, false);
    public static final Gate.Requirement DECIDE = Gate.Requirement.of(Set.of("report_reviewer"), PURPOSE, true);
    public static final Gate.Requirement EXPORT = Gate.Requirement.of(Set.of("geospatial_analyst"), PURPOSE, true);
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("geospatial_analyst", "report_reviewer", "epidemiologist", "privacy_officer"), PURPOSE, false);
    private static final Pattern CONDITION = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_.-]{0,79}");

    public record CreateCommand(UUID snapshotId, UUID geographyVersionId, String level, String indicatorRef, String conditionCode, LocalDate periodStart, LocalDate periodEnd) {}
    public record SnapshotView(UUID snapshotId, UUID geographyVersionId, String geographyAuthorityRef, LocalDate geographyEffectiveFrom, String level, String indicatorRef, String conditionCode,
                               LocalDate periodStart, LocalDate periodEnd, int populationYear, int smallCountThreshold, String definitionHash, String contentHash, long unmappedSignals, Instant sourceWatermark,
                               String freshness, String state, String createdBy, String decidedBy, List<Cell> cells) {}
    public record GeographyView(UUID versionId, String authorityRef, LocalDate effectiveFrom) {}
    public record Report(List<GeographyView> geographies, Map<String, Long> snapshotsByState, Map<String, Long> cellsByStatus, long snapshotsWithUnmappedSignals, int smallCountThreshold) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    private final PopulationService population;
    public MapService(JdbcTemplate db, Gate gate, AuditService audit, PopulationService population) { this.db = db; this.gate = gate; this.audit = audit; this.population = population; }

    private static final String STATE = "coalesce((select e.state from map_event e where e.tenant_id=x.tenant_id and e.snapshot_id=x.snapshot_id order by e.seq desc limit 1),'DRAFT')";

    private SnapshotView view(UUID t, UUID id) {
        var h = db.query("select x.geography_version_id,x.geography_authority_ref,x.geography_effective_from,x.area_level,x.indicator_ref,x.condition_code,x.period_start,x.period_end,x.population_year,x.small_count_threshold,x.definition_hash,"
            + "x.unmapped_signals,x.source_watermark,x.created_by," + STATE + " as st,(select e.actor from map_event e where e.tenant_id=x.tenant_id and e.snapshot_id=x.snapshot_id and e.state in ('APPROVED','REJECTED') limit 1) as decider from map_snapshot x where x.tenant_id=? and x.snapshot_id=?",
            (rs, i) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2), rs.getDate(3).toLocalDate(), rs.getString(4), rs.getString(5), rs.getString(6), rs.getDate(7).toLocalDate(), rs.getDate(8).toLocalDate(), rs.getInt(9), rs.getInt(10),
                rs.getString(11), rs.getLong(12), rs.getTimestamp(13) == null ? null : rs.getTimestamp(13).toInstant(), rs.getString(14), rs.getString("st"), rs.getString("decider") }, t, id);
        if (h.isEmpty()) throw new FoundationExceptions.Missing();
        Object[] r = h.getFirst();
        List<Cell> cells = db.query("select area_code,area_name,numerator,denominator,denominator_ref,rate_per_100k,reporting_facilities,status from map_cell where tenant_id=? and snapshot_id=? order by area_code",
            (rs, i) -> new Cell(rs.getString(1), rs.getString(2), (Long) rs.getObject(3), (Long) rs.getObject(4), rs.getObject(5, UUID.class), rs.getBigDecimal(6), rs.getInt(7), rs.getString(8)), t, id);
        StringBuilder canon = new StringBuilder((String) r[10]);
        for (Cell c : cells) canon.append('|').append(c.areaCode()).append(':').append(c.numerator()).append(':').append(c.denominator()).append(':').append(c.ratePer100k() == null ? null : c.ratePer100k().toPlainString()).append(':').append(c.status());
        return new SnapshotView(id, (UUID) r[0], (String) r[1], (LocalDate) r[2], (String) r[3], (String) r[4], (String) r[5], (LocalDate) r[6], (LocalDate) r[7], (Integer) r[8], (Integer) r[9], (String) r[10],
            ExportService.sha256(canon.toString()), (Long) r[11], (Instant) r[12], Disclosure.freshness((Instant) r[12], Instant.now(), Settings.feedStaleAfter(db, t)), (String) r[14], (String) r[13], (String) r[15], cells);
    }

    private static boolean same(SnapshotView v, CreateCommand c) {
        return v.level().equals(c.level()) && v.indicatorRef().equals(c.indicatorRef()) && Objects.equals(v.conditionCode(), c.conditionCode()) && v.periodStart().equals(c.periodStart()) && v.periodEnd().equals(c.periodEnd())
            && (c.geographyVersionId() == null || c.geographyVersionId().equals(v.geographyVersionId()));
    }

    /** Computes a snapshot of rates by approved area. Idempotent on the client-supplied id. */
    @Transactional
    public SnapshotView create(Principal p, CreateCommand c) {
        gate.require(p, "MAP_CREATE", CREATE);
        Check.required(c.snapshotId(), "snapshotId"); Check.required(c.periodStart(), "periodStart"); Check.required(c.periodEnd(), "periodEnd");
        if (c.level() != null && MapRules.PRECISE_LEVELS.contains(c.level().toUpperCase(Locale.ROOT))) throw gate.reject(p, "MAP_CREATE", "map_snapshot", c.snapshotId().toString(), "geospatial_analysis", "PRECISE_LOCATION_NOT_ALLOWED");
        Check.in(c.level(), MapRules.LEVELS, "level"); Check.in(c.indicatorRef(), MapRules.INDICATORS, "indicatorRef");
        if (c.conditionCode() != null) Check.match(c.conditionCode(), CONDITION, "conditionCode");
        if (c.periodEnd().isBefore(c.periodStart()) || c.periodEnd().isAfter(c.periodStart().plusDays(366))) throw new IllegalArgumentException("Invalid period");
        UUID t = p.scope().tenantId();
        if (db.queryForObject("select count(*) from map_snapshot where tenant_id=? and snapshot_id=?", Long.class, t, c.snapshotId()) > 0) {
            SnapshotView old = view(t, c.snapshotId());
            if (same(old, c)) return old;
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        // Approved geography: an explicit version must be published and in force for the period; otherwise the latest published one in force at the period end.
        UUID gv = c.geographyVersionId();
        if (gv != null) {
            var found = db.query("select effective_from from geography_version where tenant_id=? and version_id=?", (rs, i) -> rs.getDate(1).toLocalDate(), t, gv);
            if (found.isEmpty()) throw new FoundationExceptions.Missing();
            if (db.queryForObject("select count(*) from geography_event where tenant_id=? and version_id=? and state='PUBLISHED'", Long.class, t, gv) == 0) throw gate.reject(p, "MAP_CREATE", "map_snapshot", c.snapshotId().toString(), "geospatial_analysis", "GEOGRAPHY_NOT_PUBLISHED");
            if (found.getFirst().isAfter(c.periodEnd())) throw gate.reject(p, "MAP_CREATE", "map_snapshot", c.snapshotId().toString(), "geospatial_analysis", "GEOGRAPHY_NOT_IN_FORCE_FOR_PERIOD");
        } else {
            var latest = db.query("select v.version_id from geography_version v where v.tenant_id=? and v.effective_from<=? and exists(select 1 from geography_event e where e.tenant_id=v.tenant_id and e.version_id=v.version_id and e.state='PUBLISHED') order by v.effective_from desc, v.imported_at desc limit 1",
                (rs, i) -> rs.getObject(1, UUID.class), t, java.sql.Date.valueOf(c.periodEnd()));
            if (latest.isEmpty()) throw gate.reject(p, "MAP_CREATE", "map_snapshot", c.snapshotId().toString(), "geospatial_analysis", "NO_PUBLISHED_GEOGRAPHY");
            gv = latest.getFirst();
        }
        var gh = db.queryForObject("select authority_ref,effective_from from geography_version where tenant_id=? and version_id=?", (rs, i) -> new Object[] { rs.getString(1), rs.getDate(2).toLocalDate() }, t, gv);
        Map<String, String> level = new LinkedHashMap<>(), parent = new HashMap<>(), name = new HashMap<>();
        java.sql.Date end = java.sql.Date.valueOf(c.periodEnd());
        db.query("select code,level,name,parent_code from geography_unit where tenant_id=? and version_id=? and valid_from<=? and (valid_to is null or valid_to>?) order by code",
            rs -> { level.put(rs.getString(1), rs.getString(2)); name.put(rs.getString(1), rs.getString(3)); if (rs.getString(4) != null) parent.put(rs.getString(1), rs.getString(4)); }, t, gv, end, end);
        Map<String, String> areaOf = MapRules.ancestorAtLevel(parent, level, c.level());

        // Numerators: classified case signals in the period, by the area of the (active) facility that reported them. Only data that truly has an area is used.
        boolean configured = db.queryForObject("select count(*) from case_policy c where c.tenant_id=? and exists(select 1 from case_policy_event e where e.tenant_id=c.tenant_id and e.policy_id=c.policy_id and e.state='APPROVED')", Long.class, t) > 0;
        Map<UUID, String> facilityGeo = new HashMap<>();
        db.query("select s.facility_ref,s.geography_code from facility_submission s where s.tenant_id=? and s.revision=(select max(x.revision) from facility_submission x where x.tenant_id=s.tenant_id and x.facility_ref=s.facility_ref)"
            + " and (select e.state from facility_event e where e.tenant_id=s.tenant_id and e.facility_ref=s.facility_ref order by e.seq desc limit 1)='ACTIVATED'",
            rs -> { facilityGeo.put(rs.getObject(1, UUID.class), rs.getString(2)); }, t);
        Map<String, Integer> facilities = new HashMap<>();
        facilityGeo.values().forEach(g -> { String a = areaOf.get(g); if (a != null) facilities.merge(a, 1, Integer::sum); });
        Map<String, Long> counts = new HashMap<>();
        long[] unmapped = { 0 };
        String cond = c.conditionCode() == null ? "" : " and c.condition_code=?";
        List<Object> args = new ArrayList<>(List.of(t, Timestamp.from(c.periodStart().atStartOfDay(java.time.ZoneId.systemDefault()).toInstant()), Timestamp.from(c.periodEnd().plusDays(1).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant())));
        if (c.conditionCode() != null) args.add(c.conditionCode());
        db.query("select c.facility_id,count(*) from case_signal c where c.tenant_id=? and c.event_time>=? and c.event_time<? and (select e.state from case_signal_event e where e.tenant_id=c.tenant_id and e.signal_id=c.signal_id order by e.seq desc limit 1)='CLASSIFIED'"
            + cond + " group by c.facility_id", rs -> {
                String a = areaOf.get(facilityGeo.get(rs.getObject(1, UUID.class)));
                if (a == null) unmapped[0] += rs.getLong(2); else counts.merge(a, rs.getLong(2), Long::sum);
            }, args.toArray());
        var wm = db.queryForObject("select max(ingested_at) from case_signal where tenant_id=?", Timestamp.class, t);

        int year = c.periodEnd().getYear(), threshold = Settings.smallCountThreshold(db, t);
        List<Cell> cells = new ArrayList<>();
        for (var e : level.entrySet()) {
            if (!e.getValue().equals(c.level())) continue;
            String code = e.getKey();
            int f = facilities.getOrDefault(code, 0);
            Denominator d = population.approvedDenominator(p.scope(), code, "all", "all", year);
            cells.add(MapRules.cell(code, name.get(code), configured && f > 0 ? counts.getOrDefault(code, 0L) : null, f, d == null ? null : d.population(), d == null ? null : d.versionId(), threshold));
        }
        String hash = ExportService.sha256(String.join("|", c.indicatorRef(), String.valueOf(c.conditionCode()), c.level(), gv.toString(), "year=" + year, "threshold=" + threshold, "per=" + MapRules.PER));
        db.update("insert into map_snapshot(tenant_id,snapshot_id,geography_version_id,geography_authority_ref,geography_effective_from,area_level,indicator_ref,condition_code,period_start,period_end,population_year,small_count_threshold,definition_hash,unmapped_signals,source_watermark,created_by)"
            + " values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)", t, c.snapshotId(), gv, gh[0], java.sql.Date.valueOf((LocalDate) gh[1]), c.level(), c.indicatorRef(), c.conditionCode(), java.sql.Date.valueOf(c.periodStart()), end, year, threshold, hash, unmapped[0], wm, p.actor());
        for (Cell x : cells) db.update("insert into map_cell(tenant_id,snapshot_id,area_code,area_name,numerator,denominator,denominator_ref,rate_per_100k,reporting_facilities,status) values (?,?,?,?,?,?,?,?,?,?)",
            t, c.snapshotId(), x.areaCode(), x.areaName(), x.numerator(), x.denominator(), x.denominatorRef(), x.ratePer100k(), x.reportingFacilities(), x.status());
        audit.record(p, "MAP_CREATE", "map_snapshot", c.snapshotId().toString(), "geospatial_analysis", "level=" + c.level() + ",areas=" + cells.size());
        return view(t, c.snapshotId());
    }

    @Transactional
    public SnapshotView decide(Principal p, UUID id, String decision, String approvalRef) {
        gate.require(p, "MAP_DECIDE", DECIDE);
        Check.in(decision, Set.of("APPROVE", "REJECT"), "decision"); Check.match(approvalRef, Check.REF, "approvalRef");
        UUID t = p.scope().tenantId();
        SnapshotView x = view(t, id);
        String target = decision.equals("APPROVE") ? "APPROVED" : "REJECTED";
        if (x.state().equals(target) || (target.equals("APPROVED") && x.state().equals("EXPORTED"))) return x;
        if (!x.state().equals("DRAFT")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + x.state());
        if (p.actor().equals(x.createdBy())) throw gate.reject(p, "MAP_DECIDE", "map_snapshot", id.toString(), "geospatial_analysis", "SELF_REVIEW_MAP");
        if (target.equals("APPROVED")) requireCurrentThreshold(p, "MAP_DECIDE", t, x);
        db.update("insert into map_event(tenant_id,snapshot_id,state,reference,actor) values (?,?,?,?,?)", t, id, target, approvalRef, p.actor());
        audit.record(p, "MAP_DECIDE", "map_snapshot", id.toString(), "geospatial_analysis", target);
        return view(t, id);
    }

    private void requireCurrentThreshold(Principal p, String action, UUID t, SnapshotView x) {
        if (x.smallCountThreshold() < Settings.smallCountThreshold(db, t)) throw gate.reject(p, action, "map_snapshot", x.snapshotId().toString(), "geospatial_analysis", "SMALL_COUNT_THRESHOLD_RAISED");
    }

    /** Releases the aggregated, disclosure-controlled snapshot for a recipient. Only an approved snapshot can leave; the recipient reference is recorded. */
    @Transactional
    public SnapshotView export(Principal p, UUID id, String recipientRef) {
        gate.require(p, "MAP_EXPORT", EXPORT);
        Check.match(recipientRef, Check.REF, "recipientRef");
        UUID t = p.scope().tenantId();
        SnapshotView x = view(t, id);
        if (x.state().equals("EXPORTED")) return x;
        if (!x.state().equals("APPROVED")) throw gate.reject(p, "MAP_EXPORT", "map_snapshot", id.toString(), "geospatial_analysis", "NOT_APPROVED_FOR_MAP_EXPORT");
        requireCurrentThreshold(p, "MAP_EXPORT", t, x);
        db.update("insert into map_event(tenant_id,snapshot_id,state,reference,actor) values (?,?,'EXPORTED',?,?)", t, id, recipientRef, p.actor());
        audit.record(p, "MAP_EXPORT", "map_snapshot", id.toString(), "geospatial_analysis", "recipient=" + recipientRef);
        return view(t, id);
    }

    @Transactional(readOnly = true)
    public SnapshotView detail(Principal p, UUID id) { gate.require(p, "MAP_READ", READ); return view(p.scope().tenantId(), id); }

    /** Every row, read page by page (reports and in-process callers); the web reads listPage. */
    @Transactional(readOnly = true)
    public List<SnapshotView> list(Principal p) { return Keyset.all((c, n) -> listPage(p, c, n)); }

    @Transactional(readOnly = true)
    public Keyset.Page<SnapshotView> listPage(Principal p, String cursor, Integer limit) {
        gate.require(p, "MAP_LIST", READ);
        UUID t = p.scope().tenantId();
        return Keyset.ofIds(db, "map_snapshot", "snapshot_id", "created_at", "", t, new Object[0], cursor, limit, i -> view(t, i));
    }

    @Transactional(readOnly = true)
    public Report report(Principal p) {
        gate.require(p, "MAP_REPORT", READ);
        UUID t = p.scope().tenantId();
        var geos = db.query("select v.version_id,v.authority_ref,v.effective_from from geography_version v where v.tenant_id=? and exists(select 1 from geography_event e where e.tenant_id=v.tenant_id and e.version_id=v.version_id and e.state='PUBLISHED') order by v.effective_from desc",
            (rs, i) -> new GeographyView(rs.getObject(1, UUID.class), rs.getString(2), rs.getDate(3).toLocalDate()), t);
        Map<String, Long> byState = new TreeMap<>(), byStatus = new TreeMap<>();
        db.query("select " + STATE + " as st,count(*) from map_snapshot x where x.tenant_id=? group by 1", rs -> { byState.put(rs.getString(1), rs.getLong(2)); }, t);
        db.query("select status,count(*) from map_cell where tenant_id=? group by 1", rs -> { byStatus.put(rs.getString(1), rs.getLong(2)); }, t);
        long unmapped = db.queryForObject("select count(*) from map_snapshot where tenant_id=? and unmapped_signals>0", Long.class, t);
        return new Report(geos, byState, byStatus, unmapped, Settings.smallCountThreshold(db, t));
    }
}

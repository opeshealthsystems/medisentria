package com.opeshealth.medisentria.logistics;

import com.opeshealth.medisentria.foundation.settings.Settings;
import com.opeshealth.medisentria.foundation.settings.Setting;
import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * MS-27 medical commodity monitoring. Workflow: receive authoritative stock and lot snapshots, normalise approved units, flag stale, stockout and expiry, request redistribution and reconcile the
 * source receipt. Invariants: no shadow stock ledger (the latest source snapshot per product/lot/location is shown, nothing is computed from movements; a source version must increase); approved
 * unit conversions only (proposed by one person, approved with step-up by a different one; a snapshot in an unapproved unit is stored and not counted); missing is not zero (days of stock and
 * medians are null without data; activated facilities that never reported are counted separately). Redistribution is a request answered by someone other than the requester; the receipt is
 * compared with the requested quantity and a difference is a discrepancy. Reuses the facility registry (CORE-03) for destination checks and reporting coverage. No financial transactions.
 * Gap: tenant-wide scope only; snapshots arrive through this API (no source system connector).
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class CommodityService {
    static final String PURPOSE_NAME = "commodity_monitoring";
    static final Set<String> PURPOSE = Set.of(PURPOSE_NAME);
    public static final Gate.Requirement OFFICER = Gate.Requirement.of(Set.of("logistics_officer"), PURPOSE, false);
    public static final Gate.Requirement PHARMACIST = Gate.Requirement.of(Set.of("pharmacist"), PURPOSE, false);
    public static final Gate.Requirement APPROVE = Gate.Requirement.of(Set.of("pharmacist"), PURPOSE, true);
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("logistics_officer", "pharmacist", "report_reviewer"), PURPOSE, false);
    private static final Pattern FACILITY = Pattern.compile("facility:([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})");
    private static final Pattern UNIT = Pattern.compile("[A-Za-z0-9_]{1,30}");

    public record ConversionView(UUID conversionId, String productCode, String fromUnit, String baseUnit, BigDecimal factor, String proposedBy, String state, String approvedBy, String approvalRef) {}
    public record SnapshotView(UUID snapshotId, String productCode, String lotRef, String locationRef, BigDecimal quantity, String unit, Instant observedAt, long sourceVersion, LocalDate expiryDate,
        BigDecimal avgDailyUse, String normalization, BigDecimal baseQuantity, String baseUnit, Long daysOfStock, String status, String health, String receivedBy, Instant receivedAt, boolean current) {}
    public record RedistributionView(UUID requestId, UUID snapshotId, String productCode, String lotRef, String fromLocationRef, String toLocationRef, BigDecimal baseQuantity, String baseUnit, String reasonCode,
        String requestedBy, Instant requestedAt, String state, String responseRef, String respondedBy, String receiptRef, BigDecimal receivedBaseQuantity, String receivedBy) {}
    public record Detail(SnapshotView snapshot, List<SnapshotView> history, List<SnapshotView> lotsAtLocation, List<RedistributionView> redistributions) {}
    public record Page(List<SnapshotView> items, Integer nextCursor, Instant sourceWatermark) {}
    public record Report(String definitionVersion, Instant sourceWatermark, LocalDate periodStart, LocalDate periodEnd, long positions, long counted, long unitNotApproved, long stale, long stockouts,
        long expired, long expiryRisk, long understock, long overstock, long daysOfStockUnknown, Long medianDaysOfStock, long activeFacilities, long activeFacilitiesNotReporting,
        long redistributionsOpen, long redistributionsReconciled, long redistributionsDiscrepancy) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    private final List<CommoditySourceConnector> connectors;
    public static final String SOURCE_CONTRACT = "commodity-stock-source-v1";
    public record PullView(UUID runId, String sourceRef, String contractVersion, String outcome, int received, int unchanged, int stale, int refused, String actor, Instant at) {}
    public CommodityService(JdbcTemplate db, Gate gate, AuditService audit, List<CommoditySourceConnector> connectors) { this.db = db; this.gate = gate; this.audit = audit; this.connectors = connectors; }

    /**
     * Pulls the current positions from an authoritative stock source through its secured contract connector. Every record goes through the same ingest rules as a
     * single snapshot (newer source version only, unapproved units stored but not counted); the run records how many were received, already held, stale or refused.
     * A source that cannot be reached is recorded as UNAVAILABLE and changes nothing: missing is never zero. A source without a configured connector is refused.
     * Snapshot ids are derived from source, product, lot, location and source version, so pulling the same source again never stores a position twice.
     */
    @Transactional
    public PullView pull(Principal p, UUID runId, String sourceRef) {
        gate.require(p, "COMMODITY_SOURCE_PULL", OFFICER);
        Check.required(runId, "runId"); Check.match(sourceRef, Check.REF, "sourceRef");
        UUID t = p.scope().tenantId();
        var prior = pullRow(t, runId);
        if (prior.isPresent()) { if (prior.get().sourceRef().equals(sourceRef)) return prior.get(); throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        CommoditySourceConnector c = connectors.stream().filter(x -> x.supports(sourceRef)).findFirst()
            .orElseThrow(() -> gate.reject(p, "COMMODITY_SOURCE_PULL", "cm_source_pull", runId.toString(), PURPOSE_NAME, "COMMODITY_SOURCE_NOT_CONFIGURED"));
        List<CommoditySourceConnector.SourceRecord> records;
        try { records = c.fetch(sourceRef, SOURCE_CONTRACT); } catch (RuntimeException e) { records = null; }
        int received = 0, unchanged = 0, stale = 0, refused = 0;
        if (records != null) for (var r : records) {
            UUID sid = UUID.nameUUIDFromBytes(("cm-source|" + t + "|" + sourceRef + "|" + r.productCode() + "|" + r.lotRef() + "|" + r.locationRef() + "|" + r.sourceVersion()).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            boolean held = !db.queryForList("select 1 from cm_snapshot where tenant_id=? and snapshot_id=?", Integer.class, t, sid).isEmpty();
            try {
                receive(p, sid, r.productCode(), r.lotRef(), r.locationRef(), r.quantity(), r.unit(), r.observedAt(), r.sourceVersion(), r.expiryDate(), r.avgDailyUse());
                if (held) unchanged++; else received++;
            } catch (FoundationExceptions.Conflict e) {
                if ("STALE_SOURCE_VERSION".equals(e.getMessage())) stale++; else refused++;
            } catch (FoundationExceptions.Rejected | IllegalArgumentException e) { refused++; }
        }
        String outcome = records == null ? "UNAVAILABLE" : "COMPLETED";
        db.update("insert into cm_source_pull(tenant_id,run_id,source_ref,contract_version,outcome,received,unchanged,stale,refused,actor) values (?,?,?,?,?,?,?,?,?,?)",
            t, runId, sourceRef, SOURCE_CONTRACT, outcome, received, unchanged, stale, refused, p.actor());
        audit.record(p, "COMMODITY_SOURCE_PULL", "cm_source_pull", runId.toString(), PURPOSE_NAME, outcome);
        return pullRow(t, runId).orElseThrow();
    }

    /** Every source pull (most recent first), read page by page; the web reads pullsPage. */
    @Transactional
    public List<PullView> pulls(Principal p) { return Keyset.all((c, n) -> pullsPage(p, c, n)); }

    @Transactional
    public Keyset.Page<PullView> pullsPage(Principal p, String cursor, Integer limit) {
        gate.require(p, "COMMODITY_SOURCE_PULL_LIST", OFFICER);
        Long after = Keyset.afterSeq(cursor);
        int size = Keyset.size(limit);
        var rows = db.query(PULL_SQL + " and (?::bigint is null or seq < ?) order by seq desc limit ?", (rs, n) -> new Seq<>(pullOf(rs), rs.getLong("seq")), p.scope().tenantId(), after, after, size + 1);
        var pg = Keyset.seqPage(rows, size, Seq::seq);
        return new Keyset.Page<>(pg.items().stream().map(Seq::item).toList(), pg.nextCursor());
    }

    private static final String PULL_SQL = "select run_id,source_ref,contract_version,outcome,received,unchanged,stale,refused,actor,occurred_at,seq from cm_source_pull where tenant_id=?";
    private static PullView pullOf(ResultSet rs) throws SQLException {
        return new PullView(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getInt(5), rs.getInt(6), rs.getInt(7), rs.getInt(8), rs.getString(9), rs.getTimestamp(10).toInstant());
    }
    private Optional<PullView> pullRow(UUID t, UUID runId) { return db.query(PULL_SQL + " and run_id=?", (rs, n) -> pullOf(rs), t, runId).stream().findFirst(); }

    private static boolean same(BigDecimal a, BigDecimal b) { return a == null ? b == null : b != null && a.compareTo(b) == 0; }
    private static Instant micros(Instant i) { return i.truncatedTo(ChronoUnit.MICROS); }

    // ---- unit conversions --------------------------------------------------------------------------------------------------------------------------------------------------------

    @Transactional
    public ConversionView proposeConversion(Principal p, UUID conversionId, String productCode, String fromUnit, String baseUnit, BigDecimal factor) {
        gate.require(p, "COMMODITY_CONVERSION_PROPOSE", OFFICER);
        Check.required(conversionId, "conversionId"); Check.match(productCode, Check.CODE, "productCode"); Check.match(fromUnit, UNIT, "fromUnit"); Check.match(baseUnit, UNIT, "baseUnit"); Check.required(factor, "factor");
        if (factor.signum() <= 0 || factor.compareTo(BigDecimal.valueOf(1_000_000)) > 0) throw new IllegalArgumentException("Invalid factor");
        UUID t = p.scope().tenantId();
        var prior = db.query("select product_code,from_unit,base_unit,factor from cm_conversion where tenant_id=? and conversion_id=?", (rs, n) -> new Object[] { rs.getString(1), rs.getString(2), rs.getString(3), rs.getBigDecimal(4) }, t, conversionId);
        if (!prior.isEmpty()) {
            Object[] o = prior.getFirst();
            if (o[0].equals(productCode) && o[1].equals(fromUnit) && o[2].equals(baseUnit) && same((BigDecimal) o[3], factor)) return conversion(p, conversionId);
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        if (!db.queryForList("select 1 from cm_conversion where tenant_id=? and product_code=? and from_unit=? and base_unit=? and factor=?", Integer.class, t, productCode, fromUnit, baseUnit, factor).isEmpty())
            throw new FoundationExceptions.Conflict("COMMODITY_CONVERSION_EXISTS");
        db.update("insert into cm_conversion(tenant_id,conversion_id,product_code,from_unit,base_unit,factor,proposed_by) values (?,?,?,?,?,?,?)", t, conversionId, productCode, fromUnit, baseUnit, factor, p.actor());
        audit.record(p, "COMMODITY_CONVERSION_PROPOSE", "cm_conversion", conversionId.toString(), PURPOSE_NAME, "PROPOSED");
        return conversion(p, conversionId);
    }

    @Transactional
    public ConversionView decideConversion(Principal p, UUID conversionId, String decision, String approvalRef) {
        gate.require(p, "COMMODITY_CONVERSION_DECIDE", APPROVE);
        Check.required(conversionId, "conversionId"); Check.in(decision, Set.of("APPROVE", "REJECT"), "decision"); Check.match(approvalRef, Check.REF, "approvalRef");
        ConversionView v = conversion(p, conversionId);
        String target = decision.equals("APPROVE") ? "APPROVED" : "REJECTED";
        if (v.state().equals(target)) return v;
        if (!v.state().equals("PROPOSED")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + v.state());
        if (p.actor().equals(v.proposedBy())) throw gate.reject(p, "COMMODITY_CONVERSION_DECIDE", "cm_conversion", conversionId.toString(), PURPOSE_NAME, "COMMODITY_PROPOSER_CANNOT_APPROVE");
        // Serialise approvals per tenant, product and source unit so two different conversions for the same unit cannot both be approved concurrently.
        if (target.equals("APPROVED")) db.queryForObject("select pg_advisory_xact_lock(hashtextextended(?,0))::text", String.class, "cm_conversion:" + p.scope().tenantId() + ":" + v.productCode() + ":" + v.fromUnit());
        if (target.equals("APPROVED") && !db.queryForList("select 1 from cm_conversion c join cm_conversion_decision d on d.tenant_id=c.tenant_id and d.conversion_id=c.conversion_id and d.decision='APPROVED' where c.tenant_id=? and c.product_code=? and c.from_unit=?",
            Integer.class, p.scope().tenantId(), v.productCode(), v.fromUnit()).isEmpty())
            throw new FoundationExceptions.Conflict("COMMODITY_CONVERSION_ALREADY_APPROVED");
        db.update("insert into cm_conversion_decision(tenant_id,conversion_id,decision,approval_ref,actor) values (?,?,?,?,?)", p.scope().tenantId(), conversionId, target, approvalRef, p.actor());
        audit.record(p, "COMMODITY_CONVERSION_DECIDE", "cm_conversion", conversionId.toString(), PURPOSE_NAME, target);
        return conversion(p, conversionId);
    }

    private ConversionView conversion(Principal p, UUID id) {
        var r = db.query("select c.product_code,c.from_unit,c.base_unit,c.factor,c.proposed_by,d.decision,d.actor,d.approval_ref from cm_conversion c left join cm_conversion_decision d on d.tenant_id=c.tenant_id and d.conversion_id=c.conversion_id where c.tenant_id=? and c.conversion_id=?",
            (rs, n) -> new ConversionView(id, rs.getString(1), rs.getString(2), rs.getString(3), rs.getBigDecimal(4), rs.getString(5), rs.getString(6) == null ? "PROPOSED" : rs.getString(6), rs.getString(7), rs.getString(8)), p.scope().tenantId(), id);
        if (r.isEmpty()) throw new FoundationExceptions.Missing();
        return r.getFirst();
    }

    /** Every conversion, read page by page; the web reads conversionsPage. */
    @Transactional
    public List<ConversionView> conversions(Principal p) { return Keyset.all((c, n) -> conversionsPage(p, c, n)); }

    private record Seq<T>(T item, long seq) {}

    @Transactional
    public Keyset.Page<ConversionView> conversionsPage(Principal p, String cursor, Integer limit) {
        gate.requireScoped(p, "COMMODITY_LIST", READ); // approved unit conversions are tenant reference data, visible to facility-scoped readers too
        Long after = Keyset.afterSeq(cursor);
        int size = Keyset.size(limit);
        var rows = db.query("select conversion_id, seq from cm_conversion where tenant_id=? and (?::bigint is null or seq < ?) order by seq desc limit ?",
            (rs, n) -> new Seq<>(rs.getObject(1, UUID.class), rs.getLong(2)), p.scope().tenantId(), after, after, size + 1);
        var pg = Keyset.seqPage(rows, size, Seq::seq);
        return new Keyset.Page<>(pg.items().stream().map(r -> conversion(p, r.item())).toList(), pg.nextCursor());
    }

    // ---- snapshots ---------------------------------------------------------------------------------------------------------------------------------------------------------------

    private static final String SNAP_COLS = "s.snapshot_id,s.product_code,s.lot_ref,s.location_ref,s.quantity,s.unit,s.observed_at,s.source_version,s.expiry_date,s.avg_daily_use,s.normalization,s.base_quantity,s.base_unit,s.received_by,s.received_at,"
        + "not exists (select 1 from cm_snapshot n where n.tenant_id=s.tenant_id and n.product_code=s.product_code and n.lot_ref=s.lot_ref and n.location_ref=s.location_ref and n.source_version>s.source_version)";
    private CommodityRules.Limits limits(UUID t) {
        return new CommodityRules.Limits(Settings.value(db, t, Setting.STOCK_STALE_DAYS), Settings.value(db, t, Setting.EXPIRY_RISK_DAYS),
            Settings.value(db, t, Setting.MIN_DAYS_OF_STOCK), Settings.value(db, t, Setting.MAX_DAYS_OF_STOCK));
    }
    private static SnapshotView snapRow(ResultSet rs, Instant now, CommodityRules.Limits limits) throws SQLException {
        BigDecimal base = rs.getBigDecimal(12), use = rs.getBigDecimal(10);
        Instant observed = rs.getTimestamp(7).toInstant();
        LocalDate expiry = rs.getDate(9) == null ? null : rs.getDate(9).toLocalDate();
        Long dos = CommodityRules.daysOfStock(base, use);
        String norm = rs.getString(11);
        return new SnapshotView(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getBigDecimal(5), rs.getString(6), observed, rs.getLong(8), expiry, use, norm, base, rs.getString(13),
            dos, CommodityRules.status(norm, base, observed, expiry, dos, now, limits), CommodityRules.NORMALIZED.equals(norm) ? CommodityRules.health(dos, limits) : CommodityRules.UNKNOWN, rs.getString(14), rs.getTimestamp(15).toInstant(), rs.getBoolean(16));
    }
    private SnapshotView snapshot(Principal p, UUID id) {
        Instant now = Instant.now();
        var limits = limits(p.scope().tenantId());
        var r = db.query("select " + SNAP_COLS + " from cm_snapshot s where s.tenant_id=? and s.snapshot_id=?", (rs, n) -> snapRow(rs, now, limits), p.scope().tenantId(), id);
        if (r.isEmpty()) throw new FoundationExceptions.Missing();
        return r.getFirst();
    }

    /** Receives one source snapshot. The source version must be newer than the stored one for that product, lot and location; it replaces nothing and is never summed. */
    @Transactional
    public SnapshotView receive(Principal p, UUID snapshotId, String productCode, String lotRef, String locationRef, BigDecimal quantity, String unit, Instant observedAt, long sourceVersion,
                                LocalDate expiryDate, BigDecimal avgDailyUse) {
        String[] scope = locations(gate.requireScoped(p, "COMMODITY_INGEST", OFFICER));
        Check.required(snapshotId, "snapshotId"); Check.match(productCode, Check.CODE, "productCode"); Check.match(lotRef, Check.OPAQUE, "lotRef"); Check.match(locationRef, Check.OPAQUE, "locationRef");
        if (scope != null && !Arrays.asList(scope).contains(locationRef)) throw gate.reject(p, "COMMODITY_INGEST", "cm_snapshot", snapshotId.toString(), PURPOSE_NAME, "FACILITY_OUT_OF_SCOPE");
        Check.required(quantity, "quantity"); Check.match(unit, UNIT, "unit"); Check.required(observedAt, "observedAt");
        if (quantity.signum() < 0) throw new IllegalArgumentException("Invalid quantity");
        if (avgDailyUse != null && avgDailyUse.signum() < 0) throw new IllegalArgumentException("Invalid avgDailyUse");
        if (sourceVersion < 1) throw new IllegalArgumentException("Invalid sourceVersion");
        if (observedAt.isAfter(Instant.now().plus(5, ChronoUnit.MINUTES))) throw new IllegalArgumentException("Invalid observedAt");
        UUID t = p.scope().tenantId();
        var prior = db.query("select product_code,lot_ref,location_ref,quantity,unit,observed_at,source_version,expiry_date,avg_daily_use from cm_snapshot where tenant_id=? and snapshot_id=?",
            (rs, n) -> new Object[] { rs.getString(1), rs.getString(2), rs.getString(3), rs.getBigDecimal(4), rs.getString(5), rs.getTimestamp(6).toInstant(), rs.getLong(7), rs.getDate(8) == null ? null : rs.getDate(8).toLocalDate(), rs.getBigDecimal(9) }, t, snapshotId);
        if (!prior.isEmpty()) {
            Object[] o = prior.getFirst();
            if (o[0].equals(productCode) && o[1].equals(lotRef) && o[2].equals(locationRef) && same((BigDecimal) o[3], quantity) && o[4].equals(unit) && o[5].equals(micros(observedAt)) && (long) o[6] == sourceVersion
                && Objects.equals(o[7], expiryDate) && same((BigDecimal) o[8], avgDailyUse)) return snapshot(p, snapshotId);
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        Long latest = db.queryForObject("select max(source_version) from cm_snapshot where tenant_id=? and product_code=? and lot_ref=? and location_ref=?", Long.class, t, productCode, lotRef, locationRef);
        if (latest != null && sourceVersion <= latest) throw new FoundationExceptions.Conflict("STALE_SOURCE_VERSION");
        var conv = db.query("select c.conversion_id,c.base_unit,c.factor from cm_conversion c join cm_conversion_decision d on d.tenant_id=c.tenant_id and d.conversion_id=c.conversion_id and d.decision='APPROVED' where c.tenant_id=? and c.product_code=? and c.from_unit=? order by d.seq limit 1",
            (rs, n) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2), rs.getBigDecimal(3) }, t, productCode, unit);
        UUID convId = conv.isEmpty() ? null : (UUID) conv.getFirst()[0];
        String baseUnit = conv.isEmpty() ? null : (String) conv.getFirst()[1];
        BigDecimal base = conv.isEmpty() ? null : CommodityRules.normalize(quantity, (BigDecimal) conv.getFirst()[2]);
        String norm = conv.isEmpty() ? CommodityRules.UNIT_NOT_APPROVED : CommodityRules.NORMALIZED;
        db.update("insert into cm_snapshot(tenant_id,snapshot_id,product_code,lot_ref,location_ref,quantity,unit,observed_at,source_version,expiry_date,avg_daily_use,conversion_id,base_quantity,base_unit,normalization,received_by) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
            t, snapshotId, productCode, lotRef, locationRef, quantity, unit, Timestamp.from(micros(observedAt)), sourceVersion, expiryDate, avgDailyUse, convId, base, baseUnit, norm, p.actor());
        audit.record(p, "COMMODITY_INGEST", "cm_snapshot", snapshotId.toString(), PURPOSE_NAME, norm);
        return snapshot(p, snapshotId);
    }

    /** Current positions (latest source version per product, lot and location) filtered by status, search and observation period, with an offset cursor. */
    @Transactional
    public Page positions(Principal p, String status, String search, LocalDate periodStart, LocalDate periodEnd, Integer cursor) {
        String[] locs = locations(gate.requireScoped(p, "COMMODITY_LIST", READ));
        if (search != null && !search.isBlank()) Check.match(search, Check.OPAQUE, "search"); else search = null;
        if (status != null && !status.isBlank()) Check.in(status, Set.of(CommodityRules.UNIT_NOT_APPROVED, CommodityRules.STALE, CommodityRules.STOCKOUT, CommodityRules.EXPIRED, CommodityRules.EXPIRY_RISK, CommodityRules.OK), "status"); else status = null;
        if (periodStart != null && periodEnd != null && periodEnd.isBefore(periodStart)) throw new IllegalArgumentException("Invalid period");
        int from = cursor == null ? 0 : cursor;
        if (from < 0 || from > 100_000) throw new IllegalArgumentException("Invalid cursor");
        UUID t = p.scope().tenantId();
        Instant now = Instant.now();
        int size = 50;
        var limits = limits(t);
        // Filtering, ordering and paging are done in SQL over the full current population; nothing is truncated before the status/search filter.
        List<SnapshotView> rows = db.query(currentCte(limits) + "select " + SNAP_COLS + " from st s where (?::text is null or s.status=?)"
            + " and (?::text is null or strpos(lower(s.product_code),lower(?))>0 or strpos(lower(s.lot_ref),lower(?))>0 or strpos(lower(s.location_ref),lower(?))>0)"
            + " order by s.product_code,s.location_ref,s.lot_ref,s.snapshot_id limit ? offset ?",
            (rs, n) -> snapRow(rs, now, limits), currentArgs(t, periodStart, periodEnd, locs, now, status, status, search, search, search, search, size + 1, from));
        boolean more = rows.size() > size;
        return new Page(more ? rows.subList(0, size) : rows, more ? from + size : null, watermark(t, locs));
    }

    /**
     * Current positions (latest source version per product, lot and location) observed in the period, with days of stock, status and health computed in SQL by the same rules as
     * {@link CommodityRules} (status precedence, staleness window, expiry-risk horizon, stock-health horizon), so that filters, paging and report aggregates run over the whole population.
     * Parameters: tenant, periodStart x2, periodEnd x2, now x3.
     */
    private static String currentCte(CommodityRules.Limits limits) { return "with cur as (select s.*, case when s.avg_daily_use>0 then trunc(s.base_quantity/s.avg_daily_use)::bigint end as dos from cm_snapshot s where s.tenant_id=?"
        + " and not exists (select 1 from cm_snapshot n where n.tenant_id=s.tenant_id and n.product_code=s.product_code and n.lot_ref=s.lot_ref and n.location_ref=s.location_ref and n.source_version>s.source_version)"
        + " and (?::date is null or s.observed_at>=?::date) and (?::date is null or s.observed_at<(?::date + 1))"
        + " and (?::text[] is null or s.location_ref = any(?::text[]))),"
        + " st as (select cur.*, case when cur.normalization<>'" + CommodityRules.NORMALIZED + "' then '" + CommodityRules.UNIT_NOT_APPROVED + "'"
        + " when cur.observed_at < ?::timestamptz - interval '" + limits.staleDays() + " days' then '" + CommodityRules.STALE + "'"
        + " when cur.base_quantity=0 then '" + CommodityRules.STOCKOUT + "'"
        + " when cur.expiry_date is not null and cur.expiry_date < (?::timestamptz at time zone current_setting('TimeZone'))::date then '" + CommodityRules.EXPIRED + "'"
        + " when cur.expiry_date is not null and (cur.expiry_date - (?::timestamptz at time zone current_setting('TimeZone'))::date <= " + limits.expiryRiskDays()
        + " or (cur.dos is not null and cur.dos > cur.expiry_date - (?::timestamptz at time zone current_setting('TimeZone'))::date)) then '" + CommodityRules.EXPIRY_RISK + "'"
        + " else '" + CommodityRules.OK + "' end as status,"
        + " case when cur.normalization<>'" + CommodityRules.NORMALIZED + "' or cur.dos is null then '" + CommodityRules.UNKNOWN + "' when cur.dos<" + limits.minDays() + " then '" + CommodityRules.UNDERSTOCK + "'"
        + " when cur.dos>" + limits.maxDays() + " then '" + CommodityRules.OVERSTOCK + "' else '" + CommodityRules.ADEQUATE + "' end as health from cur) "; }
    private static Object[] currentArgs(UUID t, LocalDate periodStart, LocalDate periodEnd, String[] locs, Instant now, Object... rest) {
        Timestamp n = Timestamp.from(now);
        List<Object> a = new ArrayList<>(List.of(t)); a.addAll(Arrays.asList(periodStart, periodStart, periodEnd, periodEnd, locs, locs, n, n, n, n)); a.addAll(Arrays.asList(rest));
        return a.toArray();
    }
    private Instant watermark(UUID t, String[] locs) {
        Timestamp w = db.queryForObject("select max(received_at) from cm_snapshot where tenant_id=? and (?::text[] is null or location_ref = any(?::text[]))", Timestamp.class, t, locs, locs);
        return w == null ? null : w.toInstant();
    }
    /** Facility scope from the caller's grants: null means the whole tenant; otherwise only these "facility:<id>" locations are visible. */
    private static String[] locations(Set<UUID> facilities) {
        return facilities == null ? null : facilities.stream().map(f -> "facility:" + f).toArray(String[]::new);
    }

    @Transactional
    public Detail detail(Principal p, UUID snapshotId) {
        String[] locs = locations(gate.requireScoped(p, "COMMODITY_READ", READ));
        Check.required(snapshotId, "snapshotId");
        SnapshotView s = snapshot(p, snapshotId);
        if (locs != null && !Arrays.asList(locs).contains(s.locationRef())) throw gate.outOfScope(p, "COMMODITY_READ", "cm_snapshot", snapshotId.toString(), PURPOSE_NAME); // outside the caller's facilities: not found
        UUID t = p.scope().tenantId();
        Instant now = Instant.now();
        var limits = limits(t);
        var history = db.query("select " + SNAP_COLS + " from cm_snapshot s where s.tenant_id=? and s.product_code=? and s.lot_ref=? and s.location_ref=? order by s.source_version desc",
            (rs, n) -> snapRow(rs, now, limits), t, s.productCode(), s.lotRef(), s.locationRef());
        var lots = db.query("select " + SNAP_COLS + " from cm_snapshot s where s.tenant_id=? and s.product_code=? and s.location_ref=? and not exists (select 1 from cm_snapshot n where n.tenant_id=s.tenant_id and n.product_code=s.product_code and n.lot_ref=s.lot_ref and n.location_ref=s.location_ref and n.source_version>s.source_version)"
            + " order by s.expiry_date asc nulls last, s.lot_ref, s.snapshot_id", (rs, n) -> snapRow(rs, now, limits), t, s.productCode(), s.locationRef());
        var keyIds = history.stream().map(SnapshotView::snapshotId).toList();
        return new Detail(s, history, CommodityRules.fefo(lots, SnapshotView::lotRef, SnapshotView::expiryDate), redistributionsFor(t, keyIds));
    }

    // ---- redistribution ----------------------------------------------------------------------------------------------------------------------------------------------------------

    private static final String RED_SQL = "select r.request_id,r.snapshot_id,s.product_code,s.lot_ref,s.location_ref,r.to_location_ref,r.base_quantity,s.base_unit,r.reason_code,r.requested_by,r.requested_at,"
        + "x.decision,x.ref,x.actor,c.receipt_ref,c.received_base_quantity,c.actor,c.outcome,r.seq from cm_redistribution r join cm_snapshot s on s.tenant_id=r.tenant_id and s.snapshot_id=r.snapshot_id"
        + " left join cm_redistribution_response x on x.tenant_id=r.tenant_id and x.request_id=r.request_id left join cm_receipt c on c.tenant_id=r.tenant_id and c.request_id=r.request_id where r.tenant_id=? ";
    private static final String RED_SCOPE = "and (?::text[] is null or s.location_ref = any(?::text[]) or r.to_location_ref = any(?::text[])) ";
    private static RedistributionView redRow(ResultSet rs) throws SQLException {
        return new RedistributionView(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getBigDecimal(7), rs.getString(8), rs.getString(9),
            rs.getString(10), rs.getTimestamp(11).toInstant(), CommodityRules.redistributionState(rs.getString(12), rs.getString(18)), rs.getString(13), rs.getString(14), rs.getString(15), rs.getBigDecimal(16), rs.getString(17));
    }
    private List<RedistributionView> redistributionsFor(UUID t, List<UUID> snapshotIds) {
        if (snapshotIds.isEmpty()) return List.of();
        List<Object> args = new ArrayList<>(); args.add(t); args.addAll(snapshotIds);
        return db.query(RED_SQL + "and r.snapshot_id in (" + Check.placeholders(snapshotIds.size()) + ") order by r.seq", (rs, n) -> redRow(rs), args.toArray());
    }
    private RedistributionView redistribution(UUID t, UUID requestId) {
        var r = db.query(RED_SQL + "and r.request_id=?", (rs, n) -> redRow(rs), t, requestId);
        if (r.isEmpty()) throw new FoundationExceptions.Missing();
        return r.getFirst();
    }

    /** Every redistribution the caller may see, read page by page; the web reads redistributionsPage. */
    @Transactional
    public List<RedistributionView> redistributions(Principal p) { return Keyset.all((c, n) -> redistributionsPage(p, c, n)); }

    @Transactional
    public Keyset.Page<RedistributionView> redistributionsPage(Principal p, String cursor, Integer limit) {
        String[] locs = locations(gate.requireScoped(p, "COMMODITY_LIST", READ));
        Long after = Keyset.afterSeq(cursor);
        int size = Keyset.size(limit);
        // The facility predicate runs in SQL before the page cut.
        var rows = db.query(RED_SQL + RED_SCOPE + "and (?::bigint is null or r.seq < ?) order by r.seq desc limit ?", (rs, n) -> new Seq<>(redRow(rs), rs.getLong(19)), p.scope().tenantId(), locs, locs, locs, after, after, size + 1);
        var pg = Keyset.seqPage(rows, size, Seq::seq);
        return new Keyset.Page<>(pg.items().stream().map(Seq::item).toList(), pg.nextCursor());
    }

    /** A request to move stock from the snapshot's location. Only from the current, normalised snapshot, never more than it holds, and to an activated facility when the destination names one. */
    @Transactional
    public RedistributionView requestRedistribution(Principal p, UUID snapshotId, UUID requestId, String toLocationRef, BigDecimal baseQuantity, String reasonCode) {
        String[] scope = locations(gate.requireScoped(p, "COMMODITY_REDISTRIBUTE_REQUEST", OFFICER));
        Check.required(snapshotId, "snapshotId");
        if (scope != null && !Arrays.asList(scope).contains(snapshot(p, snapshotId).locationRef())) throw gate.reject(p, "COMMODITY_REDISTRIBUTE_REQUEST", "cm_snapshot", snapshotId.toString(), PURPOSE_NAME, "FACILITY_OUT_OF_SCOPE"); Check.required(requestId, "requestId"); Check.match(toLocationRef, Check.OPAQUE, "toLocationRef"); Check.required(baseQuantity, "baseQuantity"); Check.match(reasonCode, Check.CODE, "reasonCode");
        if (baseQuantity.signum() <= 0) throw new IllegalArgumentException("Invalid baseQuantity");
        UUID t = p.scope().tenantId();
        var prior = db.query("select snapshot_id,to_location_ref,base_quantity,reason_code from cm_redistribution where tenant_id=? and request_id=?",
            (rs, n) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2), rs.getBigDecimal(3), rs.getString(4) }, t, requestId);
        if (!prior.isEmpty()) {
            Object[] o = prior.getFirst();
            if (o[0].equals(snapshotId) && o[1].equals(toLocationRef) && same((BigDecimal) o[2], baseQuantity) && o[3].equals(reasonCode)) return redistribution(t, requestId);
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        SnapshotView s = snapshot(p, snapshotId);
        String res = "cm_snapshot", ref = snapshotId.toString();
        if (!s.current()) throw gate.reject(p, "COMMODITY_REDISTRIBUTE_REQUEST", res, ref, PURPOSE_NAME, "COMMODITY_SNAPSHOT_SUPERSEDED");
        if (!CommodityRules.NORMALIZED.equals(s.normalization())) throw gate.reject(p, "COMMODITY_REDISTRIBUTE_REQUEST", res, ref, PURPOSE_NAME, "COMMODITY_UNIT_NOT_APPROVED");
        if (baseQuantity.compareTo(s.baseQuantity()) > 0) throw gate.reject(p, "COMMODITY_REDISTRIBUTE_REQUEST", res, ref, PURPOSE_NAME, "COMMODITY_QUANTITY_EXCEEDS_STOCK");
        if (toLocationRef.equals(s.locationRef())) throw new IllegalArgumentException("Invalid toLocationRef");
        var m = FACILITY.matcher(toLocationRef);
        if (m.matches() && !activeFacility(t, UUID.fromString(m.group(1)))) throw gate.reject(p, "COMMODITY_REDISTRIBUTE_REQUEST", res, ref, PURPOSE_NAME, "COMMODITY_DESTINATION_NOT_ACTIVE");
        db.update("insert into cm_redistribution(tenant_id,request_id,snapshot_id,to_location_ref,base_quantity,reason_code,requested_by) values (?,?,?,?,?,?,?)", t, requestId, snapshotId, toLocationRef, baseQuantity, reasonCode, p.actor());
        audit.record(p, "COMMODITY_REDISTRIBUTE_REQUEST", "cm_redistribution", requestId.toString(), PURPOSE_NAME, CommodityRules.REQUESTED);
        return redistribution(t, requestId);
    }

    private boolean activeFacility(UUID t, UUID facilityRef) {
        return com.opeshealth.medisentria.foundation.facility.FacilityEligibility.eligible(db, t, facilityRef); // activated and licence unexpired
    }

    /** A pharmacist other than the requester accepts (with a dispatch reference) or declines (with a reason). */
    @Transactional
    public RedistributionView respond(Principal p, UUID requestId, String decision, String ref) {
        gate.require(p, "COMMODITY_REDISTRIBUTE_RESPOND", PHARMACIST);
        Check.required(requestId, "requestId"); Check.in(decision, Set.of("ACCEPT", "DECLINE"), "decision"); Check.match(ref, Check.REF, "ref");
        UUID t = p.scope().tenantId();
        RedistributionView v = redistribution(t, requestId);
        String target = decision.equals("ACCEPT") ? CommodityRules.ACCEPTED : CommodityRules.DECLINED;
        if (v.state().equals(target) && ref.equals(v.responseRef())) return v;
        if (!v.state().equals(CommodityRules.REQUESTED)) throw new FoundationExceptions.Conflict("INVALID_STATE_" + v.state());
        if (p.actor().equals(v.requestedBy())) throw gate.reject(p, "COMMODITY_REDISTRIBUTE_RESPOND", "cm_redistribution", requestId.toString(), PURPOSE_NAME, "COMMODITY_REQUESTER_CANNOT_RESPOND");
        db.update("insert into cm_redistribution_response(tenant_id,request_id,decision,ref,actor) values (?,?,?,?,?)", t, requestId, target, ref, p.actor());
        audit.record(p, "COMMODITY_REDISTRIBUTE_RESPOND", "cm_redistribution", requestId.toString(), PURPOSE_NAME, target);
        return redistribution(t, requestId);
    }

    /** Records the source system's receipt. A received quantity different from the request is a discrepancy, kept as such; nothing adjusts stock here. */
    @Transactional
    public RedistributionView reconcileReceipt(Principal p, UUID requestId, String receiptRef, BigDecimal receivedBaseQuantity) {
        String[] scope = locations(gate.requireScoped(p, "COMMODITY_RECEIPT", OFFICER));
        Check.required(requestId, "requestId"); Check.match(receiptRef, Check.REF, "receiptRef"); Check.required(receivedBaseQuantity, "receivedBaseQuantity");
        if (receivedBaseQuantity.signum() < 0) throw new IllegalArgumentException("Invalid receivedBaseQuantity");
        UUID t = p.scope().tenantId();
        RedistributionView v = redistribution(t, requestId);
        if (scope != null && !Arrays.asList(scope).contains(v.toLocationRef())) throw gate.reject(p, "COMMODITY_RECEIPT", "cm_redistribution", requestId.toString(), PURPOSE_NAME, "FACILITY_OUT_OF_SCOPE");
        if (v.receiptRef() != null) {
            if (v.receiptRef().equals(receiptRef) && same(v.receivedBaseQuantity(), receivedBaseQuantity)) return v;
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        if (!v.state().equals(CommodityRules.ACCEPTED)) throw gate.reject(p, "COMMODITY_RECEIPT", "cm_redistribution", requestId.toString(), PURPOSE_NAME, "COMMODITY_NOT_ACCEPTED");
        String outcome = CommodityRules.receipt(v.baseQuantity(), receivedBaseQuantity);
        db.update("insert into cm_receipt(tenant_id,request_id,receipt_ref,received_base_quantity,outcome,actor) values (?,?,?,?,?,?)", t, requestId, receiptRef, receivedBaseQuantity, outcome, p.actor());
        audit.record(p, "COMMODITY_RECEIPT", "cm_redistribution", requestId.toString(), PURPOSE_NAME, outcome);
        return redistribution(t, requestId);
    }

    // ---- report ------------------------------------------------------------------------------------------------------------------------------------------------------------------

    /** Stockouts, days of stock and expiry risk over current positions observed in the period. Snapshots in unapproved units are not counted; unknown days of stock are counted as unknown. */
    @Transactional
    public Report report(Principal p, LocalDate periodStart, LocalDate periodEnd) {
        return reportAt(p, locations(gate.requireScoped(p, "COMMODITY_REPORT", READ)), periodStart, periodEnd);
    }

    /** The same report over exactly these facilities, for roll-up dashboards that enforce their own area authorisation. An empty set reads nothing (never the whole tenant). */
    @Transactional(readOnly = true)
    public Report reportForFacilities(Principal p, Set<UUID> facilities) {
        return reportAt(p, locations(facilities == null ? Set.of() : facilities), null, null);
    }

    private Report reportAt(Principal p, String[] locs, LocalDate periodStart, LocalDate periodEnd) {
        if (periodStart != null && periodEnd != null && periodEnd.isBefore(periodStart)) throw new IllegalArgumentException("Invalid period");
        UUID t = p.scope().tenantId();
        // Aggregates over the whole current population in SQL (no row cap). The median of days of stock matches CommodityRules.median: the mean of the two middle values, rounded down.
        var limits = limits(t);
        Object[] agg = db.queryForObject(currentCte(limits) + "select count(*), count(*) filter (where normalization='" + CommodityRules.NORMALIZED + "'),"
            + " count(*) filter (where status='" + CommodityRules.UNIT_NOT_APPROVED + "'), count(*) filter (where status='" + CommodityRules.STALE + "'), count(*) filter (where status='" + CommodityRules.STOCKOUT + "'),"
            + " count(*) filter (where status='" + CommodityRules.EXPIRED + "'), count(*) filter (where status='" + CommodityRules.EXPIRY_RISK + "'),"
            + " count(*) filter (where health='" + CommodityRules.UNDERSTOCK + "'), count(*) filter (where health='" + CommodityRules.OVERSTOCK + "'),"
            + " count(*) filter (where normalization='" + CommodityRules.NORMALIZED + "' and dos is null),"
            + " floor(percentile_cont(0.5) within group (order by dos) filter (where normalization='" + CommodityRules.NORMALIZED + "' and dos is not null))::bigint from st",
            (rs, n) -> { Object[] o = new Object[11]; for (int i = 0; i < 10; i++) o[i] = rs.getLong(i + 1); long m = rs.getLong(11); o[10] = rs.wasNull() ? null : m; return o; },
            currentArgs(t, periodStart, periodEnd, locs, Instant.now()));
        String inScope = " and (?::text[] is null or ('facility:'||x.facility_ref::text) = any(?::text[]))";
        long activeFacilities = db.queryForObject("select count(*) from (select distinct on (facility_ref) facility_ref,state from facility_event where tenant_id=? order by facility_ref,revision desc,seq desc) x where state='ACTIVATED'" + inScope, Long.class, t, locs, locs);
        long notReporting = db.queryForObject("select count(*) from (select distinct on (facility_ref) facility_ref,state from facility_event where tenant_id=? order by facility_ref,revision desc,seq desc) x where state='ACTIVATED'" + inScope
            + " and not exists (select 1 from cm_snapshot s where s.tenant_id=? and s.location_ref='facility:'||x.facility_ref::text)", Long.class, t, locs, locs, t);
        Map<String, Long> reds = new HashMap<>();
        db.query("select x.decision,c.outcome,count(*) from cm_redistribution r join cm_snapshot s on s.tenant_id=r.tenant_id and s.snapshot_id=r.snapshot_id left join cm_redistribution_response x on x.tenant_id=r.tenant_id and x.request_id=r.request_id"
            + " left join cm_receipt c on c.tenant_id=r.tenant_id and c.request_id=r.request_id where r.tenant_id=? " + RED_SCOPE + "group by 1,2",
            (org.springframework.jdbc.core.RowCallbackHandler) rs -> reds.merge(CommodityRules.redistributionState(rs.getString(1), rs.getString(2)), rs.getLong(3), Long::sum), t, locs, locs, locs);
        return new Report(CommodityRules.DEFINITION_VERSION, watermark(t, locs), periodStart, periodEnd, (long) agg[0], (long) agg[1], (long) agg[2], (long) agg[3],
            (long) agg[4], (long) agg[5], (long) agg[6], (long) agg[7], (long) agg[8], (long) agg[9], (Long) agg[10], activeFacilities, notReporting,
            reds.getOrDefault(CommodityRules.REQUESTED, 0L) + reds.getOrDefault(CommodityRules.ACCEPTED, 0L), reds.getOrDefault(CommodityRules.RECONCILED, 0L), reds.getOrDefault(CommodityRules.DISCREPANCY, 0L));
    }

    public record ProductDays(String productCode, String locationRef, long days) {}

    /** For each product, the place in the caller's scope with the fewest days of stock left, shortest first (at most {@value #MAX_PRODUCTS}). Stock without an approved unit or a known daily use is not listed: unknown is not zero. */
    @Transactional
    public List<ProductDays> daysOfStock(Principal p) {
        String[] locs = locations(gate.requireScoped(p, "COMMODITY_REPORT", READ));
        UUID t = p.scope().tenantId();
        return db.query(currentCte(limits(t)) + "select * from (select distinct on (product_code) product_code,location_ref,dos from st where normalization='" + CommodityRules.NORMALIZED + "' and dos is not null order by product_code,dos,location_ref) x order by dos,product_code limit " + MAX_PRODUCTS,
            (rs, n) -> new ProductDays(rs.getString(1), rs.getString(2), rs.getLong(3)), currentArgs(t, null, null, locs, Instant.now()));
    }
    private static final int MAX_PRODUCTS = 12;
}

package com.opeshealth.medisentria.reporting;

import com.opeshealth.medisentria.foundation.settings.Settings;
import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import com.opeshealth.medisentria.reporting.IndicatorRules.Formula;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * MS-33 national health indicators. Invariants: a definition is data naming governed figure keys (no free expressions) and a changed formula is a NEW version; fixtures with expected
 * results must all pass before publication; publication is by someone other than the author, with step-up; a missing, zero or fully excluded denominator is UNDEFINED (never zero);
 * a snapshot is generated only from a published version, once per version and period, from the live governed figures with source watermarks and the disclosure policy; every state
 * change is an append-only event. Gap: the period label names the reporting period but the figures are read as at generation time (the owning modules keep no period history yet).
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class IndicatorService {
    static final Set<String> PURPOSE = Set.of("national_indicators");
    public static final Gate.Requirement DEFINE = Gate.Requirement.of(Set.of("indicator_steward"), PURPOSE, false);
    public static final Gate.Requirement GENERATE = Gate.Requirement.of(Set.of("indicator_steward"), PURPOSE, false);
    public static final Gate.Requirement DECIDE = Gate.Requirement.of(Set.of("report_reviewer"), PURPOSE, true);
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("indicator_steward", "report_reviewer", "analyst"), PURPOSE, false);
    private static final Pattern KEY = Pattern.compile("[a-z][a-z0-9_-]{1,59}");
    private static final Pattern PERIOD = Pattern.compile("[0-9]{4}-(0[1-9]|1[0-2])");

    public record DefineCommand(UUID indicatorId, String key, int version, String name, String numeratorKey, String denominatorKey, List<String> exclusionKeys, String scale, String unit, String provenance) {}
    public record FixtureCommand(UUID fixtureId, String label, Long numerator, Long denominator, Long exclusions, String expectedStatus, BigDecimal expectedValue) {}
    public record FixtureView(UUID fixtureId, String label, Long numerator, Long denominator, long exclusions, String expectedStatus, BigDecimal expectedValue, String actualStatus, BigDecimal actualValue, boolean passed) {}
    public record IndicatorView(UUID indicatorId, String key, int version, String name, String numeratorKey, String denominatorKey, List<String> exclusionKeys, String scale, String unit, String provenance,
                                String formulaHash, String state, String createdBy, List<FixtureView> fixtures, int snapshots) {}
    public record FeedView(String source, Instant lastReceived, String freshness) {}
    public record SnapshotView(UUID snapshotId, UUID indicatorId, String key, int version, String period, String status, Long numerator, Long denominator, Long excluded, BigDecimal value, String scale, String unit,
                               String definitionHash, int smallCellThreshold, String generatedBy, List<FeedView> feeds) {}
    public record Report(long drafts, long published, long retired, long rejected, long snapshots, long undefined, long suppressed, Map<String, Long> byKey) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    private final Indicators indicators;
    public IndicatorService(JdbcTemplate db, Gate gate, AuditService audit, Indicators indicators) { this.db = db; this.gate = gate; this.audit = audit; this.indicators = indicators; }

    private static final String STATE = "coalesce((select e.state from ni_indicator_event e where e.tenant_id=i.tenant_id and e.indicator_id=i.indicator_id order by e.seq desc limit 1),'DRAFT')";

    private record Row(UUID id, String key, int version, String name, String num, String den, List<String> ex, String scale, String unit, String provenance, String hash, String state, String createdBy) {
        Formula formula() { return new Formula(key, version, num, den, ex, scale, unit); }
    }
    private Row row(UUID t, UUID id) {
        var rows = db.query("select i.indicator_id,i.indicator_key,i.version,i.name,i.numerator_key,i.denominator_key,i.exclusion_keys,i.scale,i.unit,i.provenance,i.formula_hash,i.created_by," + STATE + " as st from ni_indicator i where i.tenant_id=? and i.indicator_id=?",
            (rs, n) -> new Row(rs.getObject(1, UUID.class), rs.getString(2), rs.getInt(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7).isEmpty() ? List.of() : List.of(rs.getString(7).split(",")), rs.getString(8), rs.getString(9), rs.getString(10), rs.getString(11), rs.getString("st"), rs.getString(12)), t, id);
        if (rows.isEmpty()) throw new FoundationExceptions.Missing();
        return rows.getFirst();
    }
    private List<FixtureView> fixtures(UUID t, Row r) {
        return db.query("select fixture_id,label,numerator,denominator,exclusions,expected_status,expected_value from ni_fixture where tenant_id=? and indicator_id=? order by created_at,fixture_id", (rs, n) -> {
            Long num = (Long) rs.getObject(3), den = (Long) rs.getObject(4); long ex = rs.getLong(5); BigDecimal ev = rs.getBigDecimal(7);
            var actual = IndicatorRules.compute(r.scale(), num, den, ex);
            return new FixtureView(rs.getObject(1, UUID.class), rs.getString(2), num, den, ex, rs.getString(6), ev, actual.status(), actual.value(), IndicatorRules.passes(r.scale(), new IndicatorRules.Fixture(num, den, ex, rs.getString(6), ev)));
        }, t, r.id());
    }
    private IndicatorView view(UUID t, UUID id) {
        Row r = row(t, id);
        int snaps = db.queryForObject("select count(*) from ni_snapshot where tenant_id=? and indicator_id=?", Integer.class, t, id);
        return new IndicatorView(r.id(), r.key(), r.version(), r.name(), r.num(), r.den(), r.ex(), r.scale(), r.unit(), r.provenance(), r.hash(), r.state(), r.createdBy(), fixtures(t, r), snaps);
    }

    /** Defines a draft version. A key's versions run 1, 2, 3...; an existing version is never altered, so a changed formula must be the next version. */
    @Transactional
    public IndicatorView define(Principal p, DefineCommand c) {
        gate.require(p, "INDICATOR_DEFINE", DEFINE);
        Check.required(c.indicatorId(), "indicatorId"); Check.match(c.key(), KEY, "key"); Check.text(c.name(), 200, "name"); Check.text(c.unit(), 60, "unit"); Check.text(c.provenance(), 500, "provenance");
        Check.in(c.scale(), IndicatorRules.SCALES, "scale");
        Check.in(c.numeratorKey(), new HashSet<>(Indicators.KEYS), "numeratorKey"); Check.in(c.denominatorKey(), new HashSet<>(Indicators.KEYS), "denominatorKey");
        List<String> ex = c.exclusionKeys() == null ? List.of() : c.exclusionKeys();
        if (ex.size() > IndicatorRules.MAX_EXCLUSIONS || new HashSet<>(ex).size() != ex.size()) throw new IllegalArgumentException("Invalid exclusionKeys");
        for (String k : ex) { Check.in(k, new HashSet<>(Indicators.KEYS), "exclusionKeys"); if (k.equals(c.numeratorKey()) || k.equals(c.denominatorKey())) throw new IllegalArgumentException("Invalid exclusionKeys"); }
        if (c.numeratorKey().equals(c.denominatorKey())) throw new IllegalArgumentException("Invalid denominatorKey");
        if (c.version() < 1) throw new IllegalArgumentException("Invalid version");
        UUID t = p.scope().tenantId();
        Formula f = new Formula(c.key(), c.version(), c.numeratorKey(), c.denominatorKey(), ex, c.scale(), c.unit().trim());
        String hash = IndicatorRules.formulaHash(f);
        var prior = db.query("select formula_hash from ni_indicator where tenant_id=? and indicator_id=?", (rs, n) -> rs.getString(1), t, c.indicatorId());
        if (!prior.isEmpty()) { if (prior.getFirst().equals(hash)) return view(t, c.indicatorId()); throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        Integer max = db.queryForObject("select max(version) from ni_indicator where tenant_id=? and indicator_key=?", Integer.class, t, c.key());
        if (max != null && c.version() <= max) throw gate.reject(p, "INDICATOR_DEFINE", "ni_indicator", c.indicatorId().toString(), "national_indicators", "VERSION_EXISTS_USE_NEW_VERSION");
        if (c.version() != (max == null ? 1 : max + 1)) throw gate.reject(p, "INDICATOR_DEFINE", "ni_indicator", c.indicatorId().toString(), "national_indicators", "VERSION_NOT_NEXT");
        db.update("insert into ni_indicator(tenant_id,indicator_id,indicator_key,version,name,numerator_key,denominator_key,exclusion_keys,scale,unit,provenance,formula_hash,created_by) values (?,?,?,?,?,?,?,?,?,?,?,?,?)",
            t, c.indicatorId(), c.key(), c.version(), c.name().trim(), c.numeratorKey(), c.denominatorKey(), String.join(",", ex), c.scale(), c.unit().trim(), c.provenance().trim(), hash, p.actor());
        audit.record(p, "INDICATOR_DEFINE", "ni_indicator", c.indicatorId().toString(), "national_indicators", "version=" + c.version());
        return view(t, c.indicatorId());
    }

    /** Adds a reference fixture to a draft: a stored sample and the result it must produce. */
    @Transactional
    public IndicatorView addFixture(Principal p, UUID indicatorId, FixtureCommand c) {
        gate.require(p, "INDICATOR_FIXTURE", DEFINE);
        Check.required(c.fixtureId(), "fixtureId"); Check.text(c.label(), 200, "label"); Check.in(c.expectedStatus(), Set.of("VALUE", "UNDEFINED"), "expectedStatus");
        if ((c.numerator() != null && c.numerator() < 0) || (c.denominator() != null && c.denominator() < 0) || (c.exclusions() != null && c.exclusions() < 0)) throw new IllegalArgumentException("Invalid sample");
        if (c.expectedStatus().equals("VALUE") != (c.expectedValue() != null)) throw new IllegalArgumentException("Invalid expectedValue");
        UUID t = p.scope().tenantId();
        Row r = row(t, indicatorId);
        var prior = db.query("select indicator_id,label,numerator,denominator,exclusions,expected_status,expected_value from ni_fixture where tenant_id=? and fixture_id=?", (rs, n) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3), rs.getObject(4), rs.getLong(5), rs.getString(6), rs.getBigDecimal(7) }, t, c.fixtureId());
        long ex = c.exclusions() == null ? 0 : c.exclusions();
        if (!prior.isEmpty()) {
            Object[] o = prior.getFirst();
            boolean same = o[0].equals(indicatorId) && o[1].equals(c.label().trim()) && Objects.equals(o[2], c.numerator()) && Objects.equals(o[3], c.denominator()) && (Long) o[4] == ex && o[5].equals(c.expectedStatus())
                && (o[6] == null ? c.expectedValue() == null : c.expectedValue() != null && ((BigDecimal) o[6]).compareTo(c.expectedValue()) == 0);
            if (same) return view(t, indicatorId);
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        if (!r.state().equals("DRAFT")) throw gate.reject(p, "INDICATOR_FIXTURE", "ni_indicator", indicatorId.toString(), "national_indicators", "NOT_A_DRAFT");
        db.update("insert into ni_fixture(tenant_id,indicator_id,fixture_id,label,numerator,denominator,exclusions,expected_status,expected_value,created_by) values (?,?,?,?,?,?,?,?,?,?)",
            t, indicatorId, c.fixtureId(), c.label().trim(), c.numerator(), c.denominator(), ex, c.expectedStatus(), c.expectedValue(), p.actor());
        audit.record(p, "INDICATOR_FIXTURE", "ni_indicator", indicatorId.toString(), "national_indicators", c.expectedStatus());
        return view(t, indicatorId);
    }

    /** Publishes or rejects a draft. Not by the author; publication also needs at least one fixture and every fixture passing. */
    @Transactional
    public IndicatorView decide(Principal p, UUID id, String decision, String approvalRef) {
        gate.require(p, "INDICATOR_DECIDE", DECIDE);
        Check.in(decision, Set.of("PUBLISH", "REJECT"), "decision"); Check.match(approvalRef, Check.REF, "approvalRef");
        UUID t = p.scope().tenantId();
        Row r = row(t, id);
        String target = decision.equals("PUBLISH") ? "PUBLISHED" : "REJECTED";
        if (r.state().equals(target)) return view(t, id);
        if (!r.state().equals("DRAFT")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + r.state());
        if (p.actor().equals(r.createdBy())) throw gate.reject(p, "INDICATOR_DECIDE", "ni_indicator", id.toString(), "national_indicators", "SELF_REVIEW_INDICATOR");
        if (target.equals("PUBLISHED")) {
            var fx = fixtures(t, r);
            if (fx.isEmpty()) throw gate.reject(p, "INDICATOR_DECIDE", "ni_indicator", id.toString(), "national_indicators", "FIXTURES_REQUIRED");
            if (fx.stream().anyMatch(f -> !f.passed())) throw gate.reject(p, "INDICATOR_DECIDE", "ni_indicator", id.toString(), "national_indicators", "FIXTURES_FAILED");
        }
        db.update("insert into ni_indicator_event(tenant_id,indicator_id,state,approval_ref,actor) values (?,?,?,?,?)", t, id, target, approvalRef, p.actor());
        audit.record(p, "INDICATOR_DECIDE", "ni_indicator", id.toString(), "national_indicators", target);
        return view(t, id);
    }

    /** Retires a published version. Its stored snapshots stay; no new snapshot can be generated from it. */
    @Transactional
    public IndicatorView retire(Principal p, UUID id, String approvalRef) {
        gate.require(p, "INDICATOR_RETIRE", DECIDE);
        Check.match(approvalRef, Check.REF, "approvalRef");
        UUID t = p.scope().tenantId();
        Row r = row(t, id);
        if (r.state().equals("RETIRED")) return view(t, id);
        if (!r.state().equals("PUBLISHED")) throw gate.reject(p, "INDICATOR_RETIRE", "ni_indicator", id.toString(), "national_indicators", "NOT_PUBLISHED");
        db.update("insert into ni_indicator_event(tenant_id,indicator_id,state,approval_ref,actor) values (?,?,'RETIRED',?,?)", t, id, approvalRef, p.actor());
        audit.record(p, "INDICATOR_RETIRE", "ni_indicator", id.toString(), "national_indicators", "RETIRED");
        return view(t, id);
    }

    private SnapshotView snapshot(UUID t, UUID snapshotId) {
        var h = db.query("select s.indicator_id,s.period,s.status,s.numerator,s.denominator,s.excluded,s.result_value,s.definition_hash,s.small_cell_threshold,s.generated_by from ni_snapshot s where s.tenant_id=? and s.snapshot_id=?",
            (rs, n) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getObject(4), rs.getObject(5), rs.getObject(6), rs.getBigDecimal(7), rs.getString(8), rs.getInt(9), rs.getString(10) }, t, snapshotId);
        if (h.isEmpty()) throw new FoundationExceptions.Missing();
        Object[] o = h.getFirst(); Row r = row(t, (UUID) o[0]);
        var feeds = db.query("select source,last_received,freshness from ni_snapshot_source where tenant_id=? and snapshot_id=? order by source", (rs, n) -> new FeedView(rs.getString(1), rs.getTimestamp(2) == null ? null : rs.getTimestamp(2).toInstant(), rs.getString(3)), t, snapshotId);
        return new SnapshotView(snapshotId, r.id(), r.key(), r.version(), (String) o[1], (String) o[2], (Long) o[3], (Long) o[4], (Long) o[5], (BigDecimal) o[6], r.scale(), r.unit(), (String) o[7], (Integer) o[8], (String) o[9], feeds);
    }

    /** Generates the versioned snapshot of a published indicator for a period, once. An undefined or suppressed result is stored as such. */
    @Transactional
    public SnapshotView generate(Principal p, UUID snapshotId, UUID indicatorId, String period) {
        gate.require(p, "INDICATOR_GENERATE", GENERATE);
        Check.required(snapshotId, "snapshotId"); Check.required(indicatorId, "indicatorId"); Check.match(period, PERIOD, "period");
        UUID t = p.scope().tenantId();
        var prior = db.query("select indicator_id,period from ni_snapshot where tenant_id=? and snapshot_id=?", (rs, n) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2) }, t, snapshotId);
        if (!prior.isEmpty()) { if (prior.getFirst()[0].equals(indicatorId) && prior.getFirst()[1].equals(period)) return snapshot(t, snapshotId); throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        Row r = row(t, indicatorId);
        if (!r.state().equals("PUBLISHED")) throw gate.reject(p, "INDICATOR_GENERATE", "ni_indicator", indicatorId.toString(), "national_indicators", "INDICATOR_NOT_PUBLISHED");
        if (db.queryForObject("select count(*) from ni_snapshot where tenant_id=? and indicator_id=? and period=?", Integer.class, t, indicatorId, period) > 0) throw new FoundationExceptions.Conflict("SNAPSHOT_EXISTS_FOR_PERIOD");
        int threshold = Settings.smallCountThreshold(db, t);
        Instant now = Instant.now();
        var wm = indicators.watermarks(p);
        var out = IndicatorRules.snapshot(r.formula(), indicators.current(p), threshold);
        db.update("insert into ni_snapshot(tenant_id,snapshot_id,indicator_id,period,status,numerator,denominator,excluded,result_value,definition_hash,small_cell_threshold,generated_by) values (?,?,?,?,?,?,?,?,?,?,?,?)",
            t, snapshotId, indicatorId, period, out.status(), out.numerator(), out.denominator(), out.excluded(), out.value(), IndicatorRules.snapshotHash(r.hash(), threshold), threshold, p.actor());
        for (var e : wm.entrySet()) db.update("insert into ni_snapshot_source(tenant_id,snapshot_id,source,last_received,freshness) values (?,?,?,?,?)", t, snapshotId, e.getKey(), e.getValue() == null ? null : Timestamp.from(e.getValue()), Disclosure.freshness(e.getValue(), now, Settings.feedStaleAfter(db, t)));
        audit.record(p, "INDICATOR_GENERATE", "ni_snapshot", snapshotId.toString(), "national_indicators", out.status());
        return snapshot(t, snapshotId);
    }

    @Transactional(readOnly = true)
    public IndicatorView detail(Principal p, UUID id) { gate.require(p, "INDICATOR_READ", READ); return view(p.scope().tenantId(), id); }

    /** Every indicator version, read page by page; the web reads listPage. */
    @Transactional(readOnly = true)
    public List<IndicatorView> list(Principal p) { return Keyset.all((c, n) -> listPage(p, c, n)); }

    /** Newest first (key and version are shown on each row). */
    @Transactional(readOnly = true)
    public Keyset.Page<IndicatorView> listPage(Principal p, String cursor, Integer limit) {
        gate.require(p, "INDICATOR_LIST", READ);
        UUID t = p.scope().tenantId();
        return Keyset.ofIds(db, "ni_indicator", "indicator_id", "created_at", "", t, new Object[0], cursor, limit, i -> view(t, i));
    }

    @Transactional(readOnly = true)
    public SnapshotView snapshotDetail(Principal p, UUID snapshotId) { gate.require(p, "INDICATOR_SNAPSHOT_READ", READ); return snapshot(p.scope().tenantId(), snapshotId); }

    /** Every snapshot of one indicator, read page by page; the web reads snapshotsPage. */
    @Transactional(readOnly = true)
    public List<SnapshotView> snapshots(Principal p, UUID indicatorId) { return Keyset.all((c, n) -> snapshotsPage(p, indicatorId, c, n)); }

    @Transactional(readOnly = true)
    public Keyset.Page<SnapshotView> snapshotsPage(Principal p, UUID indicatorId, String cursor, Integer limit) {
        gate.require(p, "INDICATOR_SNAPSHOT_LIST", READ);
        UUID t = p.scope().tenantId();
        row(t, indicatorId);
        return Keyset.ofIds(db, "ni_snapshot", "snapshot_id", "created_at", " and indicator_id=?", t, new Object[] { indicatorId }, cursor, limit, i -> snapshot(t, i));
    }

    @Transactional(readOnly = true)
    public Report report(Principal p) {
        gate.require(p, "INDICATOR_REPORT", READ);
        UUID t = p.scope().tenantId();
        long d = 0, pub = 0, ret = 0, rej = 0; Map<String, Long> by = new TreeMap<>();
        for (UUID id : db.queryForList("select indicator_id from ni_indicator where tenant_id=?", UUID.class, t)) {
            Row r = row(t, id);
            by.merge(r.key(), 1L, Long::sum);
            switch (r.state()) { case "DRAFT" -> d++; case "PUBLISHED" -> pub++; case "RETIRED" -> ret++; case "REJECTED" -> rej++; default -> { } }
        }
        long snaps = db.queryForObject("select count(*) from ni_snapshot where tenant_id=?", Long.class, t);
        long und = db.queryForObject("select count(*) from ni_snapshot where tenant_id=? and status='UNDEFINED'", Long.class, t);
        long sup = db.queryForObject("select count(*) from ni_snapshot where tenant_id=? and status='SUPPRESSED'", Long.class, t);
        return new Report(d, pub, ret, rej, snaps, und, sup, by);
    }
}

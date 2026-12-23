package com.opeshealth.medisentria.reporting;

import com.opeshealth.medisentria.foundation.settings.Settings;
import com.opeshealth.medisentria.DatabaseScope;
import com.opeshealth.medisentria.Scope;
import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import com.opeshealth.medisentria.foundation.geography.GeographyService;
import com.opeshealth.medisentria.reporting.PopulationRules.Cell;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.*;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * MS-02 national denominator registry. Invariants: a version (estimates by approved area, age band and sex, with source, reference year, method, confidence level and an interval per estimate)
 * is proposed by a data steward and decided once by a different person with step-up; only APPROVED versions are denominators; nothing is edited, a correction is a NEW version that names the one it
 * supersedes, covers every cell of it and is approved separately (the old version is retained and no longer used); a projection is labelled as one and states its method; a zero or missing
 * estimate is never returned (approvedDenominator gives null); every shown aggregate under the small-count threshold is suppressed (the organisation's small-count threshold).
 * The areas must be in force in the published geography today, and the geography version used for that check is recorded per estimate.
 * Gap: the geography version current for the reference year itself is not checked.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class PopulationService {
    static final Set<String> PURPOSE = Set.of("population_denominators");
    public static final Gate.Requirement PROPOSE = Gate.Requirement.of(Set.of("population_steward"), PURPOSE, false);
    public static final Gate.Requirement DECIDE = Gate.Requirement.of(Set.of("report_reviewer", "government_reviewer"), PURPOSE, true);
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("population_steward", "report_reviewer", "government_reviewer", "analyst"), PURPOSE, false);
    public static final int MAX_LINES = 5000;
    public static final int DEFAULT_STALE_YEARS = 5;
    private static final Pattern AREA = Check.CODE;

    public record LineInput(String areaCode, String ageBand, String sex, Long population, Long ciLower, Long ciUpper) {}
    public record ProposeCommand(UUID versionId, int referenceYear, String kind, String source, String method, String projectionMethod, BigDecimal confidenceLevel,
                                 UUID supersedesVersionId, String supersessionReason, List<LineInput> lines) {}
    public record LineView(String areaCode, String ageBand, String sex, Long population, Long ciLower, Long ciUpper, boolean suppressed, String areaName) {}
    public record VersionView(UUID versionId, int referenceYear, String kind, boolean projection, String source, String method, String projectionMethod, BigDecimal confidenceLevel,
                              UUID supersedesVersionId, String supersessionReason, String state, boolean superseded, String contentHash, int lineCount, String proposedBy, Instant proposedAt,
                              String decidedBy, List<LineView> lines, UUID geographyVersionId) {}
    /** What another module receives: the real estimate (never zero) with its provenance. Callers apply disclosure to their own outputs. */
    public record Denominator(UUID versionId, String areaCode, String ageBand, String sex, int referenceYear, String kind, String source, String method, String projectionMethod,
                              BigDecimal confidenceLevel, long population, long ciLower, long ciUpper) {}
    public record LookupView(boolean available, UUID versionId, Integer referenceYear, String kind, String source, String method, String projectionMethod, BigDecimal confidenceLevel, LineView line) {}
    public record StaleView(UUID versionId, int referenceYear, int ageYears) {}
    public record Report(int totalAreas, int coveredAreas, BigDecimal coveragePercent, List<String> uncoveredAreas, Map<Integer, Integer> coveredAreasByYear, long pendingVersions, List<UUID> pendingVersionIds,
                         long approvedVersions, long supersededVersions, long rejectedVersions, int staleYears, List<StaleView> staleVersions, int smallCountThreshold) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    private final GeographyService geography;
    public PopulationService(JdbcTemplate db, Gate gate, AuditService audit, GeographyService geography) { this.db = db; this.gate = gate; this.audit = audit; this.geography = geography; }

    private static String approved(String v) { return "exists(select 1 from pop_event e where e.tenant_id=" + v + ".tenant_id and e.version_id=" + v + ".version_id and e.state='APPROVED')"; }
    private static String superseded(String v) { return "exists(select 1 from pop_version s where s.tenant_id=" + v + ".tenant_id and s.supersedes_version_id=" + v + ".version_id and " + approved("s") + ")"; }
    private static final String DECISION = "(select e.state from pop_event e where e.tenant_id=v.tenant_id and e.version_id=v.version_id)";

    private record Head(UUID id, int year, String kind, String source, String method, String projectionMethod, BigDecimal confidence, UUID supersedes, String reason, String hash, int lines, String createdBy, Instant createdAt, String state, boolean superseded, String decidedBy) {}
    private static final String HEAD = "select v.version_id,v.reference_year,v.kind,v.source,v.method,v.projection_method,v.confidence_level,v.supersedes_version_id,v.supersession_reason,v.content_hash,v.line_count,v.created_by,v.created_at,"
        + "coalesce(" + DECISION + ",'PROPOSED'),(" + superseded("v") + "),(select e.actor from pop_event e where e.tenant_id=v.tenant_id and e.version_id=v.version_id) from pop_version v ";
    private static Head mapHead(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
        return new Head(rs.getObject(1, UUID.class), rs.getInt(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getBigDecimal(7), rs.getObject(8, UUID.class), rs.getString(9), rs.getString(10), rs.getInt(11),
            rs.getString(12), rs.getTimestamp(13).toInstant(), rs.getString(14), rs.getBoolean(15), rs.getString(16));
    }
    private Head head(UUID t, UUID id) {
        var rows = db.query(HEAD + "where v.tenant_id=? and v.version_id=?", PopulationService::mapHead, t, id);
        if (rows.isEmpty()) throw new FoundationExceptions.Missing();
        return rows.getFirst();
    }
    private List<Cell> cells(UUID t, UUID id) {
        return db.query("select area_code,age_band,sex,population,ci_lower,ci_upper from pop_line where tenant_id=? and version_id=? order by area_code,sex,age_band limit " + MAX_LINES,
            (rs, n) -> new Cell(rs.getString(1), rs.getString(2), rs.getString(3), rs.getLong(4), rs.getLong(5), rs.getLong(6)), t, id);
    }
    private static LineView line(PopulationRules.Shown s, Map<String, String> names) { return new LineView(s.areaCode(), s.ageBand(), s.sex(), s.population(), s.ciLower(), s.ciUpper(), s.suppressed(), names.get(s.areaCode())); }
    /** The names of the areas in the boundaries this version was written for; an area without one keeps its code. */
    private Map<String, String> areaNames(UUID t, UUID version) {
        Map<String, String> out = new HashMap<>();
        db.query("select u.code,u.name from pop_version_geography g join geography_unit u on u.tenant_id=g.tenant_id and u.version_id=g.geography_version_id where g.tenant_id=? and g.version_id=?", rs -> { out.put(rs.getString(1), rs.getString(2)); }, t, version);
        return out;
    }
    private VersionView view(UUID t, UUID id, boolean withLines) {
        Head h = head(t, id);
        Map<String, String> names = withLines ? areaNames(t, id) : Map.of();
        List<LineView> lines = withLines ? PopulationRules.disclose(cells(t, id), Settings.smallCountThreshold(db, t)).stream().map(x -> line(x, names)).toList() : List.of();
        return new VersionView(h.id(), h.year(), h.kind(), h.kind().equals("PROJECTION"), h.source(), h.method(), h.projectionMethod(), h.confidence(), h.supersedes(), h.reason(), h.state(), h.superseded(), h.hash(), h.lines(),
            h.createdBy(), h.createdAt(), h.decidedBy(), lines,
            db.queryForList("select geography_version_id from pop_version_geography where tenant_id=? and version_id=?", UUID.class, t, id).stream().findFirst().orElse(null));
    }
    private static String header(ProposeCommand c, BigDecimal conf) {
        return String.join("|", String.valueOf(c.referenceYear()), c.kind(), c.source().trim(), c.method().trim(), c.projectionMethod() == null ? "" : c.projectionMethod().trim(), conf.toPlainString(),
            String.valueOf(c.supersedesVersionId()), c.supersessionReason() == null ? "" : c.supersessionReason().trim());
    }

    /** Proposes a version. Replay with the same identifier and content returns the stored version; the same identifier with different content is a conflict. */
    @Transactional
    public VersionView propose(Principal p, ProposeCommand c) {
        gate.require(p, "POPULATION_PROPOSE", PROPOSE);
        Check.required(c.versionId(), "versionId"); Check.in(c.kind(), Set.of("ESTIMATE", "PROJECTION"), "kind");
        Check.text(c.source(), 200, "source"); Check.text(c.method(), 500, "method");
        if (c.referenceYear() < 1950 || c.referenceYear() > 2100) throw new IllegalArgumentException("Invalid referenceYear");
        if (c.confidenceLevel() == null || c.confidenceLevel().compareTo(BigDecimal.valueOf(50)) < 0 || c.confidenceLevel().compareTo(new BigDecimal("99.9")) > 0) throw new IllegalArgumentException("Invalid confidenceLevel");
        boolean projection = c.kind().equals("PROJECTION");
        if (projection) Check.text(c.projectionMethod(), 500, "projectionMethod"); else if (c.projectionMethod() != null && !c.projectionMethod().isBlank()) throw new IllegalArgumentException("Invalid projectionMethod");
        if ((c.supersedesVersionId() == null) != (c.supersessionReason() == null || c.supersessionReason().isBlank())) throw new IllegalArgumentException("Invalid supersessionReason");
        if (c.supersessionReason() != null) Check.text(c.supersessionReason(), 300, "supersessionReason");
        if (c.lines() == null || c.lines().isEmpty() || c.lines().size() > MAX_LINES) throw new IllegalArgumentException("Invalid lines");
        List<Cell> cells = new ArrayList<>();
        for (LineInput l : c.lines()) {
            Check.match(l.areaCode(), AREA, "areaCode");
            if (l.population() == null || l.ciLower() == null || l.ciUpper() == null) throw new IllegalArgumentException("Invalid population");
            cells.add(new Cell(l.areaCode(), l.ageBand(), l.sex(), l.population(), l.ciLower(), l.ciUpper()));
        }
        String bad = PopulationRules.problem(cells);
        if (bad != null) throw new IllegalArgumentException("Invalid " + bad);
        BigDecimal conf = c.confidenceLevel().setScale(1, RoundingMode.HALF_UP);
        UUID t = p.scope().tenantId();
        String hash = PopulationRules.contentHash(header(c, conf), cells);
        var prior = db.query("select content_hash from pop_version where tenant_id=? and version_id=?", (rs, n) -> rs.getString(1), t, c.versionId());
        if (!prior.isEmpty()) { if (prior.getFirst().equals(hash)) return view(t, c.versionId(), true); throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        String ref = c.versionId().toString();
        int thisYear = LocalDate.now().getYear();
        if (!projection && c.referenceYear() > thisYear) throw gate.reject(p, "POPULATION_PROPOSE", "pop_version", ref, "population_denominators", "ESTIMATE_FOR_FUTURE_YEAR");
        UUID geoVersion = geography.publishedVersionAsOf(p.scope(), LocalDate.now());
        Set<String> inForce = geography.effectiveCodes(p.scope(), geoVersion, LocalDate.now());
        if (!inForce.containsAll(cells.stream().map(Cell::areaCode).collect(java.util.stream.Collectors.toSet()))) throw gate.reject(p, "POPULATION_PROPOSE", "pop_version", ref, "population_denominators", "GEOGRAPHY_NOT_EFFECTIVE");
        if (c.supersedesVersionId() != null) {
            var old = head(t, c.supersedesVersionId());
            if (!old.state().equals("APPROVED")) throw gate.reject(p, "POPULATION_PROPOSE", "pop_version", ref, "population_denominators", "SUPERSEDED_VERSION_NOT_APPROVED");
            if (old.superseded()) throw gate.reject(p, "POPULATION_PROPOSE", "pop_version", ref, "population_denominators", "ALREADY_SUPERSEDED");
            if (old.year() != c.referenceYear() || !old.kind().equals(c.kind())) throw gate.reject(p, "POPULATION_PROPOSE", "pop_version", ref, "population_denominators", "CORRECTION_MISMATCH");
            Set<String> have = new HashSet<>(); for (Cell x : cells) have.add(x.areaCode() + "|" + x.ageBand() + "|" + x.sex());
            for (Cell x : cells(t, c.supersedesVersionId())) if (!have.contains(x.areaCode() + "|" + x.ageBand() + "|" + x.sex())) throw gate.reject(p, "POPULATION_PROPOSE", "pop_version", ref, "population_denominators", "CORRECTION_INCOMPLETE");
        }
        db.update("insert into pop_version(tenant_id,version_id,reference_year,kind,source,method,projection_method,confidence_level,supersedes_version_id,supersession_reason,content_hash,line_count,created_by) values (?,?,?,?,?,?,?,?,?,?,?,?,?)",
            t, c.versionId(), c.referenceYear(), c.kind(), c.source().trim(), c.method().trim(), projection ? c.projectionMethod().trim() : null, conf, c.supersedesVersionId(),
            c.supersedesVersionId() == null ? null : c.supersessionReason().trim(), hash, cells.size(), p.actor());
        db.batchUpdate("insert into pop_line(tenant_id,version_id,area_code,age_band,sex,population,ci_lower,ci_upper) values (?,?,?,?,?,?,?,?)", cells, 500,
            (ps, x) -> { ps.setObject(1, t); ps.setObject(2, c.versionId()); ps.setString(3, x.areaCode()); ps.setString(4, x.ageBand()); ps.setString(5, x.sex()); ps.setLong(6, x.population()); ps.setLong(7, x.ciLower()); ps.setLong(8, x.ciUpper()); });
        if (geoVersion != null) db.update("insert into pop_version_geography(tenant_id,version_id,geography_version_id) values (?,?,?)", t, c.versionId(), geoVersion);
        audit.record(p, "POPULATION_PROPOSE", "pop_version", ref, "population_denominators", c.kind());
        return view(t, c.versionId(), true);
    }

    /** Approves or rejects a proposed version. Not by its proposer; approval needs step-up and cannot leave two current versions for the same cell and year. */
    @Transactional
    public VersionView decide(Principal p, UUID versionId, String decision, String approvalRef) {
        gate.require(p, "POPULATION_DECIDE", DECIDE);
        Check.in(decision, Set.of("APPROVE", "REJECT"), "decision"); Check.match(approvalRef, Check.REF, "approvalRef");
        UUID t = p.scope().tenantId();
        Head h = head(t, versionId);
        String target = decision.equals("APPROVE") ? "APPROVED" : "REJECTED";
        if (h.state().equals(target)) return view(t, versionId, true);
        if (!h.state().equals("PROPOSED")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + h.state());
        String ref = versionId.toString();
        if (p.actor().equals(h.createdBy())) throw gate.reject(p, "POPULATION_DECIDE", "pop_version", ref, "population_denominators", "SELF_REVIEW_POPULATION");
        if (target.equals("APPROVED")) {
            if (h.supersedes() != null && head(t, h.supersedes()).superseded()) throw gate.reject(p, "POPULATION_DECIDE", "pop_version", ref, "population_denominators", "ALREADY_SUPERSEDED");
            long clash = db.queryForObject("select count(*) from pop_line a join pop_line b on b.tenant_id=a.tenant_id and b.area_code=a.area_code and b.age_band=a.age_band and b.sex=a.sex join pop_version bv on bv.tenant_id=b.tenant_id and bv.version_id=b.version_id"
                + " where a.tenant_id=? and a.version_id=? and b.version_id<>a.version_id and bv.reference_year=? and bv.kind=? and " + approved("bv") + " and not " + superseded("bv") + " and bv.version_id is distinct from ?",
                Long.class, t, versionId, h.year(), h.kind(), h.supersedes());
            if (clash > 0) throw gate.reject(p, "POPULATION_DECIDE", "pop_version", ref, "population_denominators", "OVERLAPS_APPROVED_VERSION");
        }
        db.update("insert into pop_event(tenant_id,version_id,state,approval_ref,actor) values (?,?,?,?,?)", t, versionId, target, approvalRef, p.actor());
        audit.record(p, "POPULATION_DECIDE", "pop_version", ref, "population_denominators", target);
        return view(t, versionId, true);
    }

    /**
     * The denominator other modules use: the approved, current (not superseded) estimate for the cell and reference year, or null. Never zero. An approved estimate is preferred over an approved
     * projection for the same year. Internal (not exposed over HTTP): the calling module has already authorised its own user, and must apply disclosure to what it outputs.
     */
    @Transactional(readOnly = true)
    public Denominator approvedDenominator(Scope scope, String areaCode, String ageBand, String sex, int year) {
        DatabaseScope.bind(db, scope);
        if (areaCode == null || ageBand == null || sex == null) return null;
        return lookupRow(scope.tenantId(), areaCode, ageBand, sex, year);
    }
    private Denominator lookupRow(UUID t, String area, String band, String sex, int year) {
        var rows = db.query("select v.version_id,v.kind,v.source,v.method,v.projection_method,v.confidence_level,l.population,l.ci_lower,l.ci_upper from pop_line l join pop_version v on v.tenant_id=l.tenant_id and v.version_id=l.version_id"
            + " join pop_event d on d.tenant_id=v.tenant_id and d.version_id=v.version_id and d.state='APPROVED'"
            + " where l.tenant_id=? and l.area_code=? and l.age_band=? and l.sex=? and v.reference_year=? and l.population > 0 and not " + superseded("v") + " order by (v.kind='ESTIMATE') desc, d.seq desc limit 1",
            (rs, n) -> new Denominator(rs.getObject(1, UUID.class), area, band, sex, year, rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getBigDecimal(6), rs.getLong(7), rs.getLong(8), rs.getLong(9)), t, area, band, sex, year);
        return rows.isEmpty() ? null : rows.getFirst();
    }

    /** The disclosed lookup behind the screens: a cell under the threshold (or the total of an area that has one) is reported as suppressed, a missing one as not available. */
    @Transactional(readOnly = true)
    public LookupView lookup(Principal p, String areaCode, String ageBand, String sex, int year) {
        gate.require(p, "POPULATION_LOOKUP", READ);
        Check.match(areaCode, AREA, "areaCode");
        if (!PopulationRules.validBand(ageBand)) throw new IllegalArgumentException("Invalid ageBand");
        Check.in(sex, PopulationRules.SEXES, "sex");
        UUID t = p.scope().tenantId();
        Denominator d = lookupRow(t, areaCode, ageBand, sex, year);
        if (d == null) return new LookupView(false, null, null, null, null, null, null, null, null);
        List<Cell> area = db.query("select area_code,age_band,sex,population,ci_lower,ci_upper from pop_line where tenant_id=? and version_id=? and area_code=?",
            (rs, n) -> new Cell(rs.getString(1), rs.getString(2), rs.getString(3), rs.getLong(4), rs.getLong(5), rs.getLong(6)), t, d.versionId(), areaCode);
        var shown = PopulationRules.disclose(area, Settings.smallCountThreshold(db, t)).stream().filter(s -> s.ageBand().equals(ageBand) && s.sex().equals(sex)).findFirst().orElseThrow();
        return new LookupView(true, d.versionId(), d.referenceYear(), d.kind(), d.source(), d.method(), d.projectionMethod(), d.confidenceLevel(), line(shown, areaNames(t, d.versionId())));
    }

    @Transactional(readOnly = true)
    public VersionView detail(Principal p, UUID id) { gate.require(p, "POPULATION_READ", READ); return view(p.scope().tenantId(), id, true); }

    /** Every version, read page by page; the web reads listPage. */
    @Transactional(readOnly = true)
    public List<VersionView> list(Principal p) { return Keyset.all((c, n) -> listPage(p, c, n)); }

    /** Newest first (the reference year is shown on each row). */
    @Transactional(readOnly = true)
    public Keyset.Page<VersionView> listPage(Principal p, String cursor, Integer limit) {
        gate.require(p, "POPULATION_LIST", READ);
        UUID t = p.scope().tenantId();
        return Keyset.ofIds(db, "pop_version", "version_id", "created_at", "", t, new Object[0], cursor, limit, i -> view(t, i, false));
    }

    @Transactional(readOnly = true)
    public Report report(Principal p, int staleYears) {
        gate.require(p, "POPULATION_REPORT", READ);
        if (staleYears < 1 || staleYears > 50) throw new IllegalArgumentException("Invalid staleYears");
        UUID t = p.scope().tenantId();
        LocalDate today = LocalDate.now();
        Set<String> areas = geography.effectiveCodes(p.scope(), today);
        String current = " and " + approved("v") + " and not " + superseded("v");
        Set<String> covered = new TreeSet<>(db.queryForList("select distinct l.area_code from pop_line l join pop_version v on v.tenant_id=l.tenant_id and v.version_id=l.version_id where l.tenant_id=?" + current, String.class, t));
        covered.retainAll(areas);
        Map<Integer, Integer> byYear = new TreeMap<>();
        db.query("select v.reference_year,l.area_code from pop_line l join pop_version v on v.tenant_id=l.tenant_id and v.version_id=l.version_id where l.tenant_id=?" + current + " group by v.reference_year,l.area_code",
            rs -> { if (areas.contains(rs.getString(2))) byYear.merge(rs.getInt(1), 1, Integer::sum); }, t);
        List<String> uncovered = areas.stream().filter(a -> !covered.contains(a)).toList();
        BigDecimal pct = areas.isEmpty() ? null : BigDecimal.valueOf(covered.size() * 100L).divide(BigDecimal.valueOf(areas.size()), 1, RoundingMode.HALF_UP);
        List<UUID> pending = db.queryForList("select v.version_id from pop_version v where v.tenant_id=? and not exists(select 1 from pop_event e where e.tenant_id=v.tenant_id and e.version_id=v.version_id) order by v.created_at", UUID.class, t);
        long pendingAll = db.queryForObject("select count(*) from pop_version v where v.tenant_id=? and not exists(select 1 from pop_event e where e.tenant_id=v.tenant_id and e.version_id=v.version_id)", Long.class, t);
        long approvedCount = db.queryForObject("select count(*) from pop_version v where v.tenant_id=?" + current, Long.class, t);
        long supersededCount = db.queryForObject("select count(*) from pop_version v where v.tenant_id=? and " + superseded("v"), Long.class, t);
        long rejected = db.queryForObject("select count(*) from pop_event where tenant_id=? and state='REJECTED'", Long.class, t);
        int thisYear = today.getYear();
        List<StaleView> stale = db.query("select v.version_id,v.reference_year from pop_version v where v.tenant_id=?" + current + " order by v.reference_year,v.version_id", (rs, n) -> new StaleView(rs.getObject(1, UUID.class), rs.getInt(2), thisYear - rs.getInt(2)), t)
            .stream().filter(s -> PopulationRules.stale(s.referenceYear(), thisYear, staleYears)).toList();
        return new Report(areas.size(), covered.size(), pct, uncovered, byYear, pendingAll, pending, approvedCount, supersededCount, rejected, staleYears, stale, Settings.smallCountThreshold(db, t));
    }
}

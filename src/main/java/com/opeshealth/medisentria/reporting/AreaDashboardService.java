package com.opeshealth.medisentria.reporting;

import com.opeshealth.medisentria.foundation.settings.Settings;
import com.opeshealth.medisentria.Scope;
import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.facility.FacilityService;
import com.opeshealth.medisentria.foundation.facility.FacilityService.AreaFacility;
import com.opeshealth.medisentria.foundation.geography.GeographyService;
import com.opeshealth.medisentria.foundation.geography.GeographyService.UnitView;
import com.opeshealth.medisentria.civilregistration.CivilRegistrationService;
import com.opeshealth.medisentria.logistics.ColdChainService;
import com.opeshealth.medisentria.logistics.CommodityService;
import com.opeshealth.medisentria.programmes.ImmunisationService;
import com.opeshealth.medisentria.surveillance.MortalityService;
import com.opeshealth.medisentria.surveillance.SurveillanceService;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.*;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Facility, district and region dashboards. Aggregates only, each figure carrying its source freshness, and a missing figure is NO_DATA, never zero.
 *
 * Facility dashboard: for a person holding facility-scoped grants. Every source is read through the owning service and authorised by that service's own
 * requirement, at the facility scopes the person holds for exactly that requirement. A source the person may not read stays NOT_PERMITTED; a tenant-wide grant never
 * turns this into an all-facility view (use the national dashboard for that). Nothing here widens scope.
 *
 * District and region dashboards: for the roles district_data_officer / regional_data_officer, granted over exactly one published area ("area:CODE", approved by a
 * different person under the usual access-grant rules). The hierarchy facility to health area to district to region comes from the published geography in force today.
 * A figure is read for the facilities inside the granted area only; small counts are suppressed and a total is withheld when a row is (reporting/AreaDisclosure).
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class AreaDashboardService {
    static final Set<String> PURPOSE = Set.of("area_dashboard");
    static final Pattern AREA = Pattern.compile("[A-Z0-9][A-Z0-9_.-]{1,39}");
    public static final Gate.Requirement DISTRICT = Gate.Requirement.of(Set.of("district_data_officer"), PURPOSE, false);
    public static final Gate.Requirement REGION = Gate.Requirement.of(Set.of("regional_data_officer"), PURPOSE, false);
    /** Registers the capability key only: no role is named "facility_dashboard_page", so this is never held as a tenant grant. The real decision is {@link #capabilities}. */
    public static final Gate.Requirement FACILITY_PAGE = Gate.Requirement.of(Set.of("facility_dashboard_page"), PURPOSE, false);
    static final int MAX_FACILITY_ROWS = 50, MAX_AREA_ROWS = 200;

    /** Sources and the owning service requirement that authorises each one for a facility-scoped person. */
    static final Map<String, Gate.Requirement> SOURCES = new LinkedHashMap<>();
    static {
        SOURCES.put("SURVEILLANCE", SurveillanceService.READ);
        SOURCES.put("REPORTING", PerformanceService.READ);
        SOURCES.put("STOCK", CommodityService.READ);
        SOURCES.put("QUALITY", DataQualityService.READ);
        SOURCES.put("COLD_CHAIN", ColdChainService.READ);
        SOURCES.put("MORTALITY", MortalityService.REPORT);
        SOURCES.put("CIVIL", CivilRegistrationService.READ);
        SOURCES.put("IMMUNISATION", ImmunisationService.READ);
    }
    public static final String NO_DENOMINATOR = "NO_DENOMINATOR";
    /** Percentages are carried as tenths of a percent (the page divides by ten); these keys are derived from counts and a denominator, never read directly. */
    static final Set<String> PERCENT_KEYS = Set.of("IMM_FIRST_DOSE_COVERAGE", "IMM_LAST_DOSE_COVERAGE", "IMM_DROPOUT");
    static final List<Metric> IMM_METRICS = List.of(new Metric("IMM_FIRST_DOSE_COVERAGE", "IMMUNISATION"), new Metric("IMM_LAST_DOSE_COVERAGE", "IMMUNISATION"), new Metric("IMM_DROPOUT", "IMMUNISATION"));
    static final List<Metric> EXTRA_METRICS = List.of(new Metric("COLD_EXCURSIONS_OPEN", "COLD_CHAIN"), new Metric("COLD_QUARANTINES_OPEN", "COLD_CHAIN"),
        new Metric("MORTALITY_OUTCOMES_MISSING", "MORTALITY"), new Metric("MORTALITY_DEATHS_UNCODED", "MORTALITY"),
        new Metric("CIVIL_NOTICES_PENDING", "CIVIL"), new Metric("CIVIL_NOTICES_REJECTED", "CIVIL"), new Metric("CIVIL_DEATHS_NOT_REGISTERED", "CIVIL"));
    record Metric(String key, String source) {}
    static final List<Metric> FACILITY_METRICS = List.of(new Metric("SIGNALS_AWAITING", "SURVEILLANCE"), new Metric("NOTIFICATIONS_AWAITING", "SURVEILLANCE"), new Metric("NOTIFICATIONS_OVERDUE", "SURVEILLANCE"),
        new Metric("REPORTS_DUE", "REPORTING"), new Metric("REPORTS_OVERDUE", "REPORTING"), new Metric("FOLLOW_UPS_MINE", "REPORTING"),
        new Metric("STOCKOUTS", "STOCK"), new Metric("STOCK_EXPIRY_RISK", "STOCK"), new Metric("QUALITY_ISSUES_OPEN", "QUALITY"));
    static final List<Metric> FACILITY_ALL = concat(FACILITY_METRICS, EXTRA_METRICS);
    static final List<Metric> AREA_METRICS = List.of(new Metric("SIGNALS_AWAITING", "SURVEILLANCE"), new Metric("NOTIFICATIONS_AWAITING", "SURVEILLANCE"), new Metric("NOTIFICATIONS_OVERDUE", "SURVEILLANCE"),
        new Metric("REPORTS_DUE", "REPORTING"), new Metric("REPORTS_OVERDUE", "REPORTING"), new Metric("FOLLOW_UPS_OPEN", "REPORTING"),
        new Metric("STOCKOUTS", "STOCK"), new Metric("STOCK_EXPIRY_RISK", "STOCK"), new Metric("STOCK_NOT_REPORTING", "STOCK"), new Metric("QUALITY_ISSUES_OPEN", "QUALITY"));
    static final List<Metric> AREA_ALL = concat(AREA_METRICS, EXTRA_METRICS);
    private static List<Metric> concat(List<Metric> a, List<Metric> b) { List<Metric> l = new ArrayList<>(a); l.addAll(b); return List.copyOf(l); }

    public record FigureView(String key, Long value, String status, String source, String freshness) {}
    public record FeedView(String source, Instant lastReceived, String freshness) {}
    public record RowView(String code, String name, String level, String facilityRef, String district, String region, int facilities, List<FigureView> figures) {}
    public record AreaOption(String code, String name) {}
    /** {@code tracerVaccine} and {@code coverageYear} describe the immunisation figures (null when no approved schedule or no approved denominator year applies). */
    public record View(String level, String areaCode, String areaName, List<AreaOption> areas, List<RowView> rows, RowView total, List<FeedView> feeds, int smallCellThreshold,
                       boolean rowsCapped, int facilityCount, Instant generatedAt, String tracerVaccine, Integer coverageYear) {}

    private final org.springframework.jdbc.core.JdbcTemplate db;
    private final Gate gate;
    private final SurveillanceService surveillance;
    private final PerformanceService performance;
    private final CommodityService commodity;
    private final DataQualityService quality;
    private final FacilityService facilities;
    private final GeographyService geography;
    private final ColdChainService coldChain;
    private final MortalityService mortality;
    private final CivilRegistrationService civil;
    private final ImmunisationService immunisation;
    private final PopulationService population;
    public AreaDashboardService(org.springframework.jdbc.core.JdbcTemplate db, Gate gate, SurveillanceService surveillance, PerformanceService performance, CommodityService commodity, DataQualityService quality, FacilityService facilities, GeographyService geography,
                                ColdChainService coldChain, MortalityService mortality, CivilRegistrationService civil, ImmunisationService immunisation, PopulationService population) {
        this.db = db; this.gate = gate; this.surveillance = surveillance; this.performance = performance; this.commodity = commodity; this.quality = quality; this.facilities = facilities; this.geography = geography;
        this.coldChain = coldChain; this.mortality = mortality; this.civil = civil; this.immunisation = immunisation; this.population = population;
    }

    // ---------- capability display (not authorisation: every request is authorised again) ----------
    public static List<String> capabilities(Gate.Held held) {
        List<String> keys = new ArrayList<>();
        if (SOURCES.values().stream().anyMatch(r -> !facilityScopes(held.scopesFor(r)).isEmpty())) keys.add("dashboard.facility.read");
        if (!held.areasFor(DISTRICT).isEmpty()) keys.add("dashboard.district.read");
        if (!held.areasFor(REGION).isEmpty()) keys.add("dashboard.region.read");
        return keys;
    }

    /** Facility ids in a held scope set; a tenant-wide grant contributes nothing (that is not a facility-scoped person). */
    static Set<UUID> facilityScopes(Set<String> held) {
        Set<UUID> out = new TreeSet<>();
        for (String s : held) if (s.startsWith("facility:")) { try { out.add(UUID.fromString(s.substring("facility:".length()))); } catch (IllegalArgumentException ignored) { /* not a facility */ } }
        return out;
    }

    // ---------- hierarchy ----------
    static final class Tree {
        private final Map<String, UnitView> byCode = new HashMap<>();
        Tree(List<UnitView> units) { units.forEach(u -> byCode.put(u.code(), u)); }
        /** Units of one level under one parent (a null parent lists the whole level), by name. */
        List<UnitView> children(String level, String parent) { return byCode.values().stream().filter(u -> level.equals(u.level()) && (parent == null || within(u.code(), parent))).sorted(Comparator.comparing(UnitView::name).thenComparing(UnitView::code)).toList(); }
        boolean has(String code) { return byCode.containsKey(code); }
        String name(String code) { UnitView u = byCode.get(code); return u == null ? null : u.name(); }
        String level(String code) { UnitView u = byCode.get(code); return u == null ? null : u.level(); }
        /** The code and every ancestor, nearest first. Empty when the code is not in force. */
        List<String> chain(String code) {
            List<String> out = new ArrayList<>();
            String c = code;
            while (c != null && byCode.containsKey(c) && out.size() < 5) { out.add(c); c = byCode.get(c).parentCode(); }
            return out;
        }
        String ancestorAt(String code, String level) { return chain(code).stream().filter(c -> level.equals(level(c))).findFirst().orElse(null); }
        boolean within(String code, String area) { return chain(code).contains(area); }
    }
    private Tree tree(Scope scope) { return new Tree(geography.unitsEffective(scope, LocalDate.now())); }

    // ---------- reading the owning services ----------
    /** Raw values by metric key (null when that source has no data for these facilities) and the latest data time per source. */
    private record Raw(Map<String, Long> values, Map<String, Instant> marks, String tracer) {}

    private Raw read(Principal p, Set<UUID> fac, Collection<String> sources, int year) {
        Map<String, Long> v = new HashMap<>();
        Map<String, Instant> m = new HashMap<>();
        String tracer = null;
        if (fac.isEmpty()) return new Raw(v, m, null);
        if (sources.contains("SURVEILLANCE")) {
            Instant w = surveillance.watermarkForFacilities(p, fac);
            m.put("SURVEILLANCE", w);
            if (w != null) { var r = surveillance.reportForFacilities(p, fac);
                v.put("SIGNALS_AWAITING", r.signalsPendingClassification()); v.put("NOTIFICATIONS_AWAITING", r.notificationsAwaitingReceipt()); v.put("NOTIFICATIONS_OVERDUE", r.notificationsOverdue()); }
        }
        if (sources.contains("REPORTING")) {
            var r = performance.figuresForFacilities(p, fac);
            m.put("REPORTING", r.watermark());
            if (r.watermark() != null) { v.put("REPORTS_DUE", r.reportsDue()); v.put("REPORTS_OVERDUE", r.reportsOverdue()); v.put("FOLLOW_UPS_OPEN", r.followUpsOpen()); v.put("FOLLOW_UPS_MINE", r.followUpsAssignedToCaller()); }
        }
        if (sources.contains("STOCK")) {
            var r = commodity.reportForFacilities(p, fac);
            m.put("STOCK", r.sourceWatermark());
            if (r.sourceWatermark() != null) { v.put("STOCKOUTS", r.stockouts()); v.put("STOCK_EXPIRY_RISK", r.expired() + r.expiryRisk()); v.put("STOCK_NOT_REPORTING", r.activeFacilitiesNotReporting()); }
        }
        if (sources.contains("QUALITY")) {
            var r = quality.figuresForFacilities(p, fac);
            m.put("QUALITY", r.lastCheck());
            if (r.lastCheck() != null) v.put("QUALITY_ISSUES_OPEN", r.unresolved());
        }
        if (sources.contains("COLD_CHAIN")) {
            var r = coldChain.figuresForFacilities(p, fac);
            m.put("COLD_CHAIN", r.watermark());
            if (r.watermark() != null) { v.put("COLD_EXCURSIONS_OPEN", r.openExcursions()); v.put("COLD_QUARANTINES_OPEN", r.openQuarantines()); }
        }
        if (sources.contains("MORTALITY")) {
            var r = mortality.figuresForFacilities(p, fac);
            m.put("MORTALITY", r.watermark());
            if (r.outcomesMissing() != null) v.put("MORTALITY_OUTCOMES_MISSING", r.outcomesMissing());
            if (r.deathsUncoded() != null) v.put("MORTALITY_DEATHS_UNCODED", r.deathsUncoded());
        }
        if (sources.contains("CIVIL")) {
            var r = civil.figuresForFacilities(p, fac);
            m.put("CIVIL", r.watermark());
            if (r.noticesPending() != null) { v.put("CIVIL_NOTICES_PENDING", r.noticesPending()); v.put("CIVIL_NOTICES_REJECTED", r.noticesRejected()); }
            if (r.deathsNotRegistered() != null) v.put("CIVIL_DEATHS_NOT_REGISTERED", r.deathsNotRegistered());
        }
        if (sources.contains("IMMUNISATION")) {
            var r = immunisation.tracerDosesForFacilities(p, fac, year);
            m.put("IMMUNISATION", r == null ? null : r.watermark());
            if (r != null) { tracer = r.vaccineCode(); v.put("IMM_FIRST", r.firstDoses()); v.put("IMM_LAST", r.lastDoses()); v.put("IMM_MULTI", r.lastDoseNumber() > 1 ? 1L : 0L); }
        }
        return new Raw(v, m, tracer);
    }

    private static String fresh(Instant mark, Instant now, java.time.Duration staleAfter) { return Disclosure.freshness(mark, now, staleAfter); }

    // ---------- immunisation figures derived from counts and an approved denominator ----------
    private static FigureView facilityImm(Metric m, Raw raw, boolean readable, Instant now, java.time.Duration staleAfter) {
        if (!readable) return new FigureView(m.key(), null, "NOT_PERMITTED", m.source(), "NOT_PERMITTED");
        String fr = fresh(raw.marks().get("IMMUNISATION"), now, staleAfter);
        Long first = raw.values().get("IMM_FIRST"), last = raw.values().get("IMM_LAST");
        if (first == null || last == null) return new FigureView(m.key(), null, AreaDisclosure.NO_DATA, m.source(), fr);
        // A facility has no catchment population, so there is never an approved denominator for coverage at a facility.
        if (!m.key().equals("IMM_DROPOUT")) return new FigureView(m.key(), null, NO_DENOMINATOR, m.source(), fr);
        boolean computable = raw.values().getOrDefault("IMM_MULTI", 0L) == 1 && first > 0 && last <= first;
        return computable ? new FigureView(m.key(), tenths(first - last, first), AreaDisclosure.OK, m.source(), fr) : new FigureView(m.key(), null, AreaDisclosure.NO_DATA, m.source(), fr);
    }
    private static long tenths(long part, long whole) { return Math.round(1000.0 * part / whole); }
    private static String worst(String a, String b) {
        for (String s : List.of(AreaDisclosure.SUPPRESSED, AreaDisclosure.LINKED, AreaDisclosure.NO_DATA)) if (s.equals(a) || s.equals(b)) return s;
        return AreaDisclosure.OK;
    }
    private static FigureView coverage(String key, AreaDisclosure.Cell count, Long denominator, String fr) {
        if (!AreaDisclosure.OK.equals(count.status())) return new FigureView(key, null, count.status(), "IMMUNISATION", fr);
        if (denominator == null) return new FigureView(key, null, NO_DENOMINATOR, "IMMUNISATION", fr);
        return new FigureView(key, tenths(count.value(), denominator), AreaDisclosure.OK, "IMMUNISATION", fr);
    }
    private static FigureView dropout(AreaDisclosure.Cell first, AreaDisclosure.Cell last, boolean multi, String fr) {
        String st = worst(first.status(), last.status());
        if (!AreaDisclosure.OK.equals(st)) return new FigureView("IMM_DROPOUT", null, st, "IMMUNISATION", fr);
        if (!multi || first.value() == 0 || last.value() > first.value()) return new FigureView("IMM_DROPOUT", null, AreaDisclosure.NO_DATA, "IMMUNISATION", fr);
        return new FigureView("IMM_DROPOUT", tenths(first.value() - last.value(), first.value()), AreaDisclosure.OK, "IMMUNISATION", fr);
    }
    /** An approved denominator for the area at that year, only when large enough to be shown (a smaller one is treated as absent). */
    private Long denominator(Principal p, String code, int year) {
        if (code == null) return null;
        var d = population.approvedDenominator(p.scope(), code, ImmunisationService.COVERAGE_BAND, "all", year);
        return d == null || d.population() < Settings.smallCountThreshold(db, p.scope().tenantId()) ? null : d.population();
    }

    // ---------- facility dashboard ----------
    @Transactional(readOnly = true)
    public View facility(Principal p) {
        gate.requireAuthenticated(p, "FACILITY_DASHBOARD_READ");
        Map<String, Set<UUID>> allowed = new LinkedHashMap<>();
        Set<UUID> union = new TreeSet<>();
        SOURCES.forEach((source, req) -> { Set<UUID> f = facilityScopes(gate.heldScopes(p, req)); allowed.put(source, f); union.addAll(f); });
        if (union.isEmpty()) throw gate.deny(p, "FACILITY_DASHBOARD_READ", "dashboard_facility", "NO_ACTIVE_GRANT", "area_dashboard");
        Instant now = Instant.now();
        java.time.Duration staleAfter = Settings.feedStaleAfter(db, p.scope().tenantId());
        int threshold = Settings.smallCountThreshold(db, p.scope().tenantId());
        int year = LocalDate.now().getYear();
        String tracer = null;
        Tree tree = tree(p.scope());
        List<AreaFacility> known = facilities.facilityAreas(p.scope(), union);
        Map<UUID, AreaFacility> byRef = new HashMap<>(); known.forEach(f -> byRef.put(f.facilityRef(), f));
        List<UUID> shown = union.stream().sorted(Comparator.comparing((UUID u) -> byRef.containsKey(u) ? byRef.get(u).officialCode() : "~" + u)).limit(MAX_FACILITY_ROWS).toList();
        List<RowView> rows = new ArrayList<>();
        Map<String, Instant> latest = new HashMap<>();
        for (UUID f : shown) {
            Set<String> readable = new LinkedHashSet<>();
            allowed.forEach((s, set) -> { if (set.contains(f)) readable.add(s); });
            Raw raw = read(p, Set.of(f), readable, year);
            if (tracer == null) tracer = raw.tracer();
            raw.marks().forEach((s, w) -> { if (w != null) latest.merge(s, w, (a, b) -> a.isAfter(b) ? a : b); });
            List<FigureView> figs = new ArrayList<>();
            for (Metric m : FACILITY_ALL) {
                if (!readable.contains(m.source())) { figs.add(new FigureView(m.key(), null, "NOT_PERMITTED", m.source(), "NOT_PERMITTED")); continue; }
                Long v = raw.values().get(m.key());
                figs.add(new FigureView(m.key(), v, v == null ? AreaDisclosure.NO_DATA : AreaDisclosure.OK, m.source(), fresh(raw.marks().get(m.source()), now, staleAfter)));
            }
            for (Metric m : IMM_METRICS) figs.add(facilityImm(m, raw, readable.contains("IMMUNISATION"), now, staleAfter));
            AreaFacility af = byRef.get(f);
            String g = af == null ? null : af.geographyCode();
            rows.add(new RowView(af == null ? null : af.officialCode(), af == null ? null : af.name(), "FACILITY", f.toString(),
                g == null ? null : tree.name(tree.ancestorAt(g, "DISTRICT")), g == null ? null : tree.name(tree.ancestorAt(g, "REGION")), 1, figs));
        }
        List<FeedView> feeds = new ArrayList<>();
        allowed.forEach((s, set) -> { if (!set.isEmpty()) feeds.add(new FeedView(s, latest.get(s), fresh(latest.get(s), now, staleAfter))); });
        return new View("FACILITY", null, null, List.of(), rows, null, feeds, threshold, union.size() > MAX_FACILITY_ROWS, union.size(), now, tracer, null);
    }

    // ---------- district and region dashboards ----------
    @Transactional(readOnly = true)
    public View district(Principal p, String area) { return area(p, "DISTRICT", DISTRICT, "DISTRICT_DASHBOARD_READ", area); }

    @Transactional(readOnly = true)
    public View region(Principal p, String area) { return area(p, "REGION", REGION, "REGION_DASHBOARD_READ", area); }

    private View area(Principal p, String level, Gate.Requirement req, String action, String requested) {
        Set<String> held = gate.requireAreas(p, action, req);
        if (requested != null && !requested.isBlank()) Check.match(requested, AREA, "area");
        Tree tree = tree(p.scope());
        List<AreaOption> options = held.stream().filter(c -> level.equals(tree.level(c))).map(c -> new AreaOption(c, tree.name(c))).toList();
        if (requested != null && !requested.isBlank() && !held.contains(requested)) throw gate.deny(p, action, "area:" + requested, "AREA_NOT_GRANTED", "area_dashboard");
        if (options.isEmpty()) throw gate.reject(p, action, "geography_unit", String.join(",", held), "area_dashboard", "AREA_NOT_IN_FORCE");
        AreaOption chosen = requested == null || requested.isBlank() ? options.getFirst() : options.stream().filter(o -> o.code().equals(requested)).findFirst()
            .orElseThrow(() -> gate.reject(p, action, "geography_unit", requested, "area_dashboard", "AREA_NOT_IN_FORCE"));
        // The rights were checked above; the figures depend on the area and, for the list to choose from, on the areas held.
        return KeptFigures.read(p, "area|" + level + "|" + chosen.code() + "|" + new TreeSet<>(held), () -> areaFigures(p, level, tree, options, chosen));
    }
    private View areaFigures(Principal p, String level, Tree tree, List<AreaOption> options, AreaOption chosen) {
        Instant now = Instant.now();
        java.time.Duration staleAfter = Settings.feedStaleAfter(db, p.scope().tenantId());
        int threshold = Settings.smallCountThreshold(db, p.scope().tenantId());
        List<AreaFacility> inside = facilities.activeFacilityAreas(p.scope()).stream().filter(f -> tree.within(f.geographyCode(), chosen.code())).toList();
        Set<UUID> all = new TreeSet<>(); inside.forEach(f -> all.add(f.facilityRef()));
        // Rows: each facility of a district; each district of a region (facilities registered above district level form one unassigned row).
        record Group(String code, String name, String level, String facilityRef, String district, String region, Set<UUID> fac) {}
        List<Group> groups = new ArrayList<>();
        String regionName = tree.name(tree.ancestorAt(chosen.code(), "REGION"));
        if (level.equals("DISTRICT")) {
            for (AreaFacility f : inside) groups.add(new Group(f.officialCode(), f.name(), "FACILITY", f.facilityRef().toString(), chosen.name(), regionName, Set.of(f.facilityRef())));
        } else {
            Map<String, Set<UUID>> byDistrict = new TreeMap<>();
            for (AreaFacility f : inside) byDistrict.computeIfAbsent(Optional.ofNullable(tree.ancestorAt(f.geographyCode(), "DISTRICT")).orElse(""), k -> new TreeSet<>()).add(f.facilityRef());
            byDistrict.forEach((code, set) -> groups.add(new Group(code.isEmpty() ? null : code, code.isEmpty() ? null : tree.name(code), "DISTRICT", null, code.isEmpty() ? null : tree.name(code), chosen.name(), set)));
        }
        // Disclosure is decided over ALL groups, then only the first rows are listed: an omitted small group still withholds the total.
        boolean capped = groups.size() > MAX_AREA_ROWS;
        Collection<String> sources = SOURCES.keySet();
        // Coverage year: the latest of this and the two previous years for which the chosen area has an approved denominator; doses are counted in that year.
        int thisYear = LocalDate.now().getYear(), year = thisYear;
        Integer denominatorYear = null;
        for (int y = thisYear; y >= thisYear - 2 && denominatorYear == null; y--) if (denominator(p, chosen.code(), y) != null) { denominatorYear = y; year = y; }
        final int countYear = year;
        Raw total = read(p, all, sources, countYear);
        List<Raw> raws = groups.stream().map(g -> read(p, g.fac(), sources, countYear)).toList();
        List<Group> shown = capped ? groups.subList(0, MAX_AREA_ROWS) : groups;
        List<List<FigureView>> figs = new ArrayList<>();
        for (int i = 0; i <= groups.size(); i++) figs.add(new ArrayList<>());
        for (Metric m : AREA_ALL) {
            var r = AreaDisclosure.apply(total.values().get(m.key()), raws.stream().map(x -> x.values().get(m.key())).toList(), threshold);
            for (int i = 0; i < groups.size(); i++) figs.get(i).add(new FigureView(m.key(), r.rows().get(i).value(), r.rows().get(i).status(), m.source(), fresh(raws.get(i).marks().get(m.source()), now, staleAfter)));
            figs.getLast().add(new FigureView(m.key(), r.total().value(), r.total().status(), m.source(), fresh(total.marks().get(m.source()), now, staleAfter)));
        }
        // Immunisation: counts go through the same small-count rules; a percentage appears only from a count that is shown and an approved denominator, otherwise the reason is named.
        var firsts = AreaDisclosure.apply(total.values().get("IMM_FIRST"), raws.stream().map(x -> x.values().get("IMM_FIRST")).toList(), threshold);
        var lasts = AreaDisclosure.apply(total.values().get("IMM_LAST"), raws.stream().map(x -> x.values().get("IMM_LAST")).toList(), threshold);
        boolean multi = total.values().getOrDefault("IMM_MULTI", 0L) == 1;
        for (int i = 0; i <= groups.size(); i++) {
            boolean isTotal = i == groups.size();
            var f = isTotal ? firsts.total() : firsts.rows().get(i);
            var l = isTotal ? lasts.total() : lasts.rows().get(i);
            Long den = isTotal ? denominator(p, chosen.code(), countYear) : level.equals("REGION") ? denominator(p, groups.get(i).code(), countYear) : null;
            String fr = fresh((isTotal ? total : raws.get(i)).marks().get("IMMUNISATION"), now, staleAfter);
            figs.get(i).add(coverage("IMM_FIRST_DOSE_COVERAGE", f, den, fr));
            figs.get(i).add(coverage("IMM_LAST_DOSE_COVERAGE", l, den, fr));
            figs.get(i).add(dropout(f, l, multi, fr));
        }
        List<RowView> rows = new ArrayList<>();
        for (int i = 0; i < shown.size(); i++) { Group g = shown.get(i); rows.add(new RowView(g.code(), g.name(), g.level(), g.facilityRef(), g.district(), g.region(), g.fac().size(), figs.get(i))); }
        RowView totalRow = new RowView(chosen.code(), chosen.name(), level, null, level.equals("DISTRICT") ? chosen.name() : null, level.equals("DISTRICT") ? regionName : chosen.name(), all.size(), figs.getLast());
        List<FeedView> feeds = sources.stream().map(s -> new FeedView(s, total.marks().get(s), fresh(total.marks().get(s), now, staleAfter))).toList();
        return new View(level, chosen.code(), chosen.name(), options, rows, totalRow, feeds, threshold, capped, all.size(), now, total.tracer(), denominatorYear);
    }
}

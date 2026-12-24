package com.opeshealth.medisentria.reporting;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.facility.FacilityService;
import com.opeshealth.medisentria.foundation.geography.GeographyService;
import com.opeshealth.medisentria.foundation.settings.Settings;
import com.opeshealth.medisentria.programmes.ImmunisationService;
import com.opeshealth.medisentria.programmes.MalariaService;
import com.opeshealth.medisentria.reporting.AreaDisclosure.Cell;
import com.opeshealth.medisentria.surveillance.SurveillanceService;
import java.time.*;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * MS-01 national dashboard by period, programme and area: whole months only, national to region to district to facility, with a monthly trend. Same tenant-wide read rule as the
 * national figures. Counts come from the owning modules; every count is disclosure-controlled ({@link AreaDisclosure#rounded}) because the reader chooses what to compare.
 * An area whose facilities never sent anything for a source is NO_DATA, never zero.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class DashboardExploreService {
    public static final int MAX_MONTHS = 36, DEFAULT_MONTHS = 12;
    static final Map<String, List<String>> KEYS = new LinkedHashMap<>();
    static {
        KEYS.put("SURVEILLANCE", List.of("SURVEILLANCE_SIGNALS_CLASSIFIED", "SURVEILLANCE_NOTIFICATIONS_ON_TIME", "SURVEILLANCE_NOTIFICATIONS_OVERDUE"));
        KEYS.put("MALARIA", List.of("MALARIA_CONFIRMED_CASES", "MALARIA_TESTED", "MALARIA_TESTED_POSITIVE", "MALARIA_DEATHS"));
        KEYS.put("IMMUNISATION", List.of("IMMUNISATION_ACTIVE_DOSES"));
    }

    public record AreaRef(String code, String name, String level) {}
    public record Point(String month, Long value, String status) {}
    public record Measure(String key, String source, String freshness, Cell total, List<Point> trend) {}
    /** kind is AREA (code opens it), FACILITY, or UNPLACED (data that names no facility in a published area). Cells follow the order of the measures. */
    public record Row(String kind, String code, String name, List<Cell> cells) {}
    public record Explore(String from, String to, String programme, AreaRef area, List<AreaRef> path, List<AreaRef> regions, String rowLevel, List<Measure> measures, List<Row> rows, int smallCellThreshold, Instant generatedAt) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final Indicators indicators;
    private final SurveillanceService surveillance;
    private final MalariaService malaria;
    private final ImmunisationService immunisation;
    private final FacilityService facilities;
    private final GeographyService geography;
    public DashboardExploreService(JdbcTemplate db, Gate gate, Indicators indicators, SurveillanceService surveillance, MalariaService malaria, ImmunisationService immunisation, FacilityService facilities, GeographyService geography) {
        this.db = db; this.gate = gate; this.indicators = indicators; this.surveillance = surveillance; this.malaria = malaria; this.immunisation = immunisation; this.facilities = facilities; this.geography = geography;
    }

    @Transactional(readOnly = true)
    public Explore explore(Principal p, String fromMonth, String toMonth, String programme, String areaCode) {
        gate.require(p, "DASHBOARD_READ", DashboardService.READ);
        YearMonth now = YearMonth.now(), to = PlaceGroups.month(toMonth, now, "to"), from = PlaceGroups.month(fromMonth, to.minusMonths(DEFAULT_MONTHS - 1), "from");
        if (to.isAfter(now)) throw new IllegalArgumentException("Invalid to");
        if (from.isAfter(to) || from.plusMonths(MAX_MONTHS).compareTo(to) <= 0) throw new IllegalArgumentException("Invalid from");
        String only = programme == null || programme.isBlank() ? null : Check.in(programme, KEYS.keySet(), "programme");
        List<String> sources = only == null ? List.copyOf(KEYS.keySet()) : List.of(only);

        var places = new PlaceGroups(p.scope(), geography, areaCode);
        String area = places.area;

        // Raw counts and who has ever reported, per configured source.
        Set<String> on = indicators.configured(p);
        List<PeriodCount> counts = new ArrayList<>();
        Map<String, Set<UUID>> reporting = new HashMap<>();
        for (String s : sources) if (on.contains(s)) switch (s) {
            case "SURVEILLANCE" -> { counts.addAll(surveillanceMonths(p, from, to)); reporting.put(s, surveillanceSenders(p)); }
            case "MALARIA" -> { var m = KeptFigures.read(p, "months|malaria|" + from + to, () -> malaria.monthly(p, from, to)); counts.addAll(m.counts()); reporting.put(s, m.reporting()); }
            default -> { counts.addAll(doseMonths(p, from, to)); reporting.put(s, doseSenders(p)); }
        }

        Set<UUID> withData = new HashSet<>(); reporting.values().forEach(withData::addAll);
        places.place(p.scope(), facilities, withData);
        List<PlaceGroups.Group> groups = places.groups;
        Set<UUID> inside = places.inside;

        int threshold = Settings.smallCountThreshold(db, p.scope().tenantId());
        Instant at = Instant.now(); Duration stale = Settings.feedStaleAfter(db, p.scope().tenantId());
        Map<String, Instant> marks = indicators.watermarks(p);
        List<Measure> measures = new ArrayList<>();
        List<List<Cell>> cells = new ArrayList<>(); groups.forEach(g -> cells.add(new ArrayList<>()));
        for (String s : sources) for (String key : KEYS.get(s)) {
            List<PeriodCount> mine = counts.stream().filter(c -> c.key().equals(key)).filter(c -> places.counts(c.facility())).toList();
            boolean configured = on.contains(s), any = configured && marks.get(s) != null && (area == null || !Collections.disjoint(reporting.get(s), inside));
            Map<YearMonth, Long> byMonth = mine.stream().collect(Collectors.groupingBy(PeriodCount::month, Collectors.summingLong(PeriodCount::count)));
            List<Point> trend = new ArrayList<>();
            for (YearMonth m = from; !m.isAfter(to); m = m.plusMonths(1)) { Cell c = cell(configured, any, byMonth.getOrDefault(m, 0L), threshold); trend.add(new Point(m.toString(), c.value(), c.status())); }
            measures.add(new Measure(key, s, Disclosure.freshness(marks.get(s), at, stale), cell(configured, any, mine.stream().mapToLong(PeriodCount::count).sum(), threshold), trend));
            for (int i = 0; i < groups.size(); i++) {
                var g = groups.get(i);
                long n = mine.stream().filter(c -> places.counts(g, c.facility())).mapToLong(PeriodCount::count).sum();
                cells.get(i).add(cell(configured, configured && (n > 0 || !Collections.disjoint(reporting.get(s), g.facilities())), n, threshold));
            }
        }
        List<Row> rows = new ArrayList<>();
        for (int i = 0; i < groups.size(); i++) {
            var g = groups.get(i);
            if (g.kind().equals("UNPLACED") && cells.get(i).stream().allMatch(c -> c.status().equals(AreaDisclosure.NO_DATA) || c.status().equals("NOT_CONFIGURED"))) continue;
            rows.add(new Row(g.kind(), g.code(), g.name(), cells.get(i)));
        }
        List<AreaRef> path = refs(places.path()), regions = refs(places.regions());
        return new Explore(from.toString(), to.toString(), only, path.isEmpty() ? null : path.getLast(), path, regions, places.rowLevel, measures, rows, threshold, at);
    }

    /** Months for a facility, district or region page: totals of the caller's own facilities or area, never a breakdown. */
    public record Trends(String from, String to, String areaCode, List<Measure> measures) {}

    /**
     * The same monthly trend for people without the national view. A district or region needs the same area grant as its dashboard and is rounded like the national one. A facility person gets
     * exact counts of the facilities held for each source, exactly as on the facility dashboard. Only the sources those dashboards already show are included.
     */
    @Transactional(readOnly = true)
    public Trends trends(Principal p, String level, String requested) {
        Check.in(level, Set.of("FACILITY", "DISTRICT", "REGION"), "level");
        YearMonth to = YearMonth.now(), from = to.minusMonths(DEFAULT_MONTHS - 1);
        Map<String, Set<UUID>> allowed = new LinkedHashMap<>();
        String areaCode = null;
        boolean exact = level.equals("FACILITY");
        if (exact) {
            gate.requireAuthenticated(p, "FACILITY_DASHBOARD_READ");
            for (String s : List.of("SURVEILLANCE", "IMMUNISATION")) {
                Set<UUID> mine = AreaDashboardService.facilityScopes(gate.heldScopes(p, AreaDashboardService.SOURCES.get(s)));
                if (!mine.isEmpty()) allowed.put(s, mine);
            }
            if (AreaDashboardService.SOURCES.values().stream().allMatch(r -> AreaDashboardService.facilityScopes(gate.heldScopes(p, r)).isEmpty()))
                throw gate.deny(p, "FACILITY_DASHBOARD_READ", "dashboard_facility", "NO_ACTIVE_GRANT", "area_dashboard");
        } else {
            boolean district = level.equals("DISTRICT");
            String action = district ? "DISTRICT_DASHBOARD_READ" : "REGION_DASHBOARD_READ";
            Set<String> held = gate.requireAreas(p, action, district ? AreaDashboardService.DISTRICT : AreaDashboardService.REGION);
            Check.match(requested, AreaDashboardService.AREA, "area");
            if (!held.contains(requested)) throw gate.deny(p, action, "area:" + requested, "AREA_NOT_GRANTED", "area_dashboard");
            areaCode = requested;
            Set<UUID> inside = new HashSet<>();
            var places = new PlaceGroups(p.scope(), geography, areaCode);
            places.place(p.scope(), facilities, Set.of());
            inside.addAll(places.inside);
            allowed.put("SURVEILLANCE", inside); allowed.put("IMMUNISATION", inside);
        }
        Set<String> on = indicators.configured(p);
        int threshold = Settings.smallCountThreshold(db, p.scope().tenantId());
        Instant at = Instant.now(); Duration stale = Settings.feedStaleAfter(db, p.scope().tenantId());
        Map<String, Instant> marks = indicators.watermarks(p);
        List<Measure> measures = new ArrayList<>();
        allowed.forEach((s, mine) -> {
            if (!on.contains(s)) return;
            boolean cases = s.equals("SURVEILLANCE");
            List<PeriodCount> counts = (cases ? surveillanceMonths(p, from, to) : doseMonths(p, from, to)).stream().filter(c -> mine.contains(c.facility())).toList();
            boolean any = !Collections.disjoint(cases ? surveillanceSenders(p) : doseSenders(p), mine);
            for (String key : KEYS.get(s)) {
                Map<YearMonth, Long> byMonth = counts.stream().filter(c -> c.key().equals(key)).collect(Collectors.groupingBy(PeriodCount::month, Collectors.summingLong(PeriodCount::count)));
                List<Point> trend = new ArrayList<>();
                for (YearMonth m = from; !m.isAfter(to); m = m.plusMonths(1)) { Cell c = own(exact, any, byMonth.getOrDefault(m, 0L), threshold); trend.add(new Point(m.toString(), c.value(), c.status())); }
                measures.add(new Measure(key, s, Disclosure.freshness(marks.get(s), at, stale), own(exact, any, byMonth.values().stream().mapToLong(Long::longValue).sum(), threshold), trend));
            }
        });
        return new Trends(from.toString(), to.toString(), areaCode, measures);
    }
    private List<PeriodCount> surveillanceMonths(Principal p, YearMonth from, YearMonth to) { return KeptFigures.read(p, "months|surveillance|" + from + to, () -> surveillance.monthly(p, from, to)); }
    private List<PeriodCount> doseMonths(Principal p, YearMonth from, YearMonth to) { return KeptFigures.read(p, "months|doses|" + from + to, () -> immunisation.monthly(p, from, to)); }
    private Set<UUID> surveillanceSenders(Principal p) { return KeptFigures.read(p, "senders|surveillance", () -> surveillance.reportingFacilities(p)); }
    private Set<UUID> doseSenders(Principal p) { return KeptFigures.read(p, "senders|doses", () -> immunisation.reportingFacilities(p)); }
    private static Cell own(boolean exact, boolean reported, long n, int threshold) { return exact && reported ? new Cell(n, AreaDisclosure.OK) : cell(true, reported, n, threshold); }

    private static List<AreaRef> refs(List<PlaceGroups.AreaRef> l) { return l.stream().map(a -> new AreaRef(a.code(), a.name(), a.level())).toList(); }
    private static Cell cell(boolean configured, boolean reported, long n, int threshold) {
        return !configured ? new Cell(null, "NOT_CONFIGURED") : AreaDisclosure.rounded(reported ? (Long) n : null, threshold);
    }
}

package com.opeshealth.medisentria.reporting;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.facility.FacilityService;
import com.opeshealth.medisentria.foundation.facility.FacilityService.AreaFacility;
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

    private record Group(String kind, String code, String name, Set<UUID> facilities) {}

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

    private static YearMonth month(String v, YearMonth fallback, String field) {
        if (v == null || v.isBlank()) return fallback;
        try { return YearMonth.parse(v); } catch (java.time.format.DateTimeParseException e) { throw new IllegalArgumentException("Invalid " + field); }
    }

    @Transactional(readOnly = true)
    public Explore explore(Principal p, String fromMonth, String toMonth, String programme, String areaCode) {
        gate.require(p, "DASHBOARD_READ", DashboardService.READ);
        YearMonth now = YearMonth.now(ZoneOffset.UTC), to = month(toMonth, now, "to"), from = month(fromMonth, to.minusMonths(DEFAULT_MONTHS - 1), "from");
        if (to.isAfter(now)) throw new IllegalArgumentException("Invalid to");
        if (from.isAfter(to) || from.plusMonths(MAX_MONTHS).compareTo(to) <= 0) throw new IllegalArgumentException("Invalid from");
        String only = programme == null || programme.isBlank() ? null : Check.in(programme, KEYS.keySet(), "programme");
        List<String> sources = only == null ? List.copyOf(KEYS.keySet()) : List.of(only);

        var tree = new AreaDashboardService.Tree(geography.unitsEffective(p.scope(), LocalDate.now(ZoneOffset.UTC)));
        String area = areaCode == null || areaCode.isBlank() ? null : Check.match(areaCode, Check.CODE, "area");
        if (area != null && !Set.of("REGION", "DISTRICT").contains(String.valueOf(tree.level(area)))) throw new FoundationExceptions.Missing();

        // Raw counts and who has ever reported, per configured source.
        Set<String> on = indicators.configured(p);
        List<PeriodCount> counts = new ArrayList<>();
        Map<String, Set<UUID>> reporting = new HashMap<>();
        for (String s : sources) if (on.contains(s)) switch (s) {
            case "SURVEILLANCE" -> { counts.addAll(surveillance.monthly(p, from, to)); reporting.put(s, surveillance.reportingFacilities(p)); }
            case "MALARIA" -> { var m = malaria.monthly(p, from, to); counts.addAll(m.counts()); reporting.put(s, m.reporting()); }
            default -> { counts.addAll(immunisation.monthly(p, from, to)); reporting.put(s, immunisation.reportingFacilities(p)); }
        }

        // Where each facility sits: activated ones, plus any other that has data.
        Map<UUID, AreaFacility> known = new LinkedHashMap<>();
        facilities.activeFacilityAreas(p.scope()).forEach(f -> known.put(f.facilityRef(), f));
        Set<UUID> others = new HashSet<>(); reporting.values().forEach(others::addAll); others.removeAll(known.keySet());
        if (!others.isEmpty()) facilities.facilityAreas(p.scope(), others).forEach(f -> known.put(f.facilityRef(), f));

        String rowLevel = area == null ? "REGION" : "REGION".equals(tree.level(area)) ? "DISTRICT" : "FACILITY";
        List<Group> groups = new ArrayList<>();
        Set<UUID> inside = new HashSet<>();
        if (rowLevel.equals("FACILITY")) {
            for (AreaFacility f : known.values()) if (tree.within(f.geographyCode(), area)) { inside.add(f.facilityRef()); groups.add(new Group("FACILITY", null, f.officialCode(), Set.of(f.facilityRef()))); }
            groups.sort(Comparator.comparing(Group::name));
        } else {
            Map<String, Set<UUID>> by = new HashMap<>();
            Set<UUID> loose = new HashSet<>();
            for (AreaFacility f : known.values()) {
                if (area != null && !tree.within(f.geographyCode(), area)) continue;
                inside.add(f.facilityRef());
                String a = tree.ancestorAt(f.geographyCode(), rowLevel);
                (a == null ? loose : by.computeIfAbsent(a, k -> new HashSet<>())).add(f.facilityRef());
            }
            tree.children(rowLevel, area).forEach(u -> groups.add(new Group("AREA", u.code(), u.name(), by.getOrDefault(u.code(), Set.of()))));
            if (!loose.isEmpty() || area == null) groups.add(new Group("UNPLACED", null, null, loose));
        }

        int threshold = Settings.smallCountThreshold(db, p.scope().tenantId());
        Instant at = Instant.now(); Duration stale = Settings.feedStaleAfter(db, p.scope().tenantId());
        Map<String, Instant> marks = indicators.watermarks(p);
        List<Measure> measures = new ArrayList<>();
        List<List<Cell>> cells = new ArrayList<>(); groups.forEach(g -> cells.add(new ArrayList<>()));
        for (String s : sources) for (String key : KEYS.get(s)) {
            List<PeriodCount> mine = counts.stream().filter(c -> c.key().equals(key)).filter(c -> area == null || (c.facility() != null && inside.contains(c.facility()))).toList();
            boolean configured = on.contains(s), any = configured && marks.get(s) != null && (area == null || !Collections.disjoint(reporting.get(s), inside));
            Map<YearMonth, Long> byMonth = mine.stream().collect(Collectors.groupingBy(PeriodCount::month, Collectors.summingLong(PeriodCount::count)));
            List<Point> trend = new ArrayList<>();
            for (YearMonth m = from; !m.isAfter(to); m = m.plusMonths(1)) { Cell c = cell(configured, any, byMonth.getOrDefault(m, 0L), threshold); trend.add(new Point(m.toString(), c.value(), c.status())); }
            measures.add(new Measure(key, s, Disclosure.freshness(marks.get(s), at, stale), cell(configured, any, mine.stream().mapToLong(PeriodCount::count).sum(), threshold), trend));
            for (int i = 0; i < groups.size(); i++) {
                Group g = groups.get(i);
                boolean unplaced = g.kind().equals("UNPLACED");
                long n = mine.stream().filter(c -> c.facility() != null && g.facilities().contains(c.facility()) || unplaced && area == null && (c.facility() == null || !known.containsKey(c.facility()))).mapToLong(PeriodCount::count).sum();
                cells.get(i).add(cell(configured, configured && (n > 0 || !Collections.disjoint(reporting.get(s), g.facilities())), n, threshold));
            }
        }
        List<Row> rows = new ArrayList<>();
        for (int i = 0; i < groups.size(); i++) {
            Group g = groups.get(i);
            if (g.kind().equals("UNPLACED") && cells.get(i).stream().allMatch(c -> c.status().equals(AreaDisclosure.NO_DATA) || c.status().equals("NOT_CONFIGURED"))) continue;
            rows.add(new Row(g.kind(), g.code(), g.name(), cells.get(i)));
        }
        List<AreaRef> path = new ArrayList<>();
        if (area != null) for (String c : tree.chain(area)) if (Set.of("REGION", "DISTRICT").contains(tree.level(c))) path.addFirst(new AreaRef(c, tree.name(c), tree.level(c)));
        List<AreaRef> regions = tree.children("REGION", null).stream().map(u -> new AreaRef(u.code(), u.name(), "REGION")).toList();
        return new Explore(from.toString(), to.toString(), only, path.isEmpty() ? null : path.getLast(), path, regions, rowLevel, measures, rows, threshold, at);
    }

    private static Cell cell(boolean configured, boolean reported, long n, int threshold) {
        return !configured ? new Cell(null, "NOT_CONFIGURED") : AreaDisclosure.rounded(reported ? (Long) n : null, threshold);
    }
}

package com.opeshealth.medisentria.reporting;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.facility.FacilityService;
import com.opeshealth.medisentria.foundation.geography.GeographyService;
import com.opeshealth.medisentria.foundation.settings.*;
import com.opeshealth.medisentria.programmes.MalariaService;
import com.opeshealth.medisentria.programmes.MalariaService.Slice;
import com.opeshealth.medisentria.reporting.AreaDisclosure.Cell;
import com.opeshealth.medisentria.reporting.PlaceGroups.AreaRef;
import com.opeshealth.medisentria.reporting.PopulationService.Denominator;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * MS-10 malaria report by period, place, age group and sex, for the people who may read the malaria report (tenant-wide). Cases come from MalariaService, so from the shared episode engine.
 * The reader chooses the slice, so every count is rounded and small ones withheld ({@link AreaDisclosure#rounded}), and every rate is worked out from the rounded count, never the real one.
 * There is no positivity rate: tests are recorded only for confirmed cases, so the people tested and found negative are not in this data.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class MalariaReportService {
    static final List<String> SHOWN = List.of("CONFIRMED_CASES", "TESTED", "TREATMENT_RECORDED", "DEATHS", "DEATHS_REVIEWED_MALARIA", "DEATHS_NOT_REVIEWED", "WITHOUT_OUTCOME", "FOLLOW_UP_OVERDUE");
    static final String NO_DENOMINATOR = "NO_DENOMINATOR", MIXED_VERSIONS = "MIXED_VERSIONS";

    /** Cases per 1,000 people in the chosen period (not per year). Population, year and version are given only with a usable denominator; status says why there is no rate. */
    public record Incidence(BigDecimal per1000, String status, Long population, Integer year, UUID versionId, String source, String kind) {}
    public record Row(String kind, String code, String name, List<Cell> cells, Incidence incidence) {}
    public record Group(String group, List<Cell> cells) {}
    public record Month(String month, List<Cell> cells) {}
    /** Facility reports that fell due in the period and arrived; percent is null when none were expected. reportingFacilities ever sent a malaria case. */
    public record Completeness(long expected, long received, String percent, int facilities, int reportingFacilities) {}
    public record Definition(String conditionCode, String codeSystem, String codeVersion, int version) {}
    public record View(String from, String to, AreaRef area, List<AreaRef> path, List<AreaRef> regions, String rowLevel, List<String> measures, List<Cell> total, Incidence incidence, List<Month> trend, List<Row> rows,
                       Cell undated, boolean ageSexAllowed, List<Group> ages, List<Group> sexes, int followUpDays, Completeness completeness, List<Definition> definitions, Instant sourceWatermark, String freshness,
                       int smallCellThreshold, Instant generatedAt) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final MalariaService malaria;
    private final PerformanceService performance;
    private final PopulationService population;
    private final FacilityService facilities;
    private final GeographyService geography;
    public MalariaReportService(JdbcTemplate db, Gate gate, MalariaService malaria, PerformanceService performance, PopulationService population, FacilityService facilities, GeographyService geography) {
        this.db = db; this.gate = gate; this.malaria = malaria; this.performance = performance; this.population = population; this.facilities = facilities; this.geography = geography;
    }

    @Transactional(readOnly = true)
    public View explore(Principal p, String fromMonth, String toMonth, String areaCode) {
        gate.require(p, "MALARIA_REPORT", MalariaService.READ);
        return build(p, fromMonth, toMonth, areaCode);
    }

    private View build(Principal p, String fromMonth, String toMonth, String areaCode) {
        YearMonth now = YearMonth.now(), to = PlaceGroups.month(toMonth, now, "to"), from = PlaceGroups.month(fromMonth, to.minusMonths(DashboardExploreService.DEFAULT_MONTHS - 1), "from");
        if (to.isAfter(now)) throw new IllegalArgumentException("Invalid to");
        if (from.isAfter(to) || from.plusMonths(DashboardExploreService.MAX_MONTHS).compareTo(to) <= 0) throw new IllegalArgumentException("Invalid from");
        var places = new PlaceGroups(p.scope(), geography, areaCode);
        UUID t = p.scope().tenantId();
        int threshold = Settings.smallCountThreshold(db, t), days = Settings.value(db, t, Setting.MALARIA_FOLLOW_UP_DAYS);
        boolean ageSex = Settings.value(db, t, Setting.MALARIA_AGE_SEX) == 1;
        Instant at = Instant.now(), mark = malaria.watermark(p);

        var data = KeptFigures.read(p, "malaria|" + from + to + days, () -> malaria.slices(p, from, to, days));
        places.place(p.scope(), facilities, data.reporting());
        List<Slice> mine = data.slices().stream().filter(s -> places.counts(s.facility())).toList();
        boolean any = mark != null && (places.area == null || !Collections.disjoint(data.reporting(), places.inside));

        List<Cell> total = cells(any, sum(mine), threshold);
        List<Month> trend = new ArrayList<>();
        for (YearMonth m = from; !m.isAfter(to); m = m.plusMonths(1)) { YearMonth x = m; trend.add(new Month(m.toString(), cells(any, sum(mine.stream().filter(s -> s.month().equals(x)).toList()), threshold))); }

        // Denominators: approved versions for the year the period ends in. Figures from different versions are never compared or added.
        int year = to.getYear();
        Map<String, Denominator> pop = new HashMap<>();
        for (var g : places.groups) if (g.code() != null) { Denominator d = denominator(p, g.code(), year, threshold); if (d != null) pop.put(g.code(), d); }
        boolean mixed = pop.values().stream().map(Denominator::versionId).distinct().count() > 1;
        List<Row> rows = new ArrayList<>();
        for (var g : places.groups) {
            long[] n = sum(mine.stream().filter(s -> places.counts(g, s.facility())).toList());
            List<Cell> c = cells(any && (n[0] > 0 || !Collections.disjoint(data.reporting(), g.facilities())), n, threshold);
            if (g.kind().equals("UNPLACED") && c.getFirst().status().equals(AreaDisclosure.NO_DATA)) continue;
            Denominator d = g.code() == null ? null : pop.get(g.code());
            rows.add(new Row(g.kind(), g.code(), g.name(), c, incidence(c.getFirst(), d == null ? null : d.population(), d, mixed)));
        }
        Incidence whole;
        if (places.area != null) { Denominator d = denominator(p, places.area, year, threshold); whole = incidence(total.getFirst(), d == null ? null : d.population(), d, false); }
        else { // the country is the sum of its regions, only when every region has an estimate in one version
            boolean all = !places.groups.isEmpty() && places.groups.stream().filter(g -> g.code() != null).allMatch(g -> pop.containsKey(g.code())) && !pop.isEmpty();
            whole = incidence(total.getFirst(), all ? pop.values().stream().mapToLong(Denominator::population).sum() : null, all ? pop.values().iterator().next() : null, all && mixed);
        }

        List<Group> ages = List.of(), sexes = List.of();
        if (ageSex) {
            var people = KeptFigures.read(p, "malaria-people|" + from + to + days + (places.area == null ? "" : places.area), () -> malaria.peopleSlices(p, from, to, days, places.area == null ? null : places.inside));
            ages = groups(MalariaService.AGE_GROUPS, people.byAge(), any, threshold);
            sexes = groups(MalariaService.SEXES, people.bySex(), any, threshold);
        }
        var due = performance.completeness(p, from, to, places.area == null ? null : places.inside);
        var completeness = new Completeness(due.expected(), due.received(), due.expected() == 0 ? null : String.format(Locale.ROOT, "%.1f", 100.0 * due.received() / due.expected()),
            places.inside.size(), (int) data.reporting().stream().filter(places.inside::contains).count());
        var definitions = malaria.approvedDefinitions(p).stream().map(d -> new Definition(d.diseaseCode(), d.codeSystem(), d.codeVersion(), d.definitionVersion())).toList();
        List<AreaRef> path = places.path();
        return new View(from.toString(), to.toString(), path.isEmpty() ? null : path.getLast(), path, places.regions(), places.rowLevel, SHOWN, total, whole, trend, rows,
            AreaDisclosure.rounded(places.area == null && mark != null ? (Long) data.undated() : null, threshold), ageSex, ages, sexes, days, completeness, definitions, mark,
            Disclosure.freshness(mark, at, Settings.feedStaleAfter(db, t)), threshold, at);
    }

    private static long[] sum(List<Slice> slices) {
        long[] n = new long[MalariaService.SLICE_KEYS.size()];
        for (Slice s : slices) for (int i = 0; i < n.length; i++) n[i] += s.counts()[i];
        return n;
    }
    private static List<Cell> cells(boolean reported, long[] n, int threshold) {
        return SHOWN.stream().map(k -> AreaDisclosure.rounded(reported ? (Long) n[MalariaService.SLICE_KEYS.indexOf(k)] : null, threshold)).toList();
    }
    private static List<Group> groups(List<String> order, Map<String, long[]> by, boolean any, int threshold) {
        List<String> names = new ArrayList<>(order); names.add(MalariaService.NOT_RECORDED);
        return names.stream().map(k -> new Group(k, cells(any, by.getOrDefault(k, new long[MalariaService.SLICE_KEYS.size()]), threshold))).toList();
    }

    private Denominator denominator(Principal p, String code, int year, int threshold) {
        Denominator d = population.approvedDenominator(p.scope(), code, PopulationRules.ALL, PopulationRules.ALL, year);
        return d == null || d.population() < threshold ? null : d; // an estimate too small to show is treated as absent
    }
    static Incidence incidence(Cell cases, Long people, Denominator d, boolean mixed) {
        if (people == null || d == null) return new Incidence(null, NO_DENOMINATOR, null, null, null, null, null);
        if (mixed) return new Incidence(null, MIXED_VERSIONS, null, null, null, null, null);
        boolean ok = AreaDisclosure.OK.equals(cases.status());
        BigDecimal rate = ok ? BigDecimal.valueOf(cases.value()).multiply(BigDecimal.valueOf(1000)).divide(BigDecimal.valueOf(people), 2, RoundingMode.HALF_UP) : null;
        return new Incidence(rate, cases.status(), people, d.referenceYear(), d.versionId(), d.source(), d.kind());
    }

    /** The overall figures followed by the chosen slice, exactly as on the page; audited as one export. */
    @Transactional
    public String exportCsv(Principal p, String fromMonth, String toMonth, String areaCode) {
        gate.require(p, "MALARIA_REPORT", MalariaService.READ);
        View v = build(p, fromMonth, toMonth, areaCode);
        List<List<Object>> out = new ArrayList<>();
        out.add(row("slice", "from", v.from())); out.add(row("slice", "to", v.to())); out.add(row("slice", "place", v.area() == null ? "COUNTRY" : v.area().code()));
        for (Definition d : v.definitions()) out.add(row("slice", "caseDefinition", d.conditionCode() + " " + d.codeSystem() + " " + d.codeVersion() + " v" + d.version()));
        out.add(row("slice", "sourceWatermark", v.sourceWatermark())); out.add(row("slice", "freshness", v.freshness()));
        out.add(row("slice", "roundedToNearest", v.smallCellThreshold())); out.add(row("slice", "followUpDays", v.followUpDays()));
        out.add(row("slice", "reportsExpected", v.completeness().expected())); out.add(row("slice", "reportsReceived", v.completeness().received()));
        out.add(row("slice", "completenessPercent", v.completeness().percent() == null ? AreaDisclosure.NO_DATA : v.completeness().percent()));
        out.add(row("slice", "casesWithoutStartDate", text(v.undated())));
        out.add(row("slice", "positivityRate", "NOT_PUBLISHED_TESTS_ONLY_FOR_CONFIRMED_CASES"));
        section(out, "total", v.total()); incidence(out, "total", v.incidence());
        for (Month m : v.trend()) section(out, "month:" + m.month(), m.cells());
        for (Row r : v.rows()) { String s = "place:" + (r.code() != null ? r.code() : r.name() != null ? r.name() : "UNPLACED"); section(out, s, r.cells()); incidence(out, s, r.incidence()); }
        if (!v.ageSexAllowed()) { out.add(row("age", "ALL", MalariaService.NOT_RECORDED)); out.add(row("sex", "ALL", MalariaService.NOT_RECORDED)); }
        for (Group g : v.ages()) section(out, "age:" + g.group(), g.cells());
        for (Group g : v.sexes()) section(out, "sex:" + g.group(), g.cells());
        return malaria.exportCsv(p, out);
    }
    private static List<Object> row(String section, String name, Object value) { return Arrays.asList(section, name, value); }
    private static Object text(Cell c) { return AreaDisclosure.OK.equals(c.status()) ? c.value() : c.status(); }
    private static void section(List<List<Object>> out, String section, List<Cell> cells) { for (int i = 0; i < SHOWN.size(); i++) out.add(row(section, SHOWN.get(i), text(cells.get(i)))); }
    private static void incidence(List<List<Object>> out, String section, Incidence i) {
        out.add(row(section, "INCIDENCE_PER_1000", i.per1000() == null ? i.status() : i.per1000()));
        if (i.population() == null) return;
        out.add(row(section, "POPULATION", i.population())); out.add(row(section, "POPULATION_YEAR", i.year())); out.add(row(section, "POPULATION_VERSION", i.versionId()));
    }
}

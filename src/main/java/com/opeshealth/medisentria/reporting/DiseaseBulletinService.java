package com.opeshealth.medisentria.reporting;

import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.foundation.facility.FacilityService;
import com.opeshealth.medisentria.foundation.geography.GeographyService;
import com.opeshealth.medisentria.foundation.settings.Settings;
import com.opeshealth.medisentria.reporting.AreaDisclosure.Cell;
import com.opeshealth.medisentria.surveillance.SurveillanceService;
import com.opeshealth.medisentria.surveillance.SurveillanceService.ConditionCount;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.ToLongFunction;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

/**
 * Every notifiable disease by period, month and region: the content of the weekly bulletin. Same permission and facility scope as the surveillance report. Because the reader chooses the period and the bulletin is
 * meant to be passed on, small counts are withheld and the others rounded ({@link AreaDisclosure#rounded}); somebody who may only see their own facilities gets their exact counts, as on their own pages.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class DiseaseBulletinService {
    static final int MAX_DAYS = 370, MONTHS = 12;
    public record Month(String month, Long value, String status) {}
    public record Disease(String conditionCode, Cell cases, Cell before, Cell confirmed, Cell suspected, Cell overdue, List<Month> trend, List<Cell> places) {}
    /** places: region names, in the order of each disease's places; a null name stands for facilities outside a published region. */
    public record Bulletin(LocalDate from, LocalDate to, LocalDate beforeFrom, List<String> places, List<Disease> diseases, int smallCellThreshold, boolean exact, Instant newestCase, String freshness, Instant generatedAt) {}

    private final JdbcTemplate db;
    private final SurveillanceService surveillance;
    private final FacilityService facilities;
    private final GeographyService geography;
    private final Indicators indicators;
    DiseaseBulletinService(JdbcTemplate db, SurveillanceService surveillance, FacilityService facilities, GeographyService geography, Indicators indicators) { this.db = db; this.surveillance = surveillance; this.facilities = facilities; this.geography = geography; this.indicators = indicators; }

    @Transactional(readOnly = true)
    public Bulletin bulletin(Principal p, LocalDate from, LocalDate to) {
        LocalDate today = LocalDate.now(), end = to == null ? today : to, start = from == null ? end.minusDays(6) : from;
        if (end.isAfter(today) || start.isAfter(end) || ChronoUnit.DAYS.between(start, end) >= MAX_DAYS) throw new IllegalArgumentException("Invalid from");
        YearMonth last = YearMonth.from(end), first = last.minusMonths(MONTHS - 1);
        var raw = surveillance.byCondition(p, start, end, first); // authorises
        boolean exact = raw.scope() != null;
        int threshold = Settings.smallCountThreshold(db, p.scope().tenantId());
        var places = new PlaceGroups(p.scope(), geography, null);
        places.place(p.scope(), facilities, raw.cases().stream().map(ConditionCount::facility).filter(Objects::nonNull).collect(Collectors.toSet()));
        var groups = places.groups.stream().filter(g -> raw.cases().stream().anyMatch(c -> places.counts(g, c.facility())) || (!exact && g.kind().equals("AREA"))).toList();
        Set<String> codes = new TreeSet<>(raw.governed()); raw.cases().forEach(c -> codes.add(c.condition())); codes.addAll(raw.overdue().keySet());
        java.util.function.LongFunction<Cell> cell = n -> exact ? new Cell(n, AreaDisclosure.OK) : AreaDisclosure.rounded(n, threshold);
        List<Disease> out = new ArrayList<>();
        for (String code : codes) {
            var mine = raw.cases().stream().filter(c -> c.condition().equals(code)).toList();
            java.util.function.Function<ToLongFunction<ConditionCount>, Cell> sum = f -> cell.apply(mine.stream().mapToLong(f).sum());
            List<Month> trend = new ArrayList<>();
            for (YearMonth m = first; !m.isAfter(last); m = m.plusMonths(1)) { YearMonth at = m; Cell c = cell.apply(mine.stream().filter(x -> x.month().equals(at)).mapToLong(ConditionCount::all).sum()); trend.add(new Month(m.toString(), c.value(), c.status())); }
            out.add(new Disease(code, sum.apply(ConditionCount::now), sum.apply(ConditionCount::before), sum.apply(ConditionCount::confirmed), sum.apply(ConditionCount::suspected),
                // Work to do, not a count of sick people in a place: the exact number, as in the surveillance report.
                new Cell(raw.overdue().getOrDefault(code, Map.of()).values().stream().mapToLong(Long::longValue).sum(), AreaDisclosure.OK), trend,
                groups.stream().map(g -> cell.apply(mine.stream().filter(c -> places.counts(g, c.facility())).mapToLong(ConditionCount::now).sum())).toList()));
        }
        Instant newest = exact ? surveillance.watermarkForFacilities(p, raw.scope()) : indicators.watermarks(p).get("SURVEILLANCE");
        return new Bulletin(start, end, start.minusDays(ChronoUnit.DAYS.between(start, end) + 1), groups.stream().map(PlaceGroups.Group::name).toList(), out, threshold, exact, newest, Disclosure.freshness(newest, Instant.now(), Settings.feedStaleAfter(db, p.scope().tenantId())), Instant.now());
    }
}

@RestController
class DiseaseBulletinController {
    private final DiseaseBulletinService service;
    DiseaseBulletinController(DiseaseBulletinService service) { this.service = service; }
    @GetMapping("/api/v1/surveillance/disease-bulletin") DiseaseBulletinService.Bulletin bulletin(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to) { return service.bulletin(Principal.from(jwt), from, to); }
}

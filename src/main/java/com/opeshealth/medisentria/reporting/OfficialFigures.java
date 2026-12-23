package com.opeshealth.medisentria.reporting;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.facility.FacilityService;
import com.opeshealth.medisentria.foundation.facility.FacilityService.AreaFacility;
import com.opeshealth.medisentria.foundation.geography.GeographyService;
import com.opeshealth.medisentria.programmes.ImmunisationService;
import com.opeshealth.medisentria.programmes.MalariaService;
import com.opeshealth.medisentria.surveillance.SurveillanceService;
import java.time.*;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * The figures of one official report: one month, for one facility, one area or the whole organisation, from the modules that own them. Null means missing: the source is not configured, or none of
 * the named facilities ever sent data and none reported a complete month. The caller must already be authorised.
 */
@Component
class OfficialFigures {
    /** The facilities that should have reported for the month. missing holds official codes, those without a registered obligation included. leftOut: those whose figures the caller kept out. */
    record Roster(int expected, int complete, int notRegistered, List<String> missing, List<String> leftOut) { boolean full() { return expected > 0 && complete == expected; } }
    record Result(Map<String, Long> values, Roster roster) {}
    static final int MAX_LISTED = 200;

    private final JdbcTemplate db;
    private final Indicators indicators;
    private final SurveillanceService surveillance;
    private final MalariaService malaria;
    private final ImmunisationService immunisation;
    private final FacilityService facilities;
    private final GeographyService geography;
    OfficialFigures(JdbcTemplate db, Indicators indicators, SurveillanceService surveillance, MalariaService malaria, ImmunisationService immunisation, FacilityService facilities, GeographyService geography) {
        this.db = db; this.indicators = indicators; this.surveillance = surveillance; this.malaria = malaria; this.immunisation = immunisation; this.facilities = facilities; this.geography = geography;
    }

    private AreaDashboardService.Tree tree(Principal p) { return new AreaDashboardService.Tree(geography.unitsEffective(p.scope(), LocalDate.now())); }

    /** Two units whose totals would count the same facilities twice. Whole-organisation totals overlap with everything; a facility and an area are never mixed in one month. */
    boolean overlap(Principal p, String a, String b) {
        String ka = a.substring(0, a.indexOf(':')), kb = b.substring(0, b.indexOf(':'));
        if (a.equals(b) || !ka.equals(kb) || ka.equals("orgunit")) return true;
        if (ka.equals("facility")) return a.equalsIgnoreCase(b);
        var t = tree(p); String ca = a.substring(5), cb = b.substring(5);
        return t.within(ca, cb) || t.within(cb, ca);
    }
    boolean areaExists(Principal p, String code) { return tree(p).has(code); }

    /** The active facilities a report for this unit is about. */
    Set<UUID> members(Principal p, String orgUnitRef) {
        if (orgUnitRef.startsWith("facility:")) return Set.of(UUID.fromString(orgUnitRef.substring(9)));
        var active = facilities.activeFacilityAreas(p.scope()).stream();
        if (orgUnitRef.startsWith("area:")) { var t = tree(p); String area = orgUnitRef.substring(5); active = active.filter(f -> t.within(f.geographyCode(), area)); }
        return active.map(AreaFacility::facilityRef).collect(Collectors.toSet());
    }

    /** leftOut: facilities whose figures are kept out; they count as expected and not complete. */
    Result read(Principal p, String orgUnitRef, YearMonth month, Set<UUID> leftOut) {
        UUID tenant = p.scope().tenantId();
        List<AreaFacility> active = facilities.activeFacilityAreas(p.scope());
        Set<UUID> only = null; // null: the whole organisation, data that names no registered facility included
        if (!orgUnitRef.startsWith("orgunit:")) only = members(p, orgUnitRef);
        Set<UUID> scope = only;

        Set<UUID> listed = new HashSet<>(), complete = new HashSet<>();
        db.query("select o.facility_ref,(select count(*) from perf_receipt_now r where r.tenant_id=o.tenant_id and r.obligation_id=o.obligation_id and r.quality='COMPLETE')>=o.expected_count from perf_obligation o where o.tenant_id=? and o.period=?",
            rs -> { UUID f = rs.getObject(1, UUID.class); listed.add(f); if (rs.getBoolean(2)) complete.add(f); }, tenant, month.toString());
        List<AreaFacility> expected = active.stream().filter(f -> scope == null || scope.contains(f.facilityRef())).toList();
        List<String> out = expected.stream().filter(f -> leftOut.contains(f.facilityRef())).map(AreaFacility::officialCode).toList();
        List<String> missing = expected.stream().filter(f -> !leftOut.contains(f.facilityRef()) && !complete.contains(f.facilityRef())).map(AreaFacility::officialCode).toList();
        Roster roster = new Roster(expected.size(), expected.size() - missing.size() - out.size(), (int) expected.stream().filter(f -> !listed.contains(f.facilityRef())).count(), missing.stream().limit(MAX_LISTED).toList(), out.stream().limit(MAX_LISTED).toList());

        Set<String> on = indicators.configured(p);
        Map<String, Long> values = new LinkedHashMap<>();
        Indicators.KEYS.forEach(k -> values.put(k, null));
        if (on.contains("SURVEILLANCE")) put(values, "SURVEILLANCE_", surveillance.monthly(p, month, month), scope, leftOut, surveillance.reportingFacilities(p), complete);
        if (on.contains("MALARIA")) { var m = malaria.monthly(p, month, month); put(values, "MALARIA_", m.counts(), scope, leftOut, m.reporting(), complete); }
        if (on.contains("IMMUNISATION")) {
            put(values, "IMMUNISATION_ACTIVE_DOSES", immunisation.monthly(p, month, month), scope, leftOut, immunisation.reportingFacilities(p), complete);
            // People are registered with the organisation, not with a facility: the total up to the end of the month, and missing for anything smaller.
            if (scope == null) values.put("IMMUNISATION_PEOPLE", db.queryForObject("select count(*) from imm_person where tenant_id=? and created_at<?", Long.class, tenant, PeriodCount.start(month.plusMonths(1))));
        }
        return new Result(values, roster);
    }
    private static void put(Map<String, Long> out, String prefix, List<PeriodCount> counts, Set<UUID> scope, Set<UUID> leftOut, Set<UUID> reporting, Set<UUID> complete) {
        if (scope != null && scope.stream().noneMatch(f -> !leftOut.contains(f) && (reporting.contains(f) || complete.contains(f)))) return;
        for (String k : out.keySet()) if (k.startsWith(prefix)) out.put(k, 0L);
        for (PeriodCount c : counts) if (c.key().startsWith(prefix) && (c.facility() == null || !leftOut.contains(c.facility())) && (scope == null || c.facility() != null && scope.contains(c.facility()))) out.merge(c.key(), c.count(), Long::sum);
    }
}

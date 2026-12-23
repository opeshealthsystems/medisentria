package com.opeshealth.medisentria.reporting;

import com.opeshealth.medisentria.Scope;
import com.opeshealth.medisentria.foundation.Check;
import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.facility.FacilityService;
import com.opeshealth.medisentria.foundation.facility.FacilityService.AreaFacility;
import com.opeshealth.medisentria.foundation.geography.GeographyService;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;

/** The chosen place of a report and the rows below it (country to regions, region to districts, district to facilities), from the published geography in force today. The caller authorises. */
final class PlaceGroups {
    public record AreaRef(String code, String name, String level) {}
    /** kind is AREA (code opens it), FACILITY, or UNPLACED (data that names no facility in a published area). */
    record Group(String kind, String code, String name, Set<UUID> facilities) {}

    final AreaDashboardService.Tree tree;
    /** Null for the whole country. */
    final String area;
    final String rowLevel;
    final Set<UUID> inside = new HashSet<>();
    final List<Group> groups = new ArrayList<>();
    private final Map<UUID, AreaFacility> known = new LinkedHashMap<>();

    static YearMonth month(String v, YearMonth fallback, String field) {
        if (v == null || v.isBlank()) return fallback;
        try { return YearMonth.parse(v); } catch (java.time.format.DateTimeParseException e) { throw new IllegalArgumentException("Invalid " + field); }
    }

    /** Checks the place before any figure is read: a code that is no region or district in force is not found. */
    PlaceGroups(Scope scope, GeographyService geography, String areaCode) {
        tree = new AreaDashboardService.Tree(geography.unitsEffective(scope, LocalDate.now()));
        area = areaCode == null || areaCode.isBlank() ? null : Check.match(areaCode, Check.CODE, "area");
        if (area != null && !Set.of("REGION", "DISTRICT").contains(String.valueOf(tree.level(area)))) throw new FoundationExceptions.Missing();
        rowLevel = area == null ? "REGION" : "REGION".equals(tree.level(area)) ? "DISTRICT" : "FACILITY";
    }

    /** Where each facility sits: activated ones, plus any other that has data. */
    PlaceGroups place(Scope scope, FacilityService facilities, Collection<UUID> withData) {
        facilities.activeFacilityAreas(scope).forEach(f -> known.put(f.facilityRef(), f));
        Set<UUID> others = new HashSet<>(withData); others.removeAll(known.keySet());
        if (!others.isEmpty()) facilities.facilityAreas(scope, others).forEach(f -> known.put(f.facilityRef(), f));
        if (rowLevel.equals("FACILITY")) {
            for (AreaFacility f : known.values()) if (tree.within(f.geographyCode(), area)) { inside.add(f.facilityRef()); groups.add(new Group("FACILITY", null, f.officialCode(), Set.of(f.facilityRef()))); }
            groups.sort(Comparator.comparing(Group::name));
            return this;
        }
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
        return this;
    }

    /** Does something first reported by this facility (null: none) count in the chosen place? */
    boolean counts(UUID facility) { return area == null || facility != null && inside.contains(facility); }
    boolean counts(Group g, UUID facility) {
        return facility != null && g.facilities().contains(facility) || g.kind().equals("UNPLACED") && area == null && (facility == null || !known.containsKey(facility));
    }

    List<AreaRef> path() {
        List<AreaRef> path = new ArrayList<>();
        if (area != null) for (String c : tree.chain(area)) if (Set.of("REGION", "DISTRICT").contains(tree.level(c))) path.addFirst(new AreaRef(c, tree.name(c), tree.level(c)));
        return path;
    }
    List<AreaRef> regions() { return tree.children("REGION", null).stream().map(u -> new AreaRef(u.code(), u.name(), "REGION")).toList(); }
}

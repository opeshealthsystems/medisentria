package com.opeshealth.medisentria.foundation.access;

import com.opeshealth.medisentria.foundation.Gate;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.foundation.facility.FacilityService;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What the caller's view of a page covers: the whole organisation, or the facilities or areas named in their own approved grants for exactly the requirement the page's server calls enforce.
 * It repeats the caller's own access and nothing else, and it is display only: every request is still authorised on its own.
 */
@Service
public class ViewScopeService {
    public record ViewScope(String organisation, boolean wholeOrganisation, List<String> facilities, List<String> areas) {
        /** One line for an exported file. */
        public String text() {
            if (wholeOrganisation) return "Whole organisation";
            if (!facilities.isEmpty()) return "Facilities: " + String.join(", ", facilities);
            return areas.isEmpty() ? "None" : "Areas: " + String.join(", ", areas);
        }
    }

    private final Gate gate;
    private final FacilityService facilities;
    private final com.opeshealth.medisentria.foundation.geography.GeographyService geography;
    public ViewScopeService(Gate gate, FacilityService facilities, com.opeshealth.medisentria.foundation.geography.GeographyService geography) { this.gate = gate; this.facilities = facilities; this.geography = geography; }

    @Transactional(readOnly = true)
    public ViewScope of(Principal p, String capability) {
        Gate.Requirement r = Capabilities.ALL.get(capability);
        if (r == null) throw new IllegalArgumentException("Invalid capability");
        gate.requireAuthenticated(p, "ACCESS_SELF");
        String organisation = p.scope().tenantId().toString();
        if (capability.equals("dashboard.district.read") || capability.equals("dashboard.region.read")) {
            var names = geography.unitsEffective(p.scope(), java.time.LocalDate.now()).stream().collect(Collectors.toMap(u -> u.code(), u -> u.name(), (a, b) -> a));
            return new ViewScope(organisation, false, List.of(), gate.heldAreas(p, r).stream().map(c -> names.getOrDefault(c, c)).toList());
        }
        // A facility grant counts only where the page's service accepts one; elsewhere it opens nothing.
        boolean perFacility = capability.equals("dashboard.facility.read") || Capabilities.FACILITY_SCOPED.contains(capability) || Capabilities.facilityScoped(capability);
        var held = gate.heldScopes(p, r);
        if (held.contains(Gate.TENANT)) return new ViewScope(organisation, true, List.of(), List.of());
        List<UUID> refs = new ArrayList<>();
        if (perFacility) for (String s : held) try { refs.add(UUID.fromString(s.substring("facility:".length()))); } catch (IllegalArgumentException ignored) { /* not a facility id: opens nothing */ }
        var codes = facilities.facilityAreas(p.scope(), refs).stream().collect(Collectors.toMap(FacilityService.AreaFacility::facilityRef, FacilityService.AreaFacility::name));
        return new ViewScope(organisation, false, refs.stream().map(f -> codes.getOrDefault(f, f.toString())).sorted().toList(), List.of());
    }

    public record FacilityName(UUID facilityRef, String name) {}

    /** The published names of the facilities the caller may already read with this capability, so that a page can write a name instead of a reference. */
    @Transactional(readOnly = true)
    public List<FacilityName> facilityNames(Principal p, String capability) {
        Gate.Requirement r = Capabilities.ALL.get(capability);
        if (r == null) throw new IllegalArgumentException("Invalid capability");
        gate.requireAuthenticated(p, "ACCESS_SELF");
        var held = gate.heldScopes(p, r);
        List<FacilityService.AreaFacility> known;
        if (held.contains(Gate.TENANT)) known = facilities.activeFacilityAreas(p.scope());
        else {
            boolean perFacility = capability.equals("dashboard.facility.read") || Capabilities.FACILITY_SCOPED.contains(capability) || Capabilities.facilityScoped(capability);
            List<UUID> refs = new ArrayList<>();
            if (perFacility) for (String s : held) try { refs.add(UUID.fromString(s.substring("facility:".length()))); } catch (IllegalArgumentException ignored) { /* not a facility id: opens nothing */ }
            known = refs.isEmpty() ? List.of() : facilities.facilityAreas(p.scope(), refs);
        }
        return known.stream().map(f -> new FacilityName(f.facilityRef(), f.name())).toList();
    }
}

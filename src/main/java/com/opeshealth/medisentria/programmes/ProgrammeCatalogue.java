package com.opeshealth.medisentria.programmes;

import com.opeshealth.medisentria.foundation.Gate;
import java.util.*;

/**
 * The programmes that run on the shared engine and WHO may do what in each. This is access wiring only; every clinical or reporting detail of a programme (milestones, outcomes,
 * indicators) is a governed definition stored as data. To add a programme (MS-17, MS-18, ...) add one entry here, its roles and purpose to AccessService, its capability
 * namespace to the web routes, and seed or propose a definition. Nothing in the engine is copied.
 * Roles never cross programmes: each programme has its own purpose, so a grant for one programme gives no access to another (strict segmentation).
 */
public final class ProgrammeCatalogue {
    private ProgrammeCatalogue() {}

    /** The requirements of one programme. */
    public static final class Spec {
        public final String slug, namespace, purpose, officerRole;
        public final Gate.Requirement read, reportRead, enrol, assign, record, transfer, reconcile, define, decide, definitionsRead;
        /** Roles that may hold clinical records of this programme (officer and clinician). */
        public final Set<String> clinicalRoles;
        Spec(String slug, String purpose, String officerRole, Set<String> clinicianRoles, Set<String> aggregateOnlyRoles) {
            this.slug = slug; this.namespace = "programmes." + slug; this.purpose = purpose; this.officerRole = officerRole;
            Set<String> p = Set.of(purpose);
            Set<String> clinical = new TreeSet<>(clinicianRoles); clinical.add(officerRole);
            this.clinicalRoles = Collections.unmodifiableSet(clinical);
            Set<String> reportRoles = new TreeSet<>(clinical); reportRoles.addAll(aggregateOnlyRoles);
            Set<String> defRoles = new TreeSet<>(clinical); defRoles.add("programme_steward"); defRoles.add("government_reviewer");
            this.read = Gate.Requirement.of(clinical, p, false);
            this.reportRead = Gate.Requirement.of(reportRoles, p, false);
            this.enrol = Gate.Requirement.of(Set.of(officerRole), p, false);
            this.assign = Gate.Requirement.of(Set.of(officerRole), p, false);
            this.record = Gate.Requirement.of(clinical, p, false);
            this.transfer = Gate.Requirement.of(clinical, p, false);
            this.reconcile = Gate.Requirement.of(Set.of(officerRole), p, false);
            this.define = Gate.Requirement.of(Set.of("programme_steward"), p, false);
            this.decide = Gate.Requirement.of(Set.of("government_reviewer"), p, true);
            this.definitionsRead = Gate.Requirement.of(defRoles, p, false);
        }
    }

    public static final Map<String, Spec> ALL = new LinkedHashMap<>();
    static {
        // MS-15: the privacy officer sees protected aggregates only, never an identifiable record.
        ALL.put("hiv", new Spec("hiv", "hiv_programme", "hiv_programme_officer", Set.of("assigned_clinician"), Set.of("privacy_officer")));
        // MS-16
        ALL.put("tuberculosis", new Spec("tuberculosis", "tb_programme", "tb_programme_officer", Set.of("assigned_clinician"), Set.of()));
    }

    /** Capability keys shown to the interface, bound to the very requirement the endpoint enforces. */
    public static Map<String, Gate.Requirement> capabilities() {
        Map<String, Gate.Requirement> out = new LinkedHashMap<>();
        for (Spec s : ALL.values()) {
            out.put(s.namespace + ".read", s.read);
            out.put(s.namespace + ".report.read", s.reportRead);
            out.put(s.namespace + ".enrol", s.enrol);
            out.put(s.namespace + ".assign", s.assign);
            out.put(s.namespace + ".record", s.record);
            out.put(s.namespace + ".transfer", s.transfer);
            out.put(s.namespace + ".reconcile", s.reconcile);
            out.put(s.namespace + ".definitions.propose", s.define);
            out.put(s.namespace + ".definitions.decide", s.decide);
        }
        return out;
    }
}

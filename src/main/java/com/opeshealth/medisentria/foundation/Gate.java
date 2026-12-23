package com.opeshealth.medisentria.foundation;

import com.opeshealth.medisentria.DatabaseScope;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Deny-by-default authorisation (CORE-07), session containment (CORE-06) and step-up (CORE-06) for foundation operations.
 * Must be called from inside a transaction. Denials and rejections are audited in a separate transaction so the
 * evidence is retained even though the operation is rolled back.
 */
@Component
public class Gate {
    public static final String TENANT = "tenant";
    /** One of the roles, in one of the purposes, over exactly this resource scope. Hierarchy never implies access. */
    public record Requirement(Set<String> roles, String resourceScope, Set<String> purposes, boolean stepUp) {
        public static Requirement of(Set<String> roles, Set<String> purposes, boolean stepUp) { return new Requirement(roles, TENANT, purposes, stepUp); }
    }

    private final JdbcTemplate db;
    private final AuditService audit;
    private final TenantSuspension suspension;
    public Gate(JdbcTemplate db, AuditService audit, TenantSuspension suspension) { this.db = db; this.audit = audit; this.suspension = suspension; }

    /** Authenticated and not suspended or revoked; no role needed (for self-service). */
    public void requireAuthenticated(Principal p, String action) {
        DatabaseScope.bind(db, p.scope());
        String reason = sessionProblem(p, action, Set.of("foundation_administration"));
        if (reason != null) deny(p, action, "session", reason, "foundation_administration");
    }

    /** Whether the caller currently holds a grant for the requirement, for capability display. Not an authorisation decision and not audited; step-up is still enforced per request. */
    public boolean can(Principal p, Requirement r) {
        DatabaseScope.bind(db, p.scope());
        return sessionProblem(p, null, r.purposes()) == null && hasGrant(p, r);
    }

    /** As {@link #can}, also counting facility-scope grants: for modules that honour {@link #requireScoped}. */
    public boolean canScoped(Principal p, Requirement r) {
        DatabaseScope.bind(db, p.scope());
        return sessionProblem(p, null, r.purposes()) == null && (hasGrant(p, r) || !facilityGrants(p, r).isEmpty());
    }

    /**
     * Everything the caller holds now, read once: for listing capabilities, where asking {@link #can} for each one would repeat the same queries hundreds of times.
     * Same rules as {@link #can}, {@link #canScoped}, {@link #heldScopes} and {@link #heldAreas}. Display only: never an authorisation decision, not audited, and never kept beyond the request.
     */
    public Held held(Principal p) {
        DatabaseScope.bind(db, p.scope());
        // Without an action, a session problem does not depend on the purpose (TenantSuspension.problem), so one check answers for all.
        if (sessionProblem(p, null, Set.of()) != null) return new Held(List.of());
        return new Held(db.query("select distinct g.role,g.resource_scope,g.purpose from access_grant g where g.tenant_id=? and g.subject=?"
            + " and g.valid_from<=clock_timestamp() and g.valid_to>clock_timestamp()"
            + " and exists(select 1 from access_grant_event e where e.tenant_id=g.tenant_id and e.grant_id=g.grant_id and e.state='APPROVED')"
            + " and not exists(select 1 from access_grant_event e where e.tenant_id=g.tenant_id and e.grant_id=g.grant_id and e.state in ('REVOKED','REJECTED'))",
            (rs, i) -> new HeldGrant(rs.getString(1), rs.getString(2), rs.getString(3)), p.scope().tenantId(), p.actor()));
    }
    public record HeldGrant(String role, String scope, String purpose) {}
    public static final class Held {
        private final List<HeldGrant> grants;
        Held(List<HeldGrant> grants) { this.grants = List.copyOf(grants); }
        private java.util.stream.Stream<String> scopes(Requirement r) {
            return grants.stream().filter(g -> r.roles().contains(g.role()) && r.purposes().contains(g.purpose())).map(HeldGrant::scope);
        }
        public boolean can(Requirement r) { return scopes(r).anyMatch(r.resourceScope()::equals); }
        public boolean canScoped(Requirement r) { return can(r) || scopes(r).anyMatch(Held::facility); }
        public Set<String> scopesFor(Requirement r) {
            Set<String> out = new TreeSet<>();
            scopes(r).filter(s -> s.equals(TENANT) || s.startsWith("facility:")).forEach(out::add);
            return out.contains(TENANT) ? Set.of(TENANT) : out;
        }
        public Set<String> areasFor(Requirement r) {
            Set<String> out = new TreeSet<>();
            scopes(r).filter(s -> s.startsWith("area:")).forEach(s -> out.add(s.substring("area:".length())));
            return out;
        }
        private static boolean facility(String s) {
            if (!s.startsWith("facility:")) return false;
            try { UUID.fromString(s.substring("facility:".length())); return true; } catch (IllegalArgumentException notAFacility) { return false; }
        }
    }

    public void require(Principal p, String action, Requirement r) {
        DatabaseScope.bind(db, p.scope());
        String reason = sessionProblem(p, action, r.purposes());
        if (reason == null && !hasGrant(p, r)) reason = "NO_ACTIVE_GRANT";
        if (reason == null && r.stepUp() && !p.hasStepUp(Instant.now())) reason = "STEP_UP_REQUIRED";
        if (reason != null) deny(p, action, String.join("|", new TreeSet<>(r.roles())), reason, r.purposes().iterator().next());
    }

    /**
     * Like {@link #require} but also accepts facility-scoped grants ("facility:&lt;uuid&gt;"). Returns the resource scopes the caller holds for the
     * requirement: exactly {"tenant"} when a tenant-wide grant exists, otherwise the facility scopes. Denied (audited) when there are none.
     */
    public Set<String> requireScopes(Principal p, String action, Requirement r) {
        DatabaseScope.bind(db, p.scope());
        String reason = sessionProblem(p, action, r.purposes());
        Set<String> held = new TreeSet<>();
        if (reason == null) {
            held.addAll(scopesHeld(p, r));
            if (held.isEmpty()) reason = "NO_ACTIVE_GRANT";
        }
        if (reason == null && r.stepUp() && !p.hasStepUp(Instant.now())) reason = "STEP_UP_REQUIRED";
        if (reason != null) deny(p, action, String.join("|", new TreeSet<>(r.roles())), reason, r.purposes().iterator().next());
        return held.contains(TENANT) ? Set.of(TENANT) : Set.copyOf(held);
    }

    /**
     * Area-scope authorisation for roll-up dashboards. Only grants whose resource scope is exactly "area:CODE" count: a tenant or facility grant never implies an area, and an area grant
     * never implies anything else. Returns the area codes held; denied (audited) when there are none.
     */
    public Set<String> requireAreas(Principal p, String action, Requirement r) {
        DatabaseScope.bind(db, p.scope());
        String reason = sessionProblem(p, action, r.purposes());
        Set<String> held = new TreeSet<>();
        if (reason == null) {
            held.addAll(areasHeld(p, r));
            if (held.isEmpty()) reason = "NO_ACTIVE_GRANT";
        }
        if (reason == null && r.stepUp() && !p.hasStepUp(Instant.now())) reason = "STEP_UP_REQUIRED";
        if (reason != null) deny(p, action, String.join("|", new TreeSet<>(r.roles())), reason, r.purposes().iterator().next());
        return held;
    }

    /** Area codes the caller currently holds for the requirement. Display only, not an authorisation decision and not audited. */
    public Set<String> heldAreas(Principal p, Requirement r) {
        DatabaseScope.bind(db, p.scope());
        return sessionProblem(p, null, r.purposes()) != null ? Set.of() : areasHeld(p, r);
    }

    private Set<String> areasHeld(Principal p, Requirement r) {
        List<Object> args = new ArrayList<>();
        args.add(p.scope().tenantId()); args.add(p.actor()); args.addAll(r.roles()); args.addAll(r.purposes());
        List<String> scopes = db.queryForList("select distinct g.resource_scope from access_grant g where g.tenant_id=? and g.subject=? and g.resource_scope like 'area:%'"
                + " and g.role in (" + Check.placeholders(r.roles().size()) + ") and g.purpose in (" + Check.placeholders(r.purposes().size()) + ")"
                + " and g.valid_from<=clock_timestamp() and g.valid_to>clock_timestamp()"
                + " and exists(select 1 from access_grant_event e where e.tenant_id=g.tenant_id and e.grant_id=g.grant_id and e.state='APPROVED')"
                + " and not exists(select 1 from access_grant_event e where e.tenant_id=g.tenant_id and e.grant_id=g.grant_id and e.state in ('REVOKED','REJECTED'))",
                String.class, args.toArray());
        Set<String> out = new TreeSet<>();
        for (String s : scopes) out.add(s.substring("area:".length()));
        return out;
    }

    /** The resource scopes (tenant and facility) the caller holds for the requirement, for narrowing queries. Not an authorisation decision and not audited. */
    public Set<String> heldScopes(Principal p, Requirement r) {
        DatabaseScope.bind(db, p.scope());
        if (sessionProblem(p, null, r.purposes()) != null) return Set.of();
        Set<String> held = scopesHeld(p, r);
        return held.contains(TENANT) ? Set.of(TENANT) : held;
    }

    private Set<String> scopesHeld(Principal p, Requirement r) {
        List<Object> args = new ArrayList<>();
        args.add(p.scope().tenantId()); args.add(p.actor()); args.addAll(r.roles()); args.addAll(r.purposes());
        return Set.copyOf(db.queryForList("select distinct g.resource_scope from access_grant g where g.tenant_id=? and g.subject=? and (g.resource_scope='tenant' or g.resource_scope like 'facility:%')"
                + " and g.role in (" + Check.placeholders(r.roles().size()) + ") and g.purpose in (" + Check.placeholders(r.purposes().size()) + ")"
                + " and g.valid_from<=clock_timestamp() and g.valid_to>clock_timestamp()"
                + " and exists(select 1 from access_grant_event e where e.tenant_id=g.tenant_id and e.grant_id=g.grant_id and e.state='APPROVED')"
                + " and not exists(select 1 from access_grant_event e where e.tenant_id=g.tenant_id and e.grant_id=g.grant_id and e.state in ('REVOKED','REJECTED'))",
                String.class, args.toArray()));
    }

    /** Like {@link #can}, also true for a grant scoped to exactly {@code facilityRef}. Display/selection only, not audited. */
    public boolean canAt(Principal p, Requirement r, String facilityRef) {
        if (can(p, r)) return true;
        return facilityRef != null && sessionProblem(p, null, r.purposes()) == null && hasGrant(p, new Requirement(r.roles(), facilityRef, r.purposes(), r.stepUp()));
    }

    /** Whether a record at {@code facilityRef} is inside the scopes returned by {@link #requireScopes}. */
    public static boolean covers(Set<String> scopes, String facilityRef) {
        return scopes.contains(TENANT) || (facilityRef != null && scopes.contains(facilityRef));
    }

    /**
     * Facility-aware authorisation over the existing grant scopes ("tenant" or "facility:<uuid>"). A tenant-scope grant for the
     * requirement returns {@code null} (no restriction). Otherwise the caller needs at least one facility-scope grant for the same
     * roles and purposes; the returned set is the facilities they may see. No grant at all: audited denial, as {@link #require}.
     */
    public java.util.Set<java.util.UUID> requireScoped(Principal p, String action, Requirement r) {
        DatabaseScope.bind(db, p.scope());
        String reason = sessionProblem(p, action, r.purposes());
        java.util.Set<java.util.UUID> facilities = null;
        if (reason == null && !hasGrant(p, r)) {
            facilities = facilityGrants(p, r);
            if (facilities.isEmpty()) reason = "NO_ACTIVE_GRANT";
        }
        if (reason == null && r.stepUp() && !p.hasStepUp(Instant.now())) reason = "STEP_UP_REQUIRED";
        if (reason != null) deny(p, action, String.join("|", new TreeSet<>(r.roles())), reason, r.purposes().iterator().next());
        return facilities;
    }

    private java.util.Set<java.util.UUID> facilityGrants(Principal p, Requirement r) {
        List<Object> args = new ArrayList<>();
        args.add(p.scope().tenantId()); args.add(p.actor());
        args.addAll(r.roles()); args.addAll(r.purposes());
        List<String> scopes = db.queryForList("select distinct g.resource_scope from access_grant g where g.tenant_id=? and g.subject=? and g.resource_scope like 'facility:%' and g.role in ("
            + Check.placeholders(r.roles().size()) + ") and g.purpose in (" + Check.placeholders(r.purposes().size()) + ")"
            + " and g.valid_from<=clock_timestamp() and g.valid_to>clock_timestamp()"
            + " and exists(select 1 from access_grant_event e where e.tenant_id=g.tenant_id and e.grant_id=g.grant_id and e.state='APPROVED')"
            + " and not exists(select 1 from access_grant_event e where e.tenant_id=g.tenant_id and e.grant_id=g.grant_id and e.state in ('REVOKED','REJECTED'))",
            String.class, args.toArray());
        java.util.Set<java.util.UUID> out = new java.util.TreeSet<>();
        for (String s : scopes) { try { out.add(java.util.UUID.fromString(s.substring("facility:".length()))); } catch (IllegalArgumentException ignored) { /* not a facility id: grants no facility */ } }
        return out;
    }

    /** Audited authorisation denial (HTTP 403). */
    public RuntimeException deny(Principal p, String action, String resource, String reason, String purpose) {
        audit.recordDenial(p, action, "authorization", resource, purpose, TenantSuspension.REASON.equals(reason) ? suspension.auditReason(reason) : reason);
        throw new FoundationExceptions.Denied(reason);
    }

    /**
     * A read or action on a record that exists but lies outside the caller's facility scope: audited as a denial (FACILITY_OUT_OF_SCOPE), and the caller is told the record was not found so that its
     * existence is not revealed. Use as {@code throw gate.outOfScope(...)}.
     */
    public RuntimeException outOfScope(Principal p, String action, String resourceType, String resourceRef, String purpose) {
        audit.recordDenial(p, action, resourceType, resourceRef, purpose, "FACILITY_OUT_OF_SCOPE");
        return new FoundationExceptions.Missing();
    }

    /** Audited invariant rejection (HTTP 422): the unsafe action is refused and prior state is retained. */
    public RuntimeException reject(Principal p, String action, String resourceType, String resourceRef, String purpose, String reason) {
        audit.recordDenial(p, action, resourceType, resourceRef, purpose, reason);
        throw new FoundationExceptions.Rejected(reason);
    }

    private String sessionProblem(Principal p, String action, Set<String> purposes) {
        String suspended = suspension.problem(p, action, purposes);
        if (suspended != null) return suspended;
        var tenant = p.scope().tenantId();
        String subject = p.actor();
        var status = db.queryForList("select event_type from identity_event where tenant_id=? and subject=? and event_type in ('SUSPENDED','REACTIVATED') order by seq desc limit 1",
            String.class, tenant, subject);
        if (!status.isEmpty() && "SUSPENDED".equals(status.getFirst())) return "SUBJECT_SUSPENDED";
        java.sql.Timestamp issued = java.sql.Timestamp.from(p.issuedAt());
        Boolean subjectRevoked = db.queryForObject("select exists(select 1 from identity_event where tenant_id=? and event_type='SUBJECT_REVOKED' and subject=? and occurred_at>=?)",
            Boolean.class, tenant, subject, issued);
        if (Boolean.TRUE.equals(subjectRevoked)) return "SESSION_REVOKED";
        if (p.jti() != null && Boolean.TRUE.equals(db.queryForObject("select exists(select 1 from identity_event where tenant_id=? and event_type='SESSION_REVOKED' and session_ref=?)",
            Boolean.class, tenant, p.jti()))) return "SESSION_REVOKED";
        if (p.deviceId() != null && Boolean.TRUE.equals(db.queryForObject("select exists(select 1 from identity_event where tenant_id=? and event_type='DEVICE_REVOKED' and device_ref=? and occurred_at>=?)",
            Boolean.class, tenant, p.deviceId(), issued))) return "DEVICE_REVOKED";
        return null;
    }

    private boolean hasGrant(Principal p, Requirement r) {
        List<Object> args = new ArrayList<>();
        args.add(p.scope().tenantId()); args.add(p.actor()); args.add(r.resourceScope());
        args.addAll(r.roles()); args.addAll(r.purposes());
        Long count = db.queryForObject("select count(*) from access_grant g where g.tenant_id=? and g.subject=? and g.resource_scope=? and g.role in ("
            + Check.placeholders(r.roles().size()) + ") and g.purpose in (" + Check.placeholders(r.purposes().size()) + ")"
            + " and g.valid_from<=clock_timestamp() and g.valid_to>clock_timestamp()"
            + " and exists(select 1 from access_grant_event e where e.tenant_id=g.tenant_id and e.grant_id=g.grant_id and e.state='APPROVED')"
            + " and not exists(select 1 from access_grant_event e where e.tenant_id=g.tenant_id and e.grant_id=g.grant_id and e.state in ('REVOKED','REJECTED'))",
            Long.class, args.toArray());
        return count != null && count > 0;
    }
}

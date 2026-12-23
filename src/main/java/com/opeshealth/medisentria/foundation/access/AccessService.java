package com.opeshealth.medisentria.foundation.access;

import com.opeshealth.medisentria.foundation.settings.Settings;
import com.opeshealth.medisentria.foundation.settings.Setting;
import com.opeshealth.medisentria.DatabaseScope;
import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CORE-07 RBAC/ABAC and delegation. Request, check separation of duties, approve, expire or revoke, and audit.
 * Deny by default; a role or scope never implies another; nobody approves their own grant.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class AccessService {
    public static final Set<String> ROLES = Set.of("epidemiologist", "partner_developer", "api_gateway", "document_officer", "exchange_client", "notification_dispatcher", "form_admin", "data_collector", "workflow_admin", "notification_admin", "communications_reviewer", "assigned_officer", "data_steward", "facility_data_officer", "device_admin", "device_operator", "facility_integration_officer", "national_programme_officer", "registry_steward", "government_reviewer", "facility_registrar", "security_admin",
        "tenant_admin", "privacy_officer", "terminology_steward", "clinical_reviewer", "auditor", "surveillance_officer", "district_officer",
        "malaria_officer", "incident_commander", "facility_surveillance_officer", "vaccinator", "epi_officer",
        "reporting_officer", "report_reviewer", "integration_admin", "facility_admin", "analyst", "lab_verifier", "programme_steward", "contact_tracer", "indicator_steward", "emergency_coordinator", "emergency_authority", "population_steward", "campaign_planner", "campaign_site_lead", "cold_chain_officer", "stock_owner", "safety_assessor", "safety_reporter", "pharmacovigilance_officer", "data_governance_reviewer", "researcher", "geospatial_analyst", "registration_officer", "identity_steward", "tenant_registrar", "ntd_officer", "campaign_manager", "assigned_clinician", "death_certifier", "hiv_programme_officer", "localisation_steward", "mortality_coder", "mortality_officer", "sre", "tb_programme_officer", "subscription_admin", "support_agent", "forecasting_analyst", "chw", "chw_supervisor", "maternal_officer", "midwife", "ncd_officer", "one_health_officer", "child_health_officer", "amr_officer", "civil_registry_officer", "logistics_officer", "pharmacist", "import_officer", "import_reviewer", "civil_liaison", "district_data_officer", "regional_data_officer");
    public static final Set<String> PURPOSES = Set.of("foundation_administration", "registry_management", "terminology_management", "audit_review", "disease_surveillance", "malaria_programme", "immunisation_programme", "government_reporting", "facility_performance", "national_dashboard", "offline_operations", "data_quality", "communication", "workflow_operations", "form_collection", "data_exchange", "document_management", "api_access", "report_export", "outbreak_detection", "laboratory_surveillance", "outbreak_response", "programme_definitions", "contact_tracing", "national_indicators", "emergency_coordination", "population_denominators", "vaccination_campaigns", "cold_chain_monitoring", "vaccine_safety", "pharmacovigilance", "research_evaluation", "geospatial_analysis", "patient_identity", "workforce_registry", "tenant_lifecycle", "information_governance", "ntd_programme", "backup_recovery", "hiv_programme", "localisation", "mortality_surveillance", "system_monitoring", "subscription_licensing", "support_operations", "forecasting", "community_health", "maternal_health", "ncd_programme", "one_health_surveillance", "child_health_programme", "antimicrobial_resistance", "civil_registration", "commodity_monitoring", "prevention_campaigns", "data_import", "area_dashboard");
    /** Separation of duties: a subject may not hold both roles of a pair at the same time. */
    static final Map<String, Set<String>> CONFLICTS = Map.ofEntries(
        Map.entry("registry_steward", Set.of("government_reviewer")),
        Map.entry("government_reviewer", Set.of("registry_steward", "facility_registrar")),
        Map.entry("facility_registrar", Set.of("government_reviewer")),
        Map.entry("security_admin", Set.of("auditor")),
        Map.entry("auditor", Set.of("security_admin")),
        Map.entry("terminology_steward", Set.of("clinical_reviewer")),
        Map.entry("clinical_reviewer", Set.of("terminology_steward")),
        Map.entry("death_certifier", Set.of("mortality_coder")),
        Map.entry("mortality_coder", Set.of("death_certifier")),
        Map.entry("researcher", Set.of("data_governance_reviewer")),
        Map.entry("data_governance_reviewer", Set.of("researcher")));
    private static final Pattern SCOPE = Pattern.compile("tenant|facility:[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}|area:[A-Z0-9][A-Z0-9_.-]{1,39}");
    /** Roles that exist only for roll-up dashboards: always scoped to one published administrative area ("area:CODE"), never tenant-wide or to a facility. */
    public static final Map<String, String> AREA_ROLE_LEVEL = Map.of("district_data_officer", "DISTRICT", "regional_data_officer", "REGION");
    public static final Gate.Requirement ADMIN = Gate.Requirement.of(Set.of("security_admin", "tenant_admin"), Set.of("foundation_administration"), false);
    public static final Gate.Requirement DECIDE = Gate.Requirement.of(Set.of("security_admin"), Set.of("foundation_administration"), true);
    public static final Gate.Requirement REVIEW = Gate.Requirement.of(Set.of("security_admin", "privacy_officer", "government_reviewer"), Set.of("foundation_administration", "audit_review"), false);

    public record RequestCommand(UUID requestId, String subject, String role, String resourceScope, String purpose, Instant validFrom, Instant validTo) {}
    public record GrantView(UUID grantId, String subject, String role, String resourceScope, String purpose, Instant validFrom,
                            Instant validTo, String requestedBy, String state) {}
    public record GrantPage(List<GrantView> items, String nextCursor) {}
    public record Decision(String state, String actor, String approvalRef, Instant occurredAt) {}
    public record GrantDetail(GrantView grant, Instant requestedAt, List<Decision> decisions) {}
    public static final Set<String> STATES = Set.of("REQUESTED", "APPROVED", "REJECTED", "REVOKED", "EXPIRED");
    /** Governed export of the grant register: reviewer roles with fresh step-up. */
    public static final Gate.Requirement EXPORT = Gate.Requirement.of(Set.of("security_admin", "privacy_officer", "government_reviewer"), Set.of("foundation_administration", "audit_review"), true);
    public record ExpiryReport(List<GrantView> expiringWithin30Days, Map<String, Long> deniedAccessesByReason) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    private final com.opeshealth.medisentria.foundation.geography.GeographyService geography;
    public AccessService(JdbcTemplate db, Gate gate, AuditService audit, com.opeshealth.medisentria.foundation.geography.GeographyService geography) { this.db = db; this.gate = gate; this.audit = audit; this.geography = geography; }

    private static final String STATE = "case when exists(select 1 from access_grant_event e where e.tenant_id=g.tenant_id and e.grant_id=g.grant_id and e.state='REVOKED') then 'REVOKED'"
        + " when exists(select 1 from access_grant_event e where e.tenant_id=g.tenant_id and e.grant_id=g.grant_id and e.state='REJECTED') then 'REJECTED'"
        + " when exists(select 1 from access_grant_event e where e.tenant_id=g.tenant_id and e.grant_id=g.grant_id and e.state='APPROVED') then (case when g.valid_to<=clock_timestamp() then 'EXPIRED' else 'APPROVED' end)"
        + " else 'REQUESTED' end";
    private static final org.springframework.jdbc.core.RowMapper<GrantView> MAP = (rs, i) -> new GrantView(rs.getObject("grant_id", UUID.class),
        rs.getString("subject"), rs.getString("role"), rs.getString("resource_scope"), rs.getString("purpose"),
        rs.getObject("valid_from", java.time.OffsetDateTime.class).toInstant(), rs.getObject("valid_to", java.time.OffsetDateTime.class).toInstant(),
        rs.getString("requested_by"), rs.getString("state"));
    private static final String SELECT = "select g.grant_id,g.subject,g.role,g.resource_scope,g.purpose,g.valid_from,g.valid_to,g.requested_by," + STATE + " as state from access_grant g ";

    @Transactional
    public GrantView request(Principal p, RequestCommand c) {
        gate.require(p, "ACCESS_REQUEST", ADMIN);
        Check.required(c, "command"); Check.required(c.requestId(), "requestId");
        Check.match(c.subject(), Check.OPAQUE, "subject");
        Check.in(c.role(), ROLES, "role"); Check.in(c.purpose(), PURPOSES, "purpose");
        Check.match(c.resourceScope(), SCOPE, "resourceScope");
        Check.required(c.validFrom(), "validFrom"); Check.required(c.validTo(), "validTo");
        // Normalise to the database's microsecond precision so replay comparison and storage agree (the driver rounds, not truncates).
        c = new RequestCommand(c.requestId(), c.subject(), c.role(), c.resourceScope(), c.purpose(), micro(c.validFrom()), micro(c.validTo()));
        if (!c.validTo().isAfter(c.validFrom())) throw new IllegalArgumentException("Invalid validity");
        boolean areaRole = AREA_ROLE_LEVEL.containsKey(c.role()), areaScope = c.resourceScope().startsWith("area:");
        if (areaRole != areaScope) {
            throw gate.reject(p, "ACCESS_REQUEST", "access_grant", c.requestId().toString(), "foundation_administration", areaRole ? "AREA_ROLE_NEEDS_AREA_SCOPE" : "AREA_SCOPE_ONLY_FOR_AREA_ROLES");
        }
        if (areaRole && !"area_dashboard".equals(c.purpose())) {
            throw gate.reject(p, "ACCESS_REQUEST", "access_grant", c.requestId().toString(), "foundation_administration", "AREA_ROLE_NEEDS_AREA_PURPOSE");
        }
        if (areaRole && !geography.unitLevelsAsOf(p.scope(), java.time.LocalDate.now(), c.resourceScope().substring("area:".length())).contains(AREA_ROLE_LEVEL.get(c.role()))) {
            throw gate.reject(p, "ACCESS_REQUEST", "access_grant", c.requestId().toString(), "foundation_administration", "AREA_NOT_IN_FORCE");
        }
        if (Duration.between(c.validFrom(), c.validTo()).compareTo(maxGrant(p)) > 0) {
            throw gate.reject(p, "ACCESS_REQUEST", "access_grant", c.requestId().toString(), "foundation_administration", "GRANT_TOO_LONG");
        }
        var existing = db.query(SELECT + "where g.tenant_id=? and g.grant_id=?", MAP, p.scope().tenantId(), c.requestId());
        if (!existing.isEmpty()) {
            GrantView old = existing.getFirst();
            boolean same = old.subject().equals(c.subject()) && old.role().equals(c.role()) && old.resourceScope().equals(c.resourceScope())
                && old.purpose().equals(c.purpose()) && old.validFrom().equals(micro(c.validFrom())) && old.validTo().equals(micro(c.validTo()));
            if (same) return old;
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        db.update("insert into access_grant(tenant_id,grant_id,subject,role,resource_scope,purpose,valid_from,valid_to,requested_by) values (?,?,?,?,?,?,?,?,?)",
            p.scope().tenantId(), c.requestId(), c.subject(), c.role(), c.resourceScope(), c.purpose(),
            java.sql.Timestamp.from(c.validFrom()), java.sql.Timestamp.from(c.validTo()), p.actor());
        audit.record(p, "ACCESS_REQUEST", "access_grant", c.requestId().toString(), "foundation_administration", "REQUESTED");
        return view(p, c.requestId());
    }

    @Transactional
    public GrantView decide(Principal p, UUID grantId, String decision, String approvalRef) {
        Check.required(grantId, "grantId"); Check.in(decision, Set.of("APPROVE", "REJECT", "REVOKE"), "decision");
        Check.match(approvalRef, Check.REF, "approvalRef");
        gate.require(p, "ACCESS_" + decision, DECIDE);
        GrantView grant = view(p, grantId);
        String target = switch (decision) { case "APPROVE" -> "APPROVED"; case "REJECT" -> "REJECTED"; default -> "REVOKED"; };
        if (grant.state().equals(target)) return grant; // idempotent replay
        if (!decision.equals("REVOKE") && (grant.requestedBy().equals(p.actor()) || grant.subject().equals(p.actor()))) {
            throw gate.reject(p, "ACCESS_" + decision, "access_grant", grantId.toString(), "foundation_administration", "SELF_APPROVAL");
        }
        if (decision.equals("REVOKE") ? !grant.state().equals("APPROVED") : !grant.state().equals("REQUESTED")) {
            throw new FoundationExceptions.Conflict("INVALID_STATE_" + grant.state());
        }
        if (decision.equals("APPROVE")) {
            // The limit in force now, which may be shorter than when the grant was requested.
            if (Duration.between(grant.validFrom(), grant.validTo()).compareTo(maxGrant(p)) > 0) {
                throw gate.reject(p, "ACCESS_APPROVE", "access_grant", grantId.toString(), "foundation_administration", "GRANT_TOO_LONG");
            }
            if (!grant.validTo().isAfter(Instant.now())) {
                throw gate.reject(p, "ACCESS_APPROVE", "access_grant", grantId.toString(), "foundation_administration", "GRANT_ALREADY_EXPIRED");
            }
            for (String conflicting : CONFLICTS.getOrDefault(grant.role(), Set.of())) {
                Long held = db.queryForObject("select count(*) from access_grant g where g.tenant_id=? and g.subject=? and g.role=? and g.valid_to>clock_timestamp()"
                    + " and exists(select 1 from access_grant_event e where e.tenant_id=g.tenant_id and e.grant_id=g.grant_id and e.state='APPROVED')"
                    + " and not exists(select 1 from access_grant_event e where e.tenant_id=g.tenant_id and e.grant_id=g.grant_id and e.state in ('REVOKED','REJECTED'))",
                    Long.class, p.scope().tenantId(), grant.subject(), conflicting);
                if (held != null && held > 0) {
                    throw gate.reject(p, "ACCESS_APPROVE", "access_grant", grantId.toString(), "foundation_administration", "SEPARATION_OF_DUTIES");
                }
            }
        }
        db.update("insert into access_grant_event(tenant_id,grant_id,state,actor,approval_ref) values (?,?,?,?,?)",
            p.scope().tenantId(), grantId, target, p.actor(), approvalRef);
        audit.record(p, "ACCESS_" + decision, "access_grant", grantId.toString(), "foundation_administration", target);
        return view(p, grantId);
    }

    @Transactional(readOnly = true)
    public List<GrantView> list(Principal p, String subject) { return listPage(p, subject, null, null).items(); }

    /** Plain grant list, keyset paged newest first (the filtered, searchable register is {@link #register}). */
    @Transactional(readOnly = true)
    public Keyset.Page<GrantView> listPage(Principal p, String subject, String cursor, Integer limit) { return listPage(p, subject, null, ListFilter.NONE, cursor, limit); }

    /** Narrowed by the day a grant was requested, its state, its role and a part of the person's identifier, all in SQL before the page cut. */
    @Transactional(readOnly = true)
    public Keyset.Page<GrantView> listPage(Principal p, String subject, String role, ListFilter filter, String cursor, Integer limit) {
        gate.require(p, "ACCESS_LIST", REVIEW);
        String st = filter.status() == null ? null : Check.in(filter.status(), STATES, "status"), rl = blank(role) ? null : Check.in(role, ROLES, "role");
        String subj = subject != null && !subject.isBlank() ? Check.match(subject, Check.OPAQUE, "subject") : null;
        var after = Keyset.after(cursor);
        int size = Keyset.size(limit);
        List<Object> binds = new ArrayList<>(Arrays.asList(p.scope().tenantId(), subj, subj, st, st, rl, rl, filter.search(), filter.search()));
        binds.addAll(Arrays.asList(filter.periodBinds()));
        return Keyset.page(db.query("select * from (" + SELECT.replace(" from access_grant g ", ", g.requested_at from access_grant g ") + "where g.tenant_id=?) x where (?::text is null or x.subject=?)"
            + " and (?::text is null or x.state=?) and (?::text is null or x.role=?) and (?::text is null or position(? in lower(x.subject))>0)" + ListFilter.period("x.requested_at") + "and "
            + Keyset.seek("x.requested_at", "x.grant_id") + Keyset.order("x.requested_at", "x.grant_id") + "limit ?",
            Keyset.keyed(MAP, "requested_at", "grant_id"), Keyset.binds(after, size, binds.toArray())), size);
    }

    /** CORE-07-P01: register filtered by state, role and subject substring; keyset paging on (requested_at desc, grant_id). */
    @Transactional(readOnly = true)
    public GrantPage register(Principal p, String state, String role, String search, String cursor, int limit) {
        gate.require(p, "ACCESS_LIST", REVIEW);
        String st = blank(state) ? null : Check.in(state, STATES, "state");
        String rl = blank(role) ? null : Check.in(role, ROLES, "role");
        String q = blank(search) ? null : Check.match(search, Check.OPAQUE, "search");
        java.sql.Timestamp afterAt = null; UUID afterId = null;
        if (!blank(cursor)) {
            String[] parts = Check.match(cursor, Check.OPAQUE, "cursor").split("_", 2);
            try {
                afterAt = java.sql.Timestamp.from(Instant.EPOCH.plus(Long.parseLong(parts[0]), java.time.temporal.ChronoUnit.MICROS));
                afterId = UUID.fromString(parts[1]);
            } catch (RuntimeException ex) { throw new IllegalArgumentException("Invalid cursor"); }
        }
        int size = Math.max(1, Math.min(limit, 200));
        var rows = db.query("select x.*, x.requested_at from (" + SELECT.replace(" from access_grant g ", ", g.requested_at from access_grant g ") + "where g.tenant_id=?) x"
            + " where (?::text is null or x.state=?) and (?::text is null or x.role=?) and (?::text is null or strpos(lower(x.subject), lower(?))>0)"
            + " and (?::timestamptz is null or (x.requested_at, x.grant_id) < (?::timestamptz, ?::uuid)) order by x.requested_at desc, x.grant_id desc limit ?",
            (rs, i) -> new Object[] { MAP.mapRow(rs, i), rs.getObject("requested_at", java.time.OffsetDateTime.class).toInstant() },
            p.scope().tenantId(), st, st, rl, rl, q, q, afterAt, afterAt, afterId, size + 1);
        List<GrantView> items = new ArrayList<>();
        for (int i = 0; i < Math.min(size, rows.size()); i++) items.add((GrantView) rows.get(i)[0]);
        String next = null;
        if (rows.size() > size) {
            Instant at = (Instant) rows.get(size - 1)[1];
            next = java.time.temporal.ChronoUnit.MICROS.between(Instant.EPOCH, at) + "_" + items.getLast().grantId();
        }
        return new GrantPage(items, next);
    }

    /** CORE-07-P02: one grant with its decision timeline (who decided, with which approval reference, when). */
    @Transactional(readOnly = true)
    public GrantDetail detail(Principal p, UUID grantId) {
        gate.require(p, "ACCESS_READ", REVIEW);
        Check.required(grantId, "grantId");
        GrantView g = view(p, grantId);
        Instant requestedAt = db.queryForObject("select requested_at from access_grant where tenant_id=? and grant_id=?", java.time.OffsetDateTime.class, p.scope().tenantId(), grantId).toInstant();
        var decisions = db.query("select state, actor, approval_ref, occurred_at from access_grant_event where tenant_id=? and grant_id=? order by seq",
            (rs, i) -> new Decision(rs.getString("state"), rs.getString("actor"), rs.getString("approval_ref"), rs.getObject("occurred_at", java.time.OffsetDateTime.class).toInstant()),
            p.scope().tenantId(), grantId);
        return new GrantDetail(g, requestedAt, decisions);
    }

    /** CORE-07-P03: governed CSV export of the grant register with the approving reference. Step-up required; audited with the row count. */
    @Transactional
    public String exportCsv(Principal p) { return exportCsv(p, com.opeshealth.medisentria.foundation.ListFilter.NONE); }
    /** Access asked for in the period. */
    @Transactional
    public String exportCsv(Principal p, com.opeshealth.medisentria.foundation.ListFilter period) {
        gate.require(p, "ACCESS_EXPORT", EXPORT);
        var rows = db.query(SELECT.replace(" from access_grant g ", ", (select e.approval_ref from access_grant_event e where e.tenant_id=g.tenant_id and e.grant_id=g.grant_id and e.state='APPROVED') as approval_ref from access_grant g ")
            + "where g.tenant_id=?" + com.opeshealth.medisentria.foundation.ListFilter.period("g.requested_at") + "order by g.requested_at, g.grant_id", (rs, i) -> new Object[] { MAP.mapRow(rs, i), rs.getString("approval_ref") }, period.binds(p.scope().tenantId()));
        StringBuilder out = new StringBuilder("grant_id,subject,role,resource_scope,purpose,valid_from,valid_to,state,approval_ref\n");
        for (Object[] r : rows) {
            GrantView g = (GrantView) r[0];
            out.append(g.grantId()).append(',').append(csv(g.subject())).append(',').append(g.role()).append(',').append(csv(g.resourceScope())).append(',').append(g.purpose())
                .append(',').append(g.validFrom()).append(',').append(g.validTo()).append(',').append(g.state()).append(',').append(csv((String) r[1])).append('\n');
        }
        audit.record(p, "ACCESS_EXPORT", "access_grant_register", p.scope().tenantId().toString(), "foundation_administration", "EXPORTED_" + rows.size());
        return out.toString();
    }
    private static boolean blank(String v) { return v == null || v.isBlank(); }
    private static String csv(String v) { return com.opeshealth.medisentria.foundation.facility.FacilityService.csv(v); }

    public record MyAccess(String subject, List<String> roles, List<String> capabilities) {}

    /** The caller's own currently effective roles, so the interface can show only the areas the caller may use. Authorisation is still enforced server-side per request. */
    @Transactional(readOnly = true)
    public MyAccess myAccess(Principal p) {
        gate.requireAuthenticated(p, "ACCESS_SELF");
        var roles = db.queryForList("select distinct g.role from access_grant g where g.tenant_id=? and g.subject=? and g.valid_from<=clock_timestamp() and g.valid_to>clock_timestamp()"
            + " and exists(select 1 from access_grant_event e where e.tenant_id=g.tenant_id and e.grant_id=g.grant_id and e.state='APPROVED')"
            + " and not exists(select 1 from access_grant_event e where e.tenant_id=g.tenant_id and e.grant_id=g.grant_id and e.state in ('REVOKED','REJECTED')) order by 1",
            String.class, p.scope().tenantId(), p.actor());
        return new MyAccess(p.actor(), roles, Capabilities.effective(gate, p));
    }

    /** Report: grant expiry and denied accesses. */
    @Transactional(readOnly = true)
    public ExpiryReport report(Principal p) { return report(p, com.opeshealth.medisentria.foundation.ListFilter.NONE); }
    /** Refusals in the period; expiring access is always the coming 30 days. */
    @Transactional(readOnly = true)
    public ExpiryReport report(Principal p, com.opeshealth.medisentria.foundation.ListFilter period) {
        gate.require(p, "ACCESS_REPORT", REVIEW);
        var expiring = db.query("select * from (" + SELECT + "where g.tenant_id=?) x where x.state='APPROVED' and x.valid_to<=clock_timestamp()+interval '30 days' order by x.valid_to",
            MAP, p.scope().tenantId());
        Object[] w = period.periodBinds();
        return new ExpiryReport(expiring, audit.deniedByReason(p.scope(), instant(w[0]), instant(w[2])));
    }

    private GrantView view(Principal p, UUID grantId) {
        DatabaseScope.bind(db, p.scope());
        var rows = db.query(SELECT + "where g.tenant_id=? and g.grant_id=?", MAP, p.scope().tenantId(), grantId);
        if (rows.isEmpty()) throw new FoundationExceptions.Missing();
        return rows.getFirst();
    }
    private Duration maxGrant(Principal p) { return Duration.ofDays(Settings.value(db, p.scope().tenantId(), Setting.MAX_GRANT_DAYS)); }
    private static Instant instant(Object at) { return at == null ? null : ((java.sql.Timestamp) at).toInstant(); }
    private static Instant micro(Instant i) { return i.truncatedTo(java.time.temporal.ChronoUnit.MICROS); }
}

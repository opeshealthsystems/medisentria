package com.opeshealth.medisentria.foundation.tenancy;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import java.sql.Array;
import java.sql.SQLException;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CORE-02 organisation and tenant lifecycle. The operating tenant keeps an append-only register of organisation tenancy requests. Workflow: a tenant registrar requests a tenancy;
 * a government reviewer other than the requester verifies authority and legal entity; a tenant administrator other than the requester and the verifier approves provisioning and
 * product scopes (step-up); the administrator may suspend, reactivate or offboard (offboarding needs an export reference and a revocation reference). Invariants: no self-verification
 * or self-approval; one tenancy per organisation and one organisation per provisioned tenant within a register (no cross-tenant membership); approved scopes are a subset of those
 * requested; a suspended or offboarded organisation is blocked at request time (see TenantSuspension; only the configured platform register's entries take effect);
 * changes to its tenancy record are refused except on the continuity path named when it was suspended; nothing is updated or deleted (retention preserved).
 * Re-implements HealthCore tenant-governance lifecycle concepts natively on JDBC with forced RLS (binding reuse decision: ADAPT concepts only).
 * Gaps: provisioning itself (creating the tenant's first grants, configuration and keys) is not executed here; the export and revocation references are not yet checked against the
 * export and identity modules; legal-entity verification is a reviewer-supplied reference, not a registry lookup.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class TenantLifecycleService {
    static final Set<String> PURPOSE = Set.of("tenant_lifecycle");
    public static final Gate.Requirement REQUEST = Gate.Requirement.of(Set.of("tenant_registrar"), PURPOSE, false);
    public static final Gate.Requirement VERIFY = Gate.Requirement.of(Set.of("government_reviewer"), PURPOSE, false);
    public static final Gate.Requirement ADMINISTER = Gate.Requirement.of(Set.of("tenant_admin"), PURPOSE, true);
    public static final Gate.Requirement REJECT = Gate.Requirement.of(Set.of("government_reviewer", "tenant_admin"), PURPOSE, false);
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("tenant_registrar", "tenant_admin", "government_reviewer"), PURPOSE, false);
    static final Set<String> STATES = Set.of("REQUESTED", "VERIFIED", "ACTIVE", "SUSPENDED", "OFFBOARDED", "REJECTED");

    public record Event(String state, String evidenceRef, String secondaryRef, String reasonCode, List<String> approvedEntitlements, String actor, Instant at) {}
    public record TenancyView(UUID requestId, String organisationRef, String registrationRef, UUID tenantId, String controllerRef, List<String> requestedEntitlements,
        List<String> productEntitlements, String status, String requestedBy, String verifiedBy, String approvedBy, String continuityRef, List<Event> timeline, Instant createdAt) {}
    public record Report(long tenancies, long requested, long verified, long active, long suspended, long suspendedWithContinuity, long offboarded, long rejected,
        Double meanHoursRequestToActive, long awaitingDecision, Instant sourceWatermark) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    private final TenantSuspension suspension;
    public TenantLifecycleService(JdbcTemplate db, Gate gate, AuditService audit, TenantSuspension suspension) { this.db = db; this.gate = gate; this.audit = audit; this.suspension = suspension; }

    /** Suspension changes reach another organisation, so only the configured platform register may make them. */
    private void platformRegisterOnly(Principal p, String action, UUID id) {
        String problem = suspension.registerProblem(p.scope().tenantId());
        if (problem != null) throw gate.reject(p, action, "tl_request", id.toString(), "tenant_lifecycle", problem);
    }

    private static List<String> list(Array a) throws SQLException { return a == null ? null : List.of((String[]) a.getArray()); }
    private static String pg(List<String> values) { return "{" + String.join(",", values) + "}"; }

    /** Validates a list of product scope codes; returns a sorted, de-duplicated copy. */
    static List<String> entitlements(List<String> values) {
        if (values == null || values.isEmpty() || values.size() > 20) throw new IllegalArgumentException("Invalid productEntitlements");
        for (String v : values) Check.match(v, Check.CODE, "productEntitlements");
        return List.copyOf(new TreeSet<>(values));
    }

    /** The derived state: the latest event other than an amendment, or REQUESTED when there is none. */
    static String state(List<Event> timeline) {
        String s = "REQUESTED";
        for (Event e : timeline) if (!e.state().equals("AMENDED")) s = e.state();
        return s;
    }

    private TenancyView view(Principal p, UUID id) {
        UUID t = p.scope().tenantId();
        var r = db.query("select organisation_ref,registration_ref,provisioned_tenant_id,controller_ref,product_entitlements,requested_by,created_at from tl_request where tenant_id=? and request_id=?",
            (rs, n) -> new Object[] { rs.getString(1), rs.getString(2), rs.getObject(3, UUID.class), rs.getString(4), list(rs.getArray(5)), rs.getString(6), rs.getTimestamp(7).toInstant() }, t, id);
        if (r.isEmpty()) throw new FoundationExceptions.Missing();
        Object[] o = r.getFirst();
        List<Event> timeline = db.query("select state,evidence_ref,secondary_ref,reason_code,approved_entitlements,actor,occurred_at from tl_event where tenant_id=? and request_id=? order by seq",
            (rs, n) -> new Event(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), list(rs.getArray(5)), rs.getString(6), rs.getTimestamp(7).toInstant()), t, id);
        String status = state(timeline);
        List<String> granted = List.of();
        String verifiedBy = null, approvedBy = null, continuity = null;
        for (Event e : timeline) {
            if (e.approvedEntitlements() != null) granted = e.approvedEntitlements();
            if (e.state().equals("VERIFIED")) verifiedBy = e.actor();
            if (e.state().equals("ACTIVE") && approvedBy == null) approvedBy = e.actor();
            if (e.state().equals("SUSPENDED")) continuity = e.secondaryRef();
        }
        if (!status.equals("SUSPENDED")) continuity = null;
        if (status.equals("OFFBOARDED")) granted = List.of();
        @SuppressWarnings("unchecked") List<String> requested = (List<String>) o[4];
        return new TenancyView(id, (String) o[0], (String) o[1], (UUID) o[2], (String) o[3], requested, granted, status, (String) o[5], verifiedBy, approvedBy, continuity, timeline, (Instant) o[6]);
    }

    /**
     * The view, after taking a per-tenancy lock held until commit: status changes to one tenancy run one at a time, so each sees the previous one and the event order is the commit order.
     */
    private TenancyView locked(Principal p, UUID id) {
        db.query("select pg_advisory_xact_lock(hashtextextended(?,0))", rs -> null, "tenancy:" + p.scope().tenantId() + ":" + id);
        return view(p, id);
    }

    private void event(Principal p, UUID id, String state, String evidence, String secondary, String reason, List<String> approved) {
        db.update("insert into tl_event(tenant_id,request_id,state,evidence_ref,secondary_ref,reason_code,approved_entitlements,actor) values (?,?,?,?,?,?,?::text[],?)",
            p.scope().tenantId(), id, state, evidence, secondary, reason, approved == null ? null : pg(approved), p.actor());
    }

    private static FoundationExceptions.Conflict invalid(TenancyView v) { return new FoundationExceptions.Conflict("INVALID_STATE_" + v.status()); }

    /** A tenant registrar requests a tenancy for an organisation. Replaying the same id with the same content returns the stored request. */
    @Transactional
    public TenancyView request(Principal p, UUID requestId, String organisationRef, String registrationRef, UUID tenantId, String controllerRef, List<String> productEntitlements) {
        gate.require(p, "TENANCY_REQUEST", REQUEST);
        Check.required(requestId, "requestId"); Check.match(organisationRef, Check.REF, "organisationRef"); Check.match(registrationRef, Check.REF, "registrationRef");
        Check.required(tenantId, "tenantId"); Check.match(controllerRef, Check.REF, "controllerRef");
        List<String> ents = entitlements(productEntitlements);
        UUID t = p.scope().tenantId();
        var prior = db.query("select organisation_ref,registration_ref,provisioned_tenant_id,controller_ref,product_entitlements from tl_request where tenant_id=? and request_id=?",
            (rs, n) -> List.of(rs.getString(1), rs.getString(2), rs.getObject(3, UUID.class), rs.getString(4), list(rs.getArray(5))), t, requestId);
        if (!prior.isEmpty()) {
            if (prior.getFirst().equals(List.of(organisationRef, registrationRef, tenantId, controllerRef, ents))) return view(p, requestId);
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        if (tenantId.equals(t)) throw gate.reject(p, "TENANCY_REQUEST", "tl_request", requestId.toString(), "tenant_lifecycle", "TENANT_IS_REGISTER");
        if (!db.queryForList("select 1 from tl_request where tenant_id=? and organisation_ref=?", Integer.class, t, organisationRef).isEmpty())
            throw gate.reject(p, "TENANCY_REQUEST", "tl_request", requestId.toString(), "tenant_lifecycle", "ORGANISATION_ALREADY_REGISTERED");
        if (!db.queryForList("select 1 from tl_request where tenant_id=? and provisioned_tenant_id=?", Integer.class, t, tenantId).isEmpty())
            throw gate.reject(p, "TENANCY_REQUEST", "tl_request", requestId.toString(), "tenant_lifecycle", "CROSS_TENANT_MEMBERSHIP");
        db.update("insert into tl_request(tenant_id,request_id,organisation_ref,registration_ref,provisioned_tenant_id,controller_ref,product_entitlements,requested_by) values (?,?,?,?,?,?,?::text[],?)",
            t, requestId, organisationRef, registrationRef, tenantId, controllerRef, pg(ents), p.actor());
        audit.record(p, "TENANCY_REQUEST", "tl_request", requestId.toString(), "tenant_lifecycle", "REQUESTED");
        return view(p, requestId);
    }

    /** A government reviewer other than the requester verifies authority and the legal entity. */
    @Transactional
    public TenancyView verify(Principal p, UUID id, String authorityRef, String legalEntityRef) {
        gate.require(p, "TENANCY_VERIFY", VERIFY);
        Check.match(authorityRef, Check.REF, "authorityRef"); Check.match(legalEntityRef, Check.REF, "legalEntityRef");
        TenancyView v = locked(p, id);
        if (v.status().equals("VERIFIED")) return v;
        if (!v.status().equals("REQUESTED")) throw invalid(v);
        if (p.actor().equals(v.requestedBy())) throw gate.reject(p, "TENANCY_VERIFY", "tl_request", id.toString(), "tenant_lifecycle", "SELF_TENANCY_VERIFICATION");
        event(p, id, "VERIFIED", authorityRef, legalEntityRef, null, null);
        audit.record(p, "TENANCY_VERIFY", "tl_request", id.toString(), "tenant_lifecycle", "VERIFIED");
        return view(p, id);
    }

    /** A tenant administrator other than the requester and the verifier approves provisioning and the product scopes (a subset of those requested). Requires step-up. */
    @Transactional
    public TenancyView approve(Principal p, UUID id, String approvalRef, List<String> productEntitlements) {
        gate.require(p, "TENANCY_APPROVE", ADMINISTER);
        Check.match(approvalRef, Check.REF, "approvalRef");
        List<String> ents = entitlements(productEntitlements);
        TenancyView v = locked(p, id);
        if (v.status().equals("ACTIVE") && v.productEntitlements().equals(ents) && p.actor().equals(v.approvedBy())) return v;
        if (!v.status().equals("VERIFIED")) throw invalid(v);
        if (p.actor().equals(v.requestedBy()) || p.actor().equals(v.verifiedBy())) throw gate.reject(p, "TENANCY_APPROVE", "tl_request", id.toString(), "tenant_lifecycle", "SELF_APPROVAL");
        if (!v.requestedEntitlements().containsAll(ents)) throw gate.reject(p, "TENANCY_APPROVE", "tl_request", id.toString(), "tenant_lifecycle", "ENTITLEMENT_NOT_REQUESTED");
        event(p, id, "ACTIVE", approvalRef, null, null, ents);
        audit.record(p, "TENANCY_APPROVE", "tl_request", id.toString(), "tenant_lifecycle", "ACTIVE");
        return view(p, id);
    }

    /** A reviewer or administrator other than the requester rejects a request that is not yet approved. */
    @Transactional
    public TenancyView reject(Principal p, UUID id, String reasonCode) {
        gate.require(p, "TENANCY_REJECT", REJECT);
        Check.match(reasonCode, Check.CODE, "reasonCode");
        TenancyView v = locked(p, id);
        if (v.status().equals("REJECTED")) return v;
        if (!v.status().equals("REQUESTED") && !v.status().equals("VERIFIED")) throw invalid(v);
        if (p.actor().equals(v.requestedBy())) throw gate.reject(p, "TENANCY_REJECT", "tl_request", id.toString(), "tenant_lifecycle", "SELF_APPROVAL");
        event(p, id, "REJECTED", null, null, reasonCode, null);
        audit.record(p, "TENANCY_REJECT", "tl_request", id.toString(), "tenant_lifecycle", "REJECTED");
        return view(p, id);
    }

    /**
     * Suspends an active tenancy, blocking every request of that organisation's tenant (see {@link TenantSuspension}). An optional continuity reference names the approved path by
     * which legal disease reporting may continue. Platform register only; requires step-up.
     */
    @Transactional
    public TenancyView suspend(Principal p, UUID id, String reasonCode, String continuityRef) {
        gate.require(p, "TENANCY_SUSPEND", ADMINISTER);
        Check.match(reasonCode, Check.CODE, "reasonCode");
        if (continuityRef != null) Check.match(continuityRef, Check.REF, "continuityRef");
        TenancyView v = locked(p, id);
        platformRegisterOnly(p, "TENANCY_SUSPEND", id);
        if (v.status().equals("SUSPENDED")) return v;
        if (!v.status().equals("ACTIVE")) throw invalid(v);
        event(p, id, "SUSPENDED", null, continuityRef, reasonCode, null);
        audit.record(p, "TENANCY_SUSPEND", "tl_request", id.toString(), "tenant_lifecycle", "SUSPENDED");
        return view(p, id);
    }

    @Transactional
    public TenancyView reactivate(Principal p, UUID id, String approvalRef) {
        gate.require(p, "TENANCY_REACTIVATE", ADMINISTER);
        Check.match(approvalRef, Check.REF, "approvalRef");
        TenancyView v = locked(p, id);
        platformRegisterOnly(p, "TENANCY_REACTIVATE", id);
        if (v.status().equals("ACTIVE")) return v;
        if (!v.status().equals("SUSPENDED")) throw invalid(v);
        event(p, id, "ACTIVE", approvalRef, null, null, v.productEntitlements());
        audit.record(p, "TENANCY_REACTIVATE", "tl_request", id.toString(), "tenant_lifecycle", "ACTIVE");
        return view(p, id);
    }

    /** Changes the approved product scopes. Refused while suspended unless the caller cites the continuity path named at suspension. Requires step-up. */
    @Transactional
    public TenancyView amend(Principal p, UUID id, List<String> productEntitlements, String continuityRef) {
        gate.require(p, "TENANCY_AMEND", ADMINISTER);
        List<String> ents = entitlements(productEntitlements);
        TenancyView v = locked(p, id);
        if (v.status().equals("SUSPENDED")) {
            if (v.continuityRef() == null || !v.continuityRef().equals(continuityRef)) throw gate.reject(p, "TENANCY_AMEND", "tl_request", id.toString(), "tenant_lifecycle", "TENANT_SUSPENDED");
        } else if (!v.status().equals("ACTIVE")) throw invalid(v);
        if (v.productEntitlements().equals(ents)) return v;
        if (!v.requestedEntitlements().containsAll(ents)) throw gate.reject(p, "TENANCY_AMEND", "tl_request", id.toString(), "tenant_lifecycle", "ENTITLEMENT_NOT_REQUESTED");
        event(p, id, "AMENDED", null, v.status().equals("SUSPENDED") ? continuityRef : null, null, ents);
        audit.record(p, "TENANCY_AMEND", "tl_request", id.toString(), "tenant_lifecycle", "AMENDED");
        return view(p, id);
    }

    /** Offboards through export and revocation: both references are required. Records are retained. Requires step-up. */
    @Transactional
    public TenancyView offboard(Principal p, UUID id, String exportRef, String revocationRef) {
        gate.require(p, "TENANCY_OFFBOARD", ADMINISTER);
        Check.match(exportRef, Check.REF, "exportRef"); Check.match(revocationRef, Check.REF, "revocationRef");
        TenancyView v = locked(p, id);
        platformRegisterOnly(p, "TENANCY_OFFBOARD", id);
        if (v.status().equals("OFFBOARDED")) return v;
        if (!v.status().equals("ACTIVE") && !v.status().equals("SUSPENDED")) throw invalid(v);
        event(p, id, "OFFBOARDED", exportRef, revocationRef, null, null);
        audit.record(p, "TENANCY_OFFBOARD", "tl_request", id.toString(), "tenant_lifecycle", "OFFBOARDED");
        return view(p, id);
    }

    @Transactional(readOnly = true)
    public TenancyView detail(Principal p, UUID id) { gate.require(p, "TENANCY_READ", READ); return view(p, id); }

    /** Tenancies in the register, newest first, optionally filtered by status and by a search over organisation and registration references. */
    @Transactional(readOnly = true)
    public List<TenancyView> tenancies(Principal p, String status, String search) { return Keyset.all((c, n) -> tenanciesPage(p, status, search, c, n)); }

    @Transactional(readOnly = true)
    public Keyset.Page<TenancyView> tenanciesPage(Principal p, String status, String search, String cursor, Integer limit) {
        gate.require(p, "TENANCY_LIST", READ);
        if (status != null && !status.isBlank()) Check.in(status, STATES, "status");
        String q = search == null ? "" : search.trim().toLowerCase(Locale.ROOT);
        if (q.length() > 200) throw new IllegalArgumentException("Invalid search");
        String st = status == null || status.isBlank() ? null : status;
        return Keyset.ofIds(db, "tl_request", "request_id", "created_at", " and (?::text is null or coalesce((select e.state from tl_event e where e.tenant_id=tl_request.tenant_id and e.request_id=tl_request.request_id and e.state<>'AMENDED' order by e.seq desc limit 1),'REQUESTED')=?) and (?='' or strpos(lower(organisation_ref),?)>0 or strpos(lower(registration_ref),?)>0)", p.scope().tenantId(), new Object[] { st, st, q, q, q }, cursor, limit, i -> view(p, i));
    }

    /** Onboarding pipeline and tenant health. The mean time to activation is null (not zero) when no tenancy has been activated. */
    @Transactional(readOnly = true)
    public Report report(Principal p) {
        gate.require(p, "TENANCY_REPORT", READ);
        UUID t = p.scope().tenantId();
        Map<String, Long> n = new HashMap<>(); double[] hours = new double[2]; long[] continuity = new long[1]; Instant[] mark = new Instant[1];
        db.query("select coalesce(l.state,'REQUESTED'),s.secondary_ref,r.created_at,a.at,m.at from tl_request r left join (select distinct on (request_id) request_id,state from tl_event where tenant_id=? and state<>'AMENDED' order by request_id,seq desc) l on l.request_id=r.request_id"
            + " left join (select distinct on (request_id) request_id,secondary_ref from tl_event where tenant_id=? and state='SUSPENDED' order by request_id,seq desc) s on s.request_id=r.request_id"
            + " left join (select distinct on (request_id) request_id,occurred_at as at from tl_event where tenant_id=? and state='ACTIVE' order by request_id,seq) a on a.request_id=r.request_id"
            + " left join (select request_id,max(occurred_at) as at from tl_event where tenant_id=? group by request_id) m on m.request_id=r.request_id where r.tenant_id=?", (org.springframework.jdbc.core.RowCallbackHandler) rs -> {
                n.merge(rs.getString(1), 1L, Long::sum);
                if (rs.getString(1).equals("SUSPENDED") && rs.getString(2) != null) continuity[0]++;
                Instant created = rs.getTimestamp(3).toInstant();
                if (rs.getTimestamp(4) != null) { hours[0] += (rs.getTimestamp(4).toInstant().toEpochMilli() - created.toEpochMilli()) / 3600000.0; hours[1]++; }
                Instant at = rs.getTimestamp(5) == null || rs.getTimestamp(5).toInstant().isBefore(created) ? created : rs.getTimestamp(5).toInstant();
                if (mark[0] == null || at.isAfter(mark[0])) mark[0] = at;
            }, t, t, t, t, t);
        java.util.function.ToLongFunction<String> of = x -> n.getOrDefault(x, 0L);
        return new Report(n.values().stream().mapToLong(Long::longValue).sum(), of.applyAsLong("REQUESTED"), of.applyAsLong("VERIFIED"), of.applyAsLong("ACTIVE"), of.applyAsLong("SUSPENDED"), continuity[0], of.applyAsLong("OFFBOARDED"), of.applyAsLong("REJECTED"),
            hours[1] == 0 ? null : Math.round(hours[0] / hours[1] * 100) / 100.0, of.applyAsLong("REQUESTED") + of.applyAsLong("VERIFIED"), mark[0]);
    }
}

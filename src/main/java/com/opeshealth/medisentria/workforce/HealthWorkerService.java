package com.opeshealth.medisentria.workforce;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CORE-04 health worker registry (PractitionerLink). Workflow: invite, verify professional registration and facility appointment, grant scoped permissions, revoke on departure.
 * State (INVITED, VERIFIED, ACTIVE, REVOKED) and licence status (UNVERIFIED, VALID, EXPIRED, REVOKED) are derived from append-only events. Invariants: an invitation is not
 * verification; verification is by a registry steward other than the inviter, with step-up; permissions are granted only to a verified worker with a valid licence, never by
 * the worker to themselves; an expired or revoked licence blocks restricted signatures but not essential emergency escalation.
 * Gaps: practitioner, licence, appointment and facility references are opaque (no national professional register or facility registry lookup yet); grants are tenant-scoped.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class HealthWorkerService {
    static final String PURPOSE_NAME = "workforce_registry";
    static final Set<String> PURPOSE = Set.of(PURPOSE_NAME);
    public static final Gate.Requirement ADMIN = Gate.Requirement.of(Set.of("facility_admin"), PURPOSE, false);
    public static final Gate.Requirement VERIFY = Gate.Requirement.of(Set.of("registry_steward"), PURPOSE, true);
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("facility_admin", "registry_steward"), PURPOSE, false);
    static final Set<String> STATUSES = Set.of("INVITED", "VERIFIED", "ACTIVE", "REVOKED");

    public record EventView(String kind, String ref, String actor, Instant at) {}
    public record WorkerView(UUID workerId, String practitionerRef, String facilityRef, String cadreCode, String status, String licenceRef, LocalDate licenceExpiry, String licenceStatus,
        String appointmentRef, String verifiedBy, String scopeRef, LocalDate assignmentStart, LocalDate assignmentEnd, String revokeReason, String invitedBy, Instant createdAt, List<EventView> timeline) {}
    public record Authority(UUID workerId, String actionClass, boolean allowed, String reasonCode, String status, String licenceStatus) {}
    public record Report(long workers, long invited, long verified, long active, long revoked, long licenceExpired, long licenceRevoked, long licenceExpiringSoon,
        long activeWithInvalidLicence, long assignmentsExpiringSoon, long assignmentsLapsed, int expiringDays, Instant sourceWatermark) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    public HealthWorkerService(JdbcTemplate db, Gate gate, AuditService audit) { this.db = db; this.gate = gate; this.audit = audit; }

    private record Row(String kind, String licenceRef, LocalDate expiry, String appointmentRef, String scopeRef, LocalDate start, LocalDate end, String reason, String actor, Instant at) {}

    private static LocalDate date(java.sql.Date d) { return d == null ? null : d.toLocalDate(); }

    private WorkerView view(Principal p, UUID id) {
        UUID t = p.scope().tenantId();
        var w = db.query("select practitioner_ref,facility_ref,cadre_code,invited_by,created_at from hw_worker where tenant_id=? and worker_id=?",
            (rs, n) -> new Object[] { rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getTimestamp(5).toInstant() }, t, id);
        if (w.isEmpty()) throw new FoundationExceptions.Missing();
        Object[] o = w.getFirst();
        var rows = db.query("select kind,licence_ref,licence_expiry,appointment_ref,scope_ref,assignment_start,assignment_end,reason_code,actor,occurred_at from hw_event where tenant_id=? and worker_id=? order by seq",
            (rs, n) -> new Row(rs.getString(1), rs.getString(2), date(rs.getDate(3)), rs.getString(4), rs.getString(5), date(rs.getDate(6)), date(rs.getDate(7)), rs.getString(8), rs.getString(9), rs.getTimestamp(10).toInstant()), t, id);
        Row ver = null, grant = null; String revoked = null; boolean licenceRevoked = false;
        List<EventView> timeline = new ArrayList<>();
        timeline.add(new EventView("INVITED", (String) o[1], (String) o[3], (Instant) o[4]));
        for (Row r : rows) {
            switch (r.kind()) {
                case "VERIFIED" -> { ver = r; licenceRevoked = false; timeline.add(new EventView(r.kind(), r.licenceRef(), r.actor(), r.at())); }
                case "SCOPE_GRANTED" -> { grant = r; timeline.add(new EventView(r.kind(), r.scopeRef(), r.actor(), r.at())); }
                case "LICENCE_REVOKED" -> { licenceRevoked = true; timeline.add(new EventView(r.kind(), r.reason(), r.actor(), r.at())); }
                default -> { revoked = r.reason(); timeline.add(new EventView(r.kind(), r.reason(), r.actor(), r.at())); }
            }
        }
        String status = revoked != null ? "REVOKED" : grant != null ? "ACTIVE" : ver != null ? "VERIFIED" : "INVITED";
        String lic = HealthWorkerRules.licenceStatus(ver != null, licenceRevoked, ver == null ? null : ver.expiry(), LocalDate.now());
        return new WorkerView(id, (String) o[0], (String) o[1], (String) o[2], status, ver == null ? null : ver.licenceRef(), ver == null ? null : ver.expiry(), lic,
            ver == null ? null : ver.appointmentRef(), ver == null ? null : ver.actor(), grant == null ? null : grant.scopeRef(), grant == null ? null : grant.start(), grant == null ? null : grant.end(),
            revoked, (String) o[3], (Instant) o[4], List.copyOf(timeline));
    }

    private void insertEvent(UUID t, UUID id, String kind, String licenceRef, LocalDate expiry, String appointmentRef, String scopeRef, LocalDate start, LocalDate end, String reason, String actor) {
        db.update("insert into hw_event(tenant_id,worker_id,kind,licence_ref,licence_expiry,appointment_ref,scope_ref,assignment_start,assignment_end,reason_code,actor) values (?,?,?,?,?,?,?,?,?,?,?)",
            t, id, kind, licenceRef, expiry == null ? null : Date.valueOf(expiry), appointmentRef, scopeRef, start == null ? null : Date.valueOf(start), end == null ? null : Date.valueOf(end), reason, actor);
    }

    private RuntimeException reject(Principal p, String action, UUID id, String reason) { return gate.reject(p, action, "hw_worker", id.toString(), PURPOSE_NAME, reason); }

    /** Invites a worker: a practitioner reference at a facility. One link per practitioner and facility. Invitation is not verification. */
    @Transactional
    public WorkerView invite(Principal p, UUID workerId, String practitionerRef, String facilityRef, String cadreCode) {
        gate.require(p, "HEALTH_WORKER_INVITE", ADMIN);
        Check.required(workerId, "workerId"); Check.match(practitionerRef, Check.OPAQUE, "practitionerRef"); Check.match(facilityRef, Check.REF, "facilityRef"); Check.match(cadreCode, Check.CODE, "cadreCode");
        UUID t = p.scope().tenantId();
        var prior = db.query("select practitioner_ref,facility_ref,cadre_code from hw_worker where tenant_id=? and worker_id=?", (rs, n) -> List.of(rs.getString(1), rs.getString(2), rs.getString(3)), t, workerId);
        if (!prior.isEmpty()) { if (prior.getFirst().equals(List.of(practitionerRef, facilityRef, cadreCode))) return view(p, workerId); throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        if (!db.queryForList("select 1 from hw_worker where tenant_id=? and practitioner_ref=? and facility_ref=?", Integer.class, t, practitionerRef, facilityRef).isEmpty()) throw new FoundationExceptions.Conflict("WORKER_ALREADY_LINKED");
        db.update("insert into hw_worker(tenant_id,worker_id,practitioner_ref,facility_ref,cadre_code,invited_by) values (?,?,?,?,?,?)", t, workerId, practitionerRef, facilityRef, cadreCode, p.actor());
        audit.record(p, "HEALTH_WORKER_INVITE", "hw_worker", workerId.toString(), PURPOSE_NAME, "INVITED");
        return view(p, workerId);
    }

    /** A registry steward other than the inviter verifies professional registration (licence reference and expiry) and the facility appointment. Step-up required. */
    @Transactional
    public WorkerView verify(Principal p, UUID id, String licenceRef, LocalDate licenceExpiry, String appointmentRef) {
        gate.require(p, "HEALTH_WORKER_VERIFY", VERIFY);
        Check.match(licenceRef, Check.REF, "licenceRef"); Check.required(licenceExpiry, "licenceExpiry"); Check.match(appointmentRef, Check.REF, "appointmentRef");
        WorkerView v = view(p, id);
        if (v.status().equals("REVOKED")) throw new FoundationExceptions.Conflict("INVALID_STATE_REVOKED");
        if (licenceRef.equals(v.licenceRef()) && licenceExpiry.equals(v.licenceExpiry()) && appointmentRef.equals(v.appointmentRef()) && !v.licenceStatus().equals("REVOKED")) return v;
        if (p.actor().equals(v.invitedBy())) throw reject(p, "HEALTH_WORKER_VERIFY", id, "VERIFIER_IS_INVITER");
        if (p.actor().equals(v.practitionerRef())) throw reject(p, "HEALTH_WORKER_VERIFY", id, "SELF_VERIFICATION");
        if (licenceExpiry.isBefore(LocalDate.now())) throw reject(p, "HEALTH_WORKER_VERIFY", id, "LICENCE_EXPIRED");
        insertEvent(p.scope().tenantId(), id, "VERIFIED", licenceRef, licenceExpiry, appointmentRef, null, null, null, null, p.actor());
        audit.record(p, "HEALTH_WORKER_VERIFY", "hw_worker", id.toString(), PURPOSE_NAME, "VERIFIED");
        return view(p, id);
    }

    /** Grants scoped permissions for a bounded assignment period. Only for a verified worker with a valid licence, and never by the worker to themselves. */
    @Transactional
    public WorkerView grantScope(Principal p, UUID id, String scopeRef, LocalDate start, LocalDate end) {
        gate.require(p, "HEALTH_WORKER_GRANT", ADMIN);
        Check.match(scopeRef, Check.REF, "scopeRef"); Check.required(start, "assignmentStart"); Check.required(end, "assignmentEnd");
        if (end.isBefore(start)) throw new IllegalArgumentException("Invalid assignmentEnd");
        WorkerView v = view(p, id);
        if (v.status().equals("ACTIVE") && scopeRef.equals(v.scopeRef()) && start.equals(v.assignmentStart()) && end.equals(v.assignmentEnd())) return v;
        if (v.status().equals("REVOKED")) throw new FoundationExceptions.Conflict("INVALID_STATE_REVOKED");
        if (v.status().equals("INVITED")) throw reject(p, "HEALTH_WORKER_GRANT", id, "NOT_VERIFIED");
        if (p.actor().equals(v.practitionerRef())) throw reject(p, "HEALTH_WORKER_GRANT", id, "SELF_GRANT");
        if (!v.licenceStatus().equals("VALID")) throw reject(p, "HEALTH_WORKER_GRANT", id, "LICENCE_NOT_VALID");
        if (end.isBefore(LocalDate.now())) throw new IllegalArgumentException("Invalid assignmentEnd");
        if (v.licenceExpiry() != null && end.isAfter(v.licenceExpiry())) throw reject(p, "HEALTH_WORKER_GRANT", id, "ASSIGNMENT_BEYOND_LICENCE");
        insertEvent(p.scope().tenantId(), id, "SCOPE_GRANTED", null, null, null, scopeRef, start, end, null, p.actor());
        audit.record(p, "HEALTH_WORKER_GRANT", "hw_worker", id.toString(), PURPOSE_NAME, "SCOPE_GRANTED");
        return view(p, id);
    }

    /** A registry steward records that the professional licence was revoked. Step-up required. The assignment is kept; restricted signatures are blocked from now on. */
    @Transactional
    public WorkerView revokeLicence(Principal p, UUID id, String reasonCode) {
        gate.require(p, "HEALTH_WORKER_LICENCE_REVOKE", VERIFY);
        Check.match(reasonCode, Check.CODE, "reasonCode");
        WorkerView v = view(p, id);
        if (v.licenceStatus().equals("REVOKED")) return v;
        if (v.licenceStatus().equals("UNVERIFIED")) throw reject(p, "HEALTH_WORKER_LICENCE_REVOKE", id, "NOT_VERIFIED");
        insertEvent(p.scope().tenantId(), id, "LICENCE_REVOKED", null, null, null, null, null, null, reasonCode, p.actor());
        audit.record(p, "HEALTH_WORKER_LICENCE_REVOKE", "hw_worker", id.toString(), PURPOSE_NAME, "LICENCE_REVOKED");
        return view(p, id);
    }

    /** Revokes the assignment on departure. Final: a revoked link is never reactivated (invite again under a new id). */
    @Transactional
    public WorkerView revokeAssignment(Principal p, UUID id, String reasonCode) {
        gate.require(p, "HEALTH_WORKER_REVOKE", ADMIN);
        Check.match(reasonCode, Check.CODE, "reasonCode");
        WorkerView v = view(p, id);
        if (v.status().equals("REVOKED")) return v;
        insertEvent(p.scope().tenantId(), id, "REVOKED", null, null, null, null, null, null, reasonCode, p.actor());
        audit.record(p, "HEALTH_WORKER_REVOKE", "hw_worker", id.toString(), PURPOSE_NAME, "REVOKED");
        return view(p, id);
    }

    /** Whether the worker may currently perform an action class (RESTRICTED_SIGNATURE or EMERGENCY_ESCALATION). */
    @Transactional(readOnly = true)
    public Authority authority(Principal p, UUID id, String actionClass) {
        gate.require(p, "HEALTH_WORKER_READ", READ);
        Check.in(actionClass, Set.of("RESTRICTED_SIGNATURE", "EMERGENCY_ESCALATION"), "actionClass");
        WorkerView v = view(p, id);
        String r = HealthWorkerRules.authority(v.status(), v.licenceStatus(), actionClass);
        if (r.equals("ALLOWED") && v.status().equals("ACTIVE") && actionClass.equals("RESTRICTED_SIGNATURE") && v.assignmentEnd() != null && v.assignmentEnd().isBefore(LocalDate.now())) r = "NO_ACTIVE_ASSIGNMENT";
        return new Authority(id, actionClass, r.equals("ALLOWED"), r, v.status(), v.licenceStatus());
    }

    /** Reuse seam for modules that bind work to a registered worker (MS-21 community health workers): the derived record in the caller's tenant.
     *  The calling module applies its own gate; this method does not widen access to the registry pages. */
    public WorkerView registeredWorker(Principal p, UUID id) { return view(p, id); }

    @Transactional(readOnly = true)
    public WorkerView detail(Principal p, UUID id) { gate.require(p, "HEALTH_WORKER_READ", READ); return view(p, id); }

    /** Every matching worker, read page by page; the web reads workersPage. */
    @Transactional(readOnly = true)
    public List<WorkerView> workers(Principal p, String status, String search) { return Keyset.all((c, n) -> workersPage(p, status, search, c, n)); }

    /** The status and the search run in SQL over the whole register, so a rare match is found at once and never hidden behind a page cut. */
    @Transactional(readOnly = true)
    public Keyset.Page<WorkerView> workersPage(Principal p, String status, String search, String cursor, Integer limit) {
        gate.require(p, "HEALTH_WORKER_LIST", READ);
        if (status != null && !status.isBlank()) Check.in(status, STATUSES, "status");
        String q = search == null ? "" : search.trim().toLowerCase(Locale.ROOT);
        if (q.length() > 100) throw new IllegalArgumentException("Invalid search");
        String st = status == null || status.isBlank() ? null : status;
        return Keyset.ofIds(db, "hw_worker", "worker_id", "created_at", " and (?::text is null or case when exists(select 1 from hw_event e where e.tenant_id=hw_worker.tenant_id and e.worker_id=hw_worker.worker_id and e.kind='REVOKED') then 'REVOKED' when exists(select 1 from hw_event e where e.tenant_id=hw_worker.tenant_id and e.worker_id=hw_worker.worker_id and e.kind='SCOPE_GRANTED') then 'ACTIVE' when exists(select 1 from hw_event e where e.tenant_id=hw_worker.tenant_id and e.worker_id=hw_worker.worker_id and e.kind='VERIFIED') then 'VERIFIED' else 'INVITED' end=?) and (?='' or strpos(lower(practitioner_ref),?)>0 or strpos(lower(facility_ref),?)>0 or strpos(lower(cadre_code),?)>0)", p.scope().tenantId(), new Object[] { st, st, q, q, q, q }, cursor, limit, i -> view(p, i));
    }

    /** Credential exceptions and expiring assignments. The source watermark is the latest recorded event (null when nothing has been recorded: missing is never zero). */
    @Transactional(readOnly = true)
    public Report report(Principal p) {
        gate.require(p, "HEALTH_WORKER_REPORT", READ);
        UUID t = p.scope().tenantId();
        LocalDate today = LocalDate.now();
        int d = HealthWorkerRules.EXPIRING_DAYS;
        long[] n = new long[11];
        // One row per worker, read in a single pass, judged by the same rules as a single record.
        db.query("select v.licence_expiry,v.worker_id is not null,coalesce(x.licence_revoked>v.seq,false),g.assignment_end,g.worker_id is not null,coalesce(x.revoked,false) from hw_worker w"
            + " left join (select distinct on (worker_id) worker_id,licence_expiry,seq from hw_event where tenant_id=? and kind='VERIFIED' order by worker_id,seq desc) v on v.worker_id=w.worker_id"
            + " left join (select distinct on (worker_id) worker_id,assignment_end from hw_event where tenant_id=? and kind='SCOPE_GRANTED' order by worker_id,seq desc) g on g.worker_id=w.worker_id"
            + " left join (select worker_id,max(seq) filter (where kind='LICENCE_REVOKED') as licence_revoked,bool_or(kind='REVOKED') as revoked from hw_event where tenant_id=? and kind in ('LICENCE_REVOKED','REVOKED') group by worker_id) x on x.worker_id=w.worker_id"
            + " where w.tenant_id=?", (org.springframework.jdbc.core.RowCallbackHandler) rs -> {
                LocalDate expiry = date(rs.getDate(1)), end = date(rs.getDate(4)); boolean ver = rs.getBoolean(2);
                n[0]++;
                if (rs.getBoolean(6)) { n[4]++; return; }
                boolean active = rs.getBoolean(5);
                String lic = HealthWorkerRules.licenceStatus(ver, rs.getBoolean(3), expiry, today);
                n[active ? 3 : ver ? 2 : 1]++;
                if (lic.equals("EXPIRED")) n[5]++;
                if (lic.equals("REVOKED")) n[6]++;
                if (lic.equals("VALID") && HealthWorkerRules.expiringWithin(expiry, today, d)) n[7]++;
                if (active && !lic.equals("VALID")) n[8]++;
                if (active && HealthWorkerRules.expiringWithin(end, today, d)) n[9]++;
                if (active && end != null && end.isBefore(today)) n[10]++;
            }, t, t, t, t);
        var wm = db.query("select greatest((select max(occurred_at) from hw_event where tenant_id=?),(select max(created_at) from hw_worker where tenant_id=?))", (rs, i) -> rs.getTimestamp(1), t, t);
        Instant watermark = wm.isEmpty() || wm.getFirst() == null ? null : wm.getFirst().toInstant();
        return new Report(n[0], n[1], n[2], n[3], n[4], n[5], n[6], n[7], n[8], n[9], n[10], d, watermark);
    }
}

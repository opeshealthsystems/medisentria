package com.opeshealth.medisentria.community;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import com.opeshealth.medisentria.workforce.HealthWorkerService;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * MS-21 community health workers (CommunityTask). Workflow: assign catchment and household visit; capture minimum data offline; refer urgent case using
 * fallback; sync and supervisor review. Reuses the CORE-04 health worker registry (a task is assigned only to an ACTIVE registered worker, and only that
 * worker captures the visit) and the CORE-19 offline device registry (capture must come from an enrolled, unrevoked, unexpired device of the capturer).
 * Invariants: no unnecessary household member details (the household is an opaque link; outcomes are codes, no free text); local encrypted device;
 * never delay urgent referral (a referral is accepted in any state, including before capture or after review, through the app or a fallback channel,
 * and needs no supervisor action first). A supervisor other than the capturer reviews. Missing is never zero: report lag is null when nothing synced.
 * Catchments are published CORE-01 geography areas (geo:<code>, below region level) and captured visits must carry the enrolled device's Ed25519 signature.
 * Gaps: the household is an opaque reference (no national roster integration); the HealthCore chw-homecare iCCM triage is excluded by binding
 * decision (clinical content must be governed configuration); referral acknowledgement is recorded by a supervisor, not by the receiving facility.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class CommunityHealthService {
    static final String PURPOSE_NAME = "community_health";
    static final Set<String> PURPOSE = Set.of(PURPOSE_NAME);
    public static final Gate.Requirement SUPERVISE = Gate.Requirement.of(Set.of("chw_supervisor"), PURPOSE, false);
    public static final Gate.Requirement WORK = Gate.Requirement.of(Set.of("chw"), PURPOSE, false);
    public static final Gate.Requirement REFER = Gate.Requirement.of(Set.of("chw", "chw_supervisor"), PURPOSE, false);
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("chw", "chw_supervisor"), PURPOSE, false);
    public static final Gate.Requirement REPORT = READ;
    static final Set<String> STATUSES = Set.of("ASSIGNED", "VISITED", "REVIEWED", "RETURNED");
    static final Set<String> OUTCOMES = Set.of("VISIT_COMPLETED", "FOLLOW_UP_NEEDED", "NOT_AT_HOME", "VISIT_DECLINED");
    static final Set<String> CHANNELS = Set.of("APP", "SMS_FALLBACK", "PHONE_FALLBACK");
    static final Set<String> DECISIONS = Set.of("ACCEPTED", "RETURNED");
    static final Duration FUTURE_SKEW = Duration.ofMinutes(5);
    private static final String DEVICE_STATE = "coalesce((select e.state from offline_device_event e where e.tenant_id=d.tenant_id and e.device_ref=d.device_ref order by e.seq desc limit 1),'ENROLLED')";

    public record EventView(String kind, String ref, String actor, Instant at) {}
    public record Referral(String referralRef, String channel, String raisedBy, Instant raisedAt, boolean acknowledged, String acknowledgedBy, Instant acknowledgedAt) {}
    public record TaskView(UUID taskId, UUID workerId, String workerRef, String catchmentRef, String householdLink, LocalDate dueDate, String status, Instant visitTime,
        String outcomeCode, UUID deviceRef, Instant capturedAt, Instant syncedAt, Long syncLagSeconds, String capturedBy, String reviewedBy, String assignedBy, Instant createdAt,
        List<Referral> referrals, List<EventView> timeline) {}
    public record Report(long tasks, long assigned, long visitsCompleted, long reviewed, long returned, long overdue, long referrals, long referralsAcknowledged,
        long referralsUnacknowledged, long referralsByFallback, Long medianSyncLagSeconds, Long maxSyncLagSeconds, Instant sourceWatermark) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    private final HealthWorkerService workers;
    public CommunityHealthService(JdbcTemplate db, Gate gate, AuditService audit, HealthWorkerService workers) { this.db = db; this.gate = gate; this.audit = audit; this.workers = workers; }

    private record Row(String kind, Instant visit, Instant captured, UUID device, String outcome, String referral, String channel, String decision, String actor, Instant at) {}
    private static Instant ts(Timestamp t) { return t == null ? null : t.toInstant(); }

    private TaskView view(Principal p, UUID id) {
        UUID t = p.scope().tenantId();
        var tk = db.query("select worker_id,catchment_ref,household_link,due_date,assigned_by,created_at from chw_task where tenant_id=? and task_id=?",
            (rs, n) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getDate(4).toLocalDate(), rs.getString(5), rs.getTimestamp(6).toInstant() }, t, id);
        if (tk.isEmpty()) throw new FoundationExceptions.Missing();
        Object[] o = tk.getFirst();
        UUID workerId = (UUID) o[0];
        String workerRef = workers.registeredWorker(p, workerId).practitionerRef();
        var rows = db.query("select kind,visit_time,captured_at,device_ref,outcome_code,referral_ref,channel,decision,actor,occurred_at from chw_event where tenant_id=? and task_id=? order by seq",
            (rs, n) -> new Row(rs.getString(1), ts(rs.getTimestamp(2)), ts(rs.getTimestamp(3)), rs.getObject(4, UUID.class), rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8), rs.getString(9), rs.getTimestamp(10).toInstant()), t, id);
        Row cap = null, rev = null;
        Map<String, Referral> refs = new LinkedHashMap<>();
        List<EventView> timeline = new ArrayList<>();
        timeline.add(new EventView("ASSIGNED", (String) o[2], (String) o[4], (Instant) o[5]));
        for (Row r : rows) {
            switch (r.kind()) {
                case "VISIT_CAPTURED" -> { cap = r; rev = null; timeline.add(new EventView(r.kind(), r.outcome(), r.actor(), r.at())); }
                case "REFERRAL_RAISED" -> { refs.put(r.referral(), new Referral(r.referral(), r.channel(), r.actor(), r.at(), false, null, null)); timeline.add(new EventView(r.kind(), r.referral(), r.actor(), r.at())); }
                case "REFERRAL_ACKNOWLEDGED" -> { var x = refs.get(r.referral()); refs.put(r.referral(), new Referral(x.referralRef(), x.channel(), x.raisedBy(), x.raisedAt(), true, r.actor(), r.at())); timeline.add(new EventView(r.kind(), r.referral(), r.actor(), r.at())); }
                default -> { rev = r; timeline.add(new EventView(r.kind(), r.decision(), r.actor(), r.at())); }
            }
        }
        String status = rev != null ? (rev.decision().equals("ACCEPTED") ? "REVIEWED" : "RETURNED") : cap != null ? "VISITED" : "ASSIGNED";
        Long lag = cap == null ? null : Math.max(0, Duration.between(cap.captured(), cap.at()).toSeconds());
        return new TaskView(id, workerId, workerRef, (String) o[1], (String) o[2], (LocalDate) o[3], status, cap == null ? null : cap.visit(), cap == null ? null : cap.outcome(),
            cap == null ? null : cap.device(), cap == null ? null : cap.captured(), cap == null ? null : cap.at(), lag, cap == null ? null : cap.actor(), rev == null ? null : rev.actor(),
            (String) o[4], (Instant) o[5], List.copyOf(refs.values()), List.copyOf(timeline));
    }

    private void insertEvent(UUID t, UUID id, String kind, Instant visit, Instant captured, UUID device, String outcome, String referral, String channel, String decision, String actor) {
        db.update("insert into chw_event(tenant_id,task_id,kind,visit_time,captured_at,device_ref,outcome_code,referral_ref,channel,decision,actor) values (?,?,?,?,?,?,?,?,?,?,?)",
            t, id, kind, visit == null ? null : Timestamp.from(visit), captured == null ? null : Timestamp.from(captured), device, outcome, referral, channel, decision, actor);
    }

    /** Serialises state transitions on one task: held until the transaction ends, so two concurrent writes cannot both pass the state checks. */
    private void lock(Principal p, UUID id) { db.queryForObject("select pg_advisory_xact_lock(hashtextextended(?,0))::text", String.class, "chw_task:" + p.scope().tenantId() + ":" + id); }

    /** A worker may act on or read only a task assigned to them; supervisors see every task in the tenant. */
    private void requireOwner(Principal p, String action, TaskView v) {
        if (!gate.can(p, SUPERVISE) && !p.actor().equals(v.workerRef())) throw reject(p, action, v.taskId(), "NOT_ASSIGNED_WORKER");
    }

    /** Catchments are real areas: "geo:<code>" naming a unit of the published geography version in force today, below region level. */
    private UUID catchmentVersion(Principal p, UUID taskId, String catchmentRef) {
        if (!catchmentRef.startsWith(CATCHMENT_PREFIX)) throw reject(p, "CHW_TASK_ASSIGN", taskId, "CATCHMENT_NOT_GEOGRAPHY");
        String code = catchmentRef.substring(CATCHMENT_PREFIX.length());
        UUID t = p.scope().tenantId(); LocalDate today = LocalDate.now(java.time.ZoneOffset.UTC);
        var version = db.query("select v.version_id from geography_version v where v.tenant_id=? and v.effective_from<=?"
            + " and exists(select 1 from geography_event e where e.tenant_id=v.tenant_id and e.version_id=v.version_id and e.state='PUBLISHED') order by v.effective_from desc, v.imported_at desc limit 1",
            (rs, n) -> rs.getObject(1, UUID.class), t, today);
        var level = version.isEmpty() ? List.<String>of() : db.queryForList("select level from geography_unit where tenant_id=? and version_id=? and code=? and valid_from<=? and (valid_to is null or valid_to>?)",
            String.class, t, version.getFirst(), code, today, today);
        if (level.isEmpty()) throw reject(p, "CHW_TASK_ASSIGN", taskId, "CATCHMENT_NOT_PUBLISHED");
        if (Set.of("COUNTRY", "REGION").contains(level.getFirst())) throw reject(p, "CHW_TASK_ASSIGN", taskId, "CATCHMENT_TOO_COARSE");
        return version.getFirst();
    }
    static final String CATCHMENT_PREFIX = "geo:";

    /** The exact text the enrolled device signs (Ed25519) for one captured visit. */
    public static String visitSigningText(UUID taskId, Instant visitTime, Instant capturedAt, UUID deviceRef, String outcomeCode) {
        return String.join("|", "chw-visit-v1", taskId.toString(), String.valueOf(visitTime.toEpochMilli()), String.valueOf(capturedAt.toEpochMilli()), deviceRef.toString(), outcomeCode);
    }
    private static boolean signatureValid(String publicKeyB64, String text, String signatureB64) {
        try {
            var key = java.security.KeyFactory.getInstance("Ed25519").generatePublic(new java.security.spec.X509EncodedKeySpec(java.util.Base64.getDecoder().decode(publicKeyB64)));
            var s = java.security.Signature.getInstance("Ed25519"); s.initVerify(key); s.update(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return s.verify(java.util.Base64.getDecoder().decode(signatureB64));
        } catch (Exception e) { return false; }
    }

    private RuntimeException reject(Principal p, String action, UUID id, String reason) { return gate.reject(p, action, "chw_task", id.toString(), PURPOSE_NAME, reason); }

    /** A supervisor assigns a household visit in a catchment to an ACTIVE registered worker. Never to themselves. */
    @Transactional
    public TaskView assign(Principal p, UUID taskId, UUID workerId, String catchmentRef, String householdLink, LocalDate dueDate) {
        gate.require(p, "CHW_TASK_ASSIGN", SUPERVISE);
        Check.required(taskId, "taskId"); Check.required(workerId, "workerId"); Check.match(catchmentRef, Check.REF, "catchmentRef"); Check.match(householdLink, Check.REF, "householdLink"); Check.required(dueDate, "dueDate");
        UUID t = p.scope().tenantId();
        var prior = db.query("select worker_id,catchment_ref,household_link,due_date from chw_task where tenant_id=? and task_id=?",
            (rs, n) -> List.<Object>of(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getDate(4).toLocalDate()), t, taskId);
        if (!prior.isEmpty()) { if (prior.getFirst().equals(List.of(workerId, catchmentRef, householdLink, dueDate))) return view(p, taskId); throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        if (dueDate.isBefore(LocalDate.now())) throw new IllegalArgumentException("Invalid dueDate");
        var w = workers.registeredWorker(p, workerId);
        if (!w.status().equals("ACTIVE")) throw gate.reject(p, "CHW_TASK_ASSIGN", "hw_worker", workerId.toString(), PURPOSE_NAME, "WORKER_NOT_ACTIVE");
        if (p.actor().equals(w.practitionerRef())) throw gate.reject(p, "CHW_TASK_ASSIGN", "hw_worker", workerId.toString(), PURPOSE_NAME, "SELF_ASSIGNMENT");
        UUID version = catchmentVersion(p, taskId, catchmentRef);
        db.update("insert into chw_task(tenant_id,task_id,worker_id,catchment_ref,household_link,due_date,assigned_by,geography_version_id) values (?,?,?,?,?,?,?,?)", t, taskId, workerId, catchmentRef, householdLink, Date.valueOf(dueDate), p.actor(), version);
        audit.record(p, "CHW_TASK_ASSIGN", "chw_task", taskId.toString(), PURPOSE_NAME, "ASSIGNED");
        return view(p, taskId);
    }

    /** The assigned worker records the minimum visit data captured on their enrolled device. capturedAt is the device time; the server receipt time gives the sync lag. */
    @Transactional
    public TaskView captureVisit(Principal p, UUID id, Instant visitTime, Instant capturedAt, UUID deviceRef, String outcomeCode, String signature) {
        gate.require(p, "CHW_VISIT_CAPTURE", WORK);
        Check.required(visitTime, "visitTime"); Check.required(capturedAt, "capturedAt"); Check.required(deviceRef, "deviceRef"); Check.in(outcomeCode, OUTCOMES, "outcomeCode");
        Check.required(signature, "signature"); if (signature.length() > 200) throw new IllegalArgumentException("Invalid signature");
        // PostgreSQL keeps microseconds and rounds anything finer; store and compare exactly that, so an identical replay is never seen as different.
        // The device signs millisecond values, so truncating to microseconds does not change what the signature covers.
        visitTime = visitTime.truncatedTo(java.time.temporal.ChronoUnit.MICROS); capturedAt = capturedAt.truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        lock(p, id);
        TaskView v = view(p, id);
        if (v.capturedAt() != null && v.status().equals("VISITED") && deviceRef.equals(v.deviceRef()) && outcomeCode.equals(v.outcomeCode())
            && visitTime.equals(v.visitTime()) && capturedAt.equals(v.capturedAt())) return v;
        if (!p.actor().equals(v.workerRef())) throw reject(p, "CHW_VISIT_CAPTURE", id, "NOT_ASSIGNED_WORKER");
        if (v.status().equals("REVIEWED")) throw new FoundationExceptions.Conflict("INVALID_STATE_REVIEWED");
        if (v.status().equals("VISITED")) throw new FoundationExceptions.Conflict("VISIT_ALREADY_CAPTURED");
        Instant now = Instant.now();
        if (visitTime.isAfter(capturedAt) || capturedAt.isAfter(now.plus(FUTURE_SKEW))) throw new IllegalArgumentException("Invalid capturedAt");
        UUID t = p.scope().tenantId();
        var dev = db.query("select d.operator_subject,d.expires_at," + DEVICE_STATE + ",d.public_key from offline_device d where d.tenant_id=? and d.device_ref=?",
            (rs, n) -> new Object[] { rs.getString(1), rs.getTimestamp(2).toInstant(), rs.getString(3), rs.getString(4) }, t, deviceRef);
        if (dev.isEmpty() || !p.actor().equals(dev.getFirst()[0])) throw reject(p, "CHW_VISIT_CAPTURE", id, "DEVICE_NOT_ENROLLED");
        if (!"ENROLLED".equals(dev.getFirst()[2]) || ((Instant) dev.getFirst()[1]).isBefore(now)) throw reject(p, "CHW_VISIT_CAPTURE", id, "DEVICE_NOT_TRUSTED");
        // The capture is accepted only if the enrolled device signed exactly these values: a session token alone cannot forge an offline capture.
        if (!signatureValid((String) dev.getFirst()[3], visitSigningText(id, visitTime, capturedAt, deviceRef, outcomeCode), signature)) throw reject(p, "CHW_VISIT_CAPTURE", id, "BAD_SIGNATURE");
        db.update("insert into chw_event(tenant_id,task_id,kind,visit_time,captured_at,device_ref,outcome_code,actor,device_signature) values (?,?,'VISIT_CAPTURED',?,?,?,?,?,?)",
            t, id, Timestamp.from(visitTime), Timestamp.from(capturedAt), deviceRef, outcomeCode, p.actor(), signature);
        audit.record(p, "CHW_VISIT_CAPTURE", "chw_task", id.toString(), PURPOSE_NAME, "VISIT_CAPTURED");
        return view(p, id);
    }

    /** Raises an urgent referral. Never delayed: accepted in every task state and through a fallback channel; no capture, sync or review is required first. */
    @Transactional
    public TaskView refer(Principal p, UUID id, String referralRef, String channel) {
        gate.require(p, "CHW_REFERRAL_RAISE", REFER);
        Check.match(referralRef, Check.REF, "referralRef"); Check.in(channel, CHANNELS, "channel");
        lock(p, id);
        TaskView v = view(p, id);
        requireOwner(p, "CHW_REFERRAL_RAISE", v);
        var prior = v.referrals().stream().filter(r -> r.referralRef().equals(referralRef)).findFirst();
        if (prior.isPresent()) { if (prior.get().channel().equals(channel)) return v; throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        if (!db.queryForList("select 1 from chw_event where tenant_id=? and kind='REFERRAL_RAISED' and referral_ref=?", Integer.class, p.scope().tenantId(), referralRef).isEmpty())
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        insertEvent(p.scope().tenantId(), id, "REFERRAL_RAISED", null, null, null, null, referralRef, channel, null, p.actor());
        audit.record(p, "CHW_REFERRAL_RAISE", "chw_task", id.toString(), PURPOSE_NAME, "REFERRAL_RAISED");
        return view(p, id);
    }

    /** A supervisor records that the receiving service acknowledged the referral. Not by the person who raised it. */
    @Transactional
    public TaskView acknowledge(Principal p, UUID id, String referralRef) {
        gate.require(p, "CHW_REFERRAL_ACKNOWLEDGE", SUPERVISE);
        Check.match(referralRef, Check.REF, "referralRef");
        lock(p, id);
        TaskView v = view(p, id);
        var r = v.referrals().stream().filter(x -> x.referralRef().equals(referralRef)).findFirst().orElseThrow(FoundationExceptions.Missing::new);
        if (r.acknowledged()) return v;
        if (p.actor().equals(r.raisedBy())) throw reject(p, "CHW_REFERRAL_ACKNOWLEDGE", id, "SELF_ACKNOWLEDGEMENT");
        insertEvent(p.scope().tenantId(), id, "REFERRAL_ACKNOWLEDGED", null, null, null, null, referralRef, null, null, p.actor());
        audit.record(p, "CHW_REFERRAL_ACKNOWLEDGE", "chw_task", id.toString(), PURPOSE_NAME, "REFERRAL_ACKNOWLEDGED");
        return view(p, id);
    }

    /** A supervisor other than the capturer reviews a synced visit: ACCEPTED closes it, RETURNED allows a fresh capture. */
    @Transactional
    public TaskView review(Principal p, UUID id, String decision) {
        gate.require(p, "CHW_VISIT_REVIEW", SUPERVISE);
        Check.in(decision, DECISIONS, "decision");
        lock(p, id);
        TaskView v = view(p, id);
        if ((v.status().equals("REVIEWED") && decision.equals("ACCEPTED")) || (v.status().equals("RETURNED") && decision.equals("RETURNED"))) return v;
        if (!v.status().equals("VISITED")) throw new FoundationExceptions.Conflict("REVIEW_NOT_PENDING");
        if (p.actor().equals(v.capturedBy())) throw reject(p, "CHW_VISIT_REVIEW", id, "REVIEWER_IS_CAPTURER");
        insertEvent(p.scope().tenantId(), id, "REVIEWED", null, null, null, null, null, null, decision, p.actor());
        audit.record(p, "CHW_VISIT_REVIEW", "chw_task", id.toString(), PURPOSE_NAME, decision);
        return view(p, id);
    }

    @Transactional
    public TaskView detail(Principal p, UUID id) {
        gate.require(p, "CHW_TASK_READ", READ);
        TaskView v = view(p, id);
        requireOwner(p, "CHW_TASK_READ", v);
        return v;
    }

    /** Supervisors see every task in the tenant; a worker sees only their own tasks. */
    @Transactional
    public List<TaskView> tasks(Principal p, String status, String search) { return Keyset.all((c, n) -> tasksPage(p, status, search, c, n)); }

    @Transactional
    public Keyset.Page<TaskView> tasksPage(Principal p, String status, String search, String cursor, Integer limit) {
        gate.require(p, "CHW_TASK_LIST", READ);
        if (status != null && !status.isBlank()) Check.in(status, STATUSES, "status");
        String q = search == null ? "" : search.trim().toLowerCase(Locale.ROOT);
        if (q.length() > 100) throw new IllegalArgumentException("Invalid search");
        boolean sup = gate.can(p, SUPERVISE);
        // Ownership, status and search are applied in SQL before the page cut, so older matching tasks are never hidden behind newer non-matching ones.
        String sql = "select k.task_id, k.created_at from chw_task k join hw_worker w on w.tenant_id=k.tenant_id and w.worker_id=k.worker_id"
            + " left join lateral (select e.kind,e.decision from chw_event e where e.tenant_id=k.tenant_id and e.task_id=k.task_id and e.kind in ('VISIT_CAPTURED','REVIEWED') order by e.seq desc limit 1) s on true"
            + " where k.tenant_id=? and (? or w.practitioner_ref=?)"
            + " and (?='' or (case when s.kind is null then 'ASSIGNED' when s.kind='VISIT_CAPTURED' then 'VISITED' when s.decision='ACCEPTED' then 'REVIEWED' else 'RETURNED' end)=?)"
            + " and (?='' or strpos(lower(k.catchment_ref),?)>0 or strpos(lower(k.household_link),?)>0 or strpos(lower(w.practitioner_ref),?)>0)"
            + " and " + Keyset.seek("k.created_at", "k.task_id") + Keyset.order("k.created_at", "k.task_id") + "limit ?";
        String st = status == null ? "" : status.trim();
        var after = Keyset.after(cursor);
        int size = Keyset.size(limit);
        var rows = db.query(sql, Keyset.keyed((rs, i) -> rs.getObject("task_id", UUID.class), "created_at", "task_id"), Keyset.binds(after, size, p.scope().tenantId(), sup, p.actor(), st, st, q, q, q, q));
        var pg = Keyset.page(rows, size);
        return new Keyset.Page<>(pg.items().stream().map(i -> view(p, i)).toList(), pg.nextCursor());
    }

    /** Visits completed, referral acknowledgement and sync lag. Lag figures are null when no visit has synced (missing is never zero). */
    @Transactional
    public Report report(Principal p) {
        gate.require(p, "CHW_REPORT", READ);
        UUID t = p.scope().tenantId();
        var all = db.queryForList("select task_id from chw_task where tenant_id=?", UUID.class, t).stream().map(i -> view(p, i)).toList();
        LocalDate today = LocalDate.now();
        long assigned = all.stream().filter(v -> v.status().equals("ASSIGNED")).count();
        long visited = all.stream().filter(v -> v.capturedAt() != null).count();
        long reviewed = all.stream().filter(v -> v.status().equals("REVIEWED")).count(), returned = all.stream().filter(v -> v.status().equals("RETURNED")).count();
        long overdue = all.stream().filter(v -> v.status().equals("ASSIGNED") && v.dueDate().isBefore(today)).count();
        var refs = all.stream().flatMap(v -> v.referrals().stream()).toList();
        long ack = refs.stream().filter(Referral::acknowledged).count(), fallback = refs.stream().filter(r -> !r.channel().equals("APP")).count();
        var lags = all.stream().map(TaskView::syncLagSeconds).filter(Objects::nonNull).sorted().toList();
        Long median = lags.isEmpty() ? null : lags.get((lags.size() - 1) / 2), max = lags.isEmpty() ? null : lags.getLast();
        var wm = db.query("select greatest((select max(occurred_at) from chw_event where tenant_id=?),(select max(created_at) from chw_task where tenant_id=?))", (rs, n) -> rs.getTimestamp(1), t, t);
        Instant watermark = wm.isEmpty() || wm.getFirst() == null ? null : wm.getFirst().toInstant();
        return new Report(all.size(), assigned, visited, reviewed, returned, overdue, refs.size(), ack, refs.size() - ack, fallback, median, max, watermark);
    }
}

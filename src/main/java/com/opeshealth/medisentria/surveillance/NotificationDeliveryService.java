package com.opeshealth.medisentria.surveillance;

import com.opeshealth.medisentria.DatabaseScope;
import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * MS-04 delivery of disease notifications to the health authority. A notification is queued in the officer's own transaction. Each attempt is: one short transaction that records it as
 * started, the network call with no transaction open, and one short transaction that records the answer. An attempt without a clear answer is repeated with the same idempotency key, so the
 * authority never counts it twice. Only the authority's own receipt acknowledges a notification. Corrections go through the same steps in a queue of their own, each only after the receipt
 * of the notification it corrects.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class NotificationDeliveryService {
    static final String PURPOSE = "disease_surveillance";
    /** The background sender's own right, granted (and revocable) like any other in the access register; it can do nothing else. */
    public static final Gate.Requirement DISPATCH = Gate.Requirement.of(Set.of("notification_dispatcher"), Set.of(PURPOSE), false);
    private static final Duration REQUEST_BUDGET = Duration.ofSeconds(20);

    /**
     * state: QUEUED, SENDING, RETRY (will be tried again at nextAttemptAt), HELD (received, under review at the authority), DELIVERED, REFUSED (by the authority), FAILED (no answer after the last
     * attempt) or CANCELLED. attempts counts those since it was last queued that did not end in HELD.
     */
    public record Delivery(String state, int attempts, int maxAttempts, Instant queuedAt, Instant nextAttemptAt, Instant lastEventAt, String receiptRef, String reason, String authorityReason, Integer httpStatus) {}
    public record RunResult(int attempted, int delivered, int held, int refused, int unanswered, long stillWaiting) {}
    /** The two queues. {t} and {id} in a statement stand for the queue's table and its key. */
    enum Queue {
        NOTIFICATION("notification", "NOTIFICATION_DELIVERY"), CORRECTION("notification_correction", "NOTIFICATION_CORRECTION_DELIVERY");
        final String type, action, table, key;
        Queue(String type, String action) { this.type = type; this.action = action; this.table = type + "_transmission"; this.key = type.equals("notification") ? "notification_id" : "correction_id"; }
        String sql(String s) { return s.replace("{t}", table).replace("{id}", key); }
    }
    private record Item(Queue queue, UUID id, UUID notification) {}
    private record Claim(Item item, UUID attemptId, String key, String payload) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    private final NotificationSender sender;
    private final NotificationDeliverySettings settings;
    private final TransactionTemplate tx;
    /** Looked up when needed: corrections are queued through this service. */
    private final org.springframework.beans.factory.ObjectProvider<NotificationCorrectionService> corrections;
    public NotificationDeliveryService(JdbcTemplate db, Gate gate, AuditService audit, NotificationSender sender, NotificationDeliverySettings settings, PlatformTransactionManager transactions,
            org.springframework.beans.factory.ObjectProvider<NotificationCorrectionService> corrections) {
        this.corrections = corrections; this.db = db; this.gate = gate; this.audit = audit; this.sender = sender; this.settings = settings; this.tx = new TransactionTemplate(transactions);
    }

    // ---------- shared with SurveillanceService, inside its transaction ----------
    boolean configured(UUID tenant) { return sender.configured(tenant); }
    /** Serialises everything that decides on one notification: a person and the background sender never both act on an old state. */
    void lock(UUID tenant, UUID id) { db.queryForList("select pg_advisory_xact_lock(hashtextextended(?, 0))", Object.class, "notification|" + tenant + "|" + id); }

    /** Joins the queue entry (q), its latest event (d) and the attempts used (a) to a query over notification n, or over notification_correction c. */
    private static String join(Queue k, String of) {
        return k.sql(" left join {t} q on q.tenant_id=" + of + ".tenant_id and q.{id}=" + of + ".{id}"
            + " left join lateral (select e.* from {t}_event e where e.tenant_id=q.tenant_id and e.{id}=q.{id} order by e.seq desc limit 1) d on true"
            + " left join lateral (select (count(*) filter (where e.state='STARTED')-count(*) filter (where e.state='HELD'))::int as used from {t}_event e where e.tenant_id=q.tenant_id and e.{id}=q.{id}"
            + " and e.seq>coalesce((select max(r.seq) from {t}_event r where r.tenant_id=q.tenant_id and r.{id}=q.{id} and r.state='REQUEUED'),0)) a on true ");
    }
    static final String JOIN = join(Queue.NOTIFICATION, "n"), CORRECTION_JOIN = join(Queue.CORRECTION, "c");
    static final String COLUMNS = "q.queued_at as q_queued_at,d.state as d_state,d.next_at as d_next_at,d.occurred_at as d_at,d.receipt_ref as d_receipt,d.reason as d_reason,d.authority_reason as d_authority_reason,d.http_status as d_http,a.used as a_used,n.tenant_id as n_tenant";

    Delivery map(java.sql.ResultSet rs) throws java.sql.SQLException {
        Timestamp queued = rs.getTimestamp("q_queued_at");
        if (queued == null) return null;
        String raw = rs.getString("d_state"), state = raw == null || raw.equals("REQUEUED") ? "QUEUED" : raw, reason = rs.getString("d_reason");
        Timestamp next = rs.getTimestamp("d_next_at"), at = rs.getTimestamp("d_at");
        if (state.equals("STARTED")) { boolean live = next.toInstant().isAfter(Instant.now()); state = live ? "SENDING" : "RETRY"; if (!live) reason = "NO_ANSWER"; }
        return new Delivery(state, rs.getInt("a_used"), settings.maxAttempts(), queued.toInstant(), Set.of("RETRY", "HELD").contains(state) ? next.toInstant() : null, at == null ? null : at.toInstant(),
            rs.getString("d_receipt"), reason, rs.getString("d_authority_reason"), (Integer) rs.getObject("d_http"));
    }

    /** The classification that holds for signal s now: the latest correction of the episode it belongs to, otherwise its own. */
    static final String EFFECTIVE_CLASS = "coalesce((select k.classification from episode_correction k where k.tenant_id=s.tenant_id and k.episode_id=(select case when l.action='LINKED' then l.episode_id end from episode_signal_link l"
        + " where l.tenant_id=s.tenant_id and l.signal_id=s.signal_id order by l.seq desc limit 1) order by k.seq desc limit 1),"
        + "(select e.classification from case_signal_event e where e.tenant_id=s.tenant_id and e.signal_id=s.signal_id and e.state='CLASSIFIED' order by e.seq desc limit 1))";

    /** Puts the message in the queue, exactly as it will be sent every time. The caller holds the lock and has checked the notification's state. */
    @Transactional(propagation = Propagation.MANDATORY)
    void queue(Principal p, UUID id) {
        UUID t = p.scope().tenantId();
        var row = db.queryForMap("select s.code_system,s.code_version,s.condition_code,s.event_time,n.deadline,n.legal_basis,"
            + EFFECTIVE_CLASS + " as classification,"
            + "(select f.official_code from facility_submission f where f.tenant_id=s.tenant_id and f.facility_ref=s.facility_id order by f.revision desc limit 1) as facility_code"
            + " from notification n join case_signal s on s.tenant_id=n.tenant_id and s.signal_id=n.signal_id where n.tenant_id=? and n.notification_id=?", t, id);
        if (row.get("facility_code") == null) throw gate.reject(p, "NOTIFICATION_SEND", "notification", id.toString(), PURPOSE, "FACILITY_CODE_MISSING");
        // Derived, not random: even a queue rebuilt from a restored backup sends the same key.
        UUID key = UUID.nameUUIDFromBytes(("medisentria-notification|" + t + "|" + id).getBytes(StandardCharsets.UTF_8));
        Map<String, String> m = new LinkedHashMap<>();
        m.put("contractVersion", NotificationContract.VERSION); m.put("idempotencyKey", key.toString()); m.put("notificationReference", id.toString());
        m.put("codeSystem", (String) row.get("code_system")); m.put("codeVersion", (String) row.get("code_version")); m.put("conditionCode", (String) row.get("condition_code"));
        m.put("facilityOfficialCode", (String) row.get("facility_code")); m.put("eventTime", ((Timestamp) row.get("event_time")).toInstant().toString());
        m.put("classification", (String) row.get("classification")); m.put("deadline", ((Timestamp) row.get("deadline")).toInstant().toString()); m.put("legalBasis", (String) row.get("legal_basis"));
        String payload = NotificationContract.write(m);
        db.update("insert into notification_transmission(tenant_id,notification_id,idempotency_key,contract_version,payload,payload_hash,queued_by) values (?,?,?,?,?,?,?)",
            t, id, key, NotificationContract.VERSION, payload, NotificationContract.sha256(payload), p.actor());
        audit.record(p, "NOTIFICATION_SEND", "notification", id.toString(), PURPOSE, "QUEUED");
    }
    /** After a refusal or the last failed attempt, a person puts the same message back in the queue. */
    @Transactional(propagation = Propagation.MANDATORY)
    void requeue(Principal p, UUID id) { requeue(p, Queue.NOTIFICATION, id); }
    void requeue(Principal p, Queue k, UUID id) {
        event(p, k, id, null, "REQUEUED", null, null, null, null, null);
        audit.record(p, k.type.toUpperCase(Locale.ROOT) + "_SEND", k.type, id.toString(), PURPOSE, "REQUEUED");
    }
    @Transactional(propagation = Propagation.MANDATORY)
    void cancel(Principal p, UUID id, String reason) { cancel(p, Queue.NOTIFICATION, id, reason); }
    void cancel(Principal p, Queue k, UUID id, String reason) {
        event(p, k, id, null, "CANCELLED", null, reason, null, null, null);
        audit.record(p, k.action, k.type, id.toString(), PURPOSE, "CANCELLED_" + reason);
    }

    // ---------- corrections, inside the transaction of whoever changed the case or recorded the receipt, with the notification locked ----------
    /** The authority's receipt for a notification this system sent; null when it was delivered by hand or is not confirmed. */
    String originalReceipt(UUID t, UUID notification) {
        return db.queryForObject("select coalesce((select e.receipt_ref from notification_transmission_event e where e.tenant_id=? and e.notification_id=? and e.state='DELIVERED'),"
            + "(select e.receipt_ref from notification_event e where e.tenant_id=? and e.notification_id=? and e.state='ACKNOWLEDGED' and exists(select 1 from notification_event x where x.tenant_id=e.tenant_id and x.notification_id=e.notification_id and x.state='SENT' and x.route='DIRECT') limit 1))",
            String.class, t, notification, t, notification);
    }
    /** Whether the authority may have the message without having confirmed it: an attempt that did not clearly end in a refusal or before leaving. */
    boolean mayHaveArrived(UUID t, UUID notification) {
        return Boolean.TRUE.equals(db.queryForObject("select exists(select 1 from notification_transmission_event e where e.tenant_id=? and e.notification_id=? and e.state='STARTED' and not exists(select 1 from notification_transmission_event r"
            + " where r.tenant_id=e.tenant_id and r.attempt_id=e.attempt_id and (r.state='REFUSED' or (r.state in ('RETRY','FAILED') and r.reason in ('CREDENTIAL_MISSING','ADDRESS_NOT_ALLOWED')))))", Boolean.class, t, notification));
    }
    /** Null when it is not queued. */
    String queueState(UUID t, Queue k, UUID id) {
        if (db.queryForList(k.sql("select 1 from {t} where tenant_id=? and {id}=?"), Integer.class, t, id).isEmpty()) return null;
        Latest l = latest(t, k, id);
        return l == null || l.state().equals("REQUEUED") ? "QUEUED" : l.state().equals("STARTED") && !l.nextAt().isAfter(Instant.now()) ? "RETRY" : l.state();
    }
    /** Queued by this actor and nothing has left yet, and nobody else decided to send it. */
    boolean untouched(UUID t, UUID notification, String actor) {
        return Boolean.TRUE.equals(db.queryForObject("select exists(select 1 from notification_transmission q where q.tenant_id=? and q.notification_id=? and q.queued_by=?) and not exists(select 1 from notification_transmission_event e where e.tenant_id=? and e.notification_id=? and e.state in ('STARTED','REQUEUED'))",
            Boolean.class, t, notification, actor, t, notification));
    }
    /**
     * Queues a correction (contract version 1.1): the identity of the original as it was sent, its receipt, and the new facts. The reason a person typed stays here, because it could name someone.
     * Queueing twice has no effect.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    void queueCorrection(Principal p, UUID correction, String receipt) {
        UUID t = p.scope().tenantId();
        var row = db.queryForMap("select c.kind,c.classification,q.payload,(select count(*) from notification_correction o where o.tenant_id=c.tenant_id and o.notification_id=c.notification_id and (o.created_at,o.correction_id)<=(c.created_at,c.correction_id)) as number"
            + " from notification_correction c join notification_transmission q on q.tenant_id=c.tenant_id and q.notification_id=c.notification_id where c.tenant_id=? and c.correction_id=?", t, correction);
        UUID key = UUID.nameUUIDFromBytes(("medisentria-correction|" + t + "|" + correction).getBytes(StandardCharsets.UTF_8));
        Map<String, String> original = NotificationContract.read(((String) row.get("payload")).getBytes(StandardCharsets.UTF_8)), m = new LinkedHashMap<>();
        m.put("contractVersion", NotificationContract.CORRECTION_VERSION); m.put("messageType", "CORRECTION"); m.put("idempotencyKey", key.toString()); m.put("correctionReference", correction.toString());
        m.put("correctionNumber", String.valueOf(row.get("number"))); m.put("correctionKind", (String) row.get("kind")); m.put("originalIdempotencyKey", original.get("idempotencyKey")); m.put("originalReceiptRef", receipt);
        for (String f : List.of("notificationReference", "codeSystem", "codeVersion", "conditionCode", "facilityOfficialCode", "eventTime")) m.put(f, original.get(f));
        if (row.get("classification") != null) m.put("classification", (String) row.get("classification"));
        String payload = NotificationContract.write(m);
        if (db.update("insert into notification_correction_transmission(tenant_id,correction_id,idempotency_key,contract_version,original_receipt_ref,payload,payload_hash,queued_by) values (?,?,?,?,?,?,?,?) on conflict (tenant_id,correction_id) do nothing",
                t, correction, key, NotificationContract.CORRECTION_VERSION, receipt, payload, NotificationContract.sha256(payload), p.actor()) == 1)
            audit.record(p, "NOTIFICATION_CORRECTION_SEND", Queue.CORRECTION.type, correction.toString(), PURPOSE, "QUEUED");
    }

    // ---------- sending ----------
    /** A person sends what is waiting and due in their facilities, without waiting for the background sender. Bounded so that the request always answers in time. */
    public RunResult sendWaiting(Principal p) { return run(p, "NOTIFICATION_SEND_WAITING", SurveillanceService.INGEST, 10, REQUEST_BUDGET); }

    RunResult run(Principal p, String action, Gate.Requirement right, int limit, Duration budget) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) throw new IllegalStateException("Notifications are never sent inside a database transaction");
        Instant stop = Instant.now().plus(budget);
        UUID t = p.scope().tenantId();
        Set<UUID> facilities = tx.execute(s -> {
            Set<UUID> f = gate.requireScoped(p, action, right);
            if (!sender.configured(t)) throw gate.reject(p, action, "notification", "waiting", PURPOSE, "NOTIFICATION_SENDING_NOT_CONFIGURED");
            return f;
        });
        UUID[] fac = facilities == null ? null : facilities.toArray(UUID[]::new);
        int attempted = 0, delivered = 0, held = 0, refused = 0, unanswered = 0;
        for (Item id : due(p, fac, limit)) {
            if (Instant.now().isAfter(stop)) break;
            Claim c = tx.execute(s -> claim(p, id));
            if (c == null) continue;
            NotificationSender.Outcome o;
            try { o = sender.send(c.key(), c.payload()); } catch (RuntimeException ex) { o = NotificationSender.Outcome.retry(null, "AUTHORITY_UNREACHABLE"); }
            NotificationSender.Outcome result = o;
            tx.executeWithoutResult(s -> complete(p, c, result));
            attempted++;
            switch (o.kind()) { case DELIVERED -> delivered++; case HELD -> held++; case REFUSED -> refused++; case RETRY -> unanswered++; }
        }
        Long waiting = tx.execute(s -> { DatabaseScope.bind(db, p.scope()); return db.queryForObject("select (select count(*) " + WAITING + ")+(select count(*) " + CORRECTIONS_WAITING + ")", Long.class, t, fac, fac, t, fac, fac); });
        return new RunResult(attempted, delivered, held, refused, unanswered, waiting == null ? 0 : waiting);
    }

    private static final String WAITING = "from notification_transmission q join notification n on n.tenant_id=q.tenant_id and n.notification_id=q.notification_id join case_signal s on s.tenant_id=n.tenant_id and s.signal_id=n.signal_id"
        + " left join lateral (select e.state,e.next_at from notification_transmission_event e where e.tenant_id=q.tenant_id and e.notification_id=q.notification_id order by e.seq desc limit 1) d on true"
        + " where q.tenant_id=? and (?::uuid[] is null or s.facility_id=any(?::uuid[])) and (d.state is null or d.state in ('REQUEUED','STARTED','HELD','RETRY'))";
    /** A correction waits while an earlier one of the same notification is on its way or under review, so that the authority always gets them in order. */
    private static final String CORRECTIONS_WAITING = "from notification_correction_transmission q join notification_correction c on c.tenant_id=q.tenant_id and c.correction_id=q.correction_id join notification n on n.tenant_id=c.tenant_id and n.notification_id=c.notification_id"
        + " join case_signal s on s.tenant_id=n.tenant_id and s.signal_id=n.signal_id"
        + " left join lateral (select e.state,e.next_at from notification_correction_transmission_event e where e.tenant_id=q.tenant_id and e.correction_id=q.correction_id order by e.seq desc limit 1) d on true"
        + " where q.tenant_id=? and (?::uuid[] is null or s.facility_id=any(?::uuid[])) and (d.state is null or d.state in ('REQUEUED','STARTED','HELD','RETRY'))";
    private static final String EARLIER_OPEN = "exists(select 1 from notification_correction o cross join lateral (select e.state,e.next_at from notification_correction_transmission_event e where e.tenant_id=o.tenant_id and e.correction_id=o.correction_id order by e.seq desc limit 1) l"
        + " where o.tenant_id=c.tenant_id and o.notification_id=c.notification_id and (o.created_at,o.correction_id)<(c.created_at,c.correction_id) and (l.state='HELD' or (l.state='STARTED' and l.next_at>clock_timestamp())))";
    private List<Item> due(Principal p, UUID[] fac, int limit) {
        return tx.execute(s -> {
            DatabaseScope.bind(db, p.scope());
            UUID t = p.scope().tenantId();
            List<Item> out = new ArrayList<>(db.query("select q.notification_id " + WAITING + " and (d.next_at is null or d.next_at<=clock_timestamp()) order by n.deadline,q.notification_id limit ?",
                (rs, i) -> new Item(Queue.NOTIFICATION, rs.getObject(1, UUID.class), rs.getObject(1, UUID.class)), t, fac, fac, limit));
            if (out.size() < limit) out.addAll(db.query("select q.correction_id,c.notification_id " + CORRECTIONS_WAITING + " and (d.next_at is null or d.next_at<=clock_timestamp()) and not " + EARLIER_OPEN + " order by c.created_at,q.correction_id limit ?",
                (rs, i) -> new Item(Queue.CORRECTION, rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)), t, fac, fac, limit - out.size()));
            return out;
        });
    }
    /** For the background sender: whether there is anything to do, so that an idle organisation costs two queries and no audit entry. */
    boolean anythingDue(Principal p) { return !due(p, null, 1).isEmpty(); }

    private Claim claim(Principal p, Item it) {
        DatabaseScope.bind(db, p.scope());
        UUID t = p.scope().tenantId(), id = it.id();
        Queue k = it.queue();
        lock(t, it.notification());
        var latest = latest(t, k, id);
        if (latest != null && (!Set.of("REQUEUED", "STARTED", "HELD", "RETRY").contains(latest.state()) || (latest.nextAt() != null && latest.nextAt().isAfter(Instant.now())))) return null;
        if (k == Queue.CORRECTION) {
            if (Boolean.TRUE.equals(db.queryForObject("select " + EARLIER_OPEN + " from notification_correction c where c.tenant_id=? and c.correction_id=?", Boolean.class, t, id))) return null;
            if (corrections.getObject().overtaken(p, id)) return null;
        }
        String now = k == Queue.NOTIFICATION ? state(t, id) : corrections.getObject().state(t, id);
        if (Set.of("ACKNOWLEDGED", "WITHDRAWN", "REPLACED").contains(now)) { cancel(p, k, id, "ALREADY_" + now); return null; }
        if (used(t, k, id) >= settings.maxAttempts()) { // the last allowed attempt was started and never answered
            event(p, k, id, null, "FAILED", null, "NO_ANSWER", null, null, null);
            audit.record(p, k.action, k.type, id.toString(), PURPOSE, "FAILED_NO_ANSWER");
            return null;
        }
        UUID attempt = UUID.randomUUID();
        event(p, k, id, attempt, "STARTED", null, null, null, null, Instant.now().plus(settings.lease()));
        return db.queryForObject(k.sql("select idempotency_key,payload from {t} where tenant_id=? and {id}=?"), (rs, i) -> new Claim(it, attempt, rs.getString(1), rs.getString(2)), t, id);
    }

    /** Records the answer. The right to send was checked when the attempt started; what the authority answered is recorded even if it was withdrawn meanwhile. */
    private void complete(Principal p, Claim c, NotificationSender.Outcome o) {
        DatabaseScope.bind(db, p.scope());
        UUID t = p.scope().tenantId(), id = c.item().id();
        Queue k = c.item().queue();
        lock(t, c.item().notification());
        Latest latest = latest(t, k, id);
        boolean mine = c.attemptId().equals(latest.attemptId());
        // A late answer of an attempt that was given up on counts only if it is the receipt.
        if (!mine && (o.kind() != NotificationSender.Kind.DELIVERED || delivered(t, k, id))) return;
        String state = switch (o.kind()) { case DELIVERED -> "DELIVERED"; case HELD -> "HELD"; case REFUSED -> "REFUSED"; case RETRY -> used(t, k, id) >= settings.maxAttempts() ? "FAILED" : "RETRY"; };
        Instant next = switch (state) { case "HELD" -> Instant.now().plus(settings.heldCheck()); case "RETRY" -> Instant.now().plus(settings.backoff(used(t, k, id))); default -> null; };
        event(p, k, id, c.attemptId(), state, o.httpStatus(), o.reason(), o.authorityReason(), o.receiptRef(), next);
        if (k == Queue.NOTIFICATION) {
            String now = state(t, id);
            if (Set.of("DELIVERED", "HELD").contains(state) && now.equals("DRAFT"))
                db.update("insert into notification_event(tenant_id,notification_id,state,route,actor) values (?,?,'SENT','DIRECT',?)", t, id, p.actor());
            if (state.equals("DELIVERED") && Set.of("DRAFT", "SENT", "ESCALATED").contains(now))
                db.update("insert into notification_event(tenant_id,notification_id,state,receipt_ref,actor) values (?,?,'ACKNOWLEDGED',?,?)", t, id, o.receiptRef(), p.actor());
        } else corrections.getObject().answered(p, id, state, o.receiptRef());
        audit.record(p, k.action, k.type, id.toString(), PURPOSE, state + (o.reason() == null ? "" : "_" + o.reason()));
        // The receipt is what a correction that was waiting for it refers to.
        if (k == Queue.NOTIFICATION && state.equals("DELIVERED")) corrections.getObject().sendAutomatically(p, id);
    }

    private record Latest(String state, UUID attemptId, Instant nextAt) {}
    private Latest latest(UUID t, Queue k, UUID id) {
        return db.query(k.sql("select state,attempt_id,next_at from {t}_event where tenant_id=? and {id}=? order by seq desc limit 1"),
            (rs, i) -> new Latest(rs.getString(1), rs.getObject(2, UUID.class), rs.getTimestamp(3) == null ? null : rs.getTimestamp(3).toInstant()), t, id).stream().findFirst().orElse(null);
    }
    private boolean delivered(UUID t, Queue k, UUID id) { return db.queryForObject(k.sql("select exists(select 1 from {t}_event where tenant_id=? and {id}=? and state='DELIVERED')"), Boolean.class, t, id); }
    private String state(UUID t, UUID id) { return db.queryForObject("select state from notification_event where tenant_id=? and notification_id=? order by seq desc limit 1", String.class, t, id); }
    private int used(UUID t, Queue k, UUID id) {
        return db.queryForObject(k.sql("select count(*) filter (where e.state='STARTED')-count(*) filter (where e.state='HELD') from {t}_event e where e.tenant_id=? and e.{id}=?"
            + " and e.seq>coalesce((select max(r.seq) from {t}_event r where r.tenant_id=e.tenant_id and r.{id}=e.{id} and r.state='REQUEUED'),0)"), Integer.class, t, id);
    }
    private void event(Principal p, Queue k, UUID id, UUID attempt, String state, Integer http, String reason, String authorityReason, String receipt, Instant next) {
        db.update(k.sql("insert into {t}_event(tenant_id,{id},attempt_id,state,http_status,reason,authority_reason,receipt_ref,next_at,actor) values (?,?,?,?,?,?,?,?,?,?)"),
            p.scope().tenantId(), id, attempt, state, http, reason, authorityReason, receipt, next == null ? null : Timestamp.from(next), p.actor());
    }
}

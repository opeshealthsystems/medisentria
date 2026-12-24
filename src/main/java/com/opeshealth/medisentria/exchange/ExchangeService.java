package com.opeshealth.medisentria.exchange;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CORE-16 integration exchanges. Invariants: a replayed inbound event has no second effect; an event id reused with different content is refused; content must
 * match its hash and the contract must be supported; versions apply in order, and a missing version quarantines later ones until a redrive after it arrives;
 * outbound messages are queued in the caller's transaction, retried with idempotent attempts, and dead-lettered after the limit; an acknowledgement is a
 * transport receipt, never a clinical approval or settlement. Gap (recorded in traceability): field mapping governance and real partner contracts are not built.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class ExchangeService {
    static final Set<String> PURPOSE = Set.of("data_exchange");
    public static final Set<String> CONTRACTS = Set.of("v1");
    public static final int MAX_ATTEMPTS = 5;
    public static final Gate.Requirement RECEIVE = Gate.Requirement.of(Set.of("exchange_client"), PURPOSE, false);
    public static final Gate.Requirement OPERATE = Gate.Requirement.of(Set.of("integration_admin"), PURPOSE, false);
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("integration_admin", "facility_integration_officer"), PURPOSE, false);

    public record Receipt(String eventId, String outcome, String reason, boolean duplicate, boolean acknowledgement) {}
    public record InboxView(long seq, String sourceNamespace, String eventId, String sourceRef, int sourceVersion, String outcome, String reason, Instant receivedAt) {}
    public record OutboxView(UUID eventId, String destination, String purpose, String contractVersion, String state, int attempts, Instant createdAt) {}
    public record Report(long outboxPending, long outboxDeadLettered, long oldestPendingSeconds, long quarantined, Map<String, Long> rejectedByReason, Map<String, Long> appliedBySource, Map<String, Integer> highestVersionBySource) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    private final List<ExchangeTransport> transports;
    public ExchangeService(JdbcTemplate db, Gate gate, AuditService audit, List<ExchangeTransport> transports) { this.db = db; this.gate = gate; this.audit = audit; this.transports = transports; }

    static String sha256(String s) { try { StringBuilder b = new StringBuilder(); for (byte x : MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8))) b.append(String.format("%02x", x)); return b.toString(); } catch (Exception e) { throw new IllegalStateException(e); } }
    private void lock(String key) { db.queryForObject("select pg_advisory_xact_lock(hashtextextended(?,0))::text", String.class, key); }

    // ------------------------------------------------------------------ inbound
    private int applied(UUID t, String ns, String ref) { return db.queryForObject("select coalesce(max(version),0) from ix_applied where tenant_id=? and source_namespace=? and source_ref=?", Integer.class, t, ns, ref); }
    private void apply(Principal p, long inboxSeq, String ns, String ref, int version) {
        db.update("insert into ix_applied(tenant_id,source_namespace,source_ref,version,inbox_seq) values (?,?,?,?,?)", p.scope().tenantId(), ns, ref, version, inboxSeq);
    }

    /** Receives one inbound event. The receipt is a transport acknowledgement only. */
    @Transactional
    public Receipt receive(Principal p, String ns, String eventId, String sourceRef, int version, String contractVersion, String payload, String hash) {
        gate.require(p, "EXCHANGE_RECEIVE", RECEIVE);
        Check.match(ns, Check.CODE, "sourceNamespace"); Check.match(eventId, Check.REF, "eventId"); Check.match(sourceRef, Check.REF, "sourceRef"); Check.required(payload, "payload"); Check.match(hash, java.util.regex.Pattern.compile("[0-9a-f]{64}"), "hash");
        if (version < 1 || payload.length() > 4000 || contractVersion == null || contractVersion.length() > 20) throw new IllegalArgumentException("Invalid message");
        UUID t = p.scope().tenantId();
        lock("exchange-source:" + t + ":" + ns + ":" + sourceRef);
        var prior = db.query("select outcome,reason,payload_hash from ix_inbox where tenant_id=? and source_namespace=? and event_id=?", (rs, i) -> new String[] { rs.getString(1), rs.getString(2), rs.getString(3) }, t, ns, eventId);
        if (!prior.isEmpty()) {
            if (prior.getFirst()[2].equals(hash)) { String o = effective(t, ns, eventId, prior.getFirst()[0]); return new Receipt(eventId, o, prior.getFirst()[1], true, true); }
            throw gate.reject(p, "EXCHANGE_RECEIVE", "ix_inbox", eventId, "data_exchange", "EVENT_ID_REUSED_WITH_DIFFERENT_CONTENT");
        }
        String outcome; String reason = null;
        if (!CONTRACTS.contains(contractVersion)) { outcome = "REJECTED"; reason = "UNSUPPORTED_CONTRACT"; }
        else if (!sha256(payload).equals(hash)) { outcome = "REJECTED"; reason = "HASH_MISMATCH"; }
        else {
            int have = applied(t, ns, sourceRef);
            if (version <= have) { outcome = "REJECTED"; reason = "VERSION_ALREADY_APPLIED"; }
            else if (version == have + 1) outcome = "APPLIED";
            else { outcome = "QUARANTINED"; reason = "VERSION_GAP"; }
        }
        db.update("insert into ix_inbox(tenant_id,source_namespace,event_id,source_ref,source_version,contract_version,payload,payload_hash,outcome,reason) values (?,?,?,?,?,?,?,?,?,?)", t, ns, eventId, sourceRef, version, contractVersion, payload, hash, outcome, reason);
        long seq = db.queryForObject("select seq from ix_inbox where tenant_id=? and source_namespace=? and event_id=?", Long.class, t, ns, eventId);
        if (outcome.equals("APPLIED")) apply(p, seq, ns, sourceRef, version);
        audit.record(p, "EXCHANGE_RECEIVE", "ix_inbox", eventId, "data_exchange", outcome + (reason == null ? "" : ":" + reason));
        return new Receipt(eventId, outcome, reason, false, true);
    }
    private String effective(UUID t, String ns, String eventId, String stored) {
        if (!stored.equals("QUARANTINED")) return stored;
        return db.queryForList("select 1 from ix_inbox_event e join ix_inbox i on i.tenant_id=e.tenant_id and i.seq=e.inbox_seq where i.tenant_id=? and i.source_namespace=? and i.event_id=?", Integer.class, t, ns, eventId).isEmpty() ? "QUARANTINED" : "APPLIED";
    }

    /** Applies quarantined messages that are now in order, oldest version first. Safe to run repeatedly. */
    @Transactional
    public int redriveInbox(Principal p) {
        gate.require(p, "EXCHANGE_REDRIVE", OPERATE);
        UUID t = p.scope().tenantId(); int appliedNow = 0; boolean progress = true;
        while (progress) {
            progress = false;
            var rows = db.query("select i.seq,i.source_namespace,i.source_ref,i.source_version from ix_inbox i where i.tenant_id=? and i.outcome='QUARANTINED' and not exists(select 1 from ix_inbox_event e where e.tenant_id=i.tenant_id and e.inbox_seq=i.seq) order by i.source_version",
                (rs, n) -> new Object[] { rs.getLong(1), rs.getString(2), rs.getString(3), rs.getInt(4) }, t);
            for (Object[] r : rows) {
                lock("exchange-source:" + t + ":" + r[1] + ":" + r[2]);
                if (applied(t, (String) r[1], (String) r[2]) + 1 == (Integer) r[3]) {
                    apply(p, (Long) r[0], (String) r[1], (String) r[2], (Integer) r[3]);
                    db.update("insert into ix_inbox_event(tenant_id,inbox_seq,state,actor) values (?,?,'APPLIED',?)", t, r[0], p.actor());
                    appliedNow++; progress = true; break;
                }
            }
        }
        audit.record(p, "EXCHANGE_REDRIVE", "ix_inbox", "quarantine", "data_exchange", "applied=" + appliedNow);
        return appliedNow;
    }

    @Transactional(readOnly = true)
    public List<InboxView> inbox(Principal p) { return inboxPage(p, null, null).items(); }

    @Transactional(readOnly = true)
    public Keyset.Page<InboxView> inboxPage(Principal p, String cursor, Integer limit) {
        gate.require(p, "EXCHANGE_INBOX", READ);
        UUID t = p.scope().tenantId();
        Long afterSeq = Keyset.afterSeq(cursor);
        int size = Keyset.size(limit);
        return Keyset.seqPage(db.query("select i.seq,i.source_namespace,i.event_id,i.source_ref,i.source_version,i.outcome,i.reason,i.received_at,exists(select 1 from ix_inbox_event e where e.tenant_id=i.tenant_id and e.inbox_seq=i.seq) as redriven from ix_inbox i where i.tenant_id=? and (?::bigint is null or i.seq < ?::bigint) order by i.seq desc limit ?",
            (rs, n) -> new InboxView(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getInt(5), rs.getBoolean("redriven") ? "APPLIED" : rs.getString(6), rs.getBoolean("redriven") ? null : rs.getString(7), rs.getTimestamp(8).toInstant()), t, afterSeq, afterSeq, size + 1), size, InboxView::seq);
    }

    // ------------------------------------------------------------------ outbound
    private static final String O_STATE = "coalesce((select e.state from ix_outbox_event e where e.tenant_id=o.tenant_id and e.event_id=o.event_id order by e.seq desc limit 1),'PENDING')";

    /** Called inside the caller's own transaction, so the message exists if and only if the business change was committed. */
    @Transactional
    public OutboxView enqueue(Principal p, UUID eventId, String destination, String purpose, String contractVersion, String payload) {
        gate.require(p, "EXCHANGE_ENQUEUE", OPERATE);
        Check.required(eventId, "eventId"); Check.match(destination, Check.REF, "destination"); Check.match(purpose, Check.CODE, "purpose"); Check.required(payload, "payload");
        if (!CONTRACTS.contains(contractVersion) || payload.length() > 4000) throw new IllegalArgumentException("Invalid message");
        String hash = sha256(payload);
        var prior = db.query("select destination,payload_hash from ix_outbox where tenant_id=? and event_id=?", (rs, i) -> new String[] { rs.getString(1), rs.getString(2) }, p.scope().tenantId(), eventId);
        if (!prior.isEmpty()) { if (prior.getFirst()[0].equals(destination) && prior.getFirst()[1].equals(hash)) return outbox(p, eventId); throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        db.update("insert into ix_outbox(tenant_id,event_id,destination,purpose,contract_version,payload,payload_hash,created_by) values (?,?,?,?,?,?,?,?)", p.scope().tenantId(), eventId, destination, purpose, contractVersion, payload, hash, p.actor());
        audit.record(p, "EXCHANGE_ENQUEUE", "ix_outbox", eventId.toString(), "data_exchange", "QUEUED");
        return outbox(p, eventId);
    }

    /** One outbound message by id, so the record page does not depend on the message being in the first page of the list. */
    @Transactional(readOnly = true)
    public OutboxView outboxDetail(Principal p, UUID id) {
        gate.require(p, "EXCHANGE_OUTBOX", READ);
        return outbox(p, id);
    }

    private OutboxView outbox(Principal p, UUID id) {
        var r = db.query("select o.destination,o.purpose,o.contract_version,o.created_at," + O_STATE + " as st,(select count(*) from ix_outbox_attempt a where a.tenant_id=o.tenant_id and a.event_id=o.event_id and a.occurred_at > coalesce((select max(e.occurred_at) from ix_outbox_event e where e.tenant_id=o.tenant_id and e.event_id=o.event_id and e.state='REQUEUED'),'-infinity'::timestamptz)) as n from ix_outbox o where o.tenant_id=? and o.event_id=?",
            (rs, i) -> new OutboxView(id, rs.getString(1), rs.getString(2), rs.getString(3), rs.getString("st"), rs.getInt("n"), rs.getTimestamp(4).toInstant()), p.scope().tenantId(), id);
        if (r.isEmpty()) throw new FoundationExceptions.Missing();
        return r.getFirst();
    }

    @Transactional
    public OutboxView deliver(Principal p, UUID eventId, UUID attemptId) {
        gate.require(p, "EXCHANGE_DELIVER", OPERATE);
        Check.required(attemptId, "attemptId");
        UUID t = p.scope().tenantId();
        OutboxView o = outbox(p, eventId);
        var prior = db.queryForList("select event_id from ix_outbox_attempt where tenant_id=? and attempt_id=?", UUID.class, t, attemptId);
        if (!prior.isEmpty()) { if (prior.getFirst().equals(eventId)) return o; throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        if (Set.of("SENT", "ACKNOWLEDGED", "DEAD_LETTERED").contains(o.state())) return o;
        var row = db.queryForMap("select payload,payload_hash from ix_outbox where tenant_id=? and event_id=?", t, eventId);
        var transport = transports.stream().filter(x -> x.supports(o.destination())).findFirst().orElseThrow(() -> gate.reject(p, "EXCHANGE_DELIVER", "ix_outbox", eventId.toString(), "data_exchange", "UNKNOWN_DESTINATION"));
        int status = transport.send(o.destination(), o.purpose(), o.contractVersion(), (String) row.get("payload"), (String) row.get("payload_hash"));
        db.update("insert into ix_outbox_attempt(tenant_id,attempt_id,event_id,status) values (?,?,?,?)", t, attemptId, eventId, status);
        String state = status >= 200 && status < 300 ? "SENT" : (o.attempts() + 1 >= MAX_ATTEMPTS ? "DEAD_LETTERED" : "FAILED");
        db.update("insert into ix_outbox_event(tenant_id,event_id,state,detail,actor) values (?,?,?,?,?)", t, eventId, state, "status:" + status, p.actor());
        audit.record(p, "EXCHANGE_DELIVER", "ix_outbox", eventId.toString(), "data_exchange", state);
        return outbox(p, eventId);
    }

    /** A dead-lettered message is retried only by a person, who thereby restarts its attempt count. */
    @Transactional
    public OutboxView requeue(Principal p, UUID eventId) {
        gate.require(p, "EXCHANGE_REQUEUE", OPERATE);
        OutboxView o = outbox(p, eventId);
        if (o.state().equals("REQUEUED")) return o;
        if (!o.state().equals("DEAD_LETTERED")) throw gate.reject(p, "EXCHANGE_REQUEUE", "ix_outbox", eventId.toString(), "data_exchange", "NOT_DEAD_LETTERED");
        db.update("insert into ix_outbox_event(tenant_id,event_id,state,detail,actor) values (?,?,'REQUEUED',null,?)", p.scope().tenantId(), eventId, p.actor());
        audit.record(p, "EXCHANGE_REQUEUE", "ix_outbox", eventId.toString(), "data_exchange", "REQUEUED");
        return outbox(p, eventId);
    }

    /** The destination's receipt. Transport acknowledgement only: not a clinical approval or settlement. */
    @Transactional
    public OutboxView acknowledge(Principal p, UUID eventId, String receiptRef) {
        gate.require(p, "EXCHANGE_ACK", OPERATE);
        Check.match(receiptRef, Check.REF, "receiptRef");
        OutboxView o = outbox(p, eventId);
        if (o.state().equals("ACKNOWLEDGED")) return o;
        if (!o.state().equals("SENT")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + o.state());
        db.update("insert into ix_outbox_event(tenant_id,event_id,state,detail,actor) values (?,?,'ACKNOWLEDGED',?,?)", p.scope().tenantId(), eventId, receiptRef, p.actor());
        audit.record(p, "EXCHANGE_ACK", "ix_outbox", eventId.toString(), "data_exchange", "ACKNOWLEDGED");
        return outbox(p, eventId);
    }

    @Transactional(readOnly = true)
    public List<OutboxView> outbox(Principal p) { return outboxPage(p, null, null).items(); }

    @Transactional(readOnly = true)
    public Keyset.Page<OutboxView> outboxPage(Principal p, String cursor, Integer limit) {
        gate.require(p, "EXCHANGE_OUTBOX", READ);
        return Keyset.ofIds(db, "ix_outbox", "event_id", "", p.scope().tenantId(), new Object[0], cursor, limit, i -> outbox(p, i));
    }

    @Transactional(readOnly = true)
    public Report report(Principal p) {
        gate.require(p, "EXCHANGE_REPORT", READ);
        UUID t = p.scope().tenantId();
        long pending = 0, dead = 0; Instant oldest = null;
        for (var g : db.query("select coalesce(e.state,'PENDING'),count(*),min(o.created_at) from ix_outbox o left join (select distinct on (event_id) event_id,state from ix_outbox_event where tenant_id=? order by event_id,seq desc) e on e.event_id=o.event_id where o.tenant_id=? group by 1",
                (rs, n) -> new Object[] { rs.getString(1), rs.getLong(2), rs.getTimestamp(3).toInstant() }, t, t)) {
            if (Set.of("PENDING", "FAILED", "REQUEUED").contains((String) g[0])) { pending += (Long) g[1]; if (oldest == null || ((Instant) g[2]).isBefore(oldest)) oldest = (Instant) g[2]; }
            if (g[0].equals("DEAD_LETTERED")) dead = (Long) g[1];
        }
        long quarantined = db.queryForObject("select count(*) from ix_inbox i where i.tenant_id=? and i.outcome='QUARANTINED' and not exists(select 1 from ix_inbox_event e where e.tenant_id=i.tenant_id and e.inbox_seq=i.seq)", Long.class, t);
        Map<String, Long> rejected = new TreeMap<>(), applied = new TreeMap<>(); Map<String, Integer> highest = new TreeMap<>();
        for (var r : db.queryForList("select reason,count(*) as n from ix_inbox where tenant_id=? and outcome='REJECTED' group by reason", t)) rejected.put((String) r.get("reason"), ((Number) r.get("n")).longValue());
        for (var r : db.queryForList("select source_namespace as ns,count(*) as n,max(version) as hv from ix_applied where tenant_id=? group by source_namespace", t)) { applied.put((String) r.get("ns"), ((Number) r.get("n")).longValue()); highest.put((String) r.get("ns"), ((Number) r.get("hv")).intValue()); }
        return new Report(pending, dead, oldest == null ? 0 : Math.max(0, Duration.between(oldest, Instant.now()).toSeconds()), quarantined, rejected, applied, highest);
    }
}

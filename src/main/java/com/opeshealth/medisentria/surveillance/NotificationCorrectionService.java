package com.opeshealth.medisentria.surveillance;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Corrections owed to an authority: a case was withdrawn or reclassified after its notification went out. The correction is prepared in the same step as the change, so it cannot be
 * forgotten, and it is finished only with a receipt. A person delivers it and records how; where the recipient's approved setting says so, and this system delivered the notification itself,
 * the correction is queued by the system through the same connection. The first notification and its receipt are never altered.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class NotificationCorrectionService {
    private static final String PURPOSE = "disease_surveillance", TYPE = "notification_correction";
    /**
     * state: TO_SEND, SENT, ACKNOWLEDGED, or REPLACED (a later change overtook it before it was sent). originalReceiptRef: the receipt of the notification it corrects. sendingPossible: this
     * system can send it (it sent the original, and the authority confirmed that one). delivery: null until it is queued.
     */
    public record CorrectionView(UUID correctionId, UUID notificationId, UUID signalId, String conditionCode, String recipientRef, String kind, String classification, String reasonCode, String state,
                                 String route, String receiptRef, String createdBy, Instant createdAt,
                                 String originalReceiptRef, boolean sendingPossible, NotificationDeliveryService.Delivery delivery, String sentBy) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    private final NotificationDeliveryService delivery;
    private final NotificationAutomationService automation;
    private final org.springframework.transaction.support.TransactionTemplate savepoint;
    public NotificationCorrectionService(JdbcTemplate db, Gate gate, AuditService audit, NotificationDeliveryService delivery, NotificationAutomationService automation, org.springframework.transaction.PlatformTransactionManager transactions) {
        this.db = db; this.gate = gate; this.audit = audit; this.delivery = delivery; this.automation = automation;
        this.savepoint = new org.springframework.transaction.support.TransactionTemplate(transactions); this.savepoint.setPropagationBehavior(org.springframework.transaction.TransactionDefinition.PROPAGATION_NESTED);
    }

    private static final String STATE = "coalesce((select e.state from notification_correction_event e where e.tenant_id=c.tenant_id and e.correction_id=c.correction_id order by e.seq desc limit 1),'TO_SEND')";
    private static final String SELECT = "select c.correction_id,c.notification_id,n.signal_id,s.condition_code,n.recipient_ref,c.kind,c.classification,c.reason_code," + STATE + " as state,"
        + "(select e.route from notification_correction_event e where e.tenant_id=c.tenant_id and e.correction_id=c.correction_id and e.state='SENT') as route,"
        + "(select e.receipt_ref from notification_correction_event e where e.tenant_id=c.tenant_id and e.correction_id=c.correction_id and e.state='ACKNOWLEDGED') as receipt_ref,c.created_by,c.created_at,"
        + "coalesce((select e.receipt_ref from notification_transmission_event e where e.tenant_id=c.tenant_id and e.notification_id=c.notification_id and e.state='DELIVERED'),"
        + "(select e.receipt_ref from notification_event e where e.tenant_id=c.tenant_id and e.notification_id=c.notification_id and e.state='ACKNOWLEDGED' limit 1)) as original_receipt,"
        + "exists(select 1 from notification_transmission_event e where e.tenant_id=c.tenant_id and e.notification_id=c.notification_id and e.state='DELIVERED') or exists(select 1 from notification_event e join notification_event x on x.tenant_id=e.tenant_id"
        + " and x.notification_id=e.notification_id and x.state='SENT' and x.route='DIRECT' where e.tenant_id=c.tenant_id and e.notification_id=c.notification_id and e.state='ACKNOWLEDGED') as by_system,"
        + "coalesce((select e.actor from notification_correction_event e where e.tenant_id=c.tenant_id and e.correction_id=c.correction_id and e.state='SENT' and e.route<>'DIRECT'),"
        + "(select e.actor from notification_correction_transmission_event e where e.tenant_id=c.tenant_id and e.correction_id=c.correction_id and e.state='REQUEUED' order by e.seq desc limit 1),q.queued_by) as sent_by," + NotificationDeliveryService.COLUMNS
        + " from notification_correction c join notification n on n.tenant_id=c.tenant_id and n.notification_id=c.notification_id join case_signal s on s.tenant_id=n.tenant_id and s.signal_id=n.signal_id" + NotificationDeliveryService.CORRECTION_JOIN
        + " where c.tenant_id=? and (?::uuid[] is null or s.facility_id = any(?::uuid[])) ";
    private final RowMapper<CorrectionView> MAP = this::row;
    private CorrectionView row(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
        return new CorrectionView(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8), rs.getString(9), rs.getString(10),
            rs.getString(11), rs.getString(12), rs.getTimestamp(13).toInstant(), rs.getString("original_receipt"), rs.getBoolean("by_system") && delivery.configured(rs.getObject("n_tenant", UUID.class)), delivery.map(rs), rs.getString("sent_by"));
    }

    private UUID[] scope(Principal p, String action, Gate.Requirement r) { Set<UUID> f = gate.requireScoped(p, action, r); return f == null ? null : f.toArray(UUID[]::new); }
    /** The lock of the notification itself: its delivery, its corrections and theirs are decided one after the other. */
    private void lock(Principal p, UUID notification) { delivery.lock(p.scope().tenantId(), notification); }
    private void event(Principal p, UUID id, String state, String route, String receipt) {
        db.update("insert into notification_correction_event(tenant_id,correction_id,state,route,receipt_ref,actor) values (?,?,?,?,?,?)", p.scope().tenantId(), id, state, route, receipt, p.actor());
    }

    /** Prepares a correction if the case's notification has already gone out, or may have. The caller has authorised the change and runs this in the same transaction. */
    void owed(Principal p, UUID signal, String kind, String classification, String reasonCode) {
        UUID t = p.scope().tenantId();
        var latest = db.queryForList("select notification_id from notification where tenant_id=? and signal_id=? order by notification_version desc limit 1", UUID.class, t, signal);
        if (latest.isEmpty()) return;
        UUID notification = latest.getFirst(), id = UUID.randomUUID();
        lock(p, notification);
        boolean sent = Boolean.TRUE.equals(db.queryForObject("select exists(select 1 from notification_event e where e.tenant_id=? and e.notification_id=? and e.state='SENT')", Boolean.class, t, notification));
        // A message still in the queue keeps the facts it was queued with, so the new classification must follow it. A withdrawn one is not sent any more.
        String queued = delivery.queueState(t, NotificationDeliveryService.Queue.NOTIFICATION, notification);
        if (!sent && !delivery.mayHaveArrived(t, notification) && !(kind.equals("RECLASSIFIED") && queued != null && !queued.equals("CANCELLED"))) return;
        for (CorrectionView v : db.query(SELECT + "and c.notification_id=?", MAP, t, null, null, notification))
            if (v.state().equals("TO_SEND") && !"SENDING".equals(v.delivery() == null ? null : v.delivery().state())) replace(p, v.correctionId());
        db.update("insert into notification_correction(tenant_id,correction_id,notification_id,kind,classification,reason_code,created_by) values (?,?,?,?,?,?,?)", t, id, notification, kind, classification, reasonCode, p.actor());
        audit.record(p, "NOTIFICATION_CORRECTION", TYPE, id.toString(), PURPOSE, kind);
        sendAutomatically(p, notification);
    }
    private void replace(Principal p, UUID id) {
        event(p, id, "REPLACED", null, null);
        String queued = delivery.queueState(p.scope().tenantId(), NotificationDeliveryService.Queue.CORRECTION, id);
        if (queued != null && Set.of("QUEUED", "RETRY").contains(queued)) delivery.cancel(p, NotificationDeliveryService.Queue.CORRECTION, id, "OVERTAKEN");
    }

    /**
     * Queues the open correction of a notification when the recipient's approved setting is automatic. Called when a correction is owed and when the receipt of the notification arrives, so
     * whichever comes last starts it. Never blocks the change of the case: if it fails, the correction stays on the list for a person.
     */
    void sendAutomatically(Principal p, UUID notification) {
        UUID t = p.scope().tenantId();
        if (!delivery.configured(t)) return;
        try {
            savepoint.executeWithoutResult(x -> {
                var open = db.queryForList("select c.correction_id from notification_correction c where c.tenant_id=? and c.notification_id=? and " + STATE + "='TO_SEND' and not exists(select 1 from notification_correction_transmission q where q.tenant_id=c.tenant_id and q.correction_id=c.correction_id)"
                    + " order by c.created_at,c.correction_id", UUID.class, t, notification);
                if (open.isEmpty() || !automation.correctionsAutomatic(t, db.queryForObject("select recipient_ref from notification where tenant_id=? and notification_id=?", String.class, t, notification))) return;
                String receipt = delivery.originalReceipt(t, notification);
                if (receipt != null) for (UUID id : open) delivery.queueCorrection(NotificationAutomationService.system(p), id, receipt);
            });
        } catch (RuntimeException ex) { org.slf4j.LoggerFactory.getLogger(NotificationCorrectionService.class).error("Could not queue the correction of notification {}; a person must send it", notification, ex); }
    }

    // ---------- called by the delivery of corrections, in its transaction and under the notification's lock ----------
    String state(UUID t, UUID id) { return db.queryForObject("select " + STATE + " from notification_correction c where c.tenant_id=? and c.correction_id=?", String.class, t, id); }
    /** A later correction exists and this one never got a clear answer: it is not repeated, because the later one tells the authority more. */
    boolean overtaken(Principal p, UUID id) {
        UUID t = p.scope().tenantId();
        if (!state(t, id).equals("TO_SEND") || !Boolean.TRUE.equals(db.queryForObject("select exists(select 1 from notification_correction c join notification_correction o on o.tenant_id=c.tenant_id and o.notification_id=c.notification_id"
            + " and (o.created_at,o.correction_id)>(c.created_at,c.correction_id) where c.tenant_id=? and c.correction_id=?)", Boolean.class, t, id))) return false;
        replace(p, id);
        return true;
    }
    void answered(Principal p, UUID id, String result, String receipt) {
        String now = state(p.scope().tenantId(), id);
        if (Set.of("DELIVERED", "HELD").contains(result) && now.equals("TO_SEND")) event(p, id, "SENT", "DIRECT", null);
        if (result.equals("DELIVERED") && Set.of("TO_SEND", "SENT").contains(now)) event(p, id, "ACKNOWLEDGED", null, receipt);
        if (Set.of("RETRY", "FAILED", "REFUSED").contains(result)) overtaken(p, id);
    }

    private CorrectionView one(Principal p, UUID id, UUID[] fac) {
        Check.required(id, "correctionId");
        var rows = db.query(SELECT + "and c.correction_id=?", MAP, p.scope().tenantId(), fac, fac, id);
        if (!rows.isEmpty()) return rows.getFirst();
        if (fac != null && !db.query(SELECT + "and c.correction_id=?", MAP, p.scope().tenantId(), null, null, id).isEmpty()) throw gate.outOfScope(p, "NOTIFICATION_ACCESS", TYPE, id.toString(), PURPOSE);
        throw new FoundationExceptions.Missing();
    }

    /** FACILITY and OHN record that a person delivered the correction. DIRECT queues it for this system to send, or puts it back after a refusal or the last failed attempt. */
    @Transactional
    public CorrectionView send(Principal p, UUID id, String route) {
        UUID[] fac = scope(p, "NOTIFICATION_CORRECTION_SEND", SurveillanceService.INGEST);
        Check.in(route, SurveillanceService.ROUTES, "route");
        lock(p, one(p, id, fac).notificationId());
        CorrectionView v = one(p, id, fac);
        String queued = v.delivery() == null ? null : v.delivery().state();
        if (route.equals("DIRECT")) {
            if (!delivery.configured(p.scope().tenantId())) throw gate.reject(p, "NOTIFICATION_CORRECTION_SEND", TYPE, id.toString(), PURPOSE, "NOTIFICATION_SENDING_NOT_CONFIGURED");
            if (queued != null && !Set.of("FAILED", "REFUSED", "CANCELLED").contains(queued)) return v;
            if (queued != null && v.state().equals("SENT") && "DIRECT".equals(v.route())) { delivery.requeue(p, NotificationDeliveryService.Queue.CORRECTION, id); return one(p, id, fac); }
        } else if (v.state().equals("SENT") && route.equals(v.route())) return v;
        if (!v.state().equals("TO_SEND")) throw new FoundationExceptions.Conflict("ALREADY_" + v.state());
        if (route.equals("DIRECT")) {
            String receipt = delivery.originalReceipt(p.scope().tenantId(), v.notificationId());
            // Never before the notification it corrects, and never through a connection that did not carry that notification.
            if (receipt == null) throw gate.reject(p, "NOTIFICATION_CORRECTION_SEND", TYPE, id.toString(), PURPOSE, "ORIGINAL_NOT_CONFIRMED");
            if (queued == null) delivery.queueCorrection(p, id, receipt); else delivery.requeue(p, NotificationDeliveryService.Queue.CORRECTION, id);
            return one(p, id, fac);
        }
        if ("SENDING".equals(queued)) throw new FoundationExceptions.Conflict("NOTIFICATION_BEING_SENT");
        if (Set.of("QUEUED", "RETRY").contains(Objects.toString(queued, ""))) delivery.cancel(p, NotificationDeliveryService.Queue.CORRECTION, id, "DELIVERED_BY_HAND");
        event(p, id, "SENT", route, null);
        audit.record(p, "NOTIFICATION_CORRECTION_SEND", TYPE, id.toString(), PURPOSE, "SENT_" + route);
        return one(p, id, fac);
    }

    @Transactional
    public CorrectionView acknowledge(Principal p, UUID id, String receiptRef) {
        UUID[] fac = scope(p, "NOTIFICATION_CORRECTION_RECEIPT", SurveillanceService.RECEIPT);
        Check.match(receiptRef, Check.REF, "receiptRef");
        lock(p, one(p, id, fac).notificationId());
        CorrectionView v = one(p, id, fac);
        if (v.state().equals("ACKNOWLEDGED")) { if (receiptRef.equals(v.receiptRef())) return v; throw new FoundationExceptions.Conflict("RECEIPT_ALREADY_RECORDED"); }
        if (!v.state().equals("SENT")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + v.state());
        event(p, id, "ACKNOWLEDGED", null, receiptRef);
        audit.record(p, "NOTIFICATION_CORRECTION_RECEIPT", TYPE, id.toString(), PURPOSE, "ACKNOWLEDGED");
        return one(p, id, fac);
    }

    /** Corrections still to be sent or still without a receipt, newest first; with a notification, all of its corrections. */
    @Transactional(readOnly = true)
    public Keyset.Page<CorrectionView> page(Principal p, UUID notification, String cursor, Integer limit) {
        UUID[] fac = scope(p, "NOTIFICATION_CORRECTION_LIST", SurveillanceService.READ);
        int size = Keyset.size(limit);
        return Keyset.page(db.query(SELECT + "and " + (notification == null ? "?::uuid is null and " + STATE + " in ('TO_SEND','SENT')" : "c.notification_id=?") + " and " + Keyset.seek("c.created_at", "c.correction_id") + Keyset.order("c.created_at", "c.correction_id") + "limit ?",
            Keyset.keyed(MAP, "created_at", "correction_id"), Keyset.binds(Keyset.after(cursor), size, p.scope().tenantId(), fac, fac, notification)), size);
    }
}

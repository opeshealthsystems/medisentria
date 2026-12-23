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
 * forgotten; a person delivers it and records how, and it is finished only with a receipt. The first notification and its receipt are never altered.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class NotificationCorrectionService {
    private static final String PURPOSE = "disease_surveillance", TYPE = "notification_correction";
    /** state: TO_SEND, SENT, ACKNOWLEDGED, or REPLACED (a later change overtook it before it was sent). */
    public record CorrectionView(UUID correctionId, UUID notificationId, UUID signalId, String conditionCode, String recipientRef, String kind, String classification, String reasonCode, String state,
                                 String route, String receiptRef, String createdBy, Instant createdAt) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    public NotificationCorrectionService(JdbcTemplate db, Gate gate, AuditService audit) { this.db = db; this.gate = gate; this.audit = audit; }

    private static final String STATE = "coalesce((select e.state from notification_correction_event e where e.tenant_id=c.tenant_id and e.correction_id=c.correction_id order by e.seq desc limit 1),'TO_SEND')";
    private static final String SELECT = "select c.correction_id,c.notification_id,n.signal_id,s.condition_code,n.recipient_ref,c.kind,c.classification,c.reason_code," + STATE + " as state,"
        + "(select e.route from notification_correction_event e where e.tenant_id=c.tenant_id and e.correction_id=c.correction_id and e.state='SENT') as route,"
        + "(select e.receipt_ref from notification_correction_event e where e.tenant_id=c.tenant_id and e.correction_id=c.correction_id and e.state='ACKNOWLEDGED') as receipt_ref,c.created_by,c.created_at"
        + " from notification_correction c join notification n on n.tenant_id=c.tenant_id and n.notification_id=c.notification_id join case_signal s on s.tenant_id=n.tenant_id and s.signal_id=n.signal_id"
        + " where c.tenant_id=? and (?::uuid[] is null or s.facility_id = any(?::uuid[])) ";
    private static final RowMapper<CorrectionView> MAP = (rs, i) -> new CorrectionView(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class), rs.getString(4), rs.getString(5), rs.getString(6),
        rs.getString(7), rs.getString(8), rs.getString(9), rs.getString(10), rs.getString(11), rs.getString(12), rs.getTimestamp(13).toInstant());

    private UUID[] scope(Principal p, String action, Gate.Requirement r) { Set<UUID> f = gate.requireScoped(p, action, r); return f == null ? null : f.toArray(UUID[]::new); }
    private void lock(Principal p, UUID notification) { db.queryForObject("select pg_advisory_xact_lock(hashtextextended(?,0))::text", String.class, "notification_correction:" + p.scope().tenantId() + ":" + notification); }
    private void event(Principal p, UUID id, String state, String route, String receipt) {
        db.update("insert into notification_correction_event(tenant_id,correction_id,state,route,receipt_ref,actor) values (?,?,?,?,?,?)", p.scope().tenantId(), id, state, route, receipt, p.actor());
    }

    /** Prepares a correction if the case's notification has already gone out. The caller has authorised the change and runs this in the same transaction. */
    void owed(Principal p, UUID signal, String kind, String classification, String reasonCode) {
        UUID t = p.scope().tenantId();
        var sent = db.queryForList("select n.notification_id from notification n where n.tenant_id=? and n.signal_id=? and exists(select 1 from notification_event e where e.tenant_id=n.tenant_id and e.notification_id=n.notification_id and e.state='SENT')", UUID.class, t, signal);
        if (sent.isEmpty()) return;
        UUID notification = sent.getFirst(), id = UUID.randomUUID();
        lock(p, notification);
        for (CorrectionView v : db.query(SELECT + "and c.notification_id=?", MAP, t, null, null, notification)) if (v.state().equals("TO_SEND")) event(p, v.correctionId(), "REPLACED", null, null);
        db.update("insert into notification_correction(tenant_id,correction_id,notification_id,kind,classification,reason_code,created_by) values (?,?,?,?,?,?,?)", t, id, notification, kind, classification, reasonCode, p.actor());
        audit.record(p, "NOTIFICATION_CORRECTION", TYPE, id.toString(), PURPOSE, kind);
    }

    private CorrectionView one(Principal p, UUID id, UUID[] fac) {
        Check.required(id, "correctionId");
        var rows = db.query(SELECT + "and c.correction_id=?", MAP, p.scope().tenantId(), fac, fac, id);
        if (!rows.isEmpty()) return rows.getFirst();
        if (fac != null && !db.query(SELECT + "and c.correction_id=?", MAP, p.scope().tenantId(), null, null, id).isEmpty()) throw gate.outOfScope(p, "NOTIFICATION_ACCESS", TYPE, id.toString(), PURPOSE);
        throw new FoundationExceptions.Missing();
    }

    /** Records that a person delivered the correction, and how. */
    @Transactional
    public CorrectionView send(Principal p, UUID id, String route) {
        UUID[] fac = scope(p, "NOTIFICATION_CORRECTION_SEND", SurveillanceService.INGEST);
        Check.in(route, Set.of("FACILITY", "OHN"), "route");
        lock(p, one(p, id, fac).notificationId());
        CorrectionView v = one(p, id, fac);
        if (v.state().equals("SENT") && route.equals(v.route())) return v;
        if (!v.state().equals("TO_SEND")) throw new FoundationExceptions.Conflict("ALREADY_" + v.state());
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

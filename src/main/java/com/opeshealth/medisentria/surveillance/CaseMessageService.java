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
 * MS-05: how severe a case is, and what the reviewers and the reporting side tell each other about it. A reviewer can ask for the source to be corrected; whoever reported a case is told when
 * someone else withdraws or reclassifies it. Nothing here changes the case: a corrected source is reported again as a new version, and the history stays.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class CaseMessageService {
    private static final String PURPOSE = "disease_surveillance";
    private static final Set<String> SEVERITIES = Set.of("MILD", "MODERATE", "SEVERE", "UNKNOWN");
    public record MessageView(UUID messageId, UUID signalId, String conditionCode, String kind, String reasonCode, String sentBy, Instant sentAt, String outcome, String answerReason, String evidenceRef,
                              String answeredBy, Instant answeredAt, boolean sentByMe) {}
    /** severity is null when nobody has stated it, which is not the same as UNKNOWN (looked at and not known). */
    public record FollowUp(String severity, String severityBy, Instant severityAt, List<MessageView> messages) {}
    public record AnswerCommand(String outcome, String reasonCode, String evidenceRef) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    public CaseMessageService(JdbcTemplate db, Gate gate, AuditService audit) { this.db = db; this.gate = gate; this.audit = audit; }

    private static final String SELECT = "select m.message_id,m.signal_id,s.condition_code,m.kind,m.reason_code,m.sent_by,m.created_at,a.outcome,a.reason_code as answer_reason,a.evidence_ref,a.actor,a.occurred_at"
        + " from case_message m join case_signal s on s.tenant_id=m.tenant_id and s.signal_id=m.signal_id left join case_message_answer a on a.tenant_id=m.tenant_id and a.message_id=m.message_id"
        + " where m.tenant_id=? and (?::uuid[] is null or s.facility_id = any(?::uuid[])) ";
    private static RowMapper<MessageView> map(Principal p) {
        return (rs, i) -> new MessageView(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getTimestamp(7).toInstant(),
            rs.getString(8), rs.getString(9), rs.getString(10), rs.getString(11), rs.getTimestamp(12) == null ? null : rs.getTimestamp(12).toInstant(), rs.getString(6).equals(p.actor()));
    }
    private UUID[] scope(Principal p, String action, Gate.Requirement r) { Set<UUID> f = gate.requireScoped(p, action, r); return f == null ? null : f.toArray(UUID[]::new); }
    private void lock(Principal p, UUID signal) { db.queryForObject("select pg_advisory_xact_lock(hashtextextended(?,0))::text", String.class, "case_message:" + p.scope().tenantId() + ":" + signal); }

    /** The state of a case the caller may see; a case of another facility reads as not found. */
    private String state(Principal p, UUID signal, UUID[] fac) {
        Check.required(signal, "signalId");
        String sql = "select (select e.state from case_signal_event e where e.tenant_id=s.tenant_id and e.signal_id=s.signal_id order by e.seq desc limit 1) from case_signal s where s.tenant_id=? and s.signal_id=?";
        var rows = db.queryForList(sql + " and (?::uuid[] is null or s.facility_id = any(?::uuid[]))", String.class, p.scope().tenantId(), signal, fac, fac);
        if (!rows.isEmpty()) return rows.getFirst();
        if (fac != null && !db.queryForList(sql, String.class, p.scope().tenantId(), signal).isEmpty()) throw gate.outOfScope(p, "SIGNAL_ACCESS", "case_signal", signal.toString(), PURPOSE);
        throw new FoundationExceptions.Missing();
    }
    private void open(String state) { if (state.equals("RETRACTED")) throw new FoundationExceptions.Conflict("INVALID_STATE_RETRACTED"); }

    @Transactional(readOnly = true)
    public FollowUp followUp(Principal p, UUID signal) {
        UUID[] fac = scope(p, "SIGNAL_READ", SurveillanceService.READ);
        state(p, signal, fac);
        return view(p, signal, fac);
    }
    private FollowUp view(Principal p, UUID signal, UUID[] fac) {
        var messages = db.query(SELECT + "and m.signal_id=? order by m.created_at desc,m.message_id", map(p), p.scope().tenantId(), fac, fac, signal);
        return db.query("select severity,actor,occurred_at from case_severity where tenant_id=? and signal_id=? order by seq desc limit 1",
            (rs, i) -> new FollowUp(rs.getString(1), rs.getString(2), rs.getTimestamp(3).toInstant(), messages), p.scope().tenantId(), signal).stream().findFirst().orElse(new FollowUp(null, null, null, messages));
    }

    @Transactional
    public FollowUp severity(Principal p, UUID signal, String severity) {
        UUID[] fac = scope(p, "CASE_SEVERITY", SurveillanceService.REVIEW);
        Check.in(severity, SEVERITIES, "severity");
        open(state(p, signal, fac));
        lock(p, signal);
        if (severity.equals(view(p, signal, fac).severity())) return view(p, signal, fac);
        db.update("insert into case_severity(tenant_id,signal_id,severity,actor) values (?,?,?,?)", p.scope().tenantId(), signal, severity, p.actor());
        audit.record(p, "CASE_SEVERITY", "case_signal", signal.toString(), PURPOSE, "SEVERITY_" + severity);
        return view(p, signal, fac);
    }

    /** Asks the reporting side to check the source. One open request for a case at a time. */
    @Transactional
    public FollowUp requestCorrection(Principal p, UUID signal, UUID messageId, String reasonCode) {
        UUID[] fac = scope(p, "CASE_CORRECTION_REQUEST", SurveillanceService.REVIEW);
        Check.required(messageId, "messageId"); Check.match(reasonCode, Check.CODE, "reasonCode");
        String state = state(p, signal, fac);
        lock(p, signal);
        var prior = db.query(SELECT + "and m.message_id=?", map(p), p.scope().tenantId(), null, null, messageId);
        if (!prior.isEmpty()) {
            MessageView m = prior.getFirst();
            if (m.signalId().equals(signal) && m.kind().equals("CORRECTION_REQUEST") && m.reasonCode().equals(reasonCode) && m.sentByMe()) return view(p, signal, fac);
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        open(state);
        if (view(p, signal, fac).messages().stream().anyMatch(m -> m.kind().equals("CORRECTION_REQUEST") && m.outcome() == null)) throw new FoundationExceptions.Conflict("CORRECTION_ALREADY_ASKED");
        send(p, signal, messageId, "CORRECTION_REQUEST", reasonCode);
        audit.record(p, "CASE_CORRECTION_REQUEST", "case_signal", signal.toString(), PURPOSE, reasonCode);
        return view(p, signal, fac);
    }
    private void send(Principal p, UUID signal, UUID id, String kind, String reason) {
        db.update("insert into case_message(tenant_id,message_id,signal_id,kind,reason_code,sent_by) values (?,?,?,?,?,?)", p.scope().tenantId(), id, signal, kind, reason, p.actor());
    }

    /** Tells whoever reported a case that someone else changed it. The caller has authorised the change and runs this in the same transaction. */
    void changed(Principal p, UUID signal, String kind, String reasonCode) {
        String reporter = db.queryForObject("select ingested_by from case_signal where tenant_id=? and signal_id=?", String.class, p.scope().tenantId(), signal);
        if (!p.actor().equals(reporter)) send(p, signal, UUID.randomUUID(), kind, reasonCode);
    }

    /** The reporting side answers: a corrected source names its new evidence; an unchanged one says why; a notice is marked as seen. Never the person who sent the message. */
    @Transactional
    public FollowUp answer(Principal p, UUID messageId, AnswerCommand c) {
        UUID[] fac = scope(p, "CASE_MESSAGE_ANSWER", SurveillanceService.INGEST);
        Check.required(messageId, "messageId"); Check.required(c, "command"); Check.in(c.outcome(), Set.of("CORRECTED", "UNCHANGED", "SEEN"), "outcome");
        var found = db.query(SELECT + "and m.message_id=?", map(p), p.scope().tenantId(), fac, fac, messageId);
        if (found.isEmpty()) throw new FoundationExceptions.Missing();
        UUID signal = found.getFirst().signalId();
        lock(p, signal);
        MessageView m = db.query(SELECT + "and m.message_id=?", map(p), p.scope().tenantId(), fac, fac, messageId).getFirst();
        if (m.kind().equals("CORRECTION_REQUEST") == c.outcome().equals("SEEN")) throw new IllegalArgumentException("Invalid outcome");
        String evidence = c.outcome().equals("CORRECTED") ? Check.match(c.evidenceRef(), Check.REF, "evidenceRef") : null;
        String reason = c.outcome().equals("UNCHANGED") ? Check.match(c.reasonCode(), Check.CODE, "reasonCode") : null;
        if (m.outcome() != null) {
            if (m.outcome().equals(c.outcome()) && Objects.equals(m.evidenceRef(), evidence) && Objects.equals(m.answerReason(), reason) && p.actor().equals(m.answeredBy())) return view(p, signal, fac);
            throw new FoundationExceptions.Conflict("ALREADY_ANSWERED");
        }
        if (m.sentByMe()) throw gate.reject(p, "CASE_MESSAGE_ANSWER", "case_message", messageId.toString(), PURPOSE, "SELF_ANSWER");
        db.update("insert into case_message_answer(tenant_id,message_id,outcome,reason_code,evidence_ref,actor) values (?,?,?,?,?,?)", p.scope().tenantId(), messageId, c.outcome(), reason, evidence, p.actor());
        audit.record(p, "CASE_MESSAGE_ANSWER", "case_message", messageId.toString(), PURPOSE, c.outcome());
        return view(p, signal, fac);
    }

    /** Messages nobody has answered yet, newest first, about cases the caller may see. */
    @Transactional(readOnly = true)
    public Keyset.Page<MessageView> waiting(Principal p, String cursor, Integer limit) {
        UUID[] fac = scope(p, "CASE_MESSAGE_LIST", SurveillanceService.READ);
        int size = Keyset.size(limit);
        return Keyset.page(db.query(SELECT + "and a.message_id is null and " + Keyset.seek("m.created_at", "m.message_id") + Keyset.order("m.created_at", "m.message_id") + "limit ?",
            Keyset.keyed(map(p), "created_at", "message_id"), Keyset.binds(Keyset.after(cursor), size, p.scope().tenantId(), fac, fac)), size);
    }
}

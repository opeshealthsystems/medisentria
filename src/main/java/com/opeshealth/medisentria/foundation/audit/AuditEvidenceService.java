package com.opeshealth.medisentria.foundation.audit;

import com.opeshealth.medisentria.foundation.Keyset;
import com.opeshealth.medisentria.DatabaseScope;
import com.opeshealth.medisentria.foundation.Check;
import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.Gate;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.reporting.ExportService;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CORE-17 workflow step "provide scoped evidence export": filtered search of the tenant's audit record, and a governed export of a bounded period.
 * The export freezes the period's events with the chain head as an integrity manifest; a different auditor or privacy officer approves it with step-up
 * before anything is released. A chain that fails verification is never exported. Every step is itself audited.
 */
@Service
public class AuditEvidenceService {
    static final String PURPOSE = "audit_review";
    public static final Gate.Requirement READ = AuditReviewService.REVIEW;
    public static final Gate.Requirement DECIDE = Gate.Requirement.of(Set.of("auditor", "privacy_officer"), Set.of(PURPOSE), true);
    static final Duration MAX_PERIOD = Duration.ofDays(366);

    public record ExportView(UUID exportId, String recipientRef, Instant periodStart, Instant periodEnd, long firstSeq, long lastSeq,
                             long chainHeadSeq, String chainHeadHash, String contentHash, String requestedBy, String state, String decidedBy, String approvalRef) {}
    public record ExportFile(String fileName, String contentHash, String content) {}

    private final JdbcTemplate db;
    private final AuditService audit;
    private final Gate gate;
    public AuditEvidenceService(JdbcTemplate db, AuditService audit, Gate gate) { this.db = db; this.audit = audit; this.gate = gate; }

    private static final String COLUMNS = "seq,event_id,actor,action,resource_type,resource_ref,purpose,decision,reason_code,correlation_id,occurred_at,prev_hash,hash,resource_version";
    private static final org.springframework.jdbc.core.RowMapper<AuditService.Row> MAP = (rs, i) -> new AuditService.Row(rs.getLong("seq"),
        rs.getObject("event_id", UUID.class), rs.getString("actor"), rs.getString("action"), rs.getString("resource_type"),
        rs.getString("resource_ref"), rs.getString("purpose"), rs.getString("decision"), rs.getString("reason_code"),
        rs.getString("correlation_id"), rs.getObject("occurred_at", OffsetDateTime.class).toInstant(), rs.getString("prev_hash"), rs.getString("hash"), rs.getString("resource_version"));

    private void period(Principal p, String action, Instant start, Instant end) {
        if (start == null || end == null || !end.isAfter(start) || Duration.between(start, end).compareTo(MAX_PERIOD) > 0)
            throw gate.reject(p, action, "audit_event", "period", PURPOSE, "AUDIT_INVALID_PERIOD");
    }

    /** Events in [start,end), optionally one decision, server-paginated by sequence. */
    @Transactional
    public List<AuditService.Row> search(Principal p, Instant start, Instant end, String decision, long afterSeq, int limit) {
        gate.require(p, "AUDIT_SEARCH", READ);
        period(p, "AUDIT_SEARCH", start, end);
        if (decision != null && !decision.isBlank()) Check.in(decision, Set.of("ALLOW", "DENY"), "decision"); else decision = null;
        if (limit < 1 || limit > 500) throw new IllegalArgumentException("Invalid limit");
        UUID t = p.scope().tenantId();
        var rows = db.query("select " + COLUMNS + " from audit_event where tenant_id=? and occurred_at>=? and occurred_at<? and (?::text is null or decision=?::text) and seq>? order by seq limit ?",
            MAP, t, java.sql.Timestamp.from(start), java.sql.Timestamp.from(end), decision, decision, Math.max(afterSeq, 0), limit);
        audit.record(p, "AUDIT_SEARCH", "audit_event", "search", PURPOSE, "VIEWED");
        return rows;
    }

    public record Page(List<AuditService.Row> items, Long nextBeforeSeq) {}

    /**
     * Newest-first register of the tenant's audit events. Optional period, actor, action, resource-type (scope) and decision filters are applied
     * in SQL before the page cap; the cursor is the lowest sequence already shown ({@code beforeSeq}). Each read is itself audited.
     */
    @Transactional
    public Page register(Principal p, Instant start, Instant end, String actor, String action, String resourceType, String decision, Long beforeSeq, int limit) {
        gate.require(p, "AUDIT_SEARCH", READ);
        if ((start == null) != (end == null)) throw gate.reject(p, "AUDIT_SEARCH", "audit_event", "period", PURPOSE, "AUDIT_INVALID_PERIOD");
        if (start != null) period(p, "AUDIT_SEARCH", start, end);
        if (limit < 1 || limit > 200) throw new IllegalArgumentException("Invalid limit");
        actor = blankToNull(actor); action = blankToNull(action); resourceType = blankToNull(resourceType); decision = blankToNull(decision);
        if (actor != null) Check.match(actor, Check.OPAQUE, "actor");
        if (action != null) Check.match(action, ACTION, "action");
        if (resourceType != null) Check.match(resourceType, ACTION, "resourceType");
        if (decision != null) Check.in(decision, Set.of("ALLOW", "DENY"), "decision");
        long cursor = beforeSeq == null || beforeSeq < 1 ? Long.MAX_VALUE : beforeSeq;
        var rows = db.query("select " + COLUMNS + " from audit_event where tenant_id=? and seq<?"
                + " and (?::timestamptz is null or occurred_at>=?::timestamptz) and (?::timestamptz is null or occurred_at<?::timestamptz)"
                + " and (?::text is null or actor=?::text) and (?::text is null or action=?::text)"
                + " and (?::text is null or resource_type=?::text) and (?::text is null or decision=?::text) order by seq desc limit ?",
            MAP, p.scope().tenantId(), cursor, ts(start), ts(start), ts(end), ts(end), actor, actor, action, action, resourceType, resourceType, decision, decision, limit + 1);
        audit.record(p, "AUDIT_SEARCH", "audit_event", "register", PURPOSE, "VIEWED");
        boolean more = rows.size() > limit;
        List<AuditService.Row> items = more ? List.copyOf(rows.subList(0, limit)) : rows;
        return new Page(items, more ? items.getLast().seq() : null);
    }

    /** One event by sequence number, for the record page. */
    @Transactional
    public AuditService.Row event(Principal p, long seq) {
        gate.require(p, "AUDIT_SEARCH", READ);
        var row = db.query("select " + COLUMNS + " from audit_event where tenant_id=? and seq=?", MAP, p.scope().tenantId(), seq).stream().findFirst()
            .orElseThrow(() -> new FoundationExceptions.Missing());
        audit.record(p, "AUDIT_SEARCH", "audit_event", "event", PURPOSE, "VIEWED");
        return row;
    }

    private static final java.util.regex.Pattern ACTION = java.util.regex.Pattern.compile("[A-Za-z0-9_.:-]{1,100}");
    private static String blankToNull(String v) { return v == null || v.isBlank() ? null : v.trim(); }
    private static java.sql.Timestamp ts(Instant i) { return i == null ? null : java.sql.Timestamp.from(i); }

    /** The layout and meaning of the columns below; raise it when either changes. */
    static final String DEFINITION = "audit-evidence-1";
    static String csv(List<AuditService.Row> rows, Instant start, Instant end, long headSeq, String headHash) {
        StringBuilder b = new StringBuilder("# period_start=" + start + ",period_end=" + end + ",chain_head_seq=" + headSeq + ",chain_head_hash=" + headHash + ",definition_version=" + DEFINITION + "\n");
        b.append("seq,event_id,occurred_at,actor,action,resource_type,resource_ref,purpose,decision,reason_code,correlation_id,prev_hash,hash,resource_version\n");
        for (var r : rows) b.append(String.join(",", String.valueOf(r.seq()), r.eventId().toString(), r.occurredAt().toString(), r.actor(), r.action(), r.resourceType(),
            r.resourceRef(), r.purpose(), r.decision(), r.reasonCode(), r.correlationId(), r.prevHash(), r.hash(), r.resourceVersion() == null ? "" : r.resourceVersion())).append('\n');
        return b.toString();
    }

    private Optional<ExportView> find(UUID t, UUID id) {
        return db.query("select e.export_id,e.recipient_ref,e.period_start,e.period_end,e.first_seq,e.last_seq,e.chain_head_seq,e.chain_head_hash,e.content_hash,e.requested_by,d.decision,d.actor,d.approval_ref "
            + "from audit_export e left join audit_export_decision d on d.tenant_id=e.tenant_id and d.export_id=e.export_id where e.tenant_id=? and e.export_id=?",
            (rs, n) -> new ExportView(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, OffsetDateTime.class).toInstant(), rs.getObject(4, OffsetDateTime.class).toInstant(),
                rs.getLong(5), rs.getLong(6), rs.getLong(7), rs.getString(8), rs.getString(9), rs.getString(10),
                rs.getString(11) == null ? "REQUESTED" : rs.getString(11), rs.getString(12), rs.getString(13)), t, id).stream().findFirst();
    }

    @Transactional
    public ExportView requestExport(Principal p, UUID exportId, Instant start, Instant end, String recipientRef) {
        gate.require(p, "AUDIT_EXPORT_REQUEST", READ);
        Check.required(exportId, "exportId"); Check.match(recipientRef, Check.REF, "recipientRef");
        if (start != null) start = start.truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        if (end != null) end = end.truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        UUID t = p.scope().tenantId();
        db.queryForObject("select pg_advisory_xact_lock(hashtextextended(?,0))::text", String.class, "audit_export:" + t + ":" + exportId);
        var prior = find(t, exportId);
        if (prior.isPresent()) {
            var e = prior.get();
            if (e.recipientRef().equals(recipientRef) && e.requestedBy().equals(p.actor()) && start != null && end != null && e.periodStart().equals(start) && e.periodEnd().equals(end)) return e;
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        period(p, "AUDIT_EXPORT_REQUEST", start, end);
        var v = audit.verify(p.scope());
        if (!v.valid()) throw gate.reject(p, "AUDIT_EXPORT_REQUEST", "audit_export", exportId.toString(), PURPOSE, "AUDIT_CHAIN_BROKEN");
        // Capture the head first and bound the frozen rows by it: appends are serialised per tenant, so every seq up to the committed head is committed,
        // and a later append can never enter the export. (A tenant lock here would deadlock with the separate-transaction denial audit.)
        var head = db.query("select seq,hash from audit_event where tenant_id=? order by seq desc limit 1", (rs, i) -> new Object[]{rs.getLong(1), rs.getString(2)}, t);
        var rows = db.query("select " + COLUMNS + " from audit_event where tenant_id=? and occurred_at>=? and occurred_at<? and seq<=? order by seq", MAP, t,
            java.sql.Timestamp.from(start), java.sql.Timestamp.from(end), head.isEmpty() ? 0L : (Long) head.getFirst()[0]);
        if (rows.isEmpty()) throw gate.reject(p, "AUDIT_EXPORT_REQUEST", "audit_export", exportId.toString(), PURPOSE, "AUDIT_EXPORT_NO_DATA");
        long headSeq = (Long) head.getFirst()[0]; String headHash = (String) head.getFirst()[1];
        String content = csv(rows, start, end, headSeq, headHash);
        db.update("insert into audit_export(tenant_id,export_id,recipient_ref,period_start,period_end,first_seq,last_seq,chain_head_seq,chain_head_hash,content_hash,content,requested_by) values (?,?,?,?,?,?,?,?,?,?,?,?)",
            t, exportId, recipientRef, java.sql.Timestamp.from(start), java.sql.Timestamp.from(end), rows.getFirst().seq(), rows.getLast().seq(), headSeq, headHash,
            ExportService.sha256(content), content, p.actor());
        audit.record(p, "AUDIT_EXPORT_REQUEST", "audit_export", exportId.toString(), PURPOSE, "REQUESTED");
        return find(t, exportId).orElseThrow();
    }

    /** Approve or reject: a reviewer other than the requester, with step-up. */
    @Transactional
    public ExportView decide(Principal p, UUID exportId, String decision, String approvalRef) {
        gate.require(p, "AUDIT_EXPORT_DECIDE", DECIDE);
        Check.in(decision, Set.of("APPROVE", "REJECT"), "decision"); Check.match(approvalRef, Check.REF, "approvalRef");
        UUID t = p.scope().tenantId();
        db.queryForObject("select pg_advisory_xact_lock(hashtextextended(?,0))::text", String.class, "audit_export:" + t + ":" + exportId);
        ExportView e = find(t, exportId).orElseThrow(FoundationExceptions.Missing::new);
        String target = decision.equals("APPROVE") ? "APPROVED" : "REJECTED";
        if (e.state().equals(target) && approvalRef.equals(e.approvalRef()) && p.actor().equals(e.decidedBy())) return e;
        if (!e.state().equals("REQUESTED")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + e.state());
        if (p.actor().equals(e.requestedBy())) throw gate.reject(p, "AUDIT_EXPORT_DECIDE", "audit_export", exportId.toString(), PURPOSE, "AUDIT_REQUESTER_CANNOT_APPROVE_EXPORT");
        db.update("insert into audit_export_decision(tenant_id,export_id,decision,approval_ref,actor) values (?,?,?,?,?)", t, exportId, target, approvalRef, p.actor());
        audit.record(p, "AUDIT_EXPORT_DECIDE", "audit_export", exportId.toString(), PURPOSE, target);
        return find(t, exportId).orElseThrow();
    }

    /** Every export, read page by page; the web reads exportsPage. */
    @Transactional
    public List<ExportView> exports(Principal p) { return Keyset.all((c, n) -> exportsPage(p, c, n)); }

    @Transactional
    public Keyset.Page<ExportView> exportsPage(Principal p, String cursor, Integer limit) {
        gate.require(p, "AUDIT_EXPORT_LIST", READ);
        UUID t = p.scope().tenantId();
        var out = Keyset.ofIds(db, "audit_export", "export_id", "created_at", "", t, new Object[0], cursor, limit, i -> find(t, i).orElseThrow());
        audit.record(p, "AUDIT_EXPORT_LIST", "audit_export", "list", PURPOSE, "VIEWED");
        return out;
    }

    /** Releases the frozen snapshot of an approved export only. */
    @Transactional
    public ExportFile download(Principal p, UUID exportId) {
        gate.require(p, "AUDIT_EXPORT_DOWNLOAD", READ);
        UUID t = p.scope().tenantId();
        DatabaseScope.bind(db, p.scope());
        ExportView e = find(t, exportId).orElseThrow(FoundationExceptions.Missing::new);
        if (!e.state().equals("APPROVED")) throw gate.reject(p, "AUDIT_EXPORT_DOWNLOAD", "audit_export", exportId.toString(), PURPOSE, "AUDIT_EXPORT_NOT_APPROVED");
        String content = db.queryForObject("select content from audit_export where tenant_id=? and export_id=?", String.class, t, exportId);
        audit.record(p, "AUDIT_EXPORT_DOWNLOAD", "audit_export", exportId.toString(), PURPOSE, "RELEASED");
        return new ExportFile("audit-evidence-" + exportId + ".csv", e.contentHash(), content);
    }
}

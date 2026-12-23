package com.opeshealth.medisentria.foundation.audit;

import com.opeshealth.medisentria.foundation.*;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CORE-17: what is done about a record after an audit review. A reviewer opens a request; another reviewer decides it with step-up, and states what happens to copies and backups.
 * A legal hold prevails over retention: while one is in force nothing may be released from being kept. A decision is a record of an authorised step; it never deletes anything,
 * and the audit trail itself can never be released.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class GovernanceRequestService {
    private static final String PURPOSE = AuditEvidenceService.PURPOSE, TYPE = "governance_request";
    public static final Gate.Requirement OPEN = AuditReviewService.REVIEW;
    public static final Gate.Requirement DECIDE = AuditEvidenceService.DECIDE;
    static final Set<String> KINDS = Set.of("INCIDENT", "DISCLOSURE", "RETENTION", "LEGAL_HOLD", "HOLD_RELEASE", "CORRECTION");
    /** Records that must be kept whatever anyone decides. */
    static final Set<String> STATUTORY = Set.of("audit_event", "audit_export");

    public record OpenCommand(UUID requestId, String kind, String resourceType, String resourceRef, Long auditSeq, String reasonCode) {}
    public record DecisionCommand(String outcome, String decisionRef, String copiesHandling, String backupHandling) {}
    /** state: OPEN, APPLIED or REFUSED. onHold: a legal hold on this record is in force now. */
    public record RequestView(UUID requestId, String kind, String resourceType, String resourceRef, Long auditSeq, String reasonCode, String openedBy, Instant createdAt, String state, String decisionRef,
                              String copiesHandling, String backupHandling, String decidedBy, Instant decidedAt, boolean onHold) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    public GovernanceRequestService(JdbcTemplate db, Gate gate, AuditService audit) { this.db = db; this.gate = gate; this.audit = audit; }

    /** Whether the latest applied hold decision about a record is a hold and not its release. Binds: tenant, resource type, resource reference. */
    public static final String ON_HOLD = "coalesce((select h.kind='LEGAL_HOLD' from governance_request h join governance_decision k on k.tenant_id=h.tenant_id and k.request_id=h.request_id and k.outcome='APPLIED'"
        + " where h.tenant_id=%s and h.resource_type=%s and h.resource_ref=%s and h.kind in ('LEGAL_HOLD','HOLD_RELEASE') order by k.seq desc limit 1),false)";
    private static final String SELECT = "select g.*,d.outcome,d.decision_ref,d.copies_handling,d.backup_handling,d.actor,d.occurred_at," + ON_HOLD.formatted("g.tenant_id", "g.resource_type", "g.resource_ref") + " as on_hold"
        + " from governance_request g left join governance_decision d on d.tenant_id=g.tenant_id and d.request_id=g.request_id where g.tenant_id=? ";
    private static final RowMapper<RequestView> MAP = (rs, i) -> new RequestView(rs.getObject("request_id", UUID.class), rs.getString("kind"), rs.getString("resource_type"), rs.getString("resource_ref"), (Long) rs.getObject("audit_seq"),
        rs.getString("reason_code"), rs.getString("opened_by"), rs.getTimestamp("created_at").toInstant(), rs.getString("outcome") == null ? "OPEN" : rs.getString("outcome"), rs.getString("decision_ref"), rs.getString("copies_handling"),
        rs.getString("backup_handling"), rs.getString("actor"), rs.getTimestamp("occurred_at") == null ? null : rs.getTimestamp("occurred_at").toInstant(), rs.getBoolean("on_hold"));

    private Optional<RequestView> find(Principal p, UUID id) { return db.query(SELECT + "and g.request_id=?", MAP, p.scope().tenantId(), id).stream().findFirst(); }
    private RequestView one(Principal p, UUID id) { Check.required(id, "requestId"); return find(p, id).orElseThrow(FoundationExceptions.Missing::new); }
    private void lock(Principal p, String type, String ref) { db.queryForObject("select pg_advisory_xact_lock(hashtextextended(?,0))::text", String.class, "governance:" + p.scope().tenantId() + ":" + type + ":" + ref); }

    @Transactional
    public RequestView open(Principal p, OpenCommand c) {
        gate.require(p, "GOVERNANCE_REQUEST", OPEN);
        Check.required(c, "command"); Check.required(c.requestId(), "requestId"); Check.in(c.kind(), KINDS, "kind"); Check.match(c.resourceType(), Check.CODE, "resourceType"); Check.match(c.resourceRef(), Check.REF, "resourceRef");
        Check.match(c.reasonCode(), Check.CODE, "reasonCode");
        lock(p, c.resourceType(), c.resourceRef());
        var prior = find(p, c.requestId());
        if (prior.isPresent()) {
            RequestView o = prior.get();
            if (o.kind().equals(c.kind()) && o.resourceType().equals(c.resourceType()) && o.resourceRef().equals(c.resourceRef()) && Objects.equals(o.auditSeq(), c.auditSeq()) && o.reasonCode().equals(c.reasonCode())) return o;
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        if (c.kind().equals("RETENTION") && STATUTORY.contains(c.resourceType())) throw gate.reject(p, "GOVERNANCE_REQUEST", c.resourceType(), c.resourceRef(), PURPOSE, "STATUTORY_RECORD");
        if (c.auditSeq() != null && db.queryForList("select 1 from audit_event where tenant_id=? and seq=?", Integer.class, p.scope().tenantId(), c.auditSeq()).isEmpty()) throw new FoundationExceptions.Missing();
        db.update("insert into governance_request(tenant_id,request_id,kind,resource_type,resource_ref,audit_seq,reason_code,opened_by) values (?,?,?,?,?,?,?,?)",
            p.scope().tenantId(), c.requestId(), c.kind(), c.resourceType(), c.resourceRef(), c.auditSeq(), c.reasonCode(), p.actor());
        audit.record(p, "GOVERNANCE_REQUEST", TYPE, c.requestId().toString(), PURPOSE, c.kind());
        return one(p, c.requestId());
    }

    @Transactional
    public RequestView decide(Principal p, UUID id, DecisionCommand c) {
        gate.require(p, "GOVERNANCE_DECIDE", DECIDE);
        Check.required(c, "command"); Check.in(c.outcome(), Set.of("APPLIED", "REFUSED"), "outcome"); Check.match(c.decisionRef(), Check.REF, "decisionRef");
        boolean apply = c.outcome().equals("APPLIED");
        if (apply) { Check.in(c.copiesHandling(), Set.of("CLEARED", "RESTRICTED", "NOT_HELD"), "copiesHandling"); Check.in(c.backupHandling(), Set.of("EXPIRES", "RESTRICTED", "NOT_HELD"), "backupHandling"); }
        else if (c.copiesHandling() != null || c.backupHandling() != null) throw new IllegalArgumentException("Invalid copiesHandling");
        RequestView r = one(p, id);
        lock(p, r.resourceType(), r.resourceRef());
        r = one(p, id);
        if (!r.state().equals("OPEN")) {
            if (r.state().equals(c.outcome()) && r.decisionRef().equals(c.decisionRef()) && Objects.equals(r.copiesHandling(), c.copiesHandling()) && Objects.equals(r.backupHandling(), c.backupHandling()) && p.actor().equals(r.decidedBy())) return r;
            throw new FoundationExceptions.Conflict("ALREADY_DECIDED");
        }
        if (p.actor().equals(r.openedBy())) throw gate.reject(p, "GOVERNANCE_DECIDE", TYPE, id.toString(), PURPOSE, "SELF_DECISION");
        if (apply && r.kind().equals("RETENTION") && r.onHold()) throw gate.reject(p, "GOVERNANCE_DECIDE", TYPE, id.toString(), PURPOSE, "UNDER_LEGAL_HOLD");
        if (apply && r.kind().equals("HOLD_RELEASE") && !r.onHold()) throw gate.reject(p, "GOVERNANCE_DECIDE", TYPE, id.toString(), PURPOSE, "NO_HOLD_TO_RELEASE");
        db.update("insert into governance_decision(tenant_id,request_id,outcome,decision_ref,copies_handling,backup_handling,actor) values (?,?,?,?,?,?,?)", p.scope().tenantId(), id, c.outcome(), c.decisionRef(), c.copiesHandling(), c.backupHandling(), p.actor());
        audit.record(p, "GOVERNANCE_DECIDE", TYPE, id.toString(), PURPOSE, r.kind() + "_" + c.outcome());
        return one(p, id);
    }

    /** Newest first. */
    @Transactional(readOnly = true)
    public Keyset.Page<RequestView> page(Principal p, String cursor, Integer limit) {
        gate.require(p, "GOVERNANCE_LIST", OPEN);
        int size = Keyset.size(limit);
        return Keyset.page(db.query(SELECT + "and " + Keyset.seek("g.created_at", "g.request_id") + Keyset.order("g.created_at", "g.request_id") + "limit ?", Keyset.keyed(MAP, "created_at", "request_id"), Keyset.binds(Keyset.after(cursor), size, p.scope().tenantId())), size);
    }
}

package com.opeshealth.medisentria.surveillance;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * MS-31 public health emergency coordination. Workflow: declare an authorised response level, assign action owners and resource requests, track escalation and official
 * communications, close and review. Invariants: nothing in the system ever declares a response level or an emergency; a declaration is a human act by the emergency authority
 * (with step-up) who is not the person who requested it; a resource request is approved by the authority and fulfilled by someone other than the requester; a communication counts as
 * official only once a communications reviewer other than its author approved it, and can be recorded as issued only after that; closing needs every action done or waived with a
 * reason, and a review by an authority other than the coordinator. Escalation is a level request with a reason that waits for the authority. Gap: the communication text is a reference
 * to an approved text held elsewhere; this module does not store or send it.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class EmergencyCoordinationService {
    static final Set<String> PURPOSE = Set.of("emergency_coordination");
    static final Set<String> LEVELS = Set.of("LEVEL_1", "LEVEL_2", "LEVEL_3");
    public static final Gate.Requirement OPEN = Gate.Requirement.of(Set.of("emergency_coordinator"), PURPOSE, false);
    public static final Gate.Requirement MANAGE = Gate.Requirement.of(Set.of("emergency_coordinator"), PURPOSE, false);
    public static final Gate.Requirement TASK = Gate.Requirement.of(Set.of("emergency_coordinator", "district_officer"), PURPOSE, false);
    public static final Gate.Requirement DECIDE = Gate.Requirement.of(Set.of("emergency_authority"), PURPOSE, true);
    public static final Gate.Requirement APPROVE = Gate.Requirement.of(Set.of("communications_reviewer"), PURPOSE, false);
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("emergency_coordinator", "emergency_authority", "communications_reviewer", "district_officer"), PURPOSE, false);

    public record LevelRequest(UUID requestId, String level, String reasonCode, String requestedBy, Instant requestedAt, String state, String authorityRef, String decidedBy) {}
    public record ActionView(UUID actionId, String title, String actionOwner, Instant dueAt, String state, boolean overdue, String outcomeRef, String reasonCode) {}
    public record ResourceView(UUID resourceId, String kind, int quantity, String requestedBy, String state, String fulfilmentRef) {}
    public record CommView(UUID commId, String audience, String textRef, String author, String state) {}
    public record EmergencyView(UUID emergencyId, String emergencyRef, String title, UUID incidentId, String status, String coordinator, String level, List<LevelRequest> levelRequests,
        List<ActionView> actions, List<ResourceView> resources, List<CommView> communications, String reviewRef, Instant createdAt) {}
    public record Report(long emergencies, long open, long closed, long undeclared, long level1, long level2, long level3, long escalationsPending, long resourceRequests, long resourcesUnfulfilled,
        long actions, long actionsOverdue, long communicationsIssued, long communicationsPendingApproval) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    public EmergencyCoordinationService(JdbcTemplate db, Gate gate, AuditService audit) { this.db = db; this.gate = gate; this.audit = audit; }

    private static boolean sameInstant(Instant a, Instant b) { return a.truncatedTo(ChronoUnit.MICROS).equals(b.truncatedTo(ChronoUnit.MICROS)); }

    private EmergencyView view(Principal p, UUID id) {
        UUID t = p.scope().tenantId();
        var r = db.query("select e.emergency_ref,e.title,e.incident_id,e.coordinator,e.created_at,(select c.review_ref from ec_closure c where c.tenant_id=e.tenant_id and c.emergency_id=e.emergency_id) from ec_emergency e where e.tenant_id=? and e.emergency_id=?",
            (rs, n) -> new Object[] { rs.getString(1), rs.getString(2), rs.getObject(3, UUID.class), rs.getString(4), rs.getTimestamp(5).toInstant(), rs.getString(6) }, t, id);
        if (r.isEmpty()) throw new FoundationExceptions.Missing();
        Object[] o = r.getFirst();
        var levels = db.query("select q.request_id,q.response_level,q.reason_code,q.requested_by,q.created_at,d.decision,d.authority_ref,d.actor from ec_level_request q left join ec_level_decision d on d.tenant_id=q.tenant_id and d.request_id=q.request_id where q.tenant_id=? and q.emergency_id=? order by q.created_at,q.request_id",
            (rs, n) -> new LevelRequest(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getTimestamp(5).toInstant(), rs.getString(6) == null ? "PENDING" : rs.getString(6), rs.getString(7), rs.getString(8)), t, id);
        // The level in force is the latest declaration.
        var current = db.queryForList("select q.response_level from ec_level_decision d join ec_level_request q on q.tenant_id=d.tenant_id and q.request_id=d.request_id where d.tenant_id=? and q.emergency_id=? and d.decision='DECLARED' order by d.seq desc limit 1", String.class, t, id);
        var actions = db.query("select k.action_id,k.title,k.action_owner,k.due_at,e.state,e.outcome_ref,e.reason_code from ec_action k left join ec_action_event e on e.tenant_id=k.tenant_id and e.action_id=k.action_id where k.tenant_id=? and k.emergency_id=? order by k.created_at,k.action_id",
            (rs, n) -> { Instant due = rs.getTimestamp(4).toInstant(); String st = rs.getString(5); return new ActionView(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), due, st == null ? "PENDING" : st, st == null && due.isBefore(Instant.now()), rs.getString(6), rs.getString(7)); }, t, id);
        var resources = db.query("select r.resource_id,r.kind,r.quantity,r.requested_by,"
            + "case when exists(select 1 from ec_resource_event e where e.tenant_id=r.tenant_id and e.resource_id=r.resource_id and e.state='FULFILLED') then 'FULFILLED' else coalesce((select e.state from ec_resource_event e where e.tenant_id=r.tenant_id and e.resource_id=r.resource_id order by e.seq desc limit 1),'REQUESTED') end,"
            + "(select e.ref from ec_resource_event e where e.tenant_id=r.tenant_id and e.resource_id=r.resource_id and e.state='FULFILLED') from ec_resource r where r.tenant_id=? and r.emergency_id=? order by r.created_at,r.resource_id",
            (rs, n) -> new ResourceView(rs.getObject(1, UUID.class), rs.getString(2), rs.getInt(3), rs.getString(4), rs.getString(5), rs.getString(6)), t, id);
        var comms = db.query("select c.comm_id,c.audience,c.text_ref,c.author,"
            + "case when exists(select 1 from ec_communication_event e where e.tenant_id=c.tenant_id and e.comm_id=c.comm_id and e.state='ISSUED') then 'ISSUED' else coalesce((select e.state from ec_communication_event e where e.tenant_id=c.tenant_id and e.comm_id=c.comm_id order by e.seq desc limit 1),'DRAFT') end"
            + " from ec_communication c where c.tenant_id=? and c.emergency_id=? order by c.created_at,c.comm_id",
            (rs, n) -> new CommView(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5)), t, id);
        return new EmergencyView(id, (String) o[0], (String) o[1], (UUID) o[2], o[5] == null ? "OPEN" : "CLOSED", (String) o[3], current.isEmpty() ? null : current.getFirst(), levels, actions, resources, comms, (String) o[5], (Instant) o[4]);
    }

    private static void notClosed(EmergencyView v) { if (v.status().equals("CLOSED")) throw new FoundationExceptions.Conflict("INVALID_STATE_CLOSED"); }

    /** Opens an emergency, standalone or from a confirmed outbreak incident (MS-07). Opening never declares a response level. */
    @Transactional
    public EmergencyView open(Principal p, UUID emergencyId, String emergencyRef, String title, UUID incidentId) {
        gate.require(p, "EMERGENCY_OPEN", OPEN);
        Check.required(emergencyId, "emergencyId"); Check.match(emergencyRef, Check.CODE, "emergencyRef"); Check.text(title, 200, "title");
        UUID t = p.scope().tenantId();
        String ttl = title.trim();
        var prior = db.query("select emergency_ref,title,incident_id from ec_emergency where tenant_id=? and emergency_id=?", (rs, n) -> new Object[] { rs.getString(1), rs.getString(2), rs.getObject(3, UUID.class) }, t, emergencyId);
        if (!prior.isEmpty()) { Object[] o = prior.getFirst(); if (o[0].equals(emergencyRef) && o[1].equals(ttl) && Objects.equals(o[2], incidentId)) return view(p, emergencyId); throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        if (!db.queryForList("select 1 from ec_emergency where tenant_id=? and emergency_ref=?", Integer.class, t, emergencyRef).isEmpty()) throw new FoundationExceptions.Conflict("EMERGENCY_REF_EXISTS");
        if (incidentId != null) {
            var forIncident = db.queryForList("select emergency_id from ec_emergency where tenant_id=? and incident_id=?", UUID.class, t, incidentId);
            if (!forIncident.isEmpty()) return view(p, forIncident.getFirst());
            if (db.queryForList("select 1 from ob_incident i where i.tenant_id=? and i.incident_id=?", Integer.class, t, incidentId).isEmpty()) throw new FoundationExceptions.Missing();
            if (db.queryForList("select 1 from ob_state s where s.tenant_id=? and s.incident_id=? and s.state='CONFIRMED'", Integer.class, t, incidentId).isEmpty())
                throw gate.reject(p, "EMERGENCY_OPEN", "ob_incident", incidentId.toString(), "emergency_coordination", "EMERGENCY_NEEDS_CONFIRMED_INCIDENT");
        }
        db.update("insert into ec_emergency(tenant_id,emergency_id,emergency_ref,title,incident_id,coordinator) values (?,?,?,?,?,?)", t, emergencyId, emergencyRef, ttl, incidentId, p.actor());
        audit.record(p, "EMERGENCY_OPEN", "ec_emergency", emergencyId.toString(), "emergency_coordination", "OPENED");
        return view(p, emergencyId);
    }

    /** A coordinator asks for a response level (or an escalation to a higher one) with a reason. This declares nothing: it waits for the authority. */
    @Transactional
    public EmergencyView requestLevel(Principal p, UUID id, UUID requestId, String level, String reasonCode) {
        gate.require(p, "EMERGENCY_LEVEL_REQUEST", MANAGE);
        Check.required(requestId, "requestId"); Check.in(level, LEVELS, "level"); Check.match(reasonCode, Check.CODE, "reasonCode");
        EmergencyView v = view(p, id);
        UUID t = p.scope().tenantId();
        var prior = db.query("select emergency_id,response_level,reason_code from ec_level_request where tenant_id=? and request_id=?", (rs, n) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3) }, t, requestId);
        if (!prior.isEmpty()) { Object[] o = prior.getFirst(); if (o[0].equals(id) && o[1].equals(level) && o[2].equals(reasonCode)) return v; throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        notClosed(v);
        if (level.equals(v.level())) throw new FoundationExceptions.Conflict("LEVEL_UNCHANGED");
        if (v.levelRequests().stream().anyMatch(q -> q.state().equals("PENDING"))) throw new FoundationExceptions.Conflict("LEVEL_REQUEST_PENDING");
        db.update("insert into ec_level_request(tenant_id,request_id,emergency_id,response_level,reason_code,requested_by) values (?,?,?,?,?,?)", t, requestId, id, level, reasonCode, p.actor());
        audit.record(p, "EMERGENCY_LEVEL_REQUEST", "ec_emergency", id.toString(), "emergency_coordination", "REQUESTED");
        return view(p, id);
    }

    /** Declares or rejects a requested level. Only a human with the emergency authority role and step-up, never the requester. */
    @Transactional
    public EmergencyView decideLevel(Principal p, UUID id, UUID requestId, String decision, String authorityRef) {
        gate.require(p, "EMERGENCY_LEVEL_DECIDE", DECIDE);
        Check.required(requestId, "requestId"); Check.in(decision, Set.of("DECLARE", "REJECT"), "decision"); Check.match(authorityRef, Check.REF, "authorityRef");
        EmergencyView v = view(p, id);
        LevelRequest q = v.levelRequests().stream().filter(x -> x.requestId().equals(requestId)).findFirst().orElseThrow(FoundationExceptions.Missing::new);
        String target = decision.equals("DECLARE") ? "DECLARED" : "REJECTED";
        if (q.state().equals(target)) return v;
        if (!q.state().equals("PENDING")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + q.state());
        notClosed(v);
        if (p.actor().equals(q.requestedBy())) throw gate.reject(p, "EMERGENCY_LEVEL_DECIDE", "ec_emergency", id.toString(), "emergency_coordination", "REQUESTER_CANNOT_DECIDE");
        db.update("insert into ec_level_decision(tenant_id,request_id,decision,authority_ref,actor) values (?,?,?,?,?)", p.scope().tenantId(), requestId, target, authorityRef, p.actor());
        audit.record(p, "EMERGENCY_LEVEL_DECIDE", "ec_emergency", id.toString(), "emergency_coordination", target);
        return view(p, id);
    }

    @Transactional
    public EmergencyView assignAction(Principal p, UUID id, UUID actionId, String title, String actionOwner, Instant dueAt) {
        gate.require(p, "EMERGENCY_ACTION_ASSIGN", MANAGE);
        Check.required(actionId, "actionId"); Check.text(title, 200, "title"); Check.match(actionOwner, Check.OPAQUE, "actionOwner"); Check.required(dueAt, "dueAt");
        EmergencyView v = view(p, id);
        String ttl = title.trim();
        var existing = v.actions().stream().filter(k -> k.actionId().equals(actionId)).findFirst();
        if (existing.isPresent()) { var k = existing.get(); if (k.title().equals(ttl) && k.actionOwner().equals(actionOwner) && sameInstant(k.dueAt(), dueAt)) return v; throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        if (!db.queryForList("select 1 from ec_action where tenant_id=? and action_id=?", Integer.class, p.scope().tenantId(), actionId).isEmpty()) throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        notClosed(v);
        if (!dueAt.isAfter(Instant.now())) throw new IllegalArgumentException("Invalid dueAt");
        db.update("insert into ec_action(tenant_id,action_id,emergency_id,title,action_owner,due_at,created_by) values (?,?,?,?,?,?,?)", p.scope().tenantId(), actionId, id, ttl, actionOwner, Timestamp.from(dueAt.truncatedTo(ChronoUnit.MICROS)), p.actor());
        audit.record(p, "EMERGENCY_ACTION_ASSIGN", "ec_emergency", id.toString(), "emergency_coordination", "ASSIGNED");
        return view(p, id);
    }

    /** The action owner (or the coordinator) records an action as done, with a reference to the outcome. */
    @Transactional
    public EmergencyView completeAction(Principal p, UUID id, UUID actionId, String outcomeRef) {
        gate.require(p, "EMERGENCY_ACTION_COMPLETE", TASK);
        Check.required(actionId, "actionId"); Check.match(outcomeRef, Check.REF, "outcomeRef");
        EmergencyView v = view(p, id);
        ActionView k = v.actions().stream().filter(x -> x.actionId().equals(actionId)).findFirst().orElseThrow(FoundationExceptions.Missing::new);
        if (k.state().equals("DONE")) return v;
        if (k.state().equals("WAIVED")) throw new FoundationExceptions.Conflict("INVALID_STATE_WAIVED");
        notClosed(v);
        if (!p.actor().equals(k.actionOwner()) && !p.actor().equals(v.coordinator())) throw gate.reject(p, "EMERGENCY_ACTION_COMPLETE", "ec_action", actionId.toString(), "emergency_coordination", "NOT_ACTION_OWNER");
        db.update("insert into ec_action_event(tenant_id,action_id,state,outcome_ref,actor) values (?,?,'DONE',?,?)", p.scope().tenantId(), actionId, outcomeRef, p.actor());
        audit.record(p, "EMERGENCY_ACTION_COMPLETE", "ec_action", actionId.toString(), "emergency_coordination", "COMPLETED");
        return view(p, id);
    }

    /** An action that will not be done is waived explicitly, with a reason, so closing never hides it. */
    @Transactional
    public EmergencyView waiveAction(Principal p, UUID id, UUID actionId, String reasonCode) {
        gate.require(p, "EMERGENCY_ACTION_WAIVE", MANAGE);
        Check.required(actionId, "actionId"); Check.match(reasonCode, Check.CODE, "reasonCode");
        EmergencyView v = view(p, id);
        ActionView k = v.actions().stream().filter(x -> x.actionId().equals(actionId)).findFirst().orElseThrow(FoundationExceptions.Missing::new);
        if (k.state().equals("WAIVED")) return v;
        if (k.state().equals("DONE")) throw new FoundationExceptions.Conflict("INVALID_STATE_DONE");
        notClosed(v);
        db.update("insert into ec_action_event(tenant_id,action_id,state,reason_code,actor) values (?,?,'WAIVED',?,?)", p.scope().tenantId(), actionId, reasonCode, p.actor());
        audit.record(p, "EMERGENCY_ACTION_WAIVE", "ec_action", actionId.toString(), "emergency_coordination", "WAIVED");
        return view(p, id);
    }

    @Transactional
    public EmergencyView requestResource(Principal p, UUID id, UUID resourceId, String kind, int quantity) {
        gate.require(p, "EMERGENCY_RESOURCE_REQUEST", MANAGE);
        Check.required(resourceId, "resourceId"); Check.match(kind, Check.CODE, "kind");
        if (quantity < 1 || quantity > 1_000_000) throw new IllegalArgumentException("Invalid quantity");
        EmergencyView v = view(p, id);
        var existing = v.resources().stream().filter(r -> r.resourceId().equals(resourceId)).findFirst();
        if (existing.isPresent()) { var r = existing.get(); if (r.kind().equals(kind) && r.quantity() == quantity) return v; throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        if (!db.queryForList("select 1 from ec_resource where tenant_id=? and resource_id=?", Integer.class, p.scope().tenantId(), resourceId).isEmpty()) throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        notClosed(v);
        db.update("insert into ec_resource(tenant_id,resource_id,emergency_id,kind,quantity,requested_by) values (?,?,?,?,?,?)", p.scope().tenantId(), resourceId, id, kind, quantity, p.actor());
        audit.record(p, "EMERGENCY_RESOURCE_REQUEST", "ec_emergency", id.toString(), "emergency_coordination", "REQUESTED");
        return view(p, id);
    }

    /** The authority approves or rejects a resource request; never the person who made it. */
    @Transactional
    public EmergencyView decideResource(Principal p, UUID id, UUID resourceId, String decision) {
        gate.require(p, "EMERGENCY_RESOURCE_DECIDE", DECIDE);
        Check.required(resourceId, "resourceId"); Check.in(decision, Set.of("APPROVE", "REJECT"), "decision");
        EmergencyView v = view(p, id);
        ResourceView r = v.resources().stream().filter(x -> x.resourceId().equals(resourceId)).findFirst().orElseThrow(FoundationExceptions.Missing::new);
        String target = decision.equals("APPROVE") ? "APPROVED" : "REJECTED";
        if (r.state().equals(target)) return v;
        if (!r.state().equals("REQUESTED")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + r.state());
        notClosed(v);
        if (p.actor().equals(r.requestedBy())) throw gate.reject(p, "EMERGENCY_RESOURCE_DECIDE", "ec_resource", resourceId.toString(), "emergency_coordination", "REQUESTER_CANNOT_DECIDE");
        db.update("insert into ec_resource_event(tenant_id,resource_id,state,actor) values (?,?,?,?)", p.scope().tenantId(), resourceId, target, p.actor());
        audit.record(p, "EMERGENCY_RESOURCE_DECIDE", "ec_resource", resourceId.toString(), "emergency_coordination", target);
        return view(p, id);
    }

    /** Fulfilment is recorded by a coordinator other than the requester, only for an approved request, with a reference to the delivery. */
    @Transactional
    public EmergencyView fulfilResource(Principal p, UUID id, UUID resourceId, String fulfilmentRef) {
        gate.require(p, "EMERGENCY_RESOURCE_FULFIL", MANAGE);
        Check.required(resourceId, "resourceId"); Check.match(fulfilmentRef, Check.REF, "fulfilmentRef");
        EmergencyView v = view(p, id);
        ResourceView r = v.resources().stream().filter(x -> x.resourceId().equals(resourceId)).findFirst().orElseThrow(FoundationExceptions.Missing::new);
        if (r.state().equals("FULFILLED")) return v;
        notClosed(v);
        if (!r.state().equals("APPROVED")) throw gate.reject(p, "EMERGENCY_RESOURCE_FULFIL", "ec_resource", resourceId.toString(), "emergency_coordination", "RESOURCE_NOT_APPROVED");
        if (p.actor().equals(r.requestedBy())) throw gate.reject(p, "EMERGENCY_RESOURCE_FULFIL", "ec_resource", resourceId.toString(), "emergency_coordination", "REQUESTER_CANNOT_FULFIL");
        db.update("insert into ec_resource_event(tenant_id,resource_id,state,ref,actor) values (?,?,'FULFILLED',?,?)", p.scope().tenantId(), resourceId, fulfilmentRef, p.actor());
        audit.record(p, "EMERGENCY_RESOURCE_FULFIL", "ec_resource", resourceId.toString(), "emergency_coordination", "FULFILLED");
        return view(p, id);
    }

    /** Drafts an official communication: an audience and a reference to the text. A draft is not official. */
    @Transactional
    public EmergencyView draftCommunication(Principal p, UUID id, UUID commId, String audience, String textRef) {
        gate.require(p, "EMERGENCY_COMM_DRAFT", MANAGE);
        Check.required(commId, "commId"); Check.match(audience, Check.CODE, "audience"); Check.match(textRef, Check.REF, "textRef");
        EmergencyView v = view(p, id);
        var existing = v.communications().stream().filter(c -> c.commId().equals(commId)).findFirst();
        if (existing.isPresent()) { var c = existing.get(); if (c.audience().equals(audience) && c.textRef().equals(textRef)) return v; throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        if (!db.queryForList("select 1 from ec_communication where tenant_id=? and comm_id=?", Integer.class, p.scope().tenantId(), commId).isEmpty()) throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        notClosed(v);
        db.update("insert into ec_communication(tenant_id,comm_id,emergency_id,audience,text_ref,author) values (?,?,?,?,?,?)", p.scope().tenantId(), commId, id, audience, textRef, p.actor());
        audit.record(p, "EMERGENCY_COMM_DRAFT", "ec_emergency", id.toString(), "emergency_coordination", "DRAFTED");
        return view(p, id);
    }

    /** A communications reviewer other than the author approves or rejects the draft. */
    @Transactional
    public EmergencyView approveCommunication(Principal p, UUID id, UUID commId, String decision) {
        gate.require(p, "EMERGENCY_COMM_APPROVE", APPROVE);
        Check.required(commId, "commId"); Check.in(decision, Set.of("APPROVE", "REJECT"), "decision");
        EmergencyView v = view(p, id);
        CommView c = v.communications().stream().filter(x -> x.commId().equals(commId)).findFirst().orElseThrow(FoundationExceptions.Missing::new);
        String target = decision.equals("APPROVE") ? "APPROVED" : "REJECTED";
        if (c.state().equals(target)) return v;
        if (!c.state().equals("DRAFT")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + c.state());
        notClosed(v);
        if (p.actor().equals(c.author())) throw gate.reject(p, "EMERGENCY_COMM_APPROVE", "ec_communication", commId.toString(), "emergency_coordination", "AUTHOR_CANNOT_APPROVE");
        db.update("insert into ec_communication_event(tenant_id,comm_id,state,actor) values (?,?,?,?)", p.scope().tenantId(), commId, target, p.actor());
        audit.record(p, "EMERGENCY_COMM_APPROVE", "ec_communication", commId.toString(), "emergency_coordination", target);
        return view(p, id);
    }

    /** Records an approved communication as issued. An unapproved communication cannot be recorded as official. */
    @Transactional
    public EmergencyView issueCommunication(Principal p, UUID id, UUID commId) {
        gate.require(p, "EMERGENCY_COMM_ISSUE", MANAGE);
        Check.required(commId, "commId");
        EmergencyView v = view(p, id);
        CommView c = v.communications().stream().filter(x -> x.commId().equals(commId)).findFirst().orElseThrow(FoundationExceptions.Missing::new);
        if (c.state().equals("ISSUED")) return v;
        notClosed(v);
        if (!c.state().equals("APPROVED")) throw gate.reject(p, "EMERGENCY_COMM_ISSUE", "ec_communication", commId.toString(), "emergency_coordination", "COMMUNICATION_NOT_APPROVED");
        db.update("insert into ec_communication_event(tenant_id,comm_id,state,actor) values (?,?,'ISSUED',?)", p.scope().tenantId(), commId, p.actor());
        audit.record(p, "EMERGENCY_COMM_ISSUE", "ec_communication", commId.toString(), "emergency_coordination", "ISSUED");
        return view(p, id);
    }

    /** Closes the emergency after review: every action done or waived, and a reviewer (authority, step-up) other than the coordinator. */
    @Transactional
    public EmergencyView close(Principal p, UUID id, String reviewRef) {
        gate.require(p, "EMERGENCY_CLOSE", DECIDE);
        Check.match(reviewRef, Check.REF, "reviewRef");
        EmergencyView v = view(p, id);
        if (v.status().equals("CLOSED")) return v;
        if (p.actor().equals(v.coordinator())) throw gate.reject(p, "EMERGENCY_CLOSE", "ec_emergency", id.toString(), "emergency_coordination", "REVIEWER_IS_COORDINATOR");
        if (v.actions().stream().anyMatch(k -> k.state().equals("PENDING"))) throw gate.reject(p, "EMERGENCY_CLOSE", "ec_emergency", id.toString(), "emergency_coordination", "OPEN_ACTIONS_REMAIN");
        db.update("insert into ec_closure(tenant_id,emergency_id,review_ref,actor) values (?,?,?,?)", p.scope().tenantId(), id, reviewRef, p.actor());
        audit.record(p, "EMERGENCY_CLOSE", "ec_emergency", id.toString(), "emergency_coordination", "CLOSED");
        return view(p, id);
    }

    @Transactional(readOnly = true)
    public EmergencyView detail(Principal p, UUID id) { gate.require(p, "EMERGENCY_READ", READ); return view(p, id); }

    /** Every row, read page by page (reports and in-process callers); the web reads emergenciesPage. */
    @Transactional(readOnly = true)
    public List<EmergencyView> emergencies(Principal p) { return Keyset.all((c, n) -> emergenciesPage(p, c, n)); }

    @Transactional(readOnly = true)
    public Keyset.Page<EmergencyView> emergenciesPage(Principal p, String cursor, Integer limit) {
        gate.require(p, "EMERGENCY_LIST", READ);
        return Keyset.ofIds(db, "ec_emergency", "emergency_id", "created_at", "", p.scope().tenantId(), new Object[0], cursor, limit, i -> view(p, i));
    }

    /** Open emergencies by level, unfulfilled resource requests, overdue actions and communications issued versus waiting for approval. Closed emergencies count only in the totals. */
    @Transactional(readOnly = true)
    public Report report(Principal p) {
        gate.require(p, "EMERGENCY_REPORT", READ);
        UUID t = p.scope().tenantId();
        // Counted by the database: the register can hold far more emergencies than may be read one by one. "o" = the emergency is still open.
        String open = "not exists(select 1 from ec_closure c where c.tenant_id=e.tenant_id and c.emergency_id=e.emergency_id) as o";
        long[] l = db.queryForObject("select count(*),count(*) filter (where o),count(*) filter (where o and lv='LEVEL_1'),count(*) filter (where o and lv='LEVEL_2'),count(*) filter (where o and lv='LEVEL_3') from (select " + open
            + ",(select q.response_level from ec_level_decision d join ec_level_request q on q.tenant_id=d.tenant_id and q.request_id=d.request_id where d.tenant_id=e.tenant_id and q.emergency_id=e.emergency_id and d.decision='DECLARED' order by d.seq desc limit 1) as lv from ec_emergency e where e.tenant_id=?) x",
            (rs, n) -> new long[] { rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4), rs.getLong(5) }, t);
        long pending = db.queryForObject("select count(*) filter (where o) from (select " + open + " from ec_level_request q join ec_emergency e on e.tenant_id=q.tenant_id and e.emergency_id=q.emergency_id where q.tenant_id=? and not exists(select 1 from ec_level_decision d where d.tenant_id=q.tenant_id and d.request_id=q.request_id)) x", Long.class, t);
        long[] r = db.queryForObject("select count(*),count(*) filter (where o and waiting) from (select " + open + ",not exists(select 1 from ec_resource_event v where v.tenant_id=r.tenant_id and v.resource_id=r.resource_id and v.state='FULFILLED')"
            + " and coalesce((select v.state from ec_resource_event v where v.tenant_id=r.tenant_id and v.resource_id=r.resource_id order by v.seq desc limit 1),'REQUESTED') in ('REQUESTED','APPROVED') as waiting"
            + " from ec_resource r join ec_emergency e on e.tenant_id=r.tenant_id and e.emergency_id=r.emergency_id where r.tenant_id=?) x", (rs, n) -> new long[] { rs.getLong(1), rs.getLong(2) }, t);
        long[] a = db.queryForObject("select count(*),count(*) filter (where o and late) from (select " + open + ",k.due_at<now() and not exists(select 1 from ec_action_event v where v.tenant_id=k.tenant_id and v.action_id=k.action_id) as late"
            + " from ec_action k join ec_emergency e on e.tenant_id=k.tenant_id and e.emergency_id=k.emergency_id where k.tenant_id=?) x", (rs, n) -> new long[] { rs.getLong(1), rs.getLong(2) }, t);
        long[] c = db.queryForObject("select count(*) filter (where issued),count(*) filter (where o and draft) from (select " + open + ",exists(select 1 from ec_communication_event v where v.tenant_id=m.tenant_id and v.comm_id=m.comm_id and v.state='ISSUED') as issued,"
            + "not exists(select 1 from ec_communication_event v where v.tenant_id=m.tenant_id and v.comm_id=m.comm_id) as draft from ec_communication m join ec_emergency e on e.tenant_id=m.tenant_id and e.emergency_id=m.emergency_id where m.tenant_id=?) x",
            (rs, n) -> new long[] { rs.getLong(1), rs.getLong(2) }, t);
        return new Report(l[0], l[1], l[0] - l[1], l[1] - l[2] - l[3] - l[4], l[2], l[3], l[4], pending, r[0], r[1], a[0], a[1], c[0], c[1]);
    }
}

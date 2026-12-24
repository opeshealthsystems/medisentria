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
 * MS-07 outbreak investigation and response. An incident is opened only from an MS-06 threshold signal that a person sent to investigation. State (OPEN, INVESTIGATING, CONFIRMED or
 * RULED_OUT, CLOSED), the commander and task completion are derived from append-only events. Invariants: an outbreak is never confirmed without a government reviewer who is not the
 * commander, with step-up, a protocol reference and at least one linked case; incident ownership changes only when the receiving commander acknowledges a transfer; closing needs
 * every response task complete and a review by someone other than the commander. The protocol must be in the
 * versioned protocol register: the newest approved version for the incident's condition governs, and the decision records that exact version.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class OutbreakResponseService {
    static final Set<String> PURPOSE = Set.of("outbreak_response");
    public static final Gate.Requirement OPEN = Gate.Requirement.of(Set.of("incident_commander", "district_officer"), PURPOSE, false);
    public static final Gate.Requirement MANAGE = Gate.Requirement.of(Set.of("incident_commander"), PURPOSE, false);
    public static final Gate.Requirement TASK = Gate.Requirement.of(Set.of("incident_commander", "district_officer"), PURPOSE, false);
    public static final Gate.Requirement DECIDE = Gate.Requirement.of(Set.of("government_reviewer"), PURPOSE, true);
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("incident_commander", "district_officer", "government_reviewer"), PURPOSE, false);
    public static final Gate.Requirement PROTOCOL_PROPOSE = Gate.Requirement.of(Set.of("incident_commander", "district_officer", "government_reviewer"), PURPOSE, false);
    public static final Gate.Requirement PROTOCOL_DECIDE = Gate.Requirement.of(Set.of("government_reviewer"), PURPOSE, true);

    public record ProtocolCommand(UUID protocolId, String protocolRef, String conditionCode, String title, String steps) {}
    /** {@code inForce}: approved and no newer version of the same reference is approved. */
    public record ProtocolView(UUID protocolId, String protocolRef, int version, String conditionCode, String title, String steps, String proposedBy, String state, String decidedBy, String approvalRef, boolean inForce, Instant createdAt) {}

    public record Link(String ref, Instant at) {}
    public record TaskView(UUID taskId, String title, String actionOwner, Instant dueAt, boolean done, boolean overdue, String outcomeRef, Instant doneAt) {}
    public record IncidentView(UUID incidentId, String incidentRef, UUID signalRef, String conditionCode, String status, String commander, UUID pendingTransferId, String pendingTransferTo,
        String protocolRef, String reviewRef, List<Link> caseRefs, List<Link> sampleRefs, List<TaskView> tasks, Instant createdAt, Integer protocolVersion) {}
    public record Report(long incidents, long openIncidents, long investigating, long confirmed, long ruledOut, long closed, long noActionYet, long tasks, long tasksDone, long tasksOverdue, double meanHoursToFirstAction) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    public OutbreakResponseService(JdbcTemplate db, Gate gate, AuditService audit) { this.db = db; this.gate = gate; this.audit = audit; }

    private static final String STATE = "coalesce((select s.state from ob_state s where s.tenant_id=i.tenant_id and s.incident_id=i.incident_id order by s.seq desc limit 1),'OPEN')";
    private static final String COMMANDER = "coalesce((select tr.to_commander from ob_transfer_ack a join ob_transfer tr on tr.tenant_id=a.tenant_id and tr.transfer_id=a.transfer_id where a.tenant_id=i.tenant_id and tr.incident_id=i.incident_id and not exists(select 1 from ob_transfer_cancel x where x.tenant_id=tr.tenant_id and x.transfer_id=tr.transfer_id) order by a.seq desc limit 1), i.commander)";

    private IncidentView view(Principal p, UUID id) {
        UUID t = p.scope().tenantId();
        var r = db.query("select i.incident_ref,i.evaluation_id,i.condition_code," + STATE + " as st," + COMMANDER + " as cmd,i.created_at,"
            + "(select s.protocol_ref from ob_state s where s.tenant_id=i.tenant_id and s.incident_id=i.incident_id and s.protocol_ref is not null order by s.seq desc limit 1) as proto,"
            + "(select s.review_ref from ob_state s where s.tenant_id=i.tenant_id and s.incident_id=i.incident_id and s.review_ref is not null order by s.seq desc limit 1) as rev,"
            + "(select pr.version from ob_state s join ob_protocol pr on pr.tenant_id=s.tenant_id and pr.protocol_id=s.protocol_id where s.tenant_id=i.tenant_id and s.incident_id=i.incident_id and s.protocol_id is not null order by s.seq desc limit 1) as pv"
            + " from ob_incident i where i.tenant_id=? and i.incident_id=?",
            (rs, n) -> new Object[] { rs.getString(1), rs.getObject(2, UUID.class), rs.getString(3), rs.getString("st"), rs.getString("cmd"), rs.getTimestamp(6).toInstant(), rs.getString("proto"), rs.getString("rev"), rs.getObject("pv") }, t, id);
        if (r.isEmpty()) throw new FoundationExceptions.Missing();
        Object[] o = r.getFirst();
        var pending = db.query("select tr.transfer_id,tr.to_commander from ob_transfer tr where tr.tenant_id=? and tr.incident_id=? and not exists(select 1 from ob_transfer_ack a where a.tenant_id=tr.tenant_id and a.transfer_id=tr.transfer_id) and not exists(select 1 from ob_transfer_cancel x where x.tenant_id=tr.tenant_id and x.transfer_id=tr.transfer_id) order by tr.created_at desc limit 1",
            (rs, n) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2) }, t, id);
        var tasks = db.query("select k.task_id,k.title,k.action_owner,k.due_at,d.outcome_ref,d.occurred_at from ob_task k left join ob_task_done d on d.tenant_id=k.tenant_id and d.task_id=k.task_id where k.tenant_id=? and k.incident_id=? order by k.created_at,k.task_id",
            (rs, n) -> { Instant due = rs.getTimestamp(4).toInstant(); boolean done = rs.getString(5) != null; return new TaskView(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), due, done, !done && due.isBefore(Instant.now()), rs.getString(5), done ? rs.getTimestamp(6).toInstant() : null); }, t, id);
        return new IncidentView(id, (String) o[0], (UUID) o[1], (String) o[2], (String) o[3], (String) o[4], pending.isEmpty() ? null : (UUID) pending.getFirst()[0], pending.isEmpty() ? null : (String) pending.getFirst()[1],
            (String) o[6], (String) o[7], links(t, id, "CASE"), links(t, id, "SAMPLE"), tasks, (Instant) o[5], (Integer) o[8]);
    }

    private List<Link> links(UUID t, UUID id, String kind) {
        return db.query("select link_ref,occurred_at from ob_link where tenant_id=? and incident_id=? and link_kind=? order by seq", (rs, n) -> new Link(rs.getString(1), rs.getTimestamp(2).toInstant()), t, id, kind);
    }

    private static boolean sameInstant(Instant a, Instant b) { return a.truncatedTo(ChronoUnit.MICROS).equals(b.truncatedTo(ChronoUnit.MICROS)); }

    /** Opens an incident from an MS-06 signal that exceeded its threshold and was reviewed INVESTIGATE. One incident per signal; a repeat returns the stored incident. */
    @Transactional
    public IncidentView open(Principal p, UUID incidentId, String incidentRef, UUID evaluationId, String commander) {
        gate.require(p, "OUTBREAK_INCIDENT_OPEN", OPEN);
        Check.required(incidentId, "incidentId"); Check.match(incidentRef, Check.CODE, "incidentRef"); Check.required(evaluationId, "signalRef"); Check.match(commander, Check.OPAQUE, "commander");
        UUID t = p.scope().tenantId();
        var prior = db.query("select incident_ref,evaluation_id,commander from ob_incident where tenant_id=? and incident_id=?", (rs, n) -> new Object[] { rs.getString(1), rs.getObject(2, UUID.class), rs.getString(3) }, t, incidentId);
        if (!prior.isEmpty()) { Object[] o = prior.getFirst(); if (o[0].equals(incidentRef) && o[1].equals(evaluationId) && o[2].equals(commander)) return view(p, incidentId); throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        var forSignal = db.queryForList("select incident_id from ob_incident where tenant_id=? and evaluation_id=?", UUID.class, t, evaluationId);
        if (!forSignal.isEmpty()) return view(p, forSignal.getFirst());
        if (!db.queryForList("select 1 from ob_incident where tenant_id=? and incident_ref=?", Integer.class, t, incidentRef).isEmpty()) throw new FoundationExceptions.Conflict("INCIDENT_REF_EXISTS");
        var ev = db.query("select e.outcome,(select r.decision from od_review r where r.tenant_id=e.tenant_id and r.evaluation_id=e.evaluation_id) as rv,th.condition_code from od_evaluation e join od_threshold th on th.tenant_id=e.tenant_id and th.threshold_id=e.threshold_id where e.tenant_id=? and e.evaluation_id=?",
            (rs, n) -> new String[] { rs.getString(1), rs.getString(2), rs.getString(3) }, t, evaluationId);
        if (ev.isEmpty()) throw new FoundationExceptions.Missing();
        if (!"THRESHOLD_EXCEEDED".equals(ev.getFirst()[0]) || !"INVESTIGATE".equals(ev.getFirst()[1])) throw gate.reject(p, "OUTBREAK_INCIDENT_OPEN", "od_evaluation", evaluationId.toString(), "outbreak_response", "INCIDENT_NEEDS_REVIEWED_SIGNAL");
        db.update("insert into ob_incident(tenant_id,incident_id,incident_ref,evaluation_id,condition_code,commander,opened_by) values (?,?,?,?,?,?,?)", t, incidentId, incidentRef, evaluationId, ev.getFirst()[2], commander, p.actor());
        audit.record(p, "OUTBREAK_INCIDENT_OPEN", "ob_incident", incidentId.toString(), "outbreak_response", "OPENED");
        return view(p, incidentId);
    }

    /** The incident, after checking the caller is its current commander. */
    private IncidentView asCommander(Principal p, String action, UUID id) {
        IncidentView v = view(p, id);
        if (!p.actor().equals(v.commander())) throw gate.reject(p, action, "ob_incident", id.toString(), "outbreak_response", "NOT_INCIDENT_COMMANDER");
        return v;
    }

    private static void notClosed(IncidentView v) { if (v.status().equals("CLOSED") || v.status().equals("RULED_OUT")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + v.status()); }

    @Transactional
    public IncidentView investigate(Principal p, UUID id) {
        gate.require(p, "OUTBREAK_INCIDENT_INVESTIGATE", MANAGE);
        IncidentView v = asCommander(p, "OUTBREAK_INCIDENT_INVESTIGATE", id);
        if (v.status().equals("INVESTIGATING")) return v;
        if (!v.status().equals("OPEN")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + v.status());
        db.update("insert into ob_state(tenant_id,incident_id,state,actor) values (?,?,'INVESTIGATING',?)", p.scope().tenantId(), id, p.actor());
        audit.record(p, "OUTBREAK_INCIDENT_INVESTIGATE", "ob_incident", id.toString(), "outbreak_response", "INVESTIGATING");
        return view(p, id);
    }

    /** Attaches an episode (case) to the incident. The episode must exist in this tenant and be for the same condition. Replays are no-ops. */
    @Transactional
    public IncidentView linkCase(Principal p, UUID id, UUID episodeId) {
        gate.require(p, "OUTBREAK_INCIDENT_LINK", MANAGE);
        Check.required(episodeId, "episodeId");
        IncidentView v = asCommander(p, "OUTBREAK_INCIDENT_LINK", id);
        UUID t = p.scope().tenantId();
        if (v.caseRefs().stream().anyMatch(l -> l.ref().equals(episodeId.toString()))) return v;
        notClosed(v);
        var cond = db.queryForList("select condition_code from disease_episode where tenant_id=? and episode_id=?", String.class, t, episodeId);
        if (cond.isEmpty()) throw new FoundationExceptions.Missing();
        if (!cond.getFirst().equals(v.conditionCode())) throw gate.reject(p, "OUTBREAK_INCIDENT_LINK", "ob_incident", id.toString(), "outbreak_response", "CASE_CONDITION_MISMATCH");
        db.update("insert into ob_link(tenant_id,incident_id,link_kind,link_ref,actor) values (?,?,'CASE',?,?)", t, id, episodeId.toString(), p.actor());
        audit.record(p, "OUTBREAK_INCIDENT_LINK", "ob_incident", id.toString(), "outbreak_response", "LINKED");
        return view(p, id);
    }

    /** Attaches a laboratory sample reference (an opaque reference; laboratory data stays in its own module). */
    @Transactional
    public IncidentView linkSample(Principal p, UUID id, String sampleRef) {
        gate.require(p, "OUTBREAK_INCIDENT_LINK", MANAGE);
        Check.match(sampleRef, Check.REF, "sampleRef");
        IncidentView v = asCommander(p, "OUTBREAK_INCIDENT_LINK", id);
        if (v.sampleRefs().stream().anyMatch(l -> l.ref().equals(sampleRef))) return v;
        notClosed(v);
        db.update("insert into ob_link(tenant_id,incident_id,link_kind,link_ref,actor) values (?,?,'SAMPLE',?,?)", p.scope().tenantId(), id, sampleRef, p.actor());
        audit.record(p, "OUTBREAK_INCIDENT_LINK", "ob_incident", id.toString(), "outbreak_response", "LINKED");
        return view(p, id);
    }

    @Transactional
    public IncidentView assignTask(Principal p, UUID id, UUID taskId, String title, String actionOwner, Instant dueAt) {
        gate.require(p, "OUTBREAK_TASK_ASSIGN", MANAGE);
        Check.required(taskId, "taskId"); Check.text(title, 200, "title"); Check.match(actionOwner, Check.OPAQUE, "actionOwner"); Check.required(dueAt, "dueAt");
        IncidentView v = asCommander(p, "OUTBREAK_TASK_ASSIGN", id);
        String ttl = title.trim();
        var existing = v.tasks().stream().filter(k -> k.taskId().equals(taskId)).findFirst();
        if (existing.isPresent()) { var k = existing.get(); if (k.title().equals(ttl) && k.actionOwner().equals(actionOwner) && sameInstant(k.dueAt(), dueAt)) return v; throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        if (!db.queryForList("select 1 from ob_task where tenant_id=? and task_id=?", Integer.class, p.scope().tenantId(), taskId).isEmpty()) throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        notClosed(v);
        if (!dueAt.isAfter(Instant.now())) throw new IllegalArgumentException("Invalid dueAt");
        db.update("insert into ob_task(tenant_id,task_id,incident_id,title,action_owner,due_at,created_by) values (?,?,?,?,?,?,?)", p.scope().tenantId(), taskId, id, ttl, actionOwner, Timestamp.from(dueAt.truncatedTo(ChronoUnit.MICROS)), p.actor());
        audit.record(p, "OUTBREAK_TASK_ASSIGN", "ob_incident", id.toString(), "outbreak_response", "ASSIGNED");
        return view(p, id);
    }

    /** The action owner (or the commander) records a task as complete, with a reference to the outcome. */
    @Transactional
    public IncidentView completeTask(Principal p, UUID id, UUID taskId, String outcomeRef) {
        gate.require(p, "OUTBREAK_TASK_COMPLETE", TASK);
        Check.required(taskId, "taskId"); Check.match(outcomeRef, Check.REF, "outcomeRef");
        IncidentView v = view(p, id);
        TaskView k = v.tasks().stream().filter(x -> x.taskId().equals(taskId)).findFirst().orElseThrow(FoundationExceptions.Missing::new);
        if (k.done()) return v;
        if (!p.actor().equals(k.actionOwner()) && !p.actor().equals(v.commander())) throw gate.reject(p, "OUTBREAK_TASK_COMPLETE", "ob_task", taskId.toString(), "outbreak_response", "NOT_TASK_OWNER");
        db.update("insert into ob_task_done(tenant_id,task_id,outcome_ref,actor) values (?,?,?,?)", p.scope().tenantId(), taskId, outcomeRef, p.actor());
        audit.record(p, "OUTBREAK_TASK_COMPLETE", "ob_task", taskId.toString(), "outbreak_response", "COMPLETED");
        return view(p, id);
    }

    /** The current commander proposes handing the incident to another commander. Nothing changes until that person acknowledges. */
    @Transactional
    public IncidentView requestTransfer(Principal p, UUID id, UUID transferId, String toCommander, String reasonCode) {
        gate.require(p, "OUTBREAK_TRANSFER_REQUEST", MANAGE);
        Check.required(transferId, "transferId"); Check.match(toCommander, Check.OPAQUE, "toCommander"); Check.match(reasonCode, Check.CODE, "reasonCode");
        IncidentView v = asCommander(p, "OUTBREAK_TRANSFER_REQUEST", id);
        UUID t = p.scope().tenantId();
        var prior = db.query("select incident_id,to_commander,reason_code from ob_transfer where tenant_id=? and transfer_id=?", (rs, n) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3) }, t, transferId);
        if (!prior.isEmpty()) { Object[] o = prior.getFirst(); if (o[0].equals(id) && o[1].equals(toCommander) && o[2].equals(reasonCode)) return v; throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        notClosed(v);
        if (toCommander.equals(v.commander())) throw gate.reject(p, "OUTBREAK_TRANSFER_REQUEST", "ob_incident", id.toString(), "outbreak_response", "TRANSFER_TO_SELF");
        if (v.pendingTransferId() != null) throw new FoundationExceptions.Conflict("TRANSFER_PENDING");
        db.update("insert into ob_transfer(tenant_id,transfer_id,incident_id,from_commander,to_commander,reason_code,actor) values (?,?,?,?,?,?,?)", t, transferId, id, v.commander(), toCommander, reasonCode, p.actor());
        audit.record(p, "OUTBREAK_TRANSFER_REQUEST", "ob_incident", id.toString(), "outbreak_response", "REQUESTED");
        return view(p, id);
    }

    /** Only the named receiving commander can acknowledge; that receipt is what moves ownership. */
    @Transactional
    public IncidentView acknowledgeTransfer(Principal p, UUID id, UUID transferId) {
        gate.require(p, "OUTBREAK_TRANSFER_ACK", MANAGE);
        Check.required(transferId, "transferId");
        UUID t = p.scope().tenantId();
        view(p, id);
        lockTransfer(t, transferId);
        var tr = db.query("select tr.to_commander,exists(select 1 from ob_transfer_ack a where a.tenant_id=tr.tenant_id and a.transfer_id=tr.transfer_id),exists(select 1 from ob_transfer_cancel x where x.tenant_id=tr.tenant_id and x.transfer_id=tr.transfer_id) from ob_transfer tr where tr.tenant_id=? and tr.transfer_id=? and tr.incident_id=?",
            (rs, n) -> new Object[] { rs.getString(1), rs.getBoolean(2), rs.getBoolean(3) }, t, transferId, id);
        if (tr.isEmpty()) throw new FoundationExceptions.Missing();
        if (Boolean.TRUE.equals(tr.getFirst()[2])) throw new FoundationExceptions.Conflict("TRANSFER_CANCELLED");
        if (!p.actor().equals(tr.getFirst()[0])) throw gate.reject(p, "OUTBREAK_TRANSFER_ACK", "ob_incident", id.toString(), "outbreak_response", "NOT_RECEIVING_COMMANDER");
        if (Boolean.TRUE.equals(tr.getFirst()[1])) return view(p, id);
        db.update("insert into ob_transfer_ack(tenant_id,transfer_id,actor) values (?,?,?)", t, transferId, p.actor());
        audit.record(p, "OUTBREAK_TRANSFER_ACK", "ob_incident", id.toString(), "outbreak_response", "ACKNOWLEDGED");
        return view(p, id);
    }

    /** Serialises the terminal events of one handover (acknowledgement, withdrawal): both take this lock and re-read state under it, so exactly one can win. */
    private void lockTransfer(UUID tenant, UUID transferId) { db.queryForObject("select pg_advisory_xact_lock(hashtextextended(?,0))::text", String.class, "ob_transfer:" + tenant + ":" + transferId); }

    /** The sending commander withdraws a handover that has not been acknowledged; ownership never moved, and a cancelled handover can no longer be acknowledged. Replay-safe. */
    @Transactional
    public IncidentView cancelTransfer(Principal p, UUID id, UUID transferId, String reasonCode) {
        gate.require(p, "OUTBREAK_TRANSFER_CANCEL", MANAGE);
        Check.required(transferId, "transferId"); Check.match(reasonCode, Check.CODE, "reasonCode");
        UUID t = p.scope().tenantId();
        view(p, id);
        lockTransfer(t, transferId);
        var tr = db.query("select tr.from_commander,exists(select 1 from ob_transfer_ack a where a.tenant_id=tr.tenant_id and a.transfer_id=tr.transfer_id),(select x.reason_code from ob_transfer_cancel x where x.tenant_id=tr.tenant_id and x.transfer_id=tr.transfer_id) from ob_transfer tr where tr.tenant_id=? and tr.transfer_id=? and tr.incident_id=?",
            (rs, n) -> new Object[] { rs.getString(1), rs.getBoolean(2), rs.getString(3) }, t, transferId, id);
        if (tr.isEmpty()) throw new FoundationExceptions.Missing();
        Object[] o = tr.getFirst();
        if (!p.actor().equals(o[0])) throw gate.reject(p, "OUTBREAK_TRANSFER_CANCEL", "ob_incident", id.toString(), "outbreak_response", "NOT_SENDING_COMMANDER");
        if (o[2] != null) { if (o[2].equals(reasonCode)) return view(p, id); throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        if (Boolean.TRUE.equals(o[1])) throw new FoundationExceptions.Conflict("TRANSFER_ALREADY_ACKNOWLEDGED");
        db.update("insert into ob_transfer_cancel(tenant_id,transfer_id,reason_code,actor) values (?,?,?,?)", t, transferId, reasonCode, p.actor());
        audit.record(p, "OUTBREAK_TRANSFER_CANCEL", "ob_incident", id.toString(), "outbreak_response", "CANCELLED");
        return view(p, id);
    }

    /** A government reviewer other than the commander confirms or rules out the outbreak under a protocol reference. Requires step-up. */
    @Transactional
    public IncidentView decide(Principal p, UUID id, String decision, String protocolRef) {
        gate.require(p, "OUTBREAK_INCIDENT_DECIDE", DECIDE);
        Check.in(decision, Set.of("CONFIRM", "RULE_OUT"), "decision"); Check.match(protocolRef, Check.REF, "protocolRef");
        IncidentView v = view(p, id);
        String target = decision.equals("CONFIRM") ? "CONFIRMED" : "RULED_OUT";
        if (v.status().equals(target)) return v;
        if (!v.status().equals("INVESTIGATING")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + v.status());
        if (p.actor().equals(v.commander())) throw gate.reject(p, "OUTBREAK_INCIDENT_DECIDE", "ob_incident", id.toString(), "outbreak_response", "CONFIRMER_IS_COMMANDER");
        if (target.equals("CONFIRMED") && v.caseRefs().isEmpty()) throw gate.reject(p, "OUTBREAK_INCIDENT_DECIDE", "ob_incident", id.toString(), "outbreak_response", "NO_LINKED_CASES");
        var inForce = db.queryForList("select x.protocol_id from (" + PROTOCOL_SELECT + ") x where x.tenant_id=? and x.protocol_ref=? and x.condition_code=? and x.in_force", UUID.class, p.scope().tenantId(), protocolRef, v.conditionCode());
        if (inForce.isEmpty()) throw gate.reject(p, "OUTBREAK_INCIDENT_DECIDE", "ob_incident", id.toString(), "outbreak_response", "PROTOCOL_NOT_APPROVED");
        db.update("insert into ob_state(tenant_id,incident_id,state,protocol_ref,protocol_id,actor) values (?,?,?,?,?,?)", p.scope().tenantId(), id, target, protocolRef, inForce.getFirst(), p.actor());
        audit.record(p, "OUTBREAK_INCIDENT_DECIDE", "ob_incident", id.toString(), "outbreak_response", target);
        return view(p, id);
    }

    // ---------- protocol register ----------
    private static final String P_STATE = "coalesce((select e.state from ob_protocol_event e where e.tenant_id=pr.tenant_id and e.protocol_id=pr.protocol_id),'PROPOSED')";
    private static final String PROTOCOL_SELECT = "select pr.tenant_id,pr.protocol_id,pr.protocol_ref,pr.version,pr.condition_code,pr.title,pr.steps,pr.proposed_by,pr.created_at," + P_STATE + " as state,"
        + "(select e.actor from ob_protocol_event e where e.tenant_id=pr.tenant_id and e.protocol_id=pr.protocol_id) as decided_by,"
        + "(select e.approval_ref from ob_protocol_event e where e.tenant_id=pr.tenant_id and e.protocol_id=pr.protocol_id) as approval_ref,"
        + "(" + P_STATE + "='APPROVED' and not exists(select 1 from ob_protocol n join ob_protocol_event ne on ne.tenant_id=n.tenant_id and ne.protocol_id=n.protocol_id and ne.state='APPROVED'"
        + " where n.tenant_id=pr.tenant_id and n.protocol_ref=pr.protocol_ref and n.version>pr.version)) as in_force from ob_protocol pr";
    private static final org.springframework.jdbc.core.RowMapper<ProtocolView> P_MAP = (rs, n) -> new ProtocolView(rs.getObject("protocol_id", UUID.class), rs.getString("protocol_ref"), rs.getInt("version"),
        rs.getString("condition_code"), rs.getString("title"), rs.getString("steps"), rs.getString("proposed_by"), rs.getString("state"), rs.getString("decided_by"), rs.getString("approval_ref"),
        rs.getBoolean("in_force"), rs.getTimestamp("created_at").toInstant());
    private ProtocolView protocol(UUID t, UUID id) {
        var r = db.query("select * from (" + PROTOCOL_SELECT + ") x where x.tenant_id=? and x.protocol_id=?", P_MAP, t, id);
        if (r.isEmpty()) throw new FoundationExceptions.Missing();
        return r.getFirst();
    }

    /** Proposes the next numbered version of a protocol reference for one condition. */
    @Transactional
    public ProtocolView proposeProtocol(Principal p, ProtocolCommand c) {
        gate.require(p, "OUTBREAK_PROTOCOL_PROPOSE", PROTOCOL_PROPOSE);
        Check.required(c, "command"); Check.required(c.protocolId(), "protocolId"); Check.match(c.protocolRef(), Check.REF, "protocolRef"); Check.match(c.conditionCode(), Check.CODE, "conditionCode");
        Check.text(c.title(), 200, "title"); Check.text(c.steps(), 4000, "steps");
        UUID t = p.scope().tenantId();
        var prior = db.query("select * from (" + PROTOCOL_SELECT + ") x where x.tenant_id=? and x.protocol_id=?", P_MAP, t, c.protocolId());
        if (!prior.isEmpty()) {
            ProtocolView o = prior.getFirst();
            if (o.protocolRef().equals(c.protocolRef()) && o.conditionCode().equals(c.conditionCode()) && o.title().equals(c.title()) && o.steps().equals(c.steps())) return o;
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        db.queryForList("select pg_advisory_xact_lock(hashtextextended(?, 0))", Object.class, "ob_protocol|" + t + "|" + c.protocolRef());
        // A reference is bound to one condition: a new version can never move it to another condition (that would silently supersede the first condition's protocol).
        var bound = db.queryForList("select distinct condition_code from ob_protocol where tenant_id=? and protocol_ref=?", String.class, t, c.protocolRef());
        if (!bound.isEmpty() && !bound.contains(c.conditionCode()))
            throw gate.reject(p, "OUTBREAK_PROTOCOL_PROPOSE", "ob_protocol", c.protocolId().toString(), "outbreak_response", "PROTOCOL_CONDITION_MISMATCH");
        int next = db.queryForObject("select coalesce(max(version),0)+1 from ob_protocol where tenant_id=? and protocol_ref=?", Integer.class, t, c.protocolRef());
        db.update("insert into ob_protocol(tenant_id,protocol_id,protocol_ref,version,condition_code,title,steps,proposed_by) values (?,?,?,?,?,?,?,?)",
            t, c.protocolId(), c.protocolRef(), next, c.conditionCode(), c.title(), c.steps(), p.actor());
        audit.record(p, "OUTBREAK_PROTOCOL_PROPOSE", "ob_protocol", c.protocolId().toString(), "outbreak_response", "PROPOSED");
        return protocol(t, c.protocolId());
    }

    /** A government reviewer other than the proposer approves or rejects a protocol version (step-up). A decision is final. */
    @Transactional
    public ProtocolView decideProtocol(Principal p, UUID id, String decision, String approvalRef) {
        Check.required(id, "protocolId"); Check.in(decision, Set.of("APPROVE", "REJECT"), "decision"); Check.match(approvalRef, Check.REF, "approvalRef");
        gate.require(p, "OUTBREAK_PROTOCOL_DECIDE", PROTOCOL_DECIDE);
        UUID t = p.scope().tenantId();
        ProtocolView v = protocol(t, id);
        String target = decision.equals("APPROVE") ? "APPROVED" : "REJECTED";
        if (v.state().equals(target)) return v;
        if (!v.state().equals("PROPOSED")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + v.state());
        if (v.proposedBy().equals(p.actor())) throw gate.reject(p, "OUTBREAK_PROTOCOL_DECIDE", "ob_protocol", id.toString(), "outbreak_response", "SELF_APPROVAL");
        db.update("insert into ob_protocol_event(tenant_id,protocol_id,state,approval_ref,actor) values (?,?,?,?,?)", t, id, target, approvalRef, p.actor());
        audit.record(p, "OUTBREAK_PROTOCOL_DECIDE", "ob_protocol", id.toString(), "outbreak_response", target);
        return protocol(t, id);
    }

    /** The register, newest version first per reference; versions awaiting a decision and versions in force are listed before the cap applies. */
    @Transactional(readOnly = true)
    public List<ProtocolView> protocols(Principal p) { return Keyset.all((c, n) -> protocolsPage(p, c, n)); }

    @Transactional(readOnly = true)
    public Keyset.Page<ProtocolView> protocolsPage(Principal p, String cursor, Integer limit) {
        gate.require(p, "OUTBREAK_PROTOCOL_LIST", READ);
        UUID t = p.scope().tenantId();
        var after = Keyset.after(cursor);
        int size = Keyset.size(limit);
        return Keyset.register(cursor,
            () -> db.query("select * from (" + PROTOCOL_SELECT + ") x where x.tenant_id=? and (x.state='PROPOSED' or x.in_force) order by (x.state='PROPOSED') desc, x.in_force desc, x.protocol_ref, x.version desc", P_MAP, t),
            () -> Keyset.page(db.query("select * from (" + PROTOCOL_SELECT + ") x where x.tenant_id=? and not (x.state='PROPOSED' or x.in_force) and " + Keyset.seek("x.created_at", "x.protocol_id") + Keyset.order("x.created_at", "x.protocol_id") + "limit ?",
                Keyset.keyed(P_MAP, "created_at", "protocol_id"), Keyset.binds(after, size, t)), size));
    }

    /** Closes a decided incident: every task complete, and a review by a reviewer other than the commander. */
    @Transactional
    public IncidentView close(Principal p, UUID id, String reviewRef) {
        gate.require(p, "OUTBREAK_INCIDENT_CLOSE", DECIDE);
        Check.match(reviewRef, Check.REF, "reviewRef");
        IncidentView v = view(p, id);
        if (v.status().equals("CLOSED")) return v;
        if (!v.status().equals("CONFIRMED") && !v.status().equals("RULED_OUT")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + v.status());
        if (p.actor().equals(v.commander())) throw gate.reject(p, "OUTBREAK_INCIDENT_CLOSE", "ob_incident", id.toString(), "outbreak_response", "REVIEWER_IS_COMMANDER");
        if (v.tasks().stream().anyMatch(k -> !k.done())) throw gate.reject(p, "OUTBREAK_INCIDENT_CLOSE", "ob_incident", id.toString(), "outbreak_response", "OPEN_TASKS_REMAIN");
        db.update("insert into ob_state(tenant_id,incident_id,state,review_ref,actor) values (?,?,'CLOSED',?,?)", p.scope().tenantId(), id, reviewRef, p.actor());
        audit.record(p, "OUTBREAK_INCIDENT_CLOSE", "ob_incident", id.toString(), "outbreak_response", "CLOSED");
        return view(p, id);
    }

    @Transactional(readOnly = true)
    public IncidentView detail(Principal p, UUID id) { gate.require(p, "OUTBREAK_INCIDENT_READ", READ); return view(p, id); }

    /** Every row, read page by page (reports and in-process callers); the web reads incidentsPage. */
    @Transactional(readOnly = true)
    public List<IncidentView> incidents(Principal p) { return Keyset.all((c, n) -> incidentsPage(p, c, n)); }

    @Transactional(readOnly = true)
    public Keyset.Page<IncidentView> incidentsPage(Principal p, String cursor, Integer limit) {
        gate.require(p, "OUTBREAK_INCIDENT_LIST", READ);
        return Keyset.ofIds(db, "ob_incident", "incident_id", "created_at", "", p.scope().tenantId(), new Object[0], cursor, limit, i -> view(p, i));
    }

    /** Open incidents and response SLA: overdue tasks and the mean time from opening to the first recorded action (state change, link, task or transfer). */
    @Transactional(readOnly = true)
    public Report report(Principal p) {
        gate.require(p, "OUTBREAK_INCIDENT_REPORT", READ);
        UUID t = p.scope().tenantId();
        // Counted by the database: the register can hold far more incidents than may be read one by one.
        Map<String, Long> by = new HashMap<>();
        db.query("select st,count(*) from (select " + STATE + " as st from ob_incident i where i.tenant_id=?) x group by st", rs -> { by.put(rs.getString(1), rs.getLong(2)); }, t);
        long inv = by.getOrDefault("INVESTIGATING", 0L), conf = by.getOrDefault("CONFIRMED", 0L), out = by.getOrDefault("RULED_OUT", 0L), closed = by.getOrDefault("CLOSED", 0L), all = by.values().stream().mapToLong(Long::longValue).sum();
        long[] k = db.queryForObject("select count(*),count(d.task_id),count(*) filter (where d.task_id is null and k.due_at<now()) from ob_task k left join ob_task_done d on d.tenant_id=k.tenant_id and d.task_id=k.task_id where k.tenant_id=?",
            (rs, n) -> new long[] { rs.getLong(1), rs.getLong(2), rs.getLong(3) }, t);
        var firstAt = db.query("select i.created_at,(select min(x.t) from (select s.occurred_at t from ob_state s where s.tenant_id=i.tenant_id and s.incident_id=i.incident_id union all select l.occurred_at from ob_link l where l.tenant_id=i.tenant_id and l.incident_id=i.incident_id"
            + " union all select k.created_at from ob_task k where k.tenant_id=i.tenant_id and k.incident_id=i.incident_id union all select tr.created_at from ob_transfer tr where tr.tenant_id=i.tenant_id and tr.incident_id=i.incident_id) x) from ob_incident i where i.tenant_id=?",
            (rs, n) -> rs.getTimestamp(2) == null ? null : (rs.getTimestamp(2).getTime() - rs.getTimestamp(1).getTime()) / 3600000.0, t);
        var measured = firstAt.stream().filter(Objects::nonNull).toList();
        double mean = measured.isEmpty() ? 0 : measured.stream().mapToDouble(Double::doubleValue).average().getAsDouble();
        return new Report(all, all - closed, inv, conf, out, closed, firstAt.size() - measured.size(), k[0], k[1], k[2], Math.round(mean * 100) / 100.0);
    }
}

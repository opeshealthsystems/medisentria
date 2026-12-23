package com.opeshealth.medisentria.workflow;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import com.opeshealth.medisentria.workflow.WorkflowRules.State;
import com.opeshealth.medisentria.workflow.WorkflowRules.Transition;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CORE-10 workflow engine. Invariants: definitions hold only states and role-guarded transitions (no executable expressions) and are checked before they
 * can be approved; approval is by someone other than the author, with step-up; an instance is pinned to the exact definition version it started on;
 * an invalid transition is refused and the prior state kept; a transition needs the role the definition names for it.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class WorkflowService {
    static final Set<String> PURPOSE = Set.of("workflow_operations");
    public static final Gate.Requirement DESIGN = Gate.Requirement.of(Set.of("workflow_admin"), PURPOSE, false);
    public static final Gate.Requirement DECIDE = Gate.Requirement.of(Set.of("government_reviewer"), PURPOSE, true);
    public static final Gate.Requirement START = Gate.Requirement.of(Set.of("workflow_admin"), PURPOSE, false);
    /** Anyone holding a role under this purpose may see cases and take the steps their role allows; the step itself is still checked against the definition. */
    public static final Gate.Requirement PARTICIPATE = Gate.Requirement.of(com.opeshealth.medisentria.foundation.access.AccessService.ROLES, PURPOSE, false);
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("workflow_admin", "government_reviewer"), PURPOSE, false);

    public record StateDef(String key, String kind, Integer timeoutHours) {}
    public record TransitionDef(String from, String to, String role) {}
    public record DefinitionView(UUID defId, String workflowKey, int version, String state, String proposedBy, List<StateDef> states, List<TransitionDef> transitions) {}
    public record Step(String fromState, String toState, String actor, Instant at) {}
    public record InstanceView(UUID instanceId, UUID defId, String workflowKey, int version, String subjectRef, String current, boolean terminal, Instant enteredAt, List<TransitionDef> next, List<Step> history) {}
    public record Simulation(boolean valid, int firstInvalidStep) {}
    public record Stuck(UUID instanceId, String workflowKey, String subjectRef, String state, long hoursInState, int timeoutHours) {}
    public record Report(long running, long finished, List<Stuck> stuck, Map<String, Long> byDefinition, long stuckCount) {
        public Report(long running, long finished, List<Stuck> stuck, Map<String, Long> byDefinition) { this(running, finished, stuck, byDefinition, stuck.size()); }
    }

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    public WorkflowService(JdbcTemplate db, Gate gate, AuditService audit) { this.db = db; this.gate = gate; this.audit = audit; }

    // ------------------------------------------------------------------ definitions
    private static final String D_STATE = "coalesce((select e.state from wf_definition_event e where e.tenant_id=d.tenant_id and e.def_id=d.def_id order by e.seq desc limit 1),'PROPOSED')";

    private DefinitionView definition(Principal p, UUID id) {
        var h = db.query("select d.workflow_key,d.version,d.proposed_by," + D_STATE + " as st from wf_definition d where d.tenant_id=? and d.def_id=?", (rs, i) -> new Object[] { rs.getString(1), rs.getInt(2), rs.getString(3), rs.getString("st") }, p.scope().tenantId(), id);
        if (h.isEmpty()) throw new FoundationExceptions.Missing();
        var states = db.query("select state_key,kind,timeout_hours from wf_state where tenant_id=? and def_id=? order by state_key", (rs, i) -> new StateDef(rs.getString(1), rs.getString(2), (Integer) rs.getObject(3)), p.scope().tenantId(), id);
        var ts = db.query("select from_state,to_state,required_role from wf_transition where tenant_id=? and def_id=? order by from_state,to_state", (rs, i) -> new TransitionDef(rs.getString(1), rs.getString(2), rs.getString(3)), p.scope().tenantId(), id);
        return new DefinitionView(id, (String) h.getFirst()[0], (Integer) h.getFirst()[1], (String) h.getFirst()[3], (String) h.getFirst()[2], states, ts);
    }
    private static List<State> rs(List<StateDef> l) { return l.stream().map(s -> new State(s.key(), s.kind(), s.timeoutHours())).toList(); }
    private static List<Transition> rt(List<TransitionDef> l) { return l.stream().map(t -> new Transition(t.from(), t.to(), t.role())).toList(); }

    @Transactional
    public DefinitionView propose(Principal p, UUID id, String key, int version, List<StateDef> states, List<TransitionDef> transitions) {
        gate.require(p, "WORKFLOW_PROPOSE", DESIGN);
        Check.required(id, "defId"); Check.match(key, Check.CODE, "workflowKey");
        if (version < 1 || version > 1000 || states == null || transitions == null || states.size() > 60 || transitions.size() > 200) throw new IllegalArgumentException("Invalid definition");
        for (StateDef s : states) { Check.match(s.key(), Check.CODE, "stateKey"); Check.in(s.kind(), Set.of("INITIAL", "NORMAL", "TERMINAL"), "kind"); if (s.timeoutHours() != null && (s.timeoutHours() < 1 || s.timeoutHours() > 8760)) throw new IllegalArgumentException("Invalid timeout"); }
        for (TransitionDef t : transitions) { Check.match(t.from(), Check.CODE, "from"); Check.match(t.to(), Check.CODE, "to"); Check.in(t.role(), AccessServiceRoles.ROLES, "role"); }
        var prior = db.query("select workflow_key,version from wf_definition where tenant_id=? and def_id=?", (r, i) -> new Object[] { r.getString(1), r.getInt(2) }, p.scope().tenantId(), id);
        if (!prior.isEmpty()) { if (prior.getFirst()[0].equals(key) && prior.getFirst()[1].equals(version) && definition(p, id).states().equals(states.stream().sorted(Comparator.comparing(StateDef::key)).toList())) return definition(p, id); throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        String problem = WorkflowRules.validate(rs(states), rt(transitions));
        if (problem != null) throw gate.reject(p, "WORKFLOW_PROPOSE", "wf_definition", id.toString(), "workflow_operations", problem);
        if (!db.queryForList("select 1 from wf_definition where tenant_id=? and workflow_key=? and version=?", Integer.class, p.scope().tenantId(), key, version).isEmpty()) throw new FoundationExceptions.Conflict("DEFINITION_VERSION_EXISTS");
        db.update("insert into wf_definition(tenant_id,def_id,workflow_key,version,proposed_by) values (?,?,?,?,?)", p.scope().tenantId(), id, key, version, p.actor());
        for (StateDef s : states) db.update("insert into wf_state(tenant_id,def_id,state_key,kind,timeout_hours) values (?,?,?,?,?)", p.scope().tenantId(), id, s.key(), s.kind(), s.timeoutHours());
        for (TransitionDef t : transitions) db.update("insert into wf_transition(tenant_id,def_id,from_state,to_state,required_role) values (?,?,?,?,?)", p.scope().tenantId(), id, t.from(), t.to(), t.role());
        audit.record(p, "WORKFLOW_PROPOSE", "wf_definition", id.toString(), "workflow_operations", "PROPOSED");
        return definition(p, id);
    }

    @Transactional
    public DefinitionView decide(Principal p, UUID id, String decision, String approvalRef) {
        gate.require(p, "WORKFLOW_DECIDE", DECIDE);
        Check.in(decision, Set.of("APPROVE", "REJECT"), "decision"); Check.match(approvalRef, Check.REF, "approvalRef");
        DefinitionView d = definition(p, id);
        String target = decision.equals("APPROVE") ? "APPROVED" : "REJECTED";
        if (d.state().equals(target)) return d;
        if (!d.state().equals("PROPOSED")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + d.state());
        if (p.actor().equals(d.proposedBy())) throw gate.reject(p, "WORKFLOW_DECIDE", "wf_definition", id.toString(), "workflow_operations", "SELF_REVIEW_DEFINITION");
        db.update("insert into wf_definition_event(tenant_id,def_id,state,approval_ref,actor) values (?,?,?,?,?)", p.scope().tenantId(), id, target, approvalRef, p.actor());
        audit.record(p, "WORKFLOW_DECIDE", "wf_definition", id.toString(), "workflow_operations", target);
        return definition(p, id);
    }

    /** Dry run of negative and positive paths against a stored definition, before it is approved or used. */
    @Transactional(readOnly = true)
    public Simulation simulate(Principal p, UUID id, List<String> path) {
        gate.require(p, "WORKFLOW_SIMULATE", READ);
        DefinitionView d = definition(p, id);
        int bad = WorkflowRules.simulate(rs(d.states()), rt(d.transitions()), path == null ? List.of() : path);
        return new Simulation(bad < 0, bad);
    }

    @Transactional(readOnly = true)
    public DefinitionView detail(Principal p, UUID id) { gate.require(p, "WORKFLOW_READ", READ); return definition(p, id); }

    @Transactional(readOnly = true)
    public List<DefinitionView> definitions(Principal p) { return definitionsPage(p, null, null).items(); }

    @Transactional(readOnly = true)
    public Keyset.Page<DefinitionView> definitionsPage(Principal p, String cursor, Integer limit) {
        gate.require(p, "WORKFLOW_LIST", READ);
        return Keyset.ofIds(db, "wf_definition", "def_id", "", p.scope().tenantId(), new Object[0], cursor, limit, i -> definition(p, i));
    }

    // ------------------------------------------------------------------ instances
    private InstanceView instance(Principal p, UUID id) {
        var h = db.query("select def_id,subject_ref from wf_instance where tenant_id=? and instance_id=?", (r, i) -> new Object[] { r.getObject(1, UUID.class), r.getString(2) }, p.scope().tenantId(), id);
        if (h.isEmpty()) throw new FoundationExceptions.Missing();
        DefinitionView d = definition(p, (UUID) h.getFirst()[0]);
        List<Step> steps = db.query("select from_state,to_state,actor,occurred_at from wf_instance_event where tenant_id=? and instance_id=? order by seq", (r, i) -> new Step(r.getString(1), r.getString(2), r.getString(3), r.getTimestamp(4).toInstant()), p.scope().tenantId(), id);
        Step last = steps.getLast();
        boolean terminal = d.states().stream().anyMatch(s -> s.key().equals(last.toState()) && s.kind().equals("TERMINAL"));
        return new InstanceView(id, d.defId(), d.workflowKey(), d.version(), (String) h.getFirst()[1], last.toState(), terminal, last.at(), d.transitions().stream().filter(t -> t.from().equals(last.toState())).toList(), steps);
    }

    @Transactional
    public InstanceView start(Principal p, UUID instanceId, UUID defId, String subjectRef) {
        gate.require(p, "WORKFLOW_START", START);
        Check.required(instanceId, "instanceId"); Check.required(defId, "defId"); Check.match(subjectRef, Check.REF, "subjectRef");
        var prior = db.query("select def_id,subject_ref from wf_instance where tenant_id=? and instance_id=?", (r, i) -> new Object[] { r.getObject(1, UUID.class), r.getString(2) }, p.scope().tenantId(), instanceId);
        if (!prior.isEmpty()) { if (prior.getFirst()[0].equals(defId) && prior.getFirst()[1].equals(subjectRef)) return instance(p, instanceId); throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        DefinitionView d = definition(p, defId);
        if (!d.state().equals("APPROVED")) throw gate.reject(p, "WORKFLOW_START", "wf_definition", defId.toString(), "workflow_operations", "DEFINITION_NOT_APPROVED");
        String initial = d.states().stream().filter(s -> s.kind().equals("INITIAL")).findFirst().get().key();
        db.update("insert into wf_instance(tenant_id,instance_id,def_id,subject_ref,started_by) values (?,?,?,?,?)", p.scope().tenantId(), instanceId, defId, subjectRef, p.actor());
        db.update("insert into wf_instance_event(tenant_id,instance_id,from_state,to_state,actor) values (?,?,null,?,?)", p.scope().tenantId(), instanceId, initial, p.actor());
        audit.record(p, "WORKFLOW_START", "wf_instance", instanceId.toString(), "workflow_operations", "STARTED");
        return instance(p, instanceId);
    }

    /** Moves an instance along a transition its pinned definition allows and that this person's role is permitted to take. */
    @Transactional
    public InstanceView advance(Principal p, UUID instanceId, String toState, String noteRef) {
        com.opeshealth.medisentria.DatabaseScope.bind(db, p.scope());
        Check.match(toState, Check.CODE, "toState"); if (noteRef != null) Check.match(noteRef, Check.REF, "noteRef");
        InstanceView v = instance(p, instanceId);
        var t = v.next().stream().filter(x -> x.to().equals(toState)).findFirst();
        if (t.isEmpty()) { if (v.current().equals(toState) && v.history().size() > 1 && v.history().getLast().actor().equals(p.actor())) return v; throw gate.reject(p, "WORKFLOW_ADVANCE", "wf_instance", instanceId.toString(), "workflow_operations", "INVALID_TRANSITION"); }
        gate.require(p, "WORKFLOW_ADVANCE", Gate.Requirement.of(Set.of(t.get().role()), PURPOSE, false));
        db.update("insert into wf_instance_event(tenant_id,instance_id,from_state,to_state,actor,note_ref) values (?,?,?,?,?,?)", p.scope().tenantId(), instanceId, v.current(), toState, p.actor(), noteRef);
        audit.record(p, "WORKFLOW_ADVANCE", "wf_instance", instanceId.toString(), "workflow_operations", v.current() + ">" + toState);
        return instance(p, instanceId);
    }

    @Transactional(readOnly = true)
    public InstanceView instanceDetail(Principal p, UUID id) { gate.require(p, "WORKFLOW_READ", PARTICIPATE); return instance(p, id); }

    @Transactional(readOnly = true)
    public List<InstanceView> instances(Principal p) { return instancesPage(p, null, null).items(); }

    @Transactional(readOnly = true)
    public Keyset.Page<InstanceView> instancesPage(Principal p, String cursor, Integer limit) {
        gate.require(p, "WORKFLOW_LIST", PARTICIPATE);
        return Keyset.ofIds(db, "wf_instance", "instance_id", "", p.scope().tenantId(), new Object[0], cursor, limit, i -> instance(p, i));
    }

    /** Running instances that have sat in a state longer than that state's timeout. */
    @Transactional(readOnly = true)
    public Report report(Principal p) {
        gate.require(p, "WORKFLOW_REPORT", READ);
        UUID t = p.scope().tenantId();
        // The latest step of every case in one pass; its definition says whether it is finished and how long a case may stay there.
        String latest = "with last as (select distinct on (instance_id) instance_id,to_state,occurred_at from wf_instance_event where tenant_id=? order by instance_id,seq desc),"
            + " c as (select i.instance_id,i.subject_ref,d.workflow_key,d.version,l.to_state,l.occurred_at,coalesce(s.kind='TERMINAL',false) as done,s.timeout_hours from wf_instance i join last l on l.instance_id=i.instance_id"
            + " join wf_definition d on d.tenant_id=i.tenant_id and d.def_id=i.def_id left join wf_state s on s.tenant_id=i.tenant_id and s.def_id=i.def_id and s.state_key=l.to_state where i.tenant_id=?) ";
        long[] n = new long[2]; Map<String, Long> by = new TreeMap<>();
        db.query(latest + "select workflow_key,version,done,count(*) from c group by 1,2,3", (org.springframework.jdbc.core.RowCallbackHandler) rs -> {
            by.merge(rs.getString(1) + " v" + rs.getInt(2), rs.getLong(4), Long::sum); n[rs.getBoolean(3) ? 1 : 0] += rs.getLong(4);
        }, t, t);
        String late = "from c where not done and timeout_hours is not null and trunc(extract(epoch from (clock_timestamp()-occurred_at))/3600)>=timeout_hours";
        long stuckCount = db.queryForObject(latest + "select count(*) " + late, Long.class, t, t);
        List<Stuck> stuck = db.query(latest + "select instance_id,workflow_key,subject_ref,to_state,trunc(extract(epoch from (clock_timestamp()-occurred_at))/3600)::bigint,timeout_hours " + late + " order by occurred_at,instance_id limit " + MAX_STUCK,
            (rs, k) -> new Stuck(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getLong(5), rs.getInt(6)), t, t);
        return new Report(n[0], n[1], stuck, by, stuckCount);
    }
    /** The report names the cases that wait longest; stuckCount says how many there are in all. */
    static final int MAX_STUCK = 100;
}

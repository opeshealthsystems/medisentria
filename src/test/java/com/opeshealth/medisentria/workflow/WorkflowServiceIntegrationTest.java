package com.opeshealth.medisentria.workflow;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.workflow.WorkflowService.*;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** CORE-10-T01..T03 against PostgreSQL. Synthetic data only. */
class WorkflowServiceIntegrationTest extends FoundationTestBase {
    @Autowired WorkflowService svc;

    private record Ctx(UUID tenant, String admin, String reviewer, String worker, String checker) { Principal as(String who) { return principal(tenant, who); } }
    private Ctx ctx() {
        UUID t = UUID.randomUUID();
        Ctx c = new Ctx(t, subject("adm"), subject("rev"), subject("wrk"), subject("chk"));
        grant(t, c.admin(), "workflow_admin", "workflow_operations"); grant(t, c.reviewer(), "government_reviewer", "workflow_operations");
        grant(t, c.worker(), "district_officer", "workflow_operations"); grant(t, c.checker(), "clinical_reviewer", "workflow_operations");
        return c;
    }
    private static final List<StateDef> STATES = List.of(new StateDef("DRAFT", "INITIAL", 1), new StateDef("REVIEW", "NORMAL", null), new StateDef("DONE", "TERMINAL", null));
    private static final List<TransitionDef> TRANS = List.of(new TransitionDef("DRAFT", "REVIEW", "district_officer"), new TransitionDef("REVIEW", "DRAFT", "district_officer"), new TransitionDef("REVIEW", "DONE", "clinical_reviewer"));
    private UUID approved(Ctx c, String key, int version, List<StateDef> s, List<TransitionDef> t) {
        UUID id = UUID.randomUUID();
        svc.propose(c.as(c.admin()), id, key, version, s, t); svc.decide(c.as(c.reviewer()), id, "APPROVE", "approval:wf");
        return id;
    }

    @Test void designApproveRunAndFinishAWorkflow() { // CORE-10-T01
        Ctx c = ctx();
        UUID def = UUID.randomUUID();
        var proposed = svc.propose(c.as(c.admin()), def, "CASE_REVIEW", 1, STATES, TRANS);
        assertEquals("PROPOSED", proposed.state()); assertEquals(proposed, svc.propose(c.as(c.admin()), def, "CASE_REVIEW", 1, STATES, TRANS), "replay changes nothing");
        assertTrue(svc.simulate(c.as(c.admin()), def, List.of("DRAFT", "REVIEW", "DONE")).valid());
        assertEquals(1, svc.simulate(c.as(c.admin()), def, List.of("DRAFT", "DONE")).firstInvalidStep());
        assertEquals("APPROVED", svc.decide(c.as(c.reviewer()), def, "APPROVE", "approval:1").state());
        UUID inst = UUID.randomUUID();
        var v = svc.start(c.as(c.admin()), inst, def, "case:synthetic-1");
        assertEquals("DRAFT", v.current()); assertEquals(1, v.next().size() - 0 > 0 ? 1 : 0); assertEquals(v, svc.start(c.as(c.admin()), inst, def, "case:synthetic-1"));
        assertEquals("REVIEW", svc.advance(c.as(c.worker()), inst, "REVIEW", "note:1").current());
        var done = svc.advance(c.as(c.checker()), inst, "DONE", null);
        assertTrue(done.terminal()); assertEquals(3, done.history().size()); assertEquals(c.checker(), done.history().getLast().actor());
        assertEquals(1, svc.report(c.as(c.reviewer())).finished()); assertEquals(0, svc.report(c.as(c.reviewer())).running());
    }

    @Test void invalidTransitionsWrongRolesUnsoundDefinitionsAndVersionPinning() { // CORE-10-T02
        Ctx c = ctx();
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.propose(c.as(c.admin()), UUID.randomUUID(), "BAD", 1, STATES, List.of(new TransitionDef("DRAFT", "REVIEW", "district_officer"))));
        assertEquals(1, denials(c.tenant(), "DEAD_END_STATE"));
        assertThrows(IllegalArgumentException.class, () -> svc.propose(c.as(c.admin()), UUID.randomUUID(), "BAD2", 1, STATES, List.of(new TransitionDef("DRAFT", "REVIEW", "super_user_invented"))), "a definition cannot invent a role");
        assertThrows(IllegalArgumentException.class, () -> svc.propose(c.as(c.admin()), UUID.randomUUID(), "BAD3", 1, List.of(new StateDef("DRAFT; drop table x", "INITIAL", null)), List.of()), "no expressions or code in names");
        UUID mine = UUID.randomUUID(); svc.propose(c.as(c.admin()), mine, "MINE", 1, STATES, TRANS);
        String both = subject("both"); grant(c.tenant(), both, "workflow_admin", "workflow_operations"); grant(c.tenant(), both, "government_reviewer", "workflow_operations");
        UUID own = UUID.randomUUID(); svc.propose(c.as(both), own, "OWN", 1, STATES, TRANS);
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decide(c.as(both), own, "APPROVE", "approval:self"));
        assertEquals(1, denials(c.tenant(), "SELF_REVIEW_DEFINITION"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decide(principal(c.tenant(), c.reviewer(), false), mine, "APPROVE", "approval:nomfa"), "approval needs recent multi-factor authentication");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.start(c.as(c.admin()), UUID.randomUUID(), mine, "case:x"), "an unapproved definition cannot run");
        UUID v1 = approved(c, "CASE_REVIEW", 1, STATES, TRANS);
        UUID inst = UUID.randomUUID(); svc.start(c.as(c.admin()), inst, v1, "case:pinned");
        // Invalid transition: refused, prior state kept.
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.advance(c.as(c.checker()), inst, "DONE", null), "cannot skip review");
        assertEquals(1, denials(c.tenant(), "INVALID_TRANSITION"));
        assertEquals("DRAFT", svc.instanceDetail(c.as(c.admin()), inst).current());
        // Wrong role: denied and audited, prior state kept.
        assertThrows(FoundationExceptions.Denied.class, () -> svc.advance(c.as(c.checker()), inst, "REVIEW", null), "the transition needs the district officer role");
        assertEquals("DRAFT", svc.instanceDetail(c.as(c.admin()), inst).current());
        // A new version does not change a running instance.
        List<StateDef> s2 = List.of(new StateDef("DRAFT", "INITIAL", 1), new StateDef("REVIEW", "NORMAL", null), new StateDef("APPEAL", "NORMAL", null), new StateDef("DONE", "TERMINAL", null));
        List<TransitionDef> t2 = List.of(new TransitionDef("DRAFT", "REVIEW", "district_officer"), new TransitionDef("REVIEW", "APPEAL", "district_officer"), new TransitionDef("APPEAL", "DONE", "clinical_reviewer"), new TransitionDef("REVIEW", "DONE", "clinical_reviewer"));
        UUID v2 = approved(c, "CASE_REVIEW", 2, s2, t2);
        assertEquals(1, svc.instanceDetail(c.as(c.admin()), inst).version());
        svc.advance(c.as(c.worker()), inst, "REVIEW", null);
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.advance(c.as(c.worker()), inst, "APPEAL", null), "the running case keeps the rules it started under");
        UUID inst2 = UUID.randomUUID(); svc.start(c.as(c.admin()), inst2, v2, "case:new");
        svc.advance(c.as(c.worker()), inst2, "REVIEW", null);
        assertEquals("APPEAL", svc.advance(c.as(c.worker()), inst2, "APPEAL", null).current());
        // Nothing leaves a terminal state.
        svc.advance(c.as(c.checker()), inst, "DONE", null);
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.advance(c.as(c.worker()), inst, "DRAFT", null));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.propose(c.as(c.admin()), UUID.randomUUID(), "CASE_REVIEW", 2, STATES, TRANS), "a version number is never reused");
    }

    @Test void stuckInstancesAreReportedReplaysAreIdempotentAndTenantsAreIsolated() { // CORE-10-T03
        Ctx a = ctx(), b = ctx();
        UUID def = approved(a, "CASE_REVIEW", 1, STATES, TRANS);
        UUID fresh = UUID.randomUUID(); svc.start(a.as(a.admin()), fresh, def, "case:fresh");
        UUID old = UUID.randomUUID();
        adminSql("insert into wf_instance(tenant_id,instance_id,def_id,subject_ref,started_by) values (?,?,?,'case:old','fixture')", a.tenant(), old, def);
        adminSql("insert into wf_instance_event(tenant_id,instance_id,from_state,to_state,actor,occurred_at) values (?,?,null,'DRAFT','fixture',now()-interval '5 hours')", a.tenant(), old);
        var rep = svc.report(a.as(a.reviewer()));
        assertEquals(2, rep.running()); assertEquals(1, rep.stuck().size()); assertEquals(old, rep.stuck().getFirst().instanceId()); assertEquals(1, rep.stuck().getFirst().timeoutHours());
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.start(a.as(a.admin()), fresh, def, "case:different"));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.instanceDetail(b.as(b.admin()), fresh));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.start(b.as(b.admin()), UUID.randomUUID(), def, "case:cross"), "another tenant's definition is not usable");
        assertThrows(FoundationExceptions.Missing.class, () -> svc.advance(b.as(b.worker()), fresh, "REVIEW", null));
        assertTrue(svc.definitions(b.as(b.admin())).isEmpty()); assertEquals(0, svc.report(b.as(b.admin())).running());
        assertThrows(FoundationExceptions.Denied.class, () -> svc.start(a.as(a.worker()), UUID.randomUUID(), def, "case:x"), "starting needs the workflow administrator");
        assertEquals(2, svc.instances(a.as(a.worker())).size(), "a participant sees cases but not the definition register");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.definitions(a.as(a.worker())));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.instances(a.as(subject("none"))));
        assertTrue(denials(a.tenant(), "NO_ACTIVE_GRANT") >= 1);
    }
}

package com.opeshealth.medisentria.surveillance;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.surveillance.OutbreakResponseService.*;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** MS-07-T01..T03 against PostgreSQL. Threshold signals (MS-06 evaluations) and episodes are privileged fixtures standing in for the owning modules. Synthetic data only. */
class OutbreakResponseIntegrationTest extends FoundationTestBase {
    @Autowired OutbreakResponseService svc;

    private record Ctx(UUID tenant, String cmd, String cmd2, String district, String reviewer, String both) { Principal as(String who) { return principal(tenant, who); } }
    private Ctx ctx() {
        UUID t = UUID.randomUUID();
        Ctx c = new Ctx(t, subject("cmd"), subject("cmd"), subject("dis"), subject("rev"), subject("both"));
        grant(t, c.cmd(), "incident_commander", "outbreak_response"); grant(t, c.cmd2(), "incident_commander", "outbreak_response");
        grant(t, c.district(), "district_officer", "outbreak_response"); grant(t, c.reviewer(), "government_reviewer", "outbreak_response");
        grant(t, c.both(), "incident_commander", "outbreak_response"); grant(t, c.both(), "government_reviewer", "outbreak_response");
        for (String ref : new String[] { "protocol:outbreak-sop-1", "protocol:p1" }) approvedProtocolFixture(t, ref, "B50"); // governed protocols (register tested in OutbreakProtocolRegisterIntegrationTest)
        return c;
    }
    private void approvedProtocolFixture(UUID t, String ref, String condition) {
        UUID id = UUID.randomUUID();
        adminSql("insert into ob_protocol(tenant_id,protocol_id,protocol_ref,version,condition_code,title,steps,proposed_by) values (?,?,?,1,?,'Synthetic protocol','Synthetic steps','fixture')", t, id, ref, condition);
        adminSql("insert into ob_protocol_event(tenant_id,protocol_id,state,approval_ref,actor) values (?,?,'APPROVED','fixture:approval','fixture2')", t, id);
    }
    /** An MS-06 evaluation fixture with the given outcome and review decision (null for not yet reviewed). */
    private UUID signal(Ctx c, String outcome, String review) {
        UUID th = UUID.randomUUID(), ev = UUID.randomUUID();
        adminSql("insert into od_threshold(tenant_id,threshold_id,condition_code,window_days,min_cases,min_completeness_percent,version_label,proposed_by) values (?,?,'B50',14,1,1,?,'fixture')", c.tenant(), th, "v" + th.toString().substring(0, 6));
        adminSql("insert into od_evaluation(tenant_id,evaluation_id,threshold_id,as_of,window_start,case_count,completeness_percent,outcome,evaluated_by) values (?,?,?,current_date,current_date-13,3,100.0,?,'fixture')", c.tenant(), ev, th, outcome);
        if (review != null) adminSql("insert into od_review(tenant_id,evaluation_id,decision,reason_code,actor) values (?,?,?,?,'fixture')", c.tenant(), ev, review, review.equals("DISMISS") ? "NOISE" : null);
        return ev;
    }
    private UUID episode(Ctx c, String condition) {
        UUID e = UUID.randomUUID();
        adminSql("insert into disease_episode(tenant_id,episode_id,patient_link,code_system,code_version,condition_code,opened_by) values (?,?,?,'ICD-10-WHO','2019',?,'fixture')", c.tenant(), e, "link:" + e, condition);
        return e;
    }
    private IncidentView open(Ctx c, String commander) {
        return svc.open(c.as(c.district()), UUID.randomUUID(), "OB-" + UUID.randomUUID().toString().substring(0, 8), signal(c, "THRESHOLD_EXCEEDED", "INVESTIGATE"), commander);
    }
    private static Instant in(int days) { return Instant.now().plus(days, ChronoUnit.DAYS); }

    @Test void signalToCommanderToConfirmedToClosedWithAcknowledgedHandoverAndSla() { // MS-07-T01
        Ctx c = ctx();
        UUID sig = signal(c, "THRESHOLD_EXCEEDED", "INVESTIGATE");
        UUID id = UUID.randomUUID();
        var opened = svc.open(c.as(c.district()), id, "OB-0001", sig, c.cmd());
        assertEquals("OPEN", opened.status()); assertEquals(sig, opened.signalRef()); assertEquals("B50", opened.conditionCode()); assertEquals(c.cmd(), opened.commander());
        assertEquals(opened, svc.open(c.as(c.district()), id, "OB-0001", sig, c.cmd()), "a replay returns the stored incident");
        assertEquals("INVESTIGATING", svc.investigate(c.as(c.cmd()), id).status());
        UUID e1 = episode(c, "B50"), e2 = episode(c, "B50");
        svc.linkCase(c.as(c.cmd()), id, e1); svc.linkCase(c.as(c.cmd()), id, e2); svc.linkSample(c.as(c.cmd()), id, "sample:syn-1");
        UUID t1 = UUID.randomUUID(), t2 = UUID.randomUUID();
        svc.assignTask(c.as(c.cmd()), id, t1, "Trace contacts", c.district(), in(2)); var withTasks = svc.assignTask(c.as(c.cmd()), id, t2, "Sample the water source", c.cmd(), in(3));
        assertEquals(2, withTasks.caseRefs().size()); assertEquals(1, withTasks.sampleRefs().size()); assertEquals(2, withTasks.tasks().size());
        // Ownership moves only on the receiver's acknowledgement.
        UUID tr = UUID.randomUUID();
        var pending = svc.requestTransfer(c.as(c.cmd()), id, tr, c.cmd2(), "shift_change");
        assertEquals(c.cmd(), pending.commander(), "nothing changes before the receipt"); assertEquals(c.cmd2(), pending.pendingTransferTo());
        var moved = svc.acknowledgeTransfer(c.as(c.cmd2()), id, tr);
        assertEquals(c.cmd2(), moved.commander()); assertNull(moved.pendingTransferId());
        // A reviewer other than the commander confirms, with a protocol reference and step-up.
        var confirmed = svc.decide(c.as(c.reviewer()), id, "CONFIRM", "protocol:outbreak-sop-1");
        assertEquals("CONFIRMED", confirmed.status()); assertEquals("protocol:outbreak-sop-1", confirmed.protocolRef());
        svc.completeTask(c.as(c.district()), id, t1, "outcome:contacts-traced"); svc.completeTask(c.as(c.cmd2()), id, t2, "outcome:water-sampled");
        var closed = svc.close(c.as(c.reviewer()), id, "review:after-action-1");
        assertEquals("CLOSED", closed.status()); assertEquals("review:after-action-1", closed.reviewRef()); assertTrue(closed.tasks().stream().allMatch(TaskView::done));
        assertEquals(closed, svc.detail(c.as(c.district()), id));
        assertEquals(1, svc.incidents(c.as(c.reviewer())).size());
        var rep = svc.report(c.as(c.reviewer()));
        assertEquals(1, rep.incidents()); assertEquals(0, rep.openIncidents()); assertEquals(1, rep.closed()); assertEquals(2, rep.tasksDone()); assertEquals(0, rep.tasksOverdue()); assertEquals(0, rep.noActionYet());
        assertTrue(rep.meanHoursToFirstAction() >= 0);
    }

    @Test void noConfirmationWithoutADifferentAuthorisedReviewerAndNoHandoverWithoutTheReceiversReceipt() { // MS-07-T02
        Ctx c = ctx();
        // An incident exists only for a signal that exceeded its threshold and was sent to investigation.
        UUID unreviewed = signal(c, "THRESHOLD_EXCEEDED", null), below = signal(c, "BELOW_THRESHOLD", null), dismissed = signal(c, "THRESHOLD_EXCEEDED", "DISMISS");
        for (UUID s : new UUID[] { unreviewed, below, dismissed }) assertThrows(FoundationExceptions.Rejected.class, () -> svc.open(c.as(c.district()), UUID.randomUUID(), "OB-" + UUID.randomUUID().toString().substring(0, 6), s, c.cmd()));
        assertEquals(3, denials(c.tenant(), "INCIDENT_NEEDS_REVIEWED_SIGNAL"));
        IncidentView inc = open(c, c.cmd()); UUID id = inc.incidentId();
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.decide(c.as(c.reviewer()), id, "CONFIRM", "protocol:p1"), "an incident that is not under investigation cannot be decided");
        svc.investigate(c.as(c.cmd()), id);
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decide(c.as(c.reviewer()), id, "CONFIRM", "protocol:p1"), "no linked case");
        assertEquals(1, denials(c.tenant(), "NO_LINKED_CASES"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.linkCase(c.as(c.cmd()), id, episode(c, "A00")), "a case for another condition");
        assertEquals(1, denials(c.tenant(), "CASE_CONDITION_MISMATCH"));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.linkCase(c.as(c.cmd()), id, UUID.randomUUID()));
        svc.linkCase(c.as(c.cmd()), id, episode(c, "B50"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decide(principal(c.tenant(), c.reviewer(), false), id, "CONFIRM", "protocol:p1"), "confirmation needs step-up");
        assertEquals(1, denials(c.tenant(), "STEP_UP_REQUIRED"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decide(c.as(c.cmd()), id, "CONFIRM", "protocol:p1"), "a commander role is not a reviewer role");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decide(c.as(c.district()), id, "CONFIRM", "protocol:p1"));
        assertThrows(IllegalArgumentException.class, () -> svc.decide(c.as(c.reviewer()), id, "CONFIRM", null), "a protocol reference is required");
        assertEquals("INVESTIGATING", svc.detail(c.as(c.reviewer()), id).status(), "every refusal leaves the incident unchanged");
        // The commander is refused even when they also hold the reviewer role.
        IncidentView own = open(c, c.both()); svc.investigate(c.as(c.both()), own.incidentId()); svc.linkCase(c.as(c.both()), own.incidentId(), episode(c, "B50"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decide(c.as(c.both()), own.incidentId(), "CONFIRM", "protocol:p1"));
        assertEquals(1, denials(c.tenant(), "CONFIRMER_IS_COMMANDER"));
        // Handover: self-transfer, a pending transfer, and everyone but the named receiver are refused; ownership stays put until the receipt.
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.requestTransfer(c.as(c.cmd()), id, UUID.randomUUID(), c.cmd(), "shift_change"));
        assertEquals(1, denials(c.tenant(), "TRANSFER_TO_SELF"));
        UUID tr = UUID.randomUUID(); svc.requestTransfer(c.as(c.cmd()), id, tr, c.cmd2(), "shift_change");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.requestTransfer(c.as(c.cmd()), id, UUID.randomUUID(), c.both(), "shift_change"), "one handover at a time");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.acknowledgeTransfer(c.as(c.both()), id, tr), "another commander cannot acknowledge on the receiver's behalf");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.acknowledgeTransfer(c.as(c.cmd()), id, tr), "the sender cannot acknowledge their own handover");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.acknowledgeTransfer(c.as(c.district()), id, tr));
        assertEquals(2, denials(c.tenant(), "NOT_RECEIVING_COMMANDER"));
        assertEquals(c.cmd(), svc.detail(c.as(c.cmd()), id).commander());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.investigate(c.as(c.cmd2()), id), "the receiver has no authority before acknowledging");
        assertEquals(c.cmd2(), svc.acknowledgeTransfer(c.as(c.cmd2()), id, tr).commander());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.linkSample(c.as(c.cmd()), id, "sample:late"), "the old commander has lost authority");
        // Closing: reviewer other than the commander, and every task finished.
        UUID task = UUID.randomUUID(); svc.assignTask(c.as(c.cmd2()), id, task, "Vaccinate the village", c.district(), in(1));
        assertThrows(IllegalArgumentException.class, () -> svc.assignTask(c.as(c.cmd2()), id, UUID.randomUUID(), "Late", c.district(), Instant.now().minusSeconds(60)), "a due time in the past");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.completeTask(c.as(c.both()), id, task, "outcome:x"), "neither the owner nor the commander");
        assertEquals(1, denials(c.tenant(), "NOT_TASK_OWNER"));
        svc.decide(c.as(c.reviewer()), id, "CONFIRM", "protocol:p1");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.close(c.as(c.reviewer()), id, "review:r1"), "an open task");
        assertEquals(1, denials(c.tenant(), "OPEN_TASKS_REMAIN"));
        svc.completeTask(c.as(c.district()), id, task, "outcome:vaccinated");
        svc.decide(c.as(c.reviewer()), own.incidentId(), "RULE_OUT", "protocol:p1"); // the other incident, decided by an independent reviewer
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.close(c.as(c.both()), own.incidentId(), "review:self"), "the commander cannot review their own closing");
        assertEquals(1, denials(c.tenant(), "REVIEWER_IS_COMMANDER"));
        assertEquals("CLOSED", svc.close(c.as(c.reviewer()), id, "review:r1").status());
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.linkSample(c.as(c.cmd2()), id, "sample:after-close"), "a closed incident is read-only");
        assertEquals("CLOSED", svc.close(c.as(c.reviewer()), own.incidentId(), "review:r2").status());
    }

    @Test void replaysConflictsRolesAndTenantIsolation() { // MS-07-T03
        Ctx a = ctx(), b = ctx();
        UUID sig = signal(a, "THRESHOLD_EXCEEDED", "INVESTIGATE"), id = UUID.randomUUID();
        var inc = svc.open(a.as(a.district()), id, "OB-A1", sig, a.cmd());
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.open(a.as(a.district()), id, "OB-A2", sig, a.cmd()), "same id, different reference");
        assertEquals(inc, svc.open(a.as(a.district()), UUID.randomUUID(), "OB-OTHER", sig, a.cmd()), "one incident per signal: a second id returns the stored incident");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.open(a.as(a.district()), UUID.randomUUID(), "OB-A1", signal(a, "THRESHOLD_EXCEEDED", "INVESTIGATE"), a.cmd()), "a reference is never reused");
        svc.investigate(a.as(a.cmd()), id);
        UUID ep = episode(a, "B50");
        var linked = svc.linkCase(a.as(a.cmd()), id, ep);
        assertEquals(linked, svc.linkCase(a.as(a.cmd()), id, ep), "linking twice adds nothing"); assertEquals(1, linked.caseRefs().size());
        var sampled = svc.linkSample(a.as(a.cmd()), id, "sample:s1");
        assertEquals(sampled, svc.linkSample(a.as(a.cmd()), id, "sample:s1"), "a repeated sample link adds nothing"); assertEquals(1, sampled.sampleRefs().size());
        UUID task = UUID.randomUUID(); Instant due = in(2);
        var t1 = svc.assignTask(a.as(a.cmd()), id, task, "Trace contacts", a.district(), due);
        assertEquals(t1, svc.assignTask(a.as(a.cmd()), id, task, "Trace contacts", a.district(), due), "task replay");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.assignTask(a.as(a.cmd()), id, task, "Another title", a.district(), due));
        UUID tr = UUID.randomUUID(); var req = svc.requestTransfer(a.as(a.cmd()), id, tr, a.cmd2(), "shift_change");
        assertEquals(req, svc.requestTransfer(a.as(a.cmd()), id, tr, a.cmd2(), "shift_change"), "handover replay");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.requestTransfer(a.as(a.cmd()), id, tr, a.both(), "shift_change"));
        var ack = svc.acknowledgeTransfer(a.as(a.cmd2()), id, tr);
        assertEquals(ack, svc.acknowledgeTransfer(a.as(a.cmd2()), id, tr), "acknowledging twice changes nothing");
        var conf = svc.decide(a.as(a.reviewer()), id, "CONFIRM", "protocol:p1");
        assertEquals(conf, svc.decide(a.as(a.reviewer()), id, "CONFIRM", "protocol:p1"), "decision replay");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.decide(a.as(a.reviewer()), id, "RULE_OUT", "protocol:p1"), "a decision is not flipped");
        // Roles: each action is limited to its role, and an unknown person has nothing.
        assertThrows(FoundationExceptions.Denied.class, () -> svc.investigate(a.as(a.reviewer()), id));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.linkSample(a.as(a.district()), id, "sample:s2"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.assignTask(a.as(a.district()), id, UUID.randomUUID(), "T", a.district(), in(1)));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.close(a.as(a.cmd2()), id, "review:r1"), "a commander cannot close");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.open(a.as(a.reviewer()), UUID.randomUUID(), "OB-R", signal(a, "THRESHOLD_EXCEEDED", "INVESTIGATE"), a.cmd()));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.incidents(a.as(subject("none"))));
        assertTrue(denials(a.tenant(), "NO_ACTIVE_GRANT") >= 1);
        // Tenant isolation: another tenant sees nothing and cannot act on, or open from, this tenant's records.
        assertThrows(FoundationExceptions.Missing.class, () -> svc.detail(b.as(b.reviewer()), id));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.investigate(b.as(b.cmd()), id));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.decide(b.as(b.reviewer()), id, "CONFIRM", "protocol:p1"));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.open(b.as(b.district()), UUID.randomUUID(), "OB-X", sig, b.cmd()), "another tenant's signal");
        assertTrue(svc.incidents(b.as(b.district())).isEmpty()); assertEquals(0, svc.report(b.as(b.reviewer())).incidents());
        UUID bid = open(b, b.cmd()).incidentId(); svc.investigate(b.as(b.cmd()), bid);
        assertThrows(FoundationExceptions.Missing.class, () -> svc.linkCase(b.as(b.cmd()), bid, ep), "another tenant's episode");
        assertEquals(1, svc.incidents(b.as(b.district())).size()); assertEquals(1, svc.incidents(a.as(a.district())).size());
    }

    @Test void pendingHandoverCanBeCancelledOnlyByTheSenderAndThenCannotBeAcknowledged() { // MS-07-T02 (handover cancellation gap)
        Ctx c = ctx();
        IncidentView v = open(c, c.cmd()); UUID id = v.incidentId();
        UUID tr = UUID.randomUUID(); svc.requestTransfer(c.as(c.cmd()), id, tr, c.cmd2(), "shift_change");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.cancelTransfer(c.as(c.cmd2()), id, tr, "plan_changed"), "the receiver cannot cancel");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.cancelTransfer(c.as(c.district()), id, tr, "plan_changed"));
        assertEquals(1, denials(c.tenant(), "NOT_SENDING_COMMANDER"));
        var cancelled = svc.cancelTransfer(c.as(c.cmd()), id, tr, "plan_changed");
        assertNull(cancelled.pendingTransferId()); assertEquals(c.cmd(), cancelled.commander());
        assertEquals(cancelled, svc.cancelTransfer(c.as(c.cmd()), id, tr, "plan_changed"), "a replay returns the same state");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.cancelTransfer(c.as(c.cmd()), id, tr, "other_reason"));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.acknowledgeTransfer(c.as(c.cmd2()), id, tr), "a cancelled handover cannot be acknowledged");
        assertEquals(c.cmd(), svc.detail(c.as(c.cmd()), id).commander());
        // A new handover is possible after cancellation; once acknowledged it can no longer be cancelled.
        UUID tr2 = UUID.randomUUID(); svc.requestTransfer(c.as(c.cmd()), id, tr2, c.cmd2(), "shift_change");
        svc.acknowledgeTransfer(c.as(c.cmd2()), id, tr2);
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.cancelTransfer(c.as(c.cmd()), id, tr2, "too_late"));
        assertEquals(c.cmd2(), svc.detail(c.as(c.cmd2()), id).commander());
    }

    @Test void concurrentWithdrawalAndAcknowledgementExactlyOneWins() { // MS-07-T03 (race between handover terminal events)
        Ctx c = ctx();
        for (int round = 0; round < 8; round++) {
            UUID id = open(c, c.cmd()).incidentId(), tr = UUID.randomUUID();
            svc.requestTransfer(c.as(c.cmd()), id, tr, c.cmd2(), "shift_change");
            var start = new java.util.concurrent.CountDownLatch(1);
            var pool = java.util.concurrent.Executors.newFixedThreadPool(2);
            try {
                var ack = pool.submit(() -> { start.await(); try { svc.acknowledgeTransfer(c.as(c.cmd2()), id, tr); return true; } catch (FoundationExceptions.Conflict e) { return false; } });
                var cancel = pool.submit(() -> { start.await(); try { svc.cancelTransfer(c.as(c.cmd()), id, tr, "plan_changed"); return true; } catch (FoundationExceptions.Conflict e) { return false; } });
                start.countDown();
                boolean acked = ack.get(30, java.util.concurrent.TimeUnit.SECONDS), cancelled = cancel.get(30, java.util.concurrent.TimeUnit.SECONDS);
                assertTrue(acked ^ cancelled, "exactly one terminal event wins");
                var v = svc.detail(c.as(c.reviewer()), id);
                assertEquals(acked ? c.cmd2() : c.cmd(), v.commander(), "command follows the winner"); assertNull(v.pendingTransferId());
            } catch (Exception e) { throw new AssertionError(e); } finally { pool.shutdownNow(); }
        }
    }
}

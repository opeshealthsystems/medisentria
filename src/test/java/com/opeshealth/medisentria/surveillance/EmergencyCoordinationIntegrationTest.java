package com.opeshealth.medisentria.surveillance;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.surveillance.EmergencyCoordinationService.*;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** MS-31-T01..T03 against PostgreSQL. Outbreak incidents (MS-07) are privileged fixtures standing in for the owning module. Synthetic data only. */
class EmergencyCoordinationIntegrationTest extends FoundationTestBase {
    @Autowired EmergencyCoordinationService svc;

    private record Ctx(UUID tenant, String c1, String c2, String auth, String both, String reviewer, String district) { Principal as(String who) { return principal(tenant, who); } }
    private Ctx ctx() {
        UUID t = UUID.randomUUID();
        Ctx c = new Ctx(t, subject("co"), subject("co"), subject("au"), subject("both"), subject("rv"), subject("dis"));
        String p = "emergency_coordination";
        grant(t, c.c1(), "emergency_coordinator", p); grant(t, c.c2(), "emergency_coordinator", p); grant(t, c.auth(), "emergency_authority", p);
        grant(t, c.both(), "emergency_coordinator", p); grant(t, c.both(), "emergency_authority", p); grant(t, c.both(), "communications_reviewer", p);
        grant(t, c.reviewer(), "communications_reviewer", p); grant(t, c.district(), "district_officer", p);
        return c;
    }
    /** A confirmed (or merely investigating) outbreak incident fixture. */
    private UUID incident(Ctx c, boolean confirmed) {
        UUID th = UUID.randomUUID(), ev = UUID.randomUUID(), inc = UUID.randomUUID();
        adminSql("insert into od_threshold(tenant_id,threshold_id,condition_code,window_days,min_cases,min_completeness_percent,version_label,proposed_by) values (?,?,'B50',14,1,1,?,'fixture')", c.tenant(), th, "v" + th.toString().substring(0, 6));
        adminSql("insert into od_evaluation(tenant_id,evaluation_id,threshold_id,as_of,window_start,case_count,completeness_percent,outcome,evaluated_by) values (?,?,?,current_date,current_date-13,3,100.0,'THRESHOLD_EXCEEDED','fixture')", c.tenant(), ev, th);
        adminSql("insert into ob_incident(tenant_id,incident_id,incident_ref,evaluation_id,condition_code,commander,opened_by) values (?,?,?,?,'B50','fixture-cmd','fixture')", c.tenant(), inc, "OB-" + inc.toString().substring(0, 8), ev);
        adminSql("insert into ob_state(tenant_id,incident_id,state,actor) values (?,?,'INVESTIGATING','fixture')", c.tenant(), inc);
        if (confirmed) adminSql("insert into ob_state(tenant_id,incident_id,state,protocol_ref,actor) values (?,?,'CONFIRMED','protocol:fixture','fixture')", c.tenant(), inc);
        return inc;
    }
    private EmergencyView open(Ctx c, String coordinator) { return svc.open(c.as(coordinator), UUID.randomUUID(), "EM-" + UUID.randomUUID().toString().substring(0, 8), "Synthetic cholera emergency", null); }
    private static Instant in(int days) { return Instant.now().plus(days, ChronoUnit.DAYS); }

    @Test void declareLevelAssignResourcesAndCommunicationsThenCloseWithIndependentReview() { // MS-31-T01
        Ctx c = ctx();
        UUID inc = incident(c, true), id = UUID.randomUUID();
        var opened = svc.open(c.as(c.c1()), id, "EM-0001", "Synthetic cholera emergency", inc);
        assertEquals("OPEN", opened.status()); assertEquals(inc, opened.incidentId()); assertNull(opened.level(), "opening never declares a level"); assertEquals(c.c1(), opened.coordinator());
        assertEquals(opened, svc.open(c.as(c.c1()), id, "EM-0001", "Synthetic cholera emergency", inc), "a replay returns the stored emergency");
        // Escalation: a coordinator asks, only the authority declares.
        UUID r1 = UUID.randomUUID();
        var asked = svc.requestLevel(c.as(c.c1()), id, r1, "LEVEL_2", "cases_rising");
        assertNull(asked.level()); assertEquals("PENDING", asked.levelRequests().getFirst().state());
        assertEquals("LEVEL_2", svc.decideLevel(c.as(c.auth()), id, r1, "DECLARE", "authority:decree-1").level());
        UUID r2 = UUID.randomUUID();
        svc.requestLevel(c.as(c.c1()), id, r2, "LEVEL_3", "spread_to_second_region");
        var escalated = svc.decideLevel(c.as(c.auth()), id, r2, "DECLARE", "authority:decree-2");
        assertEquals("LEVEL_3", escalated.level()); assertEquals(2, escalated.levelRequests().size());
        // Action owners.
        UUID a1 = UUID.randomUUID(), a2 = UUID.randomUUID();
        svc.assignAction(c.as(c.c1()), id, a1, "Open treatment centre", c.district(), in(2)); svc.assignAction(c.as(c.c1()), id, a2, "Brief the press", c.c1(), in(3));
        svc.completeAction(c.as(c.district()), id, a1, "outcome:centre-open");
        var waived = svc.waiveAction(c.as(c.c1()), id, a2, "superseded_by_communication");
        assertTrue(waived.actions().stream().allMatch(a -> !a.state().equals("PENDING")));
        // Resource request approved by the authority and fulfilled by a different coordinator.
        UUID res = UUID.randomUUID();
        svc.requestResource(c.as(c.c1()), id, res, "oral_rehydration_kits", 500);
        assertEquals("APPROVED", svc.decideResource(c.as(c.auth()), id, res, "APPROVE").resources().getFirst().state());
        var fulfilled = svc.fulfilResource(c.as(c.c2()), id, res, "delivery:syn-1");
        assertEquals("FULFILLED", fulfilled.resources().getFirst().state()); assertEquals("delivery:syn-1", fulfilled.resources().getFirst().fulfilmentRef());
        // Official communication: drafted, approved by a reviewer, then issued.
        UUID comm = UUID.randomUUID();
        assertEquals("DRAFT", svc.draftCommunication(c.as(c.c1()), id, comm, "general_public", "text:press-release-1").communications().getFirst().state());
        assertEquals("APPROVED", svc.approveCommunication(c.as(c.reviewer()), id, comm, "APPROVE").communications().getFirst().state());
        assertEquals("ISSUED", svc.issueCommunication(c.as(c.c1()), id, comm).communications().getFirst().state());
        var rep = svc.report(c.as(c.auth()));
        assertEquals(1, rep.open()); assertEquals(1, rep.level3()); assertEquals(0, rep.undeclared()); assertEquals(0, rep.resourcesUnfulfilled()); assertEquals(1, rep.communicationsIssued()); assertEquals(0, rep.communicationsPendingApproval()); assertEquals(0, rep.actionsOverdue());
        // Close with an independent review.
        var closed = svc.close(c.as(c.auth()), id, "review:after-action-1");
        assertEquals("CLOSED", closed.status()); assertEquals("review:after-action-1", closed.reviewRef()); assertEquals(closed, svc.detail(c.as(c.district()), id));
        assertEquals(1, svc.emergencies(c.as(c.reviewer())).size());
        var after = svc.report(c.as(c.auth()));
        assertEquals(0, after.open()); assertEquals(1, after.closed()); assertEquals(1, after.communicationsIssued());
    }

    @Test void noDeclarationWithoutTheAuthorityAndNoOfficialCommunicationOrClosureWithoutIndependentApproval() { // MS-31-T02
        Ctx c = ctx();
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.open(c.as(c.c1()), UUID.randomUUID(), "EM-X1", "From an unconfirmed incident", incident(c, false)));
        assertEquals(1, denials(c.tenant(), "EMERGENCY_NEEDS_CONFIRMED_INCIDENT"));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.open(c.as(c.c1()), UUID.randomUUID(), "EM-X2", "No such incident", UUID.randomUUID()));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.open(c.as(c.auth()), UUID.randomUUID(), "EM-X3", "An authority is not a coordinator", null));
        EmergencyView e = open(c, c.c1()); UUID id = e.emergencyId();
        UUID r1 = UUID.randomUUID();
        svc.requestLevel(c.as(c.c1()), id, r1, "LEVEL_1", "first_cases");
        assertNull(svc.detail(c.as(c.c1()), id).level(), "a request alone never declares");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.requestLevel(c.as(c.c1()), id, UUID.randomUUID(), "LEVEL_2", "x"), "one request at a time");
        // Declaring needs the authority role with step-up, and someone other than the requester.
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decideLevel(c.as(c.c1()), id, r1, "DECLARE", "authority:d1"), "a coordinator cannot declare");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decideLevel(c.as(c.district()), id, r1, "DECLARE", "authority:d1"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decideLevel(principal(c.tenant(), c.auth(), false), id, r1, "DECLARE", "authority:d1"), "declaring needs step-up");
        assertEquals(1, denials(c.tenant(), "STEP_UP_REQUIRED"));
        assertThrows(IllegalArgumentException.class, () -> svc.decideLevel(c.as(c.auth()), id, r1, "DECLARE", null), "an authority reference is required");
        EmergencyView own = open(c, c.both()); UUID r2 = UUID.randomUUID();
        svc.requestLevel(c.as(c.both()), own.emergencyId(), r2, "LEVEL_3", "own_request");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decideLevel(c.as(c.both()), own.emergencyId(), r2, "DECLARE", "authority:self"), "the requester cannot declare even with the authority role");
        assertEquals(1, denials(c.tenant(), "REQUESTER_CANNOT_DECIDE"));
        assertNull(svc.detail(c.as(c.both()), own.emergencyId()).level(), "every refusal leaves the level undeclared");
        svc.decideLevel(c.as(c.auth()), id, r1, "DECLARE", "authority:d1");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.requestLevel(c.as(c.c1()), id, UUID.randomUUID(), "LEVEL_1", "same"), "the level is already in force");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.decideLevel(c.as(c.auth()), id, r1, "REJECT", "authority:d1"), "a declaration is not flipped");
        // Resources: the requester cannot approve or fulfil their own request; fulfilment needs approval.
        UUID res = UUID.randomUUID();
        svc.requestResource(c.as(c.both()), own.emergencyId(), res, "vaccines", 100);
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decideResource(c.as(c.both()), own.emergencyId(), res, "APPROVE"));
        assertEquals(2, denials(c.tenant(), "REQUESTER_CANNOT_DECIDE"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.fulfilResource(c.as(c.c2()), own.emergencyId(), res, "delivery:early"), "not approved yet");
        assertEquals(1, denials(c.tenant(), "RESOURCE_NOT_APPROVED"));
        svc.decideResource(c.as(c.auth()), own.emergencyId(), res, "APPROVE");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.fulfilResource(c.as(c.both()), own.emergencyId(), res, "delivery:self"));
        assertEquals(1, denials(c.tenant(), "REQUESTER_CANNOT_FULFIL"));
        assertEquals("APPROVED", svc.detail(c.as(c.both()), own.emergencyId()).resources().getFirst().state());
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decideResource(c.as(c.c2()), own.emergencyId(), res, "APPROVE"), "approval needs the authority");
        // Communications: unapproved or rejected drafts are never official; the author cannot approve.
        UUID cm1 = UUID.randomUUID(), cm2 = UUID.randomUUID();
        svc.draftCommunication(c.as(c.both()), own.emergencyId(), cm1, "health_workers", "text:alert-1"); svc.draftCommunication(c.as(c.c1()), id, cm2, "general_public", "text:alert-2");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.issueCommunication(c.as(c.both()), own.emergencyId(), cm1), "not approved");
        assertEquals(1, denials(c.tenant(), "COMMUNICATION_NOT_APPROVED"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.approveCommunication(c.as(c.both()), own.emergencyId(), cm1, "APPROVE"), "the author cannot approve their own text");
        assertEquals(1, denials(c.tenant(), "AUTHOR_CANNOT_APPROVE"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.approveCommunication(c.as(c.c1()), id, cm2, "APPROVE"), "a coordinator is not a reviewer");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.approveCommunication(c.as(c.auth()), id, cm2, "APPROVE"));
        svc.approveCommunication(c.as(c.reviewer()), id, cm2, "REJECT");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.issueCommunication(c.as(c.c1()), id, cm2), "a rejected draft stays unofficial");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.approveCommunication(c.as(c.reviewer()), id, cm2, "APPROVE"), "a decision is not flipped");
        assertEquals(1, svc.report(c.as(c.auth())).communicationsPendingApproval(), "only the other draft is still waiting");
        assertEquals(0, svc.report(c.as(c.auth())).communicationsIssued());
        // Actions and closing.
        UUID act = UUID.randomUUID();
        svc.assignAction(c.as(c.c1()), id, act, "Distribute chlorine", c.district(), in(1));
        assertThrows(IllegalArgumentException.class, () -> svc.assignAction(c.as(c.c1()), id, UUID.randomUUID(), "Late", c.district(), Instant.now().minusSeconds(60)), "a due time in the past");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.completeAction(c.as(c.c2()), id, act, "outcome:x"), "neither the owner nor the coordinator");
        assertEquals(1, denials(c.tenant(), "NOT_ACTION_OWNER"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.close(c.as(c.auth()), id, "review:r1"), "an open action");
        assertEquals(1, denials(c.tenant(), "OPEN_ACTIONS_REMAIN"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.close(c.as(c.c1()), id, "review:r1"), "a coordinator cannot close");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.close(principal(c.tenant(), c.auth(), false), id, "review:r1"), "closing needs step-up");
        svc.waiveAction(c.as(c.c1()), id, act, "no_longer_needed");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.completeAction(c.as(c.district()), id, act, "outcome:late"), "a waived action stays waived");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.close(c.as(c.both()), own.emergencyId(), "review:self"), "the coordinator cannot review their own emergency");
        assertEquals(1, denials(c.tenant(), "REVIEWER_IS_COORDINATOR"));
        assertEquals("CLOSED", svc.close(c.as(c.auth()), id, "review:r1").status());
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.assignAction(c.as(c.c1()), id, UUID.randomUUID(), "After close", c.district(), in(1)), "a closed emergency is read-only");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.draftCommunication(c.as(c.c1()), id, UUID.randomUUID(), "general_public", "text:after-close"));
    }

    @Test void replaysConflictsRolesAndTenantIsolation() { // MS-31-T03
        Ctx a = ctx(), b = ctx();
        UUID id = UUID.randomUUID();
        var e = svc.open(a.as(a.c1()), id, "EM-A1", "Synthetic emergency", null);
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.open(a.as(a.c1()), id, "EM-A2", "Synthetic emergency", null), "same id, different reference");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.open(a.as(a.c1()), UUID.randomUUID(), "EM-A1", "Another", null), "a reference is never reused");
        UUID inc = incident(a, true);
        var fromInc = svc.open(a.as(a.c1()), UUID.randomUUID(), "EM-INC", "From incident", inc);
        assertEquals(fromInc, svc.open(a.as(a.c1()), UUID.randomUUID(), "EM-INC2", "Again", inc), "one emergency per incident");
        UUID r = UUID.randomUUID();
        var asked = svc.requestLevel(a.as(a.c1()), id, r, "LEVEL_1", "first_cases");
        assertEquals(asked, svc.requestLevel(a.as(a.c1()), id, r, "LEVEL_1", "first_cases"), "level request replay");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.requestLevel(a.as(a.c1()), id, r, "LEVEL_2", "first_cases"));
        var declared = svc.decideLevel(a.as(a.auth()), id, r, "DECLARE", "authority:d1");
        assertEquals(declared, svc.decideLevel(a.as(a.auth()), id, r, "DECLARE", "authority:d1"), "declaration replay");
        UUID act = UUID.randomUUID(); Instant due = in(2);
        var withAction = svc.assignAction(a.as(a.c1()), id, act, "Trace contacts", a.district(), due);
        assertEquals(withAction, svc.assignAction(a.as(a.c1()), id, act, "Trace contacts", a.district(), due), "action replay");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.assignAction(a.as(a.c1()), id, act, "Other title", a.district(), due));
        var done = svc.completeAction(a.as(a.district()), id, act, "outcome:done");
        assertEquals(done, svc.completeAction(a.as(a.district()), id, act, "outcome:done"), "completing twice changes nothing");
        UUID res = UUID.randomUUID();
        var rq = svc.requestResource(a.as(a.c1()), id, res, "tents", 10);
        assertEquals(rq, svc.requestResource(a.as(a.c1()), id, res, "tents", 10), "resource replay");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.requestResource(a.as(a.c1()), id, res, "tents", 11));
        var ap = svc.decideResource(a.as(a.auth()), id, res, "APPROVE");
        assertEquals(ap, svc.decideResource(a.as(a.auth()), id, res, "APPROVE"));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.decideResource(a.as(a.auth()), id, res, "REJECT"));
        var fu = svc.fulfilResource(a.as(a.c2()), id, res, "delivery:1");
        assertEquals(fu, svc.fulfilResource(a.as(a.c2()), id, res, "delivery:1"), "fulfilment replay");
        UUID cm = UUID.randomUUID();
        var dr = svc.draftCommunication(a.as(a.c1()), id, cm, "general_public", "text:1");
        assertEquals(dr, svc.draftCommunication(a.as(a.c1()), id, cm, "general_public", "text:1"), "draft replay");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.draftCommunication(a.as(a.c1()), id, cm, "health_workers", "text:1"));
        svc.approveCommunication(a.as(a.reviewer()), id, cm, "APPROVE");
        var is = svc.issueCommunication(a.as(a.c1()), id, cm);
        assertEquals(is, svc.issueCommunication(a.as(a.c1()), id, cm), "issuing twice changes nothing");
        var cl = svc.close(a.as(a.auth()), id, "review:r1");
        assertEquals(cl, svc.close(a.as(a.auth()), id, "review:r1"), "closing twice changes nothing");
        // Roles: each action is limited to its role, and an unknown person has nothing.
        assertThrows(FoundationExceptions.Denied.class, () -> svc.requestLevel(a.as(a.district()), id, UUID.randomUUID(), "LEVEL_2", "x"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.requestResource(a.as(a.auth()), id, UUID.randomUUID(), "tents", 1));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.issueCommunication(a.as(a.reviewer()), id, cm), "a reviewer cannot issue");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.emergencies(a.as(subject("none"))));
        assertTrue(denials(a.tenant(), "NO_ACTIVE_GRANT") >= 1);
        // Tenant isolation.
        assertThrows(FoundationExceptions.Missing.class, () -> svc.detail(b.as(b.c1()), id));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.requestLevel(b.as(b.c1()), id, UUID.randomUUID(), "LEVEL_1", "x"));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.close(b.as(b.auth()), id, "review:x"));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.open(b.as(b.c1()), UUID.randomUUID(), "EM-B1", "Other tenant's incident", inc));
        assertTrue(svc.emergencies(b.as(b.c1())).isEmpty()); assertEquals(0, svc.report(b.as(b.auth())).emergencies());
        open(b, b.c1());
        assertEquals(1, svc.emergencies(b.as(b.c1())).size()); assertEquals(2, svc.emergencies(a.as(a.c1())).size());
        assertEquals("EM-A1", e.emergencyRef());
    }
}

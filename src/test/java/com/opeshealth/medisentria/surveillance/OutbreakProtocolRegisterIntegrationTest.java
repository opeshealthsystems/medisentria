package com.opeshealth.medisentria.surveillance;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.surveillance.OutbreakResponseService.*;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** MS-07 versioned protocol register: proposal and approval by different people; confirmation/rule-out only under an approved protocol version for the condition. Synthetic data. */
class OutbreakProtocolRegisterIntegrationTest extends FoundationTestBase {
    @Autowired OutbreakResponseService svc;

    private record Ctx(UUID tenant, String cmd, String district, String reviewer, String reviewer2) { Principal as(String who) { return principal(tenant, who); } }
    private Ctx ctx() {
        UUID t = UUID.randomUUID();
        Ctx c = new Ctx(t, subject("cmd"), subject("dis"), subject("rev"), subject("rev2"));
        grant(t, c.cmd(), "incident_commander", "outbreak_response"); grant(t, c.district(), "district_officer", "outbreak_response");
        grant(t, c.reviewer(), "government_reviewer", "outbreak_response"); grant(t, c.reviewer2(), "government_reviewer", "outbreak_response");
        return c;
    }
    /** An investigating B50 incident with one linked case (MS-06 evaluation and episode are fixtures). */
    private UUID investigating(Ctx c) {
        UUID th = UUID.randomUUID(), ev = UUID.randomUUID(), e = UUID.randomUUID();
        adminSql("insert into od_threshold(tenant_id,threshold_id,condition_code,window_days,min_cases,min_completeness_percent,version_label,proposed_by) values (?,?,'B50',14,1,1,?,'fixture')", c.tenant(), th, "v" + th.toString().substring(0, 6));
        adminSql("insert into od_evaluation(tenant_id,evaluation_id,threshold_id,as_of,window_start,case_count,completeness_percent,outcome,evaluated_by) values (?,?,?,current_date,current_date-13,3,100.0,'THRESHOLD_EXCEEDED','fixture')", c.tenant(), ev, th);
        adminSql("insert into od_review(tenant_id,evaluation_id,decision,actor) values (?,?,'INVESTIGATE','fixture')", c.tenant(), ev);
        adminSql("insert into disease_episode(tenant_id,episode_id,patient_link,code_system,code_version,condition_code,opened_by) values (?,?,?,'ICD-10-WHO','2019','B50','fixture')", c.tenant(), e, "link:" + e);
        UUID id = UUID.randomUUID();
        svc.open(c.as(c.district()), id, "OB-" + id.toString().substring(0, 8), ev, c.cmd());
        svc.investigate(c.as(c.cmd()), id);
        svc.linkCase(c.as(c.cmd()), id, e);
        return id;
    }
    private ProtocolCommand proto(String ref, String condition, String steps) { return new ProtocolCommand(UUID.randomUUID(), ref, condition, "Malaria outbreak investigation", steps); }

    @Test void versionedProtocolsApprovedByAnotherPersonGovernConfirmation() {
        Ctx c = ctx();
        UUID incident = investigating(c);
        // Not registered yet: the decision is refused and audited, the incident stays under investigation.
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decide(c.as(c.reviewer()), incident, "CONFIRM", "protocol:malaria-ob"));
        assertEquals(1, denials(c.tenant(), "PROTOCOL_NOT_APPROVED"));
        var v1 = svc.proposeProtocol(c.as(c.cmd()), proto("protocol:malaria-ob", "B50", "1. Verify diagnosis. 2. Line list. 3. Vector survey."));
        assertEquals(1, v1.version()); assertEquals("PROPOSED", v1.state());
        // Proposed is not approved.
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decide(c.as(c.reviewer()), incident, "CONFIRM", "protocol:malaria-ob"));
        // Only a reviewer approves, never the proposer (a reviewer who proposed cannot approve their own).
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decideProtocol(c.as(c.cmd()), v1.protocolId(), "APPROVE", "approval:x"));
        var own = svc.proposeProtocol(c.as(c.reviewer2()), proto("protocol:malaria-ob", "B50", "reviewer drafted"));
        assertEquals(2, own.version());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decideProtocol(c.as(c.reviewer2()), own.protocolId(), "APPROVE", "approval:self"));
        assertEquals(1, denials(c.tenant(), "SELF_APPROVAL"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decideProtocol(principal(c.tenant(), c.reviewer(), false), v1.protocolId(), "APPROVE", "approval:nomfa"), "approval needs step-up");
        assertEquals("APPROVED", svc.decideProtocol(c.as(c.reviewer()), v1.protocolId(), "APPROVE", "approval:v1").state());
        // A protocol for another condition does not cover this incident.
        var other = svc.proposeProtocol(c.as(c.cmd()), proto("protocol:cholera-ob", "A00", "steps"));
        svc.decideProtocol(c.as(c.reviewer()), other.protocolId(), "APPROVE", "approval:a00");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decide(c.as(c.reviewer2()), incident, "CONFIRM", "protocol:cholera-ob"));
        // Confirmation records the approved version in force.
        var confirmed = svc.decide(c.as(c.reviewer2()), incident, "CONFIRM", "protocol:malaria-ob");
        assertEquals("CONFIRMED", confirmed.status()); assertEquals("protocol:malaria-ob", confirmed.protocolRef()); assertEquals(1, confirmed.protocolVersion());
        // Version 2 approved later governs new decisions; version 1 stays in the register, no longer in force; the decided incident keeps version 1.
        svc.decideProtocol(c.as(c.reviewer()), own.protocolId(), "APPROVE", "approval:v2");
        var list = svc.protocols(c.as(c.district())).stream().filter(p -> p.protocolRef().equals("protocol:malaria-ob")).toList();
        assertEquals(List.of(2, 1), list.stream().map(ProtocolView::version).toList());
        assertEquals(List.of(true, false), list.stream().map(ProtocolView::inForce).toList());
        assertEquals(1, svc.detail(c.as(c.district()), incident).protocolVersion());
        UUID second = investigating(c);
        assertEquals(2, svc.decide(c.as(c.reviewer()), second, "RULE_OUT", "protocol:malaria-ob").protocolVersion());
        // A decided version cannot be decided again differently.
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.decideProtocol(c.as(c.reviewer()), v1.protocolId(), "REJECT", "approval:late"));
    }

    @Test void protocolRegisterIsValidatedTenantIsolatedAndReplaySafe() {
        Ctx a = ctx(), b = ctx();
        assertThrows(IllegalArgumentException.class, () -> svc.proposeProtocol(a.as(a.cmd()), proto("protocol:x", "B50", "s".repeat(4001))));
        assertThrows(IllegalArgumentException.class, () -> svc.proposeProtocol(a.as(a.cmd()), proto("not a ref", "B50", "steps")));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.proposeProtocol(a.as(subject("none")), proto("protocol:x", "B50", "steps")));
        var cmd = proto("protocol:x", "B50", "steps");
        var v = svc.proposeProtocol(a.as(a.cmd()), cmd);
        assertEquals(v, svc.proposeProtocol(a.as(a.cmd()), cmd), "identical replay");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.proposeProtocol(a.as(a.cmd()), new ProtocolCommand(cmd.protocolId(), "protocol:x", "B50", cmd.title(), "other steps")));
        svc.decideProtocol(a.as(a.reviewer()), v.protocolId(), "APPROVE", "approval:x");
        // Another tenant cannot see it, decide it, or confirm under it.
        assertTrue(svc.protocols(b.as(b.district())).isEmpty());
        assertThrows(FoundationExceptions.Missing.class, () -> svc.decideProtocol(b.as(b.reviewer()), v.protocolId(), "REJECT", "approval:y"));
        UUID incident = investigating(b);
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decide(b.as(b.reviewer()), incident, "CONFIRM", "protocol:x"));
        assertEquals(1, svc.proposeProtocol(b.as(b.cmd()), proto("protocol:x", "B50", "steps")).version(), "each tenant numbers its own versions");
    }

    @Test void aReferenceStaysBoundToItsConditionSoAnotherConditionCannotSupersedeIt() {
        Ctx c = ctx();
        UUID incident = investigating(c);
        var b50 = svc.proposeProtocol(c.as(c.cmd()), proto("protocol:shared", "B50", "B50 steps"));
        svc.decideProtocol(c.as(c.reviewer()), b50.protocolId(), "APPROVE", "approval:b50");
        // A new version of the same reference for another condition is refused and audited; the B50 version stays in force.
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.proposeProtocol(c.as(c.cmd()), proto("protocol:shared", "A00", "A00 steps")));
        assertEquals(1, denials(c.tenant(), "PROTOCOL_CONDITION_MISMATCH"));
        assertTrue(svc.protocols(c.as(c.district())).stream().filter(p -> p.protocolId().equals(b50.protocolId())).findFirst().orElseThrow().inForce());
        assertEquals("CONFIRMED", svc.decide(c.as(c.reviewer2()), incident, "CONFIRM", "protocol:shared").status());
    }
}

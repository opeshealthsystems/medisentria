package com.opeshealth.medisentria.surveillance;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.surveillance.SurveillanceService.*;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** MS-03 versioned case-definition register: numbered versions per exact code, proposal and approval by different people, newest approved version governs new signals. Synthetic data. */
class CaseDefinitionRegisterIntegrationTest extends FoundationTestBase {
    @Autowired SurveillanceService svc;
    static final String SYSTEM = "ICD-10-WHO", VERSION = "2019";

    private record Ctx(UUID tenant, String proposer, String approver, String officer) { Principal as(String who) { return principal(tenant, who); } }
    private Ctx ctx() {
        UUID t = UUID.randomUUID();
        Ctx c = new Ctx(t, subject("pol"), subject("apr"), subject("off"));
        grant(t, c.proposer(), "government_reviewer", "disease_surveillance");
        grant(t, c.approver(), "government_reviewer", "disease_surveillance");
        grant(t, c.officer(), "surveillance_officer", "disease_surveillance");
        return c;
    }
    private PolicyCommand def(String code, String criteria) { return new PolicyCommand(UUID.randomUUID(), SYSTEM, VERSION, code, 24, "synthetic-legal-basis", 21, criteria); }
    private IngestCommand ingest(String code) { return new IngestCommand(UUID.randomUUID(), "evidence:" + UUID.randomUUID(), "v1", "link:syn", SYSTEM, VERSION, code, Instant.now()); }

    private PolicyView find(Ctx c, UUID id) { return svc.policies(c.as(c.approver())).stream().filter(p -> p.policyId().equals(id)).findFirst().orElseThrow(); }

    @Test void versionsAreNumberedPerCodeAndTheNewestApprovedVersionGoverns() {
        Ctx c = ctx();
        var v1 = svc.proposePolicy(c.as(c.proposer()), def("A00", "Suspected: acute watery diarrhoea. Confirmed: culture positive."));
        assertEquals(1, v1.definitionVersion()); assertEquals("PROPOSED", v1.state()); assertFalse(v1.effective());
        assertEquals("Suspected: acute watery diarrhoea. Confirmed: culture positive.", v1.criteria());
        svc.decidePolicy(c.as(c.approver()), v1.policyId(), "APPROVE", "approval:v1");
        assertTrue(find(c, v1.policyId()).effective());
        var s1 = svc.ingest(c.as(c.officer()), ingest("A00"));
        assertEquals(v1.policyId(), s1.policyId()); assertEquals(1, s1.casePolicyVersion());
        // Another code starts its own numbering.
        assertEquals(1, svc.proposePolicy(c.as(c.proposer()), def("A01", "Suspected: fever.")).definitionVersion());
        var v2 = svc.proposePolicy(c.as(c.proposer()), def("A00", "Suspected: acute watery diarrhoea with dehydration. Confirmed: culture or PCR positive."));
        assertEquals(2, v2.definitionVersion());
        // Until version 2 is approved, version 1 stays in force.
        assertEquals(1, svc.ingest(c.as(c.officer()), ingest("A00")).casePolicyVersion());
        // The proposer can never approve their own version.
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decidePolicy(c.as(c.proposer()), v2.policyId(), "APPROVE", "approval:self"));
        assertEquals("PROPOSED", find(c, v2.policyId()).state());
        assertEquals(1, denials(c.tenant(), "SELF_APPROVAL"));
        svc.decidePolicy(c.as(c.approver()), v2.policyId(), "APPROVE", "approval:v2");
        var s2 = svc.ingest(c.as(c.officer()), ingest("A00"));
        assertEquals(v2.policyId(), s2.policyId()); assertEquals(2, s2.casePolicyVersion());
        // Earlier signals keep the version they were evaluated under; version 1 is kept, no longer effective.
        assertEquals(1, svc.signalDetail(c.as(c.officer()), s1.signalId()).casePolicyVersion());
        var old = find(c, v1.policyId());
        assertEquals("APPROVED", old.state()); assertFalse(old.effective());
        // A version proposed earlier but decided after a newer one was approved cannot become effective.
        var v3 = svc.proposePolicy(c.as(c.proposer()), def("A00", "v3"));
        var v4 = svc.proposePolicy(c.as(c.proposer()), def("A00", "v4"));
        assertEquals(List.of(3, 4), List.of(v3.definitionVersion(), v4.definitionVersion()));
        svc.decidePolicy(c.as(c.approver()), v4.policyId(), "APPROVE", "approval:v4");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decidePolicy(c.as(c.approver()), v3.policyId(), "APPROVE", "approval:v3"));
        assertEquals(1, denials(c.tenant(), "SUPERSEDED_VERSION"));
        assertEquals("REJECTED", svc.decidePolicy(c.as(c.approver()), v3.policyId(), "REJECT", "approval:v3-reject").state());
        // The register lists every version, newest first per code, with its criteria.
        var register = svc.policies(c.as(c.officer())).stream().filter(p -> p.diseaseCode().equals("A00")).toList();
        assertEquals(List.of(4, 3, 2, 1), register.stream().map(PolicyView::definitionVersion).toList());
        assertEquals(List.of(true, false, false, false), register.stream().map(PolicyView::effective).toList());
    }

    @Test void criteriaAreValidatedRoleDeniedAndTenantIsolated() {
        Ctx a = ctx(), b = ctx();
        assertThrows(IllegalArgumentException.class, () -> svc.proposePolicy(a.as(a.proposer()), def("A00", "x".repeat(2001))));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.proposePolicy(a.as(a.officer()), def("A00", "officer cannot author")));
        var v1 = svc.proposePolicy(a.as(a.proposer()), def("A00", "criteria"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decidePolicy(a.as(a.officer()), v1.policyId(), "APPROVE", "approval:x"));
        // Identical replay returns the same version; reuse of the id for other criteria is a conflict.
        PolicyCommand same = new PolicyCommand(v1.policyId(), SYSTEM, VERSION, "A00", 24, "synthetic-legal-basis", 21, "criteria");
        assertEquals(v1, svc.proposePolicy(a.as(a.proposer()), same));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.proposePolicy(a.as(a.proposer()), new PolicyCommand(v1.policyId(), SYSTEM, VERSION, "A00", 24, "synthetic-legal-basis", 21, "other")));
        // Another tenant numbers independently and cannot see or decide this version.
        assertEquals(1, svc.proposePolicy(b.as(b.proposer()), def("A00", "criteria")).definitionVersion());
        assertThrows(FoundationExceptions.Missing.class, () -> svc.decidePolicy(b.as(b.approver()), v1.policyId(), "APPROVE", "approval:x"));
        assertEquals(1, svc.policies(b.as(b.officer())).size());
    }

    @Test void pendingAndInForceVersionsStayVisibleBeyondTheListCap() {
        Ctx c = ctx();
        // 201 older, decided versions of an alphabetically earlier condition (fixture rows), then one pending version of a later condition.
        for (int i = 1; i <= 201; i++) {
            UUID id = UUID.randomUUID();
            adminSql("insert into case_policy(tenant_id,policy_id,code_system,code_version,disease_code,notify_within_hours,legal_basis,episode_window_days,proposed_by,definition_version,criteria)"
                + " values (?,?,?,?,'A00',24,'basis',21,'fixture',?,'old')", c.tenant(), id, SYSTEM, VERSION, i);
            adminSql("insert into case_policy_event(tenant_id,policy_id,state,actor,approval_ref) values (?,?,'APPROVED','fixture2','fixture:approval')", c.tenant(), id);
        }
        var pending = svc.proposePolicy(c.as(c.proposer()), def("B50", "Suspected: fever in an endemic area."));
        var list = svc.policies(c.as(c.approver()));
        assertEquals(202, list.size(), "the array method returns every version: pending and in force first, then the history");
        assertEquals(pending.policyId(), list.getFirst().policyId(), "a pending version is always on the first page");
        var firstPage = svc.policiesPage(c.as(c.approver()), null, 50);
        assertEquals(pending.policyId(), firstPage.items().getFirst().policyId());
        assertTrue(firstPage.items().stream().anyMatch(p -> p.diseaseCode().equals("A00") && p.definitionVersion() == 201 && p.effective()), "the version in force is on the first page");
        assertEquals(52, firstPage.items().size(), "pending + in force + 50 history rows"); assertNotNull(firstPage.nextCursor());
        var seen = new java.util.HashSet<java.util.UUID>(); firstPage.items().forEach(p -> seen.add(p.policyId()));
        String cur = firstPage.nextCursor();
        while (cur != null) { var pg = svc.policiesPage(c.as(c.approver()), cur, 50); for (var p : pg.items()) assertTrue(seen.add(p.policyId()), "repeated"); cur = pg.nextCursor(); }
        assertEquals(202, seen.size(), "every version once across the pages");
        assertTrue(list.stream().anyMatch(p -> p.diseaseCode().equals("A00") && p.definitionVersion() == 201 && p.effective()), "the version in force stays listed");
        assertEquals("APPROVED", svc.decidePolicy(c.as(c.approver()), pending.policyId(), "APPROVE", "approval:b50").state());
    }
}

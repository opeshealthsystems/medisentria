package com.opeshealth.medisentria.governance;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.governance.ConsentGovernanceService.*;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** CORE-08-T01..T03 against PostgreSQL. Consent source references stand in for OHN records (synthetic). */
class ConsentGovernanceIntegrationTest extends FoundationTestBase {
    @Autowired ConsentGovernanceService svc;

    private record Ctx(UUID tenant, String officer, String officer2, String reviewer) { Principal as(String who) { return principal(tenant, who); } }
    private Ctx ctx() {
        UUID t = UUID.randomUUID();
        Ctx c = new Ctx(t, subject("po"), subject("po"), subject("rev"));
        grant(t, c.officer(), "privacy_officer", "information_governance"); grant(t, c.officer2(), "privacy_officer", "information_governance");
        grant(t, c.reviewer(), "government_reviewer", "information_governance");
        return c;
    }
    private static String ref() { return "POL-" + UUID.randomUUID().toString().substring(0, 8); }
    private PolicyView consentPolicy(Ctx c, String ref, int version) {
        return svc.register(c.as(c.officer()), UUID.randomUUID(), ref, version, "research_followup", "controller:moh", "CONSENT", null, false, "programme:malaria-cohort", "recipient:research-unit", "RET-5Y");
    }
    private PolicyView statutePolicy(Ctx c) {
        return svc.register(c.as(c.officer()), UUID.randomUUID(), ref(), 1, "notifiable_disease", "controller:moh", "STATUTE", "statute:public-health-act-s12", true, "tenant", "recipient:district", "RET-10Y");
    }

    @Test void registerConsentActivateWithdrawPropagateAndRightsCases() { // CORE-08-T01
        Ctx c = ctx();
        UUID id = UUID.randomUUID();
        var draft = svc.register(c.as(c.officer()), id, "POL-COHORT", 1, "research_followup", "controller:moh", "CONSENT", null, false, "programme:malaria-cohort", "recipient:research-unit", "RET-5Y");
        assertEquals("DRAFT", draft.status()); assertNull(draft.approvalRef());
        var active = svc.transition(c.as(c.reviewer()), id, "ACTIVE", "approval:dpo-2026-01");
        assertEquals("ACTIVE", active.status()); assertEquals("approval:dpo-2026-01", active.approvalRef());
        UUID consent = UUID.randomUUID();
        var withConsent = svc.recordConsent(c.as(c.officer()), id, consent, "subject:syn-001", "CONSENT", "ohn:consent:syn-001");
        assertEquals(1, withConsent.consents().size()); assertFalse(withConsent.consents().getFirst().withdrawn());
        var withdrawn = svc.withdraw(c.as(c.officer()), id, consent, "ohn:withdrawal:syn-001");
        assertTrue(withdrawn.consents().getFirst().withdrawn(), "the evidence is kept and marked withdrawn");
        assertEquals(1, withdrawn.notices().size()); assertEquals("recipient:research-unit", withdrawn.notices().getFirst().recipientRef()); assertFalse(withdrawn.notices().getFirst().acknowledged());
        assertEquals(1, svc.report(c.as(c.reviewer())).noticesPending());
        var acked = svc.acknowledgeNotice(c.as(c.officer()), id, withdrawn.notices().getFirst().noticeId(), "receipt:research-unit-1");
        assertTrue(acked.notices().getFirst().acknowledged());
        UUID kase = UUID.randomUUID();
        svc.openRightsCase(c.as(c.officer()), id, kase, "subject:syn-001", "ERASURE");
        var decided = svc.decideRightsCase(c.as(c.reviewer()), id, kase, "FULFILLED", "decision:erasure-1");
        assertEquals("FULFILLED", decided.rightsCases().getFirst().outcome());
        // A new version replaces the active one.
        var v2 = svc.register(c.as(c.officer()), UUID.randomUUID(), "POL-COHORT", 2, "research_followup", "controller:moh", "CONSENT", null, false, "programme:malaria-cohort", "recipient:research-unit", "RET-5Y");
        svc.transition(c.as(c.reviewer()), v2.policyId(), "ACTIVE", "approval:dpo-2026-02");
        assertEquals("RETIRED", svc.detail(c.as(c.reviewer()), id).status());
        assertEquals(2, svc.policies(c.as(c.officer())).size());
        var rep = svc.report(c.as(c.reviewer()));
        assertEquals(2, rep.policies()); assertEquals(1, rep.active()); assertEquals(1, rep.retired()); assertEquals(1, rep.consents()); assertEquals(1, rep.withdrawn());
        assertEquals(0, rep.noticesPending()); assertEquals(0, rep.rightsOpen()); assertEquals(1, rep.rightsDecided());
    }

    @Test void consentIsNoStatutorySubstituteRevocationPropagatesAndLawfulEvidenceIsNotErased() { // CORE-08-T02
        Ctx c = ctx();
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.register(c.as(c.officer()), UUID.randomUUID(), ref(), 1, "notifiable_disease", "controller:moh", "CONSENT", null, true, "tenant", "recipient:district", "RET-10Y"));
        assertEquals(1, denials(c.tenant(), "CONSENT_NOT_STATUTORY_SUBSTITUTE"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.register(c.as(c.officer()), UUID.randomUUID(), ref(), 1, "notifiable_disease", "controller:moh", "STATUTE", null, false, "tenant", "recipient:district", "RET-10Y"));
        assertEquals(1, denials(c.tenant(), "STATUTORY_REFERENCE_REQUIRED"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.register(c.as(c.officer()), UUID.randomUUID(), ref(), 1, "marketing", "controller:moh", "CONSENT", null, false, "ALL", "recipient:any", "RET-1Y"));
        assertEquals(1, denials(c.tenant(), "BLANKET_CONSENT_REFUSED"));
        var stat = statutePolicy(c); UUID sid = stat.policyId();
        // Activation: never by the author, and only with step-up.
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.transition(c.as(c.officer()), sid, "ACTIVE", "approval:self"));
        assertEquals(1, denials(c.tenant(), "REVIEWER_IS_AUTHOR"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.transition(principal(c.tenant(), c.reviewer(), false), sid, "ACTIVE", "approval:a1"));
        assertEquals(1, denials(c.tenant(), "STEP_UP_REQUIRED"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.recordConsent(c.as(c.officer()), sid, UUID.randomUUID(), "subject:s1", "LEGAL_MANDATE", "ohn:mandate:1"), "draft policy");
        assertEquals(1, denials(c.tenant(), "POLICY_NOT_ACTIVE"));
        assertEquals("DRAFT", svc.detail(c.as(c.reviewer()), sid).status(), "refusals leave the policy unchanged");
        svc.transition(c.as(c.reviewer()), sid, "ACTIVE", "approval:a1");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.recordConsent(c.as(c.officer()), sid, UUID.randomUUID(), "subject:s1", "CONSENT", "ohn:consent:x"), "consent on a statutory policy");
        assertEquals(2, denials(c.tenant(), "CONSENT_NOT_STATUTORY_SUBSTITUTE"));
        UUID mandate = UUID.randomUUID();
        svc.recordConsent(c.as(c.officer()), sid, mandate, "subject:s1", "LEGAL_MANDATE", "ohn:mandate:1");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.withdraw(c.as(c.officer()), sid, mandate, "ohn:w:1"));
        assertEquals(1, denials(c.tenant(), "MANDATE_NOT_WITHDRAWABLE"));
        // Erasure of lawful evidence is refused; restriction is the lawful outcome, and the opener cannot decide.
        UUID kase = UUID.randomUUID();
        svc.openRightsCase(c.as(c.officer()), sid, kase, "subject:s1", "ERASURE");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decideRightsCase(c.as(c.reviewer()), sid, kase, "FULFILLED", "decision:d1"));
        assertEquals(1, denials(c.tenant(), "ERASURE_OF_LAWFUL_EVIDENCE"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decideRightsCase(c.as(c.officer()), sid, kase, "RESTRICTED", "decision:self"));
        assertEquals(2, denials(c.tenant(), "REVIEWER_IS_AUTHOR"));
        assertEquals("RESTRICTED", svc.decideRightsCase(c.as(c.reviewer()), sid, kase, "RESTRICTED", "decision:d1").rightsCases().getFirst().outcome());
        assertEquals(1, adminCount("select count(*) from ig_consent where tenant_id=? and consent_id=?", c.tenant(), mandate), "the evidence still exists");
        assertThrows(Exception.class, () -> adminSql("delete from ig_consent where tenant_id=?", c.tenant()), "evidence tables are append-only");
        // Revocation creates a pending propagation notice that is counted until acknowledged.
        var cp = consentPolicy(c, ref(), 1); svc.transition(c.as(c.reviewer()), cp.policyId(), "ACTIVE", "approval:a2");
        UUID consent = UUID.randomUUID(); svc.recordConsent(c.as(c.officer()), cp.policyId(), consent, "subject:s2", "CONSENT", "ohn:consent:s2");
        svc.withdraw(c.as(c.officer()), cp.policyId(), consent, "ohn:w:s2");
        assertEquals(1, svc.report(c.as(c.reviewer())).noticesPending());
        svc.transition(c.as(c.reviewer()), cp.policyId(), "RETIRED", "approval:retire");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.transition(c.as(c.reviewer()), cp.policyId(), "ACTIVE", "approval:again"), "a retired policy stays retired");
    }

    @Test void replaysConflictsRolesAndTenantIsolation() { // CORE-08-T03
        Ctx a = ctx(), b = ctx();
        UUID id = UUID.randomUUID();
        var p = svc.register(a.as(a.officer()), id, "POL-A", 1, "research_followup", "controller:moh", "CONSENT", null, false, "programme:x", "recipient:r", "RET-5Y");
        assertEquals(p, svc.register(a.as(a.officer()), id, "POL-A", 1, "research_followup", "controller:moh", "CONSENT", null, false, "programme:x", "recipient:r", "RET-5Y"), "replay");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.register(a.as(a.officer()), id, "POL-A", 1, "research_followup", "controller:moh", "CONSENT", null, false, "programme:y", "recipient:r", "RET-5Y"));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.register(a.as(a.officer()), UUID.randomUUID(), "POL-A", 1, "research_followup", "controller:moh", "CONSENT", null, false, "programme:x", "recipient:r", "RET-5Y"), "version exists");
        var act = svc.transition(a.as(a.officer2()), id, "ACTIVE", "approval:x");
        assertEquals(act, svc.transition(a.as(a.officer2()), id, "ACTIVE", "approval:x"), "activation replay");
        UUID consent = UUID.randomUUID();
        var rc = svc.recordConsent(a.as(a.officer()), id, consent, "subject:a1", "CONSENT", "ohn:c:a1");
        assertEquals(rc, svc.recordConsent(a.as(a.officer()), id, consent, "subject:a1", "CONSENT", "ohn:c:a1"));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.recordConsent(a.as(a.officer()), id, consent, "subject:a2", "CONSENT", "ohn:c:a1"));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.recordConsent(a.as(a.officer()), id, UUID.randomUUID(), "subject:a2", "CONSENT", "ohn:c:a1"), "a source reference is cached once");
        var w = svc.withdraw(a.as(a.officer()), id, consent, "ohn:w:a1");
        assertEquals(w, svc.withdraw(a.as(a.officer()), id, consent, "ohn:w:a1"), "withdrawing twice adds no second notice"); assertEquals(1, w.notices().size());
        // Roles.
        assertThrows(FoundationExceptions.Denied.class, () -> svc.register(a.as(a.reviewer()), UUID.randomUUID(), "POL-R", 1, "x", "controller:moh", "CONSENT", null, false, "programme:x", "recipient:r", "RET-5Y"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.policies(a.as(subject("none"))));
        assertTrue(denials(a.tenant(), "NO_ACTIVE_GRANT") >= 2);
        // Tenant isolation.
        assertThrows(FoundationExceptions.Missing.class, () -> svc.detail(b.as(b.reviewer()), id));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.transition(b.as(b.reviewer()), id, "SUSPENDED", "approval:x"));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.recordConsent(b.as(b.officer()), id, UUID.randomUUID(), "subject:b", "CONSENT", "ohn:c:b"));
        assertTrue(svc.policies(b.as(b.reviewer())).isEmpty()); assertEquals(0, svc.report(b.as(b.reviewer())).policies());
        assertEquals(1, svc.policies(a.as(a.reviewer())).size());
    }

    @Test void governedExportCarriesAggregatesOnlyAndIsAuditedAndTenantScoped() { // CORE-08-T01 / T03: governed export
        Ctx c = ctx(); Ctx other = ctx();
        UUID id = UUID.randomUUID();
        svc.register(c.as(c.officer()), id, "POL-EXPORT", 1, "research_followup", "controller:moh", "CONSENT", null, false, "programme:syn", "recipient:syn-unit", "RET-5Y");
        svc.transition(c.as(c.reviewer()), id, "ACTIVE", "approval:dpo-x");
        UUID consent = UUID.randomUUID();
        svc.recordConsent(c.as(c.officer()), id, consent, "subject:syn-777", "CONSENT", "ohn:consent:syn-777");
        svc.withdraw(c.as(c.officer()), id, consent, "ohn:withdrawal:syn-777");
        String csv = svc.exportCsv(c.as(c.reviewer()));
        String[] lines = csv.split("\n");
        assertEquals(2, lines.length);
        assertEquals("POL-EXPORT,1,research_followup,CONSENT,false,ACTIVE,1,1,1,0,0", lines[1]);
        assertFalse(csv.contains("subject:syn-777") || csv.contains("recipient:syn-unit") || csv.contains("ohn:consent"), "no subject, recipient or evidence references");
        assertEquals(1, adminCount("select count(*) from audit_event where tenant_id=? and action='CONSENT_POLICY_EXPORT'", c.tenant()));
        assertEquals(1, svc.exportCsv(other.as(other.reviewer())).split("\n").length);
        assertThrows(com.opeshealth.medisentria.foundation.FoundationExceptions.Denied.class, () -> svc.exportCsv(principal(c.tenant(), subject("nobody"))));
    }
}

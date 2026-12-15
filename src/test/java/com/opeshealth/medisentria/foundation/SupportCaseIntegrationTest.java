package com.opeshealth.medisentria.foundation;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.support.SupportCaseService;
import com.opeshealth.medisentria.foundation.support.SupportCaseService.*;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** CORE-22-T01..T03 against PostgreSQL. Synthetic tickets and references only. */
class SupportCaseIntegrationTest extends FoundationTestBase {
    @Autowired SupportCaseService svc;
    @Autowired com.opeshealth.medisentria.foundation.identity.IdentityService identity;

    private record Ctx(UUID tenant, String admin, String agent, String agent2, String privacy, String both) { Principal as(String who) { return principal(tenant, who); } }
    private Ctx ctx() {
        UUID t = UUID.randomUUID();
        Ctx c = new Ctx(t, subject("tadm"), subject("agent"), subject("agent"), subject("priv"), subject("both"));
        grant(t, c.admin(), "tenant_admin", "support_operations"); grant(t, c.agent(), "support_agent", "support_operations");
        grant(t, c.agent2(), "support_agent", "support_operations"); grant(t, c.privacy(), "privacy_officer", "support_operations");
        grant(t, c.both(), "support_agent", "support_operations"); grant(t, c.both(), "privacy_officer", "support_operations");
        return c;
    }
    private CaseView open(Ctx c, String category) {
        String s = UUID.randomUUID().toString().substring(0, 8);
        return svc.open(c.as(c.admin()), UUID.randomUUID(), "ticket:syn-" + s, category, "HIGH", "Synthetic issue: report export is slow", null, null);
    }

    @Test void openClassifyGrantTimeLimitedAccessResolveAndRevokeWithSlaReport() { // CORE-22-T01
        Ctx c = ctx();
        UUID id = UUID.randomUUID();
        var o = svc.open(c.as(c.admin()), id, "ticket:syn-001", "PERFORMANCE", "HIGH", "Synthetic: dashboard takes a minute to load", "attachment:syn-log", "redaction:syn-1");
        assertEquals("OPENED", o.status()); assertEquals("NONE", o.accessStatus());
        assertEquals(o, svc.open(c.as(c.admin()), id, "ticket:syn-001", "PERFORMANCE", "HIGH", "Synthetic: dashboard takes a minute to load", "attachment:syn-log", "redaction:syn-1"), "replay");
        var cl = svc.classify(c.as(c.agent()), id, "PERFORMANCE", "MEDIUM", "queue:syn-platform", null);
        assertEquals("CLASSIFIED", cl.status()); assertEquals("MEDIUM", cl.severity()); assertEquals("HIGH", cl.openedSeverity()); assertEquals("queue:syn-platform", cl.routeRef());
        var rq = svc.requestAccess(c.as(c.agent()), id, "facility:syn-01/dashboard", 60, "justification:syn-1");
        assertEquals("REQUESTED", rq.accessStatus()); assertEquals("facility:syn-01/dashboard", rq.accessScopeRef());
        var gr = svc.approveAccess(c.as(c.privacy()), id, "approval:syn-1");
        assertEquals("GRANTED", gr.accessStatus()); assertEquals(c.privacy(), gr.accessApprovedBy()); assertNotNull(gr.accessExpiresAt());
        var rs = svc.resolve(c.as(c.agent2()), id, "closure:syn-1");
        assertEquals("RESOLVED", rs.status()); assertEquals("REVOKED", rs.accessStatus(), "resolution revokes open access"); assertEquals("closure:syn-1", rs.closureRef());
        assertEquals(5, rs.timeline().size());
        assertEquals(rs, svc.detail(c.as(c.admin()), id));
        var sec = open(c, "SECURITY");
        svc.classify(c.as(c.agent()), sec.caseId(), "SECURITY", "CRITICAL", "queue:syn-security", "plan:syn-incident-response");
        open(c, "PERFORMANCE");
        assertEquals(3, svc.cases(c.as(c.privacy()), null, null, null, null).size());
        assertEquals(1, svc.cases(c.as(c.privacy()), "RESOLVED", null, null, null).size());
        assertEquals(1, svc.cases(c.as(c.privacy()), null, null, null, "SYN-001").size());
        // An old, unanswered critical case breaches its response target.
        adminSql("insert into sc_case(tenant_id,case_id,ticket_ref,category,severity,summary,opened_by,created_at) values (?,?,?,?,?,?,?,now()-interval '5 hours')",
            c.tenant(), UUID.randomUUID(), "ticket:syn-old", "GENERAL", "CRITICAL", "Synthetic old case", c.admin());
        var rep = svc.report(c.as(c.privacy()), null, null);
        assertEquals("support-sla-v1", rep.definitionVersion());
        assertEquals(4, rep.cases()); assertEquals(1, rep.resolved()); assertEquals(3, rep.open()); assertEquals(2, rep.responded()); assertEquals(2, rep.withinSla()); assertEquals(1, rep.breached());
        assertEquals(1, rep.securityIncidents()); assertEquals(1, rep.accessGrants()); assertNotNull(rep.meanHoursToResponse()); assertNotNull(rep.sourceWatermark());
        assertEquals(1, rep.recurring().size()); assertEquals("PERFORMANCE", rep.recurring().getFirst().category()); assertEquals(2, rep.recurring().getFirst().cases());
    }

    @Test void noUnrestrictedImpersonationRedactionAndSecurityRouting() { // CORE-22-T02
        Ctx c = ctx();
        // Attached data must be redacted; free text that looks like it carries identifiers is refused.
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.open(c.as(c.admin()), UUID.randomUUID(), "ticket:a", "DATA_QUALITY", "LOW", "Synthetic", "attachment:raw", null));
        assertEquals(1, denials(c.tenant(), "ATTACHMENT_NOT_REDACTED"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.open(c.as(c.admin()), UUID.randomUUID(), "ticket:b", "DATA_QUALITY", "LOW", "Patient 123456789 is missing", null, null));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.open(c.as(c.admin()), UUID.randomUUID(), "ticket:c", "DATA_QUALITY", "LOW", "Contact someone@example.org", null, null));
        assertEquals(2, denials(c.tenant(), "UNREDACTED_CONTENT"));
        assertEquals(0, adminCount("select count(*) from sc_case where tenant_id=?", c.tenant()), "no prohibited side effect");
        // Security incidents route to a response plan.
        var sec = open(c, "SECURITY");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.classify(c.as(c.agent()), sec.caseId(), "SECURITY", "CRITICAL", "queue:sec", null));
        var gen = open(c, "GENERAL");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.classify(c.as(c.agent()), gen.caseId(), "SECURITY", "HIGH", "queue:sec", null), "reclassifying to security also needs a plan");
        assertEquals(2, denials(c.tenant(), "SECURITY_RESPONSE_PLAN_REQUIRED"));
        assertEquals("OPENED", svc.detail(c.as(c.agent()), sec.caseId()).status(), "refusal keeps prior state");
        // No unrestricted impersonation: named scope, bounded duration, approved by somebody else, with step-up.
        var v = open(c, "ACCESS");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.requestAccess(c.as(c.agent()), v.caseId(), "facility:x", 30, "j:x"), "must be classified first");
        svc.classify(c.as(c.agent()), v.caseId(), "ACCESS", "MEDIUM", "queue:access", null);
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.requestAccess(c.as(c.agent()), v.caseId(), "tenant:*", 30, "j:x"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.requestAccess(c.as(c.agent()), v.caseId(), "scope:all", 30, "j:x"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.requestAccess(c.as(c.agent()), v.caseId(), "user:impersonate", 30, "j:x"));
        assertEquals(3, denials(c.tenant(), "UNRESTRICTED_IMPERSONATION"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.requestAccess(c.as(c.agent()), v.caseId(), "facility:x", 481, "j:x"));
        assertEquals(1, denials(c.tenant(), "ACCESS_TOO_LONG"));
        svc.requestAccess(c.as(c.both()), v.caseId(), "facility:x", 30, "j:x");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.requestAccess(c.as(c.agent()), v.caseId(), "facility:y", 30, "j:y"));
        assertEquals(1, denials(c.tenant(), "ACCESS_ALREADY_OPEN"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.approveAccess(c.as(c.both()), v.caseId(), "approval:self"));
        assertEquals(1, denials(c.tenant(), "SELF_APPROVAL"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.approveAccess(principal(c.tenant(), c.privacy(), false), v.caseId(), "approval:x"));
        assertEquals(1, denials(c.tenant(), "STEP_UP_REQUIRED"));
        assertEquals("REQUESTED", svc.detail(c.as(c.agent()), v.caseId()).accessStatus());
        // Grants expire on their own.
        svc.approveAccess(c.as(c.privacy()), v.caseId(), "approval:x");
        adminSql("insert into sc_event(tenant_id,case_id,event_type,evidence_ref,scope_ref,minutes,actor,occurred_at) values (?,?,'ACCESS_GRANTED','approval:old','facility:x',1,?,now()-interval '2 hours')",
            c.tenant(), v.caseId(), c.privacy());
        assertEquals("EXPIRED", svc.detail(c.as(c.agent()), v.caseId()).accessStatus());
        // The database itself refuses wildcard scopes and over-long grants; nothing can be updated or deleted.
        assertThrows(RuntimeException.class, () -> adminSql("insert into sc_event(tenant_id,case_id,event_type,evidence_ref,scope_ref,minutes,actor) values (?,?,'ACCESS_REQUESTED','j','x:*',30,'a')", c.tenant(), v.caseId()));
        assertThrows(RuntimeException.class, () -> adminSql("insert into sc_event(tenant_id,case_id,event_type,evidence_ref,scope_ref,minutes,actor) values (?,?,'ACCESS_REQUESTED','j','x',600,'a')", c.tenant(), v.caseId()));
        assertThrows(RuntimeException.class, () -> adminSql("delete from sc_event where tenant_id=?", c.tenant()));
        assertThrows(RuntimeException.class, () -> adminSql("update sc_case set summary='x' where tenant_id=?", c.tenant()));
        var res = svc.resolve(c.as(c.agent()), v.caseId(), "closure:x");
        assertEquals("REVOKED", res.accessStatus());
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.classify(c.as(c.agent()), v.caseId(), "ACCESS", "LOW", "queue:x", null), "resolved cases are closed");
    }

    @Test void replaysConflictsRolesAndTenantIsolation() { // CORE-22-T03
        Ctx a = ctx(), b = ctx();
        UUID id = UUID.randomUUID();
        svc.open(a.as(a.admin()), id, "ticket:syn-a", "GENERAL", "LOW", "Synthetic question", null, null);
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.open(a.as(a.admin()), id, "ticket:syn-a", "GENERAL", "HIGH", "Synthetic question", null, null), "same id, different content");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.open(a.as(a.admin()), UUID.randomUUID(), "ticket:syn-a", "GENERAL", "LOW", "Another", null, null));
        assertEquals(1, denials(a.tenant(), "TICKET_ALREADY_OPEN"));
        var cl = svc.classify(a.as(a.agent()), id, "GENERAL", "LOW", "queue:a", null);
        assertEquals(cl, svc.classify(a.as(a.agent()), id, "GENERAL", "LOW", "queue:a", null), "classify replay");
        var rq = svc.requestAccess(a.as(a.agent()), id, "facility:a", 15, "j:a");
        assertEquals(rq, svc.requestAccess(a.as(a.agent()), id, "facility:a", 15, "j:a"), "access request replay");
        var gr = svc.approveAccess(a.as(a.privacy()), id, "approval:a");
        assertEquals(gr, svc.approveAccess(a.as(a.privacy()), id, "approval:a"), "approve replay");
        var rv = svc.revokeAccess(a.as(a.privacy()), id, "NO_LONGER_NEEDED");
        assertEquals(rv, svc.revokeAccess(a.as(a.privacy()), id, "NO_LONGER_NEEDED"), "revoke replay");
        var rs = svc.resolve(a.as(a.agent()), id, "closure:a");
        assertEquals(rs, svc.resolve(a.as(a.agent()), id, "closure:a"), "resolve replay");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.resolve(a.as(a.agent()), id, "closure:other"), "conflicting closure");
        // Roles: candidate roles are not blanket grants.
        assertThrows(FoundationExceptions.Denied.class, () -> svc.open(a.as(a.agent()), UUID.randomUUID(), "ticket:r", "GENERAL", "LOW", "x", null, null));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.classify(a.as(a.admin()), id, "GENERAL", "LOW", "queue:x", null));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.approveAccess(a.as(a.agent()), id, "approval:x"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.revokeAccess(a.as(a.admin()), id, "X"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.cases(a.as(subject("none")), null, null, null, null));
        assertTrue(denials(a.tenant(), "NO_ACTIVE_GRANT") >= 5);
        assertThrows(IllegalArgumentException.class, () -> svc.cases(a.as(a.agent()), "DELETED", null, null, null));
        // Tenant isolation: direct object reference from another tenant discloses nothing.
        assertThrows(FoundationExceptions.Missing.class, () -> svc.detail(b.as(b.agent()), id));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.classify(b.as(b.agent()), id, "GENERAL", "LOW", "queue:b", null));
        assertTrue(svc.cases(b.as(b.privacy()), null, null, null, null).isEmpty());
        var empty = svc.report(b.as(b.privacy()), null, null);
        assertEquals(0, empty.cases()); assertNull(empty.meanHoursToResponse(), "missing is never zero"); assertNull(empty.sourceWatermark());
        assertEquals(1, svc.cases(a.as(a.admin()), null, null, null, null).size());
    }

    @Test void supportAccessMintsAndRevokesScopedIdentitySession() { // CORE-22-T01/T02 (identity wiring)
        Ctx c = ctx();
        var v = open(c, "ACCESS");
        UUID id = v.caseId();
        String ref = SupportCaseService.sessionRef(id, 1);
        svc.classify(c.as(c.agent()), id, "ACCESS", "MEDIUM", "queue:syn-access", null);
        svc.requestAccess(c.as(c.agent()), id, "facility:syn-02/config", 30, "justification:syn-2");
        assertFalse(svc.accessActive(c.as(c.agent()), id, "facility:syn-02/config"), "requested is not live");
        svc.approveAccess(c.as(c.privacy()), id, "approval:syn-2");
        assertTrue(svc.accessActive(c.as(c.agent()), id, "facility:syn-02/config"));
        assertFalse(svc.accessActive(c.as(c.agent()), id, "facility:syn-99"), "only the named scope");
        assertEquals(c.agent(), adminQuery("select subject from identity_event where tenant_id=? and session_ref=? and event_type='SESSION_ISSUED'", c.tenant(), ref));
        // Identity containment (subject suspension) ends the support session too.
        identity.setSuspended(principal(c.tenant(), secAdmin(c.tenant()), true), c.agent(), true);
        assertFalse(identity.supportSessionActive(c.as(c.privacy()), ref, java.time.Instant.now()), "suspension ends the support session");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.accessActive(c.as(c.agent()), id, "facility:syn-02/config"), "suspended agent is denied outright");
        svc.revokeAccess(c.as(c.privacy()), id, "DONE");
        assertEquals("SESSION_REVOKED", adminQuery("select event_type from identity_event where tenant_id=? and session_ref=? order by seq desc limit 1", c.tenant(), ref));
        svc.resolve(c.as(c.agent2()), id, "closure:syn-2");
        assertEquals("1", adminQuery("select count(*)::text from identity_event where tenant_id=? and session_ref=? and event_type='SESSION_REVOKED'", c.tenant(), ref), "revocation idempotent");
        // Resolve revokes the session when access is still granted (a different agent; the first is suspended).
        var w = open(c, "ACCESS");
        svc.classify(c.as(c.both()), w.caseId(), "ACCESS", "LOW", "queue:syn-access", null);
        svc.requestAccess(c.as(c.agent2()), w.caseId(), "facility:syn-03", 15, "justification:syn-3");
        svc.approveAccess(c.as(c.privacy()), w.caseId(), "approval:syn-3");
        assertTrue(identity.supportSessionActive(c.as(c.privacy()), SupportCaseService.sessionRef(w.caseId(), 1), java.time.Instant.now()));
        assertFalse(identity.supportSessionActive(c.as(c.privacy()), SupportCaseService.sessionRef(w.caseId(), 1), java.time.Instant.now().plusSeconds(16 * 60)), "expires on its own");
        svc.resolve(c.as(c.both()), w.caseId(), "closure:syn-3");
        assertFalse(identity.supportSessionActive(c.as(c.privacy()), SupportCaseService.sessionRef(w.caseId(), 1), java.time.Instant.now()));
        assertFalse(identity.supportSessionActive(principal(UUID.randomUUID(), c.privacy()), SupportCaseService.sessionRef(w.caseId(), 1), java.time.Instant.now()), "other tenant sees nothing");
    }
    @Test void supportSessionPerGrantAndLatestSuspensionState() { // CORE-22-T02 (review findings)
        Ctx c = ctx();
        var v = open(c, "ACCESS"); UUID id = v.caseId();
        svc.classify(c.as(c.agent()), id, "ACCESS", "LOW", "queue:syn", null);
        svc.requestAccess(c.as(c.agent()), id, "facility:syn-04", 30, "justification:syn-4");
        svc.approveAccess(c.as(c.privacy()), id, "approval:syn-4a");
        // After the first grant ends, re-request and approve: a new, distinct, live session.
        assertFalse(identity.supportSessionActive(c.as(c.privacy()), SupportCaseService.sessionRef(id, 1), java.time.Instant.now().plusSeconds(31 * 60)), "first grant expires");
        svc.revokeAccess(c.as(c.privacy()), id, "EXPIRED_SYN");
        svc.requestAccess(c.as(c.agent()), id, "facility:syn-04", 30, "justification:syn-4b");
        svc.approveAccess(c.as(c.privacy()), id, "approval:syn-4b");
        assertEquals("1", adminQuery("select count(*)::text from identity_event where tenant_id=? and session_ref=? and event_type='SESSION_ISSUED'", c.tenant(), SupportCaseService.sessionRef(id, 2)));
        assertTrue(svc.accessActive(c.as(c.privacy()), id, "facility:syn-04"), "second grant gets its own live session");
        // A subject suspended before the grant is not live, even though the suspension predates issuance.
        var w = open(c, "ACCESS");
        svc.classify(c.as(c.agent2()), w.caseId(), "ACCESS", "LOW", "queue:syn", null);
        svc.requestAccess(c.as(c.agent2()), w.caseId(), "facility:syn-05", 30, "justification:syn-5");
        identity.setSuspended(principal(c.tenant(), secAdmin(c.tenant()), true), c.agent2(), true);
        svc.approveAccess(c.as(c.privacy()), w.caseId(), "approval:syn-5");
        assertFalse(identity.supportSessionActive(c.as(c.privacy()), SupportCaseService.sessionRef(w.caseId(), 1), java.time.Instant.now()));
        assertFalse(svc.accessActive(c.as(c.privacy()), w.caseId(), "facility:syn-05"));
    }
    @Test void listFiltersReachCasesBeyondTheCap() { // CORE-22-T03 (filters before cap)
        Ctx c = ctx();
        adminSql("insert into sc_case(tenant_id,case_id,ticket_ref,category,severity,summary,opened_by,created_at) values (?,gen_random_uuid(),'ticket:syn-needle','GENERAL','LOW','Synthetic old case',?,now()-interval '400 days')", c.tenant(), c.admin());
        adminSql("insert into sc_case(tenant_id,case_id,ticket_ref,category,severity,summary,opened_by) select ?,gen_random_uuid(),'ticket:syn-bulk-'||g,'GENERAL','LOW','Synthetic bulk',? from generate_series(1,250) g", c.tenant(), c.admin());
        var firstPage = svc.casesPage(c.as(c.privacy()), null, null, null, null, null, null);
        assertEquals(200, firstPage.items().size()); assertNotNull(firstPage.nextCursor(), "the first page says there is more");
        assertEquals(251, svc.cases(c.as(c.privacy()), null, null, null, null).size(), "the array method walks every page");
        assertEquals(1, svc.cases(c.as(c.privacy()), null, null, null, "needle").size(), "search reaches the old row");
        assertEquals(1, svc.cases(c.as(c.privacy()), "OPENED", null, java.time.Instant.now().minusSeconds(300L * 86400), null).size(), "period filter reaches the old row");
        assertEquals(0, svc.cases(c.as(c.privacy()), null, null, null, "50%").size(), "wildcards are literal");
    }
    private String secAdmin(UUID t) { String s = subject("sec"); grant(t, s, "security_admin", "foundation_administration"); return s; }
    private String adminQuery(String sql, Object... args) {
        try (var con = admin(); var st = con.prepareStatement(sql)) {
            for (int i = 0; i < args.length; i++) st.setObject(i + 1, args[i]);
            var rs = st.executeQuery(); return rs.next() ? rs.getString(1) : null;
        } catch (java.sql.SQLException ex) { throw new IllegalStateException(ex); }
    }
}

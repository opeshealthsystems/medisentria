package com.opeshealth.medisentria.surveillance;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.surveillance.ContactTracingService.*;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** MS-08 purpose register and retention: linkage only under an approved purpose version, retention bounded by the purpose, expiry restricts and never deletes. Synthetic data. */
class ContactPurposeRegisterIntegrationTest extends FoundationTestBase {
    @Autowired ContactTracingService svc;

    private record Ctx(UUID tenant, String cmd, String tracer, String privacy, String privacy2) { Principal as(String who) { return principal(tenant, who); } }
    private Ctx ctx() {
        UUID t = UUID.randomUUID();
        Ctx c = new Ctx(t, subject("cmd"), subject("trc"), subject("prv"), subject("prv"));
        grant(t, c.cmd(), "incident_commander", "contact_tracing"); grant(t, c.tracer(), "contact_tracer", "contact_tracing");
        grant(t, c.privacy(), "privacy_officer", "contact_tracing"); grant(t, c.privacy2(), "privacy_officer", "contact_tracing");
        return c;
    }
    private UUID incident(Ctx c) {
        UUID th = UUID.randomUUID(), ev = UUID.randomUUID(), inc = UUID.randomUUID();
        adminSql("insert into od_threshold(tenant_id,threshold_id,condition_code,window_days,min_cases,min_completeness_percent,version_label,proposed_by) values (?,?,'B50',14,1,1,?,'fixture')", c.tenant(), th, "v" + th.toString().substring(0, 6));
        adminSql("insert into od_evaluation(tenant_id,evaluation_id,threshold_id,as_of,window_start,case_count,completeness_percent,outcome,evaluated_by) values (?,?,?,current_date,current_date-13,3,100.0,'THRESHOLD_EXCEEDED','fixture')", c.tenant(), ev, th);
        adminSql("insert into ob_incident(tenant_id,incident_id,incident_ref,evaluation_id,condition_code,commander,opened_by) values (?,?,?,?,'B50',?,'fixture')", c.tenant(), inc, "OB-" + inc.toString().substring(0, 8), ev, c.cmd());
        adminSql("insert into ob_state(tenant_id,incident_id,state,actor) values (?,?,'INVESTIGATING','fixture')", c.tenant(), inc);
        return inc;
    }
    private static LocalDate in(int days) { return LocalDate.now().plusDays(days); }
    private PurposeCommand purpose(String ref, int maxDays) { return new PurposeCommand(UUID.randomUUID(), ref, "Trace contacts of confirmed cases to stop onward transmission.", "basis:public-health-act", maxDays); }
    private ContactView link(Ctx c, UUID inc, String purposeRef, LocalDate keep) {
        UUID id = UUID.randomUUID();
        return svc.create(c.as(c.cmd()), id, inc, "link:" + id, LocalDate.now().minusDays(1), "HOUSEHOLD", purposeRef, keep);
    }

    @Test void linkageNeedsAnApprovedPurposeAndRetentionIsBoundedByIt() {
        Ctx c = ctx();
        UUID inc = incident(c);
        // Unregistered and merely proposed purposes are refused and audited; nothing is stored.
        assertThrows(FoundationExceptions.Rejected.class, () -> link(c, inc, "purpose:tracing", in(30)));
        var v1 = svc.proposePurpose(c.as(c.cmd()), purpose("purpose:tracing", 60));
        assertEquals(1, v1.version()); assertEquals("PROPOSED", v1.state());
        assertThrows(FoundationExceptions.Rejected.class, () -> link(c, inc, "purpose:tracing", in(30)));
        assertEquals(2, denials(c.tenant(), "PURPOSE_NOT_APPROVED"));
        assertEquals(0, adminCount("select count(*) from ct_contact where tenant_id=?", c.tenant()));
        // Only a privacy officer approves, never the proposer.
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decidePurpose(c.as(c.cmd()), v1.purposeId(), "APPROVE", "approval:x"));
        var own = svc.proposePurpose(c.as(c.privacy()), purpose("purpose:tracing", 30));
        assertEquals(2, own.version());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decidePurpose(c.as(c.privacy()), own.purposeId(), "APPROVE", "approval:self"));
        assertEquals(1, denials(c.tenant(), "SELF_APPROVAL"));
        assertEquals("APPROVED", svc.decidePurpose(c.as(c.privacy()), v1.purposeId(), "APPROVE", "approval:v1").state());
        // Retention beyond what the purpose allows is refused; within it the linkage records the purpose version.
        assertThrows(FoundationExceptions.Rejected.class, () -> link(c, inc, "purpose:tracing", in(61)));
        assertEquals(1, denials(c.tenant(), "RETENTION_EXCEEDS_PURPOSE"));
        var ok = link(c, inc, "purpose:tracing", in(60));
        assertEquals(1, ok.purposeVersion());
        // Version 2 (30 days) approved later governs new sets; version 1 stays in the register, no longer in force.
        svc.decidePurpose(c.as(c.privacy2()), own.purposeId(), "APPROVE", "approval:v2");
        var reg = svc.purposes(c.as(c.cmd())).stream().filter(p -> p.purposeRef().equals("purpose:tracing")).toList();
        assertEquals(List.of(2, 1), reg.stream().map(PurposeView::version).toList());
        assertEquals(List.of(true, false), reg.stream().map(PurposeView::inForce).toList());
        UUID inc2 = incident(c);
        assertThrows(FoundationExceptions.Rejected.class, () -> link(c, inc2, "purpose:tracing", in(45)));
        assertEquals(2, link(c, inc2, "purpose:tracing", in(30)).purposeVersion());
    }

    @Test void retentionRunRestrictsExpiredSetsWithoutDeletingEvidence() {
        Ctx c = ctx();
        var p = svc.proposePurpose(c.as(c.cmd()), purpose("purpose:tracing", 90));
        svc.decidePurpose(c.as(c.privacy()), p.purposeId(), "APPROVE", "approval:p");
        UUID live = incident(c), expired = incident(c);
        var kept = link(c, live, "purpose:tracing", in(30));
        // An older set whose retention date has passed (fixture: retention dates are fixed at creation and the tables are append-only).
        UUID oldId = UUID.randomUUID();
        adminSql("insert into ct_set(tenant_id,incident_id,retention_until,created_by) values (?,?,current_date-1,'fixture')", c.tenant(), expired);
        adminSql("insert into ct_contact(tenant_id,contact_id,incident_id,person_link,exposure_date,exposure_kind,purpose_ref,purpose_id,created_by) values (?,?,?,'link:old-1',current_date-60,'HOUSEHOLD','purpose:tracing',?,'fixture')",
            c.tenant(), oldId, expired, p.purposeId());
        adminSql("insert into ct_outcome(tenant_id,outcome_id,contact_id,outcome,actor) values (?,?,?,'REACHED','fixture')", c.tenant(), UUID.randomUUID(), oldId);
        long contacts = adminCount("select count(*) from ct_contact where tenant_id=?", c.tenant()), outcomes = adminCount("select count(*) from ct_outcome where tenant_id=?", c.tenant()),
            audits = adminCount("select count(*) from audit_event where tenant_id=?", c.tenant());
        // Only the privacy officer runs retention.
        assertThrows(FoundationExceptions.Denied.class, () -> svc.applyRetention(c.as(c.cmd())));
        assertEquals(1, svc.applyRetention(c.as(c.privacy())).closed());
        assertEquals(0, svc.applyRetention(c.as(c.privacy())).closed(), "a second run finds nothing new");
        // Restriction, not deletion: rows are all still there and the audit trail only grew.
        assertEquals(contacts, adminCount("select count(*) from ct_contact where tenant_id=?", c.tenant()));
        assertEquals(outcomes, adminCount("select count(*) from ct_outcome where tenant_id=?", c.tenant()));
        assertTrue(adminCount("select count(*) from audit_event where tenant_id=?", c.tenant()) > audits);
        assertEquals(1, adminCount("select count(*) from ct_closure where tenant_id=? and incident_id=? and reason_code='RETENTION_EXPIRED'", c.tenant(), expired));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.detail(c.as(c.cmd()), oldId), "after expiry the commander no longer sees the contact");
        assertEquals(oldId, svc.detail(c.as(c.privacy()), oldId).contactId(), "the privacy officer still can");
        assertEquals(kept.contactId(), svc.detail(c.as(c.cmd()), kept.contactId()).contactId(), "a set within retention is untouched");
        // Another tenant's run does not touch this tenant.
        Ctx b = ctx();
        assertEquals(0, svc.applyRetention(b.as(b.privacy())).closed());
        assertTrue(svc.purposes(b.as(b.cmd())).isEmpty());
        assertThrows(FoundationExceptions.Missing.class, () -> svc.decidePurpose(b.as(b.privacy()), p.purposeId(), "REJECT", "approval:y"));
        // Validation and replay.
        assertThrows(IllegalArgumentException.class, () -> svc.proposePurpose(c.as(c.cmd()), new PurposeCommand(UUID.randomUUID(), "purpose:x", "d", "basis:x", 0)));
        var cmd = purpose("purpose:y", 10);
        var y = svc.proposePurpose(c.as(c.cmd()), cmd);
        assertEquals(y, svc.proposePurpose(c.as(c.cmd()), cmd));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.proposePurpose(c.as(c.cmd()), new PurposeCommand(cmd.purposeId(), "purpose:y", cmd.description(), cmd.legalBasis(), 11)));
    }

    @Test void everyLinkageIsCheckedAgainstItsPurposeEvenInAnExistingSet() {
        Ctx c = ctx();
        var long90 = svc.proposePurpose(c.as(c.cmd()), purpose("purpose:tracing", 90));
        svc.decidePurpose(c.as(c.privacy()), long90.purposeId(), "APPROVE", "approval:90");
        var short30 = svc.proposePurpose(c.as(c.cmd()), purpose("purpose:short", 30));
        svc.decidePurpose(c.as(c.privacy()), short30.purposeId(), "APPROVE", "approval:30");
        UUID inc = incident(c);
        link(c, inc, "purpose:tracing", in(90));
        // A shorter purpose cannot join a set kept for 90 days, with or without restating the date.
        assertThrows(FoundationExceptions.Rejected.class, () -> link(c, inc, "purpose:short", null));
        // A newer, shorter version of the same purpose also stops further linkage into the longer set.
        var v2 = svc.proposePurpose(c.as(c.cmd()), purpose("purpose:tracing", 30));
        svc.decidePurpose(c.as(c.privacy()), v2.purposeId(), "APPROVE", "approval:v2");
        assertThrows(FoundationExceptions.Rejected.class, () -> link(c, inc, "purpose:tracing", null));
        assertEquals(2, denials(c.tenant(), "RETENTION_EXCEEDS_PURPOSE"));
        assertEquals(1, adminCount("select count(*) from ct_contact where tenant_id=? and incident_id=?", c.tenant(), inc));
        // Within the limit, adding to an existing set still works.
        UUID inc2 = incident(c);
        link(c, inc2, "purpose:short", in(20));
        assertEquals(1, link(c, inc2, "purpose:short", null).purposeVersion());
    }
}

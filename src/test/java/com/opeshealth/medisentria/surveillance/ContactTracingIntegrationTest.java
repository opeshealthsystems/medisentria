package com.opeshealth.medisentria.surveillance;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.surveillance.ContactTracingService.*;
import java.lang.reflect.Method;
import java.lang.reflect.ParameterizedType;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;

/** MS-08-T01..T03 against PostgreSQL. Incidents (MS-07) are privileged fixtures standing in for the owning module. Person references are opaque and synthetic. */
class ContactTracingIntegrationTest extends FoundationTestBase {
    @Autowired ContactTracingService svc;

    private record Ctx(UUID tenant, String cmd, String district, String tracer, String tracer2, String privacy) { Principal as(String who) { return principal(tenant, who); } }
    private Ctx ctx() {
        UUID t = UUID.randomUUID();
        Ctx c = new Ctx(t, subject("cmd"), subject("dis"), subject("trc"), subject("trc"), subject("prv"));
        grant(t, c.cmd(), "incident_commander", "contact_tracing"); grant(t, c.district(), "district_officer", "contact_tracing");
        grant(t, c.tracer(), "contact_tracer", "contact_tracing"); grant(t, c.tracer2(), "contact_tracer", "contact_tracing"); grant(t, c.privacy(), "privacy_officer", "contact_tracing");
        for (String ref : new String[] { "purpose:outbreak-investigation-1", "purpose:p1" }) approvedPurposeFixture(t, ref); // governed purposes (register tested in ContactPurposeRegisterIntegrationTest)
        return c;
    }
    private void approvedPurposeFixture(UUID t, String ref) {
        UUID id = UUID.randomUUID();
        adminSql("insert into ct_purpose(tenant_id,purpose_id,purpose_ref,version,description,legal_basis,max_retention_days,proposed_by) values (?,?,?,1,'Synthetic purpose','basis:synthetic',365,'fixture')", t, id, ref);
        adminSql("insert into ct_purpose_event(tenant_id,purpose_id,state,approval_ref,actor) values (?,?,'APPROVED','fixture:approval','fixture2')", t, id);
    }
    /** An MS-07 incident fixture; null state leaves it OPEN. */
    private UUID incident(Ctx c, String state) {
        UUID th = UUID.randomUUID(), ev = UUID.randomUUID(), inc = UUID.randomUUID();
        adminSql("insert into od_threshold(tenant_id,threshold_id,condition_code,window_days,min_cases,min_completeness_percent,version_label,proposed_by) values (?,?,'B50',14,1,1,?,'fixture')", c.tenant(), th, "v" + th.toString().substring(0, 6));
        adminSql("insert into od_evaluation(tenant_id,evaluation_id,threshold_id,as_of,window_start,case_count,completeness_percent,outcome,evaluated_by) values (?,?,?,current_date,current_date-13,3,100.0,'THRESHOLD_EXCEEDED','fixture')", c.tenant(), ev, th);
        adminSql("insert into ob_incident(tenant_id,incident_id,incident_ref,evaluation_id,condition_code,commander,opened_by) values (?,?,?,?,'B50',?,'fixture')", c.tenant(), inc, "OB-" + inc.toString().substring(0, 8), ev, c.cmd());
        if (state != null) adminSql("insert into ob_state(tenant_id,incident_id,state,actor) values (?,?,?,'fixture')", c.tenant(), inc, state);
        return inc;
    }
    private static LocalDate in(int days) { return LocalDate.now().plusDays(days); }
    private ContactView contact(Ctx c, UUID incident, String kind) {
        UUID id = UUID.randomUUID();
        return svc.create(c.as(c.cmd()), id, incident, "link:" + id, LocalDate.now().minusDays(2), kind, "purpose:outbreak-investigation-1", in(30));
    }
    private ContactView assign(Ctx c, ContactView v, String tracer) { return svc.assign(c.as(c.cmd()), v.contactId(), UUID.randomUUID(), tracer); }
    private ContactView outcome(Ctx c, ContactView v, String who, String outcome) { return svc.recordOutcome(c.as(who), v.contactId(), UUID.randomUUID(), outcome, null); }

    @Test void exposureToAssignmentToOutcomeToEscalationAndAggregateReport() { // MS-08-T01
        Ctx c = ctx();
        UUID inc = incident(c, "INVESTIGATING");
        ContactView a = contact(c, inc, "HOUSEHOLD"), b = contact(c, inc, "HEALTHCARE"), d = contact(c, inc, "TRAVEL");
        assertEquals("HOUSEHOLD", a.exposureKind()); assertNull(a.assignee()); assertNull(a.outcome()); assertFalse(a.escalated());
        assertEquals(a, svc.detail(c.as(c.cmd()), a.contactId()));
        for (ContactView v : new ContactView[] { a, b, d }) assertEquals(c.tracer(), assign(c, v, c.tracer()).assignee());
        assertEquals("REACHED", outcome(c, a, c.tracer(), "REACHED").outcome());
        var sym = outcome(c, b, c.tracer(), "SYMPTOMATIC");
        assertEquals("SYMPTOMATIC", sym.outcome()); assertTrue(sym.escalated(), "a symptomatic outcome records an escalation to the incident commander"); assertNull(sym.escalationAcknowledgedAt());
        assertEquals("UNREACHABLE", outcome(c, d, c.tracer(), "UNREACHABLE").outcome());
        var acked = svc.acknowledgeEscalation(c.as(c.cmd()), b.contactId());
        assertNotNull(acked.escalationAcknowledgedAt()); assertEquals(acked, svc.acknowledgeEscalation(c.as(c.cmd()), b.contactId()), "acknowledging twice changes nothing");
        var all = svc.forIncident(c.as(c.district()), inc);
        assertEquals(3, all.contacts().size()); assertFalse(all.set().restricted()); assertEquals(3, all.set().contacts()); assertEquals(3, all.set().assigned());
        assertEquals(3, svc.assigned(c.as(c.tracer())).size());
        assertEquals(1, svc.sets(c.as(c.district())).size()); assertEquals(1, svc.sets(c.as(c.tracer())).size());
        var rep = svc.report(c.as(c.district()));
        assertEquals(1, rep.sets()); assertEquals(0, rep.restrictedSets()); assertEquals(3, rep.contacts()); assertEquals(3, rep.assigned()); assertEquals(2, rep.followedUp()); assertEquals(1, rep.unreachable());
        assertEquals(1, rep.escalations()); assertEquals(1, rep.escalationsAcknowledged()); assertEquals(66.7, rep.completionPercent()); assertNotNull(rep.meanEscalationHours()); assertTrue(rep.meanEscalationHours() >= 0);
    }

    @Test void onlyAuthorisedActorsSeeContactsNoNetworkListingSymptomaticForcesEscalationAndRetentionRestricts() { // MS-08-T02
        Ctx c = ctx();
        // Contacts need an incident under investigation or confirmed.
        UUID open = incident(c, null);
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.create(c.as(c.cmd()), UUID.randomUUID(), open, "link:x", LocalDate.now(), "OTHER", "purpose:p1", in(10)));
        assertEquals(1, denials(c.tenant(), "INCIDENT_NOT_ACTIVE"));
        assertThrows(IllegalArgumentException.class, () -> svc.create(c.as(c.cmd()), UUID.randomUUID(), incident(c, "INVESTIGATING"), "link:y", LocalDate.now(), "OTHER", "purpose:p1", null), "the first contact must fix a retention date");
        UUID inc = incident(c, "INVESTIGATING");
        ContactView mine = contact(c, inc, "HOUSEHOLD"), theirs = contact(c, inc, "COMMUNITY"), unassigned = contact(c, inc, "OTHER");
        assign(c, mine, c.tracer()); assign(c, theirs, c.tracer2());
        // A tracer sees only their own assignments; everyone else gets a refusal, never a leak.
        assertEquals(mine.contactId(), svc.detail(c.as(c.tracer()), mine.contactId()).contactId());
        assertThrows(FoundationExceptions.Denied.class, () -> svc.detail(c.as(c.tracer()), theirs.contactId()), "an unassigned tracer cannot see a contact");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.detail(c.as(c.tracer()), unassigned.contactId()));
        assertEquals(2, denials(c.tenant(), "NOT_ASSIGNED_TRACER"));
        assertEquals(1, svc.forIncident(c.as(c.tracer()), inc).contacts().size()); assertEquals(mine.contactId(), svc.forIncident(c.as(c.tracer()), inc).contacts().getFirst().contactId());
        assertEquals(1, svc.assigned(c.as(c.tracer2())).size());
        assertThrows(FoundationExceptions.Denied.class, () -> svc.recordOutcome(c.as(c.tracer()), theirs.contactId(), UUID.randomUUID(), "REACHED", null), "only the assigned tracer records outcomes");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.detail(c.as(c.privacy()), mine.contactId()), "the privacy officer reads contacts only once restricted");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.forIncident(c.as(c.privacy()), inc));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.detail(c.as(subject("none")), mine.contactId()));
        assertThrows(FoundationExceptions.Rejected.class, () -> assign(c, unassigned, c.district()), "only a contact tracer can be assigned");
        assertEquals(1, denials(c.tenant(), "ASSIGNEE_NOT_TRACER"));
        // No operation lists contacts across incidents: only per incident, or the caller's own assignments.
        for (Method m : ContactTracingService.class.getDeclaredMethods()) if (java.lang.reflect.Modifier.isPublic(m.getModifiers()) && listOf(m, ContactView.class)) assertTrue(m.getName().equals("assigned") || m.getName().equals("assignedPage"), m.getName());
        for (Method m : ContactTracingController.class.getDeclaredMethods()) if (listOf(m, ContactView.class)) assertEquals("/assigned", m.getAnnotation(GetMapping.class).value()[0]);
        for (Method m : ContactTracingService.class.getDeclaredMethods()) if (m.getReturnType() == IncidentContacts.class || m.getGenericReturnType().getTypeName().contains("IncidentContacts")) assertEquals(UUID.class, m.getParameterTypes()[1], "contacts are only ever read for one named incident");
        // A symptomatic outcome always forces exactly one escalation to the incident commander.
        var sym = outcome(c, mine, c.tracer(), "SYMPTOMATIC");
        assertTrue(sym.escalated()); assertNotNull(sym.escalatedAt());
        assertTrue(outcome(c, mine, c.tracer(), "SYMPTOMATIC").escalated());
        assertEquals(1, svc.report(c.as(c.cmd())).escalations(), "a second symptomatic outcome does not duplicate the escalation");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.acknowledgeEscalation(c.as(c.cmd()), unassigned.contactId()), "nothing to acknowledge");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.acknowledgeEscalation(c.as(c.district()), mine.contactId()), "only a commander acknowledges");
        // Retention: once it passes, only the privacy officer reads; nothing new can be added or recorded; closure is recorded.
        UUID old = incident(c, "INVESTIGATING"); UUID oc = UUID.randomUUID();
        adminSql("insert into ct_set(tenant_id,incident_id,retention_until,created_by) values (?,?,current_date-1,'fixture')", c.tenant(), old);
        adminSql("insert into ct_contact(tenant_id,contact_id,incident_id,person_link,exposure_date,exposure_kind,purpose_ref,created_by) values (?,?,?,'link:old-1',current_date-40,'HOUSEHOLD','purpose:p1','fixture')", c.tenant(), oc, old);
        adminSql("insert into ct_assignment(tenant_id,assignment_id,contact_id,assignee,actor) values (?,?,?,?,'fixture')", c.tenant(), UUID.randomUUID(), oc, c.tracer());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.forIncident(c.as(c.cmd()), old));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.detail(c.as(c.cmd()), oc));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.detail(c.as(c.tracer()), oc), "even the assigned tracer loses access");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.recordOutcome(c.as(c.tracer()), oc, UUID.randomUUID(), "REACHED", null));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.create(c.as(c.cmd()), UUID.randomUUID(), old, "link:late", LocalDate.now(), "OTHER", "purpose:p1", null));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.assign(c.as(c.cmd()), oc, UUID.randomUUID(), c.tracer2()));
        assertTrue(denials(c.tenant(), "CONTACTS_RESTRICTED") >= 6);
        var read = svc.forIncident(c.as(c.privacy()), old);
        assertTrue(read.set().restricted()); assertEquals(1, read.contacts().size()); assertEquals(oc, svc.detail(c.as(c.privacy()), oc).contactId());
        assertTrue(svc.assigned(c.as(c.tracer())).stream().noneMatch(v -> v.contactId().equals(oc)), "restricted contacts leave the tracer's list");
        assertTrue(svc.sets(c.as(c.tracer())).stream().noneMatch(s -> s.incidentId().equals(old)));
        assertEquals(1, svc.report(c.as(c.district())).restrictedSets());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.close(c.as(c.privacy()), inc, "retention_elapsed"), "retention has not passed for the live set");
        assertEquals(1, denials(c.tenant(), "RETENTION_NOT_REACHED"));
        var closed = svc.close(c.as(c.privacy()), old, "retention_elapsed");
        assertNotNull(closed.closedAt()); assertTrue(closed.restricted()); assertEquals(closed, svc.close(c.as(c.privacy()), old, "retention_elapsed"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.close(c.as(c.cmd()), old, "retention_elapsed"), "a commander cannot close a set");
    }

    /** True when the method returns a list of the element, directly, as a keyset page of it, or as a response entity holding either (so paging cannot hide a cross-incident listing from this guard). */
    private static boolean listOf(Method m, Class<?> element) {
        java.lang.reflect.Type t = m.getGenericReturnType();
        if (t instanceof ParameterizedType r && r.getRawType() == org.springframework.http.ResponseEntity.class) t = r.getActualTypeArguments()[0];
        if (t instanceof ParameterizedType p && p.getRawType() == com.opeshealth.medisentria.foundation.Keyset.Page.class) return p.getActualTypeArguments()[0] == element;
        return t instanceof ParameterizedType pt && pt.getRawType() == java.util.List.class && pt.getActualTypeArguments()[0] == element;
    }

    @Test void assignedAndIncidentContactListsPageByKeysetWithoutLossOrRepeat() { // paging: more rows than a page, tenant isolation
        Ctx c = ctx(), other = ctx();
        UUID inc = incident(c, "INVESTIGATING"), otherInc = incident(other, "INVESTIGATING");
        java.util.Set<UUID> mine = new java.util.HashSet<>();
        for (int i = 0; i < 8; i++) { var v = contact(c, inc, KINDS[i % KINDS.length]); mine.add(v.contactId()); if (i < 7) assign(c, v, c.tracer()); }
        assign(other, contact(other, otherInc, "HOUSEHOLD"), other.tracer());
        // the incident's contacts, commander view: 3 + 3 + 2, each once, newest first
        java.util.List<ContactView> all = new java.util.ArrayList<>(); String cursor = null; int pages = 0; java.util.Set<UUID> seen = new java.util.HashSet<>();
        do {
            var pg = svc.forIncidentPage(c.as(c.cmd()), inc, cursor, 3); pages++;
            assertEquals(8, pg.item().set().contacts(), "the set summary is repeated on every page");
            for (ContactView v : pg.item().contacts()) assertTrue(seen.add(v.contactId()), "repeated");
            all.addAll(pg.item().contacts()); cursor = pg.nextCursor();
        } while (cursor != null && pages < 10);
        assertEquals(3, pages); assertEquals(mine, seen);
        for (int i = 1; i < all.size(); i++) assertFalse(all.get(i).createdAt().isAfter(all.get(i - 1).createdAt()), "newest first");
        assertEquals(8, svc.forIncident(c.as(c.cmd()), inc).contacts().size());
        // a tracer's own assigned contacts: 7 over 3 pages; the unassigned one never appears; another tenant's never appears
        java.util.Set<UUID> assigned = new java.util.HashSet<>(); cursor = null; pages = 0;
        do {
            var pg = svc.assignedPage(c.as(c.tracer()), cursor, 3); pages++;
            for (ContactView v : pg.items()) { assertTrue(assigned.add(v.contactId()), "repeated"); assertTrue(mine.contains(v.contactId())); assertEquals(c.tracer(), v.assignee()); }
            cursor = pg.nextCursor();
        } while (cursor != null && pages < 10);
        assertEquals(3, pages); assertEquals(7, assigned.size()); assertEquals(7, svc.assigned(c.as(c.tracer())).size());
        // a tracer's page of an incident holds only their own assignments; a foreign cursor never reveals another tenant's rows
        assertEquals(7, svc.forIncidentPage(c.as(c.tracer()), inc, null, null).item().contacts().size());
        String foreign = svc.assignedPage(other.as(other.tracer()), null, 1).nextCursor();
        assertNull(foreign, "one assignment in the other tenant: a single page");
        assertThrows(IllegalArgumentException.class, () -> svc.assignedPage(c.as(c.tracer()), "not-a-cursor", 3));
    }
    private static final String[] KINDS = { "HOUSEHOLD", "HEALTHCARE", "COMMUNITY", "TRAVEL", "OCCUPATIONAL", "OTHER" };

    @Test void replaysConflictsRolesAndTenantIsolation() { // MS-08-T03
        Ctx a = ctx(), b = ctx();
        UUID inc = incident(a, "INVESTIGATING"), cid = UUID.randomUUID(); LocalDate exp = LocalDate.now().minusDays(1);
        var v = svc.create(a.as(a.cmd()), cid, inc, "link:syn-1", exp, "HOUSEHOLD", "purpose:p1", in(30));
        assertEquals(v, svc.create(a.as(a.cmd()), cid, inc, "link:syn-1", exp, "HOUSEHOLD", "purpose:p1", in(30)), "create replay");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.create(a.as(a.cmd()), cid, inc, "link:syn-1", exp, "TRAVEL", "purpose:p1", in(30)), "same id, different content");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.create(a.as(a.cmd()), UUID.randomUUID(), inc, "link:syn-1", exp, "HOUSEHOLD", "purpose:p1", in(30)), "one contact per person per incident");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.create(a.as(a.cmd()), UUID.randomUUID(), inc, "link:syn-2", exp, "HOUSEHOLD", "purpose:p1", in(40)), "retention is fixed by the first contact");
        assertThrows(IllegalArgumentException.class, () -> svc.create(a.as(a.cmd()), UUID.randomUUID(), inc, "Jane Doe", exp, "HOUSEHOLD", "purpose:p1", null), "no names: opaque references only");
        assertThrows(IllegalArgumentException.class, () -> svc.create(a.as(a.cmd()), UUID.randomUUID(), inc, "link:syn-3", exp, "GOSSIP", "purpose:p1", null));
        assertThrows(IllegalArgumentException.class, () -> svc.create(a.as(a.cmd()), UUID.randomUUID(), inc, "link:syn-3", exp, "OTHER", null, null), "a purpose reference is required");
        UUID asg = UUID.randomUUID();
        var assigned = svc.assign(a.as(a.cmd()), cid, asg, a.tracer());
        assertEquals(assigned, svc.assign(a.as(a.cmd()), cid, asg, a.tracer()), "assignment replay");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.assign(a.as(a.cmd()), cid, asg, a.tracer2()));
        UUID oid = UUID.randomUUID();
        var done = svc.recordOutcome(a.as(a.tracer()), cid, oid, "REACHED", "note:call-1");
        assertEquals(done, svc.recordOutcome(a.as(a.tracer()), cid, oid, "REACHED", "note:call-1"), "outcome replay");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.recordOutcome(a.as(a.tracer()), cid, oid, "CLEARED", "note:call-1"));
        assertThrows(IllegalArgumentException.class, () -> svc.recordOutcome(a.as(a.tracer()), cid, UUID.randomUUID(), "DEAD", null));
        // Roles: each action is limited to its role; an unknown person has nothing.
        assertThrows(FoundationExceptions.Denied.class, () -> svc.create(a.as(a.tracer()), UUID.randomUUID(), inc, "link:z", exp, "OTHER", "purpose:p1", null));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.create(a.as(a.district()), UUID.randomUUID(), inc, "link:z", exp, "OTHER", "purpose:p1", null));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.assign(a.as(a.district()), cid, UUID.randomUUID(), a.tracer2()));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.recordOutcome(a.as(a.cmd()), cid, UUID.randomUUID(), "REACHED", null), "a commander does not record outcomes");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.report(a.as(a.tracer())));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.sets(a.as(subject("none"))));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.assigned(a.as(a.district())));
        assertTrue(denials(a.tenant(), "NO_ACTIVE_GRANT") >= 6);
        // Tenant isolation.
        assertThrows(FoundationExceptions.Missing.class, () -> svc.detail(b.as(b.cmd()), cid));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.assign(b.as(b.cmd()), cid, UUID.randomUUID(), b.tracer()));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.recordOutcome(b.as(b.tracer()), cid, UUID.randomUUID(), "REACHED", null));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.create(b.as(b.cmd()), UUID.randomUUID(), inc, "link:iso", exp, "OTHER", "purpose:p1", in(10)), "another tenant's incident");
        assertThrows(FoundationExceptions.Missing.class, () -> svc.forIncident(b.as(b.district()), inc));
        assertTrue(svc.sets(b.as(b.district())).isEmpty()); assertTrue(svc.assigned(b.as(b.tracer())).isEmpty());
        var rep = svc.report(b.as(b.district()));
        assertEquals(0, rep.contacts()); assertNull(rep.completionPercent(), "no assigned contacts means no rate, not zero"); assertNull(rep.meanEscalationHours());
        assertEquals(1, svc.report(a.as(a.district())).contacts());
    }

    @Test void publishedReportSuppressesSmallCountsAndDifferencingGroups() { // MS-08-T03 (small-count suppression gap)
        Ctx c = ctx();
        UUID inc = incident(c, "INVESTIGATING");
        ContactView a = contact(c, inc, "HOUSEHOLD"), b = contact(c, inc, "HEALTHCARE");
        assign(c, a, c.tracer()); assign(c, b, c.tracer()); outcome(c, a, c.tracer(), "REACHED");
        var pub = svc.publishedReport(c.as(c.district()));
        assertEquals(5, pub.threshold());
        for (var f : pub.figures()) if (f.key().startsWith("CONTACTS")) { assertEquals("SUPPRESSED", f.status(), f.key()); assertNull(f.value()); }
        var esc = pub.figures().stream().filter(f -> f.key().equals("CONTACT_ESCALATIONS")).findFirst().orElseThrow();
        assertEquals("OK", esc.status(), "a true zero is published as zero"); assertEquals(0L, esc.value());
        assertNull(pub.completionPercent(), "a rate over suppressed counts is withheld");
        for (int i = 0; i < 4; i++) assign(c, contact(c, inc, "HOUSEHOLD"), c.tracer());
        var big = svc.publishedReport(c.as(c.district()));
        var contacts = big.figures().stream().filter(f -> f.key().equals("CONTACTS")).findFirst().orElseThrow();
        assertEquals("SUPPRESSED", contacts.status(), "a total is suppressed with its small parts so they cannot be recovered by subtraction");
        assertEquals(6, svc.report(c.as(c.district())).contacts(), "the operational report for authorised roles is unchanged");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.publishedReport(c.as(c.tracer())));
    }
}

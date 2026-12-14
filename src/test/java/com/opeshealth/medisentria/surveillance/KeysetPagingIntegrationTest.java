package com.opeshealth.medisentria.surveillance;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.forms.FormService;
import com.opeshealth.medisentria.forms.FormService.FieldDef;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Keyset;
import com.opeshealth.medisentria.foundation.Principal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Keyset paging over more rows than the page size: every row exactly once across pages, rows added while paging do not shift
 * or repeat entries, the state filter and tenant isolation hold, and a malformed cursor is refused. Synthetic data only.
 */
class KeysetPagingIntegrationTest extends FoundationTestBase {
    @Autowired SurveillanceService svc;
    @Autowired FormService forms;
    @Autowired com.opeshealth.medisentria.foundation.access.AccessService access;
    static final String SYSTEM = "ICD-10-WHO", VERSION = "2019";

    private record Ctx(UUID tenant, String officer, String admin, String reviewer, String collector) {
        Principal as(String who) { return principal(tenant, who); }
    }
    private Ctx ctx() {
        UUID t = UUID.randomUUID();
        Ctx c = new Ctx(t, subject("off"), subject("adm"), subject("rev"), subject("col"));
        grant(t, c.officer(), "surveillance_officer", "disease_surveillance");
        grant(t, c.admin(), "form_admin", "form_collection"); grant(t, c.reviewer(), "clinical_reviewer", "form_collection"); grant(t, c.collector(), "data_collector", "form_collection");
        return c;
    }
    /** Inserts signals; several share one ingested_at so the id tiebreak is exercised. */
    private List<UUID> signals(UUID tenant, int n, String state, boolean withNotification) { return signals(tenant, n, state, withNotification, false); }
    private List<UUID> signals(UUID tenant, int n, String state, boolean withNotification, boolean newer) {
        List<UUID> ids = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            UUID id = UUID.randomUUID(); ids.add(id);
            String at = newer ? "now() + interval '1 hour'" : i % 3 == 0 ? "timestamptz '2026-01-01 00:00:00+00'" : "now() - interval '" + i + " minutes'";
            adminSql("insert into case_signal(tenant_id,signal_id,facility_id,evidence_ref,source_version,patient_link,code_system,code_version,condition_code,event_time,ingested_by,ingested_at)"
                + " values (?,?,?,?,'v1','link:syn-page',?,?,'Z99',now()-interval '1 hour','fixture'," + at + ")", tenant, id, FACILITY, "evidence:page-" + id, SYSTEM, VERSION);
            adminSql("insert into case_signal_event(tenant_id,signal_id,state,reason_code,actor) values (?,?,'QUARANTINED','NO_APPROVED_POLICY','fixture')", tenant, id);
            if (state.equals("CLASSIFIED")) adminSql("insert into case_signal_event(tenant_id,signal_id,state,classification,actor) values (?,?,'CLASSIFIED','CONFIRMED','fixture')", tenant, id);
            if (withNotification) {
                UUID nid = UUID.randomUUID();
                adminSql("insert into notification(tenant_id,notification_id,signal_id,recipient_ref,legal_basis,deadline,created_by,created_at) values (?,?,?,'ref:syn','synthetic-basis',now()+interval '1 day','fixture',"
                    + (i % 3 == 0 ? "timestamptz '2026-01-02 00:00:00+00'" : "now() - interval '" + i + " minutes'") + ")", tenant, nid, id);
                adminSql("insert into notification_event(tenant_id,notification_id,state,actor) values (?,?,'DRAFT','fixture')", tenant, nid);
            }
        }
        return ids;
    }
    private <T> List<T> walk(Function<String, Keyset.Page<T>> fetch, Function<T, UUID> key, int expectedPages) {
        List<T> all = new ArrayList<>(); Set<UUID> seen = new HashSet<>(); String cursor = null; int pages = 0;
        do {
            var pg = fetch.apply(cursor); pages++;
            for (T t : pg.items()) assertTrue(seen.add(key.apply(t)), "row repeated across pages");
            all.addAll(pg.items()); cursor = pg.nextCursor();
        } while (cursor != null && pages < 50);
        assertEquals(expectedPages, pages);
        return all;
    }

    @Test void signalsPageWithoutLossOrRepeatAndStateFilterAndTenantIsolation() {
        Ctx c = ctx(), other = ctx();
        Set<UUID> mine = new HashSet<>(signals(c.tenant(), 12, "QUARANTINED", false));
        mine.addAll(signals(c.tenant(), 5, "CLASSIFIED", false));
        signals(other.tenant(), 9, "QUARANTINED", false);
        var all = walk(cur -> svc.signalsPage(c.as(c.officer()), null, cur, 5), SurveillanceService.SignalView::signalId, 4);
        assertEquals(mine, all.stream().map(SurveillanceService.SignalView::signalId).collect(java.util.stream.Collectors.toSet()), "no row lost, none from another tenant");
        for (int i = 1; i < all.size(); i++) assertFalse(all.get(i).ingestedAt().isAfter(all.get(i - 1).ingestedAt()), "newest first");
        var classified = walk(cur -> svc.signalsPage(c.as(c.officer()), "CLASSIFIED", cur, 2), SurveillanceService.SignalView::signalId, 3);
        assertEquals(5, classified.size());
        assertEquals(17, walk(cur -> svc.signalsPage(c.as(c.officer()), null, cur, 200), SurveillanceService.SignalView::signalId, 1).size(), "default size is the old 200");
        assertEquals(17, svc.signals(c.as(c.officer()), null).size(), "the array method still serves the first page");
        // a cursor taken in one tenant never reveals another tenant's rows
        String foreign = svc.signalsPage(other.as(other.officer()), null, null, 3).nextCursor();
        assertNotNull(foreign);
        assertTrue(svc.signalsPage(c.as(c.officer()), null, foreign, 50).items().stream().allMatch(s -> mine.contains(s.signalId())));
        assertThrows(IllegalArgumentException.class, () -> svc.signalsPage(c.as(c.officer()), null, "not-a-cursor", 5));
    }

    @Test void rowsAddedWhilePagingDoNotShiftOrRepeatEntries() {
        Ctx c = ctx();
        Set<UUID> first = new HashSet<>(signals(c.tenant(), 6, "QUARANTINED", false));
        var p1 = svc.signalsPage(c.as(c.officer()), null, null, 4);
        // newer rows arrive between pages: the next page continues strictly after the last row served
        Set<UUID> arrived = new HashSet<>(signals(c.tenant(), 3, "QUARANTINED", false, true));
        var p2 = svc.signalsPage(c.as(c.officer()), null, p1.nextCursor(), 4);
        Set<UUID> served = new HashSet<>(); p1.items().forEach(s -> served.add(s.signalId()));
        for (var s : p2.items()) assertTrue(served.add(s.signalId()), "repeated");
        assertTrue(p2.items().stream().noneMatch(s -> arrived.contains(s.signalId())), "new arrivals are newer than the cursor and never shift older pages");
        assertEquals(2, p2.items().size(), "the two older rows that remain");
        assertNull(p2.nextCursor());
        assertTrue(first.containsAll(p2.items().stream().map(SurveillanceService.SignalView::signalId).toList()));
    }

    @Test void notificationsPageWithoutLossOrRepeat() {
        Ctx c = ctx(), other = ctx();
        signals(other.tenant(), 4, "QUARANTINED", true);
        Set<UUID> sigs = new HashSet<>(signals(c.tenant(), 11, "QUARANTINED", true));
        var all = walk(cur -> svc.notificationsPage(c.as(c.officer()), cur, 4), SurveillanceService.NotificationView::notificationId, 3);
        assertEquals(11, all.size());
        assertTrue(all.stream().allMatch(n -> sigs.contains(n.signalId())), "tenant isolation");
        assertEquals(11, svc.notifications(c.as(c.officer())).size());
    }

    @Test void formResponsesPageWithoutLossOrRepeat() {
        Ctx c = ctx(), other = ctx();
        UUID form = UUID.randomUUID();
        forms.propose(c.as(c.admin()), form, "PAGE_FORM", 1, List.of(new FieldDef("visit_date", "DATE", true, "Visit", "Visite", null, null, null, null, null, null)));
        forms.decide(c.as(c.reviewer()), form, "APPROVE", "approval:form");
        Set<UUID> ids = new HashSet<>();
        for (int i = 0; i < 9; i++) { UUID r = UUID.randomUUID(); ids.add(r); forms.submit(c.as(c.collector()), r, form, Map.of("visit_date", "2026-12-0" + (1 + i % 9))); }
        var all = walk(cur -> forms.responsesPage(c.as(c.admin()), form, cur, 4), FormService.ResponseView::responseId, 3);
        assertEquals(ids, all.stream().map(FormService.ResponseView::responseId).collect(java.util.stream.Collectors.toSet()));
        assertEquals(9, forms.responses(c.as(c.admin()), form).size());
        assertThrows(RuntimeException.class, () -> forms.responsesPage(other.as(other.admin()), form, null, 4), "another tenant cannot read the form's responses");
        assertEquals(1, forms.formsPage(c.as(c.admin()), null, 5).items().size());
        assertTrue(forms.formsPage(other.as(other.admin()), null, 5).items().isEmpty());
    }

    @Test void accessGrantListPagesWithoutLossOrRepeatAndFiltersBySubject() {
        UUID t = UUID.randomUUID(), other = UUID.randomUUID();
        String requester = subject("req"), reviewer = subject("rev"), otherReq = subject("req");
        grant(t, requester, "tenant_admin", "foundation_administration"); grant(t, reviewer, "security_admin", "foundation_administration"); grant(other, otherReq, "tenant_admin", "foundation_administration");
        Set<UUID> mine = new HashSet<>();
        String target = subject("target");
        for (int i = 0; i < 7; i++)
            mine.add(access.request(principal(t, requester), new com.opeshealth.medisentria.foundation.access.AccessService.RequestCommand(UUID.randomUUID(), i < 3 ? target : subject("sub"), "registry_steward", "tenant", "registry_management",
                java.time.Instant.now().minusSeconds(60), java.time.Instant.now().plusSeconds(86400))).grantId());
        access.request(principal(other, otherReq), new com.opeshealth.medisentria.foundation.access.AccessService.RequestCommand(UUID.randomUUID(), subject("sub"), "registry_steward", "tenant", "registry_management",
            java.time.Instant.now().minusSeconds(60), java.time.Instant.now().plusSeconds(86400)));
        var all = walk(cur -> access.listPage(principal(t, reviewer), null, cur, 3), com.opeshealth.medisentria.foundation.access.AccessService.GrantView::grantId, 3);
        assertEquals(9, all.size(), "the 7 requests plus the 2 fixture grants of this tenant, none from the other tenant");
        assertTrue(all.stream().map(com.opeshealth.medisentria.foundation.access.AccessService.GrantView::grantId).collect(java.util.stream.Collectors.toSet()).containsAll(mine));
        assertEquals(3, walk(cur -> access.listPage(principal(t, reviewer), target, cur, 2), com.opeshealth.medisentria.foundation.access.AccessService.GrantView::grantId, 2).size());
        assertEquals(9, access.list(principal(t, reviewer), null).size());
    }
}

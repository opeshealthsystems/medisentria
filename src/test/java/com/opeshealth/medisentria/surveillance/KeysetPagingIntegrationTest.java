package com.opeshealth.medisentria.surveillance;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.forms.FormService;
import com.opeshealth.medisentria.forms.FormService.FieldDef;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Keyset;
import com.opeshealth.medisentria.foundation.ListFilter;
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

    @Autowired EpisodeService episodes;
    @Autowired com.opeshealth.medisentria.programmes.MalariaService malaria;
    @Autowired com.opeshealth.medisentria.reporting.PerformanceService performance;
    private static ListFilter filter(String from, String to, String status, String search) { return new ListFilter(from, to, status, search); }

    @Test void periodStatusAndSearchNarrowTheWholeListNotJustOnePage() {
        Ctx c = ctx(), other = ctx();
        signals(c.tenant(), 9, "QUARANTINED", true); UUID wanted = signals(c.tenant(), 3, "CLASSIFIED", false).getFirst();
        signals(other.tenant(), 4, "CLASSIFIED", false);
        adminSql("insert into case_signal(tenant_id,signal_id,facility_id,evidence_ref,source_version,patient_link,code_system,code_version,condition_code,event_time,ingested_by) values (?,?,?,'evidence:old','v1','link:old',?,?,'A00','2025-03-31 23:30:00+00','fixture')", c.tenant(), UUID.randomUUID(), FACILITY, SYSTEM, VERSION);
        Principal p = c.as(c.officer());
        assertEquals(3, walk(cur -> svc.signalsPage(p, null, filter(null, null, "CLASSIFIED", null), cur, 2), SurveillanceService.SignalView::signalId, 2).size(), "own tenant only, across pages");
        assertEquals(List.of("A00"), svc.signalsPage(p, null, filter("2025-03-01", "2025-03-31", null, null), null, null).items().stream().map(SurveillanceService.SignalView::conditionCode).toList(), "the last day is included");
        assertEquals(0, svc.signalsPage(p, null, filter("2025-04-01", "2025-04-30", null, null), null, null).items().size());
        assertEquals(List.of(wanted), svc.signalsPage(p, null, filter(null, null, null, wanted.toString().toUpperCase()), null, null).items().stream().map(SurveillanceService.SignalView::signalId).toList());
        assertEquals(0, svc.signalsPage(p, null, filter(null, null, null, "%"), null, null).items().size(), "wildcards are plain text");
        assertThrows(IllegalArgumentException.class, () -> svc.signalsPage(p, null, filter(null, null, "NOPE", null), null, null));

        UUID late = svc.notifications(p).getFirst().notificationId();
        adminSql("insert into notification_event(tenant_id,notification_id,state,route,actor) values (?,?,'SENT','FACILITY','fixture')", c.tenant(), late);
        assertEquals(List.of(late), svc.notificationsPage(p, filter(null, null, "SENT", "REF:SYN"), null, 2).items().stream().map(SurveillanceService.NotificationView::notificationId).toList(), "found although it is not on a first page of two");
        assertEquals(0, svc.notificationsPage(p, filter(null, null, "OVERDUE", null), null, null).items().size());
        assertEquals(3, svc.notificationsPage(p, filter("2026-01-02", "2026-01-02", null, null), null, null).items().size());
    }

    @Test void episodesMalariaRecordsAndObligationsFilterToo() {
        Ctx c = ctx(); UUID t = c.tenant();
        grant(t, c.officer(), "malaria_officer", "malaria_programme"); grant(t, c.officer(), "analyst", "facility_performance");
        UUID def = UUID.randomUUID(), pol = UUID.randomUUID(), done = UUID.randomUUID();
        adminSql("insert into case_policy(tenant_id,policy_id,code_system,code_version,disease_code,notify_within_hours,legal_basis,proposed_by) values (?,?,?,?,'B50',24,'basis','fixture')", t, pol, SYSTEM, VERSION);
        adminSql("insert into malaria_definition(tenant_id,definition_id,policy_id,proposed_by) values (?,?,?,'fixture')", t, def, pol);
        for (int i = 0; i < 4; i++) {
            UUID ep = UUID.randomUUID(), rec = i == 0 ? done : UUID.randomUUID();
            adminSql("insert into disease_episode(tenant_id,episode_id,patient_link,code_system,code_version,condition_code,opened_by,opened_at) values (?,?,?,?,?,'B50','fixture',?::timestamptz)", t, ep, "link:P" + i, SYSTEM, VERSION, "2026-0" + (i + 1) + "-10 12:00:00+00");
            adminSql("insert into episode_correction(tenant_id,episode_id,classification,reason_code,actor) values (?,?,?,'REVIEW','fixture')", t, ep, i < 2 ? "CONFIRMED" : "PROBABLE");
            adminSql("insert into malaria_record(tenant_id,record_id,episode_id,definition_id,created_by) values (?,?,?,?,'fixture')", t, rec, ep, def);
            adminSql("insert into perf_obligation(tenant_id,obligation_id,facility_ref,period,expected_count,due_at,registered_by) values (?,?,?,?,1,?::timestamptz,'fixture')", t, UUID.randomUUID(), FACILITY, "2026-0" + (i + 1), "2026-0" + (i + 2) + "-05 00:00:00+00");
        }
        adminSql("insert into malaria_evidence(tenant_id,evidence_id,record_id,kind,evidence_ref,result_code,occurred_on,actor) values (?,?,?,'OUTCOME','ev:o','DIED',now(),'fixture')", t, UUID.randomUUID(), done);
        Principal p = c.as(c.officer());
        assertEquals(2, walk(cur -> episodes.listPage(p, filter(null, null, "CONFIRMED", null), cur, 1), EpisodeService.EpisodeView::episodeId, 2).size());
        assertEquals(List.of("link:P2"), episodes.listPage(p, filter("2026-03-01", "2026-03-31", "PROBABLE", "p2"), null, null).items().stream().map(EpisodeService.EpisodeView::patientLink).toList());
        assertEquals(List.of(done), malaria.list(p, filter(null, null, "DIED", null), 0).stream().map(com.opeshealth.medisentria.programmes.MalariaService.RecordView::recordId).toList());
        assertEquals(3, malaria.list(p, filter(null, null, "NONE", null), 0).size()); assertEquals(1, malaria.list(p, filter(null, null, null, "link:p3"), 0).size());
        assertEquals(List.of("2026-02"), performance.listPage(p, filter("2026-03-01", "2026-03-31", null, null), null, null).items().stream().map(com.opeshealth.medisentria.reporting.PerformanceService.ObligationView::period).toList());
        assertEquals(1, performance.listPage(p, filter(null, null, "NO_REPORT_RECEIVED", "2026-04"), null, null).items().size());
    }

    @Test void badFiltersAreRefusedNotIgnored() {
        for (String[] f : new String[][] { { "2026-02-30", null, null, null }, { null, "yesterday", null, null }, { "2026-02-02", "2026-02-01", null, null }, { null, null, "a b", null }, { null, null, null, "x".repeat(101) } })
            assertThrows(IllegalArgumentException.class, () -> filter(f[0], f[1], f[2], f[3]));
    }
}

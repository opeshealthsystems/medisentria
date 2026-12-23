package com.opeshealth.medisentria.reporting;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.foundation.access.AccessService;
import com.opeshealth.medisentria.reporting.AreaDashboardService.*;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Facility, district and region dashboards against PostgreSQL: scope, tenant isolation, small-count suppression, missing is never zero. Synthetic data only. */
class AreaDashboardIntegrationTest extends FoundationTestBase {
    @Autowired AreaDashboardService svc;
    @Autowired AccessService access;
    @Autowired DashboardExploreService explore;
    @Autowired DataQualityService dq;

    /** Region R1 holds districts D1 (areas H1, H2) and D2 (area H3); region R2 holds district D3 (area H4). One active facility in each health area. */
    private record World(UUID tenant, UUID f1, UUID f2, UUID f3, UUID f4, String r1, String d1, String d2, String d3, String r2) {}

    private World world() {
        UUID t = UUID.randomUUID(), v = UUID.randomUUID();
        String x = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        String r1 = "R1-" + x, d1 = "D1-" + x, d2 = "D2-" + x, d3 = "D3-" + x, r2 = "R2-" + x, h1 = "H1-" + x, h2 = "H2-" + x, h3 = "H3-" + x, h4 = "H4-" + x;
        adminSql("insert into geography_version(tenant_id,version_id,country_code,authority_ref,effective_from,source_hash,imported_by) values (?,?,'CM','authority:syn','2024-01-01',repeat('a',64),'fixture')", t, v);
        String[][] units = { {r1, "REGION", null}, {r2, "REGION", null}, {d1, "DISTRICT", r1}, {d2, "DISTRICT", r1}, {d3, "DISTRICT", r2}, {h1, "HEALTH_AREA", d1}, {h2, "HEALTH_AREA", d1}, {h3, "HEALTH_AREA", d2}, {h4, "HEALTH_AREA", d3} };
        for (String[] u : units) adminSql("insert into geography_unit(tenant_id,version_id,code,level,name,parent_code,valid_from) values (?,?,?,?,?,?,'2020-01-01')", t, v, u[0], u[1], "Name " + u[0], u[2]);
        adminSql("insert into geography_event(tenant_id,version_id,state,actor,approval_ref) values (?,?,'PUBLISHED','fixture','fixture:approval')", t, v);
        return new World(t, facility(t, "SYN-F1-" + x, h1), facility(t, "SYN-F2-" + x, h2), facility(t, "SYN-F3-" + x, h3), facility(t, "SYN-F4-" + x, h4), r1, d1, d2, d3, r2);
    }
    private UUID facility(UUID t, String code, String area) {
        UUID f = UUID.randomUUID();
        adminSql("insert into facility_submission(tenant_id,facility_ref,revision,official_code,authority_ref,registry_basis,licence_ref,licence_expiry,geography_code,representative_ref,submitted_by) values (?,?,1,?,'authority:syn','SYNTHETIC','lic:syn',current_date+365,?,'rep:syn','fixture')", t, f, code, area);
        adminSql("insert into facility_event(tenant_id,facility_ref,revision,state,actor) values (?,?,1,'ACTIVATED','fixture')", t, f);
        return f;
    }
    /** n overdue obligations (one per month, nothing received) for a facility. */
    private void overdue(UUID t, UUID f, int n) {
        for (int i = 1; i <= n; i++) adminSql("insert into perf_obligation(tenant_id,obligation_id,facility_ref,period,expected_count,due_at,registered_by) values (?,?,?,?,1,now()-interval '3 days','fixture')", t, UUID.randomUUID(), f, String.format("2025-%02d", i));
    }
    private static FigureView fig(RowView r, String key) { return r.figures().stream().filter(f -> f.key().equals(key)).findFirst().orElseThrow(); }
    private static RowView row(View v, String name) { return v.rows().stream().filter(r -> name.equals(r.name())).findFirst().orElseThrow(); }

    @Test void facilityPersonSeesOnlyOwnFacilityAndMissingIsNeverZero() { // T01
        World w = world();
        overdue(w.tenant(), w.f1(), 3); overdue(w.tenant(), w.f2(), 2);
        String a = subject("fa1"), b = subject("fa2");
        grant(w.tenant(), a, "facility_admin", "facility_performance", "facility:" + w.f1());
        grant(w.tenant(), a, "pharmacist", "commodity_monitoring", "facility:" + w.f1()); // stock readable, but nothing ever received
        grant(w.tenant(), a, "surveillance_officer", "disease_surveillance", "facility:" + w.f1()); // readable, nothing ingested yet
        grant(w.tenant(), a, "facility_data_officer", "data_quality", "facility:" + w.f1()); // readable, checks never run
        grant(w.tenant(), b, "facility_admin", "facility_performance", "facility:" + w.f2());
        View va = svc.facility(principal(w.tenant(), a));
        assertEquals("FACILITY", va.level());
        assertEquals(1, va.rows().size(), "one facility only");
        RowView r = va.rows().getFirst();
        assertEquals(w.f1().toString(), r.facilityRef());
        assertEquals(3L, fig(r, "REPORTS_OVERDUE").value());
        assertEquals("OK", fig(r, "REPORTS_OVERDUE").status());
        FigureView stock = fig(r, "STOCKOUTS");
        assertNull(stock.value(), "no stock ever received is not zero"); assertEquals("NO_DATA", stock.status()); assertEquals("NO_DATA", stock.freshness());
        FigureView signals = fig(r, "SIGNALS_AWAITING");
        assertEquals("NO_DATA", signals.status()); assertNull(signals.value());
        assertEquals("NO_DATA", fig(r, "QUALITY_ISSUES_OPEN").status(), "checks that never ran are not zero issues");
        assertEquals(4, va.feeds().size());
        View vb = svc.facility(principal(w.tenant(), b));
        assertEquals("NOT_PERMITTED", fig(vb.rows().getFirst(), "SIGNALS_AWAITING").status(), "a source the person cannot read is never shown as zero");
        assertNull(fig(vb.rows().getFirst(), "SIGNALS_AWAITING").value());
        assertEquals(List.of(w.f2().toString()), vb.rows().stream().map(RowView::facilityRef).toList());
        assertEquals(2L, fig(vb.rows().getFirst(), "REPORTS_OVERDUE").value());
    }

    @Test void tenantWideOrUnrelatedGrantsAreNotAFacilityDashboard() { // T02
        World w = world();
        String tenantWide = subject("tw"), nobody = subject("nb");
        grant(w.tenant(), tenantWide, "facility_admin", "facility_performance"); // whole tenant: national territory, not a facility person
        grant(w.tenant(), nobody, "auditor", "audit_review");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.facility(principal(w.tenant(), tenantWide)));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.facility(principal(w.tenant(), nobody)));
        assertTrue(denials(w.tenant(), "NO_ACTIVE_GRANT") >= 2, "denials are audited");
    }

    @Test void districtOfficerSeesOnlyOwnDistrictFacilitiesWithSuppression() { // T03
        World w = world();
        overdue(w.tenant(), w.f1(), 3); overdue(w.tenant(), w.f2(), 9); overdue(w.tenant(), w.f3(), 12);
        String o = subject("dd");
        grant(w.tenant(), o, "district_data_officer", "area_dashboard", "area:" + w.d1());
        View v = svc.district(principal(w.tenant(), o), null);
        assertEquals("DISTRICT", v.level()); assertEquals(w.d1(), v.areaCode());
        assertEquals(2, v.rows().size(), "facilities of the other district never appear");
        assertEquals(2, v.facilityCount());
        RowView small = v.rows().stream().filter(r -> w.f1().toString().equals(r.facilityRef())).findFirst().orElseThrow();
        assertEquals("SUPPRESSED", fig(small, "REPORTS_OVERDUE").status()); assertNull(fig(small, "REPORTS_OVERDUE").value());
        RowView big = v.rows().stream().filter(r -> w.f2().toString().equals(r.facilityRef())).findFirst().orElseThrow();
        assertEquals(9L, fig(big, "REPORTS_OVERDUE").value());
        FigureView total = fig(v.total(), "REPORTS_OVERDUE");
        assertNull(total.value(), "a total next to a suppressed row would reveal it by subtraction"); assertEquals("LINKED", total.status());
        assertEquals("NO_DATA", fig(v.total(), "STOCKOUTS").status(), "missing is never zero");
        assertNull(fig(v.total(), "STOCKOUTS").value());
        // another district's grant is not implied, and an explicit request for it is refused and audited
        assertThrows(FoundationExceptions.Denied.class, () -> svc.district(principal(w.tenant(), o), w.d2()));
        assertEquals(1, denials(w.tenant(), "AREA_NOT_GRANTED"));
        // a district role does not open the regional dashboard
        assertThrows(FoundationExceptions.Denied.class, () -> svc.region(principal(w.tenant(), o), null));
    }

    @Test void regionTotalIsShownWhenNoRowIsSmall() { // T04
        World w = world();
        overdue(w.tenant(), w.f1(), 6); overdue(w.tenant(), w.f2(), 6); overdue(w.tenant(), w.f3(), 7); overdue(w.tenant(), w.f4(), 2);
        String o = subject("rg");
        grant(w.tenant(), o, "regional_data_officer", "area_dashboard", "area:" + w.r1());
        View v = svc.region(principal(w.tenant(), o), null);
        assertEquals("REGION", v.level());
        assertEquals(Set.of("Name " + w.d1(), "Name " + w.d2()), new TreeSet<>(v.rows().stream().map(RowView::name).toList()), "district D3 of the other region never appears");
        assertEquals(12L, fig(row(v, "Name " + w.d1()), "REPORTS_OVERDUE").value());
        assertEquals(7L, fig(row(v, "Name " + w.d2()), "REPORTS_OVERDUE").value());
        assertEquals(19L, fig(v.total(), "REPORTS_OVERDUE").value());
        assertEquals(3, v.facilityCount());
        assertThrows(FoundationExceptions.Denied.class, () -> svc.region(principal(w.tenant(), o), w.r2()));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.district(principal(w.tenant(), o), null));
    }

    @Test void otherTenantsFacilitiesNeverCount() { // T05
        World a = world(), b = world();
        overdue(a.tenant(), a.f1(), 6); overdue(b.tenant(), b.f1(), 8);
        String o = subject("iso");
        grant(a.tenant(), o, "district_data_officer", "area_dashboard", "area:" + a.d1());
        View v = svc.district(principal(a.tenant(), o), null);
        assertEquals(6L, fig(v.total(), "REPORTS_OVERDUE").value());
        // the same subject name in another tenant has no grant there
        assertThrows(FoundationExceptions.Denied.class, () -> svc.district(principal(b.tenant(), o), null));
    }

    @Test void areaGrantsFollowTheAccessGrantRules() { // T06
        World w = world();
        String admin = subject("adm"), approver = subject("apr"), who = subject("who");
        grant(w.tenant(), admin, "tenant_admin", "foundation_administration");
        grant(w.tenant(), approver, "security_admin", "foundation_administration");
        Principal pa = principal(w.tenant(), admin);
        Instant from = Instant.now(), to = from.plusSeconds(86400);
        var bad1 = new AccessService.RequestCommand(UUID.randomUUID(), who, "district_data_officer", "tenant", "area_dashboard", from, to);
        assertThrows(FoundationExceptions.Rejected.class, () -> access.request(pa, bad1));
        var bad2 = new AccessService.RequestCommand(UUID.randomUUID(), who, "facility_admin", "area:" + w.d1(), "facility_performance", from, to);
        assertThrows(FoundationExceptions.Rejected.class, () -> access.request(pa, bad2));
        var bad3 = new AccessService.RequestCommand(UUID.randomUUID(), who, "district_data_officer", "area:NOPE-0", "area_dashboard", from, to);
        assertThrows(FoundationExceptions.Rejected.class, () -> access.request(pa, bad3), "an area that is not in force");
        var bad4 = new AccessService.RequestCommand(UUID.randomUUID(), who, "district_data_officer", "area:" + w.r1(), "area_dashboard", from, to);
        assertThrows(FoundationExceptions.Rejected.class, () -> access.request(pa, bad4), "a district role over a region");
        UUID id = UUID.randomUUID();
        var ok = new AccessService.RequestCommand(id, who, "district_data_officer", "area:" + w.d1(), "area_dashboard", from, to);
        assertEquals("REQUESTED", access.request(pa, ok).state());
        assertThrows(FoundationExceptions.Denied.class, () -> svc.district(principal(w.tenant(), who), null), "requested is not approved");
        assertEquals("APPROVED", access.decide(principal(w.tenant(), approver), id, "APPROVE", "approval:syn-1").state());
        assertEquals(w.d1(), svc.district(principal(w.tenant(), who), null).areaCode());
        assertEquals("REVOKED", access.decide(principal(w.tenant(), approver), id, "REVOKE", "approval:syn-2").state());
        assertThrows(FoundationExceptions.Denied.class, () -> svc.district(principal(w.tenant(), who), null), "revoked");
    }

    @Test void anOmittedSmallGroupStillWithholdsTheTotal() { // T07: more than 200 rows
        World w = world();
        UUID big = null, small = null;
        String h = "H1-" + w.d1().substring(3);
        for (int i = 0; i <= 200; i++) { UUID f = facility(w.tenant(), String.format("SYN-F-%03d", i), h); if (i == 0) big = f; if (i == 200) small = f; }
        overdue(w.tenant(), big, 6); overdue(w.tenant(), small, 3);
        String o = subject("cap");
        grant(w.tenant(), o, "district_data_officer", "area_dashboard", "area:" + w.d1());
        View v = svc.district(principal(w.tenant(), o), null);
        assertTrue(v.rowsCapped()); assertEquals(200, v.rows().size());
        assertTrue(v.rows().stream().noneMatch(r -> "SYN-F-200".equals(r.name())), "the small facility is not listed");
        assertEquals(6L, fig(v.rows().getFirst(), "REPORTS_OVERDUE").value());
        FigureView total = fig(v.total(), "REPORTS_OVERDUE");
        assertNull(total.value(), "6 visible and a total of 9 would reveal the omitted 3"); assertEquals("LINKED", total.status());
    }

    @Test void deniedDetectionsDoNotMakeQualityChecksLookFresh() { // T08
        World w = world();
        String a = subject("dq"), steward = subject("st"), stranger = subject("sx");
        grant(w.tenant(), a, "facility_data_officer", "data_quality", "facility:" + w.f1());
        grant(w.tenant(), steward, "data_steward", "data_quality");
        grant(w.tenant(), stranger, "auditor", "audit_review");
        assertThrows(FoundationExceptions.Denied.class, () -> dq.detect(principal(w.tenant(), stranger))); // audited DENY on DQ_DETECT
        FigureView q = fig(svc.facility(principal(w.tenant(), a)).rows().getFirst(), "QUALITY_ISSUES_OPEN");
        assertEquals("NO_DATA", q.status(), "a denied attempt is not a check that ran");
        dq.detect(principal(w.tenant(), steward));
        assertEquals("OK", fig(svc.facility(principal(w.tenant(), a)).rows().getFirst(), "QUALITY_ISSUES_OPEN").status());
    }

    private void confirmed(UUID t, UUID f, int n) {
        for (int i = 0; i < n; i++) {
            UUID g = UUID.randomUUID();
            adminSql("insert into case_signal(tenant_id,signal_id,facility_id,evidence_ref,source_version,patient_link,code_system,code_version,condition_code,event_time,ingested_by) values (?,?,?,?,'1',?,'ICD-10-WHO','2019','B50',now(),'fixture')", t, g, f, "ev:" + g, "link:" + g);
            adminSql("insert into case_signal_event(tenant_id,signal_id,state,classification,actor) values (?,?,'CLASSIFIED','CONFIRMED','fixture')", t, g);
        }
    }
    private static Long classified(DashboardExploreService.Trends v) { return v.measures().stream().filter(m -> m.key().equals("SURVEILLANCE_SIGNALS_CLASSIFIED")).findFirst().orElseThrow().trend().getLast().value(); }

    @Test void monthlyTrendsCoverOnlyTheCallersPlaceAndAreRefusedElsewhere() { // T09
        World w = world();
        UUID rule = UUID.randomUUID();
        adminSql("insert into case_policy(tenant_id,policy_id,code_system,code_version,disease_code,notify_within_hours,legal_basis,proposed_by) values (?,?,'ICD-10-WHO','2019','B50',48,'basis:syn','fixture')", w.tenant(), rule);
        adminSql("insert into case_policy_event(tenant_id,policy_id,state,actor,approval_ref) values (?,?,'APPROVED','fixture','fixture:approval')", w.tenant(), rule);
        confirmed(w.tenant(), w.f1(), 7); confirmed(w.tenant(), w.f2(), 9); confirmed(w.tenant(), w.f3(), 21); confirmed(w.tenant(), w.f4(), 2);
        String fa = subject("tf"), dd = subject("td"), rr = subject("tr"), none = subject("tn"), wide = subject("tw");
        grant(w.tenant(), fa, "surveillance_officer", "disease_surveillance", "facility:" + w.f1());
        grant(w.tenant(), dd, "district_data_officer", "area_dashboard", "area:" + w.d1());
        grant(w.tenant(), rr, "regional_data_officer", "area_dashboard", "area:" + w.r2());
        grant(w.tenant(), wide, "surveillance_officer", "disease_surveillance", "tenant");
        var own = explore.trends(principal(w.tenant(), fa), "FACILITY", null);
        assertEquals(12, own.measures().getFirst().trend().size());
        assertEquals(7L, classified(own), "a facility sees its own exact count");
        assertTrue(own.measures().stream().noneMatch(m -> m.source().equals("IMMUNISATION")), "a source without a facility grant is left out");
        assertEquals(15L, classified(explore.trends(principal(w.tenant(), dd), "DISTRICT", w.d1())), "7 + 9 rounded to the nearest 5");
        assertNull(classified(explore.trends(principal(w.tenant(), rr), "REGION", w.r2())), "two cases are withheld");
        assertThrows(FoundationExceptions.Denied.class, () -> explore.trends(principal(w.tenant(), dd), "DISTRICT", w.d3()));
        assertThrows(FoundationExceptions.Denied.class, () -> explore.trends(principal(w.tenant(), dd), "REGION", w.r1()));
        assertThrows(FoundationExceptions.Denied.class, () -> explore.trends(principal(w.tenant(), none), "FACILITY", null));
        assertThrows(FoundationExceptions.Denied.class, () -> explore.trends(principal(w.tenant(), wide), "FACILITY", null), "an organisation-wide grant is not a facility");
        assertThrows(IllegalArgumentException.class, () -> explore.trends(principal(w.tenant(), dd), "NATION", null));
    }
}

package com.opeshealth.medisentria.foundation.entitlement;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.foundation.entitlement.EntitlementService.*;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** CORE-13-T01..T03 against PostgreSQL. Organisation, plan, sponsor and contract references are synthetic; no payment or financial transaction occurs. */
class EntitlementIntegrationTest extends FoundationTestBase {
    @Autowired EntitlementService svc;

    private record Ctx(UUID tenant, String sub, String sub2, String ta, String both) { Principal as(String who) { return principal(tenant, who); } }
    private Ctx ctx() {
        UUID t = UUID.randomUUID();
        Ctx c = new Ctx(t, subject("sa"), subject("sa"), subject("ta"), subject("both"));
        grant(t, c.sub(), "subscription_admin", "subscription_licensing"); grant(t, c.sub2(), "subscription_admin", "subscription_licensing");
        grant(t, c.ta(), "tenant_admin", "subscription_licensing");
        grant(t, c.both(), "subscription_admin", "subscription_licensing"); grant(t, c.both(), "tenant_admin", "subscription_licensing");
        return c;
    }
    private static LocalDate d(int days) { return LocalDate.now().plusDays(days); }
    private EntitlementView sponsored(Ctx c, String by, String org, int seats) {
        return svc.select(c.as(by), UUID.randomUUID(), org, "plan:district-basic", "SPONSORED", "sponsor:moh-syn", null, seats, List.of("analytics_workspace"), d(-1), d(365));
    }

    @Test void selectApproveActivateRenewChangeExpireWithReport() { // CORE-13-T01
        Ctx c = ctx();
        UUID id = UUID.randomUUID();
        var sel = svc.select(c.as(c.sub()), id, "org:syn-district-1", "plan:district-basic", "SPONSORED", "sponsor:moh-syn", null, 40, List.of("api_access", "analytics_workspace"), d(-1), d(20));
        assertEquals("SELECTED", sel.status()); assertEquals(List.of("analytics_workspace", "api_access"), sel.features());
        assertFalse(svc.access(c.as(c.ta()), "org:syn-district-1", "analytics_workspace").allowed(), "not active before approval and activation");
        var apr = svc.approve(c.as(c.ta()), id, "decision:syn-1");
        assertEquals("APPROVED", apr.status()); assertEquals(c.ta(), apr.approvedBy());
        var act = svc.activate(c.as(c.sub2()), id);
        assertEquals("ACTIVE", act.status());
        var acc = svc.access(c.as(c.sub()), "org:syn-district-1", "analytics_workspace");
        assertTrue(acc.allowed()); assertEquals("ALLOWED", acc.reasonCode()); assertNull(acc.fallback());
        assertEquals("FEATURE_NOT_INCLUDED", svc.access(c.as(c.sub()), "org:syn-district-1", "bulk_export").reasonCode());
        var ren = svc.renew(c.as(c.sub()), id, d(400), "contract:syn-renewal");
        assertEquals(d(400), ren.validTo()); assertEquals("contract:syn-renewal", ren.contractRef());
        var chg = svc.change(c.as(c.ta()), id, 60, List.of("analytics_workspace", "bulk_export"), "decision:syn-2");
        assertEquals(60, chg.seats()); assertTrue(svc.access(c.as(c.sub()), "org:syn-district-1", "bulk_export").allowed());
        svc.select(c.as(c.sub()), UUID.randomUUID(), "org:syn-ngo-1", "plan:ngo", "CONTRACTED", null, "contract:syn-ngo", 5, List.of("api_access"), d(-1), d(10));
        assertEquals(1, svc.list(c.as(c.ta()), "SELECTED", "ngo").size());
        var rep = svc.report(c.as(c.ta()), null, null);
        assertEquals(2, rep.entitlements()); assertEquals(1, rep.active()); assertEquals(1, rep.activeTenants()); assertEquals(60, rep.sponsoredSeats()); assertEquals(0, rep.contractedSeats());
        assertEquals(1, rep.selected()); assertNotNull(rep.sourceWatermark()); assertEquals("active-tenants-sponsored-seats/v1", rep.definitionVersion());
        assertEquals(0, svc.report(c.as(c.ta()), d(500), d(600)).entitlements(), "period outside every validity");
        var exp = svc.expire(c.as(c.sub()), id, "CONTRACT_ENDED");
        assertEquals("EXPIRED", exp.status()); assertEquals(6, exp.timeline().size());
        var after = svc.access(c.as(c.sub()), "org:syn-district-1", "statutory_reporting");
        assertTrue(after.allowed(), "statutory reporting continues after expiry"); assertEquals("PROTECTED_CHANNEL", after.reasonCode()); assertEquals("STATUTORY_ONLY", after.fallback());
        assertEquals("NOT_ACTIVE", svc.access(c.as(c.sub()), "org:syn-district-1", "analytics_workspace").reasonCode());
        assertEquals(5, adminCount("select count(*) from sub_event where tenant_id=?", c.tenant()));
    }

    @Test void commercialIsNotClinicalAndUnpaidFeesNeverBlockStatutoryChannels() { // CORE-13-T02
        Ctx c = ctx();
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.select(c.as(c.sub()), UUID.randomUUID(), "org:a", "plan:p", "SPONSORED", "sponsor:s", null, 5, List.of("clinical_benefit"), d(0), d(10)));
        assertEquals(1, denials(c.tenant(), "CLINICAL_BENEFIT_NOT_ENTITLEMENT"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.select(c.as(c.sub()), UUID.randomUUID(), "org:a", "plan:p", "SPONSORED", "sponsor:s", null, 5, List.of("api_access", "urgent_alerts"), d(0), d(10)));
        assertEquals(1, denials(c.tenant(), "PROTECTED_CHANNEL_NOT_LICENSABLE"));
        assertThrows(IllegalArgumentException.class, () -> svc.select(c.as(c.sub()), UUID.randomUUID(), "org:a", "plan:p", "SPONSORED", null, null, 5, List.of("api_access"), d(0), d(10)), "sponsored needs a sponsor");
        assertThrows(IllegalArgumentException.class, () -> svc.select(c.as(c.sub()), UUID.randomUUID(), "org:a", "plan:p", "CONTRACTED", "sponsor:s", null, 5, List.of("api_access"), d(0), d(10)), "contracted needs a contract");
        assertThrows(IllegalArgumentException.class, () -> svc.select(c.as(c.sub()), UUID.randomUUID(), "org:a", "plan:p", "SPONSORED", "sponsor:s", null, 5, List.of("unknown_feature"), d(0), d(10)));
        assertEquals(0, adminCount("select count(*) from sub_entitlement where tenant_id=?", c.tenant()), "no refused selection is stored");
        UUID id = sponsored(c, c.both(), "org:b", 10).entitlementId();
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.activate(c.as(c.sub()), id));
        assertEquals(1, denials(c.tenant(), "NOT_APPROVED"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.approve(c.as(c.both()), id, "decision:self"));
        assertEquals(1, denials(c.tenant(), "APPROVER_IS_SELECTOR"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.approve(principal(c.tenant(), c.ta(), false), id, "decision:x"), "step-up");
        assertEquals(1, denials(c.tenant(), "STEP_UP_REQUIRED"));
        assertEquals("SELECTED", svc.detail(c.as(c.ta()), id).status(), "every refusal leaves the prior state");
        svc.approve(c.as(c.ta()), id, "decision:ok"); svc.activate(c.as(c.sub()), id);
        // A second active entitlement for the same organisation and overlapping period is refused.
        UUID dup = sponsored(c, c.sub(), "org:b", 3).entitlementId();
        svc.approve(c.as(c.ta()), dup, "decision:dup");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.activate(c.as(c.sub()), dup));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.change(c.as(c.ta()), id, 10, List.of("emergency_escalation"), "decision:c"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.change(c.as(c.both()), id, 12, List.of("api_access"), "decision:c"));
        assertEquals(List.of("analytics_workspace"), svc.detail(c.as(c.ta()), id).features());
        // Unpaid SaaS fees stop commercial features but never urgent or statutory channels.
        var lapsed = svc.recordPaymentLapse(c.as(c.sub()), id, "INVOICE_UNPAID");
        assertTrue(lapsed.paymentLapsed()); assertEquals("ACTIVE", lapsed.status());
        var com = svc.access(c.as(c.ta()), "org:b", "analytics_workspace");
        assertFalse(com.allowed()); assertEquals("PAYMENT_LAPSED", com.reasonCode()); assertEquals("STATUTORY_ONLY", com.fallback());
        for (String ch : EntitlementRules.PROTECTED) assertTrue(svc.access(c.as(c.ta()), "org:b", ch).allowed(), ch);
        assertTrue(svc.access(c.as(c.ta()), "org:nobody", "disease_notification").allowed(), "no entitlement at all still keeps statutory channels");
        assertEquals("NO_ENTITLEMENT", svc.access(c.as(c.ta()), "org:nobody", "api_access").reasonCode());
        assertEquals(1, svc.report(c.as(c.ta()), null, null).paymentLapsed());
        assertTrue(svc.access(c.as(c.ta()), "org:b", "analytics_workspace").reasonCode().equals("PAYMENT_LAPSED"));
        svc.restorePayment(c.as(c.sub()), id);
        assertTrue(svc.access(c.as(c.ta()), "org:b", "analytics_workspace").allowed());
        svc.expire(c.as(c.sub()), id, "ENDED");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.renew(c.as(c.sub()), id, d(900), null), "expiry is final");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.activate(c.as(c.sub()), id));
    }

    @Test void replaysConflictsRolesAndTenantIsolation() { // CORE-13-T03
        Ctx a = ctx(), b = ctx();
        UUID id = UUID.randomUUID();
        var sel = svc.select(a.as(a.sub()), id, "org:o1", "plan:p1", "CONTRACTED", null, "contract:c1", 8, List.of("api_access"), d(0), d(100));
        assertEquals(sel, svc.select(a.as(a.sub()), id, "org:o1", "plan:p1", "CONTRACTED", null, "contract:c1", 8, List.of("api_access"), d(0), d(100)), "replay returns the stored record");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.select(a.as(a.sub()), id, "org:o1", "plan:p1", "CONTRACTED", null, "contract:c1", 9, List.of("api_access"), d(0), d(100)));
        var apr = svc.approve(a.as(a.ta()), id, "decision:d1");
        assertEquals(apr, svc.approve(a.as(a.ta()), id, "decision:d1"));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.approve(a.as(a.ta()), id, "decision:other"));
        var act = svc.activate(a.as(a.sub()), id);
        assertEquals(act, svc.activate(a.as(a.sub()), id));
        var ren = svc.renew(a.as(a.sub()), id, d(200), null);
        assertEquals(ren, svc.renew(a.as(a.sub()), id, d(200), null));
        assertThrows(IllegalArgumentException.class, () -> svc.renew(a.as(a.sub()), id, d(150), null), "a renewal never shortens");
        var chg = svc.change(a.as(a.ta()), id, 9, List.of("api_access"), "decision:d2");
        assertEquals(chg, svc.change(a.as(a.ta()), id, 9, List.of("api_access"), "decision:d2"));
        var lap = svc.recordPaymentLapse(a.as(a.sub()), id, "UNPAID");
        assertEquals(lap, svc.recordPaymentLapse(a.as(a.sub()), id, "UNPAID"));
        assertEquals(5, adminCount("select count(*) from sub_event where tenant_id=?", a.tenant()), "replays add no events");
        // Roles.
        assertThrows(FoundationExceptions.Denied.class, () -> svc.select(a.as(a.ta()), UUID.randomUUID(), "org:o2", "plan:p1", "CONTRACTED", null, "contract:c1", 1, List.of("api_access"), d(0), d(10)));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.approve(a.as(a.sub()), id, "decision:x"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.change(a.as(a.sub2()), id, 3, List.of("api_access"), "decision:x"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.list(a.as(subject("none")), null, null));
        assertTrue(denials(a.tenant(), "NO_ACTIVE_GRANT") >= 1);
        assertThrows(IllegalArgumentException.class, () -> svc.list(a.as(a.sub()), "UNKNOWN", null));
        // Tenant isolation.
        assertThrows(FoundationExceptions.Missing.class, () -> svc.detail(b.as(b.ta()), id));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.approve(b.as(b.ta()), id, "decision:x"));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.expire(b.as(b.sub()), id, "X"));
        assertTrue(svc.list(b.as(b.sub()), null, null).isEmpty());
        assertEquals("NO_ENTITLEMENT", svc.access(b.as(b.sub()), "org:o1", "api_access").reasonCode(), "another tenant's entitlement is not visible");
        var empty = svc.report(b.as(b.ta()), null, null);
        assertEquals(0, empty.entitlements()); assertNull(empty.sourceWatermark(), "nothing recorded: no watermark rather than a zero time");
    }

    @Test void featureEnforcementAndCsvExport() { // CORE-13-T01/T02 (consumer API and export)
        Ctx c = ctx();
        UUID id = UUID.randomUUID();
        svc.select(c.as(c.sub()), id, "org:syn-exp-1", "plan:district-basic", "SPONSORED", "sponsor:moh-syn", null, 10, List.of("bulk_export"), d(-1), d(30));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.requireFeature(c.as(c.ta()), "org:syn-exp-1", "bulk_export"), "not active yet");
        assertTrue(svc.requireFeature(c.as(c.ta()), "org:syn-exp-1", "urgent_alerts").allowed(), "protected channels always pass");
        svc.approve(c.as(c.ta()), id, "decision:syn-exp"); svc.activate(c.as(c.sub()), id);
        assertTrue(svc.requireFeature(c.as(c.ta()), "org:syn-exp-1", "bulk_export").allowed());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.requireFeature(c.as(c.ta()), "org:syn-exp-1", "api_access"), "feature not in plan");
        svc.recordPaymentLapse(c.as(c.sub()), id, "UNPAID_SYN");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.requireFeature(c.as(c.ta()), "org:syn-exp-1", "bulk_export"), "lapsed payment blocks commercial features");
        assertTrue(svc.requireFeature(c.as(c.ta()), "org:syn-exp-1", "statutory_reporting").allowed(), "but never statutory channels");
        String csv = svc.exportCsv(c.as(c.ta()), null, null);
        String[] lines = csv.split("\n");
        assertEquals(2, lines.length);
        assertTrue(lines[0].startsWith("entitlement_id,org_ref,plan_ref"));
        assertTrue(lines[1].contains("org:syn-exp-1") && lines[1].contains("ACTIVE") && lines[1].endsWith(",true"));
        assertEquals("'=cmd", EntitlementService.csv("=cmd"));
        assertEquals("\"a,b\"", EntitlementService.csv("a,b"));
        Ctx other = ctx();
        assertEquals(1, svc.exportCsv(other.as(other.ta()), null, null).split("\n").length, "tenant isolation: header only");
    }

    @Test void exportCoversWholeRegisterBeyondListCap() { // CORE-13-T01 (review finding)
        Ctx c = ctx();
        adminSql("insert into sub_entitlement(tenant_id,entitlement_id,org_ref,plan_ref,plan_kind,sponsor_ref,seats,features,valid_from,valid_to,selected_by,created_at) values (?,gen_random_uuid(),'org:syn-old-match','plan:district-basic','SPONSORED','sponsor:moh-syn',1,'api_access',current_date-1,current_date+30,'fixture',now()-interval '400 days')", c.tenant());
        adminSql("insert into sub_entitlement(tenant_id,entitlement_id,org_ref,plan_ref,plan_kind,sponsor_ref,seats,features,valid_from,valid_to,selected_by) select ?,gen_random_uuid(),'org:syn-bulk-'||g,'plan:district-basic','SPONSORED','sponsor:moh-syn',1,'api_access',current_date-1,current_date+30,'fixture' from generate_series(1,520) g", c.tenant());
        var firstPage = svc.listPage(c.as(c.ta()), null, null, null, null);
        assertEquals(200, firstPage.items().size()); assertNotNull(firstPage.nextCursor(), "the first page says there is more");
        assertEquals(521, svc.list(c.as(c.ta()), null, null).size(), "the array method walks every page");
        assertEquals(522, svc.exportCsv(c.as(c.ta()), null, null).split("\\n").length, "export has every row plus header");
        String m = svc.exportCsv(c.as(c.ta()), null, "old-match");
        assertEquals(2, m.split("\\n").length); assertTrue(m.contains("org:syn-old-match"));
        assertEquals(1, svc.list(c.as(c.ta()), null, "old-match").size(), "list filter reaches rows beyond the old 500-row pre-cap");
    }
}

package com.opeshealth.medisentria.foundation;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.access.AccessService;
import com.opeshealth.medisentria.foundation.settings.DeploymentLimits;
import com.opeshealth.medisentria.foundation.settings.Setting;
import com.opeshealth.medisentria.foundation.settings.SettingsService;
import com.opeshealth.medisentria.foundation.support.SupportCaseService;
import com.opeshealth.medisentria.logistics.CommodityService;
import com.opeshealth.medisentria.programmes.MaternalService;
import com.opeshealth.medisentria.reporting.DashboardService;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** In-app policy settings: two-person approval, ranges, history, fallback, and that an approved value changes behaviour. Synthetic data only. */
class PolicySettingsIntegrationTest extends FoundationTestBase {
    @Autowired SettingsService settings;
    @Autowired DashboardService dashboards;
    @Autowired CommodityService commodity;
    @Autowired AccessService access;
    @Autowired SupportCaseService support;

    record Ctx(UUID tenant, String proposer, String approver) {}

    private Ctx ctx() {
        Ctx c = new Ctx(UUID.randomUUID(), subject("prop"), subject("appr"));
        grant(c.tenant(), c.proposer(), "security_admin", "foundation_administration");
        grant(c.tenant(), c.approver(), "security_admin", "foundation_administration");
        return c;
    }
    private int value(Ctx c, Setting s) {
        return settings.catalogue(principal(c.tenant(), c.proposer())).settings().stream().filter(v -> v.key().equals(s.key)).findFirst().orElseThrow().value();
    }
    private UUID propose(Ctx c, Setting s, long value) {
        UUID id = UUID.randomUUID();
        settings.propose(principal(c.tenant(), c.proposer()), id, s.key, value, "Synthetic reason");
        return id;
    }
    private void set(Ctx c, Setting s, long value) {
        settings.decide(principal(c.tenant(), c.approver()), propose(c, s, value), "APPROVE", "Synthetic approval");
    }

    @Test void nothingChangesUntilASecondPersonApprovesAndHistoryRecordsIt() {
        Ctx c = ctx();
        for (Setting s : Setting.values()) assertEquals(s.defaultValue, value(c, s), s.key);
        UUID id = propose(c, Setting.FEED_STALE_DAYS, 3);
        assertEquals(7, value(c, Setting.FEED_STALE_DAYS), "a proposal is not in force");
        assertThrows(FoundationExceptions.Rejected.class, () -> settings.decide(principal(c.tenant(), c.proposer()), id, "APPROVE", "self"));
        assertThrows(FoundationExceptions.Rejected.class, () -> settings.decide(principal(c.tenant(), c.proposer()), id, "REJECT", "self"));
        assertEquals(2, denials(c.tenant(), "SELF_APPROVAL"));
        assertThrows(FoundationExceptions.Denied.class, () -> settings.decide(principal(c.tenant(), c.approver(), false), id, "APPROVE", "no mfa"));
        assertEquals(1, denials(c.tenant(), "STEP_UP_REQUIRED"));
        assertEquals(7, value(c, Setting.FEED_STALE_DAYS));
        settings.decide(principal(c.tenant(), c.approver()), id, "APPROVE", "Synthetic approval");
        assertEquals(3, value(c, Setting.FEED_STALE_DAYS));
        var h = settings.history(principal(c.tenant(), c.proposer()), Setting.FEED_STALE_DAYS.key).getFirst();
        assertEquals("APPROVED", h.state()); assertEquals(7, h.previousValue()); assertEquals("3", h.value()); assertEquals("Synthetic reason", h.reason());
        assertEquals(c.proposer(), h.proposedBy()); assertEquals(c.approver(), h.decidedBy()); assertNotNull(h.decidedAt());
        assertEquals(1, adminCount("select count(*) from audit_event where tenant_id=? and action='SETTING_APPROVE' and decision='ALLOW'", c.tenant()));
        assertThrows(IllegalStateException.class, () -> adminSql("update policy_setting_proposal set value='30' where tenant_id=?", c.tenant()), "history cannot be rewritten");
        // Another organisation is untouched.
        assertEquals(7, value(ctx(), Setting.FEED_STALE_DAYS));
    }

    @Test void rejectedOutOfRangeLoweredOutOfDateAndUnauthorisedAreRefused() {
        Ctx c = ctx();
        UUID rejected = propose(c, Setting.EXPIRY_RISK_DAYS, 120);
        settings.decide(principal(c.tenant(), c.approver()), rejected, "REJECT", "no");
        assertEquals(90, value(c, Setting.EXPIRY_RISK_DAYS));
        assertThrows(FoundationExceptions.Conflict.class, () -> settings.decide(principal(c.tenant(), c.approver()), rejected, "APPROVE", "again"));
        for (long bad : new long[] { 4, 21, -1, 1L << 40 })
            assertThrows(FoundationExceptions.Rejected.class, () -> propose(c, Setting.SMALL_COUNT_THRESHOLD, bad), "value " + bad);
        set(c, Setting.SMALL_COUNT_THRESHOLD, 8);
        assertThrows(FoundationExceptions.Rejected.class, () -> propose(c, Setting.SMALL_COUNT_THRESHOLD, 6), "raise only");
        assertEquals(1, denials(c.tenant(), "SETTING_MAY_ONLY_BE_RAISED"));
        UUID first = propose(c, Setting.MAX_GRANT_DAYS, 200), second = propose(c, Setting.MAX_GRANT_DAYS, 100);
        settings.decide(principal(c.tenant(), c.approver()), first, "APPROVE", "ok");
        assertThrows(FoundationExceptions.Rejected.class, () -> settings.decide(principal(c.tenant(), c.approver()), second, "APPROVE", "stale"));
        assertThrows(IllegalArgumentException.class, () -> settings.propose(principal(c.tenant(), c.proposer()), UUID.randomUUID(), "access.self-approval", 1L, "x"));
        String outsider = subject("out");
        assertThrows(FoundationExceptions.Denied.class, () -> settings.catalogue(principal(c.tenant(), outsider)));
        assertThrows(FoundationExceptions.Denied.class, () -> settings.propose(principal(c.tenant(), outsider), UUID.randomUUID(), Setting.FEED_STALE_DAYS.key, 3L, "x"));
        String admin = subject("tadm"); grant(c.tenant(), admin, "tenant_admin", "foundation_administration");
        UUID open = propose(c, Setting.FEED_STALE_DAYS, 3);
        assertThrows(FoundationExceptions.Denied.class, () -> settings.decide(principal(c.tenant(), admin), open, "APPROVE", "x"), "tenant_admin proposes but cannot approve");
    }

    @Test void anUnreadableOrOutOfRangeStoredValueFallsBackToTheSafeDefault() {
        Ctx c = ctx();
        for (String bad : new String[] { "not-a-number", "999999", "1" }) {
            UUID id = UUID.randomUUID();
            adminSql("insert into policy_setting_proposal(tenant_id,proposal_id,setting_key,value,previous_value,reason,proposed_by) values (?,?,?,?,5,'fixture','fixture')", c.tenant(), id, Setting.SMALL_COUNT_THRESHOLD.key, bad);
            adminSql("insert into policy_setting_event(tenant_id,proposal_id,state,reason,actor) values (?,?,'APPROVED','fixture','fixture2')", c.tenant(), id);
            assertEquals(5, value(c, Setting.SMALL_COUNT_THRESHOLD), bad);
        }
    }

    @Test void theApprovedThresholdReachesDashboardsAndTheirSnapshots() {
        Ctx c = ctx();
        String viewer = subject("view"); grant(c.tenant(), viewer, "national_programme_officer", "national_dashboard");
        assertEquals(5, dashboards.dashboard(principal(c.tenant(), viewer)).smallCellThreshold());
        set(c, Setting.SMALL_COUNT_THRESHOLD, 10);
        assertEquals(10, dashboards.dashboard(principal(c.tenant(), viewer)).smallCellThreshold());
        assertEquals(10, settings.visible(principal(c.tenant(), viewer)).smallCountThreshold());
    }

    @Test void theApprovedSupplyWindowsChangeStockStatusInRowsAndReport() {
        Ctx c = ctx();
        String officer = subject("off"), pharm = subject("ph"), reviewer = subject("rev");
        grant(c.tenant(), officer, "logistics_officer", "commodity_monitoring"); grant(c.tenant(), pharm, "pharmacist", "commodity_monitoring");
        grant(c.tenant(), reviewer, "report_reviewer", "commodity_monitoring");
        UUID conversion = UUID.randomUUID();
        commodity.proposeConversion(principal(c.tenant(), officer), conversion, "ORS-1", "SACHET", "SACHET", BigDecimal.ONE);
        commodity.decideConversion(principal(c.tenant(), pharm), conversion, "APPROVE", "approval:1");
        // Observed 10 days ago with 40 days of stock: fresh and adequate under the defaults.
        UUID id = commodity.receive(principal(c.tenant(), officer), UUID.randomUUID(), "ORS-1", "LOT-1", "store-1", new BigDecimal("40"), "SACHET",
            Instant.now().minus(10, ChronoUnit.DAYS), 1, null, BigDecimal.ONE).snapshotId();
        var before = commodity.detail(principal(c.tenant(), officer), id).snapshot();
        assertEquals("OK", before.status()); assertEquals("ADEQUATE", before.health());
        set(c, Setting.MIN_DAYS_OF_STOCK, 60);
        set(c, Setting.STOCK_STALE_DAYS, 7);
        var after = commodity.detail(principal(c.tenant(), officer), id).snapshot();
        assertEquals("STALE", after.status()); assertEquals("UNDERSTOCK", after.health());
        var page = commodity.positions(principal(c.tenant(), officer), "STALE", null, null, null, null);
        assertEquals(1, page.items().size(), "the SQL filter uses the same window as the row");
        assertEquals("UNDERSTOCK", page.items().getFirst().health());
    }

    @Test void theApprovedGrantLimitAppliesAtRequestAndAgainAtApproval() {
        Ctx c = ctx();
        var p = principal(c.tenant(), c.proposer());
        UUID early = UUID.randomUUID();
        access.request(p, new AccessService.RequestCommand(early, subject("u"), "registry_steward", "tenant", "registry_management", Instant.now(), Instant.now().plus(60, ChronoUnit.DAYS)));
        set(c, Setting.MAX_GRANT_DAYS, 30);
        assertThrows(FoundationExceptions.Rejected.class, () -> access.request(p, new AccessService.RequestCommand(UUID.randomUUID(), subject("u"), "registry_steward", "tenant", "registry_management",
            Instant.now(), Instant.now().plus(31, ChronoUnit.DAYS))));
        assertThrows(FoundationExceptions.Rejected.class, () -> access.decide(principal(c.tenant(), c.approver()), early, "APPROVE", "approval:x"));
        assertEquals(2, denials(c.tenant(), "GRANT_TOO_LONG"));
    }

    @Test void aNewSupportTargetAppliesOnlyToCasesOpenedAfterIt() throws Exception {
        Ctx c = ctx();
        String admin = subject("adm"); grant(c.tenant(), admin, "tenant_admin", "support_operations");
        // An unanswered case two hours old, opened under the four-hour default.
        support.open(principal(c.tenant(), admin), UUID.randomUUID(), "ticket:old", "GENERAL", "HIGH", "Synthetic question", null, null);
        try (Connection con = admin(); Statement st = con.createStatement()) {
            con.setAutoCommit(false);
            st.execute("set local session_replication_role=replica");
            st.execute("update sc_case set created_at=created_at-interval '2 hours' where tenant_id='" + c.tenant() + "'");
            con.commit();
        }
        set(c, Setting.SUPPORT_HOURS_HIGH, 1);
        assertEquals(0, support.report(principal(c.tenant(), admin), null, null).breached(), "the older case keeps the target it was opened under");
    }

    @Test void deploymentLimitsCanOnlyTighten() {
        assertThrows(IllegalStateException.class, () -> new DeploymentLimits("901", "480"));
        assertThrows(IllegalStateException.class, () -> new DeploymentLimits("900", "481"));
        assertThrows(IllegalStateException.class, () -> new DeploymentLimits("soon", "480"));
        try {
            new DeploymentLimits("120", "480");
            Instant now = Instant.now();
            var p = principal(UUID.randomUUID(), "x");
            assertFalse(p.hasStepUp(now.plusSeconds(300)), "a five-minute-old sign-in is too old for a two-minute window");
        } finally { new DeploymentLimits("900", "480"); }
        assertTrue(principal(UUID.randomUUID(), "x").hasStepUp(Instant.now().plusSeconds(300)));
    }
}

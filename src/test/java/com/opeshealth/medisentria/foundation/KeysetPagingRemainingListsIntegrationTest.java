package com.opeshealth.medisentria.foundation;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.identity.IdentityService;
import com.opeshealth.medisentria.logistics.ColdChainService;
import com.opeshealth.medisentria.logistics.CommodityService;
import com.opeshealth.medisentria.operations.MonitoringService;
import com.opeshealth.medisentria.reporting.PopulationService;
import com.opeshealth.medisentria.surveillance.ContactTracingService;
import com.opeshealth.medisentria.workforce.HealthWorkerService;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * The lists that were still cut off at a fixed limit now page by keyset (cursor, text-reference, sequence and register variants): every row exactly once across
 * pages, nothing from another tenant, the array method still returns every row, and reports are complete over more rows than one page. Synthetic data only.
 */
class KeysetPagingRemainingListsIntegrationTest extends FoundationTestBase {
    @Autowired ColdChainService coldChain;
    @Autowired MonitoringService monitoring;
    @Autowired IdentityService identity;
    @Autowired HealthWorkerService workers;
    @Autowired PopulationService population;
    @Autowired ContactTracingService contacts;
    @Autowired CommodityService commodities;

    private <T, K> List<T> walk(Function<String, Keyset.Page<T>> fetch, Function<T, K> key, int expectedPages) {
        List<T> all = new ArrayList<>(); Set<K> seen = new HashSet<>(); String cursor = null; int pages = 0;
        do {
            var pg = fetch.apply(cursor); pages++;
            for (T t : pg.items()) assertTrue(seen.add(key.apply(t)), "row repeated across pages");
            all.addAll(pg.items()); cursor = pg.nextCursor();
        } while (cursor != null && pages < 60);
        assertEquals(expectedPages, pages);
        return all;
    }

    // ---- text-reference tie-break cursor (cold-chain sensors) ----------------------------------------------------------------------------------------------------------------------------

    @Test void coldChainSensorsPageNewestFirstWithoutLossAndInOneTenant() {
        UUID t = UUID.randomUUID(), other = UUID.randomUUID();
        String off = subject("cc"), ooff = subject("cc");
        grant(t, off, "cold_chain_officer", "cold_chain_monitoring"); grant(other, ooff, "cold_chain_officer", "cold_chain_monitoring");
        Set<String> mine = new HashSet<>();
        for (int i = 0; i < 12; i++) { String ref = "SENSOR-" + String.format("%03d", i); mine.add(ref); adminSql("insert into cc_sensor(tenant_id,sensor_ref,location_ref,registered_by) values (?,?,?,'fixture')", t, ref, "facility:syn"); }
        for (int i = 0; i < 4; i++) adminSql("insert into cc_sensor(tenant_id,sensor_ref,location_ref,registered_by) values (?,?,?,'fixture')", other, "OTHER-" + i, "facility:syn");
        var all = walk(c -> coldChain.sensorsPage(principal(t, off), c, 5), ColdChainService.SensorView::sensorRef, 3);
        assertEquals(mine, new HashSet<>(all.stream().map(ColdChainService.SensorView::sensorRef).toList()), "none lost, none from another tenant");
        assertEquals(12, coldChain.sensors(principal(t, off)).size(), "the array method returns every sensor");
        assertEquals("SENSOR-011", all.getFirst().sensorRef(), "newest first: the sensor registered last is on the first page");
        assertThrows(IllegalArgumentException.class, () -> coldChain.sensorsPage(principal(t, off), "bad cursor!", 5));
    }

    // ---- sequence cursor + report completeness over more than one page (identity events) -------------------------------------------------------------------------------

    @Test void identityEventsPageBySequenceAndTheReportCountsEveryEvent() {
        UUID t = UUID.randomUUID(), other = UUID.randomUUID();
        String sec = subject("sec");
        grant(t, sec, "security_admin", "foundation_administration");
        adminSql("insert into identity_event(tenant_id,event_type,subject,actor) select ?, 'SESSION_REVOKED', 'person-' || g, 'fixture' from generate_series(1,250) g", t);
        adminSql("insert into identity_event(tenant_id,event_type,subject,actor) select ?, 'SESSION_REVOKED', 'other-' || g, 'fixture' from generate_series(1,7) g", other);
        var p = principal(t, sec);
        var all = walk(c -> identity.eventsPage(p, null, null, c, 100), IdentityService.EventView::seq, 3);
        assertEquals(250, all.size());
        assertTrue(all.stream().allMatch(e -> e.subject().startsWith("person-")), "tenant isolation");
        for (int i = 1; i < all.size(); i++) assertTrue(all.get(i).seq() < all.get(i - 1).seq(), "newest first");
        assertEquals(250, identity.report(p).revocationsAndSuspensions().size(), "the report is not cut off at the page size");
        var first = identity.reportPage(p, null, null, null, 100);
        assertEquals(100, first.item().revocationsAndSuspensions().size());
        assertNotNull(first.nextCursor());
        assertEquals(all.getFirst().seq(), identity.eventBySeq(p, all.getFirst().seq()).seq());
        assertThrows(FoundationExceptions.Missing.class, () -> identity.eventBySeq(p, -1));
    }

    // ---- reports over more rows than one page ---------------------------------------------------------------------------------------------------------------------------------------

    @Test void monitoringReportAndListCoverEveryIncidentBeyondOnePage() {
        UUID t = UUID.randomUUID(), other = UUID.randomUUID();
        String sre = subject("sre");
        grant(t, sre, "sre", "system_monitoring");
        for (UUID tenant : new UUID[] { t, other })
            adminSql("insert into mon_incident(tenant_id,incident_id,service_ref,tenant_scope,severity,metric_ref,slo_target,observed_value,detected_by,created_at)"
                + " select ?, gen_random_uuid(), 'service:syn', 'tenant', 'SEV3', 'metric:availability', 0.999, 0.5, 'fixture', now() - (g || ' minutes')::interval from generate_series(1," + (tenant == t ? 450 : 9) + ") g", tenant);
        var p = principal(t, sre);
        var all = walk(c -> monitoring.incidentsPage(p, null, null, null, null, c, 200), MonitoringService.IncidentView::incidentId, 3);
        assertEquals(450, all.size());
        assertEquals(450, monitoring.incidents(p, null, null, null, null).size());
        assertEquals(450, monitoring.report(p, null, null).incidents(), "the report counts every incident, not one page");
    }

    @Test void populationReportListsEveryPendingVersionBeyondOnePage() {
        UUID t = UUID.randomUUID();
        String st = subject("st");
        grant(t, st, "population_steward", "population_denominators");
        adminSql("insert into pop_version(tenant_id,version_id,reference_year,kind,source,method,confidence_level,content_hash,line_count,created_by,created_at)"
            + " select ?, gen_random_uuid(), 2000 + (g % 20), 'ESTIMATE', 'census:syn', 'method:syn', 95, repeat('a',64), 1, 'fixture', now() - (g || ' minutes')::interval from generate_series(1,230) g", t);
        var p = principal(t, st);
        var r = population.report(p, 5);
        assertEquals(230, r.pendingVersions());
        assertEquals(230, r.pendingVersionIds().size(), "the pending list is complete, not capped at 200");
        var all = walk(c -> population.listPage(p, c, 100), PopulationService.VersionView::versionId, 3);
        assertEquals(230, all.size());
        assertEquals(230, population.list(p).size());
    }

    // ---- filtered pages (derived status / search applied after rows are built) -----------------------------------------------------------------------------------------

    @Test void aStatusFilterFindsTheOneOldRecordBehindManyNewerOnes() {
        UUID t = UUID.randomUUID(), rare = UUID.randomUUID();
        String sre = subject("sre");
        grant(t, sre, "sre", "system_monitoring");
        adminSql("insert into mon_incident(tenant_id,incident_id,service_ref,tenant_scope,severity,metric_ref,slo_target,observed_value,detected_by,created_at)"
            + " select ?, case when g=450 then ?::uuid else gen_random_uuid() end, 'service:syn', 'tenant', 'SEV3', 'metric:availability', 0.999, 0.5, 'fixture', now() - (g || ' minutes')::interval from generate_series(1,450) g", t, rare);
        var p = principal(t, sre);
        monitoring.triage(p, rare, "MULTI_TENANT", 3, sre);
        var found = monitoring.incidentsPage(p, "TRIAGED", null, null, null, null, 25);
        assertEquals(java.util.List.of(rare), found.items().stream().map(MonitoringService.IncidentView::incidentId).toList()); assertNull(found.nextCursor(), "one page holds the whole answer");
        assertEquals(449, monitoring.incidents(p, "DETECTED", null, null, null).size());
    }
    @Test void healthWorkerSearchFindsOldMatchesBehindManyNewerRowsAndNothingRepeats() {
        UUID t = UUID.randomUUID();
        String adm = subject("fa");
        grant(t, adm, "facility_admin", "workforce_registry");
        adminSql("insert into hw_worker(tenant_id,worker_id,practitioner_ref,facility_ref,cadre_code,invited_by,created_at)"
            + " select ?, gen_random_uuid(), 'practitioner:bulk-' || g, 'facility:syn', 'NURSE', 'fixture', now() - (g || ' minutes')::interval from generate_series(1,260) g", t);
        for (int i = 0; i < 3; i++)
            adminSql("insert into hw_worker(tenant_id,worker_id,practitioner_ref,facility_ref,cadre_code,invited_by,created_at) values (?,?,?, 'facility:syn','NURSE','fixture', now() - interval '10 days')", t, UUID.randomUUID(), "practitioner:needle-" + i);
        var p = principal(t, adm);
        var found = walk(c -> workers.workersPage(p, null, "needle", c, 20), HealthWorkerService.WorkerView::workerId, 1);
        assertEquals(3, found.size(), "an older match is never hidden behind newer non-matching rows");
        assertEquals(263, workers.workers(p, null, null).size(), "the array method returns every worker");
        assertEquals(263, workers.report(p).workers());
        assertEquals(3, workers.workers(p, "INVITED", "needle").size());
    }

    // ---- governance register: pending and in-force first, history after ------------------------------------------------------------------------------------------------

    @Test void contactPurposeRegisterShowsPendingAndInForceFirstThenPagesTheHistory() {
        UUID t = UUID.randomUUID(), other = UUID.randomUUID();
        String cmd = subject("cmd");
        grant(t, cmd, "incident_commander", "contact_tracing");
        Set<UUID> expected = new HashSet<>();
        for (int v = 1; v <= 9; v++) { UUID id = UUID.randomUUID(); expected.add(id); purpose(t, id, "purpose:reg", v, true); }
        UUID pending = UUID.randomUUID(); expected.add(pending); purpose(t, pending, "purpose:other", 1, false);
        purpose(other, UUID.randomUUID(), "purpose:foreign", 1, true);
        var p = principal(t, cmd);
        var pg1 = contacts.purposesPage(p, null, 3);
        assertEquals(5, pg1.items().size(), "first page: the pending version and the version in force, then three history rows");
        assertTrue(pg1.items().get(0).state().equals("PROPOSED") && pg1.items().get(1).inForce(), "pending first, then in force");
        Set<UUID> seen = new HashSet<>(); pg1.items().forEach(x -> assertTrue(seen.add(x.purposeId())));
        String cursor = pg1.nextCursor(); int pages = 1;
        while (cursor != null && pages < 10) { var pg = contacts.purposesPage(p, cursor, 3); pages++; pg.items().forEach(x -> assertTrue(seen.add(x.purposeId()), "repeated")); cursor = pg.nextCursor(); }
        assertEquals(expected, seen, "every version once; nothing from another tenant");
        assertEquals(3, pages);
        assertEquals(10, contacts.purposes(p).size());
    }
    private void purpose(UUID t, UUID id, String ref, int version, boolean approved) {
        adminSql("insert into ct_purpose(tenant_id,purpose_id,purpose_ref,version,description,legal_basis,max_retention_days,proposed_by,created_at) values (?,?,?,?,'Synthetic purpose','basis:synthetic',365,'fixture', now() - (? || ' minutes')::interval)", t, id, ref, version, String.valueOf(100 - version));
        if (approved) adminSql("insert into ct_purpose_event(tenant_id,purpose_id,state,approval_ref,actor) values (?,?,'APPROVED','fixture:approval','fixture2')", t, id);
    }

    // ---- sequence-ordered list (commodity conversions) -----------------------------------------------------------------------------------------------------------------------------

    @Test void commodityConversionsPageBySequence() {
        UUID t = UUID.randomUUID(), other = UUID.randomUUID();
        String lo = subject("lo");
        grant(t, lo, "logistics_officer", "commodity_monitoring");
        adminSql("insert into cm_conversion(tenant_id,conversion_id,product_code,from_unit,base_unit,factor,proposed_by) select ?, gen_random_uuid(), 'PROD-' || g, 'BOX', 'TAB', 10, 'fixture' from generate_series(1,23) g", t);
        adminSql("insert into cm_conversion(tenant_id,conversion_id,product_code,from_unit,base_unit,factor,proposed_by) select ?, gen_random_uuid(), 'FOREIGN-' || g, 'BOX', 'TAB', 10, 'fixture' from generate_series(1,5) g", other);
        var p = principal(t, lo);
        var all = walk(c -> commodities.conversionsPage(p, c, 10), CommodityService.ConversionView::conversionId, 3);
        assertEquals(23, all.size());
        assertTrue(all.stream().allMatch(v -> v.productCode().startsWith("PROD-")), "tenant isolation");
        assertEquals(23, commodities.conversions(p).size());
    }
}

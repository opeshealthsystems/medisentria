package com.opeshealth.medisentria.surveillance;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.surveillance.OneHealthService.*;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** MS-26-T01..T03 against PostgreSQL. Geography, laboratory results and outbreak incidents are privileged fixtures standing in for CORE-01, MS-09 and MS-07. Synthetic data only. */
class OneHealthIntegrationTest extends FoundationTestBase {
    @Autowired OneHealthService svc;

    private record Ctx(UUID tenant, String officer, String officer2, String commander, String outsider, UUID lab, UUID incident) { Principal as(String who) { return principal(tenant, who); } }
    private Ctx ctx() {
        UUID t = UUID.randomUUID(), v = UUID.randomUUID(), lab = UUID.randomUUID(), th = UUID.randomUUID(), ev = UUID.randomUUID(), inc = UUID.randomUUID();
        adminSql("insert into geography_version(tenant_id,version_id,country_code,authority_ref,effective_from,source_hash,imported_by) values (?,?,'CM','authority:fixture','2020-01-01',?,'fixture')", t, v, "a".repeat(64));
        adminSql("insert into geography_unit(tenant_id,version_id,code,level,name,parent_code,valid_from) values (?,?,'OH-R1','REGION','Fixture region',null,'2020-01-01'),(?,?,'OH-D1','DISTRICT','Fixture district','OH-R1','2020-01-01'),(?,?,'OH-H1','HEALTH_AREA','Fixture health area','OH-D1','2020-01-01')", t, v, t, v, t, v);
        adminSql("insert into geography_event(tenant_id,version_id,state,actor,approval_ref) values (?,?,'PUBLISHED','fixture','fixture:approval')", t, v);
        adminSql("insert into lab_result(tenant_id,result_id,specimen_ref,test_code,system_uri,method_code,result_value,interpretation,result_kind,source_version,received_by) values (?,?,'specimen:water-1','RVF-PCR','http://loinc.org','PCR','detected','POSITIVE','FINAL',1,'fixture')", t, lab);
        adminSql("insert into od_threshold(tenant_id,threshold_id,condition_code,window_days,min_cases,min_completeness_percent,version_label,proposed_by) values (?,?,'A92.4',14,1,1,?,'fixture')", t, th, "v" + th.toString().substring(0, 6));
        adminSql("insert into od_evaluation(tenant_id,evaluation_id,threshold_id,as_of,window_start,case_count,completeness_percent,outcome,evaluated_by) values (?,?,?,current_date,current_date-13,3,100.0,'THRESHOLD_EXCEEDED','fixture')", t, ev, th);
        adminSql("insert into ob_incident(tenant_id,incident_id,incident_ref,evaluation_id,condition_code,commander,opened_by) values (?,?,?,?,'A92.4','fixture','fixture')", t, inc, "OB-" + inc.toString().substring(0, 8), ev);
        Ctx c = new Ctx(t, subject("oho"), subject("oho"), subject("cmd"), subject("out"), lab, inc);
        grant(t, c.officer(), "one_health_officer", "one_health_surveillance"); grant(t, c.officer2(), "one_health_officer", "one_health_surveillance");
        grant(t, c.commander(), "incident_commander", "one_health_surveillance"); grant(t, c.outsider(), "epi_officer", "immunisation_programme");
        return c;
    }
    private static final Instant SEEN = Instant.now().minus(1, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS);
    private static String ref() { return "OH-" + UUID.randomUUID().toString().substring(0, 8); }
    private SignalView capture(Ctx c, String area, UUID lab) { return svc.capture(c.as(c.officer()), UUID.randomUUID(), ref(), "ANIMAL", "source:vet-post-1", "LIVESTOCK_DIE_OFF", area, SEEN, "MEDIUM", "evidence:photo-1", lab); }

    @Test void captureValidateReferLinkFeedbackAndReport() { // MS-26-T01
        Ctx c = ctx();
        UUID id = UUID.randomUUID();
        var s = svc.capture(c.as(c.officer()), id, "OH-0001", "ENVIRONMENT", "source:water-board", "WATER_CONTAMINATION", "OH-H1", SEEN, "MEDIUM", "evidence:sample-log", c.lab());
        assertEquals("CAPTURED", s.status()); assertEquals("HEALTH_AREA", s.areaLevel()); assertEquals("Fixture health area", s.areaName()); assertEquals("NONE", s.humanCaseAttribution());
        assertEquals(s, svc.capture(c.as(c.officer()), id, "OH-0001", "ENVIRONMENT", "source:water-board", "WATER_CONTAMINATION", "OH-H1", SEEN, "MEDIUM", "evidence:sample-log", c.lab()), "replay");
        var v = svc.validate(c.as(c.officer2()), id, "VALIDATED", "HIGH", "LAB_CONFIRMED");
        assertEquals("VALIDATED", v.status()); assertEquals("HIGH", v.validation().confidence());
        UUID ref = UUID.randomUUID();
        var r = svc.refer(c.as(c.officer()), id, ref, "WATER", "authority:water-1");
        assertEquals("REFERRED", r.status()); assertEquals(1, r.referrals().size());
        var l = svc.linkIncident(c.as(c.commander()), id, c.incident());
        assertEquals("LINKED", l.status()); assertEquals(c.incident(), l.incidents().getFirst().incidentId()); assertEquals("NONE", l.humanCaseAttribution(), "an incident link never attributes a human case");
        var f = svc.feedback(c.as(c.officer()), id, UUID.randomUUID(), ref, "ACTION_TAKEN", "feedback:water-1");
        assertEquals("FEEDBACK_RECEIVED", f.status());
        assertEquals("FEEDBACK_RECEIVED", svc.detail(c.as(c.commander()), id).status());
        assertEquals(1, svc.signals(c.as(c.commander()), null, null, null, null).size());
        assertEquals(1, svc.signals(c.as(c.commander()), "FEEDBACK_RECEIVED", "OH-H1", null, null).size());
        assertEquals(0, svc.signals(c.as(c.commander()), "CAPTURED", null, null, null).size());
        assertTrue(adminCount("select count(*) from audit_event where tenant_id=? and action='ONE_HEALTH_VIEW' and decision='ALLOW'", c.tenant()) >= 1);
        var rep = svc.report(c.as(c.commander()), null, null);
        assertEquals("FRESH", rep.freshness());
        assertEquals("SUPPRESSED", rep.figures().stream().filter(x -> x.key().equals("ONE_HEALTH_SIGNALS")).findFirst().orElseThrow().status(), "one signal is a small cell");
        assertTrue(rep.bySectorAndStatus().getFirst().suppressed());
    }

    @Test void plantSignalIsReferredToAgricultureAndNeverAttributedToAPerson() { // MS-26, owner decision 2026-12-23
        Ctx c = ctx();
        UUID id = UUID.randomUUID();
        var s = svc.capture(c.as(c.officer()), id, ref(), "PLANT", "source:crop-inspector-1", "CROP_DISEASE", "OH-D1", SEEN, "MEDIUM", "evidence:field-report", null);
        assertEquals("PLANT", s.sector()); assertEquals("NONE", s.humanCaseAttribution());
        svc.validate(c.as(c.officer2()), id, "VALIDATED", "MEDIUM", "FIELD_VERIFIED");
        var r = svc.refer(c.as(c.officer()), id, UUID.randomUUID(), "AGRICULTURE", "authority:agriculture-1");
        assertEquals("REFERRED", r.status()); assertEquals("AGRICULTURE", r.referrals().getFirst().authority());
        bulkSignals(c, 5, "PLANT");
        assertTrue(svc.report(c.as(c.commander()), null, null).bySectorAndStatus().stream().anyMatch(x -> x.sector().equals("PLANT")));
        assertThrows(IllegalArgumentException.class, () -> svc.capture(c.as(c.officer()), UUID.randomUUID(), ref(), "MINERAL", "source:x-1", "OTHER", "OH-D1", SEEN, "LOW", "evidence:x-1", null));
    }

    @Test void reportNeverShowsMissingAsZero() { // MS-26-T01 (report)
        Ctx c = ctx();
        var empty = svc.report(c.as(c.officer()), null, null);
        assertEquals("NO_DATA", empty.freshness()); assertNull(empty.sourceWatermark());
        assertEquals("NOT_CONFIGURED", empty.figures().stream().filter(x -> x.key().equals("ONE_HEALTH_SIGNALS")).findFirst().orElseThrow().status());
        for (int i = 0; i < 6; i++) { var s = capture(c, "OH-D1", null); svc.validate(c.as(c.officer2()), s.signalId(), "VALIDATED", "MEDIUM", "FIELD_VERIFIED"); }
        var rep = svc.report(c.as(c.officer()), null, null);
        assertEquals(6L, rep.figures().stream().filter(x -> x.key().equals("ONE_HEALTH_SIGNALS")).findFirst().orElseThrow().value());
        assertEquals(6L, rep.figures().stream().filter(x -> x.key().equals("ONE_HEALTH_SIGNALS_VALIDATED")).findFirst().orElseThrow().value());
        assertEquals(0L, rep.figures().stream().filter(x -> x.key().equals("ONE_HEALTH_SIGNALS_AWAITING_VALIDATION")).findFirst().orElseThrow().value());
        assertEquals(6L, rep.bySectorAndStatus().getFirst().signals());
        var future = svc.report(c.as(c.officer()), Instant.now().plus(1, ChronoUnit.DAYS), null);
        assertEquals(0L, future.figures().stream().filter(x -> x.key().equals("ONE_HEALTH_SIGNALS")).findFirst().orElseThrow().value(), "an empty period is a real zero because the source exists");
    }

    @Test void precisionIndependenceAndValidationInvariants() { // MS-26-T02
        Ctx c = ctx();
        assertThrows(FoundationExceptions.Rejected.class, () -> capture(c, "OH-R1", null));
        assertEquals(1, denials(c.tenant(), "ONE_HEALTH_AREA_TOO_COARSE"));
        assertThrows(FoundationExceptions.Rejected.class, () -> capture(c, "UNKNOWN-AREA", null));
        assertEquals(1, denials(c.tenant(), "ONE_HEALTH_AREA_NOT_PUBLISHED"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.capture(c.as(c.officer()), UUID.randomUUID(), ref(), "ANIMAL", "source:x", "LIVESTOCK_DIE_OFF", "OH-D1", Instant.now().plus(2, ChronoUnit.DAYS), "LOW", "evidence:x", null));
        assertEquals(1, denials(c.tenant(), "ONE_HEALTH_OBSERVED_IN_FUTURE"));
        assertThrows(FoundationExceptions.Missing.class, () -> capture(c, "OH-D1", UUID.randomUUID()), "an unknown lab result");
        assertThrows(IllegalArgumentException.class, () -> svc.capture(c.as(c.officer()), UUID.randomUUID(), ref(), "MINERAL", "source:x", "X", "OH-D1", SEEN, "LOW", "evidence:x", null));
        assertEquals(0, adminCount("select count(*) from oh_signal where tenant_id=?", c.tenant()), "refusals leave nothing behind");
        var s = capture(c, "OH-D1", null);
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.validate(c.as(c.officer()), s.signalId(), "VALIDATED", "MEDIUM", "SELF"));
        assertEquals(1, denials(c.tenant(), "ONE_HEALTH_VALIDATOR_IS_CAPTURER"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.validate(c.as(c.officer2()), s.signalId(), "VALIDATED", "HIGH", "NO_LAB"));
        assertEquals(1, denials(c.tenant(), "ONE_HEALTH_HIGH_CONFIDENCE_NEEDS_LAB"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.refer(c.as(c.officer()), s.signalId(), UUID.randomUUID(), "ANIMAL_HEALTH", "authority:vet"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.linkIncident(c.as(c.commander()), s.signalId(), c.incident()));
        assertEquals(2, denials(c.tenant(), "ONE_HEALTH_VALIDATION_REQUIRED"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.feedback(c.as(c.officer()), s.signalId(), UUID.randomUUID(), UUID.randomUUID(), "CONFIRMED", "feedback:x"));
        assertEquals(1, denials(c.tenant(), "ONE_HEALTH_REFERRAL_REQUIRED"));
        var rej = svc.validate(c.as(c.commander()), s.signalId(), "REJECTED", null, "SOURCE_UNRELIABLE");
        assertEquals("REJECTED", rej.status());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.refer(c.as(c.officer()), s.signalId(), UUID.randomUUID(), "ANIMAL_HEALTH", "authority:vet"), "a rejected signal cannot be referred");
        assertThrows(Exception.class, () -> adminSql("update oh_signal set confidence='HIGH' where tenant_id=?", c.tenant()), "append-only");
        assertEquals(0, adminCount("select count(*) from information_schema.columns where table_name like 'oh\\_%' and (column_name like '%patient%' or column_name like '%case%') and not (column_name in ('human_cases','min_cases') and data_type='integer')"), "no human case attribution column exists");
        assertEquals(0, adminCount("select count(*) from pg_constraint where contype='f' and conrelid::regclass::text like 'oh\\_%' and confrelid in ('case_signal'::regclass,'disease_episode'::regclass)"), "an alert may count reported cases but never points to one");
    }

    @Test void replaysConflictsRolesAndTenantIsolation() { // MS-26-T03
        Ctx c = ctx();
        UUID id = UUID.randomUUID();
        svc.capture(c.as(c.officer()), id, "OH-R-1", "HUMAN", "source:clinic", "CLUSTER_FEVER", "OH-D1", SEEN, "LOW", "evidence:x", null);
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.capture(c.as(c.officer()), id, "OH-R-1", "HUMAN", "source:clinic", "CLUSTER_FEVER", "OH-D1", SEEN, "MEDIUM", "evidence:x", null));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.capture(c.as(c.officer()), UUID.randomUUID(), "OH-R-1", "HUMAN", "source:clinic", "CLUSTER_FEVER", "OH-D1", SEEN, "LOW", "evidence:x", null));
        var v = svc.validate(c.as(c.officer2()), id, "VALIDATED", "LOW", "OK");
        assertEquals(v, svc.validate(c.as(c.officer2()), id, "VALIDATED", "LOW", "OK"));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.validate(c.as(c.officer2()), id, "REJECTED", null, "OK"));
        UUID rid = UUID.randomUUID();
        svc.refer(c.as(c.officer()), id, rid, "HUMAN_HEALTH", "authority:moh");
        assertEquals(1, svc.refer(c.as(c.officer()), id, rid, "HUMAN_HEALTH", "authority:moh").referrals().size(), "replay");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.refer(c.as(c.officer()), id, rid, "WILDLIFE", "authority:moh"));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.refer(c.as(c.officer()), id, UUID.randomUUID(), "HUMAN_HEALTH", "authority:moh2"));
        svc.linkIncident(c.as(c.commander()), id, c.incident());
        assertEquals(1, svc.linkIncident(c.as(c.commander()), id, c.incident()).incidents().size());
        assertThrows(FoundationExceptions.Missing.class, () -> svc.linkIncident(c.as(c.commander()), id, UUID.randomUUID()));
        // Roles: the officer cannot link incidents, the commander cannot capture, an outsider cannot read.
        assertThrows(FoundationExceptions.Denied.class, () -> svc.linkIncident(c.as(c.officer()), id, c.incident()));
        assertThrows(FoundationExceptions.Denied.class, () -> capture(new Ctx(c.tenant(), c.commander(), c.officer2(), c.commander(), c.outsider(), c.lab(), c.incident()), "OH-D1", null));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.detail(c.as(c.outsider()), id));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.report(c.as(c.outsider()), null, null));
        // Tenant isolation.
        Ctx other = ctx();
        assertThrows(FoundationExceptions.Missing.class, () -> svc.detail(other.as(other.commander()), id));
        assertTrue(svc.signals(other.as(other.commander()), null, null, null, null).isEmpty());
        assertThrows(FoundationExceptions.Missing.class, () -> svc.linkIncident(c.as(c.commander()), id, other.incident()), "an incident from another tenant");
    }

    private void bulkSignals(Ctx c, int n, String sector) {
        adminSql("insert into oh_signal(tenant_id,signal_id,signal_ref,sector,source_ref,signal_type,geography_version_id,area_code,area_level,observed_at,confidence,evidence_ref,captured_by)"
            + " select ?,gen_random_uuid(),'OH-B'||substr(md5(random()::text),1,10),?,'source:bulk','LIVESTOCK_DIE_OFF',u.version_id,'OH-D1','DISTRICT',now()-interval '1 day','LOW','evidence:bulk','fixture'"
            + " from geography_unit u cross join generate_series(1,?) where u.tenant_id=? and u.code='OH-D1'", c.tenant(), sector, n, c.tenant());
    }

    @Test void statusFilterAppliesBeforeTheListLimit() { // review finding: LIMIT 200 ran before the status filter
        Ctx c = ctx();
        var old = capture(c, "OH-D1", null);
        svc.validate(c.as(c.officer2()), old.signalId(), "VALIDATED", "MEDIUM", "FIELD_VERIFIED");
        bulkSignals(c, 205, "ANIMAL");
        var validated = svc.signals(c.as(c.commander()), "VALIDATED", null, null, null);
        assertEquals(1, validated.size(), "an older VALIDATED signal is found behind 205 newer CAPTURED ones");
        assertEquals(old.signalId(), validated.getFirst().signalId());
        var firstPage = svc.signalsPage(c.as(c.commander()), "CAPTURED", null, null, null, null, null);
        assertEquals(200, firstPage.items().size()); assertNotNull(firstPage.nextCursor());
        assertEquals(205, svc.signals(c.as(c.commander()), "CAPTURED", null, null, null).size(), "the array method walks every page");
        assertTrue(svc.signals(c.as(c.commander()), "REJECTED", null, null, null).isEmpty());
    }

    @Test void gridCellsCannotBeRecoveredFromPublishedTotals() { // review finding: 5 ANIMAL + 1 ENVIRONMENT with total 6 published
        Ctx c = ctx();
        bulkSignals(c, 5, "ANIMAL"); bulkSignals(c, 1, "ENVIRONMENT");
        var rep = svc.report(c.as(c.officer()), null, null);
        var total = rep.figures().stream().filter(x -> x.key().equals("ONE_HEALTH_SIGNALS")).findFirst().orElseThrow();
        var awaiting = rep.figures().stream().filter(x -> x.key().equals("ONE_HEALTH_SIGNALS_AWAITING_VALIDATION")).findFirst().orElseThrow();
        var env = rep.bySectorAndStatus().stream().filter(r -> r.sector().equals("ENVIRONMENT")).findFirst().orElseThrow();
        var animal = rep.bySectorAndStatus().stream().filter(r -> r.sector().equals("ANIMAL")).findFirst().orElseThrow();
        assertTrue(env.suppressed());
        if (total.value() != null || awaiting.value() != null) assertTrue(animal.suppressed(), "with a total published, a single suppressed cell must have a complement");
        assertNull(animal.signals()); assertNull(env.signals());
        assertEquals(6L, total.value());
        // Pure rule: two lines, each with exactly one small cell, get a complement each; a line with no candidate withholds the totals.
        var figs = java.util.List.of(new com.opeshealth.medisentria.reporting.Disclosure.Figure("ONE_HEALTH_SIGNALS", 9L, "OK"));
        assertEquals(java.util.Set.of("ANIMAL|CAPTURED", "HUMAN|CAPTURED"), OneHealthService.complementarySuppression(new java.util.TreeMap<>(java.util.Map.of("ANIMAL|CAPTURED", 2L, "HUMAN|CAPTURED", 7L)), figs));
        assertTrue(OneHealthService.complementarySuppression(java.util.Map.of("ANIMAL|CAPTURED", 2L), figs).stream().anyMatch(k -> k.startsWith("*")));
    }

    @Test void retiredAreaCodeDoesNotFallBackToAnOlderVersion() { // review finding: area filtered by code before choosing the version
        Ctx c = ctx();
        UUID v2 = UUID.randomUUID();
        adminSql("insert into geography_unit(tenant_id,version_id,code,level,name,parent_code,valid_from) select tenant_id,version_id,'OH-OLD','DISTRICT','Retired district','OH-R1','2020-01-01' from geography_version where tenant_id=?", c.tenant());
        adminSql("insert into geography_version(tenant_id,version_id,country_code,authority_ref,effective_from,source_hash,imported_by) values (?,?,'CM','authority:fixture2','2021-01-01',?,'fixture')", c.tenant(), v2, "b".repeat(64));
        adminSql("insert into geography_unit(tenant_id,version_id,code,level,name,parent_code,valid_from) values (?,?,'OH-R1','REGION','Fixture region',null,'2020-01-01'),(?,?,'OH-D1','DISTRICT','Fixture district','OH-R1','2020-01-01')", c.tenant(), v2, c.tenant(), v2);
        adminSql("insert into geography_event(tenant_id,version_id,state,actor,approval_ref) values (?,?,'PUBLISHED','fixture','fixture:approval2')", c.tenant(), v2);
        assertThrows(FoundationExceptions.Rejected.class, () -> capture(c, "OH-OLD", null), "a code retired in the version in force must not resolve against the older version");
        assertEquals(1, denials(c.tenant(), "ONE_HEALTH_AREA_NOT_PUBLISHED"));
        assertEquals("OH-D1", capture(c, "OH-D1", null).areaCode());
        assertEquals(1, adminCount("select count(*) from oh_signal where tenant_id=? and geography_version_id=?", c.tenant(), v2), "resolved against the version in force");
    }

    private UUID facilityIn(UUID t, String geographyCode) {
        UUID f = UUID.randomUUID();
        adminSql("insert into facility_submission(tenant_id,facility_ref,revision,official_code,authority_ref,registry_basis,licence_ref,licence_expiry,geography_code,representative_ref,submitted_by) values (?,?,1,?,'authority:syn','NATIONAL_REGISTRY','lic:syn',current_date+365,?,'rep:syn','fixture')",
            t, f, "SYN-" + f.toString().substring(0, 8), geographyCode);
        adminSql("insert into facility_event(tenant_id,facility_ref,revision,state,actor) values (?,?,1,'ACTIVATED','fixture')", t, f);
        return f;
    }

    @Test void aFacilityScopedOfficerSeesAndCapturesOnlyInTheirFacilityArea() { // MS-26 facility/geography scope
        Ctx c = ctx();
        adminSql("insert into geography_unit(tenant_id,version_id,code,level,name,parent_code,valid_from) select tenant_id,version_id,'OH-D2','DISTRICT','Fixture district two','OH-R1','2020-01-01' from geography_version where tenant_id=?", c.tenant());
        UUID fac = facilityIn(c.tenant(), "OH-D1");
        String local = subject("ohl");
        grant(c.tenant(), local, "one_health_officer", "one_health_surveillance", "facility:" + fac);
        var inHealthArea = capture(c, "OH-H1", null);
        var inDistrict = capture(c, "OH-D1", null);
        var elsewhere = capture(c, "OH-D2", null);
        var seen = svc.signals(c.as(local), null, null, null, null).stream().map(SignalView::signalId).toList();
        assertTrue(seen.contains(inHealthArea.signalId()) && seen.contains(inDistrict.signalId())); assertFalse(seen.contains(elsewhere.signalId()));
        assertEquals(3, svc.signals(c.as(c.commander()), null, null, null, null).size(), "a tenant-wide grant is unrestricted");
        assertThrows(FoundationExceptions.Missing.class, () -> svc.detail(c.as(local), elsewhere.signalId()));
        assertTrue(adminCount("select count(*) from audit_event where tenant_id=? and decision='DENY' and reason_code='FACILITY_OUT_OF_SCOPE' and action=?", c.tenant(), "ONE_HEALTH_VIEW") >= 1, "a cross-facility read is refused and audited: ONE_HEALTH_VIEW");
        long scopeDenials = denials(c.tenant(), "FACILITY_OUT_OF_SCOPE");
        assertThrows(FoundationExceptions.Missing.class, () -> svc.detail(c.as(local), UUID.randomUUID()), "a signal that does not exist");
        assertEquals(scopeDenials, denials(c.tenant(), "FACILITY_OUT_OF_SCOPE"), "an id that does not exist is not a scope violation and is not audited as one");
        assertEquals(inDistrict.signalId(), svc.detail(c.as(local), inDistrict.signalId()).signalId());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.capture(c.as(local), UUID.randomUUID(), ref(), "ANIMAL", "source:x", "LIVESTOCK_DIE_OFF", "OH-D2", SEEN, "MEDIUM", "evidence:x", null));
        UUID replayId = UUID.randomUUID(); String replayRef = ref();
        assertEquals("CAPTURED", svc.capture(c.as(local), replayId, replayRef, "ANIMAL", "source:x", "LIVESTOCK_DIE_OFF", "OH-H1", SEEN, "MEDIUM", "evidence:x", null).status());
        assertEquals(replayId, svc.capture(c.as(local), replayId, replayRef, "ANIMAL", "source:x", "LIVESTOCK_DIE_OFF", "OH-H1", SEEN, "MEDIUM", "evidence:x", null).signalId(), "an in-scope replay is idempotent");
        String moved = subject("ohm"); // same signal, replayed by an officer whose facility lies elsewhere: the replay must not disclose it
        grant(c.tenant(), moved, "one_health_officer", "one_health_surveillance", "facility:" + facilityIn(c.tenant(), "OH-D2"));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.capture(c.as(moved), replayId, replayRef, "ANIMAL", "source:x", "LIVESTOCK_DIE_OFF", "OH-H1", SEEN, "MEDIUM", "evidence:x", null));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.validate(c.as(local), elsewhere.signalId(), "VALIDATED", "HIGH", "LAB_CONFIRMED"), "validation stays a tenant-wide role");
        String nowhere = subject("ohn");
        grant(c.tenant(), nowhere, "one_health_officer", "one_health_surveillance", "facility:" + facilityIn(c.tenant(), "OH-R1"));
        var regional = svc.signals(c.as(nowhere), null, null, null, null).stream().map(SignalView::signalId).collect(java.util.stream.Collectors.toSet());
        assertEquals(java.util.Set.of(inDistrict.signalId(), elsewhere.signalId()), regional, "a region-level facility sees its districts (direct children) but not health areas two levels down");
    }

    @Test void aReferralIsSentToItsAuthorityOnlyThroughAConfiguredContractRouteAndEveryAttemptIsKept() { // MS-26 external authority (mock transport)
        Ctx c = ctx();
        UUID id = capture(c, "OH-D1", null).signalId();
        svc.validate(c.as(c.officer2()), id, "VALIDATED", "MEDIUM", "FIELD_VERIFIED");
        UUID plain = UUID.randomUUID(), down = UUID.randomUUID(), ok = UUID.randomUUID();
        svc.refer(c.as(c.officer()), id, plain, "WATER", "authority:water-1");
        svc.refer(c.as(c.officer()), id, down, "WILDLIFE", "mock:down");
        svc.refer(c.as(c.officer()), id, ok, "ANIMAL_HEALTH", "mock:authority");
        // No contract route for a plain reference: refused and audited, nothing recorded as sent.
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.dispatch(c.as(c.officer()), id, plain, UUID.randomUUID()));
        assertEquals(1, denials(c.tenant(), "ONE_HEALTH_AUTHORITY_ROUTE_NOT_CONFIGURED"));
        // An unavailable authority is recorded as such and can be retried; it is never shown as sent.
        UUID a1 = UUID.randomUUID();
        var afterDown = svc.dispatch(c.as(c.officer()), id, down, a1);
        assertEquals("UNAVAILABLE", afterDown.referrals().stream().filter(r -> r.referralId().equals(down)).findFirst().get().dispatch());
        assertEquals(afterDown, svc.dispatch(c.as(c.officer()), id, down, a1), "replaying an attempt sends nothing again");
        svc.dispatch(c.as(c.officer()), id, down, UUID.randomUUID());
        assertEquals(2, svc.detail(c.as(c.officer()), id).referrals().stream().filter(r -> r.referralId().equals(down)).findFirst().get().dispatchAttempts());
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.dispatch(c.as(c.officer()), id, ok, a1), "an attempt id belongs to one referral");
        // Accepted once; an accepted referral is not sent twice.
        var sent = svc.dispatch(c.as(c.officer()), id, ok, UUID.randomUUID());
        assertEquals("ACCEPTED", sent.referrals().stream().filter(r -> r.referralId().equals(ok)).findFirst().get().dispatch());
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.dispatch(c.as(c.officer()), id, ok, UUID.randomUUID()));
        assertEquals(1, adminCount("select count(*) from oh_referral_dispatch where tenant_id=? and referral_id=? and outcome='ACCEPTED'", c.tenant(), ok));
        assertEquals(1, adminCount("select count(*) from audit_event where tenant_id=? and action='ONE_HEALTH_REFERRAL_DISPATCH' and decision='ALLOW' and reason_code='ACCEPTED'", c.tenant()));
        // Sending needs the referring role; the commander may read but not send.
        assertThrows(FoundationExceptions.Denied.class, () -> svc.dispatch(c.as(c.commander()), id, down, UUID.randomUUID()));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.dispatch(c.as(c.officer()), id, UUID.randomUUID(), UUID.randomUUID()), "an unknown referral is not found");
    }

    @Test void concurrentDispatchesOfOneReferralReachTheAuthorityOnce() throws Exception { // MS-26 dispatch concurrency
        Ctx c = ctx();
        UUID id = capture(c, "OH-D1", null).signalId();
        svc.validate(c.as(c.officer2()), id, "VALIDATED", "MEDIUM", "FIELD_VERIFIED");
        UUID referral = UUID.randomUUID();
        svc.refer(c.as(c.officer()), id, referral, "ANIMAL_HEALTH", "slowtest:authority");
        int before = SlowTestAuthorityTransport.SENT.get();
        var start = new java.util.concurrent.CountDownLatch(1);
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            java.util.concurrent.Callable<Boolean> attempt = () -> { start.await(); try { svc.dispatch(c.as(c.officer()), id, referral, UUID.randomUUID()); return true; } catch (FoundationExceptions.Conflict e) { return false; } };
            var a = pool.submit(attempt); var b = pool.submit(attempt); start.countDown();
            assertNotEquals(a.get(30, java.util.concurrent.TimeUnit.SECONDS), b.get(30, java.util.concurrent.TimeUnit.SECONDS), "exactly one dispatch goes through; the other sees it already accepted");
        }
        assertEquals(1, SlowTestAuthorityTransport.SENT.get() - before, "the authority receives the referral once");
        assertEquals(1, adminCount("select count(*) from oh_referral_dispatch where tenant_id=? and referral_id=?", c.tenant(), referral));
    }
}

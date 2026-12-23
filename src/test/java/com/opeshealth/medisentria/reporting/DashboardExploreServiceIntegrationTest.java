package com.opeshealth.medisentria.reporting;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.programmes.ImmunisationService;
import com.opeshealth.medisentria.programmes.MalariaService;
import com.opeshealth.medisentria.reporting.DashboardExploreService.*;
import com.opeshealth.medisentria.surveillance.SurveillanceService;
import com.opeshealth.medisentria.surveillance.SurveillanceService.PolicyCommand;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** National dashboard by period, programme and area, against PostgreSQL. Synthetic data only. Threshold is the default (5). */
class DashboardExploreServiceIntegrationTest extends FoundationTestBase {
    @Autowired DashboardExploreService svc;
    @Autowired SurveillanceService surveillance;
    @Autowired MalariaService malaria;
    @Autowired ImmunisationService immunisation;
    @Autowired org.springframework.transaction.PlatformTransactionManager txm;

    static final YearMonth NOW = YearMonth.now(), M1 = NOW.minusMonths(1), M2 = NOW.minusMonths(2);
    private record World(UUID t, Principal officer, String r1, String r2, String r3, String d1, String d2, UUID f1, UUID f2, UUID f3, UUID def, UUID person, UUID schedule) {}

    private World world() {
        UUID t = UUID.randomUUID(), v = UUID.randomUUID();
        String x = UUID.randomUUID().toString().substring(0, 6).toUpperCase(), r1 = "R1-" + x, r2 = "R2-" + x, r3 = "R3-" + x, d1 = "D1-" + x, d2 = "D2-" + x, d3 = "D3-" + x;
        adminSql("insert into geography_version(tenant_id,version_id,country_code,authority_ref,effective_from,source_hash,imported_by) values (?,?,'CM','authority:syn','2024-01-01',repeat('a',64),'fixture')", t, v);
        for (String[] u : new String[][] { { r1, "REGION", null }, { r2, "REGION", null }, { r3, "REGION", null }, { d1, "DISTRICT", r1 }, { d2, "DISTRICT", r1 }, { d3, "DISTRICT", r2 } })
            adminSql("insert into geography_unit(tenant_id,version_id,code,level,name,parent_code,valid_from) values (?,?,?,?,?,?,'2020-01-01')", t, v, u[0], u[1], "Name " + u[0], u[2]);
        adminSql("insert into geography_event(tenant_id,version_id,state,actor,approval_ref) values (?,?,'PUBLISHED','fixture','fixture:approval')", t, v);
        String a = subject("ga"), b = subject("gb"), nat = subject("nat");
        for (String s : List.of(a, b)) for (String purpose : List.of("disease_surveillance", "malaria_programme", "immunisation_programme")) grant(t, s, "government_reviewer", purpose);
        grant(t, nat, "national_programme_officer", "national_dashboard");
        UUID pol = UUID.randomUUID(), def = UUID.randomUUID(), sch = UUID.randomUUID(), person = UUID.randomUUID();
        surveillance.proposePolicy(principal(t, a), new PolicyCommand(pol, "ICD-10-WHO", "2019", "B50", 24, "basis", 30)); surveillance.decidePolicy(principal(t, b), pol, "APPROVE", "approval:x");
        malaria.proposeDefinition(principal(t, a), def, pol); malaria.decideDefinition(principal(t, b), def, "APPROVE", "approval:y");
        immunisation.proposeSchedule(principal(t, a), new ImmunisationService.ScheduleCommand(sch, "s", "v1", List.of(new ImmunisationService.DoseRule("PENTA", 1, 0, null, 10, 5)))); immunisation.decideSchedule(principal(t, b), sch, "APPROVE", "approval:z");
        return new World(t, principal(t, nat), r1, r2, r3, d1, d2, facility(t, "F1-" + x, d1), facility(t, "F2-" + x, d2), facility(t, "F3-" + x, d3), def, person, sch);
    }
    private UUID facility(UUID t, String code, String area) {
        UUID f = UUID.randomUUID();
        adminSql("insert into facility_submission(tenant_id,facility_ref,revision,official_code,authority_ref,registry_basis,licence_ref,licence_expiry,geography_code,representative_ref,submitted_by) values (?,?,1,?,'authority:syn','SYNTHETIC','lic:syn',current_date+365,?,'rep:syn','fixture')", t, f, code, area);
        adminSql("insert into facility_event(tenant_id,facility_ref,revision,state,actor) values (?,?,1,'ACTIVATED','fixture')", t, f);
        return f;
    }
    private static java.sql.Timestamp in(YearMonth m) { return java.sql.Timestamp.from(m.atDay(1).atTime(1, 0).atZone(java.time.ZoneId.systemDefault()).toInstant()); }
    private UUID signal(World w, UUID facility, YearMonth m, String state) {
        UUID s = UUID.randomUUID();
        adminSql("insert into case_signal(tenant_id,signal_id,facility_id,evidence_ref,source_version,patient_link,code_system,code_version,condition_code,event_time,ingested_by) values (?,?,?,?,'1',?,'ICD-10-WHO','2019','B50',?,'fixture')", w.t(), s, facility, "ev-" + s, "pl-" + s, in(m));
        adminSql("insert into case_signal_event(tenant_id,signal_id,state,classification,actor) values (?,?,?,?,'fixture')", w.t(), s, state, state.equals("CLASSIFIED") ? "CONFIRMED" : null);
        return s;
    }
    private void signals(World w, UUID facility, YearMonth m, int n) { for (int i = 0; i < n; i++) signal(w, facility, m, "CLASSIFIED"); }
    private void malariaCase(World w, UUID facility, YearMonth m, boolean positive, boolean died) {
        UUID s = signal(w, facility, m, "CLASSIFIED"), ep = UUID.randomUUID(), rec = UUID.randomUUID();
        adminSql("insert into disease_episode(tenant_id,episode_id,patient_link,code_system,code_version,condition_code,opened_by) values (?,?,?,'ICD-10-WHO','2019','B50','fixture')", w.t(), ep, "pl-" + s);
        adminSql("insert into episode_signal_link(tenant_id,episode_id,signal_id,action,actor) values (?,?,?,'LINKED','fixture')", w.t(), ep, s);
        adminSql("insert into malaria_record(tenant_id,record_id,episode_id,definition_id,created_by) values (?,?,?,?,'fixture')", w.t(), rec, ep, w.def());
        adminSql("insert into malaria_evidence(tenant_id,evidence_id,record_id,kind,evidence_ref,result_code,occurred_on,actor) values (?,?,?,'TEST','ev:t',?,now(),'fixture')", w.t(), UUID.randomUUID(), rec, positive ? "POSITIVE" : "NEGATIVE");
        if (died) adminSql("insert into malaria_evidence(tenant_id,evidence_id,record_id,kind,evidence_ref,result_code,occurred_on,actor) values (?,?,?,'OUTCOME','ev:o','DIED',now(),'fixture')", w.t(), UUID.randomUUID(), rec);
    }
    private static Measure measure(Explore e, String key) { return e.measures().stream().filter(m -> m.key().equals(key)).findFirst().orElseThrow(); }
    private static AreaDisclosure.Cell cell(Explore e, String name, String key) {
        int i = e.measures().stream().map(Measure::key).toList().indexOf(key);
        return e.rows().stream().filter(r -> name == null ? r.name() == null : name.equals(r.name())).findFirst().orElseThrow().cells().get(i);
    }
    private static final String SIG = "SURVEILLANCE_SIGNALS_CLASSIFIED";
    private static AreaDisclosure.Cell ok(long v) { return new AreaDisclosure.Cell(v, "OK"); }

    @Autowired DashboardService snapshots;
    @Test void aSnapshotFreezesTheChosenMonthsProgrammeAndArea() { // MS-01-P02
        World w = world(); signals(w, w.f1(), M1, 10); signals(w, w.f2(), M2, 5); signals(w, w.f3(), M1, 15);
        UUID id = UUID.randomUUID(); var asked = new DashboardService.Selection(M1.toString(), M1.toString(), "SURVEILLANCE", w.r1(), null);
        var s = snapshots.generate(w.officer(), id, "v1", "recipient:ministry", asked);
        assertEquals(new DashboardService.Selection(M1.toString(), M1.toString(), "SURVEILLANCE", w.r1(), "Name " + w.r1()), s.selection());
        assertEquals(10L, s.figures().stream().filter(f -> f.key().equals(SIG)).findFirst().orElseThrow().value(), "that month in that region only");
        assertTrue(s.figures().stream().allMatch(f -> f.source().equals("SURVEILLANCE"))); assertNotNull(s.indicatorVersion());
        signals(w, w.f1(), M1, 5);
        assertEquals(s, snapshots.generate(w.officer(), id, "v1", "recipient:ministry", asked), "frozen, and a repeat changes nothing");
        assertThrows(com.opeshealth.medisentria.foundation.FoundationExceptions.Conflict.class, () -> snapshots.generate(w.officer(), id, "v1", "recipient:ministry"));
        var silent = snapshots.generate(w.officer(), UUID.randomUUID(), "v1", "recipient:ministry", new DashboardService.Selection(null, null, "SURVEILLANCE", w.r3(), null));
        assertTrue(silent.figures().stream().allMatch(f -> f.value() == null && f.status().equals("NO_DATA")), "an area that never reported is not zero");
        assertNull(snapshots.generate(w.officer(), UUID.randomUUID(), "v1", "recipient:ministry").selection());
        assertThrows(IllegalArgumentException.class, () -> snapshots.generate(w.officer(), UUID.randomUUID(), "v1", "recipient:ministry", new DashboardService.Selection(M1.toString(), M2.toString(), null, null, null)));
    }

    @Test void periodRegionTrendAndDrillDown() {
        World w = world();
        signals(w, w.f1(), M1, 10); signals(w, w.f2(), M1, 5); signals(w, w.f1(), M2, 5); signals(w, w.f3(), M2, 10); signals(w, w.f3(), NOW.minusMonths(20), 15);
        signal(w, w.f1(), M1, "CANDIDATE"); // not classified, not counted
        Explore e = svc.explore(w.officer(), M2.toString(), M1.toString(), "SURVEILLANCE", null);
        assertEquals(ok(30), measure(e, SIG).total(), "the case outside the period is excluded");
        assertEquals(List.of(15L, 15L), measure(e, SIG).trend().stream().map(Point::value).toList());
        assertEquals("REGION", e.rowLevel()); assertEquals(3, e.regions().size());
        assertEquals(ok(20), cell(e, "Name " + w.r1(), SIG)); assertEquals(ok(10), cell(e, "Name " + w.r2(), SIG));
        assertEquals(new AreaDisclosure.Cell(null, "NO_DATA"), cell(e, "Name " + w.r3(), SIG), "a region that never reported is not zero");

        Explore region = svc.explore(w.officer(), M1.toString(), M1.toString(), "SURVEILLANCE", w.r1());
        assertEquals("DISTRICT", region.rowLevel()); assertEquals(ok(15), measure(region, SIG).total());
        assertEquals(ok(10), cell(region, "Name " + w.d1(), SIG)); assertEquals(ok(5), cell(region, "Name " + w.d2(), SIG));
        assertEquals(2, region.rows().size(), "only this region's districts");
        Explore district = svc.explore(w.officer(), M1.toString(), M1.toString(), "SURVEILLANCE", w.d1());
        assertEquals("FACILITY", district.rowLevel()); assertEquals(List.of("FACILITY"), district.rows().stream().map(Row::kind).toList());
        assertEquals(ok(10), district.rows().getFirst().cells().getFirst());
        assertEquals(List.of(w.r1(), w.d1()), district.path().stream().map(AreaRef::code).toList());
        // A region that reported before, but nothing in this month, is a true zero.
        assertEquals(ok(0), cell(svc.explore(w.officer(), M1.toString(), M1.toString(), "SURVEILLANCE", null), "Name " + w.r2(), SIG));
    }

    @Test void smallCountsCannotBeWorkedOutByComparingPeriods() {
        World w = world();
        signals(w, w.f1(), M2, 2); signals(w, w.f1(), M1, 9);
        Explore both = svc.explore(w.officer(), M2.toString(), M1.toString(), "SURVEILLANCE", null), one = svc.explore(w.officer(), M1.toString(), M1.toString(), "SURVEILLANCE", null);
        assertEquals("SUPPRESSED", measure(both, SIG).trend().getFirst().status()); assertNull(measure(both, SIG).trend().getFirst().value());
        assertEquals(ok(10), measure(both, SIG).total()); assertEquals(ok(10), measure(one, SIG).total(), "11 and 9 both show 10, so their difference does not reveal the 2");
    }

    @Test void malariaCountsFollowTheMonthTheCaseStartedAndDosesTheirFacility() {
        World w = world();
        for (int i = 0; i < 10; i++) malariaCase(w, w.f1(), M1, i < 5, i < 5);
        for (int i = 0; i < 5; i++) malariaCase(w, w.f3(), M2, true, false);
        adminSql("insert into imm_person(tenant_id,person_id,given_name,family_name,birth_date,gender,family_key,created_by) values (?,?,'Syn','Person',current_date-400,'unknown','PRSN','fixture')", w.t(), w.person());
        for (int i = 0; i < 11; i++) {
            UUID d = UUID.randomUUID();
            adminSql("insert into imm_dose(tenant_id,dose_id,person_id,schedule_id,vaccine_code,dose_number,administered_at,facility_ref,source,evidence_ref,recorded_by) values (?,?,?,?,'PENTA',1,?,?,'ADMINISTERED','ev:d','fixture')", w.t(), d, w.person(), w.schedule(), in(M1), i < 6 ? "facility:" + w.f1() : "clinic:unregistered");
            if (i == 0) adminSql("insert into imm_dose_void(tenant_id,dose_id,reason_code,actor) values (?,?,'WRONG','fixture')", w.t(), d);
        }
        Explore e = svc.explore(w.officer(), M1.toString(), M1.toString(), null, null);
        assertEquals(8, e.measures().size());
        assertEquals(ok(10), measure(e, "MALARIA_CONFIRMED_CASES").total()); assertEquals(ok(10), measure(e, "MALARIA_TESTED").total());
        assertEquals(ok(5), measure(e, "MALARIA_TESTED_POSITIVE").total()); assertEquals(ok(5), measure(e, "MALARIA_DEATHS").total());
        assertEquals(ok(0), cell(e, "Name " + w.r2(), "MALARIA_CONFIRMED_CASES"));
        assertEquals(ok(10), measure(e, "IMMUNISATION_ACTIVE_DOSES").total(), "the voided dose is not counted");
        assertEquals(ok(5), cell(e, "Name " + w.r1(), "IMMUNISATION_ACTIVE_DOSES")); assertEquals(ok(5), cell(e, null, "IMMUNISATION_ACTIVE_DOSES"), "doses that name no registered facility stay visible");
        // The national position and this view agree on what a confirmed case is.
        assertEquals(Long.valueOf(15), new org.springframework.transaction.support.TransactionTemplate(txm).execute(x -> { svc.explore(w.officer(), null, null, null, null); return malaria.reportFor(w.officer()).confirmedCases(); }));
    }

    @Test void notConfiguredIsNotZeroAndOtherPeopleAndTenantsSeeNothing() {
        World w = world(); signals(w, w.f1(), M1, 10);
        UUID other = UUID.randomUUID(); String nat = subject("nat2"); grant(other, nat, "national_programme_officer", "national_dashboard");
        Explore e = svc.explore(principal(other, nat), null, null, null, null);
        assertEquals(12, measure(e, SIG).trend().size());
        assertTrue(e.measures().stream().allMatch(m -> m.total().status().equals("NOT_CONFIGURED") && m.total().value() == null)); assertTrue(e.regions().isEmpty());
        assertThrows(FoundationExceptions.Missing.class, () -> svc.explore(principal(other, nat), null, null, null, w.r1()), "another tenant's area does not exist here");
        String district = subject("dis"); grant(w.t(), district, "district_data_officer", "national_dashboard", "area:" + w.d1());
        assertThrows(FoundationExceptions.Denied.class, () -> svc.explore(principal(w.t(), district), null, null, null, null));
    }

    @Test void invalidChoicesAreRefused() {
        World w = world();
        for (String[] a : new String[][] { { "2026-13", null, null, null }, { NOW.toString(), M1.toString(), null, null }, { NOW.minusMonths(36).toString(), NOW.toString(), null, null }, { null, NOW.plusMonths(1).toString(), null, null }, { null, null, "HIV", null }, { null, null, null, "a b" } })
            assertThrows(IllegalArgumentException.class, () -> svc.explore(w.officer(), a[0], a[1], a[2], a[3]), String.join(",", Arrays.stream(a).map(String::valueOf).toList()));
        assertEquals(36, measure(svc.explore(w.officer(), NOW.minusMonths(35).toString(), NOW.toString(), null, null), SIG).trend().size());
    }

    @Test void roundingKeepsZeroAndTurnsOffWithTheThreshold() {
        assertEquals(ok(0), AreaDisclosure.rounded(0L, 5)); assertEquals(ok(5), AreaDisclosure.rounded(7L, 5)); assertEquals(ok(10), AreaDisclosure.rounded(8L, 5)); assertEquals(ok(7), AreaDisclosure.rounded(7L, 1)); assertEquals(ok(3), AreaDisclosure.rounded(3L, 0));
        assertEquals("SUPPRESSED", AreaDisclosure.rounded(4L, 5).status()); assertEquals("NO_DATA", AreaDisclosure.rounded(null, 5).status());
    }
}

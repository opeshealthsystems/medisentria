package com.opeshealth.medisentria.reporting;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.programmes.MalariaService;
import com.opeshealth.medisentria.reporting.MalariaReportService.*;
import com.opeshealth.medisentria.surveillance.SurveillanceService;
import com.opeshealth.medisentria.surveillance.SurveillanceService.PolicyCommand;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Malaria report by period, place, age group and sex, against PostgreSQL. Synthetic data only; the small-count threshold is the default (5). */
class MalariaReportServiceIntegrationTest extends FoundationTestBase {
    @Autowired MalariaReportService svc;
    @Autowired MalariaService malaria;
    @Autowired SurveillanceService surveillance;

    static final YearMonth NOW = YearMonth.now(), M1 = NOW.minusMonths(1), M3 = NOW.minusMonths(3);
    private record World(UUID t, Principal officer, String r1, String r2, String d1, UUID f1, UUID f2, UUID def) {}

    private World world() {
        UUID t = UUID.randomUUID(), v = UUID.randomUUID();
        String x = UUID.randomUUID().toString().substring(0, 6).toUpperCase(), r1 = "R1-" + x, r2 = "R2-" + x, d1 = "D1-" + x, d2 = "D2-" + x;
        adminSql("insert into geography_version(tenant_id,version_id,country_code,authority_ref,effective_from,source_hash,imported_by) values (?,?,'CM','authority:syn','2024-01-01',repeat('a',64),'fixture')", t, v);
        for (String[] u : new String[][] { { r1, "REGION", null }, { r2, "REGION", null }, { d1, "DISTRICT", r1 }, { d2, "DISTRICT", r2 } })
            adminSql("insert into geography_unit(tenant_id,version_id,code,level,name,parent_code,valid_from) values (?,?,?,?,?,?,'2020-01-01')", t, v, u[0], u[1], "Name " + u[0], u[2]);
        adminSql("insert into geography_event(tenant_id,version_id,state,actor,approval_ref) values (?,?,'PUBLISHED','fixture','fixture:approval')", t, v);
        String a = subject("ga"), b = subject("gb"), off = subject("off");
        for (String s : List.of(a, b)) for (String purpose : List.of("disease_surveillance", "malaria_programme")) grant(t, s, "government_reviewer", purpose);
        grant(t, off, "malaria_officer", "malaria_programme");
        UUID pol = UUID.randomUUID(), def = UUID.randomUUID();
        surveillance.proposePolicy(principal(t, a), new PolicyCommand(pol, "ICD-10-WHO", "2019", "B50", 24, "basis", 30)); surveillance.decidePolicy(principal(t, b), pol, "APPROVE", "approval:x");
        malaria.proposeDefinition(principal(t, a), def, pol); malaria.decideDefinition(principal(t, b), def, "APPROVE", "approval:y");
        return new World(t, principal(t, off), r1, r2, d1, facility(t, "F1-" + x, d1), facility(t, "F2-" + x, d2), def);
    }
    private UUID facility(UUID t, String code, String area) {
        UUID f = UUID.randomUUID();
        adminSql("insert into facility_submission(tenant_id,facility_ref,revision,official_code,authority_ref,registry_basis,licence_ref,licence_expiry,geography_code,representative_ref,submitted_by) values (?,?,1,?,'authority:syn','SYNTHETIC','lic:syn',current_date+365,?,'rep:syn','fixture')", t, f, code, area);
        adminSql("insert into facility_event(tenant_id,facility_ref,revision,state,actor) values (?,?,1,'ACTIVATED','fixture')", t, f);
        return f;
    }
    private UUID kase(World w, UUID facility, YearMonth m, String person) {
        UUID s = UUID.randomUUID(), ep = UUID.randomUUID(), rec = UUID.randomUUID();
        var when = java.sql.Timestamp.from(m.atDay(1).atTime(1, 0).atZone(ZoneId.systemDefault()).toInstant());
        adminSql("insert into case_signal(tenant_id,signal_id,facility_id,evidence_ref,source_version,patient_link,code_system,code_version,condition_code,event_time,ingested_by) values (?,?,?,?,'1',?,'ICD-10-WHO','2019','B50',?,'fixture')", w.t(), s, facility, "ev-" + s, person, when);
        adminSql("insert into case_signal_event(tenant_id,signal_id,state,classification,actor) values (?,?,'CLASSIFIED','CONFIRMED','fixture')", w.t(), s);
        adminSql("insert into disease_episode(tenant_id,episode_id,patient_link,code_system,code_version,condition_code,opened_by) values (?,?,?,'ICD-10-WHO','2019','B50','fixture')", w.t(), ep, person);
        adminSql("insert into episode_signal_link(tenant_id,episode_id,signal_id,action,actor) values (?,?,?,'LINKED','fixture')", w.t(), ep, s);
        adminSql("insert into malaria_record(tenant_id,record_id,episode_id,definition_id,created_by) values (?,?,?,?,'fixture')", w.t(), rec, ep, w.def());
        return rec;
    }
    private void cases(World w, UUID facility, YearMonth m, int n) { for (int i = 0; i < n; i++) kase(w, facility, m, "pl-" + UUID.randomUUID()); }
    private void evidence(World w, UUID rec, String kind, String result, String actor) {
        adminSql("insert into malaria_evidence(tenant_id,evidence_id,record_id,kind,evidence_ref,result_code,occurred_on,actor) values (?,?,?,?,'ev:1',?,now(),?)", w.t(), UUID.randomUUID(), rec, kind, result, actor);
    }
    private UUID population(World w, int year, Object... areaAndPeople) {
        UUID v = UUID.randomUUID();
        adminSql("insert into pop_version(tenant_id,version_id,reference_year,kind,source,method,confidence_level,content_hash,line_count,created_by) values (?,?,?,'ESTIMATE','Synthetic census','m',95.0,repeat('b',64),?,'fixture')", w.t(), v, year, areaAndPeople.length / 2);
        for (int i = 0; i < areaAndPeople.length; i += 2) adminSql("insert into pop_line(tenant_id,version_id,area_code,age_band,sex,population,ci_lower,ci_upper) values (?,?,?,'all','all',?::bigint,1,?::bigint)", w.t(), v, areaAndPeople[i], areaAndPeople[i + 1], areaAndPeople[i + 1]);
        adminSql("insert into pop_event(tenant_id,version_id,state,approval_ref,actor) values (?,?,'APPROVED','fixture:approval','fixture')", w.t(), v);
        return v;
    }
    private static AreaDisclosure.Cell cell(List<AreaDisclosure.Cell> cells, String key) { return cells.get(MalariaReportService.SHOWN.indexOf(key)); }
    private static Row row(View v, String code) { return v.rows().stream().filter(r -> code.equals(r.code())).findFirst().orElseThrow(); }
    private static AreaDisclosure.Cell ok(long n) { return new AreaDisclosure.Cell(n, "OK"); }

    @Test void periodAndPlaceNarrowTheReportAndEveryCountIsRounded() {
        World w = world();
        cases(w, w.f1(), M1, 12); cases(w, w.f2(), M1, 3); cases(w, w.f1(), M3, 6);
        View v = svc.explore(w.officer(), M1.toString(), NOW.toString(), null);
        assertEquals(ok(15), cell(v.total(), "CONFIRMED_CASES")); assertEquals(ok(10), cell(row(v, w.r1()).cells(), "CONFIRMED_CASES"));
        assertEquals("SUPPRESSED", cell(row(v, w.r2()).cells(), "CONFIRMED_CASES").status());
        assertEquals(2, v.trend().size()); assertEquals("REGION", v.rowLevel()); assertEquals(1, v.definitions().size()); assertNotNull(v.sourceWatermark()); assertEquals("FRESH", v.freshness());
        assertEquals(ok(20), cell(svc.explore(w.officer(), M3.toString(), M1.toString(), null).total(), "CONFIRMED_CASES"));
        View region = svc.explore(w.officer(), M1.toString(), M1.toString(), w.r1());
        assertEquals("DISTRICT", region.rowLevel()); assertEquals(ok(10), cell(region.total(), "CONFIRMED_CASES")); assertEquals("NO_DATA", region.undated().status());
        assertEquals("FACILITY", svc.explore(w.officer(), M1.toString(), M1.toString(), w.d1()).rowLevel());
        assertThrows(IllegalArgumentException.class, () -> svc.explore(w.officer(), NOW.toString(), M1.toString(), null));
        assertThrows(IllegalArgumentException.class, () -> svc.explore(w.officer(), null, NOW.plusMonths(1).toString(), null));
        assertThrows(IllegalArgumentException.class, () -> svc.explore(w.officer(), "2026-13", null, null));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.explore(w.officer(), null, null, "NOWHERE"));
    }

    @Test void onlyTheMalariaReportGrantReadsItAndTenantsAreIsolated() {
        World a = world(), b = world(); cases(a, a.f1(), M1, 10);
        View none = svc.explore(b.officer(), null, null, null);
        assertEquals("NO_DATA", cell(none.total(), "CONFIRMED_CASES").status(), "nothing ever received is no data, not zero");
        assertThrows(FoundationExceptions.Missing.class, () -> svc.explore(b.officer(), null, null, a.r1()), "another tenant's area is unknown");
        String s = subject("s"); grant(a.t(), s, "surveillance_officer", "disease_surveillance");
        String f = subject("f"); grant(a.t(), f, "malaria_officer", "malaria_programme", "facility:" + a.f1());
        for (String who : List.of(s, f)) {
            assertThrows(FoundationExceptions.Denied.class, () -> svc.explore(principal(a.t(), who), null, null, null));
            assertThrows(FoundationExceptions.Denied.class, () -> svc.exportCsv(principal(a.t(), who), null, null, null));
        }
        assertTrue(adminCount("select count(*) from audit_event where tenant_id=? and action='MALARIA_REPORT' and decision='DENY'", a.t()) >= 4);
    }

    @Test void incidenceNeedsOneApprovedPopulationVersionAndUsesTheRoundedCount() {
        World w = world(); cases(w, w.f1(), NOW, 12); cases(w, w.f2(), NOW, 10);
        assertEquals("NO_DENOMINATOR", svc.explore(w.officer(), null, null, null).incidence().status());
        UUID one = population(w, NOW.getYear(), w.r1(), 5000L);
        View v = svc.explore(w.officer(), NOW.toString(), NOW.toString(), null);
        assertEquals("NO_DENOMINATOR", v.incidence().status(), "a country with an uncovered region has no rate");
        var i = row(v, w.r1()).incidence();
        assertEquals("2.00", i.per1000().toPlainString(), "10 (rounded from 12) per 5,000"); assertEquals(one, i.versionId()); assertEquals(NOW.getYear(), i.year());
        assertEquals("NO_DENOMINATOR", row(v, w.r2()).incidence().status());
        population(w, NOW.getYear(), w.r2(), 5000L);
        View mixed = svc.explore(w.officer(), NOW.toString(), NOW.toString(), null);
        assertEquals("MIXED_VERSIONS", mixed.incidence().status()); assertEquals("MIXED_VERSIONS", row(mixed, w.r1()).incidence().status());
        World both = world(); cases(both, both.f1(), NOW, 10); population(both, NOW.getYear(), both.r1(), 4000L, both.r2(), 6000L);
        assertEquals("1.00", svc.explore(both.officer(), NOW.toString(), NOW.toString(), null).incidence().per1000().toPlainString());
        World small = world(); cases(small, small.f1(), NOW, 2); population(small, NOW.getYear(), small.r1(), 4000L, small.r2(), 6000L);
        assertNull(svc.explore(small.officer(), NOW.toString(), NOW.toString(), null).incidence().per1000(), "a rate over a withheld count would reveal it");
    }

    @Test void overdueFollowUpDeathReviewAndCompleteness() {
        World w = world(); List<UUID> old = new ArrayList<>();
        for (int i = 0; i < 20; i++) old.add(kase(w, w.f1(), M3, "pl-" + i));
        cases(w, w.f1(), NOW, 5);
        View before = svc.explore(w.officer(), null, null, null);
        assertEquals(ok(20), cell(before.total(), "FOLLOW_UP_OVERDUE"), "recent cases are not overdue"); assertNull(before.completeness().percent(), "nothing expected is unknown");
        for (int i = 0; i < 5; i++) { evidence(w, old.get(i), "FOLLOW_UP", "VISITED", "fixture"); evidence(w, old.get(i + 5), "OUTCOME", "DIED", w.officer().actor()); }
        String clinician = subject("cli"); grant(w.t(), clinician, "clinical_reviewer", "malaria_programme"); Principal c = principal(w.t(), clinician);
        assertThrows(FoundationExceptions.Rejected.class, () -> malaria.reconcile(c, UUID.randomUUID(), old.get(0), "DEATH_MALARIA", null, "REVIEWED"));
        assertEquals(1, denials(w.t(), "NO_DEATH_RECORDED"));
        grant(w.t(), w.officer().actor(), "clinical_reviewer", "malaria_programme");
        assertThrows(FoundationExceptions.Rejected.class, () -> malaria.reconcile(w.officer(), UUID.randomUUID(), old.get(5), "DEATH_MALARIA", null, "REVIEWED"), "not by the person who recorded the death");
        View waiting = svc.explore(w.officer(), null, null, null);
        assertEquals(ok(10), cell(waiting.total(), "FOLLOW_UP_OVERDUE")); assertEquals(ok(5), cell(waiting.total(), "DEATHS")); assertEquals(ok(5), cell(waiting.total(), "DEATHS_NOT_REVIEWED")); assertEquals(ok(0), cell(waiting.total(), "DEATHS_REVIEWED_MALARIA"));
        UUID id = UUID.randomUUID(); var once = malaria.reconcile(c, id, old.get(5), "DEATH_MALARIA", null, "REVIEWED");
        assertEquals(once, malaria.reconcile(c, id, old.get(5), "DEATH_MALARIA", null, "REVIEWED"), "a replay changes nothing");
        for (int i = 6; i < 10; i++) malaria.reconcile(c, UUID.randomUUID(), old.get(i), "DEATH_MALARIA", null, "REVIEWED");
        View done = svc.explore(w.officer(), null, null, null);
        assertEquals(ok(5), cell(done.total(), "DEATHS_REVIEWED_MALARIA")); assertEquals(ok(0), cell(done.total(), "DEATHS_NOT_REVIEWED"));
        for (UUID f : List.of(w.f1(), w.f2())) { UUID o = UUID.randomUUID();
            adminSql("insert into perf_obligation(tenant_id,obligation_id,facility_ref,period,expected_count,due_at,registered_by) values (?,?,?,?,1,now()-interval '1 day','f')", w.t(), o, f, M1.toString());
            if (f.equals(w.f1())) adminSql("insert into perf_receipt(tenant_id,receipt_id,obligation_id,report_ref,reported_cases,quality,recorded_by) values (?,?,?,'rep:1',0,'COMPLETE','f')", w.t(), UUID.randomUUID(), o); }
        assertEquals("50.0", svc.explore(w.officer(), null, null, null).completeness().percent()); assertEquals("0.0", svc.explore(w.officer(), null, null, w.r2()).completeness().percent());
    }

    @Test void ageAndSexComeFromTheRegisterOnlyWhenAllowedAndAreNeverGuessed() {
        World w = world();
        for (int i = 0; i < 10; i++) { person(w, "src", "a" + i, LocalDate.now().minusYears(2), "female", UUID.randomUUID()); kase(w, w.f1(), M1, i % 2 == 0 ? "a" + i : "src:a" + i); }
        for (int i = 0; i < 5; i++) { person(w, "src", "b" + i, LocalDate.now().minusYears(40), "unknown", UUID.randomUUID()); kase(w, w.f2(), M1, "b" + i); }
        for (int i = 0; i < 5; i++) { person(w, "x", "c" + i, LocalDate.now().minusYears(8), "male", UUID.randomUUID()); person(w, "y", "c" + i, LocalDate.now().minusYears(8), "male", UUID.randomUUID()); kase(w, w.f1(), M1, "c" + i); } // two different people
        cases(w, w.f1(), M1, 5);
        View off = svc.explore(w.officer(), null, null, null);
        assertFalse(off.ageSexAllowed()); assertTrue(off.ages().isEmpty());
        UUID prop = UUID.randomUUID();
        adminSql("insert into policy_setting_proposal(tenant_id,proposal_id,setting_key,value,previous_value,reason,proposed_by) values (?,?,'malaria.age-sex-from-patient-register','1','0','synthetic','f')", w.t(), prop);
        adminSql("insert into policy_setting_event(tenant_id,proposal_id,state,reason,actor) values (?,?,'APPROVED','synthetic','f2')", w.t(), prop);
        View v = svc.explore(w.officer(), null, null, null);
        assertEquals(List.of(ok(10), ok(0), ok(5), ok(10)), v.ages().stream().map(g -> cell(g.cells(), "CONFIRMED_CASES")).toList(), "under 5, 5 to 14, 15 and over, not recorded");
        assertEquals(List.of(ok(10), ok(0), ok(0), ok(15)), v.sexes().stream().map(g -> cell(g.cells(), "CONFIRMED_CASES")).toList(), "female, male, other, not recorded");
        assertEquals(ok(0), cell(svc.explore(w.officer(), null, null, w.r2()).ages().getFirst().cells(), "CONFIRMED_CASES"), "the breakdown follows the chosen place");
    }
    private void person(World w, String ns, String ref, LocalDate born, String gender, UUID link) {
        UUID r = UUID.randomUUID();
        adminSql("insert into mpi_record(tenant_id,record_id,source_namespace,source_patient_ref,identifier_issuer,identifier_value,family_name,given_name,birth_date,gender,family_key,fingerprint,registered_by) values (?,?,?,?,'i',?,'F','G',?,?,'K',repeat('a',64),'f')", w.t(), r, ns, ref, ref, java.sql.Date.valueOf(born), gender);
        adminSql("insert into mpi_membership(tenant_id,record_id,link_id,actor) values (?,?,?,'f')", w.t(), r, link);
    }

    @Test void theExportCarriesTheChosenSliceWithTheSameProtection() {
        World w = world(); cases(w, w.f1(), M1, 12); cases(w, w.f2(), M1, 3);
        String csv = svc.exportCsv(w.officer(), M1.toString(), M1.toString(), null);
        for (String line : List.of("slice,from," + M1, "slice,place,COUNTRY", "slice,completenessPercent,NO_DATA", "slice,positivityRate,NOT_PUBLISHED_TESTS_ONLY_FOR_CONFIRMED_CASES", "total,CONFIRMED_CASES,15", "total,INCIDENCE_PER_1000,NO_DENOMINATOR",
                "place:" + w.r1() + ",CONFIRMED_CASES,10", "place:" + w.r2() + ",CONFIRMED_CASES,SUPPRESSED", "age,ALL,NOT_RECORDED")) assertTrue(csv.contains("\r\n" + line + "\r\n"), line);
        assertTrue(csv.startsWith("section,name,value\r\nindicator,CONFIRMED_CASES,"), "the overall figures still come first");
        assertEquals(1, adminCount("select count(*) from audit_event where tenant_id=? and action='MALARIA_EXPORT'", w.t()));
    }
}

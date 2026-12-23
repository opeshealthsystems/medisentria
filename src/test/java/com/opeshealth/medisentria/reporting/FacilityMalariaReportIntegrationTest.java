package com.opeshealth.medisentria.reporting;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.access.Capabilities;
import com.opeshealth.medisentria.programmes.MalariaService;
import com.opeshealth.medisentria.reporting.FacilityMalariaReportService.*;
import com.opeshealth.medisentria.reporting.FacilityMalariaReportService.ReportView;
import com.opeshealth.medisentria.reporting.GovernmentReportingService.*;
import com.opeshealth.medisentria.surveillance.SurveillanceService;
import java.time.*;
import java.time.temporal.IsoFields;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Facility malaria report against PostgreSQL. Synthetic data only; the small-count threshold is the default (5). */
class FacilityMalariaReportIntegrationTest extends FoundationTestBase {
    @Autowired FacilityMalariaReportService svc;
    @Autowired GovernmentReportingService government;
    @Autowired SurveillanceService surveillance;
    @Autowired MalariaService malaria;
    @Autowired Gate gate;
    @Autowired org.springframework.transaction.PlatformTransactionManager txm;
    interface Sql { void run(String sql, Object... args); }

    private static final YearMonth M1 = YearMonth.now().minusMonths(1);
    private record World(UUID t, UUID def, UUID f1, UUID f2, String c1, String c2, Principal nurse, Principal head, Principal national, Principal ga, Principal gb) {}
    private World world() {
        UUID t = UUID.randomUUID(), pol = UUID.randomUUID(), def = UUID.randomUUID();
        String x = UUID.randomUUID().toString().substring(0, 6).toUpperCase(), a = subject("ga"), b = subject("gb"), nurse = subject("nurse"), head = subject("head"), nat = subject("nat");
        for (String s : List.of(a, b)) for (String purpose : List.of("disease_surveillance", "malaria_programme")) grant(t, s, "government_reviewer", purpose);
        surveillance.proposePolicy(principal(t, a), new SurveillanceService.PolicyCommand(pol, "ICD-10-WHO", "2019", "B50", 24, "basis", 30)); surveillance.decidePolicy(principal(t, b), pol, "APPROVE", "approval:x");
        malaria.proposeDefinition(principal(t, a), def, pol); malaria.decideDefinition(principal(t, b), def, "APPROVE", "approval:y");
        UUID f1 = facility(t, "F1-" + x), f2 = facility(t, "F2-" + x);
        grant(t, nurse, "facility_surveillance_officer", "malaria_programme", "facility:" + f1); grant(t, head, "clinical_reviewer", "malaria_programme", "facility:" + f1); grant(t, nat, "malaria_officer", "malaria_programme");
        return new World(t, def, f1, f2, "F1-" + x, "F2-" + x, principal(t, nurse), principal(t, head), principal(t, nat), principal(t, a), principal(t, b));
    }
    private UUID facility(UUID t, String code) {
        UUID f = UUID.randomUUID();
        adminSql("insert into facility_submission(tenant_id,facility_ref,revision,official_code,authority_ref,registry_basis,licence_ref,licence_expiry,geography_code,representative_ref,submitted_by) values (?,?,1,?,'authority:syn','SYNTHETIC','lic:syn',current_date+365,'geo:syn','rep:syn','fixture')", t, f, code);
        adminSql("insert into facility_event(tenant_id,facility_ref,revision,state,actor) values (?,?,1,'ACTIVATED','fixture')", t, f);
        return f;
    }
    /** One confirmed malaria case that started on this day at this facility. */
    static UUID kase(Sql sql, UUID t, UUID facility, UUID def, LocalDate day, String person) {
        UUID s = UUID.randomUUID(), ep = UUID.randomUUID(), rec = UUID.randomUUID();
        var when = java.sql.Timestamp.from(day.atTime(9, 0).atZone(ZoneId.systemDefault()).toInstant());
        sql.run("insert into case_signal(tenant_id,signal_id,facility_id,evidence_ref,source_version,patient_link,code_system,code_version,condition_code,event_time,ingested_by) values (?,?,?,?,'1',?,'ICD-10-WHO','2019','B50',?,'fixture')", t, s, facility, "ev-" + s, person, when);
        sql.run("insert into case_signal_event(tenant_id,signal_id,state,classification,actor) values (?,?,'CLASSIFIED','CONFIRMED','fixture')", t, s);
        sql.run("insert into disease_episode(tenant_id,episode_id,patient_link,code_system,code_version,condition_code,opened_by) values (?,?,?,'ICD-10-WHO','2019','B50','fixture')", t, ep, person);
        sql.run("insert into episode_signal_link(tenant_id,episode_id,signal_id,action,actor) values (?,?,?,'LINKED','fixture')", t, ep, s);
        sql.run("insert into malaria_record(tenant_id,record_id,episode_id,definition_id,created_by) values (?,?,?,?,'fixture')", t, rec, ep, def);
        return rec;
    }
    private List<UUID> cases(World w, UUID f, LocalDate day, int n) { List<UUID> out = new ArrayList<>(); for (int i = 0; i < n; i++) out.add(kase(this::adminSql, w.t(), f, w.def(), day, "pl-" + UUID.randomUUID())); return out; }
    private void evidence(World w, UUID rec, String kind, String result) { adminSql("insert into malaria_evidence(tenant_id,evidence_id,record_id,kind,evidence_ref,result_code,occurred_on,actor) values (?,?,?,?,'ev:1',?,now(),'fixture')", w.t(), UUID.randomUUID(), rec, kind, result); }
    private void setting(UUID t, String key, String value) {
        UUID id = UUID.randomUUID();
        adminSql("insert into policy_setting_proposal(tenant_id,proposal_id,setting_key,value,previous_value,reason,proposed_by) values (?,?,?,?,0,'synthetic','f')", t, id, key, value);
        adminSql("insert into policy_setting_event(tenant_id,proposal_id,state,reason,actor) values (?,?,'APPROVED','synthetic','g')", t, id);
    }
    private ReportView prepare(Principal p, String code, String period) { return svc.prepare(p, new PrepareCommand(UUID.randomUUID(), code, period, null)); }
    private static Figure figure(ReportView v, String key) { return v.figures().stream().filter(f -> f.indicator().equals(key)).findFirst().orElseThrow(); }
    private static void refused(String reason, org.junit.jupiter.api.function.Executable e) { assertEquals(reason, assertThrows(FoundationExceptions.Rejected.class, e).reason()); }

    @Test void theFacilitySeesExactCountsAndOthersProtectedOnes() {
        World w = world(); var recs = cases(w, w.f1(), M1.atEndOfMonth(), 12); cases(w, w.f1(), M1.atDay(1).minusDays(1), 2); cases(w, w.f2(), M1.atDay(2), 7);
        for (int i = 0; i < 11; i++) evidence(w, recs.get(i), "TEST", i < 8 ? "POSITIVE" : "NEGATIVE");
        for (int i = 0; i < 9; i++) evidence(w, recs.get(i), "TREATMENT", "RECORDED");
        evidence(w, recs.get(0), "OUTCOME", "DIED");
        ReportView v = prepare(w.nurse(), w.c1(), M1.toString());
        assertTrue(v.exact()); assertEquals("PREPARED", v.state()); assertEquals(M1.atEndOfMonth(), v.to()); assertNotNull(v.newestRecordAt());
        assertEquals(FacilityMalariaReportService.STANDARD, v.figures().stream().map(Figure::indicator).toList());
        assertEquals(List.of(12L, 11L, 8L, 9L, 1L, 11L), List.of("CONFIRMED_CASES", "TESTED", "TESTED_POSITIVE", "TREATMENT_RECORDED", "DEATHS", "WITHOUT_OUTCOME").stream().map(k -> figure(v, k).value()).toList());
        for (String k : List.of("SUSPECTED_CASES", "PEOPLE_TESTED")) assertEquals(new Figure(k, null, "NOT_COLLECTED"), figure(v, k), "never a zero for something nobody records");

        ReportView outside = svc.detail(w.national(), v.reportId());
        assertFalse(outside.exact()); assertEquals(new Figure("CONFIRMED_CASES", 10L, "OK"), figure(outside, "CONFIRMED_CASES")); assertEquals(new Figure("DEATHS", null, "SUPPRESSED"), figure(outside, "DEATHS"));
        refused("MALARIA_REPORT_NOT_REVIEWED", () -> svc.exportCsv(w.nurse(), v.reportId()));
        grant(w.t(), w.nurse().actor(), "clinical_reviewer", "malaria_programme", "facility:" + w.f1());
        refused("SELF_REVIEW_REPORT", () -> svc.decide(w.nurse(), v.reportId(), "APPROVE", null));
        assertThrows(IllegalArgumentException.class, () -> svc.decide(w.head(), v.reportId(), "RETURN", " "));
        assertEquals("REPORT_AWAITS_REVIEW", assertThrows(FoundationExceptions.Conflict.class, () -> prepare(w.nurse(), w.c1(), M1.toString())).reason());
        assertEquals("RETURNED", svc.decide(w.head(), v.reportId(), "RETURN", "=Two cases are missing").state());
        cases(w, w.f1(), M1.atDay(1), 2);
        ReportView two = prepare(w.nurse(), w.c1(), M1.toString());
        assertEquals(2, two.version()); assertEquals(14L, figure(two, "CONFIRMED_CASES").value()); assertFalse(svc.detail(w.nurse(), v.reportId()).latest()); assertEquals(12L, figure(svc.detail(w.nurse(), v.reportId()), "CONFIRMED_CASES").value(), "an earlier version keeps its figures");
        ReportView ok = svc.decide(w.head(), two.reportId(), "APPROVE", null); assertEquals(w.head().actor(), ok.reviewedBy());
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.decide(w.head(), two.reportId(), "RETURN", "late"));
        assertTrue(svc.exportCsv(w.nurse(), two.reportId()).contains("figure,CONFIRMED_CASES,14\r\n"));
        String csv = svc.exportCsv(w.national(), two.reportId());
        assertTrue(csv.contains("figure,CONFIRMED_CASES,15\r\n")); assertTrue(csv.contains("figure,DEATHS,SUPPRESSED\r\n")); assertTrue(csv.contains("figure,SUSPECTED_CASES,NOT_COLLECTED\r\n")); assertTrue(csv.contains("ROUNDED_TO_NEAREST_5"));
    }

    @Test void staffOfOneFacilitySeeOnlyTheirOwn() {
        World w = world(), other = world(); cases(w, w.f2(), M1.atDay(2), 7);
        ReportView v = prepare(w.national(), w.c2(), M1.toString()); assertFalse(v.exact());
        prepare(w.nurse(), w.c1(), M1.toString());
        assertThrows(FoundationExceptions.Missing.class, () -> svc.detail(w.nurse(), v.reportId())); assertThrows(FoundationExceptions.Missing.class, () -> svc.exportCsv(w.nurse(), v.reportId()));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.decide(w.head(), v.reportId(), "APPROVE", null)); assertThrows(FoundationExceptions.Missing.class, () -> prepare(w.nurse(), w.c2(), M1.toString()));
        assertEquals(4, denials(w.t(), "FACILITY_OUT_OF_SCOPE"));
        assertEquals(List.of(w.c1()), svc.page(w.nurse(), null, null, null).items().stream().map(ReportView::facilityCode).toList());
        assertTrue(svc.page(w.nurse(), w.c2(), null, null).items().isEmpty()); assertEquals(2, svc.page(w.national(), null, null, null).items().size()); assertEquals(1, svc.page(w.national(), w.c2(), null, null).items().size());
        assertEquals(List.of(w.c1()), svc.options(w.nurse()).facilities()); assertTrue(svc.options(w.national()).everyFacility());
        assertTrue(svc.page(other.national(), null, null, null).items().isEmpty()); assertThrows(FoundationExceptions.Missing.class, () -> svc.detail(other.national(), v.reportId()));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.page(principal(w.t(), subject("nobody")), null, null, null));
        refused("FACILITY_NOT_ELIGIBLE", () -> prepare(w.national(), "NOWHERE", M1.toString()));
        var tx = new org.springframework.transaction.support.TransactionTemplate(txm);
        List<String> mine = tx.execute(s -> Capabilities.effective(gate, w.nurse()));
        assertTrue(mine.contains("programmes.malaria-facility-reports.prepare")); assertFalse(mine.contains("programmes.malaria-facility-reports.review")); assertFalse(mine.contains("programmes.malaria.read"));
    }

    @Test void missingDataIsNeverZeroAndTheMonthMustBeOver() {
        World w = world();
        assertEquals(new Figure("CONFIRMED_CASES", null, "NO_DATA"), figure(prepare(w.nurse(), w.c1(), M1.toString()), "CONFIRMED_CASES"));
        UUID o = UUID.randomUUID(); // the facility declared the month complete, without a malaria case: a true zero
        adminSql("insert into perf_obligation(tenant_id,obligation_id,facility_ref,period,expected_count,due_at,registered_by) values (?,?,?,?,1,now(),'f')", w.t(), o, w.f2(), M1.toString());
        adminSql("insert into perf_receipt(tenant_id,receipt_id,obligation_id,report_ref,reported_cases,quality,recorded_by) values (?,?,?,'rep:1',0,'COMPLETE','f')", w.t(), UUID.randomUUID(), o);
        assertEquals(new Figure("CONFIRMED_CASES", 0L, "OK"), figure(prepare(w.national(), w.c2(), M1.toString()), "CONFIRMED_CASES"));
        refused("PERIOD_NOT_FINISHED", () -> prepare(w.nurse(), w.c1(), YearMonth.now().toString()));
        for (String bad : new String[] { "2026-13", "2026", null }) assertThrows(IllegalArgumentException.class, () -> prepare(w.nurse(), w.c1(), bad));
        UUID t = UUID.randomUUID(); String s = subject("s"), code = "FX-" + t.toString().substring(0, 6).toUpperCase(); facility(t, code); grant(t, s, "malaria_officer", "malaria_programme");
        assertEquals("NOT_CONFIGURED", figure(prepare(principal(t, s), code, M1.toString()), "CONFIRMED_CASES").status());
    }

    @Test void theSettingChoosesWeeksInsteadOfMonths() {
        World w = world(); LocalDate monday = LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(2);
        String week = String.format("%d-W%02d", monday.get(IsoFields.WEEK_BASED_YEAR), monday.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR));
        cases(w, w.f1(), monday, 2); cases(w, w.f1(), monday.plusDays(6), 3); cases(w, w.f1(), monday.plusDays(7), 4); cases(w, w.f1(), monday.minusDays(1), 4);
        assertEquals("MONTH", svc.options(w.nurse()).periodType()); refused("PERIOD_TYPE_NOT_IN_USE", () -> prepare(w.nurse(), w.c1(), week));
        setting(w.t(), "malaria.facility-report-weekly", "1");
        assertEquals("WEEK", svc.options(w.nurse()).periodType()); refused("PERIOD_TYPE_NOT_IN_USE", () -> prepare(w.nurse(), w.c1(), M1.toString()));
        ReportView v = prepare(w.nurse(), w.c1(), week);
        assertEquals(monday, v.from()); assertEquals(monday.plusDays(6), v.to()); assertEquals(5L, figure(v, "CONFIRMED_CASES").value());
        assertThrows(IllegalArgumentException.class, () -> prepare(w.nurse(), w.c1(), "2025-W53"), "2025 has 52 weeks");
        svc.decide(w.head(), v.reportId(), "APPROVE", null);
        String o = subject("off"); grant(w.t(), o, "reporting_officer", "government_reporting");
        refused("MALARIA_REPORT_NOT_MONTHLY", () -> government.prepareFromMalariaReport(principal(w.t(), o), UUID.randomUUID(), UUID.randomUUID(), v.reportId(), Instant.now()));
    }

    @Test void anApprovedListDecidesWhichFiguresAppearAndTheirOrder() {
        World w = world(); cases(w, w.f1(), M1.atDay(2), 6); UUID id = UUID.randomUUID();
        List<String> mine = List.of("DEATHS", "CONFIRMED_CASES", "SEVERE_CASES");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.proposeList(w.national(), new ListCommand(id, mine, "basis:l")));
        for (List<String> bad : List.of(List.<String>of(), List.of("DEATHS", "DEATHS"), List.of("INVENTED"))) assertThrows(IllegalArgumentException.class, () -> svc.proposeList(w.ga(), new ListCommand(id, bad, "basis:l")));
        refused("NO_COLLECTED_FIGURE", () -> svc.proposeList(w.ga(), new ListCommand(id, List.of("SUSPECTED_CASES"), "basis:l")));
        svc.proposeList(w.ga(), new ListCommand(id, mine, "basis:l"));
        refused("SELF_APPROVAL", () -> svc.decideList(w.ga(), id, "APPROVE", "approval:l")); assertTrue(svc.options(w.nurse()).standardList());
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decideList(principal(w.t(), w.gb().actor(), false), id, "APPROVE", "approval:l"));
        assertTrue(svc.decideList(w.gb(), id, "APPROVE", "approval:l").inForce());
        assertEquals(mine, prepare(w.nurse(), w.c1(), M1.toString()).figures().stream().map(Figure::indicator).toList());
        assertEquals(1, svc.lists(w.nurse(), null, null).items().size());
        assertThrows(IllegalStateException.class, () -> adminSql("update malaria_report_list set basis_ref='x' where tenant_id=?", w.t()), "append-only");
    }

    @Test void aReviewedMonthlyReportBecomesAGovernmentReport() {
        World w = world(); cases(w, w.f1(), M1.atDay(2), 6);
        String a = subject("adm"), r = subject("rev"), o = subject("off"); grant(w.t(), a, "integration_admin", "government_reporting"); grant(w.t(), r, "report_reviewer", "government_reporting"); grant(w.t(), o, "reporting_officer", "government_reporting");
        Principal admin = principal(w.t(), a), reviewer = principal(w.t(), r), officer = principal(w.t(), o); Instant due = Instant.now().plusSeconds(86400);
        UUID m = UUID.randomUUID(), surv = UUID.randomUUID(), unit = UUID.randomUUID(), g = UUID.randomUUID();
        government.proposeMapping(admin, new MappingCommand(m, "v1", "mock:accept", List.of(new Element("MALARIA_CONFIRMED_CASES", "DE_1"), new Element("MALARIA_DEATHS", "DE_2")))); government.decideMapping(reviewer, m, "APPROVE", "approval:m");
        government.proposeMapping(admin, new MappingCommand(surv, "v2", "mock:accept", List.of(new Element("SURVEILLANCE_SIGNALS_CLASSIFIED", "DE_3")))); government.decideMapping(reviewer, surv, "APPROVE", "approval:m");
        ReportView v = prepare(w.nurse(), w.c1(), M1.toString());
        refused("MALARIA_REPORT_NOT_REVIEWED", () -> government.prepareFromMalariaReport(officer, g, m, v.reportId(), due)); assertTrue(government.malariaSources(officer).isEmpty());
        svc.decide(w.head(), v.reportId(), "APPROVE", null);
        assertEquals(List.of(new MalariaSource(v.reportId(), w.c1(), M1.toString(), 1)), government.malariaSources(officer));
        refused("MALARIA_REPORT_LACKS_FIGURE", () -> government.prepareFromMalariaReport(officer, g, surv, v.reportId(), due));
        setting(w.t(), "reporting.recipient-codes-required", "1");
        refused("ORG_UNIT_NOT_MAPPED", () -> government.prepareFromMalariaReport(officer, g, m, v.reportId(), due));
        government.proposeOrgUnit(admin, new OrgUnitCommand(unit, "mock:accept", null, w.c1(), "HP_1", "basis:l")); government.decideOrgUnit(reviewer, unit, "APPROVE", "approval:u");
        var made = government.prepareFromMalariaReport(officer, g, m, v.reportId(), due);
        assertEquals("facility:" + w.f1(), made.orgUnitRef()); assertEquals("HP_1", made.externalOrgUnit()); assertEquals(v.reportId(), made.malariaReportId()); assertEquals(6L, made.values().getFirst().value());
        assertEquals(made, government.prepareFromMalariaReport(officer, g, m, v.reportId(), due), "a replay is the same report");
        government.validate(officer, g); cases(w, w.f1(), M1.atDay(3), 1);
        refused("MALARIA_REPORT_OUTDATED", () -> government.prepareFromMalariaReport(officer, UUID.randomUUID(), m, v.reportId(), due));
        prepare(w.nurse(), w.c1(), M1.toString()); refused("MALARIA_REPORT_NOT_REVIEWED", () -> government.prepareFromMalariaReport(officer, UUID.randomUUID(), m, v.reportId(), due));
        assertThrows(FoundationExceptions.Missing.class, () -> government.prepareFromMalariaReport(officer, UUID.randomUUID(), m, UUID.randomUUID(), due));
        assertThrows(FoundationExceptions.Denied.class, () -> government.prepareFromMalariaReport(w.national(), UUID.randomUUID(), m, v.reportId(), due));
    }
}

package com.opeshealth.medisentria.reporting;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.logistics.ColdChainService;
import com.opeshealth.medisentria.reporting.AreaDashboardService.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Cold chain, mortality, civil registration and immunisation on the facility, district and regional dashboards. Aggregates only, small counts withheld (a withheld row withholds the total),
 * and missing is never zero. Synthetic data only.
 */
class AreaDashboardSourcesIntegrationTest extends FoundationTestBase {
    @Autowired AreaDashboardService svc;
    @Autowired ColdChainService cold;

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
    private static FigureView fig(RowView r, String key) { return r.figures().stream().filter(f -> f.key().equals(key)).findFirst().orElseThrow(); }
    private static RowView row(View v, UUID facility) { return v.rows().stream().filter(r -> facility.toString().equals(r.facilityRef())).findFirst().orElseThrow(); }
    private static RowView named(View v, String name) { return v.rows().stream().filter(r -> name.equals(r.name())).findFirst().orElseThrow(); }

    // ---------- mortality and civil registration fixtures ----------
    /** An episode at a facility (through a linked case signal); with record, a mortality record whose current outcome is {@code outcome}. Returns the record id or null. */
    private UUID episode(UUID t, UUID facility, String outcome) {
        UUID signal = UUID.randomUUID(), ep = UUID.randomUUID(); String link = "pl-" + ep;
        adminSql("insert into case_signal(tenant_id,signal_id,facility_id,evidence_ref,source_version,patient_link,code_system,code_version,condition_code,event_time,ingested_by) values (?,?,?,?,?,?,'sys:syn','1','C1',now()-interval '2 days','fixture')", t, signal, facility, "ev-" + signal, "1", link);
        adminSql("insert into disease_episode(tenant_id,episode_id,patient_link,code_system,code_version,condition_code,opened_by) values (?,?,?,'sys:syn','1','C1','fixture')", t, ep, link);
        adminSql("insert into episode_signal_link(tenant_id,episode_id,signal_id,action,actor) values (?,?,?,'LINKED','fixture')", t, ep, signal);
        if (outcome == null) return null;
        UUID rec = UUID.randomUUID();
        adminSql("insert into mort_record(tenant_id,record_id,record_ref,episode_id,patient_link,recorded_by) values (?,?,?,?,?,'fixture')", t, rec, "MR-" + rec.toString().substring(0, 8), ep, link);
        adminSql("insert into mort_outcome(tenant_id,outcome_id,record_id,outcome,event_time,evidence_kind,evidence_ref,source_version,actor) values (?,?,?,?,now()-interval '1 day','FACILITY_DEATH_RECORD','ev:syn',1,'fixture')", t, UUID.randomUUID(), rec, outcome);
        return rec;
    }
    private UUID notice(UUID t, UUID facility, String type, UUID record, String state) {
        UUID n = UUID.randomUUID();
        adminSql("insert into civil_notice(tenant_id,notice_id,notice_ref,event_type,event_date,person_link,mortality_record_id,evidence_ref,recipient_ref,prepared_by,facility_ref) values (?,?,?,?,current_date,'pl-x',?,'ev:syn','rcp:syn','fixture',?)",
            t, n, "CN-" + n.toString().substring(0, 8), type, record, facility);
        if (state != null) adminSql("insert into civil_notice_event(tenant_id,notice_id,state,actor) values (?,?,?,'fixture')", t, n, state);
        return n;
    }

    @Test void mortalityAndCivilGapsAreCountedPerFacilityAndMissingIsNeverZero() { // T01
        World w = world();
        episode(w.tenant(), w.f1(), null); episode(w.tenant(), w.f1(), null); // two episodes with no outcome received
        UUID d1 = episode(w.tenant(), w.f1(), "DIED"), d2 = episode(w.tenant(), w.f1(), "DIED"); // two uncoded deaths
        episode(w.tenant(), w.f1(), "DISCHARGED_ALIVE");
        notice(w.tenant(), w.f1(), "DEATH", d1, "REGISTERED"); // d1 registered, d2 not
        notice(w.tenant(), w.f1(), "BIRTH", null, null); // a prepared notice
        notice(w.tenant(), w.f1(), "BIRTH", null, "REJECTED");
        episode(w.tenant(), w.f2(), "DIED"); // another facility's death: never visible to f1's person
        String a = subject("m1"), b = subject("m2"), none = subject("m3");
        grant(w.tenant(), a, "mortality_officer", "mortality_surveillance", "facility:" + w.f1());
        grant(w.tenant(), a, "civil_liaison", "civil_registration", "facility:" + w.f1());
        grant(w.tenant(), b, "mortality_officer", "mortality_surveillance", "facility:" + w.f3());
        grant(w.tenant(), b, "civil_liaison", "civil_registration", "facility:" + w.f3());
        grant(w.tenant(), none, "mortality_officer", "mortality_surveillance", "facility:" + w.f1());
        RowView r = svc.facility(principal(w.tenant(), a)).rows().getFirst();
        assertEquals(w.f1().toString(), r.facilityRef());
        assertEquals(2L, fig(r, "MORTALITY_OUTCOMES_MISSING").value());
        assertEquals(2L, fig(r, "MORTALITY_DEATHS_UNCODED").value());
        assertEquals(1L, fig(r, "CIVIL_NOTICES_PENDING").value());
        assertEquals(1L, fig(r, "CIVIL_NOTICES_REJECTED").value());
        assertEquals(1L, fig(r, "CIVIL_DEATHS_NOT_REGISTERED").value());
        // a facility with grants but no data: unknown, never zero
        RowView empty = svc.facility(principal(w.tenant(), b)).rows().getFirst();
        for (String k : List.of("MORTALITY_OUTCOMES_MISSING", "MORTALITY_DEATHS_UNCODED", "CIVIL_NOTICES_PENDING", "CIVIL_NOTICES_REJECTED", "CIVIL_DEATHS_NOT_REGISTERED")) {
            assertEquals("NO_DATA", fig(empty, k).status(), k); assertNull(fig(empty, k).value(), k);
        }
        // a source the person may not read is not available, never zero
        RowView partial = svc.facility(principal(w.tenant(), none)).rows().getFirst();
        assertEquals("OK", fig(partial, "MORTALITY_OUTCOMES_MISSING").status());
        assertEquals("NOT_PERMITTED", fig(partial, "CIVIL_NOTICES_PENDING").status());
        assertEquals("NOT_PERMITTED", fig(partial, "COLD_EXCURSIONS_OPEN").status());
    }

    @Test void districtRollupSuppressesSmallMortalityCountsAndWithholdsTheTotal() { // T02
        World w = world();
        for (int i = 0; i < 6; i++) episode(w.tenant(), w.f1(), null); // 6 missing at f1
        for (int i = 0; i < 3; i++) episode(w.tenant(), w.f2(), null); // 3 missing at f2: small
        episode(w.tenant(), w.f3(), null); // another district: never counted
        String o = subject("dd");
        grant(w.tenant(), o, "district_data_officer", "area_dashboard", "area:" + w.d1());
        View v = svc.district(principal(w.tenant(), o), null);
        assertEquals(6L, fig(row(v, w.f1()), "MORTALITY_OUTCOMES_MISSING").value());
        assertEquals("SUPPRESSED", fig(row(v, w.f2()), "MORTALITY_OUTCOMES_MISSING").status());
        FigureView total = fig(v.total(), "MORTALITY_OUTCOMES_MISSING");
        assertNull(total.value(), "9 next to a visible 6 would reveal the 3"); assertEquals("LINKED", total.status());
        assertEquals("NO_DATA", fig(v.total(), "CIVIL_NOTICES_PENDING").status(), "no notices anywhere is unknown, not zero");
        assertEquals("NO_DATA", fig(v.total(), "COLD_EXCURSIONS_OPEN").status());
    }

    // ---------- cold chain ----------
    @Test void coldChainExcursionsAppearOnlyAtTheLinkedFacility() { // T03
        World w = world();
        String off = subject("off"), own = subject("own"), rev = subject("rev"), person = subject("cf"), other = subject("cg");
        grant(w.tenant(), off, "cold_chain_officer", "cold_chain_monitoring"); grant(w.tenant(), own, "stock_owner", "cold_chain_monitoring"); grant(w.tenant(), rev, "government_reviewer", "cold_chain_monitoring");
        grant(w.tenant(), person, "cold_chain_officer", "cold_chain_monitoring", "facility:" + w.f1());
        grant(w.tenant(), other, "cold_chain_officer", "cold_chain_monitoring", "facility:" + w.f2());
        var po = principal(w.tenant(), off);
        cold.registerSensor(po, "S-1", "store-1");
        cold.recordCalibration(po, UUID.randomUUID(), "S-1", "cal:s1", LocalDate.now(ZoneOffset.UTC).minusDays(2), LocalDate.now(ZoneOffset.UTC).plusDays(30));
        cold.registerLot(principal(w.tenant(), own), UUID.randomUUID(), "LOT-1", "VAC-A", "store-1");
        UUID pol = UUID.randomUUID();
        cold.proposePolicy(po, pol, "VAC-A", "v1", new BigDecimal("2"), new BigDecimal("8"), 0);
        cold.decidePolicy(principal(w.tenant(), rev), pol, "APPROVE", "approval:p");
        cold.ingest(po, UUID.randomUUID(), "S-1", "LOT-1", new BigDecimal("12"), "CEL", Instant.now().minus(3, ChronoUnit.MINUTES));
        // no governed link yet: the facility person sees "no data", never zero
        assertEquals("NO_DATA", fig(svc.facility(principal(w.tenant(), person)).rows().getFirst(), "COLD_EXCURSIONS_OPEN").status());
        UUID link = UUID.randomUUID();
        cold.proposeLink(po, link, "store-1", w.f1());
        assertEquals("NO_DATA", fig(svc.facility(principal(w.tenant(), person)).rows().getFirst(), "COLD_EXCURSIONS_OPEN").status(), "an unapproved link changes nothing");
        cold.decideLink(principal(w.tenant(), rev), link, "APPROVE", "approval:l");
        RowView mine = svc.facility(principal(w.tenant(), person)).rows().getFirst();
        assertEquals(1L, fig(mine, "COLD_EXCURSIONS_OPEN").value()); assertEquals(0L, fig(mine, "COLD_QUARANTINES_OPEN").value());
        assertEquals("NO_DATA", fig(svc.facility(principal(w.tenant(), other)).rows().getFirst(), "COLD_EXCURSIONS_OPEN").status(), "another facility never sees it");
        // the district officer sees it on the right facility only, through the roll-up
        String d = subject("dd");
        grant(w.tenant(), d, "district_data_officer", "area_dashboard", "area:" + w.d1());
        View v = svc.district(principal(w.tenant(), d), null);
        assertEquals("NO_DATA", fig(row(v, w.f2()), "COLD_EXCURSIONS_OPEN").status());
        FigureView f1 = fig(row(v, w.f1()), "COLD_EXCURSIONS_OPEN");
        assertEquals("SUPPRESSED", f1.status(), "a single open excursion is a small count in a roll-up"); assertNull(f1.value());
        assertEquals("SUPPRESSED", fig(v.total(), "COLD_EXCURSIONS_OPEN").status(), "the total of one is itself small");
        // the other district never sees facility 1's excursion
        String d2 = subject("d2");
        grant(w.tenant(), d2, "district_data_officer", "area_dashboard", "area:" + w.d2());
        assertEquals("NO_DATA", fig(svc.district(principal(w.tenant(), d2), null).total(), "COLD_EXCURSIONS_OPEN").status());
    }

    // ---------- immunisation ----------
    private UUID schedule(UUID t) {
        UUID s = UUID.randomUUID();
        adminSql("insert into imm_schedule(tenant_id,schedule_id,name,version_label,proposed_by) values (?,?,'Synthetic schedule',?,'fixture')", t, s, "v-" + s.toString().substring(0, 6));
        for (Object[] d : new Object[][] { {"BCG", 1}, {"PENTA", 1}, {"PENTA", 2}, {"PENTA", 3} })
            adminSql("insert into imm_schedule_dose(tenant_id,schedule_id,vaccine_code,dose_number,min_age_days,min_interval_days,due_days,overdue_grace_days) values (?,?,?,?,0,0,30,30)", t, s, d[0], d[1]);
        adminSql("insert into imm_schedule_event(tenant_id,schedule_id,state,actor,approval_ref) values (?,?,'APPROVED','fixture','fixture:approval')", t, s);
        return s;
    }
    /** n doses of a vaccine dose number at a facility reference (one new person each), administered this year. */
    private void doses(UUID t, UUID sch, String facilityRef, String vaccine, int number, int n, boolean voided) {
        for (int i = 0; i < n; i++) {
            UUID person = UUID.randomUUID(), dose = UUID.randomUUID();
            adminSql("insert into imm_person(tenant_id,person_id,family_name,given_name,birth_date,gender,family_key,created_by) values (?,?,'Syn','Child',current_date-200,'female','SYN','fixture')", t, person);
            adminSql("insert into imm_dose(tenant_id,dose_id,person_id,schedule_id,vaccine_code,dose_number,administered_at,facility_ref,source,evidence_ref,recorded_by) values (?,?,?,?,?,?,now()-interval '1 day',?,'ADMINISTERED','ev:syn','fixture')", t, dose, person, sch, vaccine, number, facilityRef);
            if (voided) adminSql("insert into imm_dose_void(tenant_id,dose_id,reason_code,actor) values (?,?,'ENTRY_ERROR','fixture')", t, dose);
        }
    }
    private void denominator(UUID t, String area, long population) {
        UUID v = UUID.randomUUID();
        adminSql("insert into pop_version(tenant_id,version_id,reference_year,kind,source,method,confidence_level,content_hash,line_count,created_by) values (?,?,?,'ESTIMATE','census:syn','method:syn',95,repeat('b',64),1,'fixture')", t, v, LocalDate.now(ZoneOffset.UTC).getYear());
        adminSql("insert into pop_line(tenant_id,version_id,area_code,age_band,sex,population,ci_lower,ci_upper) values (?,?,?,'0-4','all',?,?,?)", t, v, area, population, population - 10, population + 10);
        adminSql("insert into pop_event(tenant_id,version_id,state,approval_ref,actor) values (?,?,'APPROVED','fixture:approval','fixture')", t, v);
    }

    @Test void immunisationCoverageNeedsAnApprovedDenominatorAndDropoutNeedsOnlyCounts() { // T04
        World w = world();
        UUID s = schedule(w.tenant());
        doses(w.tenant(), s, w.f1().toString(), "PENTA", 1, 12, false);
        doses(w.tenant(), s, "facility:" + w.f1(), "PENTA", 3, 6, false); // both reference forms count
        doses(w.tenant(), s, w.f1().toString(), "PENTA", 3, 4, true); // voided doses never count
        doses(w.tenant(), s, w.f2().toString(), "PENTA", 1, 9, false);
        doses(w.tenant(), s, w.f2().toString(), "PENTA", 3, 9, false);
        doses(w.tenant(), s, "not-a-facility", "PENTA", 1, 50, false); // no facility: belongs to no roll-up
        doses(w.tenant(), s, w.f1().toString(), "BCG", 1, 30, false); // not the tracer vaccine
        denominator(w.tenant(), w.d1(), 200);
        String o = subject("dd");
        grant(w.tenant(), o, "district_data_officer", "area_dashboard", "area:" + w.d1());
        View v = svc.district(principal(w.tenant(), o), null);
        assertEquals("PENTA", v.tracerVaccine()); assertEquals(LocalDate.now(ZoneOffset.UTC).getYear(), v.coverageYear());
        RowView a = row(v, w.f1());
        assertEquals("NO_DENOMINATOR", fig(a, "IMM_FIRST_DOSE_COVERAGE").status(), "a facility has no catchment denominator"); assertNull(fig(a, "IMM_FIRST_DOSE_COVERAGE").value());
        assertEquals(500L, fig(a, "IMM_DROPOUT").value(), "(12 - 6) / 12 = 50.0 percent");
        assertEquals(0L, fig(row(v, w.f2()), "IMM_DROPOUT").value());
        assertEquals("OK", fig(row(v, w.f2()), "IMM_DROPOUT").status());
        assertEquals(105L, fig(v.total(), "IMM_FIRST_DOSE_COVERAGE").value(), "21 of 200 = 10.5 percent");
        assertEquals(75L, fig(v.total(), "IMM_LAST_DOSE_COVERAGE").value(), "15 of 200");
        assertEquals(286L, fig(v.total(), "IMM_DROPOUT").value(), "(21 - 15) / 21");
        // a facility person sees their own facility: dropout from counts, coverage has no denominator, nothing from the neighbour
        String p = subject("fi");
        grant(w.tenant(), p, "vaccinator", "immunisation_programme", "facility:" + w.f1());
        RowView mine = svc.facility(principal(w.tenant(), p)).rows().getFirst();
        assertEquals(500L, fig(mine, "IMM_DROPOUT").value()); assertEquals("NO_DENOMINATOR", fig(mine, "IMM_LAST_DOSE_COVERAGE").status());
        String q = subject("fj");
        grant(w.tenant(), q, "vaccinator", "immunisation_programme", "facility:" + w.f3());
        assertEquals("NO_DATA", fig(svc.facility(principal(w.tenant(), q)).rows().getFirst(), "IMM_DROPOUT").status(), "no dose recorded at that facility: unknown, never zero");
    }

    @Test void regionalCoverageUsesDistrictDenominatorsAndWithholdsSmallCounts() { // T05
        World w = world();
        UUID s = schedule(w.tenant());
        doses(w.tenant(), s, w.f1().toString(), "PENTA", 1, 20, false); doses(w.tenant(), s, w.f1().toString(), "PENTA", 3, 10, false);
        doses(w.tenant(), s, w.f3().toString(), "PENTA", 1, 3, false); doses(w.tenant(), s, w.f3().toString(), "PENTA", 3, 3, false); // small in district 2
        doses(w.tenant(), s, w.f4().toString(), "PENTA", 1, 8, false); doses(w.tenant(), s, w.f4().toString(), "PENTA", 3, 8, false);
        denominator(w.tenant(), w.d1(), 400);
        String o = subject("rg");
        grant(w.tenant(), o, "regional_data_officer", "area_dashboard", "area:" + w.r1());
        View v = svc.region(principal(w.tenant(), o), null);
        RowView d1 = named(v, "Name " + w.d1()), d2 = named(v, "Name " + w.d2());
        assertEquals(50L, fig(d1, "IMM_FIRST_DOSE_COVERAGE").value(), "20 of 400 = 5.0 percent");
        assertEquals("SUPPRESSED", fig(d2, "IMM_FIRST_DOSE_COVERAGE").status());
        assertEquals("SUPPRESSED", fig(d2, "IMM_DROPOUT").status());
        assertEquals("LINKED", fig(v.total(), "IMM_FIRST_DOSE_COVERAGE").status(), "a withheld row withholds the total");
        assertEquals("LINKED", fig(v.total(), "IMM_DROPOUT").status());
        // the other region has doses but no approved denominator anywhere: say so, never zero
        String o2 = subject("r2");
        grant(w.tenant(), o2, "regional_data_officer", "area_dashboard", "area:" + w.r2());
        View v2 = svc.region(principal(w.tenant(), o2), null);
        assertNull(v2.coverageYear());
        assertEquals("NO_DENOMINATOR", fig(named(v2, "Name " + w.d3()), "IMM_FIRST_DOSE_COVERAGE").status());
        assertEquals("NO_DENOMINATOR", fig(v2.total(), "IMM_LAST_DOSE_COVERAGE").status());
        assertEquals(0L, fig(v2.total(), "IMM_DROPOUT").value());
    }

    @Test void noApprovedScheduleMeansNoImmunisationFigures() { // T06
        World w = world();
        doses(w.tenant(), schedule(w.tenant()), w.f1().toString(), "PENTA", 1, 12, false);
        adminSql("insert into imm_schedule_event(tenant_id,schedule_id,state,actor,approval_ref) select tenant_id,schedule_id,'REJECTED','fixture','fixture:approval' from imm_schedule where tenant_id=?", w.tenant());
        String o = subject("dd");
        grant(w.tenant(), o, "district_data_officer", "area_dashboard", "area:" + w.d1());
        View v = svc.district(principal(w.tenant(), o), null);
        assertNull(v.tracerVaccine());
        assertEquals("NO_DATA", fig(v.total(), "IMM_DROPOUT").status());
    }

    @Test void theTracerIsTheVaccineWithTheMostScheduledDosesEvenWithGapsInDoseNumbers() { // T07
        World w = world();
        UUID s = UUID.randomUUID();
        adminSql("insert into imm_schedule(tenant_id,schedule_id,name,version_label,proposed_by) values (?,?,'Synthetic gappy schedule',?,'fixture')", w.tenant(), s, "v-" + s.toString().substring(0, 6));
        for (Object[] d : new Object[][] { {"AAA", 1}, {"AAA", 2}, {"AAA", 3}, {"BBB", 1}, {"BBB", 4} })
            adminSql("insert into imm_schedule_dose(tenant_id,schedule_id,vaccine_code,dose_number,min_age_days,min_interval_days,due_days,overdue_grace_days) values (?,?,?,?,0,0,30,30)", w.tenant(), s, d[0], d[1]);
        adminSql("insert into imm_schedule_event(tenant_id,schedule_id,state,actor,approval_ref) values (?,?,'APPROVED','fixture','fixture:approval')", w.tenant(), s);
        doses(w.tenant(), s, w.f1().toString(), "AAA", 1, 10, false); doses(w.tenant(), s, w.f1().toString(), "AAA", 3, 5, false);
        doses(w.tenant(), s, w.f1().toString(), "BBB", 1, 40, false); doses(w.tenant(), s, w.f1().toString(), "BBB", 4, 40, false);
        String p = subject("fi");
        grant(w.tenant(), p, "vaccinator", "immunisation_programme", "facility:" + w.f1());
        View v = svc.facility(principal(w.tenant(), p));
        assertEquals("AAA", v.tracerVaccine(), "three scheduled doses beat two, although BBB has the highest dose number");
        assertEquals(500L, fig(v.rows().getFirst(), "IMM_DROPOUT").value(), "(10 - 5) / 10 uses AAA dose 1 and its last dose 3");
    }
}

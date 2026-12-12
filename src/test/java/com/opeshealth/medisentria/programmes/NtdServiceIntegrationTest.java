package com.opeshealth.medisentria.programmes;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.reporting.PackService;
import com.opeshealth.medisentria.reporting.PackService.*;
import com.opeshealth.medisentria.surveillance.EpisodeService;
import com.opeshealth.medisentria.surveillance.EpisodeService.AttachCommand;
import com.opeshealth.medisentria.surveillance.SurveillanceService;
import com.opeshealth.medisentria.surveillance.SurveillanceService.*;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * MS-17-T01..T03 against PostgreSQL, through the real shared engines: case policy (surveillance), programme package (PackService), episodes and population denominators.
 * Workflow, form and code set approvals and the population version are privileged fixtures standing in for their own modules' flows. Synthetic data only.
 */
class NtdServiceIntegrationTest extends FoundationTestBase {
    @Autowired SurveillanceService svc;
    @Autowired EpisodeService episodes;
    @Autowired PackService packs;
    @Autowired NtdService ntd;
    static final String SYSTEM = "ICD-10-WHO", VERSION = "2019", CODE = "B74";

    private record Ctx(UUID tenant, String gov1, String gov2, String officer, String district, String steward, String clinical, String ntdOfficer, String manager, UUID policy, UUID pack) {
        Principal as(String who) { return principal(tenant, who); }
    }

    private UUID pack(UUID t, String steward, String clinical, String gov, UUID policy, String programme, String version, boolean activate) {
        UUID wf = UUID.randomUUID(), fm = UUID.randomUUID(), rel = UUID.randomUUID();
        adminSql("insert into wf_definition(tenant_id,def_id,workflow_key,version,proposed_by) values (?,?,?,1,'fixture')", t, wf, "wf" + wf.toString().substring(0, 8));
        adminSql("insert into wf_definition_event(tenant_id,def_id,state,approval_ref,actor) values (?,?,'APPROVED','approval:wf','fixture-approver')", t, wf);
        adminSql("insert into fm_form(tenant_id,form_id,form_key,version,proposed_by) values (?,?,?,1,'fixture')", t, fm, "form" + fm.toString().substring(0, 8));
        adminSql("insert into fm_form_event(tenant_id,form_id,state,approval_ref,actor) values (?,?,'APPROVED','approval:form','fixture-approver')", t, fm);
        String system = "urn:syn:codes:" + rel.toString().substring(0, 8);
        adminSql("insert into terminology_release(tenant_id,release_id,system_uri,version,edition,source_licence,content_sha256,imported_by) values (?,?,?,'1','SYN','synthetic',?,'fixture')", t, rel, system, "a".repeat(64));
        adminSql("insert into terminology_active(tenant_id,system_uri,release_id,action,approval_ref,content_sha256,actor) values (?,?,?,'PUBLISH','approval:ts',?,'fixture-approver')", t, system, rel, "a".repeat(64));
        UUID id = UUID.randomUUID();
        packs.draft(principal(t, steward), new DraftCommand(id, programme, version, "SYNTHETIC", policy, wf, fm, rel, "report-policy:ntd-annual",
            List.of(new FixtureDef("f1", "Filariasis notified in time", SYSTEM, VERSION, CODE, 12, true, true), new FixtureDef("f2", "Other condition", SYSTEM, VERSION, "A00", null, false, null))));
        packs.runFixtures(principal(t, steward), id, UUID.randomUUID());
        packs.clinicalSignOff(principal(t, clinical), id, "approval:clinical:" + version);
        packs.authorityApproval(principal(t, gov), id, "approval:authority:" + version);
        if (activate) packs.activate(principal(t, steward), id, "approval:activate:" + version, LocalDate.now());
        return id;
    }

    private Ctx ctx() {
        UUID t = UUID.randomUUID();
        String g1 = subject("gov1"), g2 = subject("gov2"), off = subject("off"), dis = subject("dis"), stew = subject("stew"), cli = subject("cli"), no = subject("ntd"), mgr = subject("mgr");
        grant(t, g1, "government_reviewer", "disease_surveillance"); grant(t, g2, "government_reviewer", "disease_surveillance");
        grant(t, off, "surveillance_officer", "disease_surveillance"); grant(t, dis, "district_officer", "disease_surveillance");
        grant(t, stew, "programme_steward", "programme_definitions"); grant(t, cli, "clinical_reviewer", "programme_definitions"); grant(t, g2, "government_reviewer", "programme_definitions");
        grant(t, no, "ntd_officer", "ntd_programme"); grant(t, mgr, "campaign_manager", "ntd_programme");
        UUID pol = UUID.randomUUID();
        svc.proposePolicy(principal(t, g1), new PolicyCommand(pol, SYSTEM, VERSION, CODE, 24, "basis", 30));
        svc.decidePolicy(principal(t, g2), pol, "APPROVE", "approval:syn");
        UUID pk = pack(t, stew, cli, g2, pol, "lymphatic-filariasis", "v1", true);
        return new Ctx(t, g1, g2, off, dis, stew, cli, no, mgr, pol, pk);
    }

    private UUID episode(Ctx c, String link, String classification, String code) {
        var s = svc.ingest(c.as(c.officer()), new IngestCommand(UUID.randomUUID(), "evidence:" + UUID.randomUUID(), "v1", link, SYSTEM, VERSION, code, Instant.now().minus(Duration.ofDays(2))));
        var k = svc.classify(c.as(c.district()), s.signalId(), classification);
        return episodes.attach(c.as(c.district()), new AttachCommand(UUID.randomUUID(), k.signalId(), null)).episodeId();
    }

    private void denominator(UUID t, String area, long population, int year) {
        UUID v = UUID.randomUUID();
        adminSql("insert into pop_version(tenant_id,version_id,reference_year,kind,source,method,confidence_level,content_hash,line_count,created_by) values (?,?,?,'ESTIMATE','census:synthetic','synthetic',95,?,1,'fixture')", t, v, year, "b".repeat(64));
        adminSql("insert into pop_line(tenant_id,version_id,area_code,age_band,sex,population,ci_lower,ci_upper) values (?,?,?,'all','all',?,?,?)", t, v, area, population, population - 10, population + 10);
        adminSql("insert into pop_event(tenant_id,version_id,state,approval_ref,actor) values (?,?,'APPROVED','approval:pop','fixture-approver')", t, v);
    }

    @Test void activateOnlyAnActivePackageThenRegisterCohortsAndConfirmedCases() { // MS-17-T01
        Ctx c = ctx(); int year = LocalDate.now().getYear() - 1;
        assertTrue(ntd.activatable(c.as(c.ntdOfficer())).stream().anyMatch(o -> o.packId().equals(c.pack())));
        UUID prog = UUID.randomUUID();
        var v = ntd.activate(c.as(c.ntdOfficer()), prog, c.pack(), "ntd-indicators-2026.1");
        assertEquals("ACTIVE", v.status()); assertEquals(CODE, v.conditionCode()); assertEquals("lymphatic-filariasis", v.programmeRef()); assertEquals("v1", v.packVersion());
        assertEquals(v, ntd.activate(c.as(c.ntdOfficer()), prog, c.pack(), "ntd-indicators-2026.1"), "identical replay changes nothing");
        assertThrows(FoundationExceptions.Conflict.class, () -> ntd.activate(c.as(c.ntdOfficer()), prog, c.pack(), "other-version"));
        assertThrows(FoundationExceptions.Conflict.class, () -> ntd.activate(c.as(c.ntdOfficer()), UUID.randomUUID(), c.pack(), "ntd-indicators-2026.1"), "one programme per package");
        // A package that is approved but not active cannot be activated here.
        UUID approvedOnly = pack(c.tenant(), c.steward(), c.clinical(), c.gov2(), c.policy(), "onchocerciasis", "v1", false);
        assertThrows(FoundationExceptions.Rejected.class, () -> ntd.activate(c.as(c.ntdOfficer()), UUID.randomUUID(), approvedOnly, "ntd-indicators-2026.1"));
        assertEquals(1, denials(c.tenant(), "PACK_NOT_ACTIVE"));
        // Cohorts.
        UUID mda = UUID.randomUUID(), cases = UUID.randomUUID();
        ntd.registerCohort(c.as(c.manager()), prog, mda, "INTERVENTION", "mda:round-1:district-a", "DIST-A", "all", "all", year);
        var withCases = ntd.registerCohort(c.as(c.ntdOfficer()), prog, cases, "CASE", "cases:district-a", null, null, null, null);
        assertEquals(2, withCases.cohorts().size());
        assertEquals(withCases, ntd.registerCohort(c.as(c.ntdOfficer()), prog, cases, "CASE", "cases:district-a", null, null, null, null));
        assertThrows(FoundationExceptions.Conflict.class, () -> ntd.registerCohort(c.as(c.ntdOfficer()), prog, cases, "CASE", "cases:other", null, null, null, null));
        assertThrows(IllegalArgumentException.class, () -> ntd.registerCohort(c.as(c.manager()), prog, UUID.randomUUID(), "INTERVENTION", "mda:x", "DIST-A", null, "all", year), "intervention needs a population cell");
        // Cases: only confirmed episodes of the package's exact condition.
        UUID confirmed = episode(c, "link:n1", "CONFIRMED", CODE);
        assertEquals(1, ntd.eligible(c.as(c.ntdOfficer()), prog).size());
        UUID caseId = UUID.randomUUID();
        var linked = ntd.linkCase(c.as(c.ntdOfficer()), prog, cases, caseId, confirmed);
        assertTrue(linked.cohorts().stream().filter(x -> x.cohortId().equals(cases)).findFirst().orElseThrow().cases().getFirst().stillConfirmed());
        assertEquals(linked, ntd.linkCase(c.as(c.ntdOfficer()), prog, cases, caseId, confirmed));
        assertTrue(ntd.eligible(c.as(c.ntdOfficer()), prog).isEmpty());
        assertThrows(FoundationExceptions.Conflict.class, () -> ntd.linkCase(c.as(c.ntdOfficer()), prog, cases, UUID.randomUUID(), confirmed));
        UUID suspected = episode(c, "link:n2", "SUSPECTED", CODE);
        assertThrows(FoundationExceptions.Rejected.class, () -> ntd.linkCase(c.as(c.ntdOfficer()), prog, cases, UUID.randomUUID(), suspected));
        assertEquals(1, denials(c.tenant(), "EPISODE_NOT_CONFIRMED"));
        UUID otherCode = UUID.randomUUID();
        UUID pol2 = UUID.randomUUID(); svc.proposePolicy(c.as(c.gov1()), new PolicyCommand(pol2, SYSTEM, VERSION, "B65", 24, "basis", 30)); svc.decidePolicy(c.as(c.gov2()), pol2, "APPROVE", "approval:syn");
        UUID schisto = episode(c, "link:n3", "CONFIRMED", "B65");
        assertThrows(FoundationExceptions.Rejected.class, () -> ntd.linkCase(c.as(c.ntdOfficer()), prog, cases, otherCode, schisto));
        assertEquals(1, denials(c.tenant(), "CONDITION_MISMATCH"));
        assertThrows(FoundationExceptions.Rejected.class, () -> ntd.linkCase(c.as(c.ntdOfficer()), prog, mda, UUID.randomUUID(), confirmed));
        assertEquals(1, denials(c.tenant(), "NOT_A_CASE_COHORT"));
    }

    @Test void eventsNeedIndependentVerificationAndStopWhenThePackageIsRetired() { // MS-17-T02
        Ctx c = ctx(); int year = LocalDate.now().getYear() - 1;
        UUID prog = UUID.randomUUID(); ntd.activate(c.as(c.ntdOfficer()), prog, c.pack(), "ntd-2026.1");
        UUID mda = UUID.randomUUID(); ntd.registerCohort(c.as(c.manager()), prog, mda, "INTERVENTION", "mda:r1", "DIST-B", "all", "all", year);
        LocalDate day = LocalDate.now().minusDays(1);
        UUID ev = UUID.randomUUID();
        var v = ntd.recordEvent(c.as(c.manager()), prog, mda, ev, "TREATED", 800, "evidence:tally-1", day);
        assertEquals(1, v.cohorts().getFirst().events().size()); assertNull(v.cohorts().getFirst().events().getFirst().review());
        assertEquals(v, ntd.recordEvent(c.as(c.manager()), prog, mda, ev, "TREATED", 800, "evidence:tally-1", day));
        assertThrows(FoundationExceptions.Conflict.class, () -> ntd.recordEvent(c.as(c.manager()), prog, mda, ev, "TREATED", 900, "evidence:tally-1", day));
        assertThrows(IllegalArgumentException.class, () -> ntd.recordEvent(c.as(c.manager()), prog, mda, UUID.randomUUID(), "TREATED", -1, "evidence:x", day));
        assertThrows(FoundationExceptions.Rejected.class, () -> ntd.recordEvent(c.as(c.manager()), prog, mda, UUID.randomUUID(), "DISABILITY_CARE", 3, "evidence:x", day));
        assertEquals(1, denials(c.tenant(), "EVENT_KIND_NOT_FOR_COHORT"));
        assertThrows(FoundationExceptions.Rejected.class, () -> ntd.recordEvent(c.as(c.manager()), prog, mda, UUID.randomUUID(), "TREATED", 3, "evidence:x", LocalDate.now().plusDays(5)));
        assertEquals(1, denials(c.tenant(), "FUTURE_DATE"));
        assertEquals(0, adminCount("select count(*) from information_schema.columns where table_name like 'ntd_%' and column_name ~ '(dose|dosage|mg)'"), "no dose field can exist");
        assertThrows(Exception.class, () -> adminSql("update ntd_event set people_count=1 where tenant_id=?", c.tenant()), "events cannot be altered");
        // Verification: campaign managers cannot verify, and the recorder never verifies their own event.
        assertThrows(FoundationExceptions.Denied.class, () -> ntd.reviewEvent(c.as(c.manager()), prog, ev, UUID.randomUUID(), "VERIFY", "TALLY_CHECKED"));
        UUID own = UUID.randomUUID(); ntd.recordEvent(c.as(c.ntdOfficer()), prog, mda, own, "SCREENED", 900, "evidence:tally-2", day);
        assertThrows(FoundationExceptions.Rejected.class, () -> ntd.reviewEvent(c.as(c.ntdOfficer()), prog, own, UUID.randomUUID(), "VERIFY", "TALLY_CHECKED"));
        assertEquals(1, denials(c.tenant(), "SELF_VERIFICATION"));
        UUID rid = UUID.randomUUID();
        var verified = ntd.reviewEvent(c.as(c.ntdOfficer()), prog, ev, rid, "VERIFY", "TALLY_CHECKED");
        assertEquals("VERIFIED", verified.cohorts().getFirst().events().getFirst().review()); assertEquals(800, verified.cohorts().getFirst().verifiedTreated());
        assertEquals(verified, ntd.reviewEvent(c.as(c.ntdOfficer()), prog, ev, rid, "VERIFY", "TALLY_CHECKED"));
        assertThrows(FoundationExceptions.Conflict.class, () -> ntd.reviewEvent(c.as(c.ntdOfficer()), prog, ev, UUID.randomUUID(), "REJECT", "DUPLICATE_TALLY"));
        // Once the package is retired, the programme on it stops accepting work.
        packs.retire(c.as(c.gov2()), c.pack(), "approval:retire", LocalDate.now());
        assertEquals("PACK_NOT_IN_FORCE", ntd.detail(c.as(c.manager()), prog).status());
        assertThrows(FoundationExceptions.Rejected.class, () -> ntd.recordEvent(c.as(c.manager()), prog, mda, UUID.randomUUID(), "TREATED", 5, "evidence:late", day));
        assertEquals(1, denials(c.tenant(), "PACK_NOT_IN_FORCE"));
    }

    @Test void coverageUsesApprovedDenominatorsAndVerifiedEventsOnlyAndTenantsAreIsolated() { // MS-17-T03
        Ctx a = ctx(), b = ctx(); int year = LocalDate.now().getYear() - 1;
        denominator(a.tenant(), "DIST-C", 1000, year);
        UUID prog = UUID.randomUUID(); ntd.activate(a.as(a.ntdOfficer()), prog, a.pack(), "ntd-2026.1");
        UUID withDen = UUID.randomUUID(), noDen = UUID.randomUUID(), cases = UUID.randomUUID();
        ntd.registerCohort(a.as(a.manager()), prog, withDen, "INTERVENTION", "mda:c", "DIST-C", "all", "all", year);
        ntd.registerCohort(a.as(a.manager()), prog, noDen, "INTERVENTION", "mda:d", "DIST-D", "all", "all", year);
        ntd.registerCohort(a.as(a.ntdOfficer()), prog, cases, "CASE", "cases:c", null, null, null, null);
        ntd.linkCase(a.as(a.ntdOfficer()), prog, cases, UUID.randomUUID(), episode(a, "link:c1", "CONFIRMED", CODE));
        LocalDate day = LocalDate.now().minusDays(2);
        UUID e1 = UUID.randomUUID(), e2 = UUID.randomUUID(), e3 = UUID.randomUUID(), e4 = UUID.randomUUID();
        ntd.recordEvent(a.as(a.manager()), prog, withDen, e1, "TREATED", 600, "evidence:c1", day);
        ntd.recordEvent(a.as(a.manager()), prog, withDen, e2, "TREATED", 300, "evidence:c2", day); // left unverified
        ntd.recordEvent(a.as(a.manager()), prog, withDen, e3, "TREATED", 50, "evidence:c3", day);
        ntd.recordEvent(a.as(a.manager()), prog, noDen, e4, "TREATED", 400, "evidence:d1", day);
        ntd.reviewEvent(a.as(a.ntdOfficer()), prog, e1, UUID.randomUUID(), "VERIFY", "TALLY_CHECKED");
        ntd.reviewEvent(a.as(a.ntdOfficer()), prog, e3, UUID.randomUUID(), "REJECT", "DUPLICATE_TALLY");
        ntd.reviewEvent(a.as(a.ntdOfficer()), prog, e4, UUID.randomUUID(), "VERIFY", "TALLY_CHECKED");
        var detail = ntd.detail(a.as(a.manager()), prog);
        var c = detail.cohorts().stream().filter(x -> x.cohortId().equals(withDen)).findFirst().orElseThrow();
        assertEquals(1000L, c.approvedDenominator()); assertEquals("60.0", c.coveragePercent());
        var d = detail.cohorts().stream().filter(x -> x.cohortId().equals(noDen)).findFirst().orElseThrow();
        assertNull(d.approvedDenominator()); assertNull(d.coveragePercent(), "missing is never zero");
        var row = ntd.report(a.as(a.manager())).programmes().getFirst();
        assertEquals(1, row.confirmedCases(), "confirmed cases come from the episode engine, not from treatment counts");
        assertEquals(1000L, row.verifiedTreated()); assertEquals(1, row.unverifiedEvents()); assertEquals(1, row.rejectedEvents());
        assertEquals(1, row.cohortsWithoutApprovedDenominator()); assertEquals(1000L, row.approvedDenominator()); assertEquals("60.0", row.coveragePercent());
        assertTrue(ntd.report(a.as(a.manager())).sourceWatermark() > 0);
        String csv = ntd.exportCsv(a.as(a.manager()));
        assertTrue(csv.startsWith("programmeRef,packVersion,conditionCode,")); assertEquals(2, csv.split("\r\n").length);
        assertTrue(csv.contains(",1,0,") && csv.contains(",1000,1,1,1000,60.0,"), csv);
        // Tenant isolation and role denial.
        assertTrue(ntd.list(b.as(b.ntdOfficer())).isEmpty());
        assertThrows(FoundationExceptions.Missing.class, () -> ntd.detail(b.as(b.ntdOfficer()), prog));
        assertThrows(FoundationExceptions.Missing.class, () -> ntd.recordEvent(b.as(b.manager()), prog, withDen, UUID.randomUUID(), "TREATED", 1, "evidence:x", day));
        assertThrows(FoundationExceptions.Denied.class, () -> ntd.list(a.as(a.officer())), "surveillance roles do not open programme records");
        assertThrows(FoundationExceptions.Denied.class, () -> ntd.activate(a.as(a.manager()), UUID.randomUUID(), a.pack(), "x1"), "only an officer activates");
    }

    /** A registered synthetic facility (privileged fixture standing in for the CORE-03 registry flow). */
    private String facility(UUID t) {
        UUID f = UUID.randomUUID();
        adminSql("insert into facility_submission(tenant_id,facility_ref,revision,official_code,authority_ref,registry_basis,licence_ref,licence_expiry,geography_code,representative_ref,submitted_by)"
            + " values (?,?,1,?,'authority:syn','LICENSED','licence:syn',current_date+365,'GEO-SYN','rep:syn','fixture')", t, f, "SYN-" + f.toString().substring(0, 8));
        return "facility:" + f;
    }

    @Test void facilityScopedStaffSeeOnlyCohortsAtTheirFacility() { // MS-17 gap closure: facility scope
        Ctx c = ctx(); int year = LocalDate.now().getYear() - 1;
        String a = facility(c.tenant()), b = facility(c.tenant());
        String mgrA = subject("mgrA"); grant(c.tenant(), mgrA, "campaign_manager", "ntd_programme", a);
        UUID prog = UUID.randomUUID(); ntd.activate(c.as(c.ntdOfficer()), prog, c.pack(), "ntd-2026.1");
        UUID atA = UUID.randomUUID(), atB = UUID.randomUUID();
        ntd.registerCohort(c.as(mgrA), prog, atA, "INTERVENTION", "mda:fa", "DIST-FA", "all", "all", year, a);
        ntd.registerCohort(c.as(c.manager()), prog, atB, "INTERVENTION", "mda:fb", "DIST-FB", "all", "all", year, b);
        assertThrows(FoundationExceptions.Rejected.class, () -> ntd.registerCohort(c.as(mgrA), prog, UUID.randomUUID(), "INTERVENTION", "mda:fx", "DIST-FX", "all", "all", year, b));
        assertThrows(FoundationExceptions.Rejected.class, () -> ntd.registerCohort(c.as(mgrA), prog, UUID.randomUUID(), "INTERVENTION", "mda:fy", "DIST-FY", "all", "all", year));
        assertEquals(1, denials(c.tenant(), "FACILITY_OUT_OF_SCOPE")); assertEquals(1, denials(c.tenant(), "FACILITY_REQUIRED"));
        var seen = ntd.detail(c.as(mgrA), prog);
        assertEquals(List.of(atA), seen.cohorts().stream().map(NtdService.CohortView::cohortId).toList());
        assertEquals(a, seen.cohorts().getFirst().facilityRef());
        assertEquals(2, ntd.detail(c.as(c.manager()), prog).cohorts().size());
        LocalDate day = LocalDate.now().minusDays(1);
        assertThrows(FoundationExceptions.Missing.class, () -> ntd.recordEvent(c.as(mgrA), prog, atB, UUID.randomUUID(), "TREATED", 10, "evidence:fb", day));
        ntd.recordEvent(c.as(mgrA), prog, atA, UUID.randomUUID(), "TREATED", 10, "evidence:fa", day);
        assertEquals(1, ntd.report(c.as(mgrA)).programmes().getFirst().interventionCohorts());
        assertEquals(2, ntd.report(c.as(c.manager())).programmes().getFirst().interventionCohorts());
    }

    @Test void eligibleEpisodesAreFoundBeyondTheFirstPage() { // addendum: no filter after LIMIT
        Ctx c = ctx();
        UUID prog = UUID.randomUUID(); ntd.activate(c.as(c.ntdOfficer()), prog, c.pack(), "ntd-2026.1");
        UUID confirmedLeft = episode(c, "link:old-confirmed", "CONFIRMED", CODE);
        adminSql("insert into disease_episode(tenant_id,episode_id,patient_link,code_system,code_version,condition_code,opened_by,opened_at)"
            + " select ?, gen_random_uuid(), 'link:open-'||g, ?, ?, ?, 'fixture', clock_timestamp()+interval '1 minute' from generate_series(1,210) g", c.tenant(), SYSTEM, VERSION, CODE);
        assertTrue(ntd.eligible(c.as(c.ntdOfficer()), prog).stream().anyMatch(e -> e.episodeId().equals(confirmedLeft)));
    }
}

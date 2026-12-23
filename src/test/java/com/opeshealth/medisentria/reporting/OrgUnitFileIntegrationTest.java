package com.opeshealth.medisentria.reporting;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.programmes.MalariaService;
import com.opeshealth.medisentria.reporting.GovernmentReportingService.*;
import com.opeshealth.medisentria.reporting.OrgUnitFileService.*;
import com.opeshealth.medisentria.reporting.SyntheticDhis2.Mode;
import com.opeshealth.medisentria.surveillance.SurveillanceService;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.*;

/** Recipient codes from a file, what they leave uncovered, and what that does to a report; DHIS2 is a synthetic server on this machine. Synthetic data only. */
@Import(OrgUnitFileIntegrationTest.Connected.class)
class OrgUnitFileIntegrationTest extends FoundationTestBase {
    static final UUID CONNECTED = UUID.randomUUID(), ALSO = UUID.randomUUID();
    static final SyntheticDhis2 SERVER = new SyntheticDhis2();
    @TestConfiguration static class Connected {
        @Bean GovernmentReportingAdapter connected() { return new Dhis2GovernmentAdapter(new Dhis2GovernmentAdapter.Settings(SERVER.url(), SyntheticDhis2.TOKEN, "pBOMPrpg1QX", Duration.ofMillis(900), CONNECTED, true), true); }
        @Bean GovernmentReportingAdapter also() { return new Dhis2GovernmentAdapter(new Dhis2GovernmentAdapter.Settings(SERVER.url(), SyntheticDhis2.TOKEN, "pBOMPrpg1QX", Duration.ofMillis(900), ALSO, true), true); }
    }
    @AfterAll static void stop() { SERVER.close(); }

    @Autowired OrgUnitFileService files;
    @Autowired GovernmentReportingService reports;
    @Autowired SurveillanceService surveillance;
    @Autowired MalariaService malaria;
    private static final String TO = Dhis2GovernmentAdapter.RECIPIENT, TEST = "mock:accept", HEAD = "kind,code,external_org_unit\n";
    private static final String U1 = "aaaaaaaaaa1", U2 = "aaaaaaaaaa2", U3 = "aaaaaaaaaa3", U4 = "aaaaaaaaaa4", BAD = "1aaaaaaaaaa";

    private record World(UUID t, String x, Principal admin, Principal reviewer, Principal officer, UUID f1, UUID f2, UUID f3) {
        String code(int i) { return "F" + i + "-" + x; }
        String area() { return "D1-" + x; }
    }
    private World world(UUID t) {
        String x = UUID.randomUUID().toString().substring(0, 6).toUpperCase(), a = subject("adm"), r = subject("rev"), o = subject("off");
        grant(t, a, "integration_admin", "government_reporting"); grant(t, r, "report_reviewer", "government_reporting"); grant(t, o, "reporting_officer", "government_reporting");
        UUID v = UUID.randomUUID();
        adminSql("insert into geography_version(tenant_id,version_id,country_code,authority_ref,effective_from,source_hash,imported_by) values (?,?,'CM','authority:syn','2024-01-01',repeat('a',64),'fixture')", t, v);
        for (String[] u : new String[][] { { "R1-" + x, "REGION", null }, { "D1-" + x, "DISTRICT", "R1-" + x }, { "D2-" + x, "DISTRICT", "R1-" + x } })
            adminSql("insert into geography_unit(tenant_id,version_id,code,level,name,parent_code,valid_from) values (?,?,?,?,?,?,'2020-01-01')", t, v, u[0], u[1], "Name " + u[0], u[2]);
        adminSql("insert into geography_event(tenant_id,version_id,state,actor,approval_ref) values (?,?,'PUBLISHED','fixture','fixture:approval')", t, v);
        return new World(t, x, principal(t, a), principal(t, r), principal(t, o), facility(t, "F1-" + x, "D1-" + x), facility(t, "F2-" + x, "D1-" + x), facility(t, "F3-" + x, "D2-" + x));
    }
    private UUID facility(UUID t, String code, String area) {
        UUID f = UUID.randomUUID();
        adminSql("insert into facility_submission(tenant_id,facility_ref,revision,official_code,authority_ref,registry_basis,licence_ref,licence_expiry,geography_code,representative_ref,submitted_by) values (?,?,1,?,'authority:syn','SYNTHETIC','lic:syn',current_date+365,?,'rep:syn','fixture')", t, f, code, area);
        state(t, f, "ACTIVATED");
        return f;
    }
    private void state(UUID t, UUID f, String state) { adminSql("insert into facility_event(tenant_id,facility_ref,revision,state,actor) values (?,?,1,?,'fixture')", t, f, state); }
    private void setting(UUID t, String key, String value) {
        UUID id = UUID.randomUUID();
        adminSql("insert into policy_setting_proposal(tenant_id,proposal_id,setting_key,value,previous_value,reason,proposed_by) values (?,?,?,?,0,'synthetic','f')", t, id, key, value);
        adminSql("insert into policy_setting_event(tenant_id,proposal_id,state,reason,actor) values (?,?,'APPROVED','synthetic','g')", t, id);
    }
    private FileCommand file(String to, String rows) { return new FileCommand(UUID.randomUUID(), to, "codes.csv", "basis:list", rows); }
    private static String line(String kind, String code, String external) { return kind + "," + code + "," + external + "\n"; }
    private static void refused(String reason, org.junit.jupiter.api.function.Executable e) { assertEquals(reason, assertThrows(FoundationExceptions.Rejected.class, e).reason()); }
    private void sources(World w) {
        String a = subject("ga"), b = subject("gb");
        for (String s : List.of(a, b)) for (String purpose : List.of("disease_surveillance", "malaria_programme")) grant(w.t(), s, "government_reviewer", purpose);
        UUID pol = UUID.randomUUID(), def = UUID.randomUUID();
        surveillance.proposePolicy(principal(w.t(), a), new SurveillanceService.PolicyCommand(pol, "ICD-10-WHO", "2019", "B50", 24, "basis", 30)); surveillance.decidePolicy(principal(w.t(), b), pol, "APPROVE", "approval:x");
        malaria.proposeDefinition(principal(w.t(), a), def, pol); malaria.decideDefinition(principal(w.t(), b), def, "APPROVE", "approval:y");
        String person = "pl-" + UUID.randomUUID();
        for (UUID f : List.of(w.f1(), w.f2())) for (int i = 0; i < 6; i++) FacilityMalariaReportIntegrationTest.kase(this::adminSql, w.t(), f, def, MONTH.atDay(3), person + f + i);
    }
    private static final YearMonth MONTH = YearMonth.now().minusMonths(1);
    private UUID mapping(World w, String to, String element) {
        UUID m = UUID.randomUUID();
        reports.proposeMapping(w.admin(), new MappingCommand(m, "v-" + m, to, List.of(new Element("MALARIA_CONFIRMED_CASES", element)))); reports.decideMapping(w.reviewer(), m, "APPROVE", "approval:m");
        return m;
    }
    private ReportView prepare(World w, UUID m, String unit) { return reports.prepare(w.officer(), UUID.randomUUID(), m, MONTH.toString(), unit, Instant.now().plusSeconds(86400)); }

    @Test void aFileIsCheckedProposedAndDecidedAsAWhole() {
        World w = world(CONNECTED);
        String rows = HEAD + line("facility", w.code(1), U1) + line("facility", "NOWHERE", U2) + line("facility", w.code(2), BAD) + line("area", "NOWHERE", U2) + line("place", w.code(2), U2) + line("facility", w.code(1), U3) + line("facility", w.code(2), "") + "facility," + w.code(3) + "\n" + line("facility", w.code(3), U1);
        FileCheck c = files.check(w.admin(), file(TO, rows));
        assertEquals(9, c.rows()); assertEquals(1, c.blank());
        assertEquals(List.of(new RowProblem(1, "ORG_UNIT_ALREADY_MAPPED"), new RowProblem(2, "UNKNOWN_FACILITY_CODE"), new RowProblem(3, "INVALID_RECEIVER_CODE"), new RowProblem(4, "UNKNOWN_AREA"), new RowProblem(5, "UNKNOWN_KIND"), new RowProblem(6, "DUPLICATE_IN_FILE"), new RowProblem(8, "WRONG_CELL_COUNT"), new RowProblem(9, "ORG_UNIT_ALREADY_MAPPED")), c.problems());
        refused("ORG_UNIT_FILE_HAS_PROBLEMS", () -> files.propose(w.admin(), file(TO, rows)));
        assertEquals(0, adminCount("select count(*) from gr_org_unit_batch where tenant_id=?", w.t()), "a file with a wrong row leaves nothing behind");
        refused("IMPORT_UNKNOWN_COLUMN", () -> files.check(w.admin(), file(TO, "kind,code,external_org_unit,name\nfacility,x,y,z\n")));
        refused("IMPORT_MISSING_COLUMN", () -> files.check(w.admin(), file(TO, "kind,code\nfacility,x\n")));
        refused("IMPORT_NO_ROWS", () -> files.check(w.admin(), file(TO, HEAD)));
        refused("ORG_UNIT_FILE_CHANGES_NOTHING", () -> files.propose(w.admin(), file(TO, HEAD + line("facility", w.code(1), ""))));
        assertThrows(FoundationExceptions.Denied.class, () -> files.propose(w.officer(), file(TO, HEAD + line("facility", w.code(1), U1))));

        // French spreadsheets save with semicolons; a byte-order mark and the export's opening lines are not data.
        FileCommand good = file(TO, "\uFEFF# report: recipient-unit-codes\n" + (HEAD + line("facility", w.code(1), U1) + line("facility", w.code(2), U2) + line("area", w.area(), U3)).replace(',', ';'));
        BatchView b = files.propose(w.admin(), good);
        assertEquals("PROPOSED", b.state()); assertEquals(3, b.changes()); assertEquals(b, files.propose(w.admin(), good), "a replay is the same proposal");
        assertThrows(FoundationExceptions.Conflict.class, () -> files.propose(w.admin(), new FileCommand(b.batchId(), TO, "codes.csv", "basis:list", HEAD + line("facility", w.code(1), U4))));
        assertEquals(Set.of(new Change("facility", w.code(1), null, U1), new Change("facility", w.code(2), null, U2), new Change("area", w.area(), null, U3)), Set.copyOf(files.changes(w.reviewer(), b.batchId(), null, null).items()));
        Coverage before = files.coverage(w.officer(), TO); assertEquals(0, before.mapped()); assertEquals(3, before.waiting());
        grant(w.t(), w.admin().actor(), "report_reviewer", "government_reporting");
        refused("SELF_APPROVAL", () -> files.decide(w.admin(), b.batchId(), "APPROVE", "approval:f"));
        UUID one = reports.orgUnitsPage(w.reviewer(), TO, false, null, null).items().getFirst().mapId();
        refused("ORG_UNIT_PART_OF_FILE", () -> reports.decideOrgUnit(w.reviewer(), one, "APPROVE", "approval:f"));
        assertThrows(FoundationExceptions.Denied.class, () -> files.decide(principal(w.t(), w.reviewer().actor(), false), b.batchId(), "APPROVE", "approval:f"), "needs a fresh second factor");
        assertEquals("APPROVED", files.decide(w.reviewer(), b.batchId(), "APPROVE", "approval:f").state());
        assertThrows(FoundationExceptions.Conflict.class, () -> files.decide(w.reviewer(), b.batchId(), "REJECT", "approval:f"));

        // Two facilities may swap their codes in one file, but never share one.
        FileCommand swap = file(TO, HEAD + line("facility", w.code(1), U2) + line("facility", w.code(2), U1) + line("area", w.area(), U3));
        FileCheck s = files.check(w.admin(), swap); assertEquals(0, s.problemCount()); assertEquals(2, s.changeCount()); assertEquals(1, s.unchanged()); assertEquals(new Change("facility", w.code(1), U1, U2), s.changes().getFirst());
        BatchView two = files.propose(w.admin(), swap);
        BatchView late = files.propose(w.admin(), file(TO, HEAD + line("facility", w.code(3), U4))), clash = files.propose(w.admin(), file(TO, HEAD + line("facility", w.code(3), U4) + line("area", "D2-" + w.x(), "aaaaaaaaaa5")));
        assertEquals("APPROVED", files.decide(w.reviewer(), clash.batchId(), "APPROVE", "approval:f").state());
        refused("ORG_UNIT_CHANGED_SINCE", () -> files.decide(w.reviewer(), late.batchId(), "APPROVE", "approval:f"));
        assertEquals("REJECTED", files.decide(w.reviewer(), late.batchId(), "REJECT", "approval:f").state());
        state(w.t(), w.f2(), "SUSPENDED");
        refused("FACILITY_NOT_ELIGIBLE", () -> files.decide(w.reviewer(), two.batchId(), "APPROVE", "approval:f"));
        state(w.t(), w.f2(), "ACTIVATED");
        files.decide(w.reviewer(), two.batchId(), "APPROVE", "approval:f");

        // Out and in again: nothing to change, and nothing a spreadsheet would run.
        String csv = files.exportCsv(w.officer(), TO);
        assertTrue(csv.contains("facility," + w.code(1) + "," + w.area() + "," + U2 + ",MAPPED\r\n")); assertTrue(csv.contains("area,R1-" + w.x() + ",,,NOT_MAPPED\r\n"));
        FileCheck round = files.check(w.admin(), file(TO, csv)); assertEquals(0, round.problemCount(), () -> round.problems().toString()); assertEquals(0, round.changeCount());
        assertEquals(1, adminCount("select count(*) from audit_event where tenant_id=? and action='REPORTING_ORG_UNIT_EXPORT' and decision='ALLOW'", w.t()));
    }

    @Test void coverageNamesWhatIsMissingDoubledOrClosed() {
        World w = world(UUID.randomUUID()), other = world(UUID.randomUUID());
        assertFalse(files.coverage(w.reviewer(), TEST).codesRequired());
        refused("UNKNOWN_RECIPIENT", () -> files.coverage(w.reviewer(), TO)); // the connection serves one organisation
        BatchView b = files.propose(w.admin(), file(TEST, HEAD + line("facility", w.code(1), "HP_1") + line("facility", w.code(2), "HP_2")));
        files.decide(w.reviewer(), b.batchId(), "APPROVE", "approval:f");
        for (int i = 0; i < 2; i++) reports.proposeOrgUnit(w.admin(), new OrgUnitCommand(UUID.randomUUID(), TEST, i == 0 ? "area:" + w.area() : null, i == 0 ? null : w.code(3), "HP_9", "basis:l"));
        state(w.t(), w.f2(), "SUSPENDED");
        Coverage c = files.coverage(w.reviewer(), TEST);
        assertTrue(c.codesRequired(), "once a recipient has approved codes"); assertEquals(2, c.facilities()); assertEquals(1, c.mapped());
        assertEquals(List.of(new Facility(w.code(3), "D2-" + w.x())), c.unmapped());
        assertEquals(1, c.duplicateCount()); assertEquals("HP_9", c.duplicates().getFirst().externalOrgUnit()); assertEquals(Set.of(w.area(), w.code(3)), Set.copyOf(c.duplicates().getFirst().units()));
        assertEquals(List.of(new Closed("facility", w.code(2), "HP_2", "SUSPENDED")), c.closed());
        assertEquals(0, files.coverage(other.reviewer(), TEST).mapped(), "another organisation's codes are not seen"); assertTrue(files.list(other.reviewer(), null, null).items().isEmpty());
        assertThrows(FoundationExceptions.Missing.class, () -> files.decide(other.reviewer(), b.batchId(), "APPROVE", "approval:f"));
        assertThrows(FoundationExceptions.Denied.class, () -> files.coverage(principal(w.t(), subject("nobody")), TEST));
    }

    @Test void codesAreAskedForOnlyWhereARouteOrTheOrganisationNeedsThem() {
        World w = world(UUID.randomUUID()); sources(w); UUID m = mapping(w, TEST, "DE_1"), other = mapping(w, "mock:partial", "DE_1");
        assertFalse(reports.routes(w.officer()).getFirst().requiresOrgUnitMap());
        assertEquals("DRAFT", prepare(w, m, "area:D2-" + w.x()).state(), "the test receiver works without codes");
        setting(w.t(), "reporting.recipient-codes-required", "1");
        assertTrue(reports.routes(w.officer()).getFirst().requiresOrgUnitMap());
        refused("ORG_UNIT_NOT_MAPPED", () -> prepare(w, other, "facility:" + w.f1()));
        refused("ORG_UNIT_NOT_MAPPED", () -> prepare(w, other, "area:" + w.area()));
        assertEquals(2, denials(w.t(), "ORG_UNIT_NOT_MAPPED"));
    }

    @Test void facilitiesWithoutACodeStayOutOfTheFiguresOrStopTheReport() {
        UUID t = UUID.randomUUID(); World w = world(t); sources(w); UUID m = mapping(w, TEST, "DE_1");
        files.decide(w.reviewer(), files.propose(w.admin(), file(TEST, HEAD + line("area", w.area(), "HP_A"))).batchId(), "APPROVE", "approval:f");
        refused("NO_FACILITY_MAPPED", () -> prepare(w, m, "area:" + w.area()));
        files.decide(w.reviewer(), files.propose(w.admin(), file(TEST, HEAD + line("facility", w.code(1), "HP_1"))).batchId(), "APPROVE", "approval:f");
        ReportView r = prepare(w, m, "area:" + w.area());
        assertEquals(6L, r.values().getFirst().value(), "the cases of the facility without a code are not counted"); assertEquals(List.of(w.code(2)), r.review().roster().leftOut()); assertEquals(List.of(w.code(1)), r.review().roster().missing()); assertEquals(1, r.review().roster().leftOutCount());
        assertTrue(r.review().outstanding().contains("ROSTER_UNDECIDED"), "a reviewer has to allow the partial report");
        setting(t, "reporting.unmapped-facilities-block", "1");
        refused("FACILITIES_NOT_MAPPED", () -> reports.revise(w.officer(), UUID.randomUUID(), validated(w, r).reportId()));
        files.decide(w.reviewer(), files.propose(w.admin(), file(TEST, HEAD + line("facility", w.code(2), "HP_2"))).batchId(), "APPROVE", "approval:f");
        ReportView full = reports.revise(w.officer(), UUID.randomUUID(), r.reportId());
        assertEquals(12L, full.values().getFirst().value()); assertTrue(full.review().roster().leftOut().isEmpty());
    }
    private ReportView validated(World w, ReportView r) { return reports.validate(w.officer(), r.reportId()); }

    @Test void theReceiverIsToldWhichPartIsMissing() {
        SERVER.reset(Mode.OK); World w = world(ALSO); sources(w); UUID m = mapping(w, TO, "fbfJHSPpUQD");
        refused("ORG_UNIT_NOT_MAPPED", () -> prepare(w, m, "area:" + w.area()));
        files.decide(w.reviewer(), files.propose(w.admin(), file(TO, HEAD + line("area", w.area(), "bbbbbbbbbb1") + line("facility", w.code(1), "bbbbbbbbbb2"))).batchId(), "APPROVE", "approval:f");
        UUID id = prepare(w, m, "area:" + w.area()).reportId();
        reports.validate(w.officer(), id); reports.decide(w.reviewer(), id, UUID.randomUUID(), "ROSTER", "SEND_PARTIAL", "law:x"); reports.approve(w.reviewer(), id);
        assertEquals("SENT", reports.send(w.officer(), id, UUID.randomUUID()).state());
        assertTrue(SERVER.bodies.getLast().contains("bbbbbbbbbb1")); assertTrue(SERVER.bodies.getLast().contains("1 facilities without a recipient code left out"));
        assertEquals("ACCEPTED", reports.reconcile(w.officer(), id).state());
    }
}

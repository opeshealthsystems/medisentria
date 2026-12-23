package com.opeshealth.medisentria.reporting;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.programmes.ImmunisationService;
import com.opeshealth.medisentria.programmes.MalariaService;
import com.opeshealth.medisentria.reporting.GovernmentReportingService.*;
import com.opeshealth.medisentria.surveillance.SurveillanceService;
import com.opeshealth.medisentria.surveillance.SurveillanceService.PolicyCommand;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** MS-34-T01..T03 against PostgreSQL with the labelled test adapter (not DHIS2). Synthetic data only. */
class GovernmentReportingServiceIntegrationTest extends FoundationTestBase {
    @Autowired GovernmentReportingService svc;
    @Autowired SurveillanceService surveillance;
    @Autowired MalariaService malaria;
    @Autowired ImmunisationService immunisation;

    private record Ctx(UUID tenant, String admin, String reviewer, String officer, String other) { Principal as(String who) { return principal(tenant, who); } }
    private Ctx ctx() {
        UUID t = UUID.randomUUID();
        Ctx c = new Ctx(t, subject("adm"), subject("rev"), subject("off"), subject("oth"));
        grant(t, c.admin(), "integration_admin", "government_reporting"); grant(t, c.reviewer(), "report_reviewer", "government_reporting"); grant(t, c.officer(), "reporting_officer", "government_reporting");
        return c;
    }
    /** Approve one rule, one malaria definition and one schedule so every figure has a configured source. */
    private void configureSources(Ctx c) {
        String a = subject("ga"), b = subject("gb");
        for (String s : List.of(a, b)) for (String purpose : List.of("disease_surveillance", "malaria_programme", "immunisation_programme")) grant(c.tenant(), s, "government_reviewer", purpose);
        UUID pol = UUID.randomUUID();
        surveillance.proposePolicy(c.as(a), new PolicyCommand(pol, "ICD-10-WHO", "2019", "B50", 24, "basis", 30)); surveillance.decidePolicy(c.as(b), pol, "APPROVE", "approval:x");
        UUID def = UUID.randomUUID(); malaria.proposeDefinition(c.as(a), def, pol); malaria.decideDefinition(c.as(b), def, "APPROVE", "approval:y");
        UUID sch = UUID.randomUUID();
        immunisation.proposeSchedule(c.as(a), new ImmunisationService.ScheduleCommand(sch, "s", "v1", List.of(new ImmunisationService.DoseRule("PENTA", 1, 0, null, 10, 5)))); immunisation.decideSchedule(c.as(b), sch, "APPROVE", "approval:z");
    }
    private UUID mapping(Ctx c, String recipient, String label) {
        UUID id = UUID.randomUUID();
        svc.proposeMapping(c.as(c.admin()), new MappingCommand(id, label, recipient, Indicators.KEYS.stream().map(k -> new Element(k, "DE_" + k)).toList()));
        svc.decideMapping(c.as(c.reviewer()), id, "APPROVE", "approval:map");
        return id;
    }
    private ReportView ready(Ctx c, UUID mapping, String period) {
        UUID id = UUID.randomUUID();
        svc.prepare(c.as(c.officer()), id, mapping, period, "orgunit:national-synthetic", Instant.now().plus(Duration.ofDays(5)));
        svc.validate(c.as(c.officer()), id);
        decideAll(c, id);
        return svc.approve(c.as(c.reviewer()), id);
    }
    /** Every decision approval now needs, made by the right people: zeros by the preparer, the rest by the reviewer. */
    private void decideAll(Ctx c, UUID id) {
        for (String open : svc.detail(c.as(c.reviewer()), id).review().outstanding()) switch (open) {
            case "ZEROS_NOT_ATTESTED" -> svc.decide(c.as(c.officer()), id, UUID.randomUUID(), "ZERO_ATTESTATION", "ATTESTED", "check:zeros");
            case "SMALL_COUNTS_UNDECIDED" -> svc.decide(c.as(c.reviewer()), id, UUID.randomUUID(), "SMALL_COUNTS", "WITHHOLD", "policy:small");
            default -> svc.decide(c.as(c.reviewer()), id, UUID.randomUUID(), "ROSTER", "SEND_PARTIAL", "policy:partial");
        }
    }

    private UUID registeredFacility(UUID t, int licenceDays) {
        UUID f = UUID.randomUUID();
        adminSql("insert into facility_submission(tenant_id,facility_ref,revision,official_code,authority_ref,registry_basis,licence_ref,licence_expiry,geography_code,representative_ref,submitted_by) values (?,?,1,?,'authority:syn','SYNTHETIC','lic:syn',current_date+(?),'geo:syn','rep:syn','fixture')", t, f, "SYN-" + f.toString().substring(0, 6), licenceDays);
        adminSql("insert into facility_event(tenant_id,facility_ref,revision,state,actor) values (?,?,1,'ACTIVATED','fixture')", t, f);
        return f;
    }

    @Test void onlyAVerifiedLicensedFacilityMayBeNamedOnAReport() { // CORE-03-T02
        Ctx c = ctx(); configureSources(c); UUID m = mapping(c, "mock:accept", "lic");
        for (String bad : List.of("facility:" + UUID.randomUUID(), "facility:" + registeredFacility(c.tenant(), -1)))
            assertThrows(FoundationExceptions.Rejected.class, () -> svc.prepare(c.as(c.officer()), UUID.randomUUID(), m, "2026-03", bad, Instant.now().plusSeconds(86400)), bad);
        assertEquals(2, denials(c.tenant(), "FACILITY_NOT_ELIGIBLE"));
        assertThrows(IllegalArgumentException.class, () -> svc.prepare(c.as(c.officer()), UUID.randomUUID(), m, "2026-03", "facilty:typo", Instant.now().plusSeconds(86400)));
        String good = "facility:" + registeredFacility(c.tenant(), 30);
        assertEquals(good, svc.prepare(c.as(c.officer()), UUID.randomUUID(), m, "2026-03", good, Instant.now().plusSeconds(86400)).orgUnitRef());
    }

    @Test void mappingsAreApprovedDataAndIncompleteTotalsAreRefused() { // MS-34-T01
        Ctx c = ctx();
        List<Element> els = List.of(new Element("MALARIA_DEATHS", "DE_1"));
        assertThrows(IllegalArgumentException.class, () -> svc.proposeMapping(c.as(c.admin()), new MappingCommand(UUID.randomUUID(), "v0", "mock:accept", List.of(new Element("MADE_UP", "DE_1")))), "only figures this product produces can be mapped");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.proposeMapping(c.as(c.admin()), new MappingCommand(UUID.randomUUID(), "v1", "real:dhis2", els)), "no route exists for this recipient");
        assertEquals(1, denials(c.tenant(), "UNKNOWN_RECIPIENT"));
        UUID m = UUID.randomUUID();
        svc.proposeMapping(c.as(c.admin()), new MappingCommand(m, "v2", "mock:accept", Indicators.KEYS.stream().map(k -> new Element(k, "DE_" + k)).toList()));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decideMapping(c.as(c.admin()), m, "APPROVE", "approval:self"), "the proposer has no approving role");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decideMapping(principal(c.tenant(), c.reviewer(), false), m, "APPROVE", "approval:nomfa"));
        UUID id = UUID.randomUUID();
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.prepare(c.as(c.officer()), id, m, "2026-11", "orgunit:n", Instant.now().plusSeconds(86400)), "an unapproved mapping cannot be used");
        assertEquals(1, denials(c.tenant(), "MAPPING_NOT_APPROVED"));
        svc.decideMapping(c.as(c.reviewer()), m, "APPROVE", "approval:map");
        // Nothing is configured at the sources, so every figure is missing: it is not zero, and the report cannot be validated.
        var draft = svc.prepare(c.as(c.officer()), id, m, "2026-11", "orgunit:n", Instant.now().plusSeconds(86400));
        assertTrue(draft.values().stream().allMatch(v -> v.value() == null));
        var failed = svc.validate(c.as(c.officer()), id);
        assertEquals("VALIDATION_FAILED", failed.state()); assertTrue(failed.detail().startsWith("INCOMPLETE_TOTALS"));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.approve(c.as(c.reviewer()), id));
        // One route per recipient and period; a fix is a new version, and the failed one stays.
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.prepare(c.as(c.officer()), UUID.randomUUID(), m, "2026-11", "orgunit:n", Instant.now().plusSeconds(86400)));
        configureSources(c);
        UUID v2 = UUID.randomUUID();
        var rev = svc.revise(c.as(c.officer()), v2, id);
        assertEquals(2, rev.version()); assertEquals(id, rev.supersedes()); assertTrue(rev.values().stream().allMatch(v -> v.value() != null && v.value() == 0L), "configured sources with no activity are real zeros");
        assertEquals(rev, svc.revise(c.as(c.officer()), v2, id));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.revise(c.as(c.officer()), UUID.randomUUID(), id), "a version is revised once");
        assertEquals("VALIDATION_FAILED", svc.detail(c.as(c.officer()), id).state(), "the earlier version is untouched");
        assertEquals("VALIDATED", svc.validate(c.as(c.officer()), v2).state());
    }

    @Test void submissionsArePagedWithoutLossOrRepeat() { // MS-34-P01 cursor
        Ctx c = ctx(); configureSources(c);
        UUID map = mapping(c, "mock:accept", "accept-v1");
        for (String month : java.util.List.of("2026-06", "2026-07", "2026-08", "2026-09", "2026-10")) svc.prepare(c.as(c.officer()), UUID.randomUUID(), map, month, "orgunit:n", Instant.now().plusSeconds(86400));
        java.util.Set<UUID> seen = new java.util.HashSet<>(); String cursor = null; int pages = 0;
        do { var page = svc.listPage(c.as(c.officer()), cursor, 2); page.items().forEach(r -> assertTrue(seen.add(r.reportId()))); cursor = page.nextCursor(); pages++; } while (cursor != null);
        assertEquals(5, seen.size()); assertEquals(3, pages);
    }

    @Test void httpSuccessIsNotAcceptanceAndFailuresAreRetriedWithoutDuplicates() { // MS-34-T02
        Ctx c = ctx(); configureSources(c);
        UUID okMap = mapping(c, "mock:accept", "accept-v1"), partial = mapping(c, "mock:partial", "partial-v1"), down = mapping(c, "mock:down", "down-v1"), conflict = mapping(c, "mock:conflict", "conflict-v1");
        var a = ready(c, okMap, "2026-10");
        UUID att = UUID.randomUUID();
        UUID notApproved = UUID.randomUUID();
        svc.prepare(c.as(c.officer()), notApproved, partial, "2026-09", "orgunit:n", Instant.now().plusSeconds(86400));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.send(c.as(c.officer()), notApproved, UUID.randomUUID()), "only an approved report can be sent");
        assertEquals(1, denials(c.tenant(), "NOT_APPROVED_FOR_SENDING"));
        String both = subject("both"); grant(c.tenant(), both, "reporting_officer", "government_reporting"); grant(c.tenant(), both, "report_reviewer", "government_reporting");
        UUID own = UUID.randomUUID(); svc.prepare(c.as(both), own, down, "2026-08", "orgunit:n", Instant.now().plusSeconds(86400)); svc.validate(c.as(both), own);
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.approve(c.as(both), own), "the preparer cannot approve their own report");
        assertEquals(1, denials(c.tenant(), "SELF_REVIEW_REPORT"));
        var sent = svc.send(c.as(c.officer()), a.reportId(), att);
        assertEquals("SENT", sent.state(), "an HTTP 2xx only means sent");
        assertEquals(1, svc.summary(c.as(c.officer()), "2026-10", "2026-10").awaitingReconciliation());
        assertEquals(0, svc.summary(c.as(c.officer()), "2026-08", "2026-09").awaitingReconciliation());
        assertEquals(1, svc.summary(c.as(c.officer()), "2026-08", "2026-09").drafts(), "the September report is still a draft; August is validated");
        assertThrows(IllegalArgumentException.class, () -> svc.summary(c.as(c.officer()), "2026-10", "2026-09"));
        assertEquals(sent, svc.send(c.as(c.officer()), a.reportId(), att), "replaying the same attempt changes nothing");
        assertEquals(1, adminCount("select count(*) from gr_attempt where tenant_id=? and report_id=?", c.tenant(), a.reportId()));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.send(principal(c.tenant(), c.officer(), false), a.reportId(), UUID.randomUUID()), "sending needs a fresh multi-factor sign-in");
        var accepted = svc.reconcile(c.as(c.officer()), a.reportId());
        assertEquals("ACCEPTED", accepted.state()); assertEquals(accepted, svc.reconcile(c.as(c.officer()), a.reportId()));
        assertEquals(1, svc.summary(c.as(c.reviewer())).acceptedOnTime());
        // A 200 whose import summary does not match is a reconciliation error, never acceptance.
        for (UUID bad : List.of(partial, conflict)) {
            var r = ready(c, bad, bad.equals(partial) ? "2026-07" : "2026-06");
            assertEquals("SENT", svc.send(c.as(c.officer()), r.reportId(), UUID.randomUUID()).state());
            var rec = svc.reconcile(c.as(c.officer()), r.reportId());
            assertEquals("RECONCILIATION_ERROR", rec.state()); assertTrue(rec.detail().contains("imported 8 of 9"), rec.detail());
        }
        // A receiver that is down: nothing is imported, the failure is recorded, and a retry is a new attempt.
        var d = ready(c, down, "2026-05");
        UUID a1 = UUID.randomUUID();
        assertEquals("SEND_FAILED", svc.send(c.as(c.officer()), d.reportId(), a1).state());
        assertEquals(1, svc.send(c.as(c.officer()), d.reportId(), a1).attempts().size(), "replay does not add an attempt");
        assertEquals(2, svc.send(c.as(c.officer()), d.reportId(), UUID.randomUUID()).attempts().size());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.reconcile(c.as(c.officer()), d.reportId()), "nothing was sent, so there is nothing to reconcile");
        var s = svc.summary(c.as(c.reviewer()));
        assertEquals(1, s.accepted()); assertEquals(2, s.reconciliationErrors()); assertEquals(1, s.sendFailed());
    }

    @Test void rolesAndTenantsAreSeparate() { // MS-34-T03
        Ctx a = ctx(), b = ctx(); configureSources(a);
        UUID m = mapping(a, "mock:accept", "iso-v1");
        var r = ready(a, m, "2026-10");
        assertThrows(FoundationExceptions.Missing.class, () -> svc.detail(b.as(b.officer()), r.reportId()));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.send(b.as(b.officer()), r.reportId(), UUID.randomUUID()));
        assertTrue(svc.list(b.as(b.officer())).isEmpty()); assertTrue(svc.mappings(b.as(b.officer())).isEmpty());
        assertThrows(FoundationExceptions.Denied.class, () -> svc.prepare(a.as(a.reviewer()), UUID.randomUUID(), m, "2026-04", "orgunit:n", Instant.now().plusSeconds(86400)), "a reviewer does not prepare");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.approve(a.as(a.officer()), r.reportId()), "a preparer role does not approve");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.proposeMapping(a.as(a.officer()), new MappingCommand(UUID.randomUUID(), "x", "mock:accept", List.of(new Element("MALARIA_DEATHS", "DE")))));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.list(a.as(subject("none"))));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.prepare(a.as(a.officer()), r.reportId(), m, "2026-12", "orgunit:n", Instant.now().plusSeconds(86400)), "request id reuse with other content");
        assertTrue(denials(a.tenant(), "NO_ACTIVE_GRANT") >= 3);
    }

    @Test void anIdenticalPrepareReplayAtANanosecondEdgeIsNotARequestIdReuse() { // replay precision regression
        Ctx c = ctx();
        UUID m = UUID.randomUUID();
        svc.proposeMapping(c.as(c.admin()), new MappingCommand(m, "v-edge", "mock:accept", Indicators.KEYS.stream().map(k -> new Element(k, "DE_" + k)).toList()));
        svc.decideMapping(c.as(c.reviewer()), m, "APPROVE", "approval:edge");
        UUID id = UUID.randomUUID();
        Instant due = Instant.now().plusSeconds(86400).truncatedTo(java.time.temporal.ChronoUnit.SECONDS).plusNanos(999_999_999);
        var draft = svc.prepare(c.as(c.officer()), id, m, "2026-11", "orgunit:n", due);
        assertEquals(draft.reportId(), svc.prepare(c.as(c.officer()), id, m, "2026-11", "orgunit:n", due).reportId(), "identical replay is accepted unchanged");
    }

    private void obligation(UUID t, UUID facility, String period, boolean received) {
        UUID o = UUID.randomUUID();
        adminSql("insert into perf_obligation(tenant_id,obligation_id,facility_ref,period,expected_count,due_at,registered_by) values (?,?,?,?,1,now(),'fixture')", t, o, facility, period);
        if (received) adminSql("insert into perf_receipt(tenant_id,receipt_id,obligation_id,report_ref,reported_cases,quality,recorded_by) values (?,?,?,'r:1',0,'COMPLETE','fixture')", t, UUID.randomUUID(), o);
    }
    private String code(UUID facility) { return "SYN-" + facility.toString().substring(0, 6); }
    private UUID unit(Ctx c, String recipient, String facilityCode, String source, String external) {
        UUID id = UUID.randomUUID();
        svc.proposeOrgUnit(c.as(c.admin()), new OrgUnitCommand(id, recipient, source, facilityCode, external, "basis:list"));
        svc.decideOrgUnit(c.as(c.reviewer()), id, "APPROVE", "approval:unit");
        return id;
    }

    @Test void organisationUnitsComeFromAnApprovedVersionedMap() {
        Ctx c = ctx(), other = ctx(); configureSources(c); UUID m = mapping(c, "mock:accept", "ou-v1");
        UUID f = registeredFacility(c.tenant(), 30), lapsed = registeredFacility(c.tenant(), -1);
        obligation(c.tenant(), f, "2026-10", true);
        UUID id = UUID.randomUUID(); var cmd = new OrgUnitCommand(id, "mock:accept", null, code(f), "OU-1", "basis:list");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.proposeOrgUnit(c.as(c.officer()), cmd));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.proposeOrgUnit(c.as(c.admin()), new OrgUnitCommand(UUID.randomUUID(), "mock:accept", null, "NO-SUCH", "OU-1", "basis:list")));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.proposeOrgUnit(c.as(c.admin()), new OrgUnitCommand(UUID.randomUUID(), "mock:accept", null, code(lapsed), "OU-1", "basis:list")));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.proposeOrgUnit(other.as(other.admin()), cmd), "another organisation's facility is unknown here");
        assertThrows(IllegalArgumentException.class, () -> svc.proposeOrgUnit(c.as(c.admin()), new OrgUnitCommand(UUID.randomUUID(), "mock:accept", "orgunit:n", code(f), "OU-1", "basis:list")));
        var v = svc.proposeOrgUnit(c.as(c.admin()), cmd);
        assertEquals(v, svc.proposeOrgUnit(c.as(c.admin()), cmd)); assertEquals(1, v.version()); assertFalse(v.inForce());
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.proposeOrgUnit(c.as(c.admin()), new OrgUnitCommand(id, "mock:accept", null, code(f), "OU-2", "basis:list")));
        assertNull(svc.prepare(c.as(c.officer()), UUID.randomUUID(), m, "2026-09", "facility:" + f, Instant.now().plusSeconds(86400)).externalOrgUnit(), "nothing approved yet");
        assertThrows(FoundationExceptions.Missing.class, () -> svc.decideOrgUnit(other.as(other.reviewer()), id, "APPROVE", "approval:x"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decideOrgUnit(principal(c.tenant(), c.reviewer(), false), id, "APPROVE", "approval:x"));
        grant(c.tenant(), c.admin(), "report_reviewer", "government_reporting");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decideOrgUnit(c.as(c.admin()), id, "APPROVE", "approval:self"));
        assertTrue(svc.decideOrgUnit(c.as(c.reviewer()), id, "APPROVE", "approval:x").inForce());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.prepare(c.as(c.officer()), UUID.randomUUID(), m, "2026-10", "orgunit:n", Instant.now().plusSeconds(86400)), "free text is over once a map exists");
        assertEquals(1, denials(c.tenant(), "ORG_UNIT_NOT_MAPPED"));
        var rep = svc.prepare(c.as(c.officer()), UUID.randomUUID(), m, "2026-10", "facility:" + f, Instant.now().plusSeconds(86400));
        assertEquals("OU-1", rep.externalOrgUnit());
        UUID clash = UUID.randomUUID();
        svc.proposeOrgUnit(c.as(c.admin()), new OrgUnitCommand(clash, "mock:accept", "orgunit:n", null, "OU-1", "basis:list"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decideOrgUnit(c.as(c.reviewer()), clash, "APPROVE", "approval:x"), "one unit at the receiver, one source here");
        UUID second = unit(c, "mock:accept", code(f), null, "OU-9");
        var usable = svc.orgUnitsPage(c.as(c.officer()), "mock:accept", true, null, null).items();
        assertEquals(List.of(second), usable.stream().map(OrgUnitView::mapId).toList()); assertEquals(2, usable.getFirst().version());
        assertEquals(3, svc.orgUnitsPage(c.as(c.officer()), null, false, null, null).items().size());
        assertEquals("OU-1", svc.detail(c.as(c.officer()), rep.reportId()).externalOrgUnit(), "a prepared report keeps the unit it was prepared with");
        assertTrue(svc.orgUnitsPage(other.as(other.officer()), null, false, null, null).items().isEmpty());
    }

    @Test void approvalNeedsNamedDecisionsOnZerosSmallTotalsAndMissingFacilities() {
        Ctx c = ctx(), other = ctx(); configureSources(c); UUID m = mapping(c, "mock:accept", "privacy-v1");
        UUID in = registeredFacility(c.tenant(), 30), late = registeredFacility(c.tenant(), 30), unlisted = registeredFacility(c.tenant(), 30);
        obligation(c.tenant(), in, "2026-10", true); obligation(c.tenant(), late, "2026-10", false);
        for (int i = 0; i < 2; i++) adminSql("insert into imm_person(tenant_id,person_id,family_name,given_name,birth_date,gender,family_key,created_by,created_at) values (?,?,'Syn','Thetic',date '2020-01-01','FEMALE','S530','fixture',timestamptz '2026-10-05 12:00Z')", c.tenant(), UUID.randomUUID());
        adminSql("insert into imm_person(tenant_id,person_id,family_name,given_name,birth_date,gender,family_key,created_by,created_at) values (?,?,'Syn','Later',date '2020-01-01','FEMALE','S530','fixture',timestamptz '2026-11-05 12:00Z')", c.tenant(), UUID.randomUUID());
        UUID id = UUID.randomUUID();
        svc.prepare(c.as(c.officer()), id, m, "2026-10", "orgunit:n", Instant.now().plusSeconds(86400));
        var v = svc.validate(c.as(c.officer()), id);
        assertEquals(2L, v.values().stream().filter(x -> x.indicatorKey().equals("IMMUNISATION_PEOPLE")).findFirst().orElseThrow().value(), "only what existed by the end of the month");
        assertEquals(List.of("IMMUNISATION_PEOPLE"), v.review().smallCounts()); assertEquals(8, v.review().zeros().size());
        assertEquals(3, v.review().roster().expected()); assertEquals(1, v.review().roster().complete()); assertEquals(1, v.review().roster().notRegistered());
        assertEquals(new java.util.TreeSet<>(List.of(code(late), code(unlisted))), new java.util.TreeSet<>(v.review().roster().missing()));
        assertEquals(List.of("ZEROS_NOT_ATTESTED", "SMALL_COUNTS_UNDECIDED", "ROSTER_UNDECIDED"), v.review().outstanding());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.approve(c.as(c.reviewer()), id)); assertEquals(1, denials(c.tenant(), "ZEROS_NOT_ATTESTED"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decide(c.as(c.reviewer()), id, UUID.randomUUID(), "ZERO_ATTESTATION", "ATTESTED", "check:z"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decide(c.as(c.officer()), id, UUID.randomUUID(), "SMALL_COUNTS", "SEND_WITH_BASIS", "law:x"));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.decide(other.as(other.reviewer()), id, UUID.randomUUID(), "ROSTER", "SEND_PARTIAL", "law:x"));
        assertThrows(IllegalArgumentException.class, () -> svc.decide(c.as(c.reviewer()), id, UUID.randomUUID(), "ROSTER", "WITHHOLD", "law:x"));
        assertThrows(IllegalArgumentException.class, () -> svc.decide(c.as(c.reviewer()), id, UUID.randomUUID(), "SMALL_COUNTS", "SEND_WITH_BASIS", " "), "a basis is always needed");
        svc.decide(c.as(c.officer()), id, UUID.randomUUID(), "ZERO_ATTESTATION", "ATTESTED", "check:z");
        UUID d = UUID.randomUUID();
        var once = svc.decide(c.as(c.reviewer()), id, d, "SMALL_COUNTS", "WITHHOLD", "law:x");
        assertEquals(once, svc.decide(c.as(c.reviewer()), id, d, "SMALL_COUNTS", "WITHHOLD", "law:x"));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.decide(c.as(c.reviewer()), id, d, "SMALL_COUNTS", "SEND_WITH_BASIS", "law:x"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.approve(c.as(c.reviewer()), id)); assertEquals(1, denials(c.tenant(), "ROSTER_UNDECIDED"));
        svc.decide(c.as(c.reviewer()), id, UUID.randomUUID(), "ROSTER", "SEND_PARTIAL", "law:y");
        var ok = svc.approve(c.as(c.reviewer()), id);
        assertTrue(ok.partial()); assertEquals(List.of("IMMUNISATION_PEOPLE"), ok.withheld());
        assertEquals(c.reviewer(), ok.review().decisions().getLast().actor());
        assertEquals(8, svc.send(c.as(c.officer()), id, UUID.randomUUID()).attempts().getFirst().imported(), "the withheld total never leaves");
        assertEquals("ACCEPTED", svc.reconcile(c.as(c.officer()), id).state());
        // A full roster needs no partial decision; a facility report counts only its own month, and nothing overlaps.
        UUID full = UUID.randomUUID(), m2 = UUID.randomUUID();
        svc.proposeMapping(c.as(c.admin()), new MappingCommand(m2, "fac-v1", "mock:accept", List.of(new Element("MALARIA_DEATHS", "DE_D"))));
        svc.decideMapping(c.as(c.reviewer()), m2, "APPROVE", "approval:map");
        obligation(c.tenant(), in, "2026-09", true);
        svc.prepare(c.as(c.officer()), full, m2, "2026-09", "facility:" + in, Instant.now().plusSeconds(86400));
        var fv = svc.validate(c.as(c.officer()), full);
        assertEquals(List.of("ZEROS_NOT_ATTESTED"), fv.review().outstanding()); assertFalse(fv.partial());
        UUID silent = UUID.randomUUID();
        svc.prepare(c.as(c.officer()), silent, m2, "2026-09", "facility:" + late, Instant.now().plusSeconds(86400));
        assertEquals("VALIDATION_FAILED", svc.validate(c.as(c.officer()), silent).state(), "a facility that never sent anything is missing, not zero");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.prepare(c.as(c.officer()), UUID.randomUUID(), m2, "2026-09", "orgunit:n", Instant.now().plusSeconds(86400)), "a national total would count these facilities twice");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.prepare(c.as(c.officer()), UUID.randomUUID(), m2, java.time.YearMonth.now().toString(), "orgunit:n", Instant.now().plusSeconds(86400)), "the month is not over");
        // A validated report can be replaced; the old version can then no longer be approved.
        svc.revise(c.as(c.officer()), UUID.randomUUID(), full);
        svc.decide(c.as(c.officer()), full, UUID.randomUUID(), "ZERO_ATTESTATION", "ATTESTED", "check:z");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.approve(c.as(c.reviewer()), full));
    }

    @Test void figuresBelongToTheNamedMonthAndAreaAndAreasNeverOverlap() {
        Ctx c = ctx(); configureSources(c); UUID t = c.tenant(), v = UUID.randomUUID();
        adminSql("insert into geography_version(tenant_id,version_id,country_code,authority_ref,effective_from,source_hash,imported_by) values (?,?,'CM','authority:syn','2024-01-01',repeat('a',64),'fixture')", t, v);
        for (String[] u : new String[][] { { "R1", "REGION", null }, { "R2", "REGION", null }, { "D1", "DISTRICT", "R1" }, { "D2", "DISTRICT", "R2" } })
            adminSql("insert into geography_unit(tenant_id,version_id,code,level,name,parent_code,valid_from) values (?,?,?,?,?,?,'2020-01-01')", t, v, u[0], u[1], "Name " + u[0], u[2]);
        adminSql("insert into geography_event(tenant_id,version_id,state,actor,approval_ref) values (?,?,'PUBLISHED','fixture','fixture:approval')", t, v);
        UUID person = UUID.randomUUID(); adminSql("insert into imm_person(tenant_id,person_id,given_name,family_name,birth_date,gender,family_key,created_by) values (?,?,'Syn','Person','2020-01-01','unknown','PRSN','fixture')", t, person);
        UUID[] f = { UUID.randomUUID(), UUID.randomUUID() };
        for (int i = 0; i < 2; i++) {
            adminSql("insert into facility_submission(tenant_id,facility_ref,revision,official_code,authority_ref,registry_basis,licence_ref,licence_expiry,geography_code,representative_ref,submitted_by) values (?,?,1,?,'authority:syn','SYNTHETIC','lic:syn',current_date+30,?,'rep:syn','fixture')", t, f[i], code(f[i]), "D" + (i + 1));
            adminSql("insert into facility_event(tenant_id,facility_ref,revision,state,actor) values (?,?,1,'ACTIVATED','fixture')", t, f[i]);
            // Seven doses in October at the first facility and nine at the second, and one each in November.
            for (int n = 0; n < (i == 0 ? 8 : 10); n++)
                adminSql("insert into imm_dose(tenant_id,dose_id,person_id,schedule_id,vaccine_code,dose_number,administered_at,facility_ref,source,evidence_ref,recorded_by) select ?,?,?,schedule_id,'PENTA',1,?::timestamptz,?,'ADMINISTERED','ev:d','fixture' from imm_schedule where tenant_id=? limit 1",
                    t, UUID.randomUUID(), person, n == 0 ? "2026-11-10 12:00Z" : "2026-10-10 12:00Z", "facility:" + f[i], t);
        }
        UUID m = UUID.randomUUID();
        svc.proposeMapping(c.as(c.admin()), new MappingCommand(m, "area-v1", "mock:accept", List.of(new Element("IMMUNISATION_ACTIVE_DOSES", "DE_A")))); svc.decideMapping(c.as(c.reviewer()), m, "APPROVE", "approval:map");
        java.util.function.BiFunction<String, String, ReportView> prepare = (unit, month) -> svc.prepare(c.as(c.officer()), UUID.randomUUID(), m, month, unit, Instant.now().plusSeconds(86400));
        assertEquals(7L, prepare.apply("area:R1", "2026-10").values().getFirst().value());
        assertEquals(9L, prepare.apply("area:D2", "2026-10").values().getFirst().value());
        assertThrows(FoundationExceptions.Conflict.class, () -> prepare.apply("area:D1", "2026-10"), "the region already counts its district");
        assertThrows(FoundationExceptions.Conflict.class, () -> prepare.apply("area:R2", "2026-10"));
        assertThrows(FoundationExceptions.Conflict.class, () -> prepare.apply("facility:" + f[0], "2026-10"));
        assertThrows(FoundationExceptions.Rejected.class, () -> prepare.apply("area:NOWHERE", "2026-09"));
        assertEquals(2L, prepare.apply("orgunit:n", "2026-11").values().getFirst().value());
    }
}

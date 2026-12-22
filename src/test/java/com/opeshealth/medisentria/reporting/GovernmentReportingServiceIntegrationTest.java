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
        return svc.approve(c.as(c.reviewer()), id);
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

}

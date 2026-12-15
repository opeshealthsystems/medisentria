package com.opeshealth.medisentria.surveillance;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.surveillance.AntimicrobialResistanceService.*;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** MS-22-T01..T03 against PostgreSQL. Laboratory results come through the real MS-09 service. Synthetic data only. */
class AntimicrobialResistanceIntegrationTest extends FoundationTestBase {
    @Autowired AntimicrobialResistanceService svc;
    @Autowired LaboratoryService lab;
    static final String P = "antimicrobial_resistance", LAB = "laboratory_surveillance";
    static final String ECOLI = "112283007", KPN = "56415008", CEFTRIAXONE = "J01DD04", CIPRO = "J01MA02";

    private record Ctx(UUID tenant, String labOfficer, String verifier, String verifier2, String amr, String amr2, String outsider) { Principal as(String who) { return principal(tenant, who); } }
    private Ctx ctx() {
        UUID t = UUID.randomUUID();
        Ctx c = new Ctx(t, subject("lab"), subject("ver"), subject("ver"), subject("amr"), subject("amr"), subject("out"));
        grant(t, c.labOfficer(), "surveillance_officer", LAB); grant(t, c.verifier(), "lab_verifier", LAB); grant(t, c.verifier2(), "lab_verifier", LAB);
        grant(t, c.verifier(), "lab_verifier", P); grant(t, c.verifier2(), "lab_verifier", P); grant(t, c.amr(), "amr_officer", P); grant(t, c.amr2(), "amr_officer", P);
        grant(t, c.outsider(), "surveillance_officer", "disease_surveillance");
        release(t, com.opeshealth.medisentria.foundation.terminology.CodeSystems.SNOMED, ECOLI, KPN);
        release(t, com.opeshealth.medisentria.foundation.terminology.CodeSystems.ATC, CEFTRIAXONE, CIPRO);
        return c;
    }
    /** A published synthetic code-set release (the organism and antimicrobial codes are enforced against the active release). */
    private void release(UUID t, String system, String... codes) {
        UUID id = UUID.randomUUID();
        adminSql("insert into terminology_release(tenant_id,release_id,system_uri,version,edition,source_licence,content_sha256,imported_by) values (?,?,?,'syn-1','SYNTHETIC','synthetic licence',?,'fixture')", t, id, system, "0".repeat(64));
        for (String code : codes) adminSql("insert into terminology_code(tenant_id,release_id,code,language,display) values (?,?,?,'en',?)", t, id, code, "Synthetic " + code);
        adminSql("insert into terminology_active(tenant_id,system_uri,release_id,action,approval_ref,content_sha256,actor) values (?,?,?,'PUBLISH','fixture:approval',?,'fixture')", t, system, id, "0".repeat(64));
    }
    private UUID activeFacility(UUID t) {
        UUID f = UUID.randomUUID();
        adminSql("insert into facility_submission(tenant_id,facility_ref,revision,official_code,authority_ref,registry_basis,licence_ref,licence_expiry,geography_code,representative_ref,submitted_by) values (?,?,1,?,'authority:syn','NATIONAL_REGISTRY','lic:syn',current_date+365,'CM-SYN','rep:syn','fixture')",
            t, f, "SYN-" + f.toString().substring(0, 8));
        adminSql("insert into facility_event(tenant_id,facility_ref,revision,state,actor) values (?,?,1,'ACTIVATED','fixture')", t, f);
        return f;
    }
    private UUID verifiedResult(Ctx c, String specimen) {
        var r = lab.receive(c.as(c.labOfficer()), new LaboratoryService.ReceiveCommand(UUID.randomUUID(), specimen, "AST-PANEL", "https://synthetic.example/lab-tests", "AST", "panel", "POSITIVE", "FINAL", 1));
        lab.verify(c.as(c.verifier2()), r.resultId(), "VERIFY", null);
        return r.resultId();
    }
    private static LocalDate today() { return LocalDate.now(ZoneOffset.UTC); }
    private static String period() { return YearMonth.now(ZoneOffset.UTC).toString(); }
    private ReceiveCommand cmd(UUID labResult, String isolate, String organism, String drug, String method, String breakpoint, String interp) {
        return new ReceiveCommand(UUID.randomUUID(), labResult, isolate, organism, drug, method, breakpoint, interp, today());
    }
    private ObservationView validated(Ctx c, UUID labResult, String isolate, String organism, String drug, String interp) {
        var o = svc.receive(c.as(c.verifier()), cmd(labResult, isolate, organism, drug, "DISK_DIFFUSION", "EUCAST-2026", interp));
        return svc.validate(c.as(c.amr()), o.observationId(), "VALIDATE", null);
    }

    @Test void verifiedResultIsReceivedValidatedDeduplicatedAggregatedAndApproved() { // MS-22-T01
        Ctx c = ctx();
        UUID r1 = verifiedResult(c, "spec:amr-1"), r2 = verifiedResult(c, "spec:amr-2"), r3 = verifiedResult(c, "spec:amr-3");
        ReceiveCommand first = cmd(r1, "iso:A", ECOLI, CEFTRIAXONE, "DISK_DIFFUSION", "EUCAST-2026", "R");
        var o = svc.receive(c.as(c.verifier()), first);
        assertEquals("RECEIVED", o.state()); assertNull(o.quarantineReason()); assertTrue(o.labResultEffective()); assertFalse(o.counted()); assertEquals(period(), o.period());
        assertEquals("IN_ACTIVE_RELEASE", o.organismCodeSet()); assertEquals("IN_ACTIVE_RELEASE", o.antimicrobialCodeSet()); assertEquals("SURVEILLANCE_ONLY_NOT_TREATMENT_GUIDANCE", o.note());
        assertEquals(o, svc.receive(c.as(c.verifier()), first), "replay returns the stored observation");
        var v = svc.validate(c.as(c.amr()), o.observationId(), "VALIDATE", null);
        assertEquals("VALIDATED", v.state()); assertTrue(v.counted()); assertEquals(c.amr(), v.validatedBy());
        assertEquals(v, svc.validate(c.as(c.amr()), o.observationId(), "VALIDATE", null), "validate replay");
        // Second isolate of the same organism from the same isolate reference this month: a duplicate, not counted.
        var dup = validated(c, r2, "iso:A", ECOLI, CEFTRIAXONE, "S");
        assertTrue(dup.duplicate()); assertFalse(dup.counted());
        validated(c, r3, "iso:B", ECOLI, CEFTRIAXONE, "S");
        validated(c, r3, "iso:B", ECOLI, CIPRO, "I");
        UUID agg = UUID.randomUUID();
        var a = svc.submitAggregate(c.as(c.amr()), agg, period(), "scope:national", "FIRST_ISOLATE_MONTHLY_V1");
        assertEquals("SUBMITTED", a.state()); assertEquals(3, a.observations()); assertNotNull(a.sourceWatermark());
        var ceftriaxone = a.rows().stream().filter(x -> x.antimicrobialCode().equals(CEFTRIAXONE)).findFirst().orElseThrow();
        assertEquals(2, ceftriaxone.tested()); assertEquals(1, ceftriaxone.resistant()); assertNull(ceftriaxone.resistancePercent(), "no rate before approval"); assertEquals("AGGREGATE_NOT_APPROVED", ceftriaxone.rateNote());
        assertEquals(0, svc.report(c.as(c.verifier()), null).approved().size()); assertEquals(1, svc.report(c.as(c.verifier()), null).awaitingApproval());
        var ap = svc.decideAggregate(c.as(c.amr2()), agg, "APPROVE", "approval:amr-1");
        assertEquals("APPROVED", ap.state()); assertEquals(c.amr2(), ap.decidedBy());
        var rate = ap.rows().stream().filter(x -> x.antimicrobialCode().equals(CEFTRIAXONE)).findFirst().orElseThrow();
        assertEquals(0, new java.math.BigDecimal("50.0").compareTo(rate.resistancePercent()));
        var rep = svc.report(c.as(c.amr()), period());
        assertEquals(4, rep.completeness().received()); assertEquals(4, rep.completeness().validated()); assertEquals(1, rep.completeness().duplicates()); assertEquals(3, rep.completeness().counted());
        assertEquals(0, new java.math.BigDecimal("100.0").compareTo(rep.completeness().completenessPercent())); assertEquals(1, rep.approved().size());
        assertEquals(4, svc.observations(c.as(c.verifier()), period(), null).size()); assertEquals(1, svc.aggregates(c.as(c.amr())).size());
    }

    @Test void quarantineSeparationOfDutiesVerifiedSourceAndMissingIsNeverZero() { // MS-22-T02
        Ctx c = ctx();
        UUID r1 = verifiedResult(c, "spec:q-1");
        var noMethod = svc.receive(c.as(c.verifier()), cmd(r1, "iso:Q", KPN, CEFTRIAXONE, null, "CLSI-M100-36", "R"));
        assertEquals("QUARANTINED", noMethod.state()); assertEquals("MISSING_METHOD", noMethod.quarantineReason());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.validate(c.as(c.amr()), noMethod.observationId(), "VALIDATE", null));
        assertEquals(1, denials(c.tenant(), "MISSING_METHOD"));
        var noBp = svc.receive(c.as(c.verifier()), cmd(r1, "iso:Q", KPN, CIPRO, "AUTOMATED", " ", "S"));
        assertEquals("MISSING_BREAKPOINT_VERSION", noBp.quarantineReason());
        assertEquals("REJECTED", svc.validate(c.as(c.amr()), noBp.observationId(), "REJECT", "missing_breakpoint").state(), "a quarantined observation can be rejected");
        // The receiver cannot validate their own observation.
        String dual = subject("dual"); grant(c.tenant(), dual, "lab_verifier", P); grant(c.tenant(), dual, "amr_officer", P);
        UUID r2 = verifiedResult(c, "spec:q-2");
        var mine = svc.receive(c.as(dual), cmd(r2, "iso:D", KPN, CEFTRIAXONE, "BROTH_MICRODILUTION", "EUCAST-2026", "R"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.validate(c.as(dual), mine.observationId(), "VALIDATE", null));
        assertEquals(1, denials(c.tenant(), "SELF_VALIDATION"));
        // Only a verified effective laboratory result can be a source.
        var unverified = lab.receive(c.as(c.labOfficer()), new LaboratoryService.ReceiveCommand(UUID.randomUUID(), "spec:q-3", "AST-PANEL", "https://synthetic.example/lab-tests", "AST", "panel", "POSITIVE", "FINAL", 1));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.receive(c.as(c.verifier()), cmd(unverified.resultId(), "iso:U", KPN, CEFTRIAXONE, "AUTOMATED", "EUCAST-2026", "R")));
        assertEquals(1, denials(c.tenant(), "LAB_RESULT_NOT_VERIFIED"));
        // An amended result verified after receipt supersedes the source: the observation can no longer be validated.
        UUID r4 = verifiedResult(c, "spec:q-4");
        var pending = svc.receive(c.as(c.verifier()), cmd(r4, "iso:S", KPN, CEFTRIAXONE, "AUTOMATED", "EUCAST-2026", "R"));
        var amended = lab.receive(c.as(c.labOfficer()), new LaboratoryService.ReceiveCommand(UUID.randomUUID(), "spec:q-4", "AST-PANEL", "https://synthetic.example/lab-tests", "AST", "panel-2", "POSITIVE", "AMENDED", 2));
        lab.verify(c.as(c.verifier2()), amended.resultId(), "VERIFY", null);
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.validate(c.as(c.amr()), pending.observationId(), "VALIDATE", null));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.receive(c.as(c.verifier()), cmd(r4, "iso:S", KPN, CIPRO, "AUTOMATED", "EUCAST-2026", "R")));
        assertEquals(2, denials(c.tenant(), "LAB_RESULT_SUPERSEDED"));
        // Code formats are checked against the code systems.
        assertThrows(IllegalArgumentException.class, () -> svc.receive(c.as(c.verifier()), cmd(r1, "iso:X", "E.COLI", CEFTRIAXONE, "AUTOMATED", "EUCAST-2026", "R")));
        assertThrows(IllegalArgumentException.class, () -> svc.receive(c.as(c.verifier()), cmd(r1, "iso:X", ECOLI, "CEFTRIAXONE", "AUTOMATED", "EUCAST-2026", "R")));
        // Aggregates: approved definition only, nothing to count is refused, the submitter cannot approve, approval needs step-up.
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.submitAggregate(c.as(c.amr()), UUID.randomUUID(), period(), "scope:national", "MY_OWN_RULE"));
        assertEquals(1, denials(c.tenant(), "DEFINITION_NOT_APPROVED"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.submitAggregate(c.as(c.amr()), UUID.randomUUID(), "2001-01", "scope:national", "FIRST_ISOLATE_MONTHLY_V1"));
        assertEquals(1, denials(c.tenant(), "NO_VALIDATED_OBSERVATIONS"));
        svc.validate(c.as(c.amr()), mine.observationId(), "VALIDATE", null);
        UUID agg = UUID.randomUUID();
        svc.submitAggregate(c.as(c.amr()), agg, period(), "scope:national", "FIRST_ISOLATE_MONTHLY_V1");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decideAggregate(c.as(c.amr()), agg, "APPROVE", "approval:self"));
        assertEquals(1, denials(c.tenant(), "SELF_APPROVAL"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decideAggregate(principal(c.tenant(), c.amr2(), false), agg, "APPROVE", "approval:nomfa"), "step-up required");
        assertEquals("RETURNED", svc.decideAggregate(c.as(c.amr2()), agg, "RETURN", "approval:return").state());
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.decideAggregate(c.as(c.amr2()), agg, "APPROVE", "approval:late"));
        assertEquals(0, svc.report(c.as(c.amr()), null).approved().size(), "a returned aggregate shows no rate");
        // Missing is never zero.
        var empty = svc.report(c.as(c.amr()), "2001-01");
        assertEquals(0, empty.completeness().received()); assertNull(empty.completeness().completenessPercent());
        assertThrows(Exception.class, () -> adminSql("update amr_observation set interpretation='S' where tenant_id=?", c.tenant()), "evidence tables refuse updates");
        assertThrows(Exception.class, () -> adminSql("delete from amr_aggregate_event where tenant_id=?", c.tenant()));
    }

    @Test void replayConflictTenantIsolationAndRoleDenial() { // MS-22-T03
        Ctx c = ctx(); Ctx other = ctx();
        UUID r1 = verifiedResult(c, "spec:t-1");
        ReceiveCommand first = cmd(r1, "iso:T", ECOLI, CEFTRIAXONE, "GRADIENT_STRIP", "EUCAST-2026", "R");
        var o = svc.receive(c.as(c.verifier()), first);
        var changed = new ReceiveCommand(first.observationId(), r1, "iso:T", ECOLI, CEFTRIAXONE, "GRADIENT_STRIP", "EUCAST-2026", "S", today());
        assertEquals("REQUEST_ID_REUSED", assertThrows(FoundationExceptions.Conflict.class, () -> svc.receive(c.as(c.verifier()), changed)).getMessage());
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.receive(c.as(c.verifier()), cmd(r1, "iso:T", ECOLI, CEFTRIAXONE, "GRADIENT_STRIP", "EUCAST-2026", "S")), "one observation per result and antimicrobial");
        // Another tenant sees nothing and cannot use this tenant's laboratory result.
        assertThrows(FoundationExceptions.Missing.class, () -> svc.detail(other.as(other.amr()), o.observationId()));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.receive(other.as(other.verifier()), cmd(r1, "iso:T", ECOLI, CIPRO, "AUTOMATED", "EUCAST-2026", "R")));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.validate(other.as(other.amr()), o.observationId(), "VALIDATE", null));
        assertEquals(0, svc.observations(other.as(other.amr()), null, null).size());
        // Role denial: a lab verifier cannot validate or approve; an AMR officer cannot receive; an outsider reads nothing.
        assertThrows(FoundationExceptions.Denied.class, () -> svc.validate(c.as(c.verifier()), o.observationId(), "VALIDATE", null));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.receive(c.as(c.amr()), cmd(r1, "iso:T", ECOLI, CIPRO, "AUTOMATED", "EUCAST-2026", "R")));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.submitAggregate(c.as(c.verifier()), UUID.randomUUID(), period(), "scope:national", "FIRST_ISOLATE_MONTHLY_V1"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.observations(c.as(c.outsider()), null, null));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.report(c.as(c.outsider()), null));
        assertEquals(1, adminCount("select count(*) from amr_observation where tenant_id=?", c.tenant()), "refusals record nothing");
        // Aggregate replay and conflicting reuse.
        svc.validate(c.as(c.amr()), o.observationId(), "VALIDATE", null);
        UUID agg = UUID.randomUUID();
        var a = svc.submitAggregate(c.as(c.amr()), agg, period(), "scope:national", "FIRST_ISOLATE_MONTHLY_V1");
        assertEquals(a, svc.submitAggregate(c.as(c.amr()), agg, period(), "scope:national", "FIRST_ISOLATE_MONTHLY_V1"));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.submitAggregate(c.as(c.amr()), agg, period(), "scope:region-1", "FIRST_ISOLATE_MONTHLY_V1"));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.aggregateDetail(other.as(other.amr()), agg));
        assertEquals(0, svc.aggregates(other.as(other.amr())).size());
    }

    @Test void supersededLabSourceIsNeitherCountedNorAPriorDuplicate() { // MS-22-T04 (review: amended source after validation)
        Ctx c = ctx();
        UUID r1 = verifiedResult(c, "spec:amend-1");
        var old = validated(c, r1, "iso:M", ECOLI, CEFTRIAXONE, "R");
        assertTrue(old.counted());
        var amended = lab.receive(c.as(c.labOfficer()), new LaboratoryService.ReceiveCommand(UUID.randomUUID(), "spec:amend-1", "AST-PANEL", "https://synthetic.example/lab-tests", "AST", "panel-2", "POSITIVE", "AMENDED", 2));
        lab.verify(c.as(c.verifier2()), amended.resultId(), "VERIFY", null);
        var corrected = validated(c, amended.resultId(), "iso:M", ECOLI, CEFTRIAXONE, "S");
        assertFalse(corrected.duplicate(), "the superseded observation is not the first isolate");
        assertTrue(corrected.counted());
        assertFalse(svc.detail(c.as(c.amr()), old.observationId()).counted(), "a superseded source is not counted");
        var a = svc.submitAggregate(c.as(c.amr()), UUID.randomUUID(), period(), "scope:national", "FIRST_ISOLATE_MONTHLY_V1");
        assertEquals(1, a.observations());
        var row = a.rows().getFirst();
        assertEquals(1, row.tested()); assertEquals(0, row.resistant()); assertEquals(1, row.susceptible());
        assertEquals(1, svc.report(c.as(c.amr()), period()).completeness().counted());
    }

    @Test void stateFilterAppliesBeforeTheListLimit() { // MS-22-T05 (review: older pending hidden by 300 newer)
        Ctx c = ctx();
        UUID r1 = verifiedResult(c, "spec:queue-1");
        var pending = svc.receive(c.as(c.verifier()), cmd(r1, "iso:P", ECOLI, CEFTRIAXONE, "AUTOMATED", "EUCAST-2026", "R"));
        UUID r2 = verifiedResult(c, "spec:queue-2");
        adminSql("insert into amr_observation(tenant_id,observation_id,lab_result_id,isolate_ref,organism_code,antimicrobial_code,method,breakpoint_version,interpretation,collected_on,period,quarantine_reason,received_by)"
            + " select ?, gen_random_uuid(), ?, 'iso:bulk', '" + ECOLI + "', 'J01ZZ' || g, null, 'EUCAST-2026', 'S', current_date, ?, 'MISSING_METHOD', 'fixture' from generate_series(1,300) g",
            c.tenant(), r2, period());
        var received = svc.observations(c.as(c.amr()), period(), "RECEIVED");
        assertEquals(1, received.size()); assertEquals(pending.observationId(), received.getFirst().observationId());
        assertEquals(300, svc.observations(c.as(c.amr()), period(), "QUARANTINED").size());
        var firstPage = svc.observationsPage(c.as(c.amr()), period(), null, null, null);
        assertEquals(200, firstPage.items().size()); assertNotNull(firstPage.nextCursor());
        assertEquals(301, svc.observations(c.as(c.amr()), period(), null).size(), "the array method walks every page");
    }

    @Test void codesOutsideTheActiveReleaseCannotBeValidatedOrCounted() { // MS-22 code-set enforcement
        Ctx c = ctx();
        UUID r = verifiedResult(c, "spec:amr-code");
        // 3092008 is a well-formed SNOMED identifier that is not in this tenant's active release.
        var o = svc.receive(c.as(c.verifier()), cmd(r, "iso:Z", "3092008", CEFTRIAXONE, "DISK_DIFFUSION", "EUCAST-2026", "R"));
        assertEquals("NOT_IN_ACTIVE_RELEASE", o.organismCodeSet());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.validate(c.as(c.amr()), o.observationId(), "VALIDATE", null));
        assertEquals("REJECTED", svc.validate(c.as(c.amr()), o.observationId(), "REJECT", "code_not_released").state(), "it can still be rejected");
        var drug = svc.receive(c.as(c.verifier()), cmd(r, "iso:Z", ECOLI, "J01CA04", "DISK_DIFFUSION", "EUCAST-2026", "R"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.validate(c.as(c.amr()), drug.observationId(), "VALIDATE", null));
        assertEquals(1, denials(c.tenant(), "ANTIMICROBIAL_CODE_NOT_IN_ACTIVE_RELEASE"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.submitAggregate(c.as(c.amr()), UUID.randomUUID(), period(), "scope:national", "FIRST_ISOLATE_MONTHLY_V1"), "nothing validated, nothing to aggregate");
    }

    @Test void aggregateScopeIsStructuredNationalOrOneActiveFacility() { // MS-22 structured scope
        Ctx c = ctx();
        UUID f1 = activeFacility(c.tenant()), f2 = activeFacility(c.tenant());
        UUID r1 = verifiedResult(c, "spec:fac-1"), r2 = verifiedResult(c, "spec:fac-2");
        var a = svc.receive(c.as(c.verifier()), new ReceiveCommand(UUID.randomUUID(), r1, "iso:F1", ECOLI, CEFTRIAXONE, "DISK_DIFFUSION", "EUCAST-2026", "R", today(), f1));
        svc.validate(c.as(c.amr()), a.observationId(), "VALIDATE", null);
        var b = svc.receive(c.as(c.verifier()), new ReceiveCommand(UUID.randomUUID(), r2, "iso:F2", ECOLI, CEFTRIAXONE, "DISK_DIFFUSION", "EUCAST-2026", "S", today(), f2));
        svc.validate(c.as(c.amr()), b.observationId(), "VALIDATE", null);
        assertEquals(1, svc.submitAggregate(c.as(c.amr()), UUID.randomUUID(), period(), "facility:" + f1, "FIRST_ISOLATE_MONTHLY_V1").observations());
        assertEquals(2, svc.submitAggregate(c.as(c.amr()), UUID.randomUUID(), period(), "scope:national", "FIRST_ISOLATE_MONTHLY_V1").observations());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.submitAggregate(c.as(c.amr()), UUID.randomUUID(), period(), "scope:region-1", "FIRST_ISOLATE_MONTHLY_V1"), "free-text scope refused");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.submitAggregate(c.as(c.amr()), UUID.randomUUID(), period(), "facility:" + UUID.randomUUID(), "FIRST_ISOLATE_MONTHLY_V1"), "unknown facility refused");
        UUID r3 = verifiedResult(c, "spec:fac-3");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.receive(c.as(c.verifier()), new ReceiveCommand(UUID.randomUUID(), r3, "iso:F3", ECOLI, CIPRO, "DISK_DIFFUSION", "EUCAST-2026", "S", today(), UUID.randomUUID())));
        // An activated facility whose licence has expired is not eligible for official reporting (FacilityService.eligibleForOfficialReports).
        UUID lapsed = activeFacility(c.tenant());
        adminSql("insert into facility_submission(tenant_id,facility_ref,revision,official_code,authority_ref,registry_basis,licence_ref,licence_expiry,geography_code,representative_ref,submitted_by) values (?,?,2,?,'authority:syn','NATIONAL_REGISTRY','lic:syn2',current_date-1,'CM-SYN','rep:syn','fixture')",
            c.tenant(), lapsed, "SYN2-" + lapsed.toString().substring(0, 8));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.receive(c.as(c.verifier()), new ReceiveCommand(UUID.randomUUID(), r3, "iso:F3", ECOLI, CIPRO, "DISK_DIFFUSION", "EUCAST-2026", "S", today(), lapsed)), "expired licence");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.submitAggregate(c.as(c.amr()), UUID.randomUUID(), period(), "facility:" + lapsed, "FIRST_ISOLATE_MONTHLY_V1"), "expired licence");
    }
}

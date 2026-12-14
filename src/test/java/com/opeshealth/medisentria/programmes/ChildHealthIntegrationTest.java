package com.opeshealth.medisentria.programmes;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.programmes.ChildHealthService.*;
import com.opeshealth.medisentria.reporting.PackService;
import com.opeshealth.medisentria.reporting.PackService.DraftCommand;
import com.opeshealth.medisentria.reporting.PackService.FixtureDef;
import com.opeshealth.medisentria.surveillance.SurveillanceService;
import com.opeshealth.medisentria.surveillance.SurveillanceService.PolicyCommand;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * MS-20-T01..T03 as component proofs against PostgreSQL. The programme pack is built through the real MS-35 flow (workflow, form and code set release are
 * privileged fixtures standing in for their owning modules, as in the pack and HIV tests). The approved under-five denominator is a privileged MS-02 fixture.
 * The criteria thresholds are synthetic test values, not clinical guidance. Synthetic data only; scenarios stay PARTIAL.
 */
class ChildHealthIntegrationTest extends FoundationTestBase {
    @Autowired SurveillanceService svc;
    @Autowired PackService packs;
    @Autowired ImmunisationService imm;
    @Autowired ChildHealthService ch;

    private record Ctx(UUID tenant, String officer, String chw, String chw2, String clinician, String clinician2) {
        Principal as(String who) { return principal(tenant, who); }
    }

    private Ctx ctx(boolean withPack) {
        UUID t = UUID.randomUUID();
        String pro = subject("pol"), apr = subject("apr"), stew = subject("stew"), sign = subject("sign"), gov = subject("gov");
        String off = subject("cho"), w = subject("chw"), w2 = subject("chw2"), cl = subject("clin"), cl2 = subject("clin2");
        grant(t, pro, "government_reviewer", "disease_surveillance"); grant(t, apr, "government_reviewer", "disease_surveillance");
        grant(t, stew, "programme_steward", "programme_definitions"); grant(t, sign, "clinical_reviewer", "programme_definitions"); grant(t, gov, "government_reviewer", "programme_definitions");
        grant(t, off, "child_health_officer", "child_health_programme"); grant(t, w, "chw", "child_health_programme"); grant(t, w2, "chw", "child_health_programme");
        grant(t, cl, "assigned_clinician", "child_health_programme"); grant(t, cl2, "assigned_clinician", "child_health_programme");
        if (withPack) {
            UUID pol = UUID.randomUUID();
            svc.proposePolicy(principal(t, pro), new PolicyCommand(pol, "ICD-10-WHO", "2019", "E43", 24, "basis", 30));
            svc.decidePolicy(principal(t, apr), pol, "APPROVE", "approval:syn");
            UUID other = UUID.randomUUID();
            svc.proposePolicy(principal(t, pro), new PolicyCommand(other, "ICD-10-WHO", "2019", "A00", 24, "basis", 30));
            svc.decidePolicy(principal(t, apr), other, "APPROVE", "approval:syn-other");
            UUID wf = UUID.randomUUID(), fm = UUID.randomUUID(), rel = UUID.randomUUID();
            adminSql("insert into wf_definition(tenant_id,def_id,workflow_key,version,proposed_by) values (?,?,?,1,'fixture')", t, wf, "wf" + wf.toString().substring(0, 8));
            adminSql("insert into wf_definition_event(tenant_id,def_id,state,approval_ref,actor) values (?,?,'APPROVED','approval:wf','fixture-approver')", t, wf);
            adminSql("insert into fm_form(tenant_id,form_id,form_key,version,proposed_by) values (?,?,?,1,'fixture')", t, fm, "form" + fm.toString().substring(0, 8));
            adminSql("insert into fm_form_event(tenant_id,form_id,state,approval_ref,actor) values (?,?,'APPROVED','approval:form','fixture-approver')", t, fm);
            String system = "urn:syn:codes:" + rel.toString().substring(0, 8);
            adminSql("insert into terminology_release(tenant_id,release_id,system_uri,version,edition,source_licence,content_sha256,imported_by) values (?,?,?,'1','SYN','synthetic',?,'fixture')", t, rel, system, "a".repeat(64));
            adminSql("insert into terminology_active(tenant_id,system_uri,release_id,action,approval_ref,content_sha256,actor) values (?,?,?,'PUBLISH','approval:ts',?,'fixture-approver')", t, system, rel, "a".repeat(64));
            UUID pack = UUID.randomUUID();
            packs.draft(principal(t, stew), new DraftCommand(pack, "child-health", "v1", "SYNTHETIC", pol, wf, fm, rel, "report-policy:child-screening",
                List.of(new FixtureDef("f1", "Notified in time", "ICD-10-WHO", "2019", "E43", 12, true, true), new FixtureDef("f2", "Other condition", "ICD-10-WHO", "2019", "A00", null, false, null))));
            packs.runFixtures(principal(t, stew), pack, UUID.randomUUID());
            packs.clinicalSignOff(principal(t, sign), pack, "approval:clinical:child");
            packs.authorityApproval(principal(t, gov), pack, "approval:authority:child");
            packs.activate(principal(t, stew), pack, "approval:activate:child", LocalDate.now());
        }
        return new Ctx(t, off, w, w2, cl, cl2);
    }

    /** Synthetic thresholds for the test only. */
    static final List<RuleInput> RULES = List.of(
        new RuleInput("MUAC", "mm", "TAPE", 6, 59, null, new BigDecimal("115"), "SYN_SEVERE_FLAG"),
        new RuleInput("MUAC", "mm", "TAPE", 6, 59, new BigDecimal("115"), new BigDecimal("125"), "SYN_MODERATE_FLAG"));

    private UUID approvedCriteria(Ctx c) {
        UUID id = UUID.randomUUID();
        ch.proposeCriteria(c.as(c.officer()), id, "syn-criteria-1", RULES);
        assertEquals("APPROVED", ch.decideCriteria(c.as(c.clinician()), id, "APPROVE", "approval:criteria").state());
        return id;
    }
    private ChildCommand child(String fam, String giv, LocalDate born, UUID immPerson) { return new ChildCommand(UUID.randomUUID(), fam, giv, born, "female", "SYN-CH-D1", immPerson); }
    private MeasurementCommand muac(String mm, String evidence) { return new MeasurementCommand(UUID.randomUUID(), "MUAC", new BigDecimal(mm), "mm", "TAPE", evidence, LocalDate.now().minusDays(1)); }

    @Test void criteriaProposeDecideIsReadableByStaffButSeparatedScopedAndRoleChecked() { // MS-20-T02 criteria propose -> decide UI
        Ctx c = ctx(true), other = ctx(true);
        String both = subject("both");
        grant(c.tenant(), both, "child_health_officer", "child_health_programme"); grant(c.tenant(), both, "assigned_clinician", "child_health_programme");
        UUID mine = UUID.randomUUID();
        ch.proposeCriteria(c.as(both), mine, "syn-criteria-self", RULES);
        assertThrows(FoundationExceptions.Rejected.class, () -> ch.decideCriteria(c.as(both), mine, "APPROVE", "approval:self"), "the proposer never decides their own proposal");
        assertEquals("PROPOSED", ch.criteriaSets(c.as(c.chw())).getFirst().state(), "community health workers can read the criteria list");
        assertThrows(FoundationExceptions.Denied.class, () -> ch.decideCriteria(c.as(c.chw()), mine, "APPROVE", "approval:chw"), "reading staff cannot decide");
        assertThrows(FoundationExceptions.Denied.class, () -> ch.proposeCriteria(c.as(c.clinician()), UUID.randomUUID(), "syn-criteria-clin", RULES), "a clinician does not propose");
        assertTrue(ch.criteriaSets(other.as(other.officer())).isEmpty(), "another tenant sees none of these criteria");
        assertThrows(FoundationExceptions.Missing.class, () -> ch.decideCriteria(other.as(other.clinician()), mine, "APPROVE", "approval:x"), "another tenant cannot decide");
        var decided = ch.decideCriteria(c.as(c.clinician()), mine, "REJECT", "approval:reject");
        assertEquals("REJECTED", decided.state()); assertEquals(c.clinician(), decided.decidedBy()); assertEquals("approval:reject", decided.approvalRef());
        assertTrue(denials(c.tenant(), "NO_ACTIVE_GRANT") >= 2);
    }

    @Test void recordVerifiedEvidenceEvaluateAgainstApprovedCriteriaReferAndReviewOutcome() { // MS-20-T01
        Ctx c = ctx(true);
        approvedCriteria(c);
        assertEquals("v1", ch.criteriaSets(c.as(c.officer())).getFirst().packVersion());
        String[] fam = { "Abena", "Bisong", "Chinda", "Dikongue", "Ekane", "Fomena" };
        UUID first = null, firstEval = null;
        for (int i = 0; i < 6; i++) {
            var reg = ch.register(c.as(c.chw()), child(fam[i], "Syn" + i, LocalDate.now().minusMonths(12 + i * 5).minusDays(i), null), null);
            assertEquals("CREATED", reg.outcome());
            var m = muac(i == 0 ? "110" : "140", "evidence:card-" + i);
            var v = ch.recordMeasurement(c.as(c.chw()), reg.childId(), m);
            assertEquals("AWAITING_VERIFICATION", v.status());
            assertTrue(v.measurements().getFirst().ageAtEventMonths() >= 11);
            ch.verifyMeasurement(c.as(c.clinician()), reg.childId(), m.measurementId(), "VERIFIED", "SOURCE_CHECKED");
            UUID ev = UUID.randomUUID();
            var e = ch.evaluate(c.as(c.officer()), reg.childId(), m.measurementId(), ev);
            assertEquals("syn-criteria-1", e.measurements().getFirst().criteriaVersion());
            assertEquals(i == 0 ? "SYN_SEVERE_FLAG" : ChildHealthRules.NONE_MET, e.measurements().getFirst().classification());
            if (i == 0) { first = reg.childId(); firstEval = ev; }
        }
        var r = ch.assignReferral(c.as(c.officer()), first, UUID.randomUUID(), firstEval, "referral:syn-1", c.chw2(), LocalDate.now().plusDays(3));
        assertEquals("REFERRAL_OPEN", r.status()); assertEquals(c.chw2(), r.referrals().getFirst().assignee());
        var done = ch.recordOutcome(c.as(c.chw2()), first, r.referrals().getFirst().referralId(), "COMPLETED", "ATTENDED_FACILITY");
        assertEquals("REFERRAL_CLOSED", done.status()); assertEquals("COMPLETED", done.referrals().getFirst().outcome());
        // An unverified measurement on another child is not counted as screened.
        var extra = ch.register(c.as(c.officer()), child("Gwet", "Syn9", LocalDate.now().minusMonths(30), null), null);
        ch.recordMeasurement(c.as(c.chw()), extra.childId(), muac("130", "evidence:card-9"));
        UUID popVersion = UUID.randomUUID();
        adminSql("insert into pop_version(tenant_id,version_id,reference_year,kind,source,method,confidence_level,content_hash,line_count,created_by) values (?,?,?,'ESTIMATE','census:synthetic','synthetic',95,?,1,'fixture')",
            c.tenant(), popVersion, LocalDate.now().getYear(), "b".repeat(64));
        adminSql("insert into pop_line(tenant_id,version_id,area_code,age_band,sex,population,ci_lower,ci_upper) values (?,?,'SYN-CH-D1','0-4','all',100,90,110)", c.tenant(), popVersion);
        adminSql("insert into pop_event(tenant_id,version_id,state,approval_ref,actor) values (?,?,'APPROVED','approval:pop','fixture-approver')", c.tenant(), popVersion);
        var rep = ch.report(c.as(c.officer()), null, null, "SYN-CH-D1", null);
        assertEquals("syn-criteria-1", rep.definitionVersion()); assertEquals("v1", rep.packVersion());
        assertEquals(7L, rep.cells().get(0).value());
        assertEquals(6L, rep.cells().get(2).value(), "only verified measurements count as screening");
        assertTrue(rep.cells().get(3).suppressed(), "one referral is a small cell");
        assertTrue(rep.denominatorAvailable()); assertEquals("6.0", rep.screeningCoveragePercent());
        assertNull(rep.referralCompletionPercent(), "a percentage would reveal small cells");
        assertEquals(1, rep.unverifiedMeasurements()); assertNotNull(rep.sourceWatermark());
        var noDenominator = ch.report(c.as(c.chw()), null, null, "SYN-CH-OTHER", null);
        assertFalse(noDenominator.denominatorAvailable()); assertNull(noDenominator.screeningCoveragePercent(), "missing denominator is not zero");
        assertEquals(0L, noDenominator.cells().get(0).value(), "zero is a true zero and is shown");
        var page = ch.list(c.as(c.clinician()), "REFERRAL_CLOSED", null, null, null);
        assertEquals(1, page.items().size()); assertEquals(0, page.openReferrals());
        assertEquals(1, ch.list(c.as(c.chw()), null, null, null, "abena").items().size());
    }

    @Test void noUnvalidatedClassificationAndProvenanceAndUnitsRequired() { // MS-20-T02
        Ctx c = ctx(true);
        var reg = ch.register(c.as(c.chw()), child("Hapi", "Syn", LocalDate.now().minusMonths(20), null), null);
        UUID id = reg.childId();
        // Units and provenance are required; the wrong unit is refused, nothing is converted.
        assertThrows(FoundationExceptions.Rejected.class, () -> ch.recordMeasurement(c.as(c.chw()), id, new MeasurementCommand(UUID.randomUUID(), "MUAC", new BigDecimal("110"), null, "TAPE", "evidence:x", LocalDate.now())));
        assertThrows(FoundationExceptions.Rejected.class, () -> ch.recordMeasurement(c.as(c.chw()), id, new MeasurementCommand(UUID.randomUUID(), "MUAC", new BigDecimal("110"), "mm", "TAPE", null, LocalDate.now())));
        assertThrows(FoundationExceptions.Rejected.class, () -> ch.recordMeasurement(c.as(c.chw()), id, new MeasurementCommand(UUID.randomUUID(), "MUAC", new BigDecimal("110"), "kg", "TAPE", "evidence:x", LocalDate.now())));
        assertThrows(FoundationExceptions.Rejected.class, () -> ch.recordMeasurement(c.as(c.chw()), id, new MeasurementCommand(UUID.randomUUID(), "MUAC", new BigDecimal("110"), "mm", "TAPE", "evidence:x", LocalDate.now().plusDays(2))));
        assertThrows(FoundationExceptions.Rejected.class, () -> ch.recordMeasurement(c.as(c.chw()), id, new MeasurementCommand(UUID.randomUUID(), "MUAC", new BigDecimal("110"), "mm", "TAPE", "evidence:x", LocalDate.now().minusMonths(40))));
        assertEquals(0, adminCount("select count(*) from ch_measurement where tenant_id=?", c.tenant()));
        var m = muac("110", "evidence:card");
        ch.recordMeasurement(c.as(c.chw()), id, m);
        // Not verified, so not evaluated; no self verification.
        assertThrows(FoundationExceptions.Rejected.class, () -> ch.evaluate(c.as(c.officer()), id, m.measurementId(), UUID.randomUUID()));
        ch.verifyMeasurement(c.as(c.clinician()), id, m.measurementId(), "VERIFIED", "SOURCE_CHECKED");
        // No approved criteria: nothing is classified.
        assertThrows(FoundationExceptions.Rejected.class, () -> ch.evaluate(c.as(c.officer()), id, m.measurementId(), UUID.randomUUID()));
        // Criteria cannot be approved by the proposer, and a structurally unsafe proposal is refused.
        UUID crit = UUID.randomUUID();
        ch.proposeCriteria(c.as(c.officer()), crit, "syn-criteria-2", RULES);
        assertThrows(IllegalArgumentException.class, () -> ch.proposeCriteria(c.as(c.officer()), UUID.randomUUID(), "syn-bad", List.of(new RuleInput("MUAC", "kg", "TAPE", 6, 59, null, BigDecimal.ONE, "X_FLAG"))));
        assertThrows(FoundationExceptions.Denied.class, () -> ch.decideCriteria(principal(c.tenant(), c.clinician(), false), crit, "APPROVE", "approval:x"));
        ch.decideCriteria(c.as(c.clinician()), crit, "APPROVE", "approval:criteria");
        assertThrows(FoundationExceptions.Conflict.class, () -> ch.decideCriteria(c.as(c.clinician2()), crit, "REJECT", "approval:y"));
        // A measurement kind with no applicable approved rule is refused, not classified.
        var w = new MeasurementCommand(UUID.randomUUID(), "WEIGHT", new BigDecimal("9.5"), "kg", "SCALE", "evidence:scale", LocalDate.now());
        ch.recordMeasurement(c.as(c.chw()), id, w);
        ch.verifyMeasurement(c.as(c.clinician()), id, w.measurementId(), "VERIFIED", "SOURCE_CHECKED");
        assertThrows(FoundationExceptions.Rejected.class, () -> ch.evaluate(c.as(c.officer()), id, w.measurementId(), UUID.randomUUID()));
        assertEquals(0, adminCount("select count(*) from ch_evaluation where tenant_id=?", c.tenant()));
        // No referral when no criterion met; no self assignment; assignee must be authorised; only the assignee records the outcome.
        UUID ev = UUID.randomUUID();
        ch.evaluate(c.as(c.officer()), id, m.measurementId(), ev);
        assertThrows(FoundationExceptions.Rejected.class, () -> ch.assignReferral(c.as(c.officer()), id, UUID.randomUUID(), ev, "referral:a", c.officer(), LocalDate.now().plusDays(1)));
        assertThrows(FoundationExceptions.Rejected.class, () -> ch.assignReferral(c.as(c.officer()), id, UUID.randomUUID(), ev, "referral:b", subject("stranger"), LocalDate.now().plusDays(1)));
        var r = ch.assignReferral(c.as(c.officer()), id, UUID.randomUUID(), ev, "referral:c", c.chw2(), LocalDate.now().plusDays(1));
        UUID ref = r.referrals().getFirst().referralId();
        assertThrows(FoundationExceptions.Rejected.class, () -> ch.recordOutcome(c.as(c.chw()), id, ref, "COMPLETED", "ATTENDED_FACILITY"));
        // The database itself refuses changes to evidence.
        assertThrows(Exception.class, () -> adminSql("update ch_measurement set unit='kg' where tenant_id=?", c.tenant()));
        // Criteria approval needs an active programme pack.
        Ctx bare = ctx(false);
        UUID bc = UUID.randomUUID();
        ch.proposeCriteria(bare.as(bare.officer()), bc, "syn-criteria-3", RULES);
        assertThrows(FoundationExceptions.Rejected.class, () -> ch.decideCriteria(bare.as(bare.clinician()), bc, "APPROVE", "approval:z"));
        assertTrue(denials(c.tenant(), "UNIT_REQUIRED") >= 1); assertTrue(denials(c.tenant(), "PROVENANCE_REQUIRED") >= 1);
        assertTrue(denials(c.tenant(), "MEASUREMENT_NOT_VERIFIED") >= 1); assertTrue(denials(c.tenant(), "NO_APPROVED_CRITERIA") >= 1);
        assertTrue(denials(c.tenant(), "NO_APPLICABLE_CRITERION") >= 1); assertTrue(denials(bare.tenant(), "NO_ACTIVE_PACK") >= 1);
    }

    @Test void replayConflictMatcherTenantIsolationAndRoleDenial() { // MS-20-T03
        Ctx a = ctx(true), b = ctx(true);
        LocalDate born = LocalDate.now().minusMonths(18);
        var cmd = child("Ivanga", "Synthia", born, null);
        var reg = ch.register(a.as(a.chw()), cmd, null);
        assertEquals(reg, ch.register(a.as(a.chw()), cmd, null), "replay returns the stored registration");
        assertThrows(FoundationExceptions.Conflict.class, () -> ch.register(a.as(a.chw()), new ChildCommand(cmd.requestId(), "Other", "Name", born, "female", "SYN-CH-D1", null), null));
        // The HealthCore matcher absorbs the same child registered again.
        assertEquals(reg.childId(), ch.register(a.as(a.chw()), child("Ivanga", "Synthia", born, null), null).childId());
        // An unknown immunisation person cannot be linked; a real MS-11 person can.
        assertThrows(FoundationExceptions.Rejected.class, () -> ch.register(a.as(a.chw()), child("Jengu", "Syn", born.minusDays(3), UUID.randomUUID()), null));
        String vac = subject("vac"); grant(a.tenant(), vac, "vaccinator", "immunisation_programme");
        var person = imm.registerPerson(a.as(vac), new ImmunisationService.PersonCommand(UUID.randomUUID(), "Kotto", "Syn", born.minusDays(5), "female", null), null);
        var linked = ch.register(a.as(a.chw()), child("Kotto", "Syn", born.minusDays(5), person.personId()), null);
        assertTrue(ch.detail(a.as(a.chw()), linked.childId()).immunisation().linked());
        var m = muac("110", "evidence:card");
        ch.recordMeasurement(a.as(a.chw()), reg.childId(), m);
        ch.recordMeasurement(a.as(a.chw()), reg.childId(), m); // identical replay
        assertThrows(FoundationExceptions.Conflict.class, () -> ch.recordMeasurement(a.as(a.chw()), reg.childId(), new MeasurementCommand(m.measurementId(), "MUAC", new BigDecimal("111"), "mm", "TAPE", "evidence:card", m.measuredOn())));
        assertEquals(1, ch.detail(a.as(a.officer()), reg.childId()).measurements().size());
        ch.verifyMeasurement(a.as(a.clinician()), reg.childId(), m.measurementId(), "VERIFIED", "SOURCE_CHECKED");
        ch.verifyMeasurement(a.as(a.clinician()), reg.childId(), m.measurementId(), "VERIFIED", "SOURCE_CHECKED");
        assertThrows(FoundationExceptions.Conflict.class, () -> ch.verifyMeasurement(a.as(a.clinician2()), reg.childId(), m.measurementId(), "REJECTED", "SOURCE_CHECKED"));
        approvedCriteria(a);
        UUID ev = UUID.randomUUID();
        ch.evaluate(a.as(a.officer()), reg.childId(), m.measurementId(), ev);
        ch.evaluate(a.as(a.officer()), reg.childId(), m.measurementId(), ev);
        assertThrows(FoundationExceptions.Conflict.class, () -> ch.evaluate(a.as(a.officer()), reg.childId(), m.measurementId(), UUID.randomUUID()));
        // Tenant isolation: tenant b cannot see or act on tenant a's child.
        assertThrows(FoundationExceptions.Missing.class, () -> ch.detail(b.as(b.officer()), reg.childId()));
        assertThrows(FoundationExceptions.Missing.class, () -> ch.recordMeasurement(b.as(b.chw()), reg.childId(), muac("120", "evidence:x")));
        assertEquals(0, ch.list(b.as(b.officer()), null, null, null, null).items().size());
        // Role denials are audited.
        assertThrows(FoundationExceptions.Denied.class, () -> ch.verifyMeasurement(a.as(a.chw()), reg.childId(), m.measurementId(), "VERIFIED", "SOURCE_CHECKED"));
        assertThrows(FoundationExceptions.Denied.class, () -> ch.proposeCriteria(a.as(a.chw()), UUID.randomUUID(), "syn-x", RULES));
        assertThrows(FoundationExceptions.Denied.class, () -> ch.list(a.as(subject("none")), null, null, null, null));
        assertTrue(denials(a.tenant(), "NO_ACTIVE_GRANT") >= 3);
    }

    /** Codex review: the status filter must apply before the 200-row LIMIT, and referral aggregates must honour the reporting period. */
    @Test void listStatusFilterAppliesBeforeLimitAndReferralAggregatesHonourPeriod() {
        Ctx c = ctx(true);
        approvedCriteria(c);
        var reg = ch.register(c.as(c.chw()), child("Lobe", "Synold", LocalDate.now().minusMonths(20), null), null);
        var m = muac("110", "evidence:card-old");
        ch.recordMeasurement(c.as(c.chw()), reg.childId(), m);
        ch.verifyMeasurement(c.as(c.clinician()), reg.childId(), m.measurementId(), "VERIFIED", "SOURCE_CHECKED");
        UUID ev = UUID.randomUUID();
        ch.evaluate(c.as(c.officer()), reg.childId(), m.measurementId(), ev);
        var r = ch.assignReferral(c.as(c.officer()), reg.childId(), UUID.randomUUID(), ev, "referral:syn-period", c.chw2(), LocalDate.now().plusDays(3));
        // 210 newer synthetic registrations push the referred child beyond the first 200 rows.
        adminSql("insert into ch_child(tenant_id,child_id,family_name,given_name,birth_date,gender,family_key,area_code,created_by,created_at)"
            + " select ?, gen_random_uuid(), 'Synfill', 'N'||g, current_date - 400, 'female', 'synkey'||g, 'SYN-CH-D1', 'fixture', clock_timestamp() + make_interval(secs => g) from generate_series(1,210) g", c.tenant());
        var open = ch.list(c.as(c.officer()), "REFERRAL_OPEN", null, LocalDate.now().plusDays(1), null);
        assertEquals(1, open.items().size(), "an older REFERRAL_OPEN record is found despite the LIMIT");
        assertEquals(reg.childId(), open.items().getFirst().childId());
        assertEquals(210, ch.list(c.as(c.officer()), "REGISTERED", null, LocalDate.now().plusDays(1), null).items().size(), "the array method walks every page");
        var firstPage = ch.listPage(c.as(c.officer()), "REGISTERED", null, LocalDate.now().plusDays(1), null, null, null);
        assertEquals(200, firstPage.item().items().size()); assertNotNull(firstPage.nextCursor());
        var secondPage = ch.listPage(c.as(c.officer()), "REGISTERED", null, LocalDate.now().plusDays(1), null, firstPage.nextCursor(), null);
        assertEquals(10, secondPage.item().items().size()); assertNull(secondPage.nextCursor());
        assertEquals(firstPage.item().unverifiedMeasurements(), secondPage.item().unverifiedMeasurements(), "the counters do not depend on the page");
        ch.recordOutcome(c.as(c.chw2()), reg.childId(), r.referrals().getFirst().referralId(), "COMPLETED", "ATTENDED_FACILITY");
        assertEquals(1, ch.list(c.as(c.officer()), "REFERRAL_CLOSED", null, LocalDate.now().plusDays(1), null).items().size());
        // Assignment and outcome were recorded today: a period ending yesterday excludes them, one covering today includes them.
        var before = ch.report(c.as(c.officer()), LocalDate.now().minusDays(30), LocalDate.now().minusDays(1), "SYN-CH-D1", null);
        assertTrue(before.cells().get(2).suppressed(), "screening (measured yesterday) is still inside the earlier period");
        assertEquals(0L, before.cells().get(3).value(), "referral assigned after the period is not counted");
        assertEquals(0L, before.cells().get(4).value(), "outcome recorded after the period is not counted");
        var current = ch.report(c.as(c.officer()), LocalDate.now().minusDays(1), LocalDate.now(), "SYN-CH-D1", null);
        assertTrue(current.cells().get(3).suppressed(), "one assignment in period is counted (small cell)");
        assertTrue(current.cells().get(4).suppressed(), "one completion in period is counted (small cell)");
    }
}

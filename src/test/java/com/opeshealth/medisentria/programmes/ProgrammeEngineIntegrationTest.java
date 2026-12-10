package com.opeshealth.medisentria.programmes;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.programmes.ProgrammeEngineService.*;
import com.opeshealth.medisentria.surveillance.EpisodeService;
import com.opeshealth.medisentria.surveillance.EpisodeService.AttachCommand;
import com.opeshealth.medisentria.surveillance.SurveillanceService;
import com.opeshealth.medisentria.surveillance.SurveillanceService.*;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * MS-15-T01..T03 (HIV/AIDS) and MS-16-T01..T03 (tuberculosis) as component proofs on the shared programme engine, against PostgreSQL. The programme content used here (code lists and indicators) is a
 * synthetic definition written by the test; the surveillance episodes are built through the real surveillance and episode services. Synthetic data only; scenarios stay PARTIAL in traceability.
 */
class ProgrammeEngineIntegrationTest extends FoundationTestBase {
    @Autowired ProgrammeEngineService engine;
    @Autowired SurveillanceService surveillance;
    @Autowired EpisodeService episodes;
    static final String SYSTEM = "ICD-10-WHO", VERSION = "2019";
    static final LocalDate TODAY = LocalDate.now(java.time.ZoneOffset.UTC);

    private record Ctx(UUID tenant, String slug, String purpose, String officerRole, String condition, String steward, String reviewer, String both, String officer, String clinician, String clinician2, String privacy,
                       String gov1, String gov2, String surv, String district, UUID policy) {
        Principal as(String who) { return principal(tenant, who); }
    }

    private Ctx ctx(String slug, String purpose, String officerRole, String condition) {
        UUID t = UUID.randomUUID();
        String steward = subject("stw"), reviewer = subject("rev"), both = subject("both"), officer = subject("off"), cli = subject("cli"), cli2 = subject("cli"), priv = subject("prv"), g1 = subject("g1"), g2 = subject("g2"), sv = subject("sv"), di = subject("di");
        grant(t, steward, "programme_steward", purpose); grant(t, reviewer, "government_reviewer", purpose);
        grant(t, both, "programme_steward", purpose); grant(t, both, "government_reviewer", purpose);
        grant(t, officer, officerRole, purpose); grant(t, cli, "assigned_clinician", purpose); grant(t, cli2, "assigned_clinician", purpose); grant(t, priv, "privacy_officer", purpose);
        grant(t, g1, "government_reviewer", "disease_surveillance"); grant(t, g2, "government_reviewer", "disease_surveillance");
        grant(t, sv, "surveillance_officer", "disease_surveillance"); grant(t, di, "district_officer", "disease_surveillance");
        UUID pol = UUID.randomUUID();
        surveillance.proposePolicy(principal(t, g1), new PolicyCommand(pol, SYSTEM, VERSION, condition, 24, "basis", 30));
        surveillance.decidePolicy(principal(t, g2), pol, "APPROVE", "approval:syn");
        return new Ctx(t, slug, purpose, officerRole, condition, steward, reviewer, both, officer, cli, cli2, priv, g1, g2, sv, di, pol);
    }
    private Ctx hiv() { return ctx("hiv", "hiv_programme", "hiv_programme_officer", "B24"); }
    private Ctx tb() { return ctx("tuberculosis", "tb_programme", "tb_programme_officer", "A15"); }

    private static DefineCommand definition(UUID id, String label, String sourceKind, UUID source, boolean requiresEpisode) {
        return new DefineCommand(id, label, "Synthetic programme", "Programme synthétique", sourceKind, source, requiresEpisode,
            List.of(new CodeView("MILESTONE", "DIAGNOSTIC_VERIFIED", "Diagnosis verified", "Diagnostic vérifié", true), new CodeView("MILESTONE", "TREATMENT_STARTED", "Treatment started", "Traitement commencé", true),
                new CodeView("MILESTONE", "TESTED", "Tested", "Testé", true), new CodeView("MILESTONE", "FOLLOW_UP_VISIT", "Follow-up visit", "Visite de suivi", false),
                new CodeView("OUTCOME", "CURED", "Cured", "Guéri", true), new CodeView("OUTCOME", "COMPLETED", "Completed", "Terminé", true), new CodeView("OUTCOME", "DIED", "Died", "Décédé", true)),
            List.of(new IndicatorDef("known", "Known", "Connu", "M:DIAGNOSTIC_VERIFIED", "ENROLLED", ""), new IndicatorDef("treated", "Treated", "Traité", "M:TREATMENT_STARTED", "M:DIAGNOSTIC_VERIFIED", ""),
                new IndicatorDef("success", "Success", "Succès", "O:CURED,O:COMPLETED", "O:*,S:LOST_TO_FOLLOW_UP", "")));
    }
    /** A definition proposed by the steward and approved by a different reviewer, resting on the approved case policy. */
    private DefinitionView approved(Ctx c, boolean requiresEpisode) {
        UUID id = UUID.randomUUID();
        engine.proposeDefinition(c.as(c.steward()), c.slug(), definition(id, "v-" + id.toString().substring(0, 8), "POLICY", c.policy(), requiresEpisode));
        return engine.decideDefinition(c.as(c.reviewer()), c.slug(), id, "APPROVE", "approval:syn-programme");
    }
    private UUID enrol(Ctx c, String link) {
        UUID id = UUID.randomUUID();
        engine.enrol(c.as(c.officer()), c.slug(), new EnrolCommand(id, link, null, "facility:syn-1", TODAY.minusDays(30), "evidence:syn-" + id.toString().substring(0, 6)));
        return id;
    }
    private EnrolmentView milestone(Ctx c, String who, UUID id, String code) {
        return engine.record(c.as(who), c.slug(), id, new EventCommand(UUID.randomUUID(), "MILESTONE", code, "evidence:" + UUID.randomUUID(), TODAY.minusDays(5), null));
    }
    private EnrolmentView assign(Ctx c, UUID id, String clinician) { return engine.assign(c.as(c.officer()), c.slug(), id, UUID.randomUUID(), clinician); }
    private EnrolmentView outcome(Ctx c, String who, UUID id, String code, String reason) {
        return engine.record(c.as(who), c.slug(), id, new EventCommand(UUID.randomUUID(), "OUTCOME", code, "evidence:" + UUID.randomUUID(), TODAY.minusDays(1), reason));
    }
    private IndicatorFigureView figure(ProgrammeEngineService.Report r, String key) { var f = r.indicators().stream().filter(x -> x.key().equals(key)).findFirst().orElseThrow(); return new IndicatorFigureView(f.status(), f.percent(), f.numerator().value(), f.denominator().value()); }
    private record IndicatorFigureView(String status, String percent, Long numerator, Long denominator) {}

    /** A confirmed (or other) episode built through the real surveillance and episode services. */
    private UUID episode(Ctx c, String link, String classification, String code) {
        var s = surveillance.ingest(c.as(c.surv()), new IngestCommand(UUID.randomUUID(), "evidence:" + UUID.randomUUID(), "v1", link, SYSTEM, VERSION, code, Instant.now().minus(Duration.ofDays(2))));
        var k = surveillance.classify(c.as(c.district()), s.signalId(), classification);
        return episodes.attach(c.as(c.district()), new AttachCommand(UUID.randomUUID(), k.signalId(), null)).episodeId();
    }

    /** A confirmed episode written by the privileged connection (a fixture standing in for the case engine), for conditions or links the surveillance flow cannot produce in a test. */
    private UUID fixtureEpisode(Ctx c, String link, String condition) {
        UUID e = UUID.randomUUID();
        adminSql("insert into disease_episode(tenant_id,episode_id,patient_link,code_system,code_version,condition_code,opened_by) values (?,?,?,?,?,?,'fixture')", c.tenant(), e, link, SYSTEM, VERSION, condition);
        adminSql("insert into episode_correction(tenant_id,episode_id,classification,reason_code,actor) values (?,?,'CONFIRMED','FIXTURE','fixture')", c.tenant(), e);
        return e;
    }

    // ------------------------------------------------------------------ MS-15 HIV/AIDS
    @Test void hivEnrolmentMilestonesFollowUpAndProtectedAggregates() { // MS-15-T01
        Ctx c = hiv();
        DefinitionView def = approved(c, false);
        assertEquals("APPROVED", def.state()); assertTrue(def.synthetic(), "programme content is labelled synthetic"); assertEquals(3, def.indicators().size());
        UUID id = UUID.randomUUID();
        var cmd = new EnrolCommand(id, "link:hiv-synthetic-1", null, "facility:syn-1", TODAY.minusDays(10), "evidence:referral-1");
        var v = engine.enrol(c.as(c.officer()), c.slug(), cmd);
        assertEquals("ACTIVE", v.status()); assertEquals("hiv", v.programmeRef()); assertTrue(v.policyVersion().contains(def.versionLabel()), "the definition version is recorded with the enrolment");
        assertEquals(v, engine.enrol(c.as(c.officer()), c.slug(), cmd), "an identical replay returns the stored enrolment");
        assertEquals(1, adminCount("select count(*) from pe_enrolment where tenant_id=?", c.tenant()));
        // The officer assigns a clinician; only then may that clinician work on the record.
        assertThrows(FoundationExceptions.Denied.class, () -> milestone(c, c.clinician(), id, "DIAGNOSTIC_VERIFIED"), "an unassigned clinician has no access");
        assertEquals(c.clinician(), assign(c, id, c.clinician()).assignedTo());
        var m1 = milestone(c, c.clinician(), id, "DIAGNOSTIC_VERIFIED");
        assertEquals(List.of("DIAGNOSTIC_VERIFIED"), m1.milestones());
        milestone(c, c.clinician(), id, "TREATMENT_STARTED");
        // An overdue follow-up is assigned by the officer and completed by its owner.
        UUID fu = UUID.randomUUID();
        var withFu = engine.assignFollowUp(c.as(c.officer()), c.slug(), id, new FollowUpCommand(fu, c.clinician(), TODAY.minusDays(3), "MISSED_VISIT"));
        assertTrue(withFu.followUps().getFirst().overdue()); assertFalse(withFu.followUps().getFirst().done());
        var ws = engine.list(c.as(c.officer()), c.slug(), null, null, null, null, null);
        assertEquals(1, ws.rows().size()); assertEquals(1, ws.exceptions().overdueFollowUps(), "unresolved exceptions are shown"); assertEquals("FRESH", ws.freshness()); assertEquals(def.versionLabel(), ws.definitionVersion());
        var done = engine.completeFollowUp(c.as(c.clinician()), c.slug(), id, fu, "evidence:visit-1");
        assertTrue(done.followUps().getFirst().done()); assertFalse(done.followUps().getFirst().overdue());
        assertEquals(done, engine.completeFollowUp(c.as(c.clinician()), c.slug(), id, fu, "evidence:visit-1"), "a replay changes nothing");
        assertEquals(0, engine.list(c.as(c.officer()), c.slug(), null, null, null, null, null).exceptions().overdueFollowUps());
        // The detail is the full evidence timeline.
        var detail = engine.detail(c.as(c.clinician()), c.slug(), id);
        assertEquals(2, detail.events().size()); assertEquals("TREATMENT_STARTED", detail.events().get(1).code());
        // Protected aggregates: one person is far below the threshold, so the figures are suppressed, not published.
        var small = engine.report(c.as(c.privacy()), c.slug(), null, null);
        assertEquals("SUPPRESSED", small.enrolled().status()); assertNull(small.enrolled().value());
        assertEquals("SUPPRESSED", figure(small, "known").status());
        // With a real cohort the cascade is computed from the recorded events with explicit denominators.
        for (int i = 0; i < 11; i++) {
            UUID p = enrol(c, "link:hiv-synthetic-" + (i + 2));
            assign(c, p, c.clinician());
            if (i < 5) { milestone(c, c.clinician(), p, "DIAGNOSTIC_VERIFIED"); milestone(c, c.clinician(), p, "TREATMENT_STARTED"); }
        }
        var rep = engine.report(c.as(c.privacy()), c.slug(), null, null);
        assertEquals(12L, rep.enrolled().value());
        var known = figure(rep, "known");
        assertEquals("OK", known.status()); assertEquals(6L, known.numerator()); assertEquals(12L, known.denominator()); assertEquals("50.0", known.percent());
        var treated = figure(rep, "treated");
        assertEquals(6L, treated.denominator(), "the denominator of the second stage is the first stage, explicitly"); assertEquals(6L, treated.numerator()); assertEquals("100.0", treated.percent());
        var success = figure(rep, "success");
        assertEquals("NO_DENOMINATOR", success.status(), "no outcomes recorded: not 0 percent, there is no percentage"); assertNull(success.percent());
        assertEquals(def.versionLabel(), rep.definitionVersion()); assertEquals("FRESH", rep.freshness());
        // A report window that contains nobody is empty, not suppressed zero.
        var none = engine.report(c.as(c.privacy()), c.slug(), TODAY.plusDays(1).toString(), null);
        assertEquals(0L, none.enrolled().value()); assertTrue(none.flags().contains("NO_ENROLMENTS"));
        // Read, list and report are audited, and the audit trail holds no patient link.
        assertTrue(adminCount("select count(*) from audit_event where tenant_id=? and action='PROGRAMME_READ' and decision='ALLOW'", c.tenant()) >= 1);
        assertEquals(0, adminCount("select count(*) from audit_event where tenant_id=? and (resource_ref like '%link:%' or reason_code like '%link:%')", c.tenant()));
    }

    @Test void hivInvariantsSegmentationNoAutomaticDiagnosisAndSeparationOfDuties() { // MS-15-T02
        Ctx c = hiv();
        // Nothing can be enrolled before a definition is approved; a definition cannot approve itself or without fresh sign-in.
        assertThrows(FoundationExceptions.Rejected.class, () -> engine.enrol(c.as(c.officer()), c.slug(), new EnrolCommand(UUID.randomUUID(), "link:x", null, "facility:f", TODAY, "evidence:e")));
        assertEquals(1, denials(c.tenant(), "NO_APPROVED_DEFINITION"));
        UUID d1 = UUID.randomUUID();
        engine.proposeDefinition(c.as(c.both()), c.slug(), definition(d1, "own-1", "POLICY", c.policy(), false));
        assertThrows(FoundationExceptions.Rejected.class, () -> engine.decideDefinition(c.as(c.both()), c.slug(), d1, "APPROVE", "approval:self"));
        assertEquals(1, denials(c.tenant(), "SELF_APPROVAL"));
        assertThrows(FoundationExceptions.Denied.class, () -> engine.decideDefinition(principal(c.tenant(), c.reviewer(), false), c.slug(), d1, "APPROVE", "approval:nomfa"));
        assertThrows(FoundationExceptions.Denied.class, () -> engine.decideDefinition(c.as(c.officer()), c.slug(), d1, "APPROVE", "approval:officer"), "a programme officer does not approve definitions");
        assertEquals("PROPOSED", engine.definitions(c.as(c.steward()), c.slug()).getFirst().state());
        // A definition needs an approved or active source, and indicators may only use what the definition defines.
        UUID draft = UUID.randomUUID();
        surveillance.proposePolicy(c.as(c.gov1()), new PolicyCommand(draft, SYSTEM, VERSION, "B20", 24, "basis", 30));
        assertThrows(FoundationExceptions.Rejected.class, () -> engine.proposeDefinition(c.as(c.steward()), c.slug(), definition(UUID.randomUUID(), "draft-src", "POLICY", draft, false)));
        assertEquals(1, denials(c.tenant(), "SOURCE_NOT_ACTIVE"));
        var bad = definition(UUID.randomUUID(), "bad-term", "POLICY", c.policy(), false);
        assertThrows(IllegalArgumentException.class, () -> engine.proposeDefinition(c.as(c.steward()), c.slug(), new DefineCommand(bad.definitionId(), bad.versionLabel(), bad.nameEn(), bad.nameFr(), bad.sourceKind(), bad.sourceId(), false, bad.codes(),
            List.of(new IndicatorDef("inv", "x", "x", "M:INVENTED", "ENROLLED", "")))), "an indicator cannot invent a milestone");
        // In production a synthetic definition is never approved.
        adminSql("insert into pk_tenant_setting(tenant_id,deployment_mode,set_by) values (?,'PRODUCTION','fixture')", c.tenant());
        UUID d2 = UUID.randomUUID();
        engine.proposeDefinition(c.as(c.steward()), c.slug(), definition(d2, "prod-1", "POLICY", c.policy(), false));
        assertThrows(FoundationExceptions.Rejected.class, () -> engine.decideDefinition(c.as(c.reviewer()), c.slug(), d2, "APPROVE", "approval:prod"));
        assertEquals(1, denials(c.tenant(), "SYNTHETIC_NOT_FOR_PRODUCTION"));
        adminSql("insert into pk_tenant_setting(tenant_id,deployment_mode,set_by) values (?,'NON_PRODUCTION','fixture')", c.tenant());
        engine.decideDefinition(c.as(c.reviewer()), c.slug(), d2, "APPROVE", "approval:ok");
        // Enrolment: opaque link only, no episode link (strict segmentation from surveillance), no future date, no duplicate of an open enrolment.
        assertThrows(FoundationExceptions.Rejected.class, () -> engine.enrol(c.as(c.officer()), c.slug(), new EnrolCommand(UUID.randomUUID(), "link:a", UUID.randomUUID(), "facility:f", TODAY, "evidence:e")));
        assertEquals(1, denials(c.tenant(), "EPISODE_NOT_ALLOWED"));
        assertThrows(IllegalArgumentException.class, () -> engine.enrol(c.as(c.officer()), c.slug(), new EnrolCommand(UUID.randomUUID(), "Jane Doe", null, "facility:f", TODAY, "evidence:e")), "a name is not an opaque link");
        assertThrows(FoundationExceptions.Rejected.class, () -> engine.enrol(c.as(c.officer()), c.slug(), new EnrolCommand(UUID.randomUUID(), "link:a", null, "facility:f", TODAY.plusDays(2), "evidence:e")));
        assertEquals(1, denials(c.tenant(), "FUTURE_DATE"));
        UUID id = enrol(c, "link:dup");
        assertThrows(FoundationExceptions.Conflict.class, () -> enrol(c, "link:dup"), "one open enrolment per person");
        // No automatic diagnosis: only a person records a milestone, with an evidence reference and a code from the approved list.
        assign(c, id, c.clinician());
        assertThrows(FoundationExceptions.Rejected.class, () -> milestone(c, c.clinician(), id, "HIV_POSITIVE"), "a code the definition does not define cannot be recorded");
        assertEquals(1, denials(c.tenant(), "CODE_NOT_IN_DEFINITION"));
        assertThrows(IllegalArgumentException.class, () -> engine.record(c.as(c.clinician()), c.slug(), id, new EventCommand(UUID.randomUUID(), "MILESTONE", "DIAGNOSTIC_VERIFIED", null, TODAY, null)), "evidence is required");
        assertThrows(IllegalArgumentException.class, () -> engine.record(c.as(c.clinician()), c.slug(), id, new EventCommand(UUID.randomUUID(), "DIAGNOSIS", "DIAGNOSTIC_VERIFIED", "evidence:x", TODAY, null)), "there is no diagnosis event kind");
        assertThrows(FoundationExceptions.Rejected.class, () -> engine.record(c.as(c.clinician()), c.slug(), id, new EventCommand(UUID.randomUUID(), "MILESTONE", "DIAGNOSTIC_VERIFIED", "evidence:x", TODAY.plusDays(1), null)));
        milestone(c, c.clinician(), id, "FOLLOW_UP_VISIT");
        assertEquals("ACTIVE", engine.detail(c.as(c.clinician()), c.slug(), id).status(), "recording a visit does not change the status by itself");
        // Loss to follow-up is an explicit event with evidence and a reason; a return to care is a later milestone.
        assertThrows(IllegalArgumentException.class, () -> engine.record(c.as(c.clinician()), c.slug(), id, new EventCommand(UUID.randomUUID(), "LOST_TO_FOLLOW_UP", null, null, TODAY, "NO_CONTACT")));
        var lost = engine.record(c.as(c.clinician()), c.slug(), id, new EventCommand(UUID.randomUUID(), "LOST_TO_FOLLOW_UP", null, "evidence:calls-3", TODAY, "NO_CONTACT"));
        assertEquals("LOST_TO_FOLLOW_UP", lost.status());
        assertThrows(FoundationExceptions.Conflict.class, () -> engine.record(c.as(c.clinician()), c.slug(), id, new EventCommand(UUID.randomUUID(), "LOST_TO_FOLLOW_UP", null, "evidence:calls-4", TODAY, "NO_CONTACT")));
        assertEquals("ACTIVE", milestone(c, c.clinician(), id, "FOLLOW_UP_VISIT").status());
        // Outcomes never overwrite: a correction needs a reason, is a new event, and is reviewed by someone other than its author.
        var first = outcome(c, c.clinician(), id, "DIED", null);
        assertEquals("OUTCOME_RECORDED", first.status());
        assertThrows(FoundationExceptions.Rejected.class, () -> outcome(c, c.clinician(), id, "COMPLETED", null));
        assertEquals(1, denials(c.tenant(), "CORRECTION_NEEDS_REASON"));
        UUID firstEvent = first.events().getLast().eventId();
        assertThrows(FoundationExceptions.Denied.class, () -> engine.reconcile(c.as(c.clinician()), c.slug(), id, new ReconcileCommand(UUID.randomUUID(), firstEvent, "DISPUTED", "WRONG_PERSON")), "a clinician cannot review");
        var disputed = engine.reconcile(c.as(c.officer()), c.slug(), id, new ReconcileCommand(UUID.randomUUID(), firstEvent, "DISPUTED", "WRONG_PERSON"));
        assertNull(disputed.latestOutcome(), "a disputed outcome stops counting");
        var corrected = outcome(c, c.clinician(), id, "COMPLETED", "CORRECTED");
        assertEquals("COMPLETED", corrected.latestOutcome()); assertEquals(2, corrected.events().stream().filter(e -> e.kind().equals("OUTCOME")).count(), "the earlier outcome is still in the timeline");
        assertThrows(FoundationExceptions.Conflict.class, () -> engine.reconcile(c.as(c.officer()), c.slug(), id, new ReconcileCommand(UUID.randomUUID(), firstEvent, "CONFIRMED", "X")), "a reviewed outcome is not reviewed twice");
        // Only the latest outcome is reviewed: an earlier unreviewed one was superseded by a correction.
        UUID id2 = enrol(c, "link:two-outcomes"); assign(c, id2, c.clinician());
        var o1 = outcome(c, c.clinician(), id2, "DIED", null); outcome(c, c.clinician(), id2, "COMPLETED", "CORRECTED");
        assertThrows(FoundationExceptions.Rejected.class, () -> engine.reconcile(c.as(c.officer()), c.slug(), id2, new ReconcileCommand(UUID.randomUUID(), o1.events().getLast().eventId(), "CONFIRMED", "X")), "only the latest outcome is reviewed");
        assertEquals(1, denials(c.tenant(), "NOT_LATEST_OUTCOME"));
        assertThrows(FoundationExceptions.Conflict.class, () -> milestone(c, c.clinician(), id, "FOLLOW_UP_VISIT"), "a closed enrolment takes no further milestones");
        // Append-only: the application login can neither change nor remove recorded evidence.
        assertThrows(Exception.class, () -> db.update("update pe_event set code='CURED' where tenant_id=?", c.tenant()));
        assertThrows(Exception.class, () -> db.update("delete from pe_enrolment where tenant_id=?", c.tenant()));
    }

    @Test void hivSegmentationLeastPrivilegeReplayConflictAndTenantIsolation() { // MS-15-T03
        Ctx c = hiv(), other = hiv();
        approved(c, false);
        UUID id = enrol(c, "link:iso-1");
        assign(c, id, c.clinician());
        // The privacy officer reads protected aggregates only; an identifiable record, the list and every command are denied and audited.
        assertNotNull(engine.report(c.as(c.privacy()), c.slug(), null, null));
        assertThrows(FoundationExceptions.Denied.class, () -> engine.detail(c.as(c.privacy()), c.slug(), id));
        assertThrows(FoundationExceptions.Denied.class, () -> engine.list(c.as(c.privacy()), c.slug(), null, null, null, null, null));
        assertThrows(FoundationExceptions.Denied.class, () -> milestone(c, c.privacy(), id, "TESTED"));
        assertTrue(denials(c.tenant(), "NO_ACTIVE_GRANT") >= 3);
        // A clinician sees only what is assigned to them (direct object reference).
        assertThrows(FoundationExceptions.Denied.class, () -> engine.detail(c.as(c.clinician2()), c.slug(), id));
        assertEquals(1, denials(c.tenant(), "NOT_ASSIGNED"));
        assertEquals(0, engine.list(c.as(c.clinician2()), c.slug(), null, null, null, null, null).rows().size());
        assertEquals(1, engine.list(c.as(c.clinician()), c.slug(), null, null, null, null, null).rows().size());
        // Strict segmentation: a tuberculosis grant gives nothing in HIV, and an HIV grant gives nothing in tuberculosis; an unknown programme does not exist.
        String tbOfficer = subject("tbo"), hivOnly = subject("hvo");
        grant(c.tenant(), tbOfficer, "tb_programme_officer", "tb_programme"); grant(c.tenant(), hivOnly, "assigned_clinician", "tb_programme");
        assertThrows(FoundationExceptions.Denied.class, () -> engine.detail(c.as(tbOfficer), "hiv", id));
        assertThrows(FoundationExceptions.Denied.class, () -> engine.report(c.as(tbOfficer), "hiv", null, null));
        assertThrows(FoundationExceptions.Denied.class, () -> engine.detail(c.as(hivOnly), "hiv", id), "the clinician role in another programme is not a clinician role here");
        assertThrows(FoundationExceptions.Denied.class, () -> engine.list(c.as(c.officer()), "tuberculosis", null, null, null, null, null));
        assertThrows(FoundationExceptions.Missing.class, () -> engine.detail(c.as(c.officer()), "no-such-programme", id));
        // Replay and conflict: the same id with other content is refused and nothing changes.
        UUID ev = UUID.randomUUID();
        var cmd = new EventCommand(ev, "MILESTONE", "TESTED", "evidence:same", TODAY.minusDays(2), null);
        var once = engine.record(c.as(c.clinician()), c.slug(), id, cmd);
        assertEquals(once, engine.record(c.as(c.clinician()), c.slug(), id, cmd));
        assertEquals(1, adminCount("select count(*) from pe_event where tenant_id=? and event_id=?", c.tenant(), ev));
        assertThrows(FoundationExceptions.Conflict.class, () -> engine.record(c.as(c.clinician()), c.slug(), id, new EventCommand(ev, "MILESTONE", "TESTED", "evidence:other", TODAY.minusDays(2), null)));
        assertThrows(FoundationExceptions.Conflict.class, () -> engine.enrol(c.as(c.officer()), c.slug(), new EnrolCommand(id, "link:iso-1", null, "facility:other", TODAY.minusDays(30), "evidence:other")));
        UUID asg = UUID.randomUUID();
        engine.assign(c.as(c.officer()), c.slug(), id, asg, c.clinician());
        assertThrows(FoundationExceptions.Conflict.class, () -> engine.assign(c.as(c.officer()), c.slug(), id, asg, c.clinician2()));
        assertThrows(FoundationExceptions.Rejected.class, () -> engine.assign(c.as(c.officer()), c.slug(), id, UUID.randomUUID(), subject("nogrant")), "the assignee must hold a clinician grant for this programme");
        // Another tenant: nothing is visible, and a direct reference is a miss, not a disclosure. A person with no grants is denied and the denial audited.
        approved(other, false);
        assertThrows(FoundationExceptions.Missing.class, () -> engine.detail(other.as(other.officer()), other.slug(), id));
        assertThrows(FoundationExceptions.Missing.class, () -> milestone(other, other.officer(), id, "TESTED"));
        assertEquals(0, engine.list(other.as(other.officer()), other.slug(), null, null, null, null, null).rows().size());
        assertEquals(0L, engine.report(other.as(other.privacy()), other.slug(), null, null).enrolled().value());
        String nobody = subject("nobody");
        assertThrows(FoundationExceptions.Denied.class, () -> engine.detail(c.as(nobody), c.slug(), id));
        assertThrows(FoundationExceptions.Denied.class, () -> engine.enrol(c.as(nobody), c.slug(), new EnrolCommand(UUID.randomUUID(), "link:z", null, "facility:f", TODAY, "evidence:e")));
        assertEquals(0, adminCount("select count(*) from pe_enrolment where tenant_id=?", other.tenant()));
        // Programme content is data in the tenant: another tenant's definition is not visible either.
        assertThrows(FoundationExceptions.Missing.class, () -> engine.decideDefinition(other.as(other.reviewer()), other.slug(), UUID.randomUUID(), "APPROVE", "approval:none"));
    }

    // ------------------------------------------------------------------ MS-16 tuberculosis
    @Test void tuberculosisEpisodeMilestonesTransferFollowUpOutcomeAndReport() { // MS-16-T01
        Ctx c = tb();
        DefinitionView def = approved(c, true);
        assertTrue(def.requiresEpisode());
        UUID ep = episode(c, "link:tb-1", "CONFIRMED", "A15");
        assertEquals(List.of(ep), engine.eligible(c.as(c.officer()), c.slug()).stream().map(Eligible::episodeId).toList());
        UUID id = UUID.randomUUID();
        var cmd = new EnrolCommand(id, null, ep, "facility:syn-a", TODAY.minusDays(20), "evidence:tb-register-1");
        var v = engine.enrol(c.as(c.officer()), c.slug(), cmd);
        assertEquals("link:tb-1", v.patientLink(), "the person comes from the confirmed episode"); assertEquals(ep, v.episodeId());
        assertEquals(v, engine.enrol(c.as(c.officer()), c.slug(), cmd));
        assertTrue(engine.eligible(c.as(c.officer()), c.slug()).isEmpty(), "an enrolled episode is no longer offered");
        assignAndWork(c, id);
        // Transfer: nothing changes until the named receiver acknowledges; the acknowledgement creates the receiving enrolment.
        UUID tr = UUID.randomUUID();
        var pending = engine.requestTransfer(c.as(c.clinician()), c.slug(), id, new TransferCommand(tr, c.clinician2(), "facility:syn-b", "MOVED_AREA"));
        assertEquals("TRANSFER_PENDING", pending.status()); assertFalse(pending.transfers().getFirst().acknowledged());
        assertEquals(pending, engine.requestTransfer(c.as(c.clinician()), c.slug(), id, new TransferCommand(tr, c.clinician2(), "facility:syn-b", "MOVED_AREA")));
        assertThrows(FoundationExceptions.Conflict.class, () -> engine.record(c.as(c.clinician()), c.slug(), id, new EventCommand(UUID.randomUUID(), "OUTCOME", "CURED", "evidence:x", TODAY, null)), "no outcome while a transfer is pending");
        assertEquals(id, engine.detail(c.as(c.clinician2()), c.slug(), id).enrolmentId(), "the named receiver can read the enrolment to acknowledge it");
        UUID receiving = UUID.randomUUID();
        var newView = engine.acknowledgeTransfer(c.as(c.clinician2()), c.slug(), id, tr, receiving);
        assertEquals(receiving, newView.enrolmentId()); assertEquals("ACTIVE", newView.status()); assertEquals(id, newView.transferredFrom()); assertEquals("facility:syn-b", newView.facilityRef());
        assertEquals(c.clinician2(), newView.assignedTo()); assertEquals("link:tb-1", newView.patientLink()); assertEquals(ep, newView.episodeId());
        assertEquals(newView, engine.acknowledgeTransfer(c.as(c.clinician2()), c.slug(), id, tr, receiving), "a replay returns the same receiving enrolment");
        assertEquals("TRANSFERRED_OUT", engine.detail(c.as(c.officer()), c.slug(), id).status());
        assertThrows(FoundationExceptions.Conflict.class, () -> milestone(c, c.officer(), id, "FOLLOW_UP_VISIT"), "the sending enrolment takes nothing more");
        // The receiver carries on and records the treatment outcome; the officer reconciles it.
        milestone(c, c.clinician2(), receiving, "TREATMENT_STARTED");
        var closed = outcome(c, c.clinician2(), receiving, "CURED", null);
        assertEquals("OUTCOME_RECORDED", closed.status()); assertTrue(closed.outcomeAwaitingReview());
        var reconciled = engine.reconcile(c.as(c.officer()), c.slug(), receiving, new ReconcileCommand(UUID.randomUUID(), closed.events().getLast().eventId(), "CONFIRMED", "VERIFIED_AGAINST_REGISTER"));
        assertFalse(reconciled.outcomeAwaitingReview()); assertEquals("CONFIRMED", reconciled.events().getLast().review());
        // Counting: the person is counted once (the receiving enrolment), never twice.
        var small = engine.report(c.as(c.officer()), c.slug(), null, null);
        assertEquals("SUPPRESSED", small.enrolled().status());
        assertEquals(1, adminCount("select count(*) from pe_enrolment where tenant_id=? and transferred_from_enrolment_id is null", c.tenant()));
        assertEquals(2, adminCount("select count(*) from pe_enrolment where tenant_id=?", c.tenant()));
        List<UUID> more = new ArrayList<>();
        for (int i = 0; i < 9; i++) {
            UUID e2 = episode(c, "link:tb-more-" + i, "CONFIRMED", "A15"), p = UUID.randomUUID();
            engine.enrol(c.as(c.officer()), c.slug(), new EnrolCommand(p, null, e2, "facility:syn-a", TODAY.minusDays(20), "evidence:reg-" + i));
            more.add(p); assign(c, p, c.clinician());
            milestone(c, c.clinician(), p, "DIAGNOSTIC_VERIFIED"); milestone(c, c.clinician(), p, "TREATMENT_STARTED");
        }
        var rep = engine.report(c.as(c.officer()), c.slug(), null, null);
        assertEquals(10L, rep.enrolled().value(), "ten people: nine new plus the transferred patient counted once at the receiving facility");
        var transferred = rep.followUp().stream().filter(f -> f.key().equals("transferredOut")).findFirst().orElseThrow();
        assertEquals("SUPPRESSED", transferred.status(), "a single transfer is a small count");
        for (int i = 0; i < 5; i++) outcome(c, c.clinician(), more.get(i), i < 4 ? "CURED" : "DIED", null);
        var rep2 = engine.report(c.as(c.officer()), c.slug(), null, null);
        var success = figure(rep2, "success");
        assertEquals("SUPPRESSED", success.status(), "6 evaluated (the receiving enrolment plus five more) with 5 successes: the one failure would be disclosed"); assertNull(success.denominator());
        for (int i = 5; i < 9; i++) outcome(c, c.clinician(), more.get(i), "CURED", null);
        var rep3 = engine.report(c.as(c.officer()), c.slug(), null, null);
        assertEquals("SUPPRESSED", figure(rep3, "success").status(), "10 evaluated, 9 successes: the one failure would be disclosed");
        var treated = figure(rep3, "treated");
        assertEquals("OK", treated.status()); assertEquals(9L, treated.denominator(), "the transferred patient's diagnostic milestone stays with the sending enrolment, which is not counted"); assertEquals(9L, treated.numerator()); assertEquals("100.0", treated.percent());
        assertEquals(10L, rep3.enrolled().value());
    }

    /** The officer assigns a clinician, who records the diagnostic and treatment milestones; the officer assigns an overdue follow-up that the clinician completes. */
    private void assignAndWork(Ctx c, UUID id) {
        assign(c, id, c.clinician());
        milestone(c, c.clinician(), id, "DIAGNOSTIC_VERIFIED"); milestone(c, c.clinician(), id, "TREATMENT_STARTED");
        UUID fu = UUID.randomUUID();
        engine.assignFollowUp(c.as(c.officer()), c.slug(), id, new FollowUpCommand(fu, c.clinician(), TODAY.minusDays(1), "MISSED_VISIT"));
        var done = engine.completeFollowUp(c.as(c.clinician()), c.slug(), id, fu, "evidence:visit");
        assertTrue(done.followUps().getFirst().done());
    }

    @Test void tuberculosisInvariantsNoInventedRegimenAndTransferAcknowledgementPreventsDoubleCounting() { // MS-16-T02
        Ctx c = tb();
        approved(c, true);
        // Only a confirmed episode for the definition's exact condition, and the person must come from that episode.
        UUID suspected = episode(c, "link:tb-s", "SUSPECTED", "A15"), otherCondition = fixtureEpisode(c, "link:tb-o", "A00"), confirmed = episode(c, "link:tb-c", "CONFIRMED", "A15");
        assertThrows(FoundationExceptions.Rejected.class, () -> engine.enrol(c.as(c.officer()), c.slug(), new EnrolCommand(UUID.randomUUID(), null, suspected, "facility:f", TODAY, "evidence:e")));
        assertEquals(1, denials(c.tenant(), "EPISODE_NOT_CONFIRMED"));
        assertThrows(FoundationExceptions.Rejected.class, () -> engine.enrol(c.as(c.officer()), c.slug(), new EnrolCommand(UUID.randomUUID(), null, otherCondition, "facility:f", TODAY, "evidence:e")));
        assertEquals(1, denials(c.tenant(), "DEFINITION_MISMATCH"));
        assertThrows(FoundationExceptions.Rejected.class, () -> engine.enrol(c.as(c.officer()), c.slug(), new EnrolCommand(UUID.randomUUID(), null, null, "facility:f", TODAY, "evidence:e")));
        assertEquals(1, denials(c.tenant(), "EPISODE_REQUIRED"));
        assertThrows(FoundationExceptions.Rejected.class, () -> engine.enrol(c.as(c.officer()), c.slug(), new EnrolCommand(UUID.randomUUID(), "link:someone-else", confirmed, "facility:f", TODAY, "evidence:e")));
        assertEquals(1, denials(c.tenant(), "PATIENT_LINK_MISMATCH"));
        assertThrows(FoundationExceptions.Missing.class, () -> engine.enrol(c.as(c.officer()), c.slug(), new EnrolCommand(UUID.randomUUID(), null, UUID.randomUUID(), "facility:f", TODAY, "evidence:e")));
        UUID id = UUID.randomUUID();
        engine.enrol(c.as(c.officer()), c.slug(), new EnrolCommand(id, null, confirmed, "facility:a", TODAY.minusDays(9), "evidence:reg"));
        assertThrows(FoundationExceptions.Conflict.class, () -> engine.enrol(c.as(c.officer()), c.slug(), new EnrolCommand(UUID.randomUUID(), null, confirmed, "facility:a", TODAY, "evidence:reg2")), "an episode is enrolled once");
        assignAndWork(c, id);
        // No regimen is invented: the engine knows no regimen or dose, so such a code cannot be recorded and there is no field for it.
        assertThrows(FoundationExceptions.Rejected.class, () -> milestone(c, c.clinician(), id, "REGIMEN_2RHZE_4RH"));
        assertThrows(FoundationExceptions.Rejected.class, () -> engine.record(c.as(c.clinician()), c.slug(), id, new EventCommand(UUID.randomUUID(), "OUTCOME", "REGIMEN_2RHZE_4RH", "evidence:x", TODAY, null)));
        assertEquals(2, denials(c.tenant(), "CODE_NOT_IN_DEFINITION"));
        assertTrue(java.util.Arrays.stream(EnrolmentView.class.getRecordComponents()).noneMatch(r -> r.getName().toLowerCase().contains("regimen") || r.getName().toLowerCase().contains("dose")));
        assertTrue(java.util.Arrays.stream(EventCommand.class.getRecordComponents()).noneMatch(r -> r.getName().toLowerCase().contains("regimen") || r.getName().toLowerCase().contains("dose")));
        // Transfer: only a person holding a clinician grant may receive; nothing changes without the receiver's acknowledgement; no second enrolment can be made for the person meanwhile.
        assertThrows(FoundationExceptions.Rejected.class, () -> engine.requestTransfer(c.as(c.clinician()), c.slug(), id, new TransferCommand(UUID.randomUUID(), c.clinician(), "facility:b", "MOVED")), "to oneself");
        assertEquals(1, denials(c.tenant(), "TRANSFER_TO_SELF"));
        assertThrows(FoundationExceptions.Rejected.class, () -> engine.requestTransfer(c.as(c.clinician()), c.slug(), id, new TransferCommand(UUID.randomUUID(), subject("nogrant"), "facility:b", "MOVED")));
        assertEquals(1, denials(c.tenant(), "ASSIGNEE_NOT_AUTHORISED"));
        UUID tr = UUID.randomUUID();
        engine.requestTransfer(c.as(c.clinician()), c.slug(), id, new TransferCommand(tr, c.clinician2(), "facility:b", "MOVED"));
        assertThrows(FoundationExceptions.Conflict.class, () -> engine.requestTransfer(c.as(c.clinician()), c.slug(), id, new TransferCommand(UUID.randomUUID(), c.clinician2(), "facility:c", "MOVED")), "one transfer at a time");
        assertThrows(FoundationExceptions.Conflict.class, () -> engine.requestTransfer(c.as(c.clinician()), c.slug(), id, new TransferCommand(tr, c.clinician2(), "facility:other", "MOVED")), "the same id with other content");
        UUID again = fixtureEpisode(c, "link:tb-c", "A15");
        assertThrows(FoundationExceptions.Conflict.class, () -> engine.enrol(c.as(c.officer()), c.slug(), new EnrolCommand(UUID.randomUUID(), null, again, "facility:b", TODAY, "evidence:dup")), "the person is already enrolled: no double count");
        UUID receiving = UUID.randomUUID();
        assertThrows(FoundationExceptions.Rejected.class, () -> engine.acknowledgeTransfer(c.as(c.officer()), c.slug(), id, tr, receiving), "the officer cannot acknowledge on the receiver's behalf");
        assertThrows(FoundationExceptions.Rejected.class, () -> engine.acknowledgeTransfer(c.as(c.clinician()), c.slug(), id, tr, receiving), "the sender cannot acknowledge");
        assertThrows(FoundationExceptions.Denied.class, () -> engine.acknowledgeTransfer(c.as(c.privacy()), c.slug(), id, tr, receiving));
        assertEquals(2, denials(c.tenant(), "NOT_RECEIVING_PARTY"));
        assertEquals("TRANSFER_PENDING", engine.detail(c.as(c.officer()), c.slug(), id).status());
        assertEquals(1, adminCount("select count(*) from pe_enrolment where tenant_id=?", c.tenant()), "nothing was created by the refused attempts");
        engine.acknowledgeTransfer(c.as(c.clinician2()), c.slug(), id, tr, receiving);
        assertThrows(FoundationExceptions.Conflict.class, () -> engine.acknowledgeTransfer(c.as(c.clinician2()), c.slug(), id, tr, UUID.randomUUID()), "a different receiving id for the same transfer");
        assertEquals(2, adminCount("select count(*) from pe_enrolment where tenant_id=? and episode_id=?", c.tenant(), confirmed), "exactly one sending and one receiving enrolment");
        // Exactly one of the two counts: the receiving one.
        assertEquals(1L, adminCount("select count(*) from pe_enrolment e where e.tenant_id=? and not exists (select 1 from pe_transfer_ack a join pe_transfer x on x.tenant_id=a.tenant_id and x.transfer_id=a.transfer_id where x.tenant_id=e.tenant_id and x.enrolment_id=e.enrolment_id)", c.tenant()));
        // An outcome by the author is not reviewed by the author; reviews need the officer role.
        var receivingView = engine.detail(c.as(c.clinician2()), c.slug(), receiving);
        assertEquals(c.clinician2(), receivingView.assignedTo());
        var withOutcome = outcome(c, c.clinician2(), receiving, "COMPLETED", null);
        assertThrows(FoundationExceptions.Denied.class, () -> engine.reconcile(c.as(c.clinician2()), c.slug(), receiving, new ReconcileCommand(UUID.randomUUID(), withOutcome.events().getLast().eventId(), "CONFIRMED", "OK")));
        String officer2 = subject("off2"); grant(c.tenant(), officer2, "tb_programme_officer", "tb_programme");
        String selfOfficer = subject("offboth"); grant(c.tenant(), selfOfficer, "tb_programme_officer", "tb_programme"); grant(c.tenant(), selfOfficer, "assigned_clinician", "tb_programme");
        engine.assign(c.as(c.officer()), c.slug(), receiving, UUID.randomUUID(), selfOfficer);
        var byBoth = outcome(c, selfOfficer, receiving, "CURED", "CORRECTED");
        assertThrows(FoundationExceptions.Rejected.class, () -> engine.reconcile(c.as(selfOfficer), c.slug(), receiving, new ReconcileCommand(UUID.randomUUID(), byBoth.events().getLast().eventId(), "CONFIRMED", "OK")), "nobody reviews their own outcome");
        assertEquals(1, denials(c.tenant(), "OUTCOME_SELF_REVIEW"));
        assertEquals("CONFIRMED", engine.reconcile(c.as(officer2), c.slug(), receiving, new ReconcileCommand(UUID.randomUUID(), byBoth.events().getLast().eventId(), "CONFIRMED", "OK")).events().getLast().review());
    }

    @Test void tuberculosisPackSourceRoleDenialReplayAndTenantIsolation() { // MS-16-T03
        Ctx c = tb(), other = tb();
        // A definition may rest on an ACTIVE programme pack (MS-35) instead of a bare policy; a pack that is not active, or belongs to another programme, is refused.
        UUID wf = UUID.randomUUID(), pack = UUID.randomUUID(), retired = UUID.randomUUID(), wrongProgramme = UUID.randomUUID();
        adminSql("insert into wf_definition(tenant_id,def_id,workflow_key,version,proposed_by) values (?,?,?,1,'fixture')", c.tenant(), wf, "flow-" + wf.toString().substring(0, 6));
        for (Object[] row : new Object[][] { { pack, "tuberculosis", "v1" }, { retired, "tuberculosis", "v0" }, { wrongProgramme, "hiv", "v1" } })
            adminSql("insert into pk_pack(tenant_id,pack_id,programme_ref,version_label,environment,case_policy_id,workflow_def_id,report_policy_ref,authored_by) values (?,?,?,?,'SYNTHETIC',?,?,'report:syn','fixture')", c.tenant(), row[0], row[1], row[2], c.policy(), wf);
        adminSql("insert into pk_pack_event(tenant_id,pack_id,state,approval_ref,actor,effective_from) values (?,?,'ACTIVE','fixture:approval','fixture',current_date)", c.tenant(), pack);
        adminSql("insert into pk_pack_event(tenant_id,pack_id,state,approval_ref,actor,effective_from) values (?,?,'ACTIVE','fixture:approval','fixture',current_date)", c.tenant(), retired);
        adminSql("insert into pk_pack_event(tenant_id,pack_id,state,approval_ref,actor,effective_to) values (?,?,'RETIRED','fixture:approval','fixture',current_date)", c.tenant(), retired);
        adminSql("insert into pk_pack_event(tenant_id,pack_id,state,approval_ref,actor,effective_from) values (?,?,'ACTIVE','fixture:approval','fixture',current_date)", c.tenant(), wrongProgramme);
        assertThrows(FoundationExceptions.Rejected.class, () -> engine.proposeDefinition(c.as(c.steward()), c.slug(), definition(UUID.randomUUID(), "retired", "PACK", retired, true)));
        assertThrows(FoundationExceptions.Rejected.class, () -> engine.proposeDefinition(c.as(c.steward()), c.slug(), definition(UUID.randomUUID(), "other", "PACK", wrongProgramme, true)));
        assertEquals(1, denials(c.tenant(), "SOURCE_NOT_ACTIVE")); assertEquals(1, denials(c.tenant(), "SOURCE_OTHER_PROGRAMME"));
        UUID d = UUID.randomUUID(), d2 = d;
        var proposed = engine.proposeDefinition(c.as(c.steward()), c.slug(), definition(d, "pack-v1", "PACK", pack, true));
        assertEquals("pack:v1", proposed.sourceLabel()); assertEquals("PROPOSED", proposed.state());
        assertEquals(proposed, engine.proposeDefinition(c.as(c.steward()), c.slug(), definition(d, "pack-v1", "PACK", pack, true)), "an identical proposal replays");
        assertThrows(FoundationExceptions.Conflict.class, () -> engine.proposeDefinition(c.as(c.steward()), c.slug(), definition(d2, "pack-v1-changed", "PACK", pack, true)), "the same id with other content");
        assertThrows(FoundationExceptions.Conflict.class, () -> engine.proposeDefinition(c.as(c.steward()), c.slug(), definition(UUID.randomUUID(), "pack-v1", "PACK", pack, true)), "one definition per version label");
        assertThrows(FoundationExceptions.Missing.class, () -> engine.activeDefinition(c.as(c.steward()), c.slug()), "nothing is in force until a definition is approved");
        var decided = engine.decideDefinition(c.as(c.reviewer()), c.slug(), d, "APPROVE", "approval:pack");
        assertEquals("APPROVED", decided.state()); assertEquals(c.reviewer(), decided.decidedBy());
        assertEquals(decided, engine.decideDefinition(c.as(c.reviewer()), c.slug(), d, "APPROVE", "approval:pack"));
        assertThrows(FoundationExceptions.Conflict.class, () -> engine.decideDefinition(c.as(c.reviewer()), c.slug(), d, "REJECT", "approval:late"), "a decided definition does not change");
        assertEquals(d, engine.activeDefinition(c.as(c.officer()), c.slug()).definitionId());
        // The pack is retired later: the programme stops enrolling under it.
        adminSql("insert into pk_pack_event(tenant_id,pack_id,state,approval_ref,actor,effective_to) values (?,?,'RETIRED','fixture:approval','fixture',current_date)", c.tenant(), pack);
        UUID ep = episode(c, "link:tb-pack", "CONFIRMED", "A15");
        assertThrows(FoundationExceptions.Rejected.class, () -> engine.enrol(c.as(c.officer()), c.slug(), new EnrolCommand(UUID.randomUUID(), null, ep, "facility:a", TODAY, "evidence:e")));
        assertEquals(2, denials(c.tenant(), "SOURCE_NOT_ACTIVE"), "a retired pack cannot enrol new people");
        assertTrue(engine.eligible(c.as(c.officer()), c.slug()).isEmpty());
        // Role denial and cross-tenant isolation.
        assertThrows(FoundationExceptions.Denied.class, () -> engine.enrol(c.as(c.clinician()), c.slug(), new EnrolCommand(UUID.randomUUID(), null, ep, "facility:a", TODAY, "evidence:e")), "a clinician does not enrol");
        assertThrows(FoundationExceptions.Denied.class, () -> engine.proposeDefinition(c.as(c.officer()), c.slug(), definition(UUID.randomUUID(), "x", "POLICY", c.policy(), true)), "an officer does not author definitions");
        assertThrows(FoundationExceptions.Denied.class, () -> engine.report(c.as(c.privacy()), c.slug(), null, null), "the privacy officer is an HIV role only");
        assertThrows(FoundationExceptions.Missing.class, () -> engine.proposeDefinition(other.as(other.steward()), other.slug(), definition(UUID.randomUUID(), "foreign", "PACK", pack, true)), "another tenant's pack does not exist");
        assertThrows(FoundationExceptions.Missing.class, () -> engine.proposeDefinition(other.as(other.steward()), other.slug(), definition(UUID.randomUUID(), "foreign2", "POLICY", c.policy(), true)), "another tenant's policy does not exist");
        assertEquals(0, engine.definitions(other.as(other.steward()), other.slug()).size());
        assertThrows(IllegalArgumentException.class, () -> engine.list(c.as(c.officer()), c.slug(), "NOT_A_STATUS", null, null, null, null));
        assertThrows(IllegalArgumentException.class, () -> engine.report(c.as(c.officer()), c.slug(), "yesterday", null));
    }
}

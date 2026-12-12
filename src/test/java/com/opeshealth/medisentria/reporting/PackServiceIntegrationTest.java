package com.opeshealth.medisentria.reporting;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.reporting.PackService.*;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * MS-35-T01..T03 against PostgreSQL. The approved case policy, workflow, form and published code set release are privileged fixtures standing in for the owning modules'
 * own approval flows (each is tested in its own module). Synthetic data only.
 */
class PackServiceIntegrationTest extends FoundationTestBase {
    @Autowired PackService svc;

    private record Ctx(UUID tenant, String steward, String clinical, String gov) { Principal as(String who) { return principal(tenant, who); } }
    private record Refs(UUID policy, UUID workflow, UUID form, UUID release) {}

    private Ctx ctx() {
        UUID t = UUID.randomUUID();
        Ctx c = new Ctx(t, subject("stew"), subject("clin"), subject("gov"));
        grant(t, c.steward(), "programme_steward", "programme_definitions"); grant(t, c.clinical(), "clinical_reviewer", "programme_definitions"); grant(t, c.gov(), "government_reviewer", "programme_definitions");
        return c;
    }
    private Refs refs(Ctx c, boolean policyApproved) {
        UUID pol = UUID.randomUUID(), wf = UUID.randomUUID(), fm = UUID.randomUUID(), rel = UUID.randomUUID();
        adminSql("insert into case_policy(tenant_id,policy_id,code_system,code_version,disease_code,notify_within_hours,legal_basis,proposed_by) values (?,?,'ICD-10-WHO','2019','B50',24,'basis:syn','fixture')", c.tenant(), pol);
        if (policyApproved) adminSql("insert into case_policy_event(tenant_id,policy_id,state,actor,approval_ref) values (?,?,'APPROVED','fixture-approver','approval:policy')", c.tenant(), pol);
        adminSql("insert into wf_definition(tenant_id,def_id,workflow_key,version,proposed_by) values (?,?,?,1,'fixture')", c.tenant(), wf, "wf" + wf.toString().substring(0, 8));
        adminSql("insert into wf_definition_event(tenant_id,def_id,state,approval_ref,actor) values (?,?,'APPROVED','approval:wf','fixture-approver')", c.tenant(), wf);
        adminSql("insert into fm_form(tenant_id,form_id,form_key,version,proposed_by) values (?,?,?,1,'fixture')", c.tenant(), fm, "form" + fm.toString().substring(0, 8));
        adminSql("insert into fm_form_event(tenant_id,form_id,state,approval_ref,actor) values (?,?,'APPROVED','approval:form','fixture-approver')", c.tenant(), fm);
        String system = "urn:syn:codes:" + rel.toString().substring(0, 8);
        adminSql("insert into terminology_release(tenant_id,release_id,system_uri,version,edition,source_licence,content_sha256,imported_by) values (?,?,?,'1','SYN','synthetic',?,'fixture')", c.tenant(), rel, system, "a".repeat(64));
        adminSql("insert into terminology_active(tenant_id,system_uri,release_id,action,approval_ref,content_sha256,actor) values (?,?,?,'PUBLISH','approval:ts',?,'fixture-approver')", c.tenant(), system, rel, "a".repeat(64));
        return new Refs(pol, wf, fm, rel);
    }
    private static List<FixtureDef> goodFixtures() {
        return List.of(new FixtureDef("f1", "Malaria within 24 hours", "ICD-10-WHO", "2019", "B50", 12, true, true),
            new FixtureDef("f2", "Malaria notified late", "ICD-10-WHO", "2019", "B50", 48, true, false),
            new FixtureDef("f3", "Other condition does not match", "ICD-10-WHO", "2019", "A00", null, false, null));
    }
    private static List<FixtureDef> failingFixtures() {
        return List.of(new FixtureDef("f1", "Expected on time but was late", "ICD-10-WHO", "2019", "B50", 48, true, true),
            new FixtureDef("f2", "Other condition does not match", "ICD-10-WHO", "2019", "A00", null, false, null));
    }
    private DraftCommand cmd(UUID id, String programme, String version, String env, Refs r, List<FixtureDef> fixtures) {
        return new DraftCommand(id, programme, version, env, r.policy(), r.workflow(), r.form(), r.release(), "report-policy:national-monthly", fixtures);
    }
    private PackView passed(Ctx c, Refs r, String programme, String version, String env) {
        UUID id = UUID.randomUUID(); svc.draft(c.as(c.steward()), cmd(id, programme, version, env, r, goodFixtures()));
        return svc.runFixtures(c.as(c.steward()), id, UUID.randomUUID());
    }
    private PackView approved(Ctx c, Refs r, String programme, String version, String env) {
        PackView v = passed(c, r, programme, version, env);
        svc.clinicalSignOff(c.as(c.clinical()), v.packId(), "approval:clinical:" + version);
        return svc.authorityApproval(c.as(c.gov()), v.packId(), "approval:authority:" + version);
    }

    @Test void draftFixturesSignOffApprovalAndActivationRetireThePreviousPackWhileKeepingHistory() { // MS-35-T01
        Ctx c = ctx(); Refs r = refs(c, true); LocalDate today = LocalDate.now();
        UUID id = UUID.randomUUID();
        var d = svc.draft(c.as(c.steward()), cmd(id, "malaria", "v1", "SYNTHETIC", r, goodFixtures()));
        assertEquals("DRAFT", d.state()); assertEquals("B50", d.diseaseCode()); assertEquals(r.policy(), d.casePolicyId()); assertEquals(3, d.fixtures().size()); assertNull(d.run());
        var fx = svc.runFixtures(c.as(c.steward()), id, UUID.randomUUID());
        assertEquals("FIXTURES_PASSED", fx.state()); assertTrue(fx.run().passed()); assertEquals(3, fx.run().total()); assertEquals(0, fx.run().failed());
        assertTrue(fx.fixtures().stream().allMatch(f -> Boolean.TRUE.equals(f.passed())));
        var sg = svc.clinicalSignOff(c.as(c.clinical()), id, "approval:clinical:v1");
        assertEquals("CLINICALLY_SIGNED", sg.state()); assertEquals(c.clinical(), sg.clinicalSigner());
        var ap = svc.authorityApproval(c.as(c.gov()), id, "approval:authority:v1");
        assertEquals("AUTHORITY_APPROVED", ap.state()); assertEquals(c.gov(), ap.authorityApprover()); assertEquals("approval:authority:v1", ap.approvalRef());
        var act = svc.activate(c.as(c.steward()), id, "approval:activate:v1", today);
        assertEquals("ACTIVE", act.state()); assertEquals(today, act.effectiveFrom());
        assertEquals(List.of("FIXTURES_PASSED", "CLINICALLY_SIGNED", "AUTHORITY_APPROVED", "ACTIVE"), act.history().stream().map(EventView::state).toList());
        assertEquals(id, svc.activeAt(c.as(c.clinical()), "malaria", today).pack().packId());
        assertNull(svc.activeAt(c.as(c.clinical()), "malaria", today.minusDays(1)).pack(), "nothing was in force before activation");
        // A second version supersedes the first from a later date; cases classified before it stay with the first pack.
        PackView v2 = approved(c, r, "malaria", "v2", "SYNTHETIC");
        var act2 = svc.activate(c.as(c.steward()), v2.packId(), "approval:activate:v2", today.plusDays(30));
        assertEquals("ACTIVE", act2.state());
        var old = svc.detail(c.as(c.gov()), id);
        assertEquals("RETIRED", old.state()); assertEquals(today.plusDays(30), old.effectiveTo());
        assertEquals(id, svc.activeAt(c.as(c.gov()), "malaria", today.plusDays(10)).pack().packId(), "a case classified in that period keeps the first pack");
        assertEquals(id, svc.activeAt(c.as(c.gov()), "malaria", today.plusDays(29)).pack().packId());
        assertEquals(v2.packId(), svc.activeAt(c.as(c.gov()), "malaria", today.plusDays(30)).pack().packId());
        var rep = svc.report(c.as(c.gov()));
        assertEquals(2, rep.packs()); assertEquals(1, rep.active().size()); assertEquals(v2.packId(), rep.active().getFirst().packId()); assertEquals(2, rep.approvals().size());
        assertEquals(1L, rep.byState().get("ACTIVE")); assertEquals(1L, rep.byState().get("RETIRED")); assertEquals(2, rep.fixtureRuns()); assertEquals(0, rep.failedFixtureRuns());
        var gone = svc.retire(c.as(c.gov()), v2.packId(), "approval:retire:v2", today.plusDays(60));
        assertEquals("RETIRED", gone.state()); assertNull(svc.activeAt(c.as(c.gov()), "malaria", today.plusDays(61)).pack());
        assertEquals(v2.packId(), svc.activeAt(c.as(c.gov()), "malaria", today.plusDays(59)).pack().packId());
    }

    @Test void failingFixturesSelfSignOffSyntheticInProductionAndSecondActivePackAreRefused() { // MS-35-T02
        Ctx c = ctx(); Refs r = refs(c, true); LocalDate today = LocalDate.now();
        UUID bad = UUID.randomUUID(); svc.draft(c.as(c.steward()), cmd(bad, "malaria", "bad1", "SYNTHETIC", r, failingFixtures()));
        var failed = svc.runFixtures(c.as(c.steward()), bad, UUID.randomUUID());
        assertEquals("DRAFT", failed.state(), "a failing run does not advance the pack"); assertFalse(failed.run().passed()); assertEquals(1, failed.run().failed());
        assertEquals(Boolean.FALSE, failed.fixtures().getFirst().passed()); assertEquals(Boolean.TRUE, failed.fixtures().get(1).passed());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.clinicalSignOff(c.as(c.clinical()), bad, "approval:x"), "failing fixtures block sign-off");
        assertEquals(1, denials(c.tenant(), "FIXTURES_NOT_PASSED"));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.authorityApproval(c.as(c.gov()), bad, "approval:x"), "no skipping states");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.activate(c.as(c.steward()), bad, "approval:x", today));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.draft(c.as(c.steward()), cmd(UUID.randomUUID(), "malaria", "cov1", "SYNTHETIC", r, List.of(goodFixtures().getFirst()))), "fixtures must include a case that should not match");
        assertEquals(1, denials(c.tenant(), "FIXTURE_COVERAGE_INCOMPLETE"));
        Refs unapproved = refs(c, false);
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.draft(c.as(c.steward()), cmd(UUID.randomUUID(), "malaria", "up1", "SYNTHETIC", unapproved, goodFixtures())), "an unapproved case policy is not referenced");
        assertEquals(1, denials(c.tenant(), "CASE_POLICY_NOT_APPROVED"));
        // Independence of sign-off.
        String dual = subject("dual"); grant(c.tenant(), dual, "programme_steward", "programme_definitions"); grant(c.tenant(), dual, "clinical_reviewer", "programme_definitions"); grant(c.tenant(), dual, "government_reviewer", "programme_definitions");
        UUID own = UUID.randomUUID(); svc.draft(c.as(dual), cmd(own, "measles", "own1", "SYNTHETIC", r, goodFixtures())); svc.runFixtures(c.as(dual), own, UUID.randomUUID());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.clinicalSignOff(c.as(dual), own, "approval:self"), "the author cannot sign off their own pack");
        assertEquals(1, denials(c.tenant(), "SELF_SIGN_OFF_PACK"));
        PackView p2 = passed(c, r, "measles", "two1", "SYNTHETIC");
        svc.clinicalSignOff(c.as(dual), p2.packId(), "approval:clinical:dual");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.authorityApproval(c.as(dual), p2.packId(), "approval:authority:dual"), "the clinical signer cannot also approve for the authority");
        assertEquals(1, denials(c.tenant(), "SIGN_OFF_NOT_INDEPENDENT"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.authorityApproval(principal(c.tenant(), c.gov(), false), p2.packId(), "approval:nomfa"), "authority approval needs step-up");
        String authorGov = subject("agov");
        grant(c.tenant(), authorGov, "programme_steward", "programme_definitions"); grant(c.tenant(), authorGov, "government_reviewer", "programme_definitions");
        UUID byGov = UUID.randomUUID(); svc.draft(c.as(authorGov), cmd(byGov, "measles", "gov1", "SYNTHETIC", r, goodFixtures())); svc.runFixtures(c.as(authorGov), byGov, UUID.randomUUID());
        svc.clinicalSignOff(c.as(c.clinical()), byGov, "approval:clinical:gov1");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.authorityApproval(c.as(authorGov), byGov, "approval:own"), "the author cannot approve for the authority");
        assertEquals(2, denials(c.tenant(), "SIGN_OFF_NOT_INDEPENDENT"));
        // Synthetic packs never go live in a production tenant.
        PackView syn = approved(c, r, "cholera", "syn1", "SYNTHETIC"); PackView real = approved(c, r, "cholera", "real1", "PRODUCTION");
        adminSql("insert into pk_tenant_setting(tenant_id,deployment_mode,set_by) values (?,'PRODUCTION','fixture')", c.tenant());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.activate(c.as(c.steward()), syn.packId(), "approval:act", today));
        assertEquals(1, denials(c.tenant(), "SYNTHETIC_PACK_NOT_ALLOWED_IN_PRODUCTION"));
        assertEquals("AUTHORITY_APPROVED", svc.detail(c.as(c.steward()), syn.packId()).state());
        assertEquals("ACTIVE", svc.activate(c.as(c.steward()), real.packId(), "approval:act:real", today).state(), "a production pack may be activated in a production tenant");
        adminSql("insert into pk_tenant_setting(tenant_id,deployment_mode,set_by) values (?,'NON_PRODUCTION','fixture')", c.tenant());
        assertThrows(org.springframework.dao.DataAccessException.class, () -> db.update("insert into pk_tenant_setting(tenant_id,deployment_mode,set_by) values (?,'NON_PRODUCTION','runtime')", c.tenant()), "the runtime login cannot change the deployment mode");
        // One active pack per programme; the newer pack must take effect after the current one.
        assertEquals("ACTIVE", svc.activate(c.as(c.steward()), syn.packId(), "approval:act:syn", today.plusDays(5)).state());
        assertEquals(List.of(syn.packId()), svc.report(c.as(c.gov())).active().stream().filter(a -> a.programmeRef().equals("cholera")).map(ActiveRow::packId).toList(), "only one active pack for the programme");
        assertEquals("RETIRED", svc.detail(c.as(c.gov()), real.packId()).state());
        PackView later = approved(c, r, "cholera", "late1", "SYNTHETIC");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.activate(c.as(c.steward()), later.packId(), "approval:act:late", today.plusDays(5)), "a new pack cannot take effect on or before the current one");
        assertEquals(1, denials(c.tenant(), "EFFECTIVE_DATE_NOT_AFTER_ACTIVE"));
        assertThrows(IllegalArgumentException.class, () -> svc.activate(c.as(c.steward()), later.packId(), "approval:act:past", today.minusDays(1)));
        assertThrows(IllegalStateException.class, () -> adminSql("update pk_pack_event set actor='tampered' where tenant_id=?", c.tenant()), "events are append-only");
    }

    @Test void replaysConflictsRolesAndTenantIsolation() { // MS-35-T03
        Ctx a = ctx(), b = ctx(); Refs r = refs(a, true); LocalDate today = LocalDate.now();
        UUID id = UUID.randomUUID(); var first = cmd(id, "malaria", "v1", "SYNTHETIC", r, goodFixtures());
        var d = svc.draft(a.as(a.steward()), first);
        assertEquals(d, svc.draft(a.as(a.steward()), first), "a replayed draft returns the stored pack");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.draft(a.as(a.steward()), cmd(id, "malaria", "v1", "PRODUCTION", r, goodFixtures())), "same id, different content");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.draft(a.as(a.steward()), cmd(UUID.randomUUID(), "malaria", "v1", "SYNTHETIC", r, goodFixtures())), "a version label is never reused for a programme");
        UUID run = UUID.randomUUID(); var fx = svc.runFixtures(a.as(a.steward()), id, run);
        assertEquals(fx, svc.runFixtures(a.as(a.steward()), id, run), "a replayed run returns the stored result");
        UUID other = UUID.randomUUID(); svc.draft(a.as(a.steward()), cmd(other, "malaria", "v2", "SYNTHETIC", r, goodFixtures()));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.runFixtures(a.as(a.steward()), other, run), "a run id belongs to one pack");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.runFixtures(a.as(a.steward()), id, UUID.randomUUID()), "a pack that passed is not run again");
        var sg = svc.clinicalSignOff(a.as(a.clinical()), id, "approval:c"); assertEquals(sg, svc.clinicalSignOff(a.as(a.clinical()), id, "approval:c"));
        var ap = svc.authorityApproval(a.as(a.gov()), id, "approval:g"); assertEquals(ap, svc.authorityApproval(a.as(a.gov()), id, "approval:g"));
        var act = svc.activate(a.as(a.steward()), id, "approval:a", today); assertEquals(act, svc.activate(a.as(a.steward()), id, "approval:a", today));
        assertEquals(1, svc.report(a.as(a.gov())).active().size());
        // Roles: each step belongs to one role, and an unknown person has none.
        assertThrows(FoundationExceptions.Denied.class, () -> svc.draft(a.as(a.clinical()), cmd(UUID.randomUUID(), "x1", "v1", "SYNTHETIC", r, goodFixtures())));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.runFixtures(a.as(a.gov()), other, UUID.randomUUID()));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.clinicalSignOff(a.as(a.steward()), other, "approval:z"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.activate(a.as(a.clinical()), other, "approval:z", today.plusDays(2)));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.retire(a.as(a.steward()), id, "approval:z", today));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.retire(principal(a.tenant(), a.gov(), false), id, "approval:z", today), "retiring needs step-up");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.packs(a.as(subject("none"))));
        assertTrue(denials(a.tenant(), "NO_ACTIVE_GRANT") >= 1);
        assertEquals(2, svc.packs(a.as(a.clinical())).size());
        // Tenant isolation: another tenant sees nothing and cannot reference this tenant's governed pieces.
        assertThrows(FoundationExceptions.Missing.class, () -> svc.detail(b.as(b.steward()), id));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.runFixtures(b.as(b.steward()), id, UUID.randomUUID()));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.clinicalSignOff(b.as(b.clinical()), id, "approval:x"));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.draft(b.as(b.steward()), cmd(UUID.randomUUID(), "malaria", "v1", "SYNTHETIC", r, goodFixtures())), "another tenant's case policy is not usable");
        assertTrue(svc.packs(b.as(b.gov())).isEmpty());
        assertNull(svc.activeAt(b.as(b.gov()), "malaria", today).pack());
        assertEquals(0, svc.report(b.as(b.gov())).packs());
    }

    @Test void reportCountsEveryPackEvenBeyondTheListCap() { // Review sweep: report must not reuse the capped 200-row list
        Ctx c = ctx(); Refs r = refs(c, true);
        PackView v = approved(c, r, "malaria", "old1", "SYNTHETIC");
        svc.activate(c.as(c.steward()), v.packId(), "approval:activate:old1", LocalDate.now());
        for (int i = 0; i < 205; i++) svc.draft(c.as(c.steward()), cmd(UUID.randomUUID(), "bulk", "b" + i, "SYNTHETIC", r, goodFixtures()));
        var rep = svc.report(c.as(c.gov()));
        assertEquals(206, rep.packs());
        assertEquals(List.of(v.packId()), rep.active().stream().map(ActiveRow::packId).toList(), "the older active pack is still reported");
        assertEquals(205L, rep.byState().get("DRAFT"));
    }
}

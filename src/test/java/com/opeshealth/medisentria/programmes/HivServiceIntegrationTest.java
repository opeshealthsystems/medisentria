package com.opeshealth.medisentria.programmes;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.reporting.PackService;
import com.opeshealth.medisentria.reporting.PackService.DraftCommand;
import com.opeshealth.medisentria.reporting.PackService.FixtureDef;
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
 * MS-15-T01..T03 as component proofs against PostgreSQL. The programme pack is built through the real MS-35 flow; the workflow, form and code set release
 * it references are privileged fixtures standing in for their owning modules (as in the pack test). Synthetic data only; scenarios stay PARTIAL.
 */
class HivServiceIntegrationTest extends FoundationTestBase {
    @Autowired SurveillanceService svc;
    @Autowired EpisodeService episodes;
    @Autowired PackService packs;
    @Autowired HivService hiv;
    static final String SYSTEM = "ICD-10-WHO", VERSION = "2019", CODE = "B20";

    private record Ctx(UUID tenant, String officer, String district, String hivOfficer, String clinician, String clinician2, String privacy) {
        Principal as(String who) { return principal(tenant, who); }
    }

    private Ctx ctx(boolean withPack) {
        UUID t = UUID.randomUUID();
        String pro = subject("pol"), apr = subject("apr"), off = subject("off"), dis = subject("dis"), ho = subject("hivo"), cl = subject("clin"), cl2 = subject("clin2"), pv = subject("priv");
        String stew = subject("stew"), sign = subject("sign"), gov = subject("gov");
        grant(t, pro, "government_reviewer", "disease_surveillance"); grant(t, apr, "government_reviewer", "disease_surveillance");
        grant(t, off, "surveillance_officer", "disease_surveillance"); grant(t, dis, "district_officer", "disease_surveillance");
        grant(t, ho, "hiv_programme_officer", "hiv_programme"); grant(t, cl, "assigned_clinician", "hiv_programme"); grant(t, cl2, "assigned_clinician", "hiv_programme");
        grant(t, pv, "privacy_officer", "hiv_programme");
        grant(t, stew, "programme_steward", "programme_definitions"); grant(t, sign, "clinical_reviewer", "programme_definitions"); grant(t, gov, "government_reviewer", "programme_definitions");
        UUID pol = UUID.randomUUID();
        svc.proposePolicy(principal(t, pro), new PolicyCommand(pol, SYSTEM, VERSION, CODE, 24, "basis", 30));
        svc.decidePolicy(principal(t, apr), pol, "APPROVE", "approval:syn");
        UUID other = UUID.randomUUID(); // an approved rule for a different condition, so its signals are classifiable (not quarantined)
        svc.proposePolicy(principal(t, pro), new PolicyCommand(other, SYSTEM, VERSION, "A00", 24, "basis", 30));
        svc.decidePolicy(principal(t, apr), other, "APPROVE", "approval:syn-other");
        if (withPack) {
            UUID wf = UUID.randomUUID(), fm = UUID.randomUUID(), rel = UUID.randomUUID();
            adminSql("insert into wf_definition(tenant_id,def_id,workflow_key,version,proposed_by) values (?,?,?,1,'fixture')", t, wf, "wf" + wf.toString().substring(0, 8));
            adminSql("insert into wf_definition_event(tenant_id,def_id,state,approval_ref,actor) values (?,?,'APPROVED','approval:wf','fixture-approver')", t, wf);
            adminSql("insert into fm_form(tenant_id,form_id,form_key,version,proposed_by) values (?,?,?,1,'fixture')", t, fm, "form" + fm.toString().substring(0, 8));
            adminSql("insert into fm_form_event(tenant_id,form_id,state,approval_ref,actor) values (?,?,'APPROVED','approval:form','fixture-approver')", t, fm);
            String system = "urn:syn:codes:" + rel.toString().substring(0, 8);
            adminSql("insert into terminology_release(tenant_id,release_id,system_uri,version,edition,source_licence,content_sha256,imported_by) values (?,?,?,'1','SYN','synthetic',?,'fixture')", t, rel, system, "a".repeat(64));
            adminSql("insert into terminology_active(tenant_id,system_uri,release_id,action,approval_ref,content_sha256,actor) values (?,?,?,'PUBLISH','approval:ts',?,'fixture-approver')", t, system, rel, "a".repeat(64));
            UUID pack = UUID.randomUUID();
            packs.draft(principal(t, stew), new DraftCommand(pack, "hiv", "v1", "SYNTHETIC", pol, wf, fm, rel, "report-policy:hiv-cascade",
                List.of(new FixtureDef("f1", "HIV notified in time", SYSTEM, VERSION, CODE, 12, true, true), new FixtureDef("f2", "Other condition", SYSTEM, VERSION, "A00", null, false, null))));
            packs.runFixtures(principal(t, stew), pack, UUID.randomUUID());
            packs.clinicalSignOff(principal(t, sign), pack, "approval:clinical:hiv");
            packs.authorityApproval(principal(t, gov), pack, "approval:authority:hiv");
            packs.activate(principal(t, stew), pack, "approval:activate:hiv", LocalDate.now());
        }
        return new Ctx(t, off, dis, ho, cl, cl2, pv);
    }

    private UUID episode(Ctx c, String link, String classification, String code) {
        var s = svc.ingest(c.as(c.officer()), new IngestCommand(UUID.randomUUID(), "evidence:" + UUID.randomUUID(), "v1", link, SYSTEM, VERSION, code, Instant.now().minus(Duration.ofDays(2))));
        var k = svc.classify(c.as(c.district()), s.signalId(), classification);
        return episodes.attach(c.as(c.district()), new AttachCommand(UUID.randomUUID(), k.signalId(), null)).episodeId();
    }

    @Test void enrolTrackVerifiedMilestonesAssignFollowUpAndReviewSuppressedCascade() { // MS-15-T01
        Ctx c = ctx(true);
        Instant when = Instant.now().minus(Duration.ofDays(1));
        UUID first = null;
        for (int i = 0; i < 6; i++) {
            UUID ep = episode(c, "link:h" + i, "CONFIRMED", CODE);
            UUID rec = UUID.randomUUID(); if (first == null) first = rec;
            var v = hiv.enrol(c.as(c.hivOfficer()), rec, ep, "enrolment:syn-" + i);
            assertEquals("hiv", v.programmeRef()); assertEquals("v1", v.policyVersion()); assertTrue(v.stillConfirmed());
            UUID m = UUID.randomUUID();
            hiv.addMilestone(c.as(c.hivOfficer()), rec, m, "TREATMENT_START", "evidence:rx-" + i, "STARTED", when);
            hiv.verifyMilestone(c.as(c.clinician()), rec, m, "VERIFIED", "SOURCE_CHECKED");
            UUID vl = UUID.randomUUID();
            hiv.addMilestone(c.as(c.hivOfficer()), rec, vl, "VIRAL_LOAD", "evidence:lab-" + i, i < 2 ? "NOT_SUPPRESSED" : "SUPPRESSED", when);
            if (i < 5) hiv.verifyMilestone(c.as(c.clinician()), rec, vl, "VERIFIED", "SOURCE_CHECKED");
        }
        var d = hiv.detail(c.as(c.clinician()), first);
        assertEquals(2, d.milestones().size()); assertEquals("VERIFIED", d.milestones().getFirst().verification());
        var fu = hiv.assignFollowUp(c.as(c.hivOfficer()), first, UUID.randomUUID(), c.clinician2(), LocalDate.now().plusDays(3), "MISSED_REFILL");
        assertEquals(c.clinician2(), fu.followUp().assignee()); assertFalse(fu.followUp().done()); assertFalse(fu.followUp().overdue());
        var done = hiv.addMilestone(c.as(c.clinician2()), first, UUID.randomUUID(), "FOLLOW_UP_VISIT", "evidence:visit-1", "ATTENDED", Instant.now());
        assertTrue(done.followUp().done());
        var r = hiv.report(c.as(c.privacy()));
        assertEquals("v1", r.definitionVersion());
        assertEquals(6L, r.cascade().get(0).value()); assertEquals(6L, r.cascade().get(1).value());
        assertEquals(5L, r.cascade().get(2).value(), "unverified viral load is not counted");
        assertNull(r.cascade().get(3).value()); assertTrue(r.cascade().get(3).suppressed(), "3 suppressed of 5 tested is a small cell");
        assertNull(r.suppressedPercentOfTested(), "a percentage would reveal the suppressed cell");
        assertEquals(2, r.unverifiedMilestones()); assertNotNull(r.sourceWatermark());
        String csv = hiv.exportCsv(c.as(c.privacy()));
        assertTrue(csv.startsWith("section,name,value\r\n")); assertTrue(csv.contains("indicator,ENROLLED_CONFIRMED,6\r\n"));
        assertTrue(csv.contains("indicator,VIRAL_LOAD_SUPPRESSED,SUPPRESSED\r\n"), "the export keeps small cells withheld");
        assertFalse(csv.contains("link:"), "no patient link leaves in the export");
        assertThrows(FoundationExceptions.Denied.class, () -> hiv.exportCsv(c.as(c.officer())));
    }

    @Test void noAutomaticDiagnosisNoSelfVerificationAndStrictSegmentation() { // MS-15-T02
        Ctx c = ctx(true);
        UUID suspected = episode(c, "link:s1", "SUSPECTED", CODE);
        assertThrows(FoundationExceptions.Rejected.class, () -> hiv.enrol(c.as(c.hivOfficer()), UUID.randomUUID(), suspected, "enrolment:s1"));
        assertEquals(1, denials(c.tenant(), "EPISODE_NOT_CONFIRMED"));
        UUID other = episode(c, "link:o1", "CONFIRMED", "A00");
        assertThrows(FoundationExceptions.Rejected.class, () -> hiv.enrol(c.as(c.hivOfficer()), UUID.randomUUID(), other, "enrolment:o1"));
        assertEquals(1, denials(c.tenant(), "PACK_MISMATCH"));
        assertEquals(0, adminCount("select count(*) from hiv_enrolment where tenant_id=?", c.tenant()), "prior state retained");
        Ctx nopack = ctx(false);
        UUID ep0 = episode(nopack, "link:n1", "CONFIRMED", CODE);
        assertThrows(FoundationExceptions.Rejected.class, () -> hiv.enrol(nopack.as(nopack.hivOfficer()), UUID.randomUUID(), ep0, "enrolment:n1"));
        assertEquals(1, denials(nopack.tenant(), "NO_ACTIVE_PACK"));
        // Self-verification is refused even holding both roles.
        String both = subject("both"); grant(c.tenant(), both, "hiv_programme_officer", "hiv_programme"); grant(c.tenant(), both, "assigned_clinician", "hiv_programme");
        UUID ep = episode(c, "link:b1", "CONFIRMED", CODE), rec = UUID.randomUUID(), m = UUID.randomUUID();
        hiv.enrol(c.as(both), rec, ep, "enrolment:b1");
        hiv.addMilestone(c.as(both), rec, m, "VIRAL_LOAD", "evidence:lab-b1", "SUPPRESSED", Instant.now().minus(Duration.ofHours(2)));
        assertThrows(FoundationExceptions.Rejected.class, () -> hiv.verifyMilestone(c.as(both), rec, m, "VERIFIED", "SOURCE_CHECKED"));
        assertEquals(1, denials(c.tenant(), "SELF_VERIFY"));
        assertThrows(IllegalArgumentException.class, () -> hiv.addMilestone(c.as(both), rec, UUID.randomUUID(), "VIRAL_LOAD", "evidence:x", "HIV_POSITIVE", Instant.now()), "no free-text status");
        assertThrows(FoundationExceptions.Rejected.class, () -> hiv.addMilestone(c.as(both), rec, UUID.randomUUID(), "VIRAL_LOAD", "evidence:x", "SUPPRESSED", Instant.now().plus(Duration.ofDays(2))));
        // Follow-up only to an authorised clinician, never to oneself, never in the past.
        assertThrows(FoundationExceptions.Rejected.class, () -> hiv.assignFollowUp(c.as(c.hivOfficer()), rec, UUID.randomUUID(), c.officer(), LocalDate.now().plusDays(1), "OVERDUE"));
        assertEquals(1, denials(c.tenant(), "ASSIGNEE_NOT_AUTHORISED"));
        assertThrows(FoundationExceptions.Rejected.class, () -> hiv.assignFollowUp(c.as(c.hivOfficer()), rec, UUID.randomUUID(), c.clinician(), LocalDate.now().minusDays(1), "OVERDUE"));
        assertEquals(1, denials(c.tenant(), "DUE_DATE_PAST"));
        // Segmentation: a surveillance, malaria or privacy role outside the HIV purpose sees nothing; privacy officer sees aggregates only.
        String mal = subject("mal"); grant(c.tenant(), mal, "malaria_officer", "malaria_programme");
        String wrongPurpose = subject("wp"); grant(c.tenant(), wrongPurpose, "hiv_programme_officer", "disease_surveillance");
        assertThrows(FoundationExceptions.Denied.class, () -> hiv.list(c.as(mal)));
        assertThrows(FoundationExceptions.Denied.class, () -> hiv.report(c.as(mal)));
        assertThrows(FoundationExceptions.Denied.class, () -> hiv.list(c.as(wrongPurpose)));
        assertThrows(FoundationExceptions.Denied.class, () -> hiv.detail(c.as(c.officer()), rec));
        assertThrows(FoundationExceptions.Denied.class, () -> hiv.detail(c.as(c.privacy()), rec), "the privacy officer reviews aggregates, not records");
        assertThrows(FoundationExceptions.Denied.class, () -> hiv.enrol(c.as(c.clinician()), UUID.randomUUID(), ep, "enrolment:x"));
        assertThrows(Exception.class, () -> adminSql("update hiv_milestone set result_code='X' where tenant_id=?", c.tenant()), "append-only");
        assertEquals(0, adminCount("select count(*) from information_schema.columns where table_name like 'hiv_%' and column_name ~ '(dose|dosage|regimen|diagnos|hiv_status)'"));
    }

    @Test void replayConflictTenantIsolationAndRoleDenial() { // MS-15-T03
        Ctx a = ctx(true), b = ctx(true);
        UUID ep = episode(a, "link:r1", "CONFIRMED", CODE), rec = UUID.randomUUID(), m = UUID.randomUUID(), fu = UUID.randomUUID();
        var v = hiv.enrol(a.as(a.hivOfficer()), rec, ep, "enrolment:r1");
        assertEquals(v, hiv.enrol(a.as(a.hivOfficer()), rec, ep, "enrolment:r1"));
        assertThrows(FoundationExceptions.Conflict.class, () -> hiv.enrol(a.as(a.hivOfficer()), rec, ep, "enrolment:other"));
        assertThrows(FoundationExceptions.Conflict.class, () -> hiv.enrol(a.as(a.hivOfficer()), UUID.randomUUID(), ep, "enrolment:r2"), "one enrolment per episode");
        Instant when = Instant.now().minus(Duration.ofHours(3));
        hiv.addMilestone(a.as(a.hivOfficer()), rec, m, "TREATMENT_START", "evidence:rx", "STARTED", when);
        var again = hiv.addMilestone(a.as(a.hivOfficer()), rec, m, "TREATMENT_START", "evidence:rx", "STARTED", when);
        assertEquals(1, again.milestones().size());
        assertThrows(FoundationExceptions.Conflict.class, () -> hiv.addMilestone(a.as(a.hivOfficer()), rec, m, "TREATMENT_START", "evidence:rx2", "STARTED", when));
        hiv.verifyMilestone(a.as(a.clinician()), rec, m, "VERIFIED", "SOURCE_CHECKED");
        hiv.verifyMilestone(a.as(a.clinician()), rec, m, "VERIFIED", "SOURCE_CHECKED");
        assertThrows(FoundationExceptions.Conflict.class, () -> hiv.verifyMilestone(a.as(a.clinician2()), rec, m, "REJECTED", "MISMATCH"));
        hiv.assignFollowUp(a.as(a.hivOfficer()), rec, fu, a.clinician(), LocalDate.now().plusDays(2), "OVERDUE");
        hiv.assignFollowUp(a.as(a.hivOfficer()), rec, fu, a.clinician(), LocalDate.now().plusDays(2), "OVERDUE");
        assertThrows(FoundationExceptions.Conflict.class, () -> hiv.assignFollowUp(a.as(a.hivOfficer()), rec, fu, a.clinician2(), LocalDate.now().plusDays(2), "OVERDUE"));
        assertEquals(1, adminCount("select count(*) from hiv_follow_up where tenant_id=?", a.tenant()));
        // Tenant isolation: tenant B cannot read or act on tenant A's record or episode.
        assertTrue(hiv.list(b.as(b.hivOfficer())).isEmpty());
        assertEquals(0L, hiv.report(b.as(b.privacy())).cascade().getFirst().value());
        assertThrows(FoundationExceptions.Missing.class, () -> hiv.detail(b.as(b.hivOfficer()), rec));
        assertThrows(FoundationExceptions.Missing.class, () -> hiv.addMilestone(b.as(b.hivOfficer()), rec, UUID.randomUUID(), "TREATMENT_START", "evidence:x", "STARTED", when));
        assertThrows(Exception.class, () -> hiv.enrol(b.as(b.hivOfficer()), UUID.randomUUID(), ep, "enrolment:spoof"));
        assertEquals(0, adminCount("select count(*) from hiv_enrolment where tenant_id=?", b.tenant()));
        // Role denial is audited.
        assertThrows(FoundationExceptions.Denied.class, () -> hiv.verifyMilestone(a.as(a.hivOfficer()), rec, m, "VERIFIED", "SOURCE_CHECKED"));
        assertThrows(FoundationExceptions.Denied.class, () -> hiv.assignFollowUp(a.as(a.clinician()), rec, UUID.randomUUID(), a.clinician2(), LocalDate.now().plusDays(1), "OVERDUE"));
        assertThrows(FoundationExceptions.Denied.class, () -> hiv.list(a.as(subject("none"))));
        assertTrue(denials(a.tenant(), "NO_ACTIVE_GRANT") >= 3);
    }

    @Test void smallCellsAreSuppressedButZeroIsShown() {
        assertEquals(new HivService.Cell("X", 0L, false), HivService.cell("X", 0));
        assertEquals(new HivService.Cell("X", null, true), HivService.cell("X", 4));
        assertEquals(new HivService.Cell("X", 5L, false), HivService.cell("X", 5));
    }
}

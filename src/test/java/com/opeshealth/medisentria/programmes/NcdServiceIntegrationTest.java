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
 * MS-18-T01..T03 as component proofs against PostgreSQL. The programme pack is built through the real MS-35 flow; the workflow, form and code set
 * release it references are privileged fixtures standing in for their owning modules. Synthetic data only; scenarios stay PARTIAL.
 */
class NcdServiceIntegrationTest extends FoundationTestBase {
    @Autowired SurveillanceService svc;
    @Autowired EpisodeService episodes;
    @Autowired PackService packs;
    @Autowired NcdService ncd;
    static final String SYSTEM = "ICD-10-WHO", VERSION = "2019", CODE = "I10";

    private record Ctx(UUID tenant, String officer, String district, String ncdOfficer, String clinician, String clinician2) {
        Principal as(String who) { return principal(tenant, who); }
    }

    private Ctx ctx(boolean withPack) { return ctx(withPack, false); }

    private Ctx ctx(boolean withPack, boolean withDiabetes) {
        UUID t = UUID.randomUUID();
        String pro = subject("pol"), apr = subject("apr"), off = subject("off"), dis = subject("dis"), no = subject("ncdo"), cl = subject("clin"), cl2 = subject("clin2");
        String stew = subject("stew"), sign = subject("sign"), gov = subject("gov");
        grant(t, pro, "government_reviewer", "disease_surveillance"); grant(t, apr, "government_reviewer", "disease_surveillance");
        grant(t, off, "surveillance_officer", "disease_surveillance"); grant(t, dis, "district_officer", "disease_surveillance");
        grant(t, no, "ncd_officer", "ncd_programme"); grant(t, cl, "assigned_clinician", "ncd_programme"); grant(t, cl2, "assigned_clinician", "ncd_programme");
        grant(t, stew, "programme_steward", "programme_definitions"); grant(t, sign, "clinical_reviewer", "programme_definitions"); grant(t, gov, "government_reviewer", "programme_definitions");
        UUID pol = UUID.randomUUID();
        svc.proposePolicy(principal(t, pro), new PolicyCommand(pol, SYSTEM, VERSION, CODE, 24, "basis", 30));
        svc.decidePolicy(principal(t, apr), pol, "APPROVE", "approval:syn");
        UUID other = UUID.randomUUID();
        svc.proposePolicy(principal(t, pro), new PolicyCommand(other, SYSTEM, VERSION, "E11", 24, "basis", 30));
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
            packs.draft(principal(t, stew), new DraftCommand(pack, "ncd", "v1", "SYNTHETIC", pol, wf, fm, rel, "report-policy:ncd-adherence",
                List.of(new FixtureDef("f1", "Hypertension notified in time", SYSTEM, VERSION, CODE, 12, true, true), new FixtureDef("f2", "Other condition", SYSTEM, VERSION, "E11", null, false, null))));
            packs.runFixtures(principal(t, stew), pack, UUID.randomUUID());
            packs.clinicalSignOff(principal(t, sign), pack, "approval:clinical:ncd");
            packs.authorityApproval(principal(t, gov), pack, "approval:authority:ncd");
            packs.activate(principal(t, stew), pack, "approval:activate:ncd", LocalDate.now());
            if (withDiabetes) { // a second condition with its own governed pack
                UUID dm = UUID.randomUUID();
                packs.draft(principal(t, stew), new DraftCommand(dm, "ncd-diabetes", "v1", "SYNTHETIC", other, wf, fm, rel, "report-policy:ncd-adherence",
                    List.of(new FixtureDef("f1", "Diabetes notified in time", SYSTEM, VERSION, "E11", 12, true, true), new FixtureDef("f2", "Other condition", SYSTEM, VERSION, CODE, null, false, null))));
                packs.runFixtures(principal(t, stew), dm, UUID.randomUUID());
                packs.clinicalSignOff(principal(t, sign), dm, "approval:clinical:dm");
                packs.authorityApproval(principal(t, gov), dm, "approval:authority:dm");
                packs.activate(principal(t, stew), dm, "approval:activate:dm", LocalDate.now());
            }
        }
        return new Ctx(t, off, dis, no, cl, cl2);
    }

    private UUID episode(Ctx c, String link, String classification, String code) {
        var s = svc.ingest(c.as(c.officer()), new IngestCommand(UUID.randomUUID(), "evidence:" + UUID.randomUUID(), "v1", link, SYSTEM, VERSION, code, Instant.now().minus(Duration.ofDays(2))));
        var k = svc.classify(c.as(c.district()), s.signalId(), classification);
        return episodes.attach(c.as(c.district()), new AttachCommand(UUID.randomUUID(), k.signalId(), null)).episodeId();
    }

    @Test void identifyCohortLinkCarePlanTrackMonitoringAndReviewAdherence() { // MS-18-T01
        Ctx c = ctx(true);
        Instant when = Instant.now().minus(Duration.ofDays(1));
        for (int i = 0; i < 6; i++) episode(c, "link:n" + i, "CONFIRMED", CODE);
        var cohort = ncd.eligible(c.as(c.ncdOfficer()));
        assertEquals(6, cohort.size());
        UUID first = null;
        int i = 0;
        for (var e : cohort) {
            UUID rec = UUID.randomUUID(); if (first == null) first = rec;
            var v = ncd.enrol(c.as(c.clinician()), rec, e.episodeId(), "enrolment:ncd-" + i, "care-plan:syn-" + i);
            assertEquals("ncd", v.programmeRef()); assertEquals("v1", v.policyVersion()); assertTrue(v.active()); assertEquals(c.clinician(), v.enrolledBy());
            UUID bp = UUID.randomUUID();
            ncd.addMonitoring(c.as(c.ncdOfficer()), rec, bp, "BLOOD_PRESSURE_CONTROL", "evidence:bp-" + i, "CONTROLLED", when);
            if (i < 5) ncd.verifyMonitoring(c.as(c.clinician()), rec, bp, "VERIFIED", "SOURCE_CHECKED");
            UUID fu = UUID.randomUUID();
            ncd.assignFollowUp(c.as(c.ncdOfficer()), rec, fu, c.clinician2(), LocalDate.now().plusDays(7), "ROUTINE_REVIEW");
            UUID visit = UUID.randomUUID();
            ncd.addMonitoring(c.as(c.clinician2()), rec, visit, "MONITORING_VISIT", "evidence:visit-" + i, "ATTENDED", Instant.now());
            ncd.verifyMonitoring(c.as(c.clinician()), rec, visit, "VERIFIED", "SOURCE_CHECKED");
            i++;
        }
        assertTrue(ncd.eligible(c.as(c.ncdOfficer())).isEmpty(), "enrolled episodes leave the cohort list");
        var d = ncd.detail(c.as(c.clinician2()), first);
        assertEquals(2, d.monitoring().size()); assertTrue(d.followUp().done()); assertEquals("care-plan:syn-0", d.carePlanRef());
        var r = ncd.report(c.as(c.ncdOfficer()));
        assertEquals("v1", r.definitionVersion());
        assertEquals(6L, r.cells().get(0).value());
        assertEquals(5L, r.cells().get(1).value(), "an unverified control result is not counted");
        assertEquals(6L, r.cells().get(2).value()); assertEquals(6L, r.cells().get(3).value());
        assertEquals("100.0", r.followUpAdherencePercent());
        assertEquals(1, r.unverifiedMonitoring()); assertNotNull(r.sourceWatermark());
        String csv = ncd.exportCsv(c.as(c.ncdOfficer()));
        assertTrue(csv.startsWith("section,name,value\r\n")); assertTrue(csv.contains("summary,followUpAdherencePercent,100.0\r\n"));
        assertFalse(csv.contains("link:"), "no patient link leaves in the export");
        // A verified outcome closes the record and removes it from the active cohort.
        UUID out = UUID.randomUUID();
        ncd.addMonitoring(c.as(c.ncdOfficer()), first, out, "OUTCOME", "evidence:transfer", "TRANSFERRED_OUT", Instant.now());
        var closed = ncd.verifyMonitoring(c.as(c.clinician()), first, out, "VERIFIED", "SOURCE_CHECKED");
        assertFalse(closed.active()); assertEquals("TRANSFERRED_OUT", closed.latestOutcome());
        var r2 = ncd.report(c.as(c.clinician()));
        assertEquals(5L, r2.cells().get(0).value());
    }

    @Test void noInferredDiagnosisFromScreeningAndRestrictedLongitudinalDetail() { // MS-18-T02
        Ctx c = ctx(true);
        UUID screening = episode(c, "link:s1", "SUSPECTED", CODE);
        assertThrows(FoundationExceptions.Rejected.class, () -> ncd.enrol(c.as(c.clinician()), UUID.randomUUID(), screening, "enrolment:s1", "care-plan:s1"));
        UUID probable = episode(c, "link:p1", "PROBABLE", CODE);
        assertThrows(FoundationExceptions.Rejected.class, () -> ncd.enrol(c.as(c.clinician()), UUID.randomUUID(), probable, "enrolment:p1", "care-plan:p1"));
        assertEquals(2, denials(c.tenant(), "NCD_SCREENING_ONLY"));
        assertTrue(ncd.eligible(c.as(c.ncdOfficer())).isEmpty(), "screening results are never offered as cohort members");
        UUID other = episode(c, "link:o1", "CONFIRMED", "E11");
        assertThrows(FoundationExceptions.Rejected.class, () -> ncd.enrol(c.as(c.clinician()), UUID.randomUUID(), other, "enrolment:o1", "care-plan:o1"));
        assertEquals(1, denials(c.tenant(), "NCD_PACK_MISMATCH"));
        assertEquals(0, adminCount("select count(*) from ncd_enrolment where tenant_id=?", c.tenant()), "prior state retained");
        Ctx nopack = ctx(false);
        UUID ep0 = episode(nopack, "link:n1", "CONFIRMED", CODE);
        assertThrows(FoundationExceptions.Rejected.class, () -> ncd.enrol(nopack.as(nopack.clinician()), UUID.randomUUID(), ep0, "enrolment:n1", "care-plan:n1"));
        assertEquals(1, denials(nopack.tenant(), "NCD_NO_ACTIVE_PACK"));
        // Only a clinician links the care plan; the officer identifies the cohort but cannot enrol.
        UUID ep = episode(c, "link:r1", "CONFIRMED", CODE), rec = UUID.randomUUID();
        assertThrows(FoundationExceptions.Denied.class, () -> ncd.enrol(c.as(c.ncdOfficer()), rec, ep, "enrolment:r1", "care-plan:r1"));
        ncd.enrol(c.as(c.clinician()), rec, ep, "enrolment:r1", "care-plan:r1");
        // Restricted longitudinal detail: a clinician not assigned to the record is refused and audited, and does not see it in the list.
        assertThrows(FoundationExceptions.Denied.class, () -> ncd.detail(c.as(c.clinician2()), rec));
        assertThrows(FoundationExceptions.Denied.class, () -> ncd.addMonitoring(c.as(c.clinician2()), rec, UUID.randomUUID(), "MONITORING_VISIT", "evidence:x", "ATTENDED", Instant.now()));
        assertEquals(2, denials(c.tenant(), "NCD_NOT_ASSIGNED"));
        assertTrue(ncd.list(c.as(c.clinician2())).isEmpty());
        assertEquals(1, ncd.list(c.as(c.ncdOfficer())).size());
        ncd.assignFollowUp(c.as(c.ncdOfficer()), rec, UUID.randomUUID(), c.clinician2(), LocalDate.now().plusDays(1), "ROUTINE_REVIEW");
        assertEquals(rec, ncd.detail(c.as(c.clinician2()), rec).recordId(), "the follow-up assignee may now open it");
        // Self-verification, unknown results, future dates, bad assignees and past due dates are refused.
        UUID m = UUID.randomUUID();
        ncd.addMonitoring(c.as(c.clinician()), rec, m, "GLYCAEMIC_CONTROL", "evidence:lab-r1", "NOT_CONTROLLED", Instant.now().minus(Duration.ofHours(2)));
        assertThrows(FoundationExceptions.Rejected.class, () -> ncd.verifyMonitoring(c.as(c.clinician()), rec, m, "VERIFIED", "SOURCE_CHECKED"));
        assertEquals(1, denials(c.tenant(), "SELF_VERIFY"));
        assertThrows(IllegalArgumentException.class, () -> ncd.addMonitoring(c.as(c.clinician()), rec, UUID.randomUUID(), "GLYCAEMIC_CONTROL", "evidence:x", "DIABETIC", Instant.now()), "no diagnosis as a result");
        assertThrows(FoundationExceptions.Rejected.class, () -> ncd.addMonitoring(c.as(c.clinician()), rec, UUID.randomUUID(), "MONITORING_VISIT", "evidence:x", "ATTENDED", Instant.now().plus(Duration.ofDays(2))));
        assertThrows(FoundationExceptions.Rejected.class, () -> ncd.assignFollowUp(c.as(c.ncdOfficer()), rec, UUID.randomUUID(), c.officer(), LocalDate.now().plusDays(1), "ROUTINE_REVIEW"));
        assertEquals(1, denials(c.tenant(), "NCD_ASSIGNEE_NOT_AUTHORISED"));
        assertThrows(FoundationExceptions.Rejected.class, () -> ncd.assignFollowUp(c.as(c.ncdOfficer()), rec, UUID.randomUUID(), c.clinician(), LocalDate.now().minusDays(1), "ROUTINE_REVIEW"));
        assertEquals(1, denials(c.tenant(), "NCD_DUE_DATE_PAST"));
        // Other purposes see nothing.
        String wrongPurpose = subject("wp"); grant(c.tenant(), wrongPurpose, "ncd_officer", "disease_surveillance");
        assertThrows(FoundationExceptions.Denied.class, () -> ncd.list(c.as(wrongPurpose)));
        assertThrows(FoundationExceptions.Denied.class, () -> ncd.report(c.as(c.officer())));
        assertThrows(Exception.class, () -> adminSql("update ncd_monitoring set result_code='X' where tenant_id=?", c.tenant()), "append-only");
        assertEquals(0, adminCount("select count(*) from information_schema.columns where table_name like 'ncd_%' and column_name ~ '(dose|dosage|medicine|diagnos|systolic|glucose)'"));
    }

    @Test void replayConflictTenantIsolationAndRoleDenial() { // MS-18-T03
        Ctx a = ctx(true), b = ctx(true);
        UUID ep = episode(a, "link:r1", "CONFIRMED", CODE), rec = UUID.randomUUID(), m = UUID.randomUUID(), fu = UUID.randomUUID();
        var v = ncd.enrol(a.as(a.clinician()), rec, ep, "enrolment:r1", "care-plan:r1");
        assertEquals(v, ncd.enrol(a.as(a.clinician()), rec, ep, "enrolment:r1", "care-plan:r1"));
        assertThrows(FoundationExceptions.Conflict.class, () -> ncd.enrol(a.as(a.clinician()), rec, ep, "enrolment:r1", "care-plan:other"));
        assertThrows(FoundationExceptions.Conflict.class, () -> ncd.enrol(a.as(a.clinician()), UUID.randomUUID(), ep, "enrolment:r2", "care-plan:r2"), "one enrolment per episode");
        Instant when = Instant.now().minus(Duration.ofHours(3));
        ncd.addMonitoring(a.as(a.ncdOfficer()), rec, m, "BLOOD_PRESSURE_CONTROL", "evidence:bp", "CONTROLLED", when);
        assertEquals(1, ncd.addMonitoring(a.as(a.ncdOfficer()), rec, m, "BLOOD_PRESSURE_CONTROL", "evidence:bp", "CONTROLLED", when).monitoring().size());
        assertThrows(FoundationExceptions.Conflict.class, () -> ncd.addMonitoring(a.as(a.ncdOfficer()), rec, m, "BLOOD_PRESSURE_CONTROL", "evidence:bp2", "CONTROLLED", when));
        ncd.verifyMonitoring(a.as(a.clinician()), rec, m, "VERIFIED", "SOURCE_CHECKED");
        ncd.verifyMonitoring(a.as(a.clinician()), rec, m, "VERIFIED", "SOURCE_CHECKED");
        ncd.assignFollowUp(a.as(a.ncdOfficer()), rec, fu, a.clinician2(), LocalDate.now().plusDays(2), "ROUTINE_REVIEW");
        assertThrows(FoundationExceptions.Conflict.class, () -> ncd.verifyMonitoring(a.as(a.clinician2()), rec, m, "REJECTED", "MISMATCH"));
        ncd.assignFollowUp(a.as(a.ncdOfficer()), rec, fu, a.clinician2(), LocalDate.now().plusDays(2), "ROUTINE_REVIEW");
        assertThrows(FoundationExceptions.Conflict.class, () -> ncd.assignFollowUp(a.as(a.ncdOfficer()), rec, fu, a.clinician(), LocalDate.now().plusDays(2), "ROUTINE_REVIEW"));
        assertEquals(1, adminCount("select count(*) from ncd_follow_up where tenant_id=?", a.tenant()));
        // Tenant isolation.
        assertTrue(ncd.list(b.as(b.ncdOfficer())).isEmpty());
        assertEquals(0L, ncd.report(b.as(b.ncdOfficer())).cells().getFirst().value());
        assertNull(ncd.report(b.as(b.ncdOfficer())).followUpAdherencePercent(), "no due follow-up is no figure, not zero");
        assertThrows(FoundationExceptions.Missing.class, () -> ncd.detail(b.as(b.ncdOfficer()), rec));
        assertThrows(FoundationExceptions.Missing.class, () -> ncd.addMonitoring(b.as(b.ncdOfficer()), rec, UUID.randomUUID(), "MONITORING_VISIT", "evidence:x", "ATTENDED", when));
        assertThrows(Exception.class, () -> ncd.enrol(b.as(b.clinician()), UUID.randomUUID(), ep, "enrolment:spoof", "care-plan:spoof"));
        assertEquals(0, adminCount("select count(*) from ncd_enrolment where tenant_id=?", b.tenant()));
        // Role denial is audited.
        assertThrows(FoundationExceptions.Denied.class, () -> ncd.verifyMonitoring(a.as(a.ncdOfficer()), rec, m, "VERIFIED", "SOURCE_CHECKED"));
        assertThrows(FoundationExceptions.Denied.class, () -> ncd.assignFollowUp(a.as(a.clinician()), rec, UUID.randomUUID(), a.clinician2(), LocalDate.now().plusDays(1), "ROUTINE_REVIEW"));
        assertThrows(FoundationExceptions.Denied.class, () -> ncd.eligible(a.as(a.officer())));
        assertThrows(FoundationExceptions.Denied.class, () -> ncd.list(a.as(subject("none"))));
        assertTrue(denials(a.tenant(), "NO_ACTIVE_GRANT") >= 4);
    }

    @Test void smallCellsAreSuppressedButZeroIsShown() {
        assertEquals(new NcdService.Cell("X", 0L, false), NcdService.cell("X", 0));
        assertEquals(new NcdService.Cell("X", null, true), NcdService.cell("X", 4));
        assertEquals(new NcdService.Cell("X", 5L, false), NcdService.cell("X", 5));
    }

    @Test void replayOfEnrolmentIsAuthorisedLikeDetail() {
        Ctx c = ctx(true);
        UUID ep = episode(c, "link:rp1", "CONFIRMED", CODE), rec = UUID.randomUUID();
        ncd.enrol(c.as(c.clinician()), rec, ep, "enrolment:rp1", "care-plan:rp1");
        long before = denials(c.tenant(), "NCD_NOT_ASSIGNED");
        assertThrows(FoundationExceptions.Denied.class, () -> ncd.enrol(c.as(c.clinician2()), rec, ep, "enrolment:rp1", "care-plan:rp1"), "an unassigned clinician cannot read a record by replaying");
        assertEquals(before + 1, denials(c.tenant(), "NCD_NOT_ASSIGNED"));
        assertEquals(rec, ncd.enrol(c.as(c.clinician()), rec, ep, "enrolment:rp1", "care-plan:rp1").recordId());
    }

    @Test void followUpOverdueIsSuppressedWithItsGroup() {
        // due = attended + overdue: a withheld member must not be derivable from the others.
        var g = NcdService.followUpCells(7, 4, 3);
        assertTrue(g.stream().allMatch(NcdService.Cell::suppressed));
        assertEquals(List.of("FOLLOW_UP_DUE", "FOLLOW_UP_ATTENDED", "FOLLOW_UP_OVERDUE"), g.stream().map(NcdService.Cell::indicator).toList());
        g = NcdService.followUpCells(10, 8, 2);
        assertTrue(g.stream().allMatch(NcdService.Cell::suppressed), "a small overdue count withholds due and attended too");
        g = NcdService.followUpCells(3, 0, 3);
        assertEquals(new NcdService.Cell("FOLLOW_UP_ATTENDED", 0L, false), g.get(1), "a true zero stays shown");
        assertTrue(g.get(0).suppressed() && g.get(2).suppressed());
        g = NcdService.followUpCells(12, 6, 6);
        assertEquals(List.of(12L, 6L, 6L), g.stream().map(NcdService.Cell::value).toList());
        assertTrue(g.stream().noneMatch(NcdService.Cell::suppressed));
        // End-to-end: the report carries no raw overdue total.
        Ctx c = ctx(true);
        assertEquals(5, ncd.report(c.as(c.ncdOfficer())).cells().size());
    }

    @Test void latestControlIsChosenByClinicalDate() {
        Instant t0 = Instant.parse("2026-11-01T10:00:00Z");
        UUID a = UUID.fromString("00000000-0000-0000-0000-000000000001"), b = UUID.fromString("00000000-0000-0000-0000-000000000002");
        var later = new NcdService.MonitoringView(a, "BLOOD_PRESSURE_CONTROL", "evidence:a", "CONTROLLED", t0.plusSeconds(3600), "x", "VERIFIED", "y");
        var earlierEnteredLast = new NcdService.MonitoringView(b, "BLOOD_PRESSURE_CONTROL", "evidence:b", "NOT_CONTROLLED", t0, "x", "VERIFIED", "y");
        assertEquals("CONTROLLED", NcdService.latestVerifiedControl(List.of(later, earlierEnteredLast)).resultCode(), "a late entry of an older result is not the latest");
        var tie = new NcdService.MonitoringView(b, "GLYCAEMIC_CONTROL", "evidence:b", "NOT_CONTROLLED", t0.plusSeconds(3600), "x", "VERIFIED", "y");
        assertEquals(b, NcdService.latestVerifiedControl(List.of(later, tie)).monitoringId());
        assertEquals(b, NcdService.latestVerifiedControl(List.of(tie, later)).monitoringId(), "ties are broken deterministically, not by order");
    }

    @Test void followUpNeedsAVisitThatTookPlaceAfterTheAssignment() {
        Ctx c = ctx(true);
        UUID ep = episode(c, "link:fu1", "CONFIRMED", CODE), rec = UUID.randomUUID();
        ncd.enrol(c.as(c.clinician()), rec, ep, "enrolment:fu1", "care-plan:fu1");
        ncd.assignFollowUp(c.as(c.ncdOfficer()), rec, UUID.randomUUID(), c.clinician2(), LocalDate.now().plusDays(3), "ROUTINE_REVIEW");
        UUID old = UUID.randomUUID();
        ncd.addMonitoring(c.as(c.clinician2()), rec, old, "MONITORING_VISIT", "evidence:old-visit", "ATTENDED", Instant.now().minus(Duration.ofDays(2)));
        assertFalse(ncd.verifyMonitoring(c.as(c.clinician()), rec, old, "VERIFIED", "SOURCE_CHECKED").followUp().done(), "an earlier visit entered late does not complete the follow-up");
        UUID fresh = UUID.randomUUID();
        ncd.addMonitoring(c.as(c.clinician2()), rec, fresh, "MONITORING_VISIT", "evidence:new-visit", "ATTENDED", Instant.now());
        assertTrue(ncd.verifyMonitoring(c.as(c.clinician()), rec, fresh, "VERIFIED", "SOURCE_CHECKED").followUp().done());
    }

    /** A registered synthetic facility (privileged fixture standing in for the CORE-03 registry flow). */
    private String facility(UUID t) {
        UUID f = UUID.randomUUID();
        adminSql("insert into facility_submission(tenant_id,facility_ref,revision,official_code,authority_ref,registry_basis,licence_ref,licence_expiry,geography_code,representative_ref,submitted_by)"
            + " values (?,?,1,?,'authority:syn','LICENSED','licence:syn',current_date+365,'GEO-SYN','rep:syn','fixture')", t, f, "SYN-" + f.toString().substring(0, 8));
        return "facility:" + f;
    }

    @Test void facilityScopedStaffSeeAndActOnlyAtTheirFacility() { // MS-18 gap closure: facility scope
        Ctx c = ctx(true);
        String a = facility(c.tenant()), b = facility(c.tenant());
        String offA = subject("ncdoA"), clinA = subject("clinA");
        grant(c.tenant(), offA, "ncd_officer", "ncd_programme", a); grant(c.tenant(), clinA, "assigned_clinician", "ncd_programme", a);
        UUID atA = UUID.randomUUID(), atB = UUID.randomUUID();
        assertEquals(a, ncd.enrol(c.as(c.clinician()), atA, episode(c, "link:fa", "CONFIRMED", CODE), "enrolment:fa", "care-plan:fa", a).facilityRef());
        ncd.enrol(c.as(c.clinician()), atB, episode(c, "link:fb", "CONFIRMED", CODE), "enrolment:fb", "care-plan:fb", b);
        assertEquals(List.of(atA), ncd.list(c.as(offA)).stream().map(NcdService.RecordView::recordId).toList(), "a facility officer sees only that facility");
        assertEquals(2, ncd.list(c.as(c.ncdOfficer())).size());
        assertEquals(atA, ncd.detail(c.as(offA), atA).recordId());
        assertThrows(FoundationExceptions.Missing.class, () -> ncd.detail(c.as(offA), atB));
        assertThrows(FoundationExceptions.Missing.class, () -> ncd.assignFollowUp(c.as(offA), atB, UUID.randomUUID(), clinA, LocalDate.now().plusDays(3), "ROUTINE_REVIEW"));
        assertTrue(adminCount("select count(*) from audit_event where tenant_id=? and decision='DENY' and reason_code='FACILITY_OUT_OF_SCOPE' and action=?", c.tenant(), "NCD_READ") >= 1, "a cross-facility read is refused and audited: NCD_READ");
        assertTrue(adminCount("select count(*) from audit_event where tenant_id=? and decision='DENY' and reason_code='FACILITY_OUT_OF_SCOPE' and action=?", c.tenant(), "NCD_FOLLOW_UP_ASSIGN") >= 1, "a cross-facility read is refused and audited: NCD_FOLLOW_UP_ASSIGN");
        assertEquals(clinA, ncd.assignFollowUp(c.as(offA), atA, UUID.randomUUID(), clinA, LocalDate.now().plusDays(3), "ROUTINE_REVIEW").followUp().assignee());
        assertThrows(FoundationExceptions.Rejected.class, () -> ncd.assignFollowUp(c.as(c.ncdOfficer()), atB, UUID.randomUUID(), clinA, LocalDate.now().plusDays(3), "ROUTINE_REVIEW"),
            "a clinician scoped to A cannot be assigned a record held at B");
        UUID ep = episode(c, "link:fx", "CONFIRMED", CODE);
        assertThrows(FoundationExceptions.Rejected.class, () -> ncd.enrol(c.as(clinA), UUID.randomUUID(), ep, "enrolment:fx", "care-plan:fx", b));
        assertEquals(3, denials(c.tenant(), "FACILITY_OUT_OF_SCOPE"), "refused commands and, since the facility-scope sweep, refused reads by id");
        assertEquals(a, ncd.enrol(c.as(clinA), UUID.randomUUID(), ep, "enrolment:fx", "care-plan:fx", a).facilityRef());
        assertTrue(ncd.report(c.as(offA)).cells().getFirst().suppressed(), "two active records at A is a small cell");
    }

    /** 210 newer unconfirmed episodes for the code, and optionally a newer enrolment on each with no facility (privileged bulk fixture). */
    private void bulk(UUID t, String table, UUID packId, String extraCols, String extraVals) {
        adminSql("insert into disease_episode(tenant_id,episode_id,patient_link,code_system,code_version,condition_code,opened_by,opened_at)"
            + " select ?, gen_random_uuid(), ?||g, ?, ?, ?, 'fixture', clock_timestamp()+interval '1 minute' from generate_series(1,210) g", t, table == null ? "link:open-" : "link:bulk-", SYSTEM, VERSION, CODE);
        if (table != null) adminSql("insert into " + table + "(tenant_id,record_id,episode_id,pack_id,enrolment_ref,created_by,created_at" + extraCols + ")"
            + " select e.tenant_id, gen_random_uuid(), e.episode_id, ?, 'enrolment:bulk-'||e.patient_link, 'fixture', clock_timestamp()+interval '1 minute'" + extraVals
            + " from disease_episode e where e.tenant_id=? and e.patient_link like 'link:bulk-%'", packId, t);
    }

    @Test void assignedRecordsAndEligibleEpisodesAreFoundBeyondTheFirstPage() { // addendum: no filter after LIMIT
        Ctx c = ctx(true);
        UUID confirmedLeft = episode(c, "link:old-confirmed", "CONFIRMED", CODE);
        UUID mine = UUID.randomUUID();
        var v = ncd.enrol(c.as(c.clinician()), mine, episode(c, "link:old-mine", "CONFIRMED", CODE), "enrolment:old-mine", "care-plan:old");
        bulk(c.tenant(), "ncd_enrolment", v.packId(), ",care_plan_ref", ",'care-plan:bulk'"); bulk(c.tenant(), null, null, "", "");
        assertEquals(List.of(mine), ncd.list(c.as(c.clinician())).stream().map(NcdService.RecordView::recordId).toList(), "the clinician's own record is found behind 210 newer ones");
        assertEquals(200, ncd.list(c.as(c.ncdOfficer())).size());
        assertEquals(11, ncd.list(c.as(c.ncdOfficer()), 1).size());
        assertTrue(ncd.eligible(c.as(c.ncdOfficer())).stream().anyMatch(e -> e.episodeId().equals(confirmedLeft)));
    }

    @Test void severalConditionsEachUnderTheirOwnPackAreEnrolledAndReportedSeparately() { // MS-18 gap closure: more than one condition
        Ctx c = ctx(true, true);
        for (int i = 0; i < 6; i++) episode(c, "link:ht" + i, "CONFIRMED", CODE);
        for (int i = 0; i < 5; i++) episode(c, "link:dm" + i, "CONFIRMED", "E11");
        UUID suspectedDm = episode(c, "link:dm-s", "SUSPECTED", "E11");
        var cohort = ncd.eligible(c.as(c.ncdOfficer()));
        assertEquals(11, cohort.size(), "both conditions are identified, and only confirmed episodes");
        int i = 0;
        for (var e : cohort) {
            var v = ncd.enrol(c.as(c.clinician()), UUID.randomUUID(), e.episodeId(), "enrolment:multi-" + i, "care-plan:multi-" + i++);
            assertEquals(e.conditionCode().equals("E11") ? "ncd-diabetes" : "ncd", v.programmeRef(), "each record keeps its own condition pack");
        }
        assertThrows(FoundationExceptions.Rejected.class, () -> ncd.enrol(c.as(c.clinician()), UUID.randomUUID(), suspectedDm, "enrolment:dm-s", "care-plan:dm-s"));
        var r = ncd.report(c.as(c.ncdOfficer()));
        assertEquals(11L, r.cells().getFirst().value());
        assertEquals(List.of("E11", CODE), r.activeByCondition().stream().map(NcdService.Cell::indicator).toList());
        assertEquals(5L, r.activeByCondition().get(0).value()); assertEquals(6L, r.activeByCondition().get(1).value());
        assertTrue(ncd.exportCsv(c.as(c.ncdOfficer())).contains("condition,E11,5\r\n"));
    }

    @Test void oneWithheldConditionCellIsProtectedFromSubtraction() {
        var g = NcdService.conditionCells(new java.util.TreeMap<>(java.util.Map.of("A", 2L, "B", 9L, "C", 30L, "D", 0L)));
        assertTrue(g.get(0).suppressed()); assertTrue(g.get(1).suppressed(), "the next smallest is withheld too");
        assertEquals(30L, g.get(2).value()); assertEquals(0L, g.get(3).value());
    }

    @Test void aTotalThatWouldPinDownWithheldConditionCellsIsWithheldInReportAndCsv() { // Codex P2 on #74: 4 + 4 = 8 reveals both cells
        Ctx c = ctx(true, true);
        for (int i = 0; i < 4; i++) episode(c, "link:ht4-" + i, "CONFIRMED", CODE);
        for (int i = 0; i < 4; i++) episode(c, "link:dm4-" + i, "CONFIRMED", "E11");
        int i = 0;
        for (var e : ncd.eligible(c.as(c.ncdOfficer()))) ncd.enrol(c.as(c.clinician()), UUID.randomUUID(), e.episodeId(), "enrolment:p-" + i, "care-plan:p-" + i++);
        var r = ncd.report(c.as(c.ncdOfficer()));
        assertTrue(r.activeByCondition().stream().allMatch(NcdService.Cell::suppressed));
        assertTrue(r.cells().getFirst().suppressed(), "the total would reveal that each withheld cell is 4");
        assertNull(r.cells().getFirst().value());
        String csv = ncd.exportCsv(c.as(c.ncdOfficer()));
        assertTrue(csv.contains("indicator,ACTIVE_COHORT,SUPPRESSED\r\n"), csv);
        assertFalse(csv.contains("ACTIVE_COHORT,8"), csv);
    }

    @Test void threeWithheldConditionCellsOfFourMakeTheTotalUnsafe() {
        var byCondition = new java.util.TreeMap<>(java.util.Map.of("A", 4L, "B", 4L, "C", 4L));
        var g = NcdService.conditionCells(byCondition);
        assertTrue(g.stream().allMatch(NcdService.Cell::suppressed));
        assertTrue(NcdService.totalRevealsWithheld(byCondition, g), "12 = 3 x 4 would be disclosed");
        var safe = new java.util.TreeMap<>(java.util.Map.of("A", 2L, "B", 9L, "C", 30L));
        assertFalse(NcdService.totalRevealsWithheld(safe, NcdService.conditionCells(safe)), "a complementary cell keeps the residual ambiguous");
    }
}

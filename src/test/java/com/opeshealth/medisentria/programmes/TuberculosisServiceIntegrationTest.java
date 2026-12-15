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
 * MS-16-T01..T03 as component proofs against PostgreSQL. The programme pack is built through the real MS-35 flow; the workflow, form and code set release
 * it references are privileged fixtures standing in for their owning modules (as in the pack test). Synthetic data only; scenarios stay PARTIAL.
 */
class TuberculosisServiceIntegrationTest extends FoundationTestBase {
    @Autowired SurveillanceService svc;
    @Autowired EpisodeService episodes;
    @Autowired PackService packs;
    @Autowired TuberculosisService tb;
    static final String SYSTEM = "ICD-10-WHO", VERSION = "2019", CODE = "A15";

    private record Ctx(UUID tenant, String officer, String district, String tbOfficer, String clinician, String clinician2, String officer2) {
        Principal as(String who) { return principal(tenant, who); }
    }

    private Ctx ctx(boolean withPack) {
        UUID t = UUID.randomUUID();
        String pro = subject("pol"), apr = subject("apr"), off = subject("off"), dis = subject("dis"), ho = subject("tbo"), cl = subject("clin"), cl2 = subject("clin2"), o2 = subject("tbo2");
        String stew = subject("stew"), sign = subject("sign"), gov = subject("gov");
        grant(t, pro, "government_reviewer", "disease_surveillance"); grant(t, apr, "government_reviewer", "disease_surveillance");
        grant(t, off, "surveillance_officer", "disease_surveillance"); grant(t, dis, "district_officer", "disease_surveillance");
        grant(t, ho, "tb_programme_officer", "tb_programme"); grant(t, cl, "assigned_clinician", "tb_programme"); grant(t, cl2, "assigned_clinician", "tb_programme");
        grant(t, o2, "tb_programme_officer", "tb_programme");
        grant(t, stew, "programme_steward", "programme_definitions"); grant(t, sign, "clinical_reviewer", "programme_definitions"); grant(t, gov, "government_reviewer", "programme_definitions");
        UUID pol = UUID.randomUUID();
        svc.proposePolicy(principal(t, pro), new PolicyCommand(pol, SYSTEM, VERSION, CODE, 24, "basis", 30));
        svc.decidePolicy(principal(t, apr), pol, "APPROVE", "approval:syn");
        UUID other = UUID.randomUUID(); // a second approved condition, so a confirmed non-TB episode exists for the mismatch check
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
            packs.draft(principal(t, stew), new DraftCommand(pack, "tuberculosis", "v1", "SYNTHETIC", pol, wf, fm, rel, "report-policy:tb-outcomes",
                List.of(new FixtureDef("f1", "TB notified in time", SYSTEM, VERSION, CODE, 12, true, true), new FixtureDef("f2", "Other condition", SYSTEM, VERSION, "A00", null, false, null))));
            packs.runFixtures(principal(t, stew), pack, UUID.randomUUID());
            packs.clinicalSignOff(principal(t, sign), pack, "approval:clinical:tb");
            packs.authorityApproval(principal(t, gov), pack, "approval:authority:tb");
            packs.activate(principal(t, stew), pack, "approval:activate:tb", LocalDate.now());
        }
        return new Ctx(t, off, dis, ho, cl, cl2, o2);
    }

    private UUID episode(Ctx c, String link, String classification, String code) {
        var s = svc.ingest(c.as(c.officer()), new IngestCommand(UUID.randomUUID(), "evidence:" + UUID.randomUUID(), "v1", link, SYSTEM, VERSION, code, Instant.now().minus(Duration.ofDays(2))));
        var k = svc.classify(c.as(c.district()), s.signalId(), classification);
        return episodes.attach(c.as(c.district()), new AttachCommand(UUID.randomUUID(), k.signalId(), null)).episodeId();
    }

    private UUID enrolled(Ctx c, String suffix, String facility) {
        UUID rec = UUID.randomUUID();
        tb.enrol(c.as(c.tbOfficer()), rec, episode(c, "link:" + suffix, "CONFIRMED", CODE), "enrolment:" + suffix, facility);
        return rec;
    }

    private void verified(Ctx c, UUID rec, String kind, String result) {
        UUID m = UUID.randomUUID();
        tb.addMilestone(c.as(c.tbOfficer()), rec, m, kind, "evidence:" + m, result, Instant.now().minus(Duration.ofDays(1)));
        tb.verifyMilestone(c.as(c.clinician()), rec, m, "VERIFIED", "SOURCE_CHECKED");
    }

    @Test void linkTrackTransferFollowUpReconcileOutcomeAndReport() { // MS-16-T01
        Ctx c = ctx(true);
        UUID first = null;
        for (int i = 0; i < 6; i++) {
            UUID rec = enrolled(c, "t" + i, "facility:A");
            if (first == null) first = rec;
            verified(c, rec, "DIAGNOSTIC_TEST", "POSITIVE");
            verified(c, rec, "TREATMENT_START", "STARTED");
        }
        var d = tb.detail(c.as(c.clinician()), first);
        assertEquals("tuberculosis", d.programmeRef()); assertEquals("v1", d.policyVersion()); assertTrue(d.stillConfirmed()); assertEquals("facility:A", d.holdingFacility());
        // Transfer: still held by A until a different officer acknowledges; then held by B only.
        UUID tr = UUID.randomUUID();
        var pending = tb.requestTransfer(c.as(c.tbOfficer()), first, tr, "transfer:t0", "facility:B");
        assertEquals("facility:A", pending.holdingFacility()); assertNotNull(pending.pendingTransfer());
        var moved = tb.acknowledgeTransfer(c.as(c.officer2()), first, tr, "ACCEPTED", "RECEIVED");
        assertEquals("facility:B", moved.holdingFacility()); assertNull(moved.pendingTransfer());
        // Follow-up assignment and completion.
        var fu = tb.assignFollowUp(c.as(c.tbOfficer()), first, UUID.randomUUID(), c.clinician2(), LocalDate.now().plusDays(3), "MISSED_VISIT");
        assertEquals(c.clinician2(), fu.followUp().assignee()); assertFalse(fu.followUp().done());
        assertTrue(tb.addMilestone(c.as(c.clinician2()), first, UUID.randomUUID(), "FOLLOW_UP_VISIT", "evidence:visit-1", "ATTENDED", Instant.now()).followUp().done());
        // Outcome reconciliation: proposed by one person, verified by another; unverified outcome does not close the record.
        UUID out = UUID.randomUUID();
        var proposed = tb.addMilestone(c.as(c.tbOfficer()), first, out, "OUTCOME", "evidence:register-1", "CURED", Instant.now().minus(Duration.ofHours(1)));
        assertNull(proposed.outcome());
        assertEquals("CURED", tb.verifyMilestone(c.as(c.clinician()), first, out, "VERIFIED", "REGISTER_CHECKED").outcome());
        var r = tb.report(c.as(c.clinician()));
        assertEquals("v1", r.definitionVersion());
        assertEquals(6L, r.indicators().get(0).value()); assertEquals(6L, r.indicators().get(1).value()); assertEquals(6L, r.indicators().get(2).value());
        assertTrue(r.indicators().stream().filter(x -> x.indicator().equals("OUTCOME_CURED")).findFirst().orElseThrow().suppressed(), "one cured is a small cell");
        assertEquals(0L, r.indicators().stream().filter(x -> x.indicator().equals("OUTCOME_DIED")).findFirst().orElseThrow().value(), "zero is shown");
        assertNull(r.treatmentSuccessPercent());
        assertEquals(2, r.byFacility().size(), "transferred record counted at B only");
        assertEquals(5L, r.byFacility().stream().filter(x -> x.facilityRef().equals("facility:A")).findFirst().orElseThrow().enrolled());
        assertTrue(r.byFacility().stream().filter(x -> x.facilityRef().equals("facility:B")).findFirst().orElseThrow().suppressed());
        String csv = tb.exportCsv(c.as(c.clinician()));
        assertTrue(csv.contains("indicator,OUTCOME_CURED,SUPPRESSED\r\n")); assertTrue(csv.contains("indicator,OUTCOME_DIED,0\r\n"));
        assertTrue(csv.contains("facility,facility:A,5\r\n")); assertTrue(csv.contains("facility,facility:B,SUPPRESSED\r\n"));
        assertFalse(csv.contains("link:"), "no patient link leaves in the export");
        assertEquals(0, r.pendingTransfers()); assertEquals(1, r.unverifiedMilestones()); assertNotNull(r.sourceWatermark());
        assertTrue(adminCount("select count(*) from audit_event where tenant_id=? and action='TB_REPORT'", c.tenant()) >= 1);
    }

    @Test void noRegimenNoUnconfirmedLinkAndTransferAcknowledgementPreventsDoubleCounting() { // MS-16-T02
        Ctx c = ctx(true);
        UUID suspected = episode(c, "link:s1", "SUSPECTED", CODE);
        assertThrows(FoundationExceptions.Rejected.class, () -> tb.enrol(c.as(c.tbOfficer()), UUID.randomUUID(), suspected, "enrolment:s1", "facility:A"));
        assertEquals(1, denials(c.tenant(), "EPISODE_NOT_CONFIRMED"));
        UUID other = episode(c, "link:o1", "CONFIRMED", "A00");
        assertThrows(FoundationExceptions.Rejected.class, () -> tb.enrol(c.as(c.tbOfficer()), UUID.randomUUID(), other, "enrolment:o1", "facility:A"));
        assertEquals(1, denials(c.tenant(), "DEFINITION_MISMATCH"));
        Ctx nopack = ctx(false);
        UUID ep0 = episode(nopack, "link:n1", "CONFIRMED", CODE);
        assertThrows(FoundationExceptions.Rejected.class, () -> tb.enrol(nopack.as(nopack.tbOfficer()), UUID.randomUUID(), ep0, "enrolment:n1", "facility:A"));
        assertEquals(1, denials(nopack.tenant(), "NO_ACTIVE_DEFINITION"));
        assertEquals(0, adminCount("select count(*) from tb_enrolment where tenant_id=?", c.tenant()), "prior state retained");
        UUID rec = enrolled(c, "x1", "facility:A");
        // No regimen invented: only fixed result codes, no free text, no regimen/drug/dose columns.
        assertThrows(IllegalArgumentException.class, () -> tb.addMilestone(c.as(c.tbOfficer()), rec, UUID.randomUUID(), "TREATMENT_START", "evidence:x", "2HRZE/4HR", Instant.now()));
        assertThrows(IllegalArgumentException.class, () -> tb.addMilestone(c.as(c.tbOfficer()), rec, UUID.randomUUID(), "REGIMEN", "evidence:x", "STARTED", Instant.now()));
        assertEquals(0, adminCount("select count(*) from information_schema.columns where table_name like 'tb\\_%' and column_name ~ '(dose|dosage|regimen|drug|diagnos)'"));
        // Transfer rules.
        assertThrows(FoundationExceptions.Rejected.class, () -> tb.requestTransfer(c.as(c.tbOfficer()), rec, UUID.randomUUID(), "transfer:same", "facility:A"));
        assertEquals(1, denials(c.tenant(), "TRANSFER_SAME_FACILITY"));
        UUID tr = UUID.randomUUID();
        tb.requestTransfer(c.as(c.tbOfficer()), rec, tr, "transfer:x1", "facility:B");
        assertThrows(FoundationExceptions.Rejected.class, () -> tb.requestTransfer(c.as(c.tbOfficer()), rec, UUID.randomUUID(), "transfer:x2", "facility:C"));
        assertEquals(1, denials(c.tenant(), "TB_TRANSFER_PENDING"));
        assertThrows(FoundationExceptions.Rejected.class, () -> tb.acknowledgeTransfer(c.as(c.tbOfficer()), rec, tr, "ACCEPTED", "RECEIVED"));
        assertEquals(1, denials(c.tenant(), "TRANSFER_SELF_ACKNOWLEDGE"));
        assertThrows(FoundationExceptions.Rejected.class, () -> tb.addMilestone(c.as(c.tbOfficer()), rec, UUID.randomUUID(), "OUTCOME", "evidence:o", "CURED", Instant.now()), "no outcome while transfer waits");
        var r = tb.report(c.as(c.tbOfficer()));
        assertEquals(1, r.byFacility().size(), "unacknowledged transfer: still counted once, at the sender");
        assertEquals("facility:A", r.byFacility().getFirst().facilityRef()); assertEquals(1, r.pendingTransfers());
        var declined = tb.acknowledgeTransfer(c.as(c.officer2()), rec, tr, "DECLINED", "NOT_RECEIVED");
        assertEquals("facility:A", declined.holdingFacility()); assertNull(declined.pendingTransfer());
        // Outcome reconciliation: self-verification refused even holding both roles; only one verified outcome.
        String both = subject("both"); grant(c.tenant(), both, "tb_programme_officer", "tb_programme"); grant(c.tenant(), both, "assigned_clinician", "tb_programme");
        UUID o1 = UUID.randomUUID(), o2 = UUID.randomUUID();
        tb.addMilestone(c.as(both), rec, o1, "OUTCOME", "evidence:o1", "TREATMENT_COMPLETED", Instant.now().minus(Duration.ofHours(2)));
        tb.addMilestone(c.as(c.tbOfficer()), rec, o2, "OUTCOME", "evidence:o2", "DIED", Instant.now().minus(Duration.ofHours(2)));
        assertThrows(FoundationExceptions.Rejected.class, () -> tb.verifyMilestone(c.as(both), rec, o1, "VERIFIED", "SOURCE_CHECKED"));
        assertEquals(1, denials(c.tenant(), "SELF_VERIFY"));
        tb.verifyMilestone(c.as(c.clinician()), rec, o1, "VERIFIED", "SOURCE_CHECKED");
        assertThrows(FoundationExceptions.Rejected.class, () -> tb.verifyMilestone(c.as(c.clinician()), rec, o2, "VERIFIED", "SOURCE_CHECKED"));
        assertEquals("TREATMENT_COMPLETED", tb.detail(c.as(c.clinician()), rec).outcome(), "prior effective outcome retained");
        assertThrows(FoundationExceptions.Rejected.class, () -> tb.requestTransfer(c.as(c.tbOfficer()), rec, UUID.randomUUID(), "transfer:x3", "facility:C"));
        assertThrows(FoundationExceptions.Rejected.class, () -> tb.assignFollowUp(c.as(c.tbOfficer()), rec, UUID.randomUUID(), c.clinician(), LocalDate.now().plusDays(1), "OVERDUE"));
        assertTrue(denials(c.tenant(), "OUTCOME_RECORDED") >= 3);
        // Follow-up assignee rules.
        UUID rec2 = enrolled(c, "x2", "facility:A");
        assertThrows(FoundationExceptions.Rejected.class, () -> tb.assignFollowUp(c.as(c.tbOfficer()), rec2, UUID.randomUUID(), c.officer(), LocalDate.now().plusDays(1), "OVERDUE"));
        assertEquals(1, denials(c.tenant(), "ASSIGNEE_NOT_CLINICIAN"));
        assertThrows(FoundationExceptions.Rejected.class, () -> tb.assignFollowUp(c.as(c.tbOfficer()), rec2, UUID.randomUUID(), c.clinician(), LocalDate.now().minusDays(1), "OVERDUE"));
        assertEquals(1, denials(c.tenant(), "DUE_DATE_IN_PAST"));
        assertThrows(Exception.class, () -> adminSql("update tb_transfer set to_facility='facility:Z' where tenant_id=?", c.tenant()), "append-only");
    }

    @Test void replayConflictTenantIsolationAndRoleDenial() { // MS-16-T03
        Ctx a = ctx(true), b = ctx(true);
        UUID ep = episode(a, "link:r1", "CONFIRMED", CODE), rec = UUID.randomUUID(), m = UUID.randomUUID(), tr = UUID.randomUUID(), fu = UUID.randomUUID();
        var v = tb.enrol(a.as(a.tbOfficer()), rec, ep, "enrolment:r1", "facility:A");
        assertEquals(v, tb.enrol(a.as(a.tbOfficer()), rec, ep, "enrolment:r1", "facility:A"));
        assertThrows(FoundationExceptions.Conflict.class, () -> tb.enrol(a.as(a.tbOfficer()), rec, ep, "enrolment:r1", "facility:B"));
        assertThrows(FoundationExceptions.Conflict.class, () -> tb.enrol(a.as(a.tbOfficer()), UUID.randomUUID(), ep, "enrolment:r2", "facility:A"), "one link per episode");
        Instant when = Instant.now().minus(Duration.ofHours(3));
        tb.addMilestone(a.as(a.tbOfficer()), rec, m, "TREATMENT_START", "evidence:rx", "STARTED", when);
        assertEquals(1, tb.addMilestone(a.as(a.tbOfficer()), rec, m, "TREATMENT_START", "evidence:rx", "STARTED", when).milestones().size());
        assertThrows(FoundationExceptions.Conflict.class, () -> tb.addMilestone(a.as(a.tbOfficer()), rec, m, "TREATMENT_START", "evidence:rx2", "STARTED", when));
        tb.verifyMilestone(a.as(a.clinician()), rec, m, "VERIFIED", "SOURCE_CHECKED");
        tb.verifyMilestone(a.as(a.clinician()), rec, m, "VERIFIED", "SOURCE_CHECKED");
        assertThrows(FoundationExceptions.Conflict.class, () -> tb.verifyMilestone(a.as(a.clinician2()), rec, m, "REJECTED", "MISMATCH"));
        tb.requestTransfer(a.as(a.tbOfficer()), rec, tr, "transfer:r1", "facility:B");
        assertEquals(1, tb.requestTransfer(a.as(a.tbOfficer()), rec, tr, "transfer:r1", "facility:B").transfers().size());
        assertThrows(FoundationExceptions.Conflict.class, () -> tb.requestTransfer(a.as(a.tbOfficer()), rec, tr, "transfer:r1", "facility:C"));
        tb.acknowledgeTransfer(a.as(a.officer2()), rec, tr, "ACCEPTED", "RECEIVED");
        tb.acknowledgeTransfer(a.as(a.officer2()), rec, tr, "ACCEPTED", "RECEIVED");
        assertThrows(FoundationExceptions.Conflict.class, () -> tb.acknowledgeTransfer(a.as(a.officer2()), rec, tr, "DECLINED", "RECEIVED"));
        assertEquals(1, adminCount("select count(*) from tb_transfer_acknowledgement where tenant_id=?", a.tenant()));
        tb.assignFollowUp(a.as(a.tbOfficer()), rec, fu, a.clinician(), LocalDate.now().plusDays(2), "OVERDUE");
        tb.assignFollowUp(a.as(a.tbOfficer()), rec, fu, a.clinician(), LocalDate.now().plusDays(2), "OVERDUE");
        assertThrows(FoundationExceptions.Conflict.class, () -> tb.assignFollowUp(a.as(a.tbOfficer()), rec, fu, a.clinician2(), LocalDate.now().plusDays(2), "OVERDUE"));
        // Tenant isolation.
        assertTrue(tb.list(b.as(b.tbOfficer())).isEmpty());
        assertEquals(0L, tb.report(b.as(b.tbOfficer())).indicators().getFirst().value());
        assertThrows(FoundationExceptions.Missing.class, () -> tb.detail(b.as(b.tbOfficer()), rec));
        assertThrows(FoundationExceptions.Missing.class, () -> tb.requestTransfer(b.as(b.tbOfficer()), rec, UUID.randomUUID(), "transfer:spoof", "facility:Z"));
        assertThrows(Exception.class, () -> tb.enrol(b.as(b.tbOfficer()), UUID.randomUUID(), ep, "enrolment:spoof", "facility:A"));
        assertEquals(0, adminCount("select count(*) from tb_enrolment where tenant_id=?", b.tenant()));
        // Role and purpose denial is audited.
        String wrongPurpose = subject("wp"); grant(a.tenant(), wrongPurpose, "tb_programme_officer", "disease_surveillance");
        assertThrows(FoundationExceptions.Denied.class, () -> tb.list(a.as(wrongPurpose)));
        assertThrows(FoundationExceptions.Denied.class, () -> tb.detail(a.as(a.officer()), rec));
        assertThrows(FoundationExceptions.Denied.class, () -> tb.verifyMilestone(a.as(a.tbOfficer()), rec, m, "VERIFIED", "SOURCE_CHECKED"));
        assertThrows(FoundationExceptions.Denied.class, () -> tb.acknowledgeTransfer(a.as(a.clinician()), rec, tr, "ACCEPTED", "RECEIVED"));
        assertThrows(FoundationExceptions.Denied.class, () -> tb.list(a.as(subject("none"))));
        assertTrue(denials(a.tenant(), "NO_ACTIVE_GRANT") >= 3);
    }

    @Test void smallCellsAreSuppressedButZeroIsShown() {
        assertEquals(new TuberculosisService.Cell("X", 0L, false), TuberculosisService.cell("X", 0));
        assertEquals(new TuberculosisService.Cell("X", null, true), TuberculosisService.cell("X", 4));
        assertEquals(new TuberculosisService.Cell("X", 5L, false), TuberculosisService.cell("X", 5));
    }

    @Test void facilityScopedStaffFollowTheHoldingFacilityThroughTransfers() { // MS-16 gap closure: facility scope
        Ctx c = ctx(true);
        String a = "facility:" + UUID.randomUUID(), b = "facility:" + UUID.randomUUID();
        String offA = subject("tboA"), offB = subject("tboB");
        grant(c.tenant(), offA, "tb_programme_officer", "tb_programme", a); grant(c.tenant(), offB, "tb_programme_officer", "tb_programme", b);
        UUID rec = UUID.randomUUID();
        tb.enrol(c.as(offA), rec, episode(c, "link:fa", "CONFIRMED", CODE), "enrolment:fa", a);
        UUID other = UUID.randomUUID();
        assertThrows(FoundationExceptions.Rejected.class, () -> tb.enrol(c.as(offA), other, episode(c, "link:fb", "CONFIRMED", CODE), "enrolment:fb", b));
        assertEquals(1, denials(c.tenant(), "FACILITY_OUT_OF_SCOPE"));
        assertEquals(1, tb.list(c.as(offA)).size()); assertTrue(tb.list(c.as(offB)).isEmpty());
        assertThrows(FoundationExceptions.Missing.class, () -> tb.detail(c.as(offB), rec));
        assertTrue(adminCount("select count(*) from audit_event where tenant_id=? and decision='DENY' and reason_code='FACILITY_OUT_OF_SCOPE' and action=?", c.tenant(), "TB_RECORD_ACCESS") >= 1, "a cross-facility read is refused and audited: TB_RECORD_ACCESS");
        // A transfer makes the record visible to the receiving side so it can acknowledge; only the receiving side may acknowledge.
        UUID tr = UUID.randomUUID();
        tb.requestTransfer(c.as(offA), rec, tr, "transfer:fa", b);
        assertEquals(rec, tb.detail(c.as(offB), rec).recordId());
        String offA2 = subject("tboA2"); grant(c.tenant(), offA2, "tb_programme_officer", "tb_programme", a);
        assertThrows(FoundationExceptions.Rejected.class, () -> tb.acknowledgeTransfer(c.as(offA2), rec, tr, "ACCEPTED", "RECEIVED"), "the sending side cannot acknowledge");
        assertEquals(3, denials(c.tenant(), "FACILITY_OUT_OF_SCOPE"), "refused commands and, since the facility-scope sweep, refused reads by id");
        assertEquals(b, tb.acknowledgeTransfer(c.as(offB), rec, tr, "ACCEPTED", "RECEIVED").holdingFacility());
        assertThrows(FoundationExceptions.Missing.class, () -> tb.detail(c.as(offA), rec), "after acceptance the sending facility no longer sees it");
        assertEquals(1, tb.list(c.as(offB)).size());
        assertEquals(0L, tb.report(c.as(offA)).indicators().getFirst().value());
    }

    /** 210 newer unconfirmed episodes for the code, and optionally a newer enrolment on each with no facility (privileged bulk fixture). */
    private void bulk(UUID t, String table, UUID packId, String extraCols, String extraVals) {
        adminSql("insert into disease_episode(tenant_id,episode_id,patient_link,code_system,code_version,condition_code,opened_by,opened_at)"
            + " select ?, gen_random_uuid(), ?||g, ?, ?, ?, 'fixture', clock_timestamp()+interval '1 minute' from generate_series(1,210) g", t, table == null ? "link:open-" : "link:bulk-", SYSTEM, VERSION, CODE);
        if (table != null) adminSql("insert into " + table + "(tenant_id,record_id,episode_id,pack_id,enrolment_ref,created_by,created_at" + extraCols + ")"
            + " select e.tenant_id, gen_random_uuid(), e.episode_id, ?, 'enrolment:bulk-'||e.patient_link, 'fixture', clock_timestamp()+interval '1 minute'" + extraVals
            + " from disease_episode e where e.tenant_id=? and e.patient_link like 'link:bulk-%'", packId, t);
    }

    @Test void facilityRecordsAndEligibleEpisodesAreFoundBeyondTheFirstPage() { // addendum: no filter after LIMIT
        Ctx c = ctx(true);
        String a = "facility:" + UUID.randomUUID(); String offA = subject("tboA"); grant(c.tenant(), offA, "tb_programme_officer", "tb_programme", a);
        UUID confirmedLeft = episode(c, "link:old-confirmed", "CONFIRMED", CODE);
        UUID atA = UUID.randomUUID();
        var v = tb.enrol(c.as(c.tbOfficer()), atA, episode(c, "link:old-a", "CONFIRMED", CODE), "enrolment:old-a", a);
        bulk(c.tenant(), "tb_enrolment", v.packId(), ",facility_ref", ",'facility:" + UUID.randomUUID() + "'"); bulk(c.tenant(), null, null, "", "");
        assertEquals(List.of(atA), tb.list(c.as(offA)).stream().map(TuberculosisService.RecordView::recordId).toList());
        assertEquals(11, tb.list(c.as(c.tbOfficer()), 1).size());
        assertTrue(tb.eligible(c.as(c.tbOfficer())).stream().anyMatch(e -> e.episodeId().equals(confirmedLeft)));
    }
}

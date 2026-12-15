package com.opeshealth.medisentria.programmes;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.programmes.MaternalService.EpisodeCommand;
import com.opeshealth.medisentria.programmes.MaternalService.PersonCommand;
import com.opeshealth.medisentria.reporting.PackService;
import com.opeshealth.medisentria.reporting.PackService.DraftCommand;
import com.opeshealth.medisentria.reporting.PackService.FixtureDef;
import com.opeshealth.medisentria.surveillance.SurveillanceService;
import com.opeshealth.medisentria.surveillance.SurveillanceService.PolicyCommand;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * MS-19-T01..T03 as component proofs against PostgreSQL. The programme pack is built through the real MS-35 flow (as in the HIV test); the workflow, form
 * and code set release it references are privileged fixtures standing in for their owning modules. Synthetic data only; scenarios stay PARTIAL.
 */
class MaternalServiceIntegrationTest extends FoundationTestBase {
    @Autowired SurveillanceService svc;
    @Autowired PackService packs;
    @Autowired MaternalService mn;
    static final String SYSTEM = "ICD-10-WHO", VERSION = "2019", CODE = "Z34";
    static final String[] FAMILY = { "Abena", "Bekolo", "Chinje", "Dikongue", "Essomba", "Fotso", "Ngono", "Mbarga", "Tchoumi", "Wandji" };
    static final String[] GIVEN = { "Alice", "Brigitte", "Clarisse", "Delphine", "Estelle", "Florence", "Grace", "Hortense", "Irene", "Josiane" };

    private record Ctx(UUID tenant, String midwife, String midwife2, String officer, String privacy) {
        Principal as(String who) { return principal(tenant, who); }
    }

    private Ctx ctx(boolean withPack) {
        UUID t = UUID.randomUUID();
        String mw = subject("mw"), mw2 = subject("mw2"), mo = subject("mo"), pv = subject("priv");
        grant(t, mw, "midwife", "maternal_health"); grant(t, mw2, "midwife", "maternal_health"); grant(t, mo, "maternal_officer", "maternal_health"); grant(t, pv, "privacy_officer", "maternal_health");
        if (withPack) {
            String pro = subject("pol"), apr = subject("apr"), stew = subject("stew"), sign = subject("sign"), gov = subject("gov");
            grant(t, pro, "government_reviewer", "disease_surveillance"); grant(t, apr, "government_reviewer", "disease_surveillance");
            grant(t, stew, "programme_steward", "programme_definitions"); grant(t, sign, "clinical_reviewer", "programme_definitions"); grant(t, gov, "government_reviewer", "programme_definitions");
            UUID pol = UUID.randomUUID();
            svc.proposePolicy(principal(t, pro), new PolicyCommand(pol, SYSTEM, VERSION, CODE, 24, "basis", 30));
            svc.decidePolicy(principal(t, apr), pol, "APPROVE", "approval:syn");
            UUID other = UUID.randomUUID();
            svc.proposePolicy(principal(t, pro), new PolicyCommand(other, SYSTEM, VERSION, "A00", 24, "basis", 30));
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
            packs.draft(principal(t, stew), new DraftCommand(pack, "maternal", "v1", "SYNTHETIC", pol, wf, fm, rel, "report-policy:maternal-coverage",
                List.of(new FixtureDef("f1", "Pregnancy supervision in time", SYSTEM, VERSION, CODE, 12, true, true), new FixtureDef("f2", "Other condition", SYSTEM, VERSION, "A00", null, false, null))));
            packs.runFixtures(principal(t, stew), pack, UUID.randomUUID());
            packs.clinicalSignOff(principal(t, sign), pack, "approval:clinical:maternal");
            packs.authorityApproval(principal(t, gov), pack, "approval:authority:maternal");
            packs.activate(principal(t, stew), pack, "approval:activate:maternal", LocalDate.now());
        }
        return new Ctx(t, mw, mw2, mo, pv);
    }

    private UUID person(Ctx c, int i, LocalDate birth, String gender) {
        return mn.registerPerson(c.as(c.midwife()), new PersonCommand(UUID.randomUUID(), FAMILY[i % 10], GIVEN[(i * 3) % 10], birth, gender, null), null).personId();
    }
    private UUID mother(Ctx c, int i) { return person(c, i, LocalDate.of(1985 + i, 1 + i % 12, 1 + i), "female"); }
    @Test void episodeListPagesByKeysetWithoutLossOrRepeat() { // paging: more rows than a page, tenant isolation
        Ctx c = ctx(true), other = ctx(true);
        java.util.Set<UUID> mine = new java.util.HashSet<>();
        for (int i = 0; i < 7; i++) mine.add(approvedEpisode(c, mother(c, i), "EP-PAGE-" + i));
        approvedEpisode(other, mother(other, 1), "EP-FOREIGN");
        java.util.Set<UUID> seen = new java.util.HashSet<>(); String cursor = null; int pages = 0;
        do {
            var pg = mn.listPage(c.as(c.midwife()), cursor, 3); pages++;
            for (var e : pg.items()) assertTrue(seen.add(e.episodeId()), "repeated");
            cursor = pg.nextCursor();
        } while (cursor != null && pages < 10);
        assertEquals(3, pages); assertEquals(mine, seen, "none lost, none from another tenant");
        assertEquals(7, mn.list(c.as(c.midwife())).size());
        assertThrows(IllegalArgumentException.class, () -> mn.listPage(c.as(c.midwife()), "bad cursor!", 3));
    }

    private UUID approvedEpisode(Ctx c, UUID mother, String ref) {
        UUID ep = UUID.randomUUID();
        mn.openEpisode(c.as(c.midwife()), new EpisodeCommand(ep, mother, ref, null, null));
        mn.decideEpisode(c.as(c.officer()), ep, "APPROVED", "IDENTITY_CHECKED");
        return ep;
    }

    @Test void linkEpisodeAndNewbornTrackVerifiedServicesAndCompileIndicators() { // MS-19-T01
        Ctx c = ctx(true);
        Instant when = Instant.now().minus(Duration.ofDays(1));
        UUID firstEp = null, firstNewborn = null, firstLink = null;
        for (int i = 0; i < 6; i++) {
            UUID m = mother(c, i);
            UUID ep = UUID.randomUUID();
            var v = mn.openEpisode(c.as(c.midwife()), new EpisodeCommand(ep, m, "episode:syn-" + i, i == 0 ? LocalDate.now().plusDays(30) : null, i == 0 ? "ULTRASOUND" : null));
            assertEquals("PROPOSED", v.state()); assertEquals("v1", v.definitionVersion()); assertTrue(v.exceptions().contains("AWAITING_APPROVAL"));
            v = mn.decideEpisode(c.as(c.officer()), ep, "APPROVED", "IDENTITY_CHECKED");
            assertEquals("APPROVED", v.state());
            for (int k = 0; k < 4; k++) {
                UUID e = UUID.randomUUID();
                mn.recordEvent(c.as(c.midwife()), ep, e, "ANC_VISIT", "visit:anc-" + i + "-" + k, null, "ATTENDED", when);
                if (i < 5) mn.verifyEvent(c.as(c.officer()), ep, e, "VERIFIED", "SOURCE_CHECKED");
            }
            UUID d = UUID.randomUUID();
            mn.recordEvent(c.as(c.midwife()), ep, d, "DELIVERY", "visit:del-" + i, null, "LIVE_BIRTH", when);
            mn.verifyEvent(c.as(c.officer()), ep, d, "VERIFIED", "SOURCE_CHECKED");
            if (firstEp == null) firstEp = ep;
        }
        // Newborn: registered separately, linked with evidence, counted only once a different person verifies the link.
        firstNewborn = person(c, 7, LocalDate.now().minusDays(1), "female");
        firstLink = UUID.randomUUID();
        var linked = mn.proposeNewbornLink(c.as(c.midwife()), firstEp, firstLink, firstNewborn, "evidence:birth-register-1");
        assertNull(linked.newbornLinks().getFirst().review()); assertTrue(linked.exceptions().contains("NEWBORN_LINK_AWAITING_REVIEW"));
        mn.reviewNewbornLink(c.as(c.officer()), firstEp, firstLink, "VERIFIED", "BIRTH_RECORD_CHECKED");
        UUID pn = UUID.randomUUID();
        mn.recordEvent(c.as(c.midwife2()), firstEp, pn, "POSTNATAL_NEWBORN", "visit:pnc-1", firstNewborn, "SEEN", Instant.now());
        mn.verifyEvent(c.as(c.officer()), firstEp, pn, "VERIFIED", "SOURCE_CHECKED");
        var ref = mn.refer(c.as(c.midwife()), firstEp, UUID.randomUUID(), "DANGER_SIGN", "facility:district-hospital");
        assertEquals(1, ref.referrals().size()); assertTrue(ref.exceptions().contains("REFERRED"));
        var d = mn.detail(c.as(c.midwife2()), firstEp);
        assertEquals(LocalDate.now().plusDays(30), d.expectedDelivery()); assertEquals("ULTRASOUND", d.expectedDeliveryBasis());
        assertEquals("VERIFIED", d.newbornLinks().getFirst().review());
        var r = mn.report(c.as(c.privacy()));
        assertEquals("v1", r.definitionVersion());
        assertEquals(6L, r.indicators().get(0).value());
        assertEquals(5L, r.indicators().get(1).value(), "unverified ANC visits are not counted");
        assertEquals(5L, r.indicators().get(2).value());
        assertEquals(6L, r.indicators().get(3).value()); assertEquals(6L, r.indicators().get(4).value());
        assertEquals(0L, r.indicators().get(5).value(), "zero stillbirths is a true zero");
        assertNull(r.indicators().get(7).value()); assertTrue(r.indicators().get(7).suppressed(), "one newborn seen is a small cell");
        assertEquals(4, r.unverifiedEvents()); assertEquals(5, r.expectedDeliveryUnknown(), "unknown dates are counted, never invented");
        assertEquals(1, r.referrals()); assertNotNull(r.sourceWatermark());
    }

    @Test void noAssumedIdentityOrDatesAndSeparationOfDuties() { // MS-19-T02
        Ctx c = ctx(true);
        UUID m = mother(c, 0);
        // A near-duplicate person is not silently created or merged.
        try {
            assertEquals(m, mn.registerPerson(c.as(c.midwife()), new PersonCommand(UUID.randomUUID(), FAMILY[0], GIVEN[0], LocalDate.of(1985, 1, 2), "female", null), null).personId());
        } catch (FoundationExceptions.Rejected expected) { assertEquals(1, denials(c.tenant(), "POSSIBLE_DUPLICATE_PERSON")); }
        assertEquals(1, adminCount("select count(*) from mn_person where tenant_id=?", c.tenant()));
        // No expected delivery date without its basis, and none is derived.
        assertThrows(IllegalArgumentException.class, () -> mn.openEpisode(c.as(c.midwife()), new EpisodeCommand(UUID.randomUUID(), m, "episode:x", LocalDate.now().plusDays(90), null)));
        UUID ep = UUID.randomUUID();
        var v = mn.openEpisode(c.as(c.midwife()), new EpisodeCommand(ep, m, "episode:t2", null, null));
        assertNull(v.expectedDelivery()); assertTrue(v.exceptions().contains("EXPECTED_DELIVERY_UNKNOWN"));
        // Nothing is tracked before an approval, and the proposer never approves.
        assertThrows(FoundationExceptions.Rejected.class, () -> mn.recordEvent(c.as(c.midwife()), ep, UUID.randomUUID(), "ANC_VISIT", "visit:x", null, "ATTENDED", Instant.now()));
        assertEquals(1, denials(c.tenant(), "EPISODE_NOT_APPROVED"));
        String both = subject("both"); grant(c.tenant(), both, "midwife", "maternal_health"); grant(c.tenant(), both, "maternal_officer", "maternal_health");
        UUID m2 = mother(c, 3), ep2 = UUID.randomUUID();
        mn.openEpisode(c.as(both), new EpisodeCommand(ep2, m2, "episode:both", null, null));
        assertThrows(FoundationExceptions.Rejected.class, () -> mn.decideEpisode(c.as(both), ep2, "APPROVED", "IDENTITY_CHECKED"));
        assertEquals(1, denials(c.tenant(), "SELF_APPROVAL"));
        assertThrows(FoundationExceptions.Rejected.class, () -> mn.openEpisode(c.as(c.midwife()), new EpisodeCommand(UUID.randomUUID(), m2, "episode:dup", null, null)));
        assertEquals(1, denials(c.tenant(), "OPEN_EPISODE_EXISTS"));
        mn.decideEpisode(c.as(c.officer()), ep, "APPROVED", "IDENTITY_CHECKED");
        // Mother-child identity is never assumed: newborn care needs a verified link; the mother is not her own newborn; self-verification is refused.
        UUID baby = person(c, 8, LocalDate.now().minusDays(2), "male");
        assertThrows(FoundationExceptions.Rejected.class, () -> mn.recordEvent(c.as(c.midwife()), ep, UUID.randomUUID(), "POSTNATAL_NEWBORN", "visit:pnc", baby, "SEEN", Instant.now()));
        assertEquals(1, denials(c.tenant(), "NEWBORN_LINK_NOT_VERIFIED"));
        assertThrows(FoundationExceptions.Rejected.class, () -> mn.proposeNewbornLink(c.as(c.midwife()), ep, UUID.randomUUID(), m, "evidence:birth-x"));
        assertEquals(1, denials(c.tenant(), "SAME_PERSON"));
        UUID ep3 = approvedEpisode(c, mother(c, 5), "episode:t2b");
        UUID bl = UUID.randomUUID();
        mn.proposeNewbornLink(c.as(both), ep, bl, baby, "evidence:birth-1");
        assertThrows(FoundationExceptions.Rejected.class, () -> mn.reviewNewbornLink(c.as(both), ep, bl, "VERIFIED", "BIRTH_RECORD_CHECKED"));
        assertThrows(FoundationExceptions.Rejected.class, () -> mn.proposeNewbornLink(c.as(c.midwife()), ep3, UUID.randomUUID(), baby, "evidence:birth-2"));
        assertEquals(1, denials(c.tenant(), "NEWBORN_ALREADY_LINKED"));
        UUID e = UUID.randomUUID();
        mn.recordEvent(c.as(both), ep, e, "ANC_VISIT", "visit:b1", null, "ATTENDED", Instant.now().minus(Duration.ofHours(2)));
        assertThrows(FoundationExceptions.Rejected.class, () -> mn.verifyEvent(c.as(both), ep, e, "VERIFIED", "SOURCE_CHECKED"));
        assertEquals(2, denials(c.tenant(), "SELF_VERIFY"));
        assertThrows(IllegalArgumentException.class, () -> mn.recordEvent(c.as(c.midwife()), ep, UUID.randomUUID(), "DELIVERY", "visit:x", null, "HEALTHY", Instant.now()), "no free-text outcome");
        assertThrows(FoundationExceptions.Rejected.class, () -> mn.recordEvent(c.as(c.midwife()), ep, UUID.randomUUID(), "ANC_VISIT", "visit:f", null, "ATTENDED", Instant.now().plus(Duration.ofDays(2))));
        assertEquals(1, denials(c.tenant(), "FUTURE_DATE"));
        // No programme definition in force: nothing opens.
        Ctx nopack = ctx(false);
        UUID m0 = mother(nopack, 1);
        assertThrows(FoundationExceptions.Rejected.class, () -> mn.openEpisode(nopack.as(nopack.midwife()), new EpisodeCommand(UUID.randomUUID(), m0, "episode:n1", null, null)));
        assertEquals(1, denials(nopack.tenant(), "NO_ACTIVE_PACK"));
        assertNull(mn.report(nopack.as(nopack.officer())).definitionVersion(), "a missing definition is not reported as a version");
        // Protection of sensitive information: other purposes see nothing; the privacy officer sees aggregates only; evidence is append-only.
        String mal = subject("mal"); grant(c.tenant(), mal, "malaria_officer", "malaria_programme");
        String wrongPurpose = subject("wp"); grant(c.tenant(), wrongPurpose, "midwife", "disease_surveillance");
        assertThrows(FoundationExceptions.Denied.class, () -> mn.list(c.as(mal)));
        assertThrows(FoundationExceptions.Denied.class, () -> mn.list(c.as(wrongPurpose)));
        assertThrows(FoundationExceptions.Denied.class, () -> mn.detail(c.as(c.privacy()), ep), "the privacy officer reviews aggregates, not records");
        assertThrows(FoundationExceptions.Denied.class, () -> mn.report(c.as(c.midwife())));
        assertThrows(Exception.class, () -> adminSql("update mn_service_event set outcome='X' where tenant_id=?", c.tenant()), "append-only");
    }

    @Test void replayConflictTenantIsolationAndRoleDenial() { // MS-19-T03
        Ctx a = ctx(true), b = ctx(true);
        UUID req = UUID.randomUUID();
        var cmd = new PersonCommand(req, FAMILY[2], GIVEN[2], LocalDate.of(1990, 5, 5), "female", "+237 600000001");
        var reg = mn.registerPerson(a.as(a.midwife()), cmd, null);
        assertEquals(reg, mn.registerPerson(a.as(a.midwife()), cmd, null));
        assertThrows(FoundationExceptions.Conflict.class, () -> mn.registerPerson(a.as(a.midwife()), new PersonCommand(req, FAMILY[3], GIVEN[2], LocalDate.of(1990, 5, 5), "female", null), null));
        UUID ep = UUID.randomUUID();
        var open = new EpisodeCommand(ep, reg.personId(), "episode:r1", LocalDate.now().plusDays(60), "LMP_REPORTED");
        var v = mn.openEpisode(a.as(a.midwife()), open);
        assertEquals(v, mn.openEpisode(a.as(a.midwife()), open));
        assertThrows(FoundationExceptions.Conflict.class, () -> mn.openEpisode(a.as(a.midwife()), new EpisodeCommand(ep, reg.personId(), "episode:r1", null, null)));
        mn.decideEpisode(a.as(a.officer()), ep, "APPROVED", "IDENTITY_CHECKED");
        assertEquals("APPROVED", mn.decideEpisode(a.as(a.officer()), ep, "APPROVED", "IDENTITY_CHECKED").state(), "replay of the same decision");
        assertThrows(FoundationExceptions.Rejected.class, () -> mn.decideEpisode(a.as(a.officer()), ep, "REJECTED", "CHANGED_MIND"));
        Instant when = Instant.now().minus(Duration.ofHours(3));
        UUID e = UUID.randomUUID();
        mn.recordEvent(a.as(a.midwife()), ep, e, "ANC_VISIT", "visit:r1", null, "ATTENDED", when);
        assertEquals(1, mn.recordEvent(a.as(a.midwife()), ep, e, "ANC_VISIT", "visit:r1", null, "ATTENDED", when).events().size());
        // Regression: PostgreSQL rounds nanoseconds to microseconds, so a time ending in 999,999,999 ns used to be stored in the next millisecond
        // and the identical replay was refused as REQUEST_ID_REUSED (intermittent smoke failure).
        Instant edge = Instant.now().minus(Duration.ofHours(2)).truncatedTo(java.time.temporal.ChronoUnit.SECONDS).plusNanos(999_999_999);
        UUID e2 = UUID.randomUUID();
        mn.recordEvent(a.as(a.midwife()), ep, e2, "ANC_VISIT", "visit:r-edge", null, "ATTENDED", edge);
        assertEquals(2, mn.recordEvent(a.as(a.midwife()), ep, e2, "ANC_VISIT", "visit:r-edge", null, "ATTENDED", edge).events().size());
        assertThrows(FoundationExceptions.Conflict.class, () -> mn.recordEvent(a.as(a.midwife()), ep, e, "ANC_VISIT", "visit:r2", null, "ATTENDED", when));
        mn.verifyEvent(a.as(a.officer()), ep, e, "VERIFIED", "SOURCE_CHECKED");
        mn.verifyEvent(a.as(a.officer()), ep, e, "VERIFIED", "SOURCE_CHECKED");
        String officer2 = subject("mo2"); grant(a.tenant(), officer2, "maternal_officer", "maternal_health");
        assertThrows(FoundationExceptions.Conflict.class, () -> mn.verifyEvent(a.as(officer2), ep, e, "REJECTED", "MISMATCH"));
        // Tenant isolation.
        assertTrue(mn.list(b.as(b.midwife())).isEmpty());
        assertEquals(0L, mn.report(b.as(b.privacy())).indicators().getFirst().value());
        assertThrows(FoundationExceptions.Missing.class, () -> mn.detail(b.as(b.midwife()), ep));
        assertThrows(FoundationExceptions.Missing.class, () -> mn.recordEvent(b.as(b.midwife()), ep, UUID.randomUUID(), "ANC_VISIT", "visit:x", null, "ATTENDED", when));
        assertThrows(FoundationExceptions.Missing.class, () -> mn.openEpisode(b.as(b.midwife()), new EpisodeCommand(UUID.randomUUID(), reg.personId(), "episode:spoof", null, null)));
        assertEquals(0, adminCount("select count(*) from mn_episode where tenant_id=?", b.tenant()));
        // Role denial is audited.
        assertThrows(FoundationExceptions.Denied.class, () -> mn.verifyEvent(a.as(a.midwife()), ep, e, "VERIFIED", "SOURCE_CHECKED"));
        assertThrows(FoundationExceptions.Denied.class, () -> mn.recordEvent(a.as(a.officer()), ep, UUID.randomUUID(), "ANC_VISIT", "visit:o", null, "ATTENDED", when));
        assertThrows(FoundationExceptions.Denied.class, () -> mn.list(a.as(subject("none"))));
        assertTrue(denials(a.tenant(), "NO_ACTIVE_GRANT") >= 3);
    }

    @Test void rejectedNewbornLinkAllowsReplacementAndKeepsEvidence() {
        Ctx c = ctx(true);
        UUID ep = approvedEpisode(c, mother(c, 0), "episode:rl");
        UUID baby = person(c, 8, LocalDate.now().minusDays(1), "male");
        UUID first = UUID.randomUUID();
        mn.proposeNewbornLink(c.as(c.midwife()), ep, first, baby, "evidence:birth-wrong");
        mn.reviewNewbornLink(c.as(c.officer()), ep, first, "REJECTED", "EVIDENCE_MISMATCH");
        UUID second = UUID.randomUUID();
        var v = mn.proposeNewbornLink(c.as(c.midwife()), ep, second, baby, "evidence:birth-right");
        assertEquals(2, v.newbornLinks().size(), "the rejected link is kept as evidence");
        assertEquals(1, adminCount("select count(*) from mn_newborn_link_review where tenant_id=? and decision='REJECTED'", c.tenant()));
        // A second live link for the same newborn is still refused.
        assertThrows(FoundationExceptions.Rejected.class, () -> mn.proposeNewbornLink(c.as(c.midwife()), ep, UUID.randomUUID(), baby, "evidence:birth-again"));
        assertEquals(1, denials(c.tenant(), "NEWBORN_ALREADY_LINKED"));
        mn.reviewNewbornLink(c.as(c.officer()), ep, second, "VERIFIED", "BIRTH_RECORD_CHECKED");
        mn.recordEvent(c.as(c.midwife()), ep, UUID.randomUUID(), "POSTNATAL_NEWBORN", "visit:pnc-rl", baby, "SEEN", Instant.now());
        assertThrows(Exception.class, () -> adminSql("delete from mn_newborn_link_review where tenant_id=?", c.tenant()), "append-only");
    }

    @Test void deathsAreCountedPerDistinctSubjectNotPerEvent() {
        Ctx c = ctx(true);
        Instant when = Instant.now().minus(Duration.ofHours(1));
        for (int i = 0; i < 5; i++) {
            UUID ep = approvedEpisode(c, mother(c, i), "episode:death-" + i);
            UUID baby = person(c, i + 5, LocalDate.now().minusDays(1), "female");
            UUID link = UUID.randomUUID();
            mn.proposeNewbornLink(c.as(c.midwife()), ep, link, baby, "evidence:birth-d" + i);
            mn.reviewNewbornLink(c.as(c.officer()), ep, link, "VERIFIED", "BIRTH_RECORD_CHECKED");
            for (int k = 0; k < 2; k++) { // duplicate reports of the same death
                UUID md = UUID.randomUUID(), nd = UUID.randomUUID();
                mn.recordEvent(c.as(c.midwife()), ep, md, "POSTNATAL_MOTHER", "visit:md-" + i + "-" + k, null, "MATERNAL_DEATH", when);
                mn.verifyEvent(c.as(c.officer()), ep, md, "VERIFIED", "SOURCE_CHECKED");
                mn.recordEvent(c.as(c.midwife()), ep, nd, "POSTNATAL_NEWBORN", "visit:nd-" + i + "-" + k, baby, "NEONATAL_DEATH", when);
                mn.verifyEvent(c.as(c.officer()), ep, nd, "VERIFIED", "SOURCE_CHECKED");
            }
        }
        var r = mn.report(c.as(c.privacy()));
        assertEquals(5L, r.indicators().get(8).value(), "five mothers, not ten events");
        assertEquals(5L, r.indicators().get(9).value(), "five newborns, not ten events");
    }

    @Test void smallCellsAreSuppressedButZeroIsShown() {
        assertEquals(new MaternalService.Cell("X", 0L, false), MaternalService.cell("X", 0));
        assertEquals(new MaternalService.Cell("X", null, true), MaternalService.cell("X", 4));
        assertEquals(new MaternalService.Cell("X", 5L, false), MaternalService.cell("X", 5));
    }

    private UUID activeFacility(UUID t) {
        UUID f = UUID.randomUUID();
        adminSql("insert into facility_submission(tenant_id,facility_ref,revision,official_code,authority_ref,registry_basis,licence_ref,licence_expiry,geography_code,representative_ref,submitted_by) values (?,?,1,?,'authority:syn','NATIONAL_REGISTRY','lic:syn',current_date+365,'CM-SYN','rep:syn','fixture')",
            t, f, "SYN-" + f.toString().substring(0, 8));
        adminSql("insert into facility_event(tenant_id,facility_ref,revision,state,actor) values (?,?,1,'ACTIVATED','fixture')", t, f);
        return f;
    }

    @Test void aFacilityScopedMidwifeWorksOnlyWithTheirFacilityEpisodes() { // MS-19 facility scope
        Ctx c = ctx(true);
        UUID mine = activeFacility(c.tenant()), other = activeFacility(c.tenant());
        String local = subject("mwl");
        grant(c.tenant(), local, "midwife", "maternal_health", "facility:" + mine);
        UUID m1 = mother(c, 1), m2 = mother(c, 2), m3 = mother(c, 3);
        UUID own = UUID.randomUUID();
        assertThrows(FoundationExceptions.Rejected.class, () -> mn.openEpisode(c.as(local), new EpisodeCommand(UUID.randomUUID(), m1, "MN-SC-0", null, null)), "a facility-scoped midwife must name one of their facilities");
        assertThrows(FoundationExceptions.Rejected.class, () -> mn.openEpisode(c.as(local), new EpisodeCommand(UUID.randomUUID(), m1, "MN-SC-X", null, null, other)));
        assertEquals(mine, mn.openEpisode(c.as(local), new EpisodeCommand(own, m1, "MN-SC-1", null, null, mine)).facilityRef());
        UUID theirs = UUID.randomUUID();
        mn.openEpisode(c.as(c.midwife()), new EpisodeCommand(theirs, m2, "MN-SC-2", null, null, other));
        UUID unassigned = approvedEpisode(c, m3, "MN-SC-3");
        var seen = mn.list(c.as(local)).stream().map(MaternalService.EpisodeView::episodeId).toList();
        assertEquals(java.util.List.of(own), seen);
        assertEquals(3, mn.list(c.as(c.midwife())).size(), "a tenant-wide grant is unrestricted");
        assertThrows(FoundationExceptions.Missing.class, () -> mn.detail(c.as(local), theirs));
        assertTrue(adminCount("select count(*) from audit_event where tenant_id=? and decision='DENY' and reason_code='FACILITY_OUT_OF_SCOPE' and action=?", c.tenant(), "MATERNAL_READ") >= 1, "a cross-facility read is refused and audited: MATERNAL_READ");
        assertThrows(FoundationExceptions.Missing.class, () -> mn.detail(c.as(local), unassigned), "an episode without a facility is tenant-only");
        assertThrows(FoundationExceptions.Missing.class, () -> mn.recordEvent(c.as(local), theirs, UUID.randomUUID(), "ANC_VISIT", "visit:x", null, "ATTENDED", Instant.now()));
        assertEquals(own, mn.detail(c.as(local), own).episodeId());
        assertThrows(FoundationExceptions.Conflict.class, () -> mn.openEpisode(c.as(c.midwife()), new EpisodeCommand(own, m1, "MN-SC-1", null, null, other)), "replay with another facility is a conflict");
        adminSql("insert into facility_submission(tenant_id,facility_ref,revision,official_code,authority_ref,registry_basis,licence_ref,licence_expiry,geography_code,representative_ref,submitted_by) values (?,?,2,?,'authority:syn','NATIONAL_REGISTRY','lic:syn',current_date-1,'CM-SYN','rep:syn','fixture')",
            c.tenant(), other, "SYN-" + other.toString().substring(0, 8)); // activated, but its latest licence has expired: not eligible
        assertThrows(FoundationExceptions.Rejected.class, () -> mn.openEpisode(c.as(c.midwife()), new EpisodeCommand(UUID.randomUUID(), mother(c, 4), "MN-SC-4", null, null, other)));
        assertEquals(1, denials(c.tenant(), "FACILITY_NOT_ACTIVE"));
    }
}

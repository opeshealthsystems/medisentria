package com.opeshealth.medisentria.programmes;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.surveillance.EpisodeService;
import com.opeshealth.medisentria.surveillance.EpisodeService.AttachCommand;
import com.opeshealth.medisentria.surveillance.SurveillanceService;
import com.opeshealth.medisentria.surveillance.SurveillanceService.*;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** MS-10-T01..T03 as component proofs against PostgreSQL. Synthetic data only; scenarios stay PARTIAL in traceability. */
class MalariaServiceIntegrationTest extends FoundationTestBase {
    @Autowired SurveillanceService svc;
    @Autowired EpisodeService episodes;
    @Autowired MalariaService malaria;
    @Autowired org.springframework.transaction.PlatformTransactionManager txm;
    /** Raw figures as other modules compose them: inside one transaction, after the authorised dashboard read has set the caller's context. */
    private MalariaService.Report raw(Principal p) {
        return new org.springframework.transaction.support.TransactionTemplate(txm).execute(s -> { malaria.report(p); return malaria.reportFor(p); });
    }
    static final String SYSTEM = "ICD-10-WHO", VERSION = "2019", CODE = "B50";

    private record Ctx(UUID tenant, String proposer, String approver, String officer, String district, String malariaOfficer, String clinician, UUID policy, UUID definition) {
        Principal as(String who) { return principal(tenant, who); }
    }
    private Ctx ctx() {
        UUID t = UUID.randomUUID();
        String pro = subject("pol"), apr = subject("apr"), off = subject("off"), dis = subject("dis"), mal = subject("mal"), cli = subject("cli");
        grant(t, pro, "government_reviewer", "disease_surveillance"); grant(t, apr, "government_reviewer", "disease_surveillance");
        grant(t, pro, "government_reviewer", "malaria_programme"); grant(t, apr, "government_reviewer", "malaria_programme");
        grant(t, off, "surveillance_officer", "disease_surveillance"); grant(t, dis, "district_officer", "disease_surveillance");
        grant(t, mal, "malaria_officer", "malaria_programme"); grant(t, cli, "clinical_reviewer", "malaria_programme");
        UUID pol = UUID.randomUUID();
        svc.proposePolicy(principal(t, pro), new PolicyCommand(pol, SYSTEM, VERSION, CODE, 24, "basis", 30));
        svc.decidePolicy(principal(t, apr), pol, "APPROVE", "approval:syn");
        UUID def = UUID.randomUUID();
        malaria.proposeDefinition(principal(t, pro), def, pol);
        malaria.decideDefinition(principal(t, apr), def, "APPROVE", "approval:syn-malaria");
        return new Ctx(t, pro, apr, off, dis, mal, cli, pol, def);
    }
    /** A confirmed (or other) episode for one person, built through the real surveillance and episode services. */
    private UUID episode(Ctx c, String link, String classification, String code) {
        var s = svc.ingest(c.as(c.officer()), new IngestCommand(UUID.randomUUID(), "evidence:" + UUID.randomUUID(), "v1", link, SYSTEM, VERSION, code, Instant.now().minus(Duration.ofDays(2))));
        var k = svc.classify(c.as(c.district()), s.signalId(), classification);
        return episodes.attach(c.as(c.district()), new AttachCommand(UUID.randomUUID(), k.signalId(), null)).episodeId();
    }

    @Test void onlyConfirmedEpisodesUnderAnApprovedDefinitionLink() { // MS-10-T01
        Ctx c = ctx();
        // A definition must rest on an approved policy, and cannot be approved by the person who proposed it.
        UUID draft = UUID.randomUUID();
        svc.proposePolicy(c.as(c.proposer()), new PolicyCommand(draft, SYSTEM, VERSION, "B51", 24, "basis", 30));
        assertThrows(FoundationExceptions.Rejected.class, () -> malaria.proposeDefinition(c.as(c.proposer()), UUID.randomUUID(), draft));
        assertEquals(1, denials(c.tenant(), "POLICY_NOT_APPROVED"));
        UUID pol2 = UUID.randomUUID(); svc.proposePolicy(c.as(c.proposer()), new PolicyCommand(pol2, SYSTEM, VERSION, "B54", 24, "basis", 30)); svc.decidePolicy(c.as(c.approver()), pol2, "APPROVE", "approval:syn");
        UUID d2 = UUID.randomUUID(); malaria.proposeDefinition(c.as(c.proposer()), d2, pol2);
        assertThrows(FoundationExceptions.Rejected.class, () -> malaria.decideDefinition(c.as(c.proposer()), d2, "APPROVE", "approval:self"));
        assertThrows(FoundationExceptions.Denied.class, () -> malaria.decideDefinition(principal(c.tenant(), c.approver(), false), d2, "APPROVE", "approval:nomfa"), "approval needs fresh multi-factor sign-in");
        assertEquals(1, denials(c.tenant(), "SELF_APPROVAL"));
        // Linking.
        UUID confirmed = episode(c, "link:p1", "CONFIRMED", CODE);
        UUID rec = UUID.randomUUID();
        var v = malaria.link(c.as(c.malariaOfficer()), rec, confirmed, c.definition());
        assertTrue(v.stillConfirmed()); assertEquals("CONFIRMED", v.caseClassification()); assertEquals(VERSION, v.policyVersion());
        assertEquals(v, malaria.link(c.as(c.malariaOfficer()), rec, confirmed, c.definition()), "identical replay changes nothing");
        assertEquals(1, adminCount("select count(*) from malaria_record where tenant_id=?", c.tenant()));
        assertThrows(FoundationExceptions.Conflict.class, () -> malaria.link(c.as(c.malariaOfficer()), UUID.randomUUID(), confirmed, c.definition()), "one record per episode");
        assertThrows(FoundationExceptions.Conflict.class, () -> malaria.link(c.as(c.malariaOfficer()), rec, UUID.randomUUID(), c.definition()), "request id reuse with other content");
        assertTrue(malaria.eligible(c.as(c.malariaOfficer())).stream().noneMatch(e -> e.episodeId().equals(confirmed)), "a linked episode is no longer offered");
        // Unsafe links are refused and audited.
        UUID suspected = episode(c, "link:p2", "SUSPECTED", CODE);
        UUID offered = episode(c, "link:p4", "CONFIRMED", CODE);
        var el = malaria.eligible(c.as(c.malariaOfficer()));
        assertEquals(1, el.size()); assertEquals(offered, el.getFirst().episodeId());
        assertThrows(FoundationExceptions.Rejected.class, () -> malaria.link(c.as(c.malariaOfficer()), UUID.randomUUID(), suspected, c.definition()));
        assertEquals(1, denials(c.tenant(), "EPISODE_NOT_CONFIRMED"));
        UUID other = episode(c, "link:p3", "CONFIRMED", "B54"); // approved but a different exact code than the definition
        assertThrows(FoundationExceptions.Rejected.class, () -> malaria.link(c.as(c.malariaOfficer()), UUID.randomUUID(), other, c.definition()));
        assertEquals(1, denials(c.tenant(), "DEFINITION_MISMATCH"));
        assertThrows(FoundationExceptions.Rejected.class, () -> malaria.link(c.as(c.malariaOfficer()), UUID.randomUUID(), other, d2), "a definition that is still only proposed cannot be used");
        assertEquals(1, denials(c.tenant(), "DEFINITION_NOT_APPROVED"));
    }

    @Test void evidenceIsAppendOnlyWithoutDosesAndRecurrenceNeedsIndependentReview() { // MS-10-T02
        Ctx c = ctx();
        UUID e1 = episode(c, "link:p1", "CONFIRMED", CODE);
        UUID r1 = UUID.randomUUID(); malaria.link(c.as(c.malariaOfficer()), r1, e1, c.definition());
        Instant when = Instant.now().minus(Duration.ofDays(1));
        malaria.addEvidence(c.as(c.malariaOfficer()), r1, UUID.randomUUID(), "TEST", "evidence:rdt-1", "POSITIVE", when);
        malaria.addEvidence(c.as(c.malariaOfficer()), r1, UUID.randomUUID(), "TREATMENT", "evidence:rx-1", "COURSE_RECORDED", when);
        UUID ev = UUID.randomUUID();
        var withOutcome = malaria.addEvidence(c.as(c.malariaOfficer()), r1, ev, "OUTCOME", "evidence:out-1", "RECOVERED", when);
        assertEquals("RECOVERED", withOutcome.latestOutcome()); assertEquals(3, withOutcome.evidence().size());
        assertEquals(withOutcome, malaria.addEvidence(c.as(c.malariaOfficer()), r1, ev, "OUTCOME", "evidence:out-1", "RECOVERED", when), "replay changes nothing");
        assertEquals(3, adminCount("select count(*) from malaria_evidence where tenant_id=?", c.tenant()));
        assertThrows(FoundationExceptions.Conflict.class, () -> malaria.addEvidence(c.as(c.malariaOfficer()), r1, ev, "OUTCOME", "evidence:out-1", "DIED", when));
        assertThrows(IllegalArgumentException.class, () -> malaria.addEvidence(c.as(c.malariaOfficer()), r1, UUID.randomUUID(), "TEST", "evidence:x", "MAYBE", when), "only the defined test results exist");
        assertThrows(IllegalArgumentException.class, () -> malaria.addEvidence(c.as(c.malariaOfficer()), r1, UUID.randomUUID(), "OUTCOME", "evidence:x", "FINE", when));
        assertThrows(FoundationExceptions.Rejected.class, () -> malaria.addEvidence(c.as(c.malariaOfficer()), r1, UUID.randomUUID(), "TEST", "evidence:x", "POSITIVE", Instant.now().plus(Duration.ofDays(3))));
        assertEquals(0, adminCount("select count(*) from information_schema.columns where table_name like 'malaria_%' and column_name ~ '(dose|dosage|mg)'"), "no dose field can exist");
        assertThrows(Exception.class, () -> adminSql("update malaria_evidence set result_code='X' where tenant_id=?", c.tenant()), "evidence cannot be altered");
        // A second record for the same person later in time: only an independent clinical reviewer can call it a recurrence.
        UUID e2 = episode(c, "link:p1", "CONFIRMED", "B50"); // new window episode: same person (the first is still inside the window, so it joins)
        assertEquals(e1, e2, "same person, same condition, inside the window: still one episode, so no second record");
        // A later illness outside the policy window opens its own episode.
        var s = svc.ingest(c.as(c.officer()), new IngestCommand(UUID.randomUUID(), "evidence:late", "v1", "link:p1", SYSTEM, VERSION, CODE, Instant.now().minus(Duration.ofDays(90))));
        var late = svc.classify(c.as(c.district()), s.signalId(), "CONFIRMED");
        UUID eLate = episodes.attach(c.as(c.district()), new AttachCommand(UUID.randomUUID(), late.signalId(), null)).episodeId();
        assertNotEquals(e1, eLate);
        UUID r2 = UUID.randomUUID(); malaria.link(c.as(c.malariaOfficer()), r2, eLate, c.definition());
        assertTrue(malaria.detail(c.as(c.clinician()), r2).possibleRecurrences().contains(r1));
        UUID rid = UUID.randomUUID();
        assertThrows(FoundationExceptions.Denied.class, () -> malaria.reconcile(c.as(c.malariaOfficer()), rid, r2, "RECURRENCE", r1, "SAME_ILLNESS"), "reconciling is a clinical-review action");
        UUID r3 = UUID.randomUUID(); UUID eOther = episode(c, "link:p9", "CONFIRMED", CODE); malaria.link(c.as(c.malariaOfficer()), r3, eOther, c.definition());
        assertThrows(FoundationExceptions.Rejected.class, () -> malaria.reconcile(c.as(c.clinician()), UUID.randomUUID(), r2, "RECURRENCE", r3, "SAME_ILLNESS"), "another person's record is never a recurrence");
        assertEquals(1, denials(c.tenant(), "RECURRENCE_NOT_SAME_PERSON"));
        var done = malaria.reconcile(c.as(c.clinician()), rid, r2, "RECURRENCE", r1, "SAME_ILLNESS");
        assertEquals(1, done.reconciliations().size());
        assertEquals(done, malaria.reconcile(c.as(c.clinician()), rid, r2, "RECURRENCE", r1, "SAME_ILLNESS"));
        // The person who linked a record cannot also review it, even holding the clinical role.
        String both = subject("both"); grant(c.tenant(), both, "clinical_reviewer", "malaria_programme"); grant(c.tenant(), both, "malaria_officer", "malaria_programme");
        UUID r4 = UUID.randomUUID(); UUID eFour = episode(c, "link:p10", "CONFIRMED", CODE); malaria.link(c.as(both), r4, eFour, c.definition());
        assertThrows(FoundationExceptions.Rejected.class, () -> malaria.reconcile(c.as(both), UUID.randomUUID(), r4, "FOLLOW_UP_DONE", null, "FOLLOWED"));
        assertEquals(1, denials(c.tenant(), "SELF_RECONCILE"));
    }

    @Test void reportsComeFromTheEpisodeEngineAndTenantsAreIsolated() { // MS-10-T03
        Ctx a = ctx(), b = ctx();
        UUID e1 = episode(a, "link:p1", "CONFIRMED", CODE), e2 = episode(a, "link:p2", "CONFIRMED", CODE), e3 = episode(a, "link:p3", "CONFIRMED", CODE);
        UUID r1 = UUID.randomUUID(), r2 = UUID.randomUUID(), r3 = UUID.randomUUID();
        malaria.link(a.as(a.malariaOfficer()), r1, e1, a.definition()); malaria.link(a.as(a.malariaOfficer()), r2, e2, a.definition()); malaria.link(a.as(a.malariaOfficer()), r3, e3, a.definition());
        Instant when = Instant.now().minus(Duration.ofHours(5));
        malaria.addEvidence(a.as(a.malariaOfficer()), r1, UUID.randomUUID(), "TEST", "evidence:t1", "POSITIVE", when);
        malaria.addEvidence(a.as(a.malariaOfficer()), r2, UUID.randomUUID(), "TEST", "evidence:t2", "NEGATIVE", when);
        malaria.addEvidence(a.as(a.malariaOfficer()), r1, UUID.randomUUID(), "PREVENTION", "evidence:p1", "NET_ISSUED", when);
        malaria.addEvidence(a.as(a.malariaOfficer()), r1, UUID.randomUUID(), "OUTCOME", "evidence:o1", "DIED", when);
        malaria.addEvidence(a.as(a.malariaOfficer()), r2, UUID.randomUUID(), "OUTCOME", "evidence:o2", "RECOVERED", when);
        var r = raw(a.as(a.clinician()));
        assertEquals(3, r.confirmedCases()); assertEquals(2, r.tested()); assertEquals(1, r.testedPositive()); assertEquals(1, r.deaths()); assertEquals(1, r.withoutOutcome());
        assertEquals(1, r.preventionRecorded()); assertEquals("33.3", r.interventionCoveragePercent());
        // A correction in the shared episode engine changes the malaria count; the programme cannot keep its own number.
        episodes.correct(a.as(a.district()), e3, "PROBABLE", "LAB_REVIEW");
        var after = raw(a.as(a.clinician()));
        assertEquals(2, after.confirmedCases()); assertEquals(1, after.linkedNoLongerConfirmed());
        // Isolation and role limits.
        assertTrue(malaria.list(b.as(b.malariaOfficer())).isEmpty()); assertEquals(0, raw(b.as(b.malariaOfficer())).confirmedCases());
        assertEquals(java.util.List.of(), malaria.report(b.as(b.malariaOfficer())).cells().stream().filter(x -> x.value() == null || x.value() != 0).toList(), "another tenant's dashboard is all true zeros");
        assertThrows(FoundationExceptions.Missing.class, () -> malaria.detail(b.as(b.malariaOfficer()), r1));
        assertThrows(FoundationExceptions.Missing.class, () -> malaria.addEvidence(b.as(b.malariaOfficer()), r1, UUID.randomUUID(), "TEST", "evidence:x", "POSITIVE", when));
        assertThrows(FoundationExceptions.Denied.class, () -> malaria.list(a.as(a.officer())), "a surveillance officer has no malaria grant");
        assertThrows(FoundationExceptions.Denied.class, () -> malaria.addEvidence(a.as(a.clinician()), r1, UUID.randomUUID(), "TEST", "evidence:x", "POSITIVE", when), "a clinical reviewer cannot change evidence");
        assertThrows(FoundationExceptions.Denied.class, () -> malaria.link(a.as(subject("none")), UUID.randomUUID(), e1, a.definition()));
        assertTrue(denials(a.tenant(), "NO_ACTIVE_GRANT") >= 3);
    }

    @Test void definitionRegisterPagesByKeysetWithoutLossOrRepeat() { // paging: more rows than a page, tenant isolation
        Ctx c = ctx(), other = ctx();
        java.util.Set<UUID> mine = new java.util.HashSet<>(); mine.add(c.definition());
        for (int i = 0; i < 6; i++) { UUID d = UUID.randomUUID(), pol = UUID.randomUUID(); mine.add(d);
            adminSql("insert into case_policy(tenant_id,policy_id,code_system,code_version,disease_code,notify_within_hours,legal_basis,proposed_by) values (?,?,?,?,?,24,'basis','fixture')", c.tenant(), pol, SYSTEM, VERSION, "B5" + i);
            adminSql("insert into malaria_definition(tenant_id,definition_id,policy_id,proposed_by,created_at) values (?,?,?,'fixture', now() + (? || ' minutes')::interval)", c.tenant(), d, pol, String.valueOf(i)); }
        java.util.Set<UUID> seen = new java.util.HashSet<>(); String cursor = null; int pages = 0;
        do {
            var pg = malaria.definitionsPage(c.as(c.proposer()), cursor, 3); pages++;
            for (var d : pg.items()) assertTrue(seen.add(d.definitionId()), "repeated");
            cursor = pg.nextCursor();
        } while (cursor != null && pages < 10);
        assertEquals(3, pages); assertEquals(mine, seen, "none lost, none from another tenant");
        assertEquals(7, malaria.definitions(c.as(c.proposer())).size());
        assertEquals(1, malaria.definitions(other.as(other.proposer())).size());
        assertThrows(IllegalArgumentException.class, () -> malaria.definitionsPage(c.as(c.proposer()), "bad cursor!", 3));
    }

    @Test void eligibleAndListReachRowsBeyondTheFirstPage() { // addendum: no filter after LIMIT
        Ctx c = ctx();
        UUID confirmedLeft = episode(c, "link:old-confirmed", "CONFIRMED", CODE);
        adminSql("insert into disease_episode(tenant_id,episode_id,patient_link,code_system,code_version,condition_code,opened_by,opened_at)"
            + " select ?, gen_random_uuid(), 'link:open-'||g, ?, ?, ?, 'fixture', clock_timestamp()+interval '1 minute' from generate_series(1,210) g", c.tenant(), SYSTEM, VERSION, CODE);
        assertTrue(malaria.eligible(c.as(c.malariaOfficer())).stream().anyMatch(e -> e.episodeId().equals(confirmedLeft)), "found behind 210 newer unconfirmed episodes");
        assertTrue(malaria.list(c.as(c.malariaOfficer()), 1).isEmpty());
        assertThrows(IllegalArgumentException.class, () -> malaria.list(c.as(c.malariaOfficer()), -1));
    }

    @Test void legacyOverviewShowsMissingSeparatelyAndAnUnknownOutcomeStaysUnknown() { // MAL-F-P01-T2, MAL-F-P09-T1/T2, MAL-N-P01-T2
        Ctx c = ctx();
        var empty = raw(c.as(c.clinician()));
        assertEquals(0, empty.confirmedCases()); assertNull(empty.interventionCoveragePercent(), "no cases gives no coverage figure, never 0");
        UUID e1 = episode(c, "link:u1", "CONFIRMED", CODE), e2 = episode(c, "link:u2", "CONFIRMED", CODE);
        UUID r1 = UUID.randomUUID(), r2 = UUID.randomUUID();
        malaria.link(c.as(c.malariaOfficer()), r1, e1, c.definition()); malaria.link(c.as(c.malariaOfficer()), r2, e2, c.definition());
        malaria.addEvidence(c.as(c.malariaOfficer()), r1, UUID.randomUUID(), "OUTCOME", "evidence:u1", "UNKNOWN", Instant.now().minus(Duration.ofHours(1)));
        assertEquals("UNKNOWN", malaria.detail(c.as(c.clinician()), r1).latestOutcome(), "an unknown outcome is recorded as unknown, not guessed");
        var r = raw(c.as(c.clinician()));
        assertEquals(0, r.deaths(), "unknown is never counted as a death");
        assertEquals(1, r.withoutOutcome(), "a record with no outcome at all is shown separately");
        assertEquals(0, r.tested(), "missing test evidence is zero tested, with the confirmed count shown beside it");
        assertEquals("0.0", r.interventionCoveragePercent());
    }

    private static NcdService.Cell cell(MalariaService.Dashboard d, String name) { return d.cells().stream().filter(x -> x.indicator().equals(name)).findFirst().orElseThrow(); }
    private UUID confirmedRecord(Ctx c, String link) {
        UUID r = UUID.randomUUID(); malaria.link(c.as(c.malariaOfficer()), r, episode(c, link, "CONFIRMED", CODE), c.definition()); return r;
    }

    @Test void theDashboardAndItsCsvWithholdSmallCountsAndEveryFigureThatWouldRevealThem() { // MS-10 national malaria dashboard disclosure control
        Ctx c = ctx();
        Instant when = Instant.now().minus(Duration.ofHours(5));
        // Primary: three confirmed cases, two tested, one positive, one death are all small counts.
        UUID r1 = confirmedRecord(c, "link:s1"), r2 = confirmedRecord(c, "link:s2"); confirmedRecord(c, "link:s3");
        malaria.addEvidence(c.as(c.malariaOfficer()), r1, UUID.randomUUID(), "TEST", "evidence:s1", "POSITIVE", when);
        malaria.addEvidence(c.as(c.malariaOfficer()), r2, UUID.randomUUID(), "TEST", "evidence:s2", "NEGATIVE", when);
        malaria.addEvidence(c.as(c.malariaOfficer()), r1, UUID.randomUUID(), "OUTCOME", "evidence:s3", "DIED", when);
        var d = malaria.report(c.as(c.clinician()));
        assertEquals(5, d.suppressionThreshold());
        for (String k : java.util.List.of("CONFIRMED_CASES", "TESTED", "TESTED_POSITIVE", "DEATHS", "WITHOUT_OUTCOME")) {
            assertTrue(cell(d, k).suppressed(), k + " is a small count"); assertNull(cell(d, k).value(), k + " carries no number");
        }
        assertEquals(0L, cell(d, "TREATMENT_RECORDED").value(), "zero is a true zero and is shown");
        assertNull(d.interventionCoveragePercent(), "a percentage over a withheld count would reveal it");
        String csv = malaria.exportCsv(c.as(c.clinician()));
        assertTrue(csv.startsWith("section,name,value\r\n"));
        assertTrue(csv.contains("indicator,CONFIRMED_CASES,SUPPRESSED\r\n")); assertTrue(csv.contains("indicator,TESTED_POSITIVE,SUPPRESSED\r\n"));
        assertTrue(csv.contains("indicator,TREATMENT_RECORDED,0\r\n"));
        assertFalse(csv.matches("(?s).*,[1-4]\r\n.*"), "no small count leaves in the export");
        assertEquals(1, adminCount("select count(*) from audit_event where tenant_id=? and action='MALARIA_EXPORT'", c.tenant()), "the export is audited");
        assertThrows(FoundationExceptions.Denied.class, () -> malaria.exportCsv(c.as(c.officer())), "the export needs the malaria report grant");

        // Complementary: seven confirmed and five tested. Five is publishable, but 7 - 5 = 2 untested would be revealed, so tested is withheld too.
        Ctx k = ctx();
        java.util.List<UUID> rs = new java.util.ArrayList<>();
        for (int i = 0; i < 7; i++) rs.add(confirmedRecord(k, "link:k" + i));
        for (int i = 0; i < 5; i++) malaria.addEvidence(k.as(k.malariaOfficer()), rs.get(i), UUID.randomUUID(), "TEST", "evidence:k" + i, "NEGATIVE", when);
        for (int i = 0; i < 7; i++) malaria.addEvidence(k.as(k.malariaOfficer()), rs.get(i), UUID.randomUUID(), "PREVENTION", "evidence:kp" + i, "NET_ISSUED", when);
        var dk = malaria.report(k.as(k.clinician()));
        assertEquals(7L, cell(dk, "CONFIRMED_CASES").value(), "the total is shown: no withheld figure can be recovered from it");
        assertTrue(cell(dk, "TESTED").suppressed(), "complementary suppression: the untested remainder is small");
        assertEquals(7L, cell(dk, "PREVENTION_RECORDED").value()); assertEquals("100.0", dk.interventionCoveragePercent());
        assertTrue(malaria.exportCsv(k.as(k.clinician())).contains("indicator,TESTED,SUPPRESSED\r\n"));

        // Protection of totals: with seven confirmed split into three tested and four untested, both parts are small, so the total is withheld as well.
        for (int i = 5; i < 7; i++) malaria.addEvidence(k.as(k.malariaOfficer()), rs.get(i), UUID.randomUUID(), "TEST", "evidence:kk" + i, "NEGATIVE", when);
        Ctx m = ctx();
        java.util.List<UUID> ms = new java.util.ArrayList<>();
        for (int i = 0; i < 7; i++) ms.add(confirmedRecord(m, "link:m" + i));
        for (int i = 0; i < 3; i++) malaria.addEvidence(m.as(m.malariaOfficer()), ms.get(i), UUID.randomUUID(), "TEST", "evidence:m" + i, "NEGATIVE", when);
        var dm = malaria.report(m.as(m.clinician()));
        assertTrue(cell(dm, "TESTED").suppressed()); assertTrue(cell(dm, "CONFIRMED_CASES").suppressed(), "protection of totals");
        assertNull(dm.interventionCoveragePercent());
        assertTrue(malaria.exportCsv(m.as(m.clinician())).contains("indicator,CONFIRMED_CASES,SUPPRESSED\r\n"));
        // Nothing is withheld once every part and remainder is large enough.
        assertEquals(7L, cell(malaria.report(k.as(k.clinician())), "TESTED").value(), "all seven tested: no small remainder");
    }


    @Test void deathsAndNoOutcomeAreProtectedAsOnePartitionInTheDashboardAndCsv() { // Codex review: joint outcome partition
        Ctx c = ctx();
        Instant when = Instant.now().minus(Duration.ofHours(5));
        java.util.List<UUID> rs = new java.util.ArrayList<>();
        for (int i = 0; i < 20; i++) rs.add(confirmedRecord(c, "link:o" + i));
        for (int i = 0; i < 10; i++) malaria.addEvidence(c.as(c.malariaOfficer()), rs.get(i), UUID.randomUUID(), "OUTCOME", "evidence:od" + i, "DIED", when);
        malaria.addEvidence(c.as(c.malariaOfficer()), rs.get(10), UUID.randomUUID(), "OUTCOME", "evidence:or", "RECOVERED", when); // 9 remain without outcome
        var d = malaria.report(c.as(c.clinician()));
        assertEquals(20L, cell(d, "CONFIRMED_CASES").value()); assertEquals(10L, cell(d, "DEATHS").value());
        assertTrue(cell(d, "WITHOUT_OUTCOME").suppressed(), "20 - 10 - 9 would reveal one other recorded outcome");
        String csv = malaria.exportCsv(c.as(c.clinician()));
        assertTrue(csv.contains("indicator,WITHOUT_OUTCOME,SUPPRESSED\r\n")); assertFalse(csv.contains("indicator,WITHOUT_OUTCOME,9"));
    }

}

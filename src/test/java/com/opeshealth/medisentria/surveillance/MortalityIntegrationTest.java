package com.opeshealth.medisentria.surveillance;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.surveillance.MortalityRules.Line;
import com.opeshealth.medisentria.surveillance.MortalityService.*;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** MS-24-T01..T03 against PostgreSQL. Disease episodes and terminology releases are privileged fixtures standing in for MS-05 and CORE-09. Synthetic data only. */
class MortalityIntegrationTest extends FoundationTestBase {
    static final String ICD10 = "http://hl7.org/fhir/sid/icd-10", LOINC = "http://loinc.org";
    @Autowired MortalityService svc;

    private record Ctx(UUID tenant, String officer, String certifier, String certifier2, String coder, String coder2, String reviewer, String outsider, UUID release) { Principal as(String who) { return principal(tenant, who); } }
    private Ctx ctx() {
        UUID t = UUID.randomUUID();
        Ctx c = new Ctx(t, subject("off"), subject("cer"), subject("cer"), subject("cod"), subject("cod"), subject("rev"), subject("out"), release(t, ICD10, "2019", "WHO_ICD10", true, "A41.9", "J18.9", "E14.9", "B50.9"));
        grant(t, c.officer(), "mortality_officer", "mortality_surveillance"); grant(t, c.certifier(), "death_certifier", "mortality_surveillance"); grant(t, c.certifier2(), "death_certifier", "mortality_surveillance");
        grant(t, c.coder(), "mortality_coder", "mortality_surveillance"); grant(t, c.coder2(), "mortality_coder", "mortality_surveillance"); grant(t, c.reviewer(), "clinical_reviewer", "mortality_surveillance");
        grant(t, c.outsider(), "epi_officer", "immunisation_programme");
        return c;
    }
    private UUID release(UUID t, String system, String version, String edition, boolean publish, String... codes) {
        UUID id = UUID.randomUUID();
        adminSql("insert into terminology_release(tenant_id,release_id,system_uri,version,edition,source_licence,content_sha256,imported_by) values (?,?,?,?,?,'synthetic licence',?,'fixture')", t, id, system, version, edition, "0".repeat(64));
        for (String code : codes) adminSql("insert into terminology_code(tenant_id,release_id,code,language,display) values (?,?,?,'en',?)", t, id, code, "Synthetic " + code);
        if (publish) adminSql("insert into terminology_active(tenant_id,system_uri,release_id,action,approval_ref,content_sha256,actor) values (?,?,?,'PUBLISH','fixture:approval',?,'fixture')", t, system, id, "0".repeat(64));
        return id;
    }
    private UUID episode(UUID t) {
        UUID id = UUID.randomUUID();
        adminSql("insert into disease_episode(tenant_id,episode_id,patient_link,code_system,code_version,condition_code,opened_by) values (?,?,?,?,?,?,'fixture')", t, id, "link:" + id.toString().substring(0, 8), ICD10, "2019", "A41.9");
        return id;
    }
    private static String ref() { return "MR-" + UUID.randomUUID().toString().substring(0, 8); }
    private static final Instant DIED_AT = Instant.now().minus(2, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS);
    private RecordView died(Ctx c) { return svc.receive(c.as(c.officer()), UUID.randomUUID(), ref(), episode(c.tenant()), UUID.randomUUID(), "DIED", DIED_AT, "FACILITY_DEATH_RECORD", "evidence:death-1", 1); }
    private static List<Line> lines() { return List.of(new Line("PART1", 1, "Septic shock", 2, "DAYS"), new Line("PART1", 2, "Pneumonia", 5, "DAYS"), new Line("PART2", 1, "Diabetes", null, null)); }
    private RecordView certified(Ctx c, RecordView r) { return svc.certify(c.as(c.certifier()), r.recordId(), UUID.randomUUID(), null, null, "credential:cert-1", "DISEASE", "NOT_APPLICABLE", "NOT_DONE", lines()); }
    private RecordView coded(Ctx c, RecordView r) { return svc.code(c.as(c.coder()), r.recordId(), UUID.randomUUID(), r.certificates().getLast().certificateId(), c.release(), null, null, "A41.9", List.of("J18.9", "E14.9")); }
    private RecordView fullyCoded(Ctx c) { return coded(c, certified(c, died(c))); }

    @Test void receiveCertifyCodeReviewAndReportWithRestrictedCause() { // MS-24-T01
        Ctx c = ctx();
        UUID ep = episode(c.tenant()), rid = UUID.randomUUID(), oid = UUID.randomUUID();
        var r = svc.receive(c.as(c.officer()), rid, "MR-0001", ep, oid, "DIED", DIED_AT, "FACILITY_DEATH_RECORD", "evidence:death-1", 1);
        assertEquals("AWAITING_CERTIFICATE", r.status()); assertEquals("DIED", r.outcome()); assertEquals("A41.9", r.conditionCode()); assertTrue(r.patientLink().startsWith("link:"), "the link comes from the episode");
        assertEquals(List.of("DEATH_WITHOUT_CERTIFICATE"), r.discrepancies());
        assertEquals(r, svc.receive(c.as(c.officer()), rid, "MR-0001", ep, oid, "DIED", DIED_AT, "FACILITY_DEATH_RECORD", "evidence:death-1", 1), "replay returns the stored record");
        UUID cid = UUID.randomUUID();
        var cert = svc.certify(c.as(c.certifier()), rid, cid, null, null, "credential:cert-1", "DISEASE", "NOT_APPLICABLE", "NOT_DONE", lines());
        assertEquals("AWAITING_CODING", cert.status()); assertEquals(List.of("CERTIFICATE_NOT_CODED"), cert.discrepancies()); assertEquals(3, cert.certificates().getFirst().lines().size());
        assertEquals(c.certifier(), cert.certificates().getFirst().certifier()); assertFalse(cert.causeRestricted()); assertTrue(cert.codings().isEmpty());
        var coded = svc.code(c.as(c.coder()), rid, UUID.randomUUID(), cid, c.release(), null, null, "A41.9", List.of("J18.9", "E14.9"));
        assertEquals("CODED", coded.status()); assertTrue(coded.discrepancies().isEmpty());
        CodingView cv = coded.codings().getFirst();
        assertEquals(ICD10, cv.systemUri()); assertEquals("2019", cv.codeVersion()); assertEquals("WHO_ICD10", cv.edition()); assertEquals(c.release(), cv.releaseId()); assertEquals("A41.9", cv.underlyingCauseCode());
        assertEquals("Synthetic A41.9", cv.causeDisplay()); assertEquals(List.of("E14.9", "J18.9"), cv.contributing()); assertEquals(c.coder(), cv.coder());
        var reviewed = svc.review(c.as(c.reviewer()), rid, UUID.randomUUID(), "NO_DISCREPANCY", "review:mr-1");
        assertEquals("REVIEWED", reviewed.status()); assertEquals("NO_DISCREPANCY", reviewed.latestReview().finding());
        // The officer sees the stage and the outcome but not the cause of death.
        var officerView = svc.detail(c.as(c.officer()), rid);
        assertTrue(officerView.causeRestricted()); assertTrue(officerView.certificates().getFirst().lines().isEmpty()); assertNull(officerView.certificates().getFirst().manner()); assertNull(officerView.codings().getFirst().underlyingCauseCode());
        assertEquals("REVIEWED", officerView.status());
        assertFalse(svc.detail(c.as(c.certifier()), rid).causeRestricted());
        // Per-record access is audited, and the list shows no person link or cause.
        assertTrue(adminCount("select count(*) from audit_event where tenant_id=? and action='MORTALITY_VIEW' and decision='ALLOW' and resource_ref=?", c.tenant(), rid.toString()) >= 2);
        var list = svc.records(c.as(c.officer()), null);
        assertEquals(1, list.size()); assertEquals("REVIEWED", list.getFirst().status()); assertEquals(1, svc.records(c.as(c.officer()), "REVIEWED").size()); assertEquals(0, svc.records(c.as(c.officer()), "AWAITING_CODING").size());
        assertTrue(adminCount("select count(*) from audit_event where tenant_id=? and action='MORTALITY_LIST' and decision='ALLOW'", c.tenant()) >= 1, "listing is audited");
        // Reference data and a small report: one record is below the disclosure threshold, so figures are suppressed, never shown as exact.
        assertEquals("who-mccd-reference-1", svc.definition(c.as(c.reviewer())).version());
        var rep = svc.report(c.as(c.officer()), null, null);
        assertEquals("SUPPRESSED", rep.figures().stream().filter(f -> f.key().equals("MORTALITY_DEATHS")).findFirst().orElseThrow().status());
        assertNull(rep.outcomeCompletenessPercent()); assertEquals(1, rep.byCause().size()); assertTrue(rep.byCause().getFirst().suppressed()); assertNull(rep.byCause().getFirst().deaths());
        assertEquals("FRESH", rep.freshness()); assertEquals(0, rep.openDiscrepancies());
    }

    @Test void reportShowsRealCountsAboveThresholdAndNeverMissingAsZero() { // MS-24-T01 (report)
        Ctx c = ctx();
        var empty = svc.report(c.as(c.officer()), null, null);
        assertEquals("NOT_CONFIGURED", empty.figures().stream().filter(f -> f.key().equals("MORTALITY_EPISODES")).findFirst().orElseThrow().status());
        assertNull(empty.outcomeCompletenessPercent(), "no episodes: completeness is unknown, not zero"); assertNull(empty.sourceWatermark()); assertEquals("NO_DATA", empty.freshness()); assertTrue(empty.byCause().isEmpty());
        for (int i = 0; i < 6; i++) fullyCoded(c);
        var lost = svc.receive(c.as(c.officer()), UUID.randomUUID(), ref(), episode(c.tenant()), UUID.randomUUID(), "LOST_TO_FOLLOW_UP", DIED_AT, "FOLLOW_UP_ATTEMPT_LOG", "evidence:visits-3", 1);
        assertEquals("OUTCOME_RECORDED", lost.status()); assertTrue(lost.discrepancies().isEmpty());
        var rep = svc.report(c.as(c.reviewer()), null, null);
        java.util.function.Function<String, Object[]> fig = k -> rep.figures().stream().filter(f -> f.key().equals(k)).map(f -> new Object[] { f.value(), f.status() }).findFirst().orElseThrow();
        assertArrayEquals(new Object[] { 6L, "OK" }, fig.apply("MORTALITY_DEATHS")); assertArrayEquals(new Object[] { 6L, "OK" }, fig.apply("MORTALITY_DEATHS_CAUSE_CODED")); assertArrayEquals(new Object[] { 0L, "OK" }, fig.apply("MORTALITY_DEATHS_AWAITING_CODING"));
        assertArrayEquals(new Object[] { null, "SUPPRESSED" }, fig.apply("MORTALITY_LOST_TO_FOLLOW_UP"), "one person is a small cell");
        assertArrayEquals(new Object[] { 7L, "OK" }, fig.apply("MORTALITY_OUTCOMES_RECEIVED"));
        assertArrayEquals(new Object[] { 7L, "OK" }, fig.apply("MORTALITY_EPISODES"), "seven episodes were opened by the fixtures (six deaths and one lost)");
        assertEquals(100.0, rep.outcomeCompletenessPercent());
        assertEquals(1, rep.byCause().size()); assertEquals(6L, rep.byCause().getFirst().deaths()); assertEquals("A41", rep.byCause().getFirst().category()); assertEquals("2019", rep.byCause().getFirst().codeVersion());
        var future = svc.report(c.as(c.officer()), Instant.now().plus(1, ChronoUnit.DAYS), null);
        assertArrayEquals(new Object[] { 0L, "OK" }, future.figures().stream().filter(f -> f.key().equals("MORTALITY_DEATHS")).map(f -> new Object[] { f.value(), f.status() }).findFirst().orElseThrow(), "an empty period is a real zero because the source exists");
    }

    @Test void deathIsNotAssumedAndCauseNeedsIndependentQualifiedEvidence() { // MS-24-T02
        Ctx c = ctx();
        UUID ep = episode(c.tenant());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.receive(c.as(c.officer()), UUID.randomUUID(), ref(), ep, UUID.randomUUID(), "DIED", DIED_AT, "FOLLOW_UP_ATTEMPT_LOG", "evidence:visits", 1));
        assertEquals(1, denials(c.tenant(), "DEATH_NOT_ASSUMED_FROM_LOSS_TO_FOLLOW_UP"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.receive(c.as(c.officer()), UUID.randomUUID(), ref(), ep, UUID.randomUUID(), "DIED", DIED_AT, "FACILITY_DISCHARGE_RECORD", "evidence:d", 1));
        assertEquals(1, denials(c.tenant(), "DEATH_EVIDENCE_REQUIRED"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.receive(c.as(c.officer()), UUID.randomUUID(), ref(), ep, UUID.randomUUID(), "LOST_TO_FOLLOW_UP", DIED_AT, "FACILITY_DEATH_RECORD", "evidence:d", 1));
        assertEquals(1, denials(c.tenant(), "LOSS_TO_FOLLOW_UP_NEEDS_ATTEMPT_LOG"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.receive(c.as(c.officer()), UUID.randomUUID(), ref(), ep, UUID.randomUUID(), "DIED", Instant.now().plus(2, ChronoUnit.DAYS), "FACILITY_DEATH_RECORD", "evidence:d", 1));
        assertEquals(1, denials(c.tenant(), "EVENT_IN_FUTURE"));
        assertEquals(0, adminCount("select count(*) from mort_record where tenant_id=?", c.tenant()), "every refusal leaves nothing behind");
        assertThrows(FoundationExceptions.Missing.class, () -> svc.receive(c.as(c.officer()), UUID.randomUUID(), ref(), UUID.randomUUID(), UUID.randomUUID(), "DIED", DIED_AT, "FACILITY_DEATH_RECORD", "evidence:d", 1), "an unknown episode");
        assertThrows(IllegalArgumentException.class, () -> svc.receive(c.as(c.officer()), UUID.randomUUID(), ref(), ep, UUID.randomUUID(), "UNKNOWN", DIED_AT, "FACILITY_DEATH_RECORD", "evidence:d", 1));
        assertThrows(IllegalArgumentException.class, () -> svc.receive(c.as(c.officer()), UUID.randomUUID(), ref(), ep, UUID.randomUUID(), "DIED", DIED_AT, "FACILITY_DEATH_RECORD", "evidence:d", 0));

        // A lost patient stays "lost"; correcting to death needs death evidence, names what it supersedes and carries a higher source version.
        UUID oid = UUID.randomUUID();
        var lost = svc.receive(c.as(c.officer()), UUID.randomUUID(), ref(), ep, oid, "LOST_TO_FOLLOW_UP", DIED_AT, "FOLLOW_UP_ATTEMPT_LOG", "evidence:visits", 1);
        UUID rid = lost.recordId();
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.certify(c.as(c.certifier()), rid, UUID.randomUUID(), null, null, "credential:c", "DISEASE", "NOT_APPLICABLE", "NOT_DONE", lines()), "no certificate for someone not recorded as dead");
        assertEquals(1, denials(c.tenant(), "CERTIFICATE_REQUIRES_DEATH_OUTCOME"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.correctOutcome(c.as(c.officer()), rid, UUID.randomUUID(), oid, "DIED", DIED_AT, "FOLLOW_UP_ATTEMPT_LOG", "evidence:visits", 2, "assumed"));
        assertEquals(2, denials(c.tenant(), "DEATH_NOT_ASSUMED_FROM_LOSS_TO_FOLLOW_UP"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.correctOutcome(c.as(c.officer()), rid, UUID.randomUUID(), oid, "DIED", DIED_AT, "FACILITY_DEATH_RECORD", "evidence:d", 1, "confirmed"), "same source version");
        assertEquals(1, denials(c.tenant(), "STALE_SOURCE_VERSION"));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.correctOutcome(c.as(c.officer()), rid, UUID.randomUUID(), UUID.randomUUID(), "DIED", DIED_AT, "FACILITY_DEATH_RECORD", "evidence:d", 2, "confirmed"), "supersedes something that is not current");
        var fixed = svc.correctOutcome(c.as(c.officer()), rid, UUID.randomUUID(), oid, "DIED", DIED_AT, "MEDICAL_CERTIFICATE", "evidence:cert-9", 2, "death_confirmed");
        assertEquals("DIED", fixed.outcome()); assertEquals(2, fixed.outcomes().size(), "the first outcome is still there"); assertEquals("LOST_TO_FOLLOW_UP", fixed.outcomes().getFirst().outcome()); assertEquals(oid, fixed.outcomes().getLast().supersedes());
        assertEquals(2, adminCount("select count(*) from mort_outcome where tenant_id=? and record_id=?", c.tenant(), rid));
        assertThrows(Exception.class, () -> adminSql("update mort_outcome set outcome='DISCHARGED_ALIVE' where tenant_id=?", c.tenant()), "the evidence tables refuse updates");

        // Certificate structure.
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.certify(c.as(c.certifier()), rid, UUID.randomUUID(), null, null, "credential:c", "DISEASE", "NOT_APPLICABLE", "NOT_DONE", List.of(new Line("PART2", 1, "Diabetes", null, null))));
        assertEquals(1, denials(c.tenant(), "IMMEDIATE_CAUSE_REQUIRED"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.certify(c.as(c.certifier()), rid, UUID.randomUUID(), null, null, "credential:c", "DISEASE", "NOT_APPLICABLE", "NOT_DONE", List.of(new Line("PART1", 2, "Pneumonia", 1, "DAYS"))));
        assertEquals(1, denials(c.tenant(), "PART1_LINES_NOT_CONTIGUOUS"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.certify(c.as(c.certifier()), rid, UUID.randomUUID(), null, null, "credential:c", "DISEASE", "NOT_APPLICABLE", "NOT_DONE", List.of(new Line("PART1", 1, "Septic shock", 2, null))));
        assertEquals(1, denials(c.tenant(), "INTERVAL_INCOMPLETE"));
        assertThrows(IllegalArgumentException.class, () -> svc.certify(c.as(c.certifier()), rid, UUID.randomUUID(), null, null, "credential:c", "NATURAL", "NOT_APPLICABLE", "NOT_DONE", lines()), "only the listed manners of death");
        assertThrows(IllegalArgumentException.class, () -> svc.certify(c.as(c.certifier()), rid, UUID.randomUUID(), UUID.randomUUID(), null, "credential:c", "DISEASE", "NOT_APPLICABLE", "NOT_DONE", lines()), "a correction needs its reason");

        // Coding: needs a certificate, a different person, a published cause-of-death release and a code that is in it.
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.code(c.as(c.coder()), rid, UUID.randomUUID(), UUID.randomUUID(), c.release(), null, null, "A41.9", null));
        assertEquals(1, denials(c.tenant(), "CERTIFICATE_REQUIRED"));
        UUID cid = UUID.randomUUID();
        svc.certify(c.as(c.certifier()), rid, cid, null, null, "credential:c1", "DISEASE", "NOT_APPLICABLE", "NOT_DONE", lines());
        String dual = subject("dual"); grant(c.tenant(), dual, "death_certifier", "mortality_surveillance"); grant(c.tenant(), dual, "mortality_coder", "mortality_surveillance");
        UUID ownCert = UUID.randomUUID();
        var own = svc.certify(c.as(dual), rid, ownCert, cid, "corrected_sequence", "credential:dual", "DISEASE", "NOT_APPLICABLE", "NOT_DONE", lines());
        assertEquals(ownCert, own.certificates().getLast().certificateId());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.code(c.as(dual), rid, UUID.randomUUID(), ownCert, c.release(), null, null, "A41.9", null), "even holding the coder role");
        assertEquals(1, denials(c.tenant(), "CODER_IS_CERTIFIER"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.code(c.as(c.coder()), rid, UUID.randomUUID(), cid, c.release(), null, null, "A41.9", null), "the certificate named is no longer the current one");
        assertEquals(1, denials(c.tenant(), "CERTIFICATE_NOT_CURRENT"));
        UUID unpublished = release(c.tenant(), ICD10, "2024", "WHO_ICD10", false, "A41.9"), loinc = release(c.tenant(), LOINC, "2.77", "STANDARD", true, "718-7");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.code(c.as(c.coder()), rid, UUID.randomUUID(), ownCert, unpublished, null, null, "A41.9", null));
        assertEquals(1, denials(c.tenant(), "RELEASE_NOT_PUBLISHED"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.code(c.as(c.coder()), rid, UUID.randomUUID(), ownCert, loinc, null, null, "718-7", null), "a laboratory code system cannot code a cause of death");
        assertEquals(1, denials(c.tenant(), "CODE_SYSTEM_NOT_FOR_CAUSE_OF_DEATH"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.code(c.as(c.coder()), rid, UUID.randomUUID(), ownCert, c.release(), null, null, "Z99.9", null));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.code(c.as(c.coder()), rid, UUID.randomUUID(), ownCert, c.release(), null, null, "A41.9", List.of("Z99.9")));
        assertEquals(2, denials(c.tenant(), "CODE_NOT_IN_RELEASE"));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.code(c.as(c.coder()), rid, UUID.randomUUID(), ownCert, UUID.randomUUID(), null, null, "A41.9", null), "no default system: the release must exist");
        assertThrows(IllegalArgumentException.class, () -> svc.code(c.as(c.coder()), rid, UUID.randomUUID(), ownCert, null, null, null, "A41.9", null), "the release is never optional");
        assertEquals(0, adminCount("select count(*) from mort_coding where tenant_id=?", c.tenant()));
        // The certifier of this record also cannot be the one who coded it: the person who coded cannot later certify a correction.
        var okCode = svc.code(c.as(c.coder()), rid, UUID.randomUUID(), ownCert, c.release(), null, null, "A41.9", null);
        assertEquals("CODED", okCode.status());
        UUID other = UUID.randomUUID();
        var viaCoder = svc.code(c.as(c.coder2()), rid, other, ownCert, c.release(), okCode.codings().getLast().codingId(), "recoded_after_query", "J18.9", null);
        assertEquals("J18.9", viaCoder.codings().getLast().underlyingCauseCode()); assertEquals(2, viaCoder.codings().size(), "a recode is a new event");
        grant(c.tenant(), c.coder2(), "death_certifier", "mortality_surveillance");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.certify(c.as(c.coder2()), rid, UUID.randomUUID(), ownCert, "again", "credential:x", "DISEASE", "NOT_APPLICABLE", "NOT_DONE", lines()));
        assertEquals(1, denials(c.tenant(), "CERTIFIER_IS_CODER"));

        // A corrected certificate makes the earlier code stale: the record goes back to awaiting coding, and the earlier code stays in the history.
        UUID cert3 = UUID.randomUUID();
        var recert = svc.certify(c.as(c.certifier2()), rid, cert3, ownCert, "interval_corrected", "credential:c2", "DISEASE", "NOT_APPLICABLE", "DONE_FINDINGS_USED", lines());
        assertEquals("AWAITING_CODING", recert.status()); assertEquals(List.of("CERTIFICATE_NOT_CODED"), recert.discrepancies()); assertEquals(3, recert.certificates().size()); assertEquals(2, recert.codings().size());
        assertFalse(recert.certificates().get(1).current());
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.certify(c.as(c.certifier2()), rid, UUID.randomUUID(), ownCert, "again", "credential:c2", "DISEASE", "NOT_APPLICABLE", "NOT_DONE", lines()), "stale correction");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.certify(c.as(c.certifier2()), rid, UUID.randomUUID(), null, null, "credential:c2", "DISEASE", "NOT_APPLICABLE", "NOT_DONE", lines()), "a certificate already exists");

        // ICD-10 versions are preserved: recoding against a newer release keeps the older system version on the earlier code.
        UUID newer = release(c.tenant(), ICD10, "2025", "WHO_ICD10", true, "A41.9", "J18.9");
        var recoded = svc.code(c.as(c.coder()), rid, UUID.randomUUID(), cert3, newer, viaCoder.codings().getLast().codingId(), "certificate_corrected", "A41.9", null);
        assertEquals("CODED", recoded.status()); assertEquals("2025", recoded.codings().getLast().codeVersion()); assertEquals("2019", recoded.codings().getFirst().codeVersion());
        assertEquals(3, adminCount("select count(*) from mort_coding where tenant_id=? and record_id=?", c.tenant(), rid));

        // Review: independent, and honest about open exceptions.
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.review(c.as(c.reviewer()), rid, UUID.randomUUID(), "DISCREPANCY_REFERRED", "review:x"), "nothing to refer");
        assertEquals(1, denials(c.tenant(), "NO_DISCREPANCY_TO_REFER"));
        grant(c.tenant(), c.coder(), "clinical_reviewer", "mortality_surveillance");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.review(c.as(c.coder()), rid, UUID.randomUUID(), "NO_DISCREPANCY", "review:self"), "the coder cannot review their own coding");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.review(c.as(c.officer()), rid, UUID.randomUUID(), "NO_DISCREPANCY", "review:self"), "the officer who recorded the outcome cannot review it");
        assertEquals(2, denials(c.tenant(), "REVIEWER_NOT_INDEPENDENT"));
        // A correction that takes the death away leaves a certificate without a death: an open exception, so a clean review is refused.
        var alive = svc.correctOutcome(c.as(c.officer()), rid, UUID.randomUUID(), fixed.outcomes().getLast().outcomeId(), "DISCHARGED_ALIVE", DIED_AT, "FACILITY_DISCHARGE_RECORD", "evidence:d-9", 3, "entered_in_error");
        assertTrue(alive.discrepancies().contains("CERTIFICATE_WITHOUT_DEATH_OUTCOME")); assertEquals("CODED", alive.status());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.review(c.as(c.reviewer()), rid, UUID.randomUUID(), "NO_DISCREPANCY", "review:clean"));
        assertEquals(1, denials(c.tenant(), "DISCREPANCIES_STILL_OPEN"));
        var referred = svc.review(c.as(c.reviewer()), rid, UUID.randomUUID(), "DISCREPANCY_REFERRED", "review:referred");
        assertEquals("CODED", referred.status(), "a referral is not a clean review");
    }

    @Test void replaysConflictsRolesAndTenantIsolation() { // MS-24-T03
        Ctx a = ctx(), b = ctx();
        UUID ep = episode(a.tenant()), rid = UUID.randomUUID(), oid = UUID.randomUUID();
        var r = svc.receive(a.as(a.officer()), rid, "MR-A1", ep, oid, "DIED", DIED_AT, "FACILITY_DEATH_RECORD", "evidence:a", 1);
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.receive(a.as(a.officer()), rid, "MR-A1", ep, oid, "DIED", DIED_AT, "MEDICAL_CERTIFICATE", "evidence:a", 1), "same id, different content");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.receive(a.as(a.officer()), UUID.randomUUID(), "MR-A1", episode(a.tenant()), UUID.randomUUID(), "DIED", DIED_AT, "FACILITY_DEATH_RECORD", "evidence:a", 1), "a reference is never reused");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.receive(a.as(a.officer()), UUID.randomUUID(), ref(), ep, UUID.randomUUID(), "DIED", DIED_AT, "FACILITY_DEATH_RECORD", "evidence:a", 1), "one record per episode");
        UUID cid = UUID.randomUUID();
        var cert = svc.certify(a.as(a.certifier()), rid, cid, null, null, "credential:a", "DISEASE", "NOT_APPLICABLE", "NOT_DONE", lines());
        assertEquals(cert, svc.certify(a.as(a.certifier()), rid, cid, null, null, "credential:a", "DISEASE", "NOT_APPLICABLE", "NOT_DONE", lines()), "certificate replay");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.certify(a.as(a.certifier()), rid, cid, null, null, "credential:other", "DISEASE", "NOT_APPLICABLE", "NOT_DONE", lines()));
        UUID kid = UUID.randomUUID();
        var cod = svc.code(a.as(a.coder()), rid, kid, cid, a.release(), null, null, "A41.9", null);
        assertEquals(cod, svc.code(a.as(a.coder()), rid, kid, cid, a.release(), null, null, "A41.9", null), "coding replay"); assertEquals(1, cod.codings().size());
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.code(a.as(a.coder()), rid, kid, cid, a.release(), null, null, "J18.9", null));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.code(a.as(a.coder2()), rid, UUID.randomUUID(), cid, a.release(), null, null, "J18.9", null), "a code already exists; a recode names it");
        UUID vid = UUID.randomUUID();
        var rv = svc.review(a.as(a.reviewer()), rid, vid, "NO_DISCREPANCY", "review:a");
        assertEquals(rv, svc.review(a.as(a.reviewer()), rid, vid, "NO_DISCREPANCY", "review:a"), "review replay");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.review(a.as(a.reviewer()), rid, vid, "DISCREPANCY_RESOLVED", "review:a"));
        UUID o2 = UUID.randomUUID();
        var c1 = svc.correctOutcome(a.as(a.officer()), rid, o2, oid, "DIED", DIED_AT, "MEDICAL_CERTIFICATE", "evidence:a2", 2, "better_evidence");
        assertEquals(c1.outcomes().size(), svc.correctOutcome(a.as(a.officer()), rid, o2, oid, "DIED", DIED_AT, "MEDICAL_CERTIFICATE", "evidence:a2", 2, "better_evidence").outcomes().size(), "correction replay adds nothing");
        assertEquals(2, adminCount("select count(*) from mort_outcome where tenant_id=? and record_id=?", a.tenant(), rid));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.correctOutcome(a.as(a.officer()), rid, o2, oid, "DIED", DIED_AT, "MEDICAL_CERTIFICATE", "evidence:other", 2, "better_evidence"));
        // Roles: each step needs its own role, and nothing is implied.
        assertThrows(FoundationExceptions.Denied.class, () -> svc.receive(a.as(a.certifier()), UUID.randomUUID(), ref(), episode(a.tenant()), UUID.randomUUID(), "DIED", DIED_AT, "FACILITY_DEATH_RECORD", "evidence:a", 1));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.certify(a.as(a.coder()), rid, UUID.randomUUID(), cid, "x", "credential:a", "DISEASE", "NOT_APPLICABLE", "NOT_DONE", lines()));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.code(a.as(a.officer()), rid, UUID.randomUUID(), cid, a.release(), kid, "x", "A41.9", null));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.review(a.as(a.coder()), rid, UUID.randomUUID(), "NO_DISCREPANCY", "review:x"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.report(a.as(a.coder()), null, null), "the coder reads records, not the report");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.detail(a.as(a.outsider()), rid));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.records(a.as(a.outsider()), null));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.definition(a.as(a.outsider())));
        assertTrue(denials(a.tenant(), "NO_ACTIVE_GRANT") >= 5, "every denial is audited");
        // Tenant isolation: a grant in another tenant gives nothing, and a record of another tenant does not exist for this one.
        assertThrows(FoundationExceptions.Denied.class, () -> svc.detail(principal(b.tenant(), a.reviewer()), rid));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.detail(b.as(b.reviewer()), rid));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.certify(b.as(b.certifier()), rid, UUID.randomUUID(), null, null, "credential:b", "DISEASE", "NOT_APPLICABLE", "NOT_DONE", lines()));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.receive(b.as(b.officer()), UUID.randomUUID(), ref(), ep, UUID.randomUUID(), "DIED", DIED_AT, "FACILITY_DEATH_RECORD", "evidence:b", 1), "an episode of another tenant");
        UUID bRid = svc.receive(b.as(b.officer()), UUID.randomUUID(), ref(), episode(b.tenant()), UUID.randomUUID(), "DIED", DIED_AT, "FACILITY_DEATH_RECORD", "evidence:b", 1).recordId();
        UUID bCert = svc.certify(b.as(b.certifier()), bRid, UUID.randomUUID(), null, null, "credential:b", "DISEASE", "NOT_APPLICABLE", "NOT_DONE", lines()).certificates().getFirst().certificateId();
        assertThrows(FoundationExceptions.Missing.class, () -> svc.code(b.as(b.coder()), bRid, UUID.randomUUID(), bCert, a.release(), null, null, "A41.9", null), "a release of another tenant");
        assertEquals(1, svc.records(a.as(a.reviewer()), null).size()); assertEquals(r.recordId(), svc.records(a.as(a.reviewer()), null).getFirst().recordId());
    }

    @Test void statusFilterFindsAnOlderMatchingRecordBeyondTheListCap() { // list cap applied after the filter
        Ctx c = ctx();
        var old = fullyCoded(c);
        assertEquals("CODED", old.status());
        adminSql("with e as (insert into disease_episode(tenant_id,episode_id,patient_link,code_system,code_version,condition_code,opened_by) select ?, gen_random_uuid(), 'link:cap-'||g, ?, '2019', 'A41.9', 'fixture' from generate_series(1,305) g returning episode_id),"
            + " r as (insert into mort_record(tenant_id,record_id,record_ref,episode_id,patient_link,recorded_by,created_at) select ?, gen_random_uuid(), 'CAP-'||substr(episode_id::text,1,13), episode_id, 'link:cap', 'fixture', clock_timestamp()+interval '1 minute' from e returning record_id)"
            + " insert into mort_outcome(tenant_id,outcome_id,record_id,outcome,event_time,evidence_kind,evidence_ref,source_version,actor) select ?, gen_random_uuid(), record_id, 'DISCHARGED_ALIVE', now()-interval '1 day', 'FACILITY_DISCHARGE_RECORD', 'evidence:x', 1, 'fixture' from r",
            c.tenant(), ICD10, c.tenant(), c.tenant());
        var coded = svc.records(c.as(c.officer()), "CODED");
        assertEquals(1, coded.size()); assertEquals(old.recordId(), coded.getFirst().recordId());
        var firstPage = svc.recordsPage(c.as(c.officer()), null, null, null);
        assertEquals(200, firstPage.items().size()); assertNotNull(firstPage.nextCursor());
        assertEquals(306, svc.records(c.as(c.officer()), null).size(), "the array method walks every page");
    }
}

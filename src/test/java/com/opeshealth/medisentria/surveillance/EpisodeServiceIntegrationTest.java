package com.opeshealth.medisentria.surveillance;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.surveillance.EpisodeService.AttachCommand;
import com.opeshealth.medisentria.surveillance.SurveillanceService.*;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** MS-05-T01..T03 as component proofs against PostgreSQL. Synthetic data only. Scenarios stay PARTIAL (see traceability). */
class EpisodeServiceIntegrationTest extends FoundationTestBase {
    @Autowired SurveillanceService svc;
    @Autowired EpisodeService episodes;
    @Autowired com.opeshealth.medisentria.foundation.access.AccessService access;
    static final String SYSTEM = "ICD-10-WHO", VERSION = "2019", CODE = "A00";

    private record Ctx(UUID tenant, String proposer, String approver, String officer, String district) { Principal as(String who) { return principal(tenant, who); } }
    private Ctx ctx() {
        UUID t = UUID.randomUUID();
        Ctx c = new Ctx(t, subject("pol"), subject("apr"), subject("off"), subject("dis"));
        grant(t, c.proposer(), "government_reviewer", "disease_surveillance"); grant(t, c.approver(), "government_reviewer", "disease_surveillance");
        grant(t, c.officer(), "surveillance_officer", "disease_surveillance"); grant(t, c.district(), "district_officer", "disease_surveillance");
        UUID pol = UUID.randomUUID();
        svc.proposePolicy(c.as(c.proposer()), new PolicyCommand(pol, SYSTEM, VERSION, CODE, 24, "basis", 10));
        svc.decidePolicy(c.as(c.approver()), pol, "APPROVE", "approval:syn");
        return c;
    }
    private SignalView classified(Ctx c, String link, Instant when, String classification) {
        var s = svc.ingest(c.as(c.officer()), new IngestCommand(UUID.randomUUID(), "evidence:" + UUID.randomUUID(), "v1", link, SYSTEM, VERSION, CODE, when));
        return svc.classify(c.as(c.district()), s.signalId(), classification);
    }
    private AttachCommand attach(UUID signal, UUID target) { return new AttachCommand(UUID.randomUUID(), signal, target); }

    @Test void signalsOfOneIllnessShareAnEpisodeAndCorrectionKeepsEvidence() { // MS-05-T01
        Ctx c = ctx(); Instant now = Instant.now();
        var s1 = classified(c, "link:p1", now.minus(Duration.ofDays(5)), "SUSPECTED");
        var e1 = episodes.attach(c.as(c.district()), attach(s1.signalId(), null));
        assertEquals("SUSPECTED", e1.effectiveClassification()); assertEquals(1, e1.signalIds().size());
        var s2 = classified(c, "link:p1", now.minus(Duration.ofDays(1)), "CONFIRMED");
        var e2 = episodes.attach(c.as(c.district()), attach(s2.signalId(), null));
        assertEquals(e1.episodeId(), e2.episodeId(), "same person, same exact condition, inside the policy window: one episode");
        assertEquals(2, e2.signalIds().size()); assertEquals("CONFIRMED", e2.effectiveClassification());
        assertEquals(java.time.LocalDate.ofInstant(now.minus(Duration.ofDays(5)), java.time.ZoneId.systemDefault()), e2.episodeStart(), "the earliest report date when no onset was recorded");
        assertEquals(List.of(1), e2.ruleVersions());
        var fixed = episodes.correct(c.as(c.district()), e2.episodeId(), "PROBABLE", "LAB_REVIEW");
        assertEquals("PROBABLE", fixed.effectiveClassification()); assertEquals("CONFIRMED", fixed.derivedClassification(), "the evidence-derived value is kept beside the correction");
        assertEquals("CLASSIFIED", svc.signalDetail(c.as(c.district()), s2.signalId()).state()); assertEquals("CONFIRMED", svc.signalDetail(c.as(c.district()), s2.signalId()).classification());
        assertEquals(1, adminCount("select count(*) from episode_correction where tenant_id=?", c.tenant()));
        var r = episodes.report(c.as(c.district()));
        assertEquals(1L, r.episodesByEffectiveClassification().get("PROBABLE")); assertEquals(1, r.corrected());
        assertEquals(r, episodes.report(c.as(c.district()), new com.opeshealth.medisentria.foundation.ListFilter(java.time.LocalDate.now().minusDays(1).toString(), java.time.LocalDate.now().plusDays(1).toString(), null, null)), "opened in the period");
        var before = episodes.report(c.as(c.district()), new com.opeshealth.medisentria.foundation.ListFilter("2020-01-01", "2020-12-31", null, null));
        assertTrue(before.episodesByEffectiveClassification().isEmpty()); assertEquals(0, before.corrected());
    }

    @Test void uncertainOrUnsafeLinkingIsRefused() { // MS-05-T02
        Ctx c = ctx(); Instant now = Instant.now();
        var a = classified(c, "link:p1", now.minus(Duration.ofDays(20)), "PROBABLE");
        var ea = episodes.attach(c.as(c.district()), attach(a.signalId(), null));
        var b = classified(c, "link:p1", now.minus(Duration.ofDays(2)), "PROBABLE");
        var eb = episodes.attach(c.as(c.district()), attach(b.signalId(), null));
        assertNotEquals(ea.episodeId(), eb.episodeId(), "outside the window it is a new episode, never a patient-week bucket");
        var other = classified(c, "link:p2", now.minus(Duration.ofDays(2)), "PROBABLE");
        assertNotEquals(eb.episodeId(), episodes.attach(c.as(c.district()), attach(other.signalId(), null)).episodeId(), "another person never joins");
        // A middle signal that is inside the window of both episodes is ambiguous: the reviewer must choose.
        var mid = classified(c, "link:p1", now.minus(Duration.ofDays(11)), "SUSPECTED");
        assertThrows(FoundationExceptions.Rejected.class, () -> episodes.attach(c.as(c.district()), attach(mid.signalId(), null)));
        assertEquals(2, episodes.candidateEpisodes(c.as(c.district()), mid.signalId()).size());
        assertEquals(1, denials(c.tenant(), "AMBIGUOUS_EPISODES"));
        assertThrows(FoundationExceptions.Rejected.class, () -> episodes.attach(c.as(c.district()), attach(mid.signalId(), UUID.randomUUID())), "an episode that is not a candidate cannot be chosen");
        var chosen = episodes.attach(c.as(c.district()), attach(mid.signalId(), ea.episodeId()));
        assertEquals(ea.episodeId(), chosen.episodeId());
        // An unclassified signal cannot be linked; a lone signal cannot be split; evidence is never overwritten.
        var raw = svc.ingest(c.as(c.officer()), new IngestCommand(UUID.randomUUID(), "evidence:" + UUID.randomUUID(), "v1", "link:p3", SYSTEM, VERSION, CODE, now));
        assertThrows(FoundationExceptions.Rejected.class, () -> episodes.attach(c.as(c.district()), attach(raw.signalId(), null)));
        assertThrows(FoundationExceptions.Rejected.class, () -> episodes.split(c.as(c.district()), other.signalId(), UUID.randomUUID(), "WRONG_JOIN"));
        var split = episodes.split(c.as(c.district()), mid.signalId(), UUID.randomUUID(), "DIFFERENT_ILLNESS");
        assertEquals(1, split.signalIds().size()); assertEquals(1, episodes.detail(c.as(c.district()), ea.episodeId()).signalIds().size());
        assertTrue(adminCount("select count(*) from episode_signal_link where tenant_id=? and action='UNLINKED'", c.tenant()) >= 1, "the earlier link stays in the history");
        // Retraction recalculates the episode.
        svc.retract(c.as(c.district()), other.signalId(), "SOURCE_RETRACTED");
        assertNull(episodes.detail(c.as(c.district()), episodes.list(c.as(c.district())).stream().filter(e -> e.signalIds().contains(other.signalId())).findFirst().get().episodeId()).effectiveClassification());
        assertEquals(1, episodes.report(c.as(c.district())).episodesWithoutActiveSignals());
    }

    @Test void episodeRegisterAndOverviewAreScopedAndRoleChecked() { // MS-05-T03, MS-03 overview capability (register/detail/overview pages)
        Ctx a = ctx(), b = ctx();
        var s = classified(a, "link:reg", Instant.now().minus(Duration.ofDays(1)), "CONFIRMED");
        var e = episodes.attach(a.as(a.district()), attach(s.signalId(), null));
        assertEquals(List.of(e.episodeId()), episodes.list(a.as(a.officer())).stream().map(EpisodeService.EpisodeView::episodeId).toList(), "the register lists the tenant's episodes");
        assertTrue(episodes.list(b.as(b.officer())).isEmpty(), "another tenant's register is empty");
        assertThrows(FoundationExceptions.Missing.class, () -> episodes.detail(b.as(b.officer()), e.episodeId()), "another tenant cannot open the episode");
        assertThrows(FoundationExceptions.Denied.class, () -> episodes.detail(a.as(subject("none")), e.episodeId()), "no surveillance role, no detail");
        assertThrows(FoundationExceptions.Denied.class, () -> episodes.report(a.as(subject("none"))), "no surveillance role, no overview counts");
        var caps = access.myAccess(a.as(a.officer())).capabilities();
        assertTrue(caps.containsAll(List.of("surveillance.overview.read", "surveillance.overview.report.read", "surveillance.cases.read")), caps.toString());
        assertFalse(access.myAccess(a.as(subject("none"))).capabilities().contains("surveillance.overview.read"), "no grant, no overview");
        // A facility-scoped reader sees the scoped signal counts on the overview but never the tenant-wide episode views (the UI hides them on 403).
        String fac = subject("fac");
        grant(a.tenant(), fac, "surveillance_officer", "disease_surveillance", "facility:" + UUID.randomUUID());
        assertTrue(access.myAccess(a.as(fac)).capabilities().contains("surveillance.overview.read"));
        assertEquals(0, svc.report(a.as(fac)).classified(), "facility scope: signals of other facilities are not counted");
        assertThrows(FoundationExceptions.Denied.class, () -> episodes.report(a.as(fac)), "episode counts stay tenant-wide only");
        assertThrows(FoundationExceptions.Denied.class, () -> episodes.list(a.as(fac)));
    }

    @Test void scopeReplayAndConflict() { // MS-05-T03
        Ctx a = ctx(), b = ctx();
        var s = classified(a, "link:p1", Instant.now().minus(Duration.ofDays(1)), "CONFIRMED");
        var cmd = attach(s.signalId(), null);
        var e = episodes.attach(a.as(a.district()), cmd);
        assertEquals(e, episodes.attach(a.as(a.district()), cmd), "identical replay changes nothing");
        assertEquals(1, adminCount("select count(*) from disease_episode where tenant_id=?", a.tenant()));
        assertThrows(FoundationExceptions.Conflict.class, () -> episodes.attach(a.as(a.district()), attach(s.signalId(), UUID.randomUUID())), "a different target for a linked signal is a conflict");
        assertThrows(FoundationExceptions.Missing.class, () -> episodes.detail(b.as(b.district()), e.episodeId()));
        assertThrows(FoundationExceptions.Missing.class, () -> episodes.attach(b.as(b.district()), attach(s.signalId(), null)));
        assertThrows(FoundationExceptions.Missing.class, () -> episodes.correct(b.as(b.district()), e.episodeId(), "PROBABLE", "X_REVIEW"));
        assertTrue(episodes.list(b.as(b.district())).isEmpty());
        assertThrows(FoundationExceptions.Denied.class, () -> episodes.list(a.as(subject("none"))));
        assertThrows(FoundationExceptions.Denied.class, () -> episodes.correct(a.as(a.proposer()), e.episodeId(), "PROBABLE", "X_REVIEW"), "a reviewer without a surveillance review role cannot correct");
        assertTrue(denials(a.tenant(), "NO_ACTIVE_GRANT") >= 2);
        var again = episodes.correct(a.as(a.district()), e.episodeId(), "PROBABLE", "LAB_REVIEW");
        assertEquals(again, episodes.correct(a.as(a.district()), e.episodeId(), "PROBABLE", "LAB_REVIEW"));
    }
}

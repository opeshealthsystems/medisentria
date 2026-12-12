package com.opeshealth.medisentria.surveillance;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.surveillance.SurveillanceService.*;
import java.time.*;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** MS-06 symptom onset date: captured and validated on the case signal, and used (not the episode open time) for threshold windows and the epidemic curve. Synthetic data. */
class OnsetDateIntegrationTest extends FoundationTestBase {
    @Autowired SurveillanceService signals;
    @Autowired EpisodeService episodes;
    @Autowired OutbreakService outbreaks;
    static final String SYSTEM = "ICD-10-WHO", VERSION = "2019", CODE = "A00";

    private record Ctx(UUID tenant, String gov, String gov2, String officer, String district, String epi) { Principal as(String who) { return principal(tenant, who); } }
    private Ctx ctx() {
        UUID t = UUID.randomUUID();
        Ctx c = new Ctx(t, subject("gov"), subject("gov2"), subject("off"), subject("dis"), subject("epi"));
        grant(t, c.gov(), "government_reviewer", "disease_surveillance"); grant(t, c.gov2(), "government_reviewer", "disease_surveillance");
        grant(t, c.officer(), "surveillance_officer", "disease_surveillance"); grant(t, c.district(), "district_officer", "disease_surveillance");
        grant(t, c.epi(), "epidemiologist", "outbreak_detection"); grant(t, c.gov2(), "government_reviewer", "outbreak_detection");
        UUID pol = UUID.randomUUID();
        signals.proposePolicy(c.as(c.gov()), new PolicyCommand(pol, SYSTEM, VERSION, CODE, 24, "synthetic-legal-basis", 21));
        signals.decidePolicy(c.as(c.gov2()), pol, "APPROVE", "approval:syn");
        return c;
    }
    private static LocalDate today() { return LocalDate.now(ZoneOffset.UTC); }
    private IngestCommand cmd(Instant event, LocalDate onset) {
        return new IngestCommand(UUID.randomUUID(), "evidence:" + UUID.randomUUID(), "v1", "link:" + UUID.randomUUID(), SYSTEM, VERSION, CODE, event, onset);
    }
    /** A confirmed case in its own episode. */
    private SignalView confirmedCase(Ctx c, LocalDate onset) {
        var s = signals.ingest(c.as(c.officer()), cmd(Instant.now().minus(Duration.ofHours(1)), onset));
        signals.classify(c.as(c.district()), s.signalId(), "CONFIRMED");
        episodes.attach(c.as(c.district()), new EpisodeService.AttachCommand(UUID.randomUUID(), s.signalId(), null));
        return s;
    }

    @Test void onsetIsValidatedAndDrivesTheThresholdWindowAndTheEpiCurve() {
        Ctx c = ctx();
        // Validation: never in the future, never after the report (evidence) date; refusals are audited and nothing is stored.
        assertThrows(FoundationExceptions.Rejected.class, () -> signals.ingest(c.as(c.officer()), cmd(Instant.now(), today().plusDays(1))));
        assertEquals(1, denials(c.tenant(), "ONSET_IN_FUTURE"));
        assertThrows(FoundationExceptions.Rejected.class, () -> signals.ingest(c.as(c.officer()), cmd(Instant.now().minus(Duration.ofDays(5)), today().minusDays(2))));
        assertEquals(1, denials(c.tenant(), "ONSET_AFTER_REPORT"));
        assertEquals(0, adminCount("select count(*) from case_signal where tenant_id=?", c.tenant()));
        // Same-day onset is allowed and shown back.
        var sameDay = signals.ingest(c.as(c.officer()), cmd(Instant.now(), today()));
        assertEquals(today(), sameDay.onsetDate());
        // Two confirmed cases reported today: one fell ill 20 days ago, one 3 days ago; a third without a known onset.
        confirmedCase(c, today().minusDays(20));
        confirmedCase(c, today().minusDays(3));
        confirmedCase(c, null);
        UUID th = UUID.randomUUID();
        outbreaks.propose(c.as(c.epi()), th, CODE, 14, 3, 80, "v1");
        outbreaks.decide(c.as(c.gov2()), th, "APPROVE", "approval:th");
        // The 14-day window is counted by onset: the case with onset 20 days ago is outside even though it was reported today.
        assertEquals(2, outbreaks.evaluate(c.as(c.epi()), UUID.randomUUID(), th, today()).caseCount(), "onset 3 days ago and unknown onset (report date) only");
        // Epidemic curve by onset date; cases without onset are counted separately, never placed on a guessed day.
        var curve = outbreaks.epiCurve(c.as(c.epi()), CODE, today().minusDays(30), today());
        assertEquals(1, curve.days().stream().filter(d -> d.onsetDate().equals(today().minusDays(20))).findFirst().orElseThrow().cases());
        assertEquals(1, curve.days().stream().filter(d -> d.onsetDate().equals(today().minusDays(3))).findFirst().orElseThrow().cases());
        assertEquals(2, curve.days().stream().mapToLong(OutbreakService.CurveDay::cases).sum());
        assertEquals(1, curve.casesWithoutOnset());
        assertEquals(31, curve.days().size(), "every day in the range is present, zero days included");
    }

    @Test void epiCurveIsRoleCheckedTenantIsolatedAndBounded() {
        Ctx a = ctx(), b = ctx();
        confirmedCase(a, today().minusDays(2));
        assertThrows(FoundationExceptions.Denied.class, () -> outbreaks.epiCurve(a.as(subject("none")), CODE, today().minusDays(7), today()));
        assertThrows(FoundationExceptions.Denied.class, () -> outbreaks.epiCurve(a.as(a.officer()), CODE, today().minusDays(7), today()), "surveillance roles alone do not read outbreak curves");
        assertEquals(0, outbreaks.epiCurve(b.as(b.epi()), CODE, today().minusDays(7), today()).days().stream().mapToLong(OutbreakService.CurveDay::cases).sum());
        assertThrows(IllegalArgumentException.class, () -> outbreaks.epiCurve(a.as(a.epi()), CODE, today(), today().minusDays(1)));
        assertThrows(IllegalArgumentException.class, () -> outbreaks.epiCurve(a.as(a.epi()), CODE, today().minusDays(400), today()));
        // Replay with the same onset is idempotent; a different onset under the same id is a conflict.
        var c = cmd(Instant.now().minus(Duration.ofHours(2)), today().minusDays(1));
        var s = signals.ingest(a.as(a.officer()), c);
        assertEquals(s, signals.ingest(a.as(a.officer()), c));
        assertThrows(FoundationExceptions.Conflict.class, () -> signals.ingest(a.as(a.officer()), new IngestCommand(c.signalId(), c.evidenceRef(), c.sourceVersion(), c.patientLink(), SYSTEM, VERSION, CODE, c.eventTime(), today().minusDays(2))));
    }
}

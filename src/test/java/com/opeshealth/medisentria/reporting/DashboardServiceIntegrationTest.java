package com.opeshealth.medisentria.reporting;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.programmes.ImmunisationService;
import com.opeshealth.medisentria.programmes.MalariaService;
import com.opeshealth.medisentria.reporting.DashboardService.*;
import com.opeshealth.medisentria.surveillance.SurveillanceService;
import com.opeshealth.medisentria.surveillance.SurveillanceService.PolicyCommand;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** MS-01-T01..T03 against PostgreSQL. Synthetic data only. */
class DashboardServiceIntegrationTest extends FoundationTestBase {
    @Autowired DashboardService svc;
    @Autowired SurveillanceService surveillance;
    @Autowired MalariaService malaria;
    @Autowired ImmunisationService immunisation;

    private record Ctx(UUID tenant, String officer, String reviewer, String analyst) { Principal as(String who) { return principal(tenant, who); } }
    private Ctx ctx() {
        UUID t = UUID.randomUUID();
        Ctx c = new Ctx(t, subject("nat"), subject("rev"), subject("ana"));
        grant(t, c.officer(), "national_programme_officer", "national_dashboard"); grant(t, c.reviewer(), "report_reviewer", "national_dashboard"); grant(t, c.analyst(), "analyst", "national_dashboard");
        return c;
    }
    private void configureSources(Ctx c) {
        String a = subject("ga"), b = subject("gb");
        for (String s : List.of(a, b)) for (String purpose : List.of("disease_surveillance", "malaria_programme", "immunisation_programme")) grant(c.tenant(), s, "government_reviewer", purpose);
        UUID pol = UUID.randomUUID();
        surveillance.proposePolicy(c.as(a), new PolicyCommand(pol, "ICD-10-WHO", "2019", "B50", 24, "basis", 30)); surveillance.decidePolicy(c.as(b), pol, "APPROVE", "approval:x");
        UUID def = UUID.randomUUID(); malaria.proposeDefinition(c.as(a), def, pol); malaria.decideDefinition(c.as(b), def, "APPROVE", "approval:y");
        UUID sch = UUID.randomUUID();
        immunisation.proposeSchedule(c.as(a), new ImmunisationService.ScheduleCommand(sch, "s", "v1", List.of(new ImmunisationService.DoseRule("PENTA", 1, 0, null, 10, 5)))); immunisation.decideSchedule(c.as(b), sch, "APPROVE", "approval:z");
    }
    private static FigureView fig(List<FigureView> l, String k) { return l.stream().filter(f -> f.key().equals(k)).findFirst().orElseThrow(); }

    @Test void aggregatesOnlyAndNothingConfiguredIsNotZero() { // MS-01-T01
        Ctx c = ctx();
        Dashboard d = svc.dashboard(c.as(c.analyst()));
        assertEquals(Indicators.KEYS.size(), d.figures().size());
        assertTrue(d.figures().stream().allMatch(f -> f.status().equals("NOT_CONFIGURED") && f.value() == null), "no approved rule, definition or schedule: every figure is missing, none is zero");
        assertEquals(5, d.smallCellThreshold());
        configureSources(c);
        Dashboard configured = svc.dashboard(c.as(c.analyst()));
        assertEquals(0L, fig(configured.figures(), "IMMUNISATION_PEOPLE").value(), "a configured source with nothing recorded is a real zero");
        assertEquals("OK", fig(configured.figures(), "IMMUNISATION_PEOPLE").status());
        String district = subject("dis"); grant(c.tenant(), district, "district_officer", "national_dashboard");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.dashboard(c.as(district)), "regional and district roles wait for geographic scoping; they are not granted tenant-wide figures");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.dashboard(c.as(subject("none"))));
        Ctx other = ctx();
        assertTrue(svc.dashboard(other.as(other.analyst())).figures().stream().allMatch(f -> f.value() == null), "another tenant's configuration never leaks");
        assertTrue(denials(c.tenant(), "NO_ACTIVE_GRANT") >= 2);
    }

    @Test void feedsThatNeverDeliveredAreVisibleNotSilent() { // MS-01-T02
        Ctx c = ctx(); configureSources(c);
        Dashboard d = svc.dashboard(c.as(c.officer()));
        assertEquals(3, d.feeds().size());
        assertTrue(d.feeds().stream().allMatch(f -> f.freshness().equals("NO_DATA") && f.lastReceived() == null), "no data received: shown as no data");
        assertTrue(d.figures().stream().allMatch(f -> f.freshness().equals("NO_DATA")), "every figure carries its feed's freshness");
        assertEquals("MALARIA", fig(d.figures(), "MALARIA_DEATHS").source());
    }

    @Test void approvedSnapshotIsTheOnlyExportAndAnotherPersonApprovesIt() { // MS-01-T03
        Ctx c = ctx(); configureSources(c);
        UUID id = UUID.randomUUID();
        var s = svc.generate(c.as(c.officer()), id, "v1", "recipient:ministry");
        assertEquals(s, svc.generate(c.as(c.officer()), id, "v1", "recipient:ministry"), "replay changes nothing");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.generate(c.as(c.officer()), id, "v2", "recipient:ministry"));
        assertEquals("DRAFT", s.state()); assertTrue(s.hasStaleOrSilentFeed());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.export(c.as(c.officer()), id), "a draft cannot be exported");
        assertEquals(1, denials(c.tenant(), "NOT_APPROVED_FOR_EXPORT"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decide(c.as(c.officer()), id, "APPROVE", "approval:1", true), "the generator is not a reviewer");
        String both = subject("both"); grant(c.tenant(), both, "national_programme_officer", "national_dashboard"); grant(c.tenant(), both, "report_reviewer", "national_dashboard");
        UUID mine = UUID.randomUUID(); svc.generate(c.as(both), mine, "v1", "recipient:ministry");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decide(c.as(both), mine, "APPROVE", "approval:2", true), "nobody approves their own snapshot");
        assertEquals(1, denials(c.tenant(), "SELF_REVIEW_SNAPSHOT"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decide(c.as(c.reviewer()), id, "APPROVE", "approval:3", false), "approving over silent feeds needs an explicit acknowledgement");
        assertEquals(1, denials(c.tenant(), "STALE_NOT_ACKNOWLEDGED"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decide(principal(c.tenant(), c.reviewer(), false), id, "APPROVE", "approval:4", true), "approval needs recent multi-factor authentication");
        var ok = svc.decide(c.as(c.reviewer()), id, "APPROVE", "approval:5", true);
        assertEquals("APPROVED", ok.state()); assertTrue(ok.limitsAcknowledged()); assertEquals(ok, svc.decide(c.as(c.reviewer()), id, "APPROVE", "approval:5", true));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.decide(c.as(c.reviewer()), id, "REJECT", "approval:6", false));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.export(principal(c.tenant(), c.officer(), false), id), "export needs recent multi-factor authentication");
        var out = svc.export(c.as(c.officer()), id);
        assertEquals(1, out.exports()); assertEquals(s.figures(), out.figures(), "the export is exactly the reviewed snapshot");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.export(c.as(c.analyst()), id));
        Ctx b = ctx();
        assertThrows(FoundationExceptions.Missing.class, () -> svc.detail(b.as(b.analyst()), id));
        assertTrue(svc.list(b.as(b.analyst())).isEmpty());
        assertEquals(2, svc.list(c.as(c.analyst())).size());
    }
}

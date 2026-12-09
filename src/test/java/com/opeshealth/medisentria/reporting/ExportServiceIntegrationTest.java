package com.opeshealth.medisentria.reporting;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.programmes.ImmunisationService;
import com.opeshealth.medisentria.programmes.MalariaService;
import com.opeshealth.medisentria.reporting.ExportService.*;
import com.opeshealth.medisentria.surveillance.SurveillanceService;
import com.opeshealth.medisentria.surveillance.SurveillanceService.PolicyCommand;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** CORE-18-T01..T03 against PostgreSQL with the labelled TEST route. Synthetic data only. */
class ExportServiceIntegrationTest extends FoundationTestBase {
    @Autowired ExportService svc;
    @Autowired SurveillanceService surveillance;
    @Autowired MalariaService malaria;
    @Autowired ImmunisationService immunisation;

    private record Ctx(UUID tenant, String analyst, String reviewer) { Principal as(String who) { return principal(tenant, who); } }
    private Ctx ctx() {
        UUID t = UUID.randomUUID();
        Ctx c = new Ctx(t, subject("ana"), subject("rev"));
        grant(t, c.analyst(), "analyst", "report_export"); grant(t, c.reviewer(), "report_reviewer", "report_export");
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
    private ExportView approved(Ctx c, UUID id, String recipient) { svc.create(c.as(c.analyst()), id, "AGGREGATE", "2026-11", recipient, false); return svc.decide(c.as(c.reviewer()), id, "APPROVE", "approval:exp"); }

    @Test void snapshotApprovalSendAndReceiptAreSeparateSteps() { // CORE-18-T01
        Ctx c = ctx(); configureSources(c); UUID id = UUID.randomUUID();
        var x = svc.create(c.as(c.analyst()), id, "AGGREGATE", "2026-11", "mock:ok", false);
        assertEquals("DRAFT", x.state()); assertEquals(1, x.revision()); assertEquals(64, x.definitionHash().length()); assertEquals(Indicators.KEYS.size(), x.figures().size());
        assertEquals(0L, x.figures().stream().filter(f -> f.key().equals("IMMUNISATION_PEOPLE")).findFirst().get().value(), "a configured source with nothing recorded is a real zero");
        assertEquals(x, svc.create(c.as(c.analyst()), id, "AGGREGATE", "2026-11", "mock:ok", false), "replay changes nothing");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.send(c.as(c.analyst()), id, UUID.randomUUID()), "an unapproved export cannot be sent");
        assertEquals(1, denials(c.tenant(), "NOT_APPROVED_FOR_SENDING"));
        assertEquals("APPROVED", svc.decide(c.as(c.reviewer()), id, "APPROVE", "approval:1").state());
        UUID attempt = UUID.randomUUID();
        var sent = svc.send(c.as(c.analyst()), id, attempt);
        assertEquals("SENT", sent.state(), "an accepted transfer is only sent"); assertEquals(sent, svc.send(c.as(c.analyst()), id, attempt), "the same attempt is not sent twice");
        assertEquals(1, svc.send(c.as(c.analyst()), id, UUID.randomUUID()).attempts(), "a sent export is not sent again");
        assertEquals("RECONCILED", svc.reconcile(c.as(c.analyst()), id, "receipt:ministry-1").state());
        var rep = svc.report(c.as(c.reviewer()));
        assertEquals(1, rep.reconciled()); assertEquals(1L, rep.byRecipient().get("mock:ok"));
    }

    @Test void patientLevelRequestsMissingFiguresRevisionsAndFailuresAreHandledSafely() { // CORE-18-T02
        Ctx c = ctx(); UUID id = UUID.randomUUID();
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.create(c.as(c.analyst()), UUID.randomUUID(), "PATIENT", "2026-11", "mock:ok", false), "no patient-level export");
        assertEquals(1, denials(c.tenant(), "PATIENT_LEVEL_EXPORT_NOT_ALLOWED"));
        var x = svc.create(c.as(c.analyst()), id, "AGGREGATE", "2026-11", "mock:ok", false);
        assertTrue(x.figures().stream().allMatch(f -> f.value() == null && f.status().equals("NOT_CONFIGURED")), "nothing configured: every figure is missing, none is zero");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.create(c.as(c.analyst()), UUID.randomUUID(), "AGGREGATE", "2026-11", "mock:ok", false), "the same period needs an explicit revision");
        assertEquals(1, denials(c.tenant(), "REVISION_REQUIRED_FOR_EXISTING_PERIOD"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.create(c.as(c.analyst()), UUID.randomUUID(), "AGGREGATE", "2026-10", "mock:ok", true), "nothing to revise");
        String both = subject("both"); grant(c.tenant(), both, "analyst", "report_export"); grant(c.tenant(), both, "report_reviewer", "report_export");
        UUID mine = UUID.randomUUID(); svc.create(c.as(both), mine, "AGGREGATE", "2026-09", "mock:ok", false);
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decide(c.as(both), mine, "APPROVE", "approval:self"));
        assertEquals(1, denials(c.tenant(), "SELF_REVIEW_EXPORT"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decide(principal(c.tenant(), c.reviewer(), false), id, "APPROVE", "approval:nomfa"));
        // A correction is a new revision; the old one can no longer be approved or sent.
        UUID rev = UUID.randomUUID(); var r2 = svc.create(c.as(c.analyst()), rev, "AGGREGATE", "2026-11", "mock:ok", true);
        assertEquals(2, r2.revision()); assertEquals(id, r2.supersedes()); assertTrue(svc.detail(c.as(c.analyst()), id).superseded());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.decide(c.as(c.reviewer()), id, "APPROVE", "approval:old"));
        assertEquals(1, denials(c.tenant(), "REVISION_SUPERSEDED"));
        assertEquals(x.definitionHash(), r2.definitionHash(), "the same definition gives the same hash, so a snapshot can be reproduced");
        assertEquals(1, svc.report(c.as(c.analyst())).supersededRevisions());
        // A failing receiver: failures are recorded, retries are idempotent, nothing is called received.
        UUID bad = UUID.randomUUID(); approved(c, bad, "mock:fail");
        assertEquals("SEND_FAILED", svc.send(c.as(c.analyst()), bad, UUID.randomUUID()).state());
        assertEquals("SEND_FAILED", svc.send(c.as(c.analyst()), bad, UUID.randomUUID()).state());
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.reconcile(c.as(c.analyst()), bad, "receipt:none"), "nothing was sent, so nothing to reconcile");
        assertEquals(1, denials(c.tenant(), "NOTHING_TO_RECONCILE"));
        assertEquals(2, svc.detail(c.as(c.analyst()), bad).attempts());
    }

    @Test void replaysConflictsRolesAndTenantIsolation() { // CORE-18-T03
        Ctx a = ctx(), b = ctx(); UUID id = UUID.randomUUID();
        svc.create(a.as(a.analyst()), id, "AGGREGATE", "2026-11", "mock:ok", false);
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.create(a.as(a.analyst()), id, "AGGREGATE", "2026-10", "mock:ok", false));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.detail(b.as(b.analyst()), id));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.decide(b.as(b.reviewer()), id, "APPROVE", "approval:x"));
        assertTrue(svc.list(b.as(b.analyst())).isEmpty());
        assertThrows(FoundationExceptions.Denied.class, () -> svc.decide(a.as(a.analyst()), id, "APPROVE", "approval:x"), "an analyst does not approve");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.create(a.as(a.reviewer()), UUID.randomUUID(), "AGGREGATE", "2026-08", "mock:ok", false), "a reviewer does not create");
        assertThrows(FoundationExceptions.Denied.class, () -> svc.list(a.as(subject("none"))));
        assertTrue(denials(a.tenant(), "NO_ACTIVE_GRANT") >= 1);
    }
}

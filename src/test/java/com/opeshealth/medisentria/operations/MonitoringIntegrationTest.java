package com.opeshealth.medisentria.operations;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.operations.MonitoringService.*;
import com.opeshealth.medisentria.patients.PatientIdentityService;
import com.opeshealth.medisentria.workforce.HealthWorkerService;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** CORE-21-T01..T03 against PostgreSQL. Services, metrics and change references are synthetic technical references. */
class MonitoringIntegrationTest extends FoundationTestBase {
    @Autowired MonitoringService svc;
    @Autowired PatientIdentityService patients;
    @Autowired HealthWorkerService workers;

    private record Ctx(UUID tenant, String sre, String sre2, String sec) { Principal as(String who) { return principal(tenant, who); } }
    private Ctx ctx() {
        UUID t = UUID.randomUUID();
        Ctx c = new Ctx(t, subject("sre"), subject("sre"), subject("sec"));
        grant(t, c.sre(), "sre", "system_monitoring"); grant(t, c.sre2(), "sre", "system_monitoring");
        grant(t, c.sec(), "security_admin", "system_monitoring");
        return c;
    }
    private IncidentView detect(Ctx c, String service) { return svc.detect(c.as(c.sre()), UUID.randomUUID(), service, "tenant", "SEV2", "metric:availability-5m", 0.999, 0.97); }

    @Test void detectTriageMitigateVerifyAndReview() { // CORE-21-T01
        Ctx c = ctx();
        UUID id = UUID.randomUUID();
        var d = svc.detect(c.as(c.sre()), id, "svc:api-gateway", "tenant", "SEV1", "metric:availability-5m", 0.999, 0.95);
        assertEquals("DETECTED", d.status()); assertEquals(50.0, d.burnRate());
        var t = svc.triage(c.as(c.sre()), id, "MULTI_TENANT", 3, c.sre());
        assertEquals("TRIAGED", t.status()); assertEquals(c.sre(), t.incidentOwner());
        var m = svc.mitigate(c.as(c.sre()), id, "ROLLBACK", "change:rel-2026-12-11");
        assertEquals("MITIGATED", m.status()); assertEquals(c.sre(), m.mitigatedBy());
        var r = svc.verifyRecovery(c.as(c.sre2()), id, "recovery:probe-1", 0.9995);
        assertEquals("RECOVERED", r.status()); assertNotNull(r.minutesToRecover());
        var rv = svc.publishReview(c.as(c.sec()), id, "review:pir-1");
        assertEquals("REVIEWED", rv.status()); assertEquals(5, rv.timeline().size());
        assertEquals(rv, svc.detail(c.as(c.sec()), id));
        assertEquals(1, svc.incidents(c.as(c.sec()), "REVIEWED", "gateway", null, null).size());
        assertEquals(0, svc.incidents(c.as(c.sre()), "DETECTED", null, null, null).size());
        assertEquals(0, svc.incidents(c.as(c.sre()), null, null, LocalDate.now().minusDays(10), LocalDate.now().minusDays(5)).size());
        detect(c, "svc:api-gateway");
        var rep = svc.report(c.as(c.sre()), null, null);
        assertEquals(2, rep.incidents()); assertEquals(1, rep.open()); assertEquals(1, rep.bySeverity().get("SEV1")); assertEquals(1, rep.services().size());
        assertEquals(50.0, rep.services().getFirst().worstBurnRate()); assertNotNull(rep.services().getFirst().meanMinutesToRecover());
        assertTrue(rep.resources().availableProcessors() >= 1); assertNotNull(rep.sourceWatermark());
        assertEquals(4, adminCount("select count(*) from mon_event where tenant_id=?", c.tenant()));
    }

    @Test void noPersonalDataInTelemetryAndTechnicalAdminsCannotBrowseRecords() { // CORE-21-T02
        Ctx c = ctx();
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.detect(c.as(c.sre()), UUID.randomUUID(), "svc:records", "tenant", "SEV2", "metric:patient-lookup-NID1234567", 0.99, 0.5));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.detect(c.as(c.sre()), UUID.randomUUID(), "svc:records", "psn:abcdef1234", "SEV2", "metric:latency", 0.99, 0.5));
        assertEquals(2, denials(c.tenant(), "PERSONAL_DATA_IN_TELEMETRY"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.detect(c.as(c.sre()), UUID.randomUUID(), "svc:a", "tenant", "SEV3", "metric:x", 0.99, 0.995));
        assertEquals(1, denials(c.tenant(), "NO_SLO_BREACH"));
        assertEquals(0, adminCount("select count(*) from mon_incident where tenant_id=?", c.tenant()), "refused telemetry is never stored");
        UUID id = detect(c, "svc:a").incidentId();
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.mitigate(c.as(c.sre()), id, "ROLLBACK", "change:1"));
        assertEquals(1, denials(c.tenant(), "NOT_TRIAGED"));
        svc.triage(c.as(c.sre()), id, "SINGLE_SERVICE", 1, c.sre());
        assertThrows(FoundationExceptions.Denied.class, () -> svc.mitigate(principal(c.tenant(), c.sre(), false), id, "ROLLBACK", "change:1"), "step-up");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.mitigate(c.as(c.sre()), id, "EDIT_DATABASE_ROWS", "change:1"));
        assertEquals(1, denials(c.tenant(), "MITIGATION_NOT_AUTHORISED"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.publishReview(c.as(c.sec()), id, "review:early"));
        assertEquals(1, denials(c.tenant(), "RECOVERY_NOT_VERIFIED"));
        svc.mitigate(c.as(c.sre()), id, "SCALE_OUT", "change:2");
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.verifyRecovery(c.as(c.sre()), id, "recovery:1", 0.9999));
        assertEquals(1, denials(c.tenant(), "VERIFIER_IS_MITIGATOR"));
        assertThrows(FoundationExceptions.Rejected.class, () -> svc.verifyRecovery(c.as(c.sre2()), id, "recovery:1", 0.98));
        assertEquals(1, denials(c.tenant(), "RECOVERY_NOT_DEMONSTRATED"));
        assertEquals("MITIGATED", svc.detail(c.as(c.sec()), id).status(), "every refusal leaves the incident unchanged");
        // Technical administrators hold no clinical or registry purpose: clinical and workforce services deny them.
        assertThrows(FoundationExceptions.Denied.class, () -> patients.list(c.as(c.sre()), null, null, null, null, null));
        assertThrows(FoundationExceptions.Denied.class, () -> workers.workers(c.as(c.sec()), null, null));
    }

    @Test void replaysConflictsRolesAndTenantIsolation() { // CORE-21-T03
        Ctx a = ctx(), b = ctx();
        UUID id = UUID.randomUUID();
        var d = svc.detect(a.as(a.sre()), id, "svc:x", "tenant", "SEV3", "metric:m", 0.99, 0.9);
        assertEquals(d, svc.detect(a.as(a.sre()), id, "svc:x", "tenant", "SEV3", "metric:m", 0.99, 0.9), "replay returns the stored record");
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.detect(a.as(a.sre()), id, "svc:x", "tenant", "SEV1", "metric:m", 0.99, 0.9));
        var t = svc.triage(a.as(a.sre()), id, "SINGLE_TENANT", 1, a.sre());
        assertEquals(t, svc.triage(a.as(a.sre()), id, "SINGLE_TENANT", 1, a.sre()));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.triage(a.as(a.sre()), id, "PLATFORM", 1, a.sre()));
        var m = svc.mitigate(a.as(a.sre()), id, "RESTART", "change:r");
        assertEquals(m, svc.mitigate(a.as(a.sre()), id, "RESTART", "change:r"));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.mitigate(a.as(a.sre()), id, "FAILOVER", "change:r"));
        var r = svc.verifyRecovery(a.as(a.sre2()), id, "recovery:r", 0.995);
        assertEquals(r, svc.verifyRecovery(a.as(a.sre2()), id, "recovery:r", 0.995));
        var rv = svc.publishReview(a.as(a.sec()), id, "review:r");
        assertEquals(rv, svc.publishReview(a.as(a.sec()), id, "review:r"));
        assertThrows(FoundationExceptions.Conflict.class, () -> svc.publishReview(a.as(a.sec()), id, "review:other"));
        assertEquals(4, adminCount("select count(*) from mon_event where tenant_id=?", a.tenant()), "replays add no events");
        // Roles.
        assertThrows(FoundationExceptions.Denied.class, () -> svc.detect(a.as(a.sec()), UUID.randomUUID(), "svc:y", "tenant", "SEV3", "metric:m", 0.99, 0.9));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.publishReview(a.as(a.sre()), id, "review:r"));
        assertThrows(FoundationExceptions.Denied.class, () -> svc.incidents(a.as(subject("none")), null, null, null, null));
        assertTrue(denials(a.tenant(), "NO_ACTIVE_GRANT") >= 1);
        assertThrows(IllegalArgumentException.class, () -> svc.incidents(a.as(a.sre()), "UNKNOWN", null, null, null));
        // Tenant isolation.
        assertThrows(FoundationExceptions.Missing.class, () -> svc.detail(b.as(b.sre()), id));
        assertThrows(FoundationExceptions.Missing.class, () -> svc.triage(b.as(b.sre()), id, "PLATFORM", 1, b.sre()));
        assertTrue(svc.incidents(b.as(b.sec()), null, null, null, null).isEmpty());
        var empty = svc.report(b.as(b.sec()), null, null);
        assertEquals(0, empty.incidents()); assertNull(empty.sourceWatermark(), "nothing recorded: no watermark rather than a zero time");
    }
}

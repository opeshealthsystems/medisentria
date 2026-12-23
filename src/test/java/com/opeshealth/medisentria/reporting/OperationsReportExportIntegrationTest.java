package com.opeshealth.medisentria.reporting;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.logistics.ColdChainService;
import com.opeshealth.medisentria.surveillance.*;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

/** Governed CSV export of the surveillance, emergency, cold chain and facility reports. Synthetic data only. */
class OperationsReportExportIntegrationTest extends FoundationTestBase {
    @Autowired ApplicationContext context;
    @Autowired ReportExporter exporter;
    @Autowired SurveillanceService surveillance;
    @Autowired EpisodeService episodes;
    @Autowired LaboratoryService laboratory;
    @Autowired OutbreakService alerts;
    @Autowired OutbreakResponseService outbreaks;
    @Autowired VaccineSafetyService vaccineSafety;
    @Autowired ContactTracingService contacts;
    @Autowired EmergencyCoordinationService emergencies;
    @Autowired ColdChainService coldChain;
    @Autowired GovernmentReportingService government;
    @Autowired PerformanceService performance;

    private String exportIsAuditedScopedAndRoleChecked(String name, String purpose, String role, Function<Principal, Object> report) {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        String reader = subject("reader"), other = subject("other"), outsider = subject("none"), wrongRole = subject("wrong");
        grant(a, reader, role, purpose); grant(b, other, role, purpose); grant(a, wrongRole, "auditor", purpose);
        var r = exporter.csv(principal(a, reader), name, purpose, "recipient:synthetic", () -> report.apply(principal(a, reader)));
        String csv = new String(r.getBody(), StandardCharsets.UTF_8);
        assertTrue(csv.startsWith("field,value\n"), name);
        for (String part : new String[] { "\"about.recipient\",\"recipient:synthetic\"", "about.scope", "about.definitionVersion", "about.dataAsOf", "about.period" }) assertTrue(csv.contains(part), name + " says " + part);
        assertEquals(1, adminCount("select count(*) from audit_event where tenant_id=? and action='REPORT_EXPORT_RECIPIENT' and resource_ref='recipient:synthetic' and reason_code=? and actor=?", a, name.toUpperCase(java.util.Locale.ROOT), reader));
        assertThrows(com.opeshealth.medisentria.foundation.FoundationExceptions.Rejected.class, () -> exporter.csv(principal(a, reader), name, purpose, () -> report.apply(principal(a, reader))), name + ": a file for nobody in particular is refused");
        assertEquals(1, adminCount("select count(*) from audit_event where tenant_id=? and action='REPORT_EXPORT' and decision='ALLOW'", a), name + ": the refused file is not recorded as exported");
        assertEquals(1, adminCount("select count(*) from audit_event where tenant_id=? and action='REPORT_EXPORT' and decision='ALLOW' and resource_ref=? and actor=?", a, name, reader));
        exporter.csv(principal(b, other), name, purpose, "recipient:synthetic", () -> report.apply(principal(b, other)));
        assertEquals(0, adminCount("select count(*) from audit_event where tenant_id=? and action='REPORT_EXPORT' and actor=?", a, other), name + ": another tenant's export never lands in this tenant");
        for (String who : new String[] { outsider, wrongRole }) {
            assertThrows(RuntimeException.class, () -> exporter.csv(principal(a, who), name, purpose, "recipient:synthetic", () -> report.apply(principal(a, who))), name + ": denied without a report role");
            assertEquals(0, adminCount("select count(*) from audit_event where tenant_id=? and action='REPORT_EXPORT' and actor=?", a, who));
        }
        return csv;
    }

    @Test void surveillanceExports() {
        exportIsAuditedScopedAndRoleChecked("surveillance-report", "disease_surveillance", "surveillance_officer", surveillance::report);
        exportIsAuditedScopedAndRoleChecked("surveillance-episode-report", "disease_surveillance", "surveillance_officer", episodes::report);
        exportIsAuditedScopedAndRoleChecked("laboratory-report", "laboratory_surveillance", "lab_verifier", p -> laboratory.report(p, "2026-01"));
        exportIsAuditedScopedAndRoleChecked("alerts-report", "outbreak_detection", "epidemiologist", alerts::report);
        exportIsAuditedScopedAndRoleChecked("outbreaks-report", "outbreak_response", "incident_commander", outbreaks::report);
        exportIsAuditedScopedAndRoleChecked("vaccine-safety-report", "vaccine_safety", "government_reviewer", vaccineSafety::report);
    }

    @Test void contactsExportUsesThePublishableFigures() {
        String csv = exportIsAuditedScopedAndRoleChecked("contacts-report", "contact_tracing", "incident_commander", contacts::publishedReport);
        assertTrue(csv.contains("threshold"), "the small-count threshold travels with the file");
        assertFalse(csv.contains("\"contacts\""), "the unsuppressed report fields are not exported");
    }

    @Test void emergencyColdChainAndFacilityExports() {
        exportIsAuditedScopedAndRoleChecked("emergencies-report", "emergency_coordination", "emergency_coordinator", emergencies::report);
        exportIsAuditedScopedAndRoleChecked("cold-chain-report", "cold_chain_monitoring", "cold_chain_officer", coldChain::report);
        exportIsAuditedScopedAndRoleChecked("facility-reporting-report", "government_reporting", "reporting_officer", government::summary);
        exportIsAuditedScopedAndRoleChecked("facility-performance-report", "facility_performance", "analyst", p -> performance.report(p, "2026-01"));
    }

    /** Every new endpoint is mapped, goes through the report's own gate, and writes no audit event when refused. */
    @Test void exportEndpointsRefuseWithoutAGrant() throws Exception {
        List<String> endpoints = List.of("surveillance.SurveillanceController#exportReport", "surveillance.SurveillanceController#exportEpisodeReport",
            "surveillance.LaboratoryController#exportReport", "surveillance.OutbreakController#exportReport", "surveillance.OutbreakResponseController#exportReport",
            "surveillance.VaccineSafetyController#exportReport", "surveillance.ContactTracingController#exportReport", "surveillance.EmergencyCoordinationController#exportReport",
            "logistics.ColdChainController#exportReport", "reporting.GovernmentReportingController#exportReport", "reporting.PerformanceController#exportReport");
        UUID tenant = UUID.randomUUID();
        for (String endpoint : endpoints) {
            String[] at = endpoint.split("#");
            Class<?> type = Class.forName("com.opeshealth.medisentria." + at[0]);
            Method m = java.util.Arrays.stream(type.getDeclaredMethods()).filter(x -> x.getName().equals(at[1])).findFirst().orElseThrow();
            assertNotNull(type.getAnnotation(RequestMapping.class), endpoint);
            assertTrue(m.getAnnotation(GetMapping.class).value()[0].endsWith("report/export"), endpoint);
            String who = subject("nogrant");
            Jwt jwt = Jwt.withTokenValue("t").header("alg", "none").subject(who).claim("tenant_id", tenant.toString()).claim("facility_id", FACILITY.toString()).claim("amr", List.of("mfa")).build();
            Object[] args = new Object[m.getParameterCount()];
            args[0] = jwt;
            if (args.length > 1 && m.getParameters()[1].getName().equals("period")) args[1] = "2026-01";
            m.setAccessible(true);
            var refused = assertThrows(java.lang.reflect.InvocationTargetException.class, () -> m.invoke(context.getBean(type), args), endpoint);
            assertTrue(refused.getCause().getClass().getName().contains("medisentria.foundation"), endpoint + ": " + refused.getCause());
            assertEquals(0, adminCount("select count(*) from audit_event where tenant_id=? and action='REPORT_EXPORT' and actor=?", tenant, who), endpoint);
        }
    }
}

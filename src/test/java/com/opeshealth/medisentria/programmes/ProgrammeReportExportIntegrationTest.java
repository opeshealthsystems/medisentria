package com.opeshealth.medisentria.programmes;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.medisentria.foundation.FoundationTestBase;
import com.opeshealth.medisentria.reporting.ReportExporter;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;

/** Governed CSV export of the immunisation and vaccination campaign reports. Synthetic data only. */
class ProgrammeReportExportIntegrationTest extends FoundationTestBase {
    @Autowired ReportExporter exporter;
    @Autowired ImmunisationService immunisation;
    @Autowired VaccinationCampaignService vaccination;

    private void exportIsAuditedScopedAndRoleChecked(String name, String purpose, String role, Function<com.opeshealth.medisentria.foundation.Principal, Object> report) {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        String reader = subject("reader"), other = subject("other"), outsider = subject("none"), wrongRole = subject("wrong");
        grant(a, reader, role, purpose); grant(b, other, role, purpose); grant(a, wrongRole, "auditor", purpose);
        ResponseEntity<byte[]> r = exporter.csv(principal(a, reader), name, purpose, "recipient:synthetic", () -> report.apply(principal(a, reader)));
        assertFalse(new String(r.getBody(), StandardCharsets.UTF_8).isBlank(), name + ": the CSV has content");
        assertEquals(1, adminCount("select count(*) from audit_event where tenant_id=? and action='REPORT_EXPORT' and decision='ALLOW' and resource_ref=? and actor=?", a, name, reader));
        exporter.csv(principal(b, other), name, purpose, "recipient:synthetic", () -> report.apply(principal(b, other)));
        assertEquals(0, adminCount("select count(*) from audit_event where tenant_id=? and action='REPORT_EXPORT' and actor=?", a, other), name + ": another tenant's export never lands in this tenant");
        for (String who : new String[] { outsider, wrongRole }) {
            assertThrows(RuntimeException.class, () -> exporter.csv(principal(a, who), name, purpose, "recipient:synthetic", () -> report.apply(principal(a, who))), name + ": denied without a report role");
            assertEquals(0, adminCount("select count(*) from audit_event where tenant_id=? and action='REPORT_EXPORT' and actor=?", a, who));
        }
    }

    @Test void immunisationReportExport() { exportIsAuditedScopedAndRoleChecked("immunisation-report", "immunisation_programme", "epi_officer", immunisation::report); }
    @Test void vaccinationCampaignReportExport() { exportIsAuditedScopedAndRoleChecked("vaccination-campaigns-report", "vaccination_campaigns", "report_reviewer", vaccination::report); }
}

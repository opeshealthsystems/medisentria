package com.opeshealth.medisentria.reporting;

import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import java.util.function.Supplier;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Governed export of a module report. The report is produced by the module service in the same transaction
 * (gate, scope and suppression apply), then a distinct REPORT_EXPORT audit event is appended before any bytes are returned.
 * If the audit append fails, the export fails (fail closed). The master pages ask for approval only for disclosure of
 * row-level data; these exports are aggregate, already-suppressed reports, so no extra approval step is applied.
 */
@Component
public class ReportExporter {
    private final AuditService audit;
    public ReportExporter(AuditService audit) { this.audit = audit; }

    /** Makes a figure that has left the system traceable: which report, when, for which organisation. Never who asked: that stays in the audit record. */
    static java.util.Map<String, String> about(Principal p, String name) {
        var profile = com.opeshealth.medisentria.foundation.settings.CountryProfile.current();
        var about = new java.util.LinkedHashMap<String, String>();
        about.put("report", name);
        about.put("generatedAt", java.time.ZonedDateTime.now(java.time.ZoneId.of(profile.timezone())).truncatedTo(java.time.temporal.ChronoUnit.SECONDS).toOffsetDateTime().toString());
        about.put("timeZone", profile.timezone());
        about.put("organisation", p.scope().tenantId().toString());
        about.put("covers", "The position when generated. All dates, unless a period field is present below.");
        return about;
    }

    @Transactional
    public ResponseEntity<byte[]> csv(Principal p, String name, String purpose, Supplier<?> report) {
        Object r = report.get();
        ResponseEntity<byte[]> out = ReportCsv.response(name, r, about(p, name));
        audit.record(p, "REPORT_EXPORT", "report_export", name, purpose, "CSV");
        return out;
    }
}

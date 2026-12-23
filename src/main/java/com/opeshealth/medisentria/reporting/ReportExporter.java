package com.opeshealth.medisentria.reporting;

import com.opeshealth.medisentria.foundation.Check;
import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import com.opeshealth.medisentria.foundation.settings.CountryProfile;
import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerMapping;

/**
 * Governed export of a module report. The report is produced by the module service in the same transaction
 * (gate, scope and suppression apply), then a distinct REPORT_EXPORT audit event is appended before any bytes are returned.
 * If the audit append fails, the export fails (fail closed). The master pages ask for approval only for disclosure of
 * row-level data (see DataExportService); these exports are aggregate, already-suppressed reports, so no extra approval step is applied.
 * The person must name who will receive the file: a reference, sent in a header so it stays out of addresses and access logs, written in the file and in the audit trail.
 */
@Component
public class ReportExporter {
    public static final String RECIPIENT = "X-Export-Recipient";
    private static final Set<String> PERIOD = Set.of("from", "to", "period", "periodStart", "periodEnd", "year", "asOf");

    private final AuditService audit;
    private final ReportBasis basis;
    public ReportExporter(AuditService audit, ReportBasis basis) { this.audit = audit; this.basis = basis; }

    static String local(Instant at) { return at.atZone(ZoneId.of(CountryProfile.current().timezone())).truncatedTo(ChronoUnit.SECONDS).toOffsetDateTime().toString(); }

    /** Makes a file that has left the system traceable: which report, for whom, over what, by which rules, when. Never who asked: that stays in the audit record. */
    public Map<String, String> about(Principal p, String name, String recipient, Map<String, String> period) {
        String now = local(Instant.now());
        Map<String, String> about = new LinkedHashMap<>();
        about.put("report", name);
        about.put("recipient", recipient);
        about.put("generatedAt", now);
        about.put("timeZone", CountryProfile.current().timezone());
        about.put("organisation", p.scope().tenantId().toString());
        about.putAll(basis.of(p, name));
        about.put("dataAsOf", now);
        period.forEach((k, v) -> about.put(k.equals("period") ? "period" : "period." + k, v));
        return about;
    }

    /** The file's opening lines for a table that is not in the "field,value" form. */
    public static String heading(Map<String, String> about) {
        StringBuilder b = new StringBuilder();
        about.forEach((k, v) -> b.append("# ").append(k).append(": ").append(v.replaceAll("[\\r\\n]+", " ")).append('\n'));
        return b.toString();
    }

    @Transactional
    public ResponseEntity<byte[]> csv(Principal p, String name, String purpose, Supplier<?> report) { return csv(p, name, purpose, requested(), report); }
    @Transactional
    public ResponseEntity<byte[]> csv(Principal p, String name, String purpose, String recipient, Supplier<?> report) {
        Object r = report.get(); // first, so someone without the report's permission is refused for that and nothing else
        recipient(p, name, purpose, recipient);
        ResponseEntity<byte[]> out = ReportCsv.response(name, r, about(p, name, recipient, period()));
        record(p, name, purpose, recipient);
        return out;
    }

    /** For a service that writes its own table (and its own audit event): the same opening lines, the same recipient and export events. */
    @Transactional
    public ResponseEntity<byte[]> text(Principal p, String name, String purpose, Supplier<String> table) { return text(p, name, purpose, requested(), table); }
    @Transactional
    public ResponseEntity<byte[]> text(Principal p, String name, String purpose, String recipient, Supplier<String> table) {
        String content = table.get();
        recipient(p, name, purpose, recipient);
        ResponseEntity<byte[]> out = ReportCsv.file(name, heading(about(p, name, recipient, period())) + content);
        record(p, name, purpose, recipient);
        return out;
    }

    private void record(Principal p, String name, String purpose, String recipient) {
        audit.record(p, "REPORT_EXPORT", "report_export", name, purpose, "CSV");
        recordRecipient(p, name, purpose, recipient);
    }
    /** Who a file was drawn up for, beside the export event of the same request. */
    public void recordRecipient(Principal p, String name, String purpose, String recipient) { audit.record(p, "REPORT_EXPORT_RECIPIENT", "export_recipient", recipient, purpose, name.toUpperCase(Locale.ROOT)); }

    private void recipient(Principal p, String name, String purpose, String recipient) {
        if (recipient != null && Check.REF.matcher(recipient).matches()) return;
        audit.recordDenial(p, "REPORT_EXPORT", "report_export", name, purpose, "EXPORT_RECIPIENT_REQUIRED");
        throw new FoundationExceptions.Rejected("EXPORT_RECIPIENT_REQUIRED");
    }

    private static ServletRequestAttributes request() { return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes a ? a : null; }
    private static String requested() { return request() == null ? null : request().getRequest().getHeader(RECIPIENT); }

    /** The period the report was asked for: only parameters the called endpoint declares, so a file never claims a limit that was ignored. */
    static Map<String, String> period() {
        Map<String, String> out = new LinkedHashMap<>();
        boolean offers = false;
        var a = request();
        if (a != null && a.getRequest().getAttribute(HandlerMapping.BEST_MATCHING_HANDLER_ATTRIBUTE) instanceof HandlerMethod h) {
            for (var parameter : h.getMethod().getParameters()) {
                if (!PERIOD.contains(parameter.getName())) continue;
                offers = true;
                String v = a.getRequest().getParameter(parameter.getName());
                if (v != null && !v.isBlank()) out.put(parameter.getName(), v);
            }
        }
        if (out.isEmpty()) out.put("period", offers ? "None chosen: the period the report uses by itself" : "All dates");
        return out;
    }
}

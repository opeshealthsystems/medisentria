package com.opeshealth.medisentria.reporting;

import org.springframework.http.ResponseEntity;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.reporting.ExportService.*;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/reports/exports")
class ExportController {
    record CreateBody(UUID exportId, String level, String period, String recipientRef, boolean revision) {}
    record DecideBody(String decision, String approvalRef) {}
    record AttemptBody(UUID attemptId) {}
    record ReceiptBody(String receiptRef) {}
    private final ExportService service;
    ExportController(ExportService service) { this.service = service; }

    @PostMapping ExportView create(@AuthenticationPrincipal Jwt jwt, @RequestBody CreateBody b) { return service.create(Principal.from(jwt), b.exportId(), b.level(), b.period(), b.recipientRef(), b.revision()); }
    @GetMapping ResponseEntity<List<ExportView>> list(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.listPage(Principal.from(jwt), cursor, limit).response(); }
    @GetMapping("/{id}") ExportView detail(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.detail(Principal.from(jwt), id); }
    @PostMapping("/{id}/decision") ExportView decide(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody DecideBody b) { return service.decide(Principal.from(jwt), id, b.decision(), b.approvalRef()); }
    @PostMapping("/{id}/dispatch") ExportView send(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody AttemptBody b) { return service.send(Principal.from(jwt), id, b.attemptId()); }
    @PostMapping("/{id}/reconciliation") ExportView reconcile(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ReceiptBody b) { return service.reconcile(Principal.from(jwt), id, b.receiptRef()); }
    @GetMapping("/report") Report report(@AuthenticationPrincipal Jwt jwt) { return service.report(Principal.from(jwt)); }
    @GetMapping("/report/export") org.springframework.http.ResponseEntity<byte[]> exportReport(@AuthenticationPrincipal Jwt jwt) {
        return exporter.csv(Principal.from(jwt), "report-exports-report", "report_export", () -> service.report(Principal.from(jwt)));
    }
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.medisentria.reporting.ReportExporter exporter;
}

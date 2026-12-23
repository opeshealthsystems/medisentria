package com.opeshealth.medisentria.reporting;

import org.springframework.http.ResponseEntity;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.reporting.PerformanceService.*;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

/** Typed commands only; scope from the verified token. */
@RestController
@RequestMapping("/api/v1/reports/performance")
class PerformanceController {
    record RegisterBody(UUID obligationId, UUID facilityRef, String period, int expectedCount, Instant dueAt) {}
    record ReceiveBody(UUID receiptId, String reportRef, int reportedCases, String quality, boolean zeroConfirmed, Integer statedRecords, Integer receivedRecords) {
        ReceiptCommand command() { return new ReceiptCommand(reportRef, reportedCases, quality, zeroConfirmed, statedRecords, receivedRecords); }
    }
    record ReviseBody(UUID revisionId, String reportRef, int reportedCases, String quality, boolean zeroConfirmed, Integer statedRecords, Integer receivedRecords, String reasonCode) {}
    record TaskBody(UUID taskId, String reasonCode, String assignedTo) {}
    record CompleteBody(String evidenceRef, String explanation) {}
    record VerifyBody(boolean accept) {}

    record DecisionBody(String decision, String approvalRef) {}
    record OpenBody(String period) {}

    private final PerformanceService service;
    private final ReportingCalendarService calendar;
    PerformanceController(PerformanceService service, ReportingCalendarService calendar) { this.service = service; this.calendar = calendar; }

    @GetMapping("/calendar") List<ReportingCalendarService.RuleView> calendar(@AuthenticationPrincipal Jwt jwt) { return calendar.rules(Principal.from(jwt)); }
    @PostMapping("/calendar") ReportingCalendarService.RuleView propose(@AuthenticationPrincipal Jwt jwt, @RequestBody ReportingCalendarService.RuleCommand b) { return calendar.propose(Principal.from(jwt), b); }
    @PostMapping("/calendar/{id}/decision") ReportingCalendarService.RuleView decide(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody DecisionBody b) { return calendar.decide(Principal.from(jwt), id, b.decision(), b.approvalRef()); }
    @PostMapping("/calendar/openings") ReportingCalendarService.Opening open(@AuthenticationPrincipal Jwt jwt, @RequestBody OpenBody b) { return calendar.open(Principal.from(jwt), b.period()); }

    @GetMapping("/eligible-facilities") List<Facility> facilities(@AuthenticationPrincipal Jwt jwt) { return service.eligibleFacilities(Principal.from(jwt)); }
    @PostMapping("/obligations") ObligationView register(@AuthenticationPrincipal Jwt jwt, @RequestBody RegisterBody b) { return service.register(Principal.from(jwt), b.obligationId(), b.facilityRef(), b.period(), b.expectedCount(), b.dueAt()); }
    @GetMapping("/obligations") ResponseEntity<List<ObligationView>> list(@AuthenticationPrincipal Jwt jwt, com.opeshealth.medisentria.foundation.ListFilter filter, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.listPage(Principal.from(jwt), filter, cursor, limit).response(); }
    @GetMapping("/obligations/{id}") ObligationView detail(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.detail(Principal.from(jwt), id); }
    @PostMapping("/obligations/{id}/receipts") ObligationView receive(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ReceiveBody b) { return service.receive(Principal.from(jwt), b.receiptId(), id, b.command()); }
    @PostMapping("/receipts/{id}/revisions") ObligationView revise(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ReviseBody b) { return service.revise(Principal.from(jwt), id, b.revisionId(), new ReceiptCommand(b.reportRef(), b.reportedCases(), b.quality(), b.zeroConfirmed(), b.statedRecords(), b.receivedRecords()), b.reasonCode()); }
    @PostMapping("/obligations/{id}/tasks") ObligationView task(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody TaskBody b) { return service.assignTask(Principal.from(jwt), b.taskId(), id, b.reasonCode(), b.assignedTo()); }
    @PostMapping("/tasks/{id}/completion") ObligationView complete(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody CompleteBody b) { return service.completeTask(Principal.from(jwt), id, b.evidenceRef(), b.explanation()); }
    @PostMapping("/tasks/{id}/verification") ObligationView verify(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody VerifyBody b) { return service.verifyTask(Principal.from(jwt), id, b.accept()); }
    @GetMapping("/report") Report report(@AuthenticationPrincipal Jwt jwt, @RequestParam String period, @RequestParam(required = false) String periodEnd) { return service.report(Principal.from(jwt), period, periodEnd); }
    /** The figures of the last twelve months (or the given months) and the facilities furthest behind, counted in the database. */
    @GetMapping("/overview") Overview overview(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String period, @RequestParam(required = false) String periodEnd) { return service.overview(Principal.from(jwt), period, periodEnd); }
    /** Governed aggregate CSV of the same report: gate and scope apply, then a REPORT_EXPORT audit event is appended (fail closed). */
    @GetMapping("/report/export") org.springframework.http.ResponseEntity<byte[]> exportReport(@AuthenticationPrincipal Jwt jwt, @RequestParam String period, @RequestParam(required = false) String periodEnd) { return exporter.csv(Principal.from(jwt), "facility-performance-report", "facility_performance", () -> service.report(Principal.from(jwt), period, periodEnd)); }
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.medisentria.reporting.ReportExporter exporter;
}

package com.opeshealth.medisentria.operations;

import org.springframework.http.ResponseEntity;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.operations.MonitoringService.*;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/operations/monitoring")
class MonitoringController {
    record DetectBody(UUID incidentId, String serviceRef, String tenantScope, String severity, String metricRef, Double sloTarget, Double observedValue) {}
    record TriageBody(String blastRadius, Integer affectedServices, String incidentOwner) {}
    record MitigateBody(String mitigation, String changeRef) {}
    record RecoveryBody(String recoveryRef, Double measuredValue) {}
    record ReviewBody(String reviewRef) {}
    private final MonitoringService service;
    MonitoringController(MonitoringService service) { this.service = service; }

    @PostMapping("/incidents") IncidentView detect(@AuthenticationPrincipal Jwt jwt, @RequestBody DetectBody b) { return service.detect(Principal.from(jwt), b.incidentId(), b.serviceRef(), b.tenantScope(), b.severity(), b.metricRef(), b.sloTarget(), b.observedValue()); }
    @GetMapping("/incidents") ResponseEntity<List<IncidentView>> incidents(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String status, @RequestParam(required = false) String search,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate periodStart, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate periodEnd,
        @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) {
        return service.incidentsPage(Principal.from(jwt), status, search, periodStart, periodEnd, cursor, limit).response();
    }
    @GetMapping("/incidents/{id}") IncidentView detail(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.detail(Principal.from(jwt), id); }
    @PostMapping("/incidents/{id}/triage") IncidentView triage(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody TriageBody b) { return service.triage(Principal.from(jwt), id, b.blastRadius(), b.affectedServices(), b.incidentOwner()); }
    @PostMapping("/incidents/{id}/mitigation") IncidentView mitigate(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody MitigateBody b) { return service.mitigate(Principal.from(jwt), id, b.mitigation(), b.changeRef()); }
    @PostMapping("/incidents/{id}/recovery") IncidentView recovery(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody RecoveryBody b) { return service.verifyRecovery(Principal.from(jwt), id, b.recoveryRef(), b.measuredValue()); }
    @PostMapping("/incidents/{id}/review") IncidentView review(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ReviewBody b) { return service.publishReview(Principal.from(jwt), id, b.reviewRef()); }
    @GetMapping("/report") Report report(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate periodStart,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate periodEnd) { return service.report(Principal.from(jwt), periodStart, periodEnd); }
    @GetMapping("/report/export") org.springframework.http.ResponseEntity<byte[]> exportReport(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate periodStart,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate periodEnd) {
        return exporter.csv(Principal.from(jwt), "monitoring-report", "system_monitoring", () -> service.report(Principal.from(jwt), periodStart, periodEnd));
    }
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.medisentria.reporting.ReportExporter exporter;
}

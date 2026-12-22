package com.opeshealth.medisentria.surveillance;

import org.springframework.http.ResponseEntity;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.surveillance.VaccineSafetyService.*;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/surveillance/vaccine-safety")
class VaccineSafetyController {
    record SubmitBody(UUID reportId, String reportRef, String patientLink, String exposure, UUID doseId, Instant onsetTime, String eventCode, String seriousness) {}
    record TriageBody(String urgency, String reasonCode) {}
    record AssignBody(String assessor) {}
    record AssessBody(String causality, String reviewRef) {}
    record OutcomeBody(UUID outcomeId, String outcome, String reviewRef) {}
    private final VaccineSafetyService service;
    VaccineSafetyController(VaccineSafetyService service) { this.service = service; }

    @PostMapping("/reports") ReportView submit(@AuthenticationPrincipal Jwt jwt, @RequestBody SubmitBody b) { return service.submit(Principal.from(jwt), b.reportId(), b.reportRef(), b.patientLink(), b.exposure(), b.doseId(), b.onsetTime(), b.eventCode(), b.seriousness()); }
    @GetMapping("/reports") ResponseEntity<List<ReportView>> reports(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.reportsPage(Principal.from(jwt), cursor, limit).response(); }
    @GetMapping("/reports/{id}") ReportView detail(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.detail(Principal.from(jwt), id); }
    @PostMapping("/reports/{id}/triage") ReportView triage(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody TriageBody b) { return service.triage(Principal.from(jwt), id, b.urgency(), b.reasonCode()); }
    @PostMapping("/reports/{id}/assignment") ReportView assign(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody AssignBody b) { return service.assign(Principal.from(jwt), id, b.assessor()); }
    @PostMapping("/reports/{id}/assessment") ReportView assess(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody AssessBody b) { return service.assess(Principal.from(jwt), id, b.causality(), b.reviewRef()); }
    @PostMapping("/reports/{id}/outcomes") ReportView outcome(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody OutcomeBody b) { return service.recordOutcome(Principal.from(jwt), id, b.outcomeId(), b.outcome(), b.reviewRef()); }
    @GetMapping("/report") Report report(@AuthenticationPrincipal Jwt jwt) { return service.report(Principal.from(jwt)); }
    /** Governed aggregate CSV of the same report: gate and scope apply, then a REPORT_EXPORT audit event is appended (fail closed). */
    @GetMapping("/report/export") org.springframework.http.ResponseEntity<byte[]> exportReport(@AuthenticationPrincipal Jwt jwt) { return exporter.csv(Principal.from(jwt), "vaccine-safety-report", "vaccine_safety", () -> service.report(Principal.from(jwt))); }
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.medisentria.reporting.ReportExporter exporter;
}

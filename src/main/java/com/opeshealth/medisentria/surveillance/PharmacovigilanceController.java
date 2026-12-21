package com.opeshealth.medisentria.surveillance;

import org.springframework.http.ResponseEntity;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.surveillance.PharmacovigilanceService.*;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/surveillance/pharmacovigilance")
class PharmacovigilanceController {
    record ProductBody(UUID productId, String productRef, String medicineCode, String batchRef) {}
    record SubmitBody(UUID reportId, String reportRef, String reportType, String patientLink, String productRef, String medicineCode, String reactionCode, String defectCode, Instant exposureStart, Instant onsetTime, String seriousness) {}
    record TriageBody(String urgency, String reasonCode) {}
    record AssignBody(String assessor) {}
    record AssessBody(String finding, String reviewRef) {}
    record OutcomeBody(UUID outcomeId, String outcome, String reviewRef) {}
    record ThresholdBody(UUID thresholdId, String medicineCode, String reactionCode, int windowDays, int minPatients, String versionLabel) {}
    record DecisionBody(String decision, String approvalRef) {}
    record EvaluateBody(UUID evaluationId, UUID thresholdId, LocalDate asOf) {}
    record SignalReviewBody(String decision, String reasonCode) {}
    record SubmissionBody(UUID submissionId, String authorityRef, String contractVersion, String approvalRef) {}
    private final PharmacovigilanceService service;
    PharmacovigilanceController(PharmacovigilanceService service) { this.service = service; }

    @PostMapping("/products") ProductView registerProduct(@AuthenticationPrincipal Jwt jwt, @RequestBody ProductBody b) { return service.registerProduct(Principal.from(jwt), b.productId(), b.productRef(), b.medicineCode(), b.batchRef()); }
    @GetMapping("/products") ResponseEntity<List<ProductView>> products(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.productsPage(Principal.from(jwt), cursor, limit).response(); }
    @PostMapping("/reports") ReportView submit(@AuthenticationPrincipal Jwt jwt, @RequestBody SubmitBody b) {
        return service.submit(Principal.from(jwt), b.reportId(), b.reportRef(), b.reportType(), b.patientLink(), b.productRef(), b.medicineCode(), b.reactionCode(), b.defectCode(), b.exposureStart(), b.onsetTime(), b.seriousness());
    }
    @GetMapping("/reports") ResponseEntity<List<ReportView>> reports(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.reportsPage(Principal.from(jwt), cursor, limit).response(); }
    @GetMapping("/reports/{id}") ReportView detail(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.detail(Principal.from(jwt), id); }
    @PostMapping("/reports/{id}/triage") ReportView triage(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody TriageBody b) { return service.triage(Principal.from(jwt), id, b.urgency(), b.reasonCode()); }
    @PostMapping("/reports/{id}/assignment") ReportView assign(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody AssignBody b) { return service.assign(Principal.from(jwt), id, b.assessor()); }
    @PostMapping("/reports/{id}/assessment") ReportView assess(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody AssessBody b) { return service.assess(Principal.from(jwt), id, b.finding(), b.reviewRef()); }
    @PostMapping("/reports/{id}/outcomes") ReportView outcome(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody OutcomeBody b) { return service.recordOutcome(Principal.from(jwt), id, b.outcomeId(), b.outcome(), b.reviewRef()); }
    @PostMapping("/thresholds") ThresholdView propose(@AuthenticationPrincipal Jwt jwt, @RequestBody ThresholdBody b) { return service.propose(Principal.from(jwt), b.thresholdId(), b.medicineCode(), b.reactionCode(), b.windowDays(), b.minPatients(), b.versionLabel()); }
    @GetMapping("/thresholds") ResponseEntity<List<ThresholdView>> thresholds(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.thresholdsPage(Principal.from(jwt), cursor, limit).response(); }
    @PostMapping("/thresholds/{id}/decision") ThresholdView decide(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody DecisionBody b) { return service.decide(Principal.from(jwt), id, b.decision(), b.approvalRef()); }
    @PostMapping("/evaluations") EvaluationView evaluate(@AuthenticationPrincipal Jwt jwt, @RequestBody EvaluateBody b) { return service.evaluate(Principal.from(jwt), b.evaluationId(), b.thresholdId(), b.asOf()); }
    @GetMapping("/evaluations") ResponseEntity<List<EvaluationView>> evaluations(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.evaluationsPage(Principal.from(jwt), cursor, limit).response(); }
    @GetMapping("/evaluations/{id}") EvaluationView evaluation(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.evaluationDetail(Principal.from(jwt), id); }
    @PostMapping("/evaluations/{id}/review") EvaluationView reviewSignal(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody SignalReviewBody b) { return service.reviewSignal(Principal.from(jwt), id, b.decision(), b.reasonCode()); }
    @PostMapping("/evaluations/{id}/submission") EvaluationView submission(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody SubmissionBody b) {
        return service.recordSubmission(Principal.from(jwt), id, b.submissionId(), b.authorityRef(), b.contractVersion(), b.approvalRef());
    }
    @GetMapping("/report") Report report(@AuthenticationPrincipal Jwt jwt) { return service.report(Principal.from(jwt)); }
    @GetMapping("/report/export") org.springframework.http.ResponseEntity<byte[]> export(@AuthenticationPrincipal Jwt jwt) { return exporter.csv(Principal.from(jwt), "pharmacovigilance-report", "pharmacovigilance", () -> service.report(Principal.from(jwt))); }
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.medisentria.reporting.ReportExporter exporter;
}

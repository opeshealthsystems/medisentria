package com.opeshealth.medisentria.programmes;

import org.springframework.http.ResponseEntity;
import com.opeshealth.medisentria.foundation.Principal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

/** Typed commands only; scope comes from the verified token. No nutritional classification input exists: it is only computed from approved criteria. */
@RestController
@RequestMapping("/api/v1/programmes/child-health")
class ChildHealthController {
    record CriteriaBody(UUID criteriaId, String versionLabel, List<ChildHealthService.RuleInput> rules) {}
    record DecisionBody(String decision, String approvalRef) {}
    record RegisterBody(ChildHealthService.ChildCommand child, ChildHealthService.IdentityDecision decision) {}
    record VerifyBody(String decision, String reasonCode) {}
    record EvaluateBody(UUID evaluationId) {}
    record ReferralBody(UUID referralId, UUID evaluationId, String referralRef, String assignee, LocalDate dueOn) {}
    record OutcomeBody(String outcome, String reasonCode) {}

    private final ChildHealthService service;
    ChildHealthController(ChildHealthService service) { this.service = service; }

    @PostMapping("/criteria") ChildHealthService.CriteriaView propose(@AuthenticationPrincipal Jwt jwt, @RequestBody CriteriaBody b) { return service.proposeCriteria(Principal.from(jwt), b.criteriaId(), b.versionLabel(), b.rules()); }
    @PostMapping("/criteria/{id}/decision") ChildHealthService.CriteriaView decide(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody DecisionBody b) { return service.decideCriteria(Principal.from(jwt), id, b.decision(), b.approvalRef()); }
    @GetMapping("/criteria") ResponseEntity<List<ChildHealthService.CriteriaView>> criteria(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.criteriaSetsPage(Principal.from(jwt), cursor, limit).response(); }
    @PostMapping("/candidates") List<ChildHealthService.Candidate> candidates(@AuthenticationPrincipal Jwt jwt, @RequestBody ChildHealthService.ChildCommand b) { return service.findCandidates(Principal.from(jwt), b); }
    @PostMapping("/records") ChildHealthService.Registration register(@AuthenticationPrincipal Jwt jwt, @RequestBody RegisterBody b) { return service.register(Principal.from(jwt), b.child(), b.decision()); }
    @GetMapping("/records") ResponseEntity<ChildHealthService.Page> list(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String status, @RequestParam(required = false) LocalDate periodStart,
        @RequestParam(required = false) LocalDate periodEnd, @RequestParam(required = false) String search, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) {
        return service.listPage(Principal.from(jwt), status, periodStart, periodEnd, search, cursor, limit).response(); }
    @GetMapping("/records/{id}") ChildHealthService.RecordView record(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.detail(Principal.from(jwt), id); }
    @PostMapping("/records/{id}/measurements") ChildHealthService.RecordView measure(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ChildHealthService.MeasurementCommand b) { return service.recordMeasurement(Principal.from(jwt), id, b); }
    @PostMapping("/records/{id}/measurements/{measurementId}/verification") ChildHealthService.RecordView verify(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @PathVariable UUID measurementId, @RequestBody VerifyBody b) { return service.verifyMeasurement(Principal.from(jwt), id, measurementId, b.decision(), b.reasonCode()); }
    @PostMapping("/records/{id}/measurements/{measurementId}/evaluation") ChildHealthService.RecordView evaluate(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @PathVariable UUID measurementId, @RequestBody EvaluateBody b) { return service.evaluate(Principal.from(jwt), id, measurementId, b.evaluationId()); }
    @PostMapping("/records/{id}/referrals") ChildHealthService.RecordView refer(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ReferralBody b) { return service.assignReferral(Principal.from(jwt), id, b.referralId(), b.evaluationId(), b.referralRef(), b.assignee(), b.dueOn()); }
    @PostMapping("/records/{id}/referrals/{referralId}/outcome") ChildHealthService.RecordView outcome(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @PathVariable UUID referralId, @RequestBody OutcomeBody b) { return service.recordOutcome(Principal.from(jwt), id, referralId, b.outcome(), b.reasonCode()); }
    @GetMapping("/report") ChildHealthService.Report report(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) LocalDate periodStart, @RequestParam(required = false) LocalDate periodEnd,
        @RequestParam(required = false) String areaCode, @RequestParam(required = false) Integer year) { return service.report(Principal.from(jwt), periodStart, periodEnd, areaCode, year); }
    @GetMapping("/report/export") org.springframework.http.ResponseEntity<byte[]> export(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) LocalDate periodStart, @RequestParam(required = false) LocalDate periodEnd,
        @RequestParam(required = false) String areaCode, @RequestParam(required = false) Integer year) { return exporter.csv(Principal.from(jwt), "child-health-report", "child_health_programme", () -> service.report(Principal.from(jwt), periodStart, periodEnd, areaCode, year)); }
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.medisentria.reporting.ReportExporter exporter;
}

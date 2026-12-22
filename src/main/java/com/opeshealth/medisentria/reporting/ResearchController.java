package com.opeshealth.medisentria.reporting;

import org.springframework.http.ResponseEntity;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.reporting.ResearchService.*;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/analytics/research")
class ResearchController {
    record DecideBody(String decision, String approvalRef) {}
    record RevokeBody(String approvalRef) {}
    record OutputBody(UUID outputId, String level, String period, List<String> variables) {}
    record AttemptBody(UUID attemptId) {}
    record ReceiptBody(String receiptRef) {}
    private final ResearchService service;
    ResearchController(ResearchService service) { this.service = service; }

    @PostMapping RequestView propose(@AuthenticationPrincipal Jwt jwt, @RequestBody ProposeCommand b) { return service.propose(Principal.from(jwt), b); }
    @GetMapping ResponseEntity<List<RequestView>> list(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.listPage(Principal.from(jwt), cursor, limit).response(); }
    @GetMapping("/report") Report report(@AuthenticationPrincipal Jwt jwt) { return service.report(Principal.from(jwt)); }
    @GetMapping("/report/export") org.springframework.http.ResponseEntity<byte[]> exportReport(@AuthenticationPrincipal Jwt jwt) {
        return exporter.csv(Principal.from(jwt), "research-report", "research_evaluation", () -> service.report(Principal.from(jwt)));
    }
    @GetMapping("/evaluations") ResponseEntity<List<EvaluationView>> evaluations(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.evaluationsPage(Principal.from(jwt), cursor, limit).response(); }
    @PostMapping("/evaluations") EvaluationView proposeEvaluation(@AuthenticationPrincipal Jwt jwt, @RequestBody EvaluationCommand b) { return service.proposeEvaluation(Principal.from(jwt), b); }
    @GetMapping("/evaluations/{id}") EvaluationView evaluation(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.evaluationDetail(Principal.from(jwt), id); }
    @PostMapping("/evaluations/{id}/decision") EvaluationView decideEvaluation(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody DecideBody b) { return service.decideEvaluation(Principal.from(jwt), id, b.decision(), b.approvalRef()); }
    @GetMapping("/outputs/{id}") OutputView output(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.outputDetail(Principal.from(jwt), id); }
    @PostMapping("/outputs/{id}/decision") OutputView decideOutput(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody DecideBody b) { return service.decideOutput(Principal.from(jwt), id, b.decision(), b.approvalRef()); }
    @PostMapping("/outputs/{id}/dispatch") OutputView sendOutput(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody AttemptBody b) { return service.sendOutput(Principal.from(jwt), id, b.attemptId()); }
    @PostMapping("/outputs/{id}/reconciliation") OutputView reconcileOutput(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ReceiptBody b) { return service.reconcileOutput(Principal.from(jwt), id, b.receiptRef()); }
    @GetMapping("/{id}") RequestView detail(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.detail(Principal.from(jwt), id); }
    @PostMapping("/{id}/decision") RequestView decide(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody DecideBody b) { return service.decide(Principal.from(jwt), id, b.decision(), b.approvalRef()); }
    @PostMapping("/{id}/revocation") RequestView revoke(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody RevokeBody b) { return service.revoke(Principal.from(jwt), id, b.approvalRef()); }
    @PostMapping("/{id}/outputs") OutputView createOutput(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody OutputBody b) { return service.createOutput(Principal.from(jwt), b.outputId(), id, b.level(), b.period(), b.variables()); }
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.medisentria.reporting.ReportExporter exporter;
}

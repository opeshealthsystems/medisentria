package com.opeshealth.medisentria.surveillance;

import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.surveillance.OutbreakService.*;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/surveillance/alerts")
class OutbreakController {
    record ThresholdBody(UUID thresholdId, String conditionCode, int windowDays, int minCases, int minCompletenessPercent, String versionLabel) {}
    record DecideBody(String decision, String approvalRef) {}
    record EvaluateBody(UUID evaluationId, UUID thresholdId, LocalDate asOf) {}
    record ReviewBody(String decision, String reasonCode) {}
    private final OutbreakService service;
    OutbreakController(OutbreakService service) { this.service = service; }

    @PostMapping("/thresholds") ThresholdView propose(@AuthenticationPrincipal Jwt jwt, @RequestBody ThresholdBody b) { return service.propose(Principal.from(jwt), b.thresholdId(), b.conditionCode(), b.windowDays(), b.minCases(), b.minCompletenessPercent(), b.versionLabel()); }
    @GetMapping("/thresholds") List<ThresholdView> thresholds(@AuthenticationPrincipal Jwt jwt) { return service.thresholds(Principal.from(jwt)); }
    @PostMapping("/thresholds/{id}/decision") ThresholdView decide(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody DecideBody b) { return service.decide(Principal.from(jwt), id, b.decision(), b.approvalRef()); }
    @PostMapping("/evaluations") EvaluationView evaluate(@AuthenticationPrincipal Jwt jwt, @RequestBody EvaluateBody b) { return service.evaluate(Principal.from(jwt), b.evaluationId(), b.thresholdId(), b.asOf()); }
    @GetMapping("/evaluations") List<EvaluationView> evaluations(@AuthenticationPrincipal Jwt jwt) { return service.evaluations(Principal.from(jwt)); }
    @GetMapping("/evaluations/{id}") EvaluationView detail(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.detail(Principal.from(jwt), id); }
    @PostMapping("/evaluations/{id}/review") EvaluationView review(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ReviewBody b) { return service.review(Principal.from(jwt), id, b.decision(), b.reasonCode()); }
    @GetMapping("/epi-curve") EpiCurve epiCurve(@AuthenticationPrincipal Jwt jwt, @RequestParam String conditionCode, @RequestParam LocalDate from, @RequestParam LocalDate to) {
        return service.epiCurve(Principal.from(jwt), conditionCode, from, to);
    }
    @GetMapping("/report") Report report(@AuthenticationPrincipal Jwt jwt) { return service.report(Principal.from(jwt)); }
}

package com.opeshealth.medisentria.surveillance;

import org.springframework.http.ResponseEntity;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.surveillance.OneHealthService.*;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/surveillance/one-health")
class OneHealthController {
    record CaptureBody(UUID signalId, String signalRef, String sector, String sourceRef, String signalType, String areaCode, Instant observedAt, String confidence, String evidenceRef, UUID labResultId) {}
    record ValidateBody(String decision, String confidence, String reasonCode) {}
    record ReferBody(UUID referralId, String authority, String authorityRef) {}
    record LinkBody(UUID incidentId) {}
    record FeedbackBody(UUID feedbackId, UUID referralId, String outcome, String feedbackRef) {}
    private final OneHealthService service;
    OneHealthController(OneHealthService service) { this.service = service; }

    @PostMapping("/signals") SignalView capture(@AuthenticationPrincipal Jwt jwt, @RequestBody CaptureBody b) {
        return service.capture(Principal.from(jwt), b.signalId(), b.signalRef(), b.sector(), b.sourceRef(), b.signalType(), b.areaCode(), b.observedAt(), b.confidence(), b.evidenceRef(), b.labResultId());
    }
    @GetMapping("/signals") ResponseEntity<List<SignalView>> signals(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String status, @RequestParam(required = false) String areaCode,
        @RequestParam(required = false) Instant from, @RequestParam(required = false) Instant to, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.signalsPage(Principal.from(jwt), status, areaCode, from, to, cursor, limit).response(); }
    @GetMapping("/signals/{id}") SignalView detail(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.detail(Principal.from(jwt), id); }
    @PostMapping("/signals/{id}/validation") SignalView validate(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ValidateBody b) { return service.validate(Principal.from(jwt), id, b.decision(), b.confidence(), b.reasonCode()); }
    record DispatchBody(UUID attemptId) {}
    @PostMapping("/signals/{id}/referrals/{referralId}/dispatch") SignalView dispatch(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @PathVariable UUID referralId, @RequestBody DispatchBody b) {
        return service.dispatch(Principal.from(jwt), id, referralId, b.attemptId());
    }
    @PostMapping("/signals/{id}/referrals") SignalView refer(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ReferBody b) { return service.refer(Principal.from(jwt), id, b.referralId(), b.authority(), b.authorityRef()); }
    @PostMapping("/signals/{id}/incidents") SignalView link(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody LinkBody b) { return service.linkIncident(Principal.from(jwt), id, b.incidentId()); }
    @PostMapping("/signals/{id}/feedback") SignalView feedback(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody FeedbackBody b) { return service.feedback(Principal.from(jwt), id, b.feedbackId(), b.referralId(), b.outcome(), b.feedbackRef()); }
    record RuleDecisionBody(String decision, String approvalRef) {}
    record AlertDecisionBody(String decision, String reasonCode) {}
    @GetMapping("/alerts") ResponseEntity<List<OneHealthAlertService.AlertView>> alerts(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String state, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return alerts.alertsPage(Principal.from(jwt), state, cursor, limit).response(); }
    @PostMapping("/alerts/{id}/decision") OneHealthAlertService.AlertView decideAlert(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody AlertDecisionBody b) { return alerts.decide(Principal.from(jwt), id, b.decision(), b.reasonCode()); }
    @GetMapping("/alert-rules") ResponseEntity<List<OneHealthAlertService.RuleView>> rules(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return alerts.rulesPage(Principal.from(jwt), cursor, limit).response(); }
    @PostMapping("/alert-rules") OneHealthAlertService.RuleView proposeRule(@AuthenticationPrincipal Jwt jwt, @RequestBody OneHealthAlertService.RuleCommand b) { return alerts.proposeRule(Principal.from(jwt), b); }
    @PostMapping("/alert-rules/{id}/decision") OneHealthAlertService.RuleView decideRule(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody RuleDecisionBody b) { return alerts.decideRule(Principal.from(jwt), id, b.decision(), b.approvalRef()); }
    @org.springframework.beans.factory.annotation.Autowired private OneHealthAlertService alerts;
    @GetMapping("/report") Report report(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) Instant from, @RequestParam(required = false) Instant to) { return service.report(Principal.from(jwt), from, to); }
    @GetMapping("/report/export") org.springframework.http.ResponseEntity<byte[]> export(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) Instant from, @RequestParam(required = false) Instant to) { return exporter.csv(Principal.from(jwt), "one-health-report", "one_health_surveillance", () -> service.report(Principal.from(jwt), from, to)); }
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.medisentria.reporting.ReportExporter exporter;
}

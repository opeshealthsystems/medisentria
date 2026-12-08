package com.opeshealth.medisentria.surveillance;

import com.opeshealth.medisentria.foundation.Principal;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

/** Typed commands for each material transition; no generic create/update. Scope comes from the verified token only. */
@RestController
@RequestMapping("/api/v1/surveillance")
class SurveillanceController {
    record DecisionBody(String decision, String approvalRef) {}
    record ClassifyBody(String classification) {}
    record ReasonBody(String reasonCode) {}
    record SendBody(String route) {}
    record ReceiptBody(String receiptRef) {}

    private final SurveillanceService service;
    SurveillanceController(SurveillanceService service) { this.service = service; }

    @PostMapping("/policies") SurveillanceService.PolicyView propose(@AuthenticationPrincipal Jwt jwt, @RequestBody SurveillanceService.PolicyCommand body) { return service.proposePolicy(Principal.from(jwt), body); }
    @PostMapping("/policies/{id}/decision") SurveillanceService.PolicyView decide(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody DecisionBody body) { return service.decidePolicy(Principal.from(jwt), id, body.decision(), body.approvalRef()); }
    @GetMapping("/policies") List<SurveillanceService.PolicyView> policies(@AuthenticationPrincipal Jwt jwt) { return service.policies(Principal.from(jwt)); }

    @PostMapping("/signals") SurveillanceService.SignalView ingest(@AuthenticationPrincipal Jwt jwt, @RequestBody SurveillanceService.IngestCommand body) { return service.ingest(Principal.from(jwt), body); }
    @PostMapping("/signals/{id}/reevaluation") SurveillanceService.SignalView reevaluate(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.reevaluate(Principal.from(jwt), id); }
    @PostMapping("/signals/{id}/classification") SurveillanceService.SignalView classify(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ClassifyBody body) { return service.classify(Principal.from(jwt), id, body.classification()); }
    @PostMapping("/signals/{id}/retraction") SurveillanceService.SignalView retract(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ReasonBody body) { return service.retract(Principal.from(jwt), id, body.reasonCode()); }
    @GetMapping("/signals") List<SurveillanceService.SignalView> signals(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String state) { return service.signals(Principal.from(jwt), state); }
    @GetMapping("/signals/{id}") SurveillanceService.SignalView signal(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.signalDetail(Principal.from(jwt), id); }

    @PostMapping("/notifications") SurveillanceService.NotificationView prepare(@AuthenticationPrincipal Jwt jwt, @RequestBody SurveillanceService.PrepareCommand body) { return service.prepare(Principal.from(jwt), body); }
    @PostMapping("/notifications/{id}/dispatch") SurveillanceService.NotificationView send(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody SendBody body) { return service.send(Principal.from(jwt), id, body.route()); }
    @PostMapping("/notifications/{id}/receipt") SurveillanceService.NotificationView acknowledge(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ReceiptBody body) { return service.acknowledge(Principal.from(jwt), id, body.receiptRef()); }
    @PostMapping("/notifications/{id}/escalation") SurveillanceService.NotificationView escalate(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ReasonBody body) { return service.escalate(Principal.from(jwt), id, body.reasonCode()); }
    @GetMapping("/notifications") List<SurveillanceService.NotificationView> notifications(@AuthenticationPrincipal Jwt jwt) { return service.notifications(Principal.from(jwt)); }
    @GetMapping("/notifications/{id}") SurveillanceService.NotificationView notification(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.notificationDetail(Principal.from(jwt), id); }
    @GetMapping("/report") SurveillanceService.Report report(@AuthenticationPrincipal Jwt jwt) { return service.report(Principal.from(jwt)); }
}

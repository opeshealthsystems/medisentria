package com.opeshealth.medisentria.surveillance;

import org.springframework.http.ResponseEntity;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.surveillance.EmergencyCoordinationService.*;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/emergencies/coordination")
class EmergencyCoordinationController {
    record OpenBody(UUID emergencyId, String emergencyRef, String title, UUID incidentId) {}
    record LevelBody(UUID requestId, String level, String reasonCode) {}
    record LevelDecisionBody(UUID requestId, String decision, String authorityRef) {}
    record ActionBody(UUID actionId, String title, String actionOwner, Instant dueAt) {}
    record DoneBody(String outcomeRef) {}
    record WaiveBody(String reasonCode) {}
    record ResourceBody(UUID resourceId, String kind, int quantity) {}
    record DecisionBody(String decision) {}
    record FulfilBody(String fulfilmentRef) {}
    record DraftBody(UUID commId, String audience, String textRef) {}
    record CloseBody(String reviewRef) {}
    private final EmergencyCoordinationService service;
    EmergencyCoordinationController(EmergencyCoordinationService service) { this.service = service; }

    @PostMapping("/emergencies") EmergencyView open(@AuthenticationPrincipal Jwt jwt, @RequestBody OpenBody b) { return service.open(Principal.from(jwt), b.emergencyId(), b.emergencyRef(), b.title(), b.incidentId()); }
    @GetMapping("/emergencies") ResponseEntity<List<EmergencyView>> list(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.emergenciesPage(Principal.from(jwt), cursor, limit).response(); }
    @GetMapping("/emergencies/{id}") EmergencyView detail(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.detail(Principal.from(jwt), id); }
    @PostMapping("/emergencies/{id}/level-requests") EmergencyView requestLevel(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody LevelBody b) { return service.requestLevel(Principal.from(jwt), id, b.requestId(), b.level(), b.reasonCode()); }
    @PostMapping("/emergencies/{id}/level-decision") EmergencyView decideLevel(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody LevelDecisionBody b) { return service.decideLevel(Principal.from(jwt), id, b.requestId(), b.decision(), b.authorityRef()); }
    @PostMapping("/emergencies/{id}/actions") EmergencyView assign(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ActionBody b) { return service.assignAction(Principal.from(jwt), id, b.actionId(), b.title(), b.actionOwner(), b.dueAt()); }
    @PostMapping("/emergencies/{id}/actions/{actionId}/complete") EmergencyView complete(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @PathVariable UUID actionId, @RequestBody DoneBody b) { return service.completeAction(Principal.from(jwt), id, actionId, b.outcomeRef()); }
    @PostMapping("/emergencies/{id}/actions/{actionId}/waive") EmergencyView waive(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @PathVariable UUID actionId, @RequestBody WaiveBody b) { return service.waiveAction(Principal.from(jwt), id, actionId, b.reasonCode()); }
    @PostMapping("/emergencies/{id}/resources") EmergencyView resource(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ResourceBody b) { return service.requestResource(Principal.from(jwt), id, b.resourceId(), b.kind(), b.quantity()); }
    @PostMapping("/emergencies/{id}/resources/{resourceId}/decision") EmergencyView decideResource(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @PathVariable UUID resourceId, @RequestBody DecisionBody b) { return service.decideResource(Principal.from(jwt), id, resourceId, b.decision()); }
    @PostMapping("/emergencies/{id}/resources/{resourceId}/fulfil") EmergencyView fulfil(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @PathVariable UUID resourceId, @RequestBody FulfilBody b) { return service.fulfilResource(Principal.from(jwt), id, resourceId, b.fulfilmentRef()); }
    @PostMapping("/emergencies/{id}/communications") EmergencyView draft(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody DraftBody b) { return service.draftCommunication(Principal.from(jwt), id, b.commId(), b.audience(), b.textRef()); }
    @PostMapping("/emergencies/{id}/communications/{commId}/decision") EmergencyView approve(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @PathVariable UUID commId, @RequestBody DecisionBody b) { return service.approveCommunication(Principal.from(jwt), id, commId, b.decision()); }
    @PostMapping("/emergencies/{id}/communications/{commId}/issue") EmergencyView issue(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @PathVariable UUID commId) { return service.issueCommunication(Principal.from(jwt), id, commId); }
    @PostMapping("/emergencies/{id}/close") EmergencyView close(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody CloseBody b) { return service.close(Principal.from(jwt), id, b.reviewRef()); }
    @GetMapping("/report") Report report(@AuthenticationPrincipal Jwt jwt) { return service.report(Principal.from(jwt)); }
    /** Governed aggregate CSV of the same report: gate and scope apply, then a REPORT_EXPORT audit event is appended (fail closed). */
    @GetMapping("/report/export") org.springframework.http.ResponseEntity<byte[]> exportReport(@AuthenticationPrincipal Jwt jwt) { return exporter.csv(Principal.from(jwt), "emergencies-report", "emergency_coordination", () -> service.report(Principal.from(jwt))); }
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.medisentria.reporting.ReportExporter exporter;
}

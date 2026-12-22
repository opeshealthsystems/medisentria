package com.opeshealth.medisentria.surveillance;

import org.springframework.http.ResponseEntity;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.surveillance.OutbreakResponseService.*;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/surveillance/outbreaks")
class OutbreakResponseController {
    record OpenBody(UUID incidentId, String incidentRef, UUID signalRef, String commander) {}
    record CaseBody(UUID episodeId) {}
    record SampleBody(String sampleRef) {}
    record TaskBody(UUID taskId, String title, String actionOwner, Instant dueAt) {}
    record DoneBody(String outcomeRef) {}
    record CancelBody(String reasonCode) {}
    record TransferBody(UUID transferId, String toCommander, String reasonCode) {}
    record DecideBody(String decision, String protocolRef) {}
    record ProtocolDecisionBody(String decision, String approvalRef) {}
    record CloseBody(String reviewRef) {}
    private final OutbreakResponseService service;
    OutbreakResponseController(OutbreakResponseService service) { this.service = service; }

    @PostMapping("/incidents") IncidentView open(@AuthenticationPrincipal Jwt jwt, @RequestBody OpenBody b) { return service.open(Principal.from(jwt), b.incidentId(), b.incidentRef(), b.signalRef(), b.commander()); }
    @GetMapping("/incidents") ResponseEntity<List<IncidentView>> incidents(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.incidentsPage(Principal.from(jwt), cursor, limit).response(); }
    @GetMapping("/incidents/{id}") IncidentView detail(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.detail(Principal.from(jwt), id); }
    @PostMapping("/incidents/{id}/investigate") IncidentView investigate(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.investigate(Principal.from(jwt), id); }
    @PostMapping("/incidents/{id}/cases") IncidentView linkCase(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody CaseBody b) { return service.linkCase(Principal.from(jwt), id, b.episodeId()); }
    @PostMapping("/incidents/{id}/samples") IncidentView linkSample(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody SampleBody b) { return service.linkSample(Principal.from(jwt), id, b.sampleRef()); }
    @PostMapping("/incidents/{id}/tasks") IncidentView assignTask(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody TaskBody b) { return service.assignTask(Principal.from(jwt), id, b.taskId(), b.title(), b.actionOwner(), b.dueAt()); }
    @PostMapping("/incidents/{id}/tasks/{taskId}/complete") IncidentView completeTask(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @PathVariable UUID taskId, @RequestBody DoneBody b) { return service.completeTask(Principal.from(jwt), id, taskId, b.outcomeRef()); }
    @PostMapping("/incidents/{id}/transfers") IncidentView transfer(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody TransferBody b) { return service.requestTransfer(Principal.from(jwt), id, b.transferId(), b.toCommander(), b.reasonCode()); }
    @PostMapping("/incidents/{id}/transfers/{transferId}/cancel") IncidentView cancel(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @PathVariable UUID transferId, @RequestBody CancelBody b) { return service.cancelTransfer(Principal.from(jwt), id, transferId, b.reasonCode()); }
    @PostMapping("/incidents/{id}/transfers/{transferId}/acknowledge") IncidentView acknowledge(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @PathVariable UUID transferId) { return service.acknowledgeTransfer(Principal.from(jwt), id, transferId); }
    @PostMapping("/protocols") ProtocolView proposeProtocol(@AuthenticationPrincipal Jwt jwt, @RequestBody ProtocolCommand b) { return service.proposeProtocol(Principal.from(jwt), b); }
    @GetMapping("/protocols") ResponseEntity<List<ProtocolView>> protocols(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.protocolsPage(Principal.from(jwt), cursor, limit).response(); }
    @PostMapping("/protocols/{id}/decision") ProtocolView decideProtocol(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ProtocolDecisionBody b) { return service.decideProtocol(Principal.from(jwt), id, b.decision(), b.approvalRef()); }
    @PostMapping("/incidents/{id}/decision") IncidentView decide(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody DecideBody b) { return service.decide(Principal.from(jwt), id, b.decision(), b.protocolRef()); }
    @PostMapping("/incidents/{id}/close") IncidentView close(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody CloseBody b) { return service.close(Principal.from(jwt), id, b.reviewRef()); }
    @GetMapping("/report") Report report(@AuthenticationPrincipal Jwt jwt) { return service.report(Principal.from(jwt)); }
    /** Governed aggregate CSV of the same report: gate and scope apply, then a REPORT_EXPORT audit event is appended (fail closed). */
    @GetMapping("/report/export") org.springframework.http.ResponseEntity<byte[]> exportReport(@AuthenticationPrincipal Jwt jwt) { return exporter.csv(Principal.from(jwt), "outbreaks-report", "outbreak_response", () -> service.report(Principal.from(jwt))); }
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.medisentria.reporting.ReportExporter exporter;
}

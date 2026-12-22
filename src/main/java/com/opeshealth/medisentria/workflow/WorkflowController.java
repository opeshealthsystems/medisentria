package com.opeshealth.medisentria.workflow;

import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.workflow.WorkflowService.*;
import java.util.List;
import org.springframework.http.ResponseEntity;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/administration/workflows")
class WorkflowController {
    record DefinitionBody(UUID defId, String workflowKey, int version, List<StateDef> states, List<TransitionDef> transitions) {}
    record DecideBody(String decision, String approvalRef) {}
    record SimulateBody(List<String> path) {}
    record StartBody(UUID instanceId, UUID defId, String subjectRef) {}
    record AdvanceBody(String toState, String noteRef) {}
    private final WorkflowService service;
    WorkflowController(WorkflowService service) { this.service = service; }

    @PostMapping("/definitions") DefinitionView propose(@AuthenticationPrincipal Jwt jwt, @RequestBody DefinitionBody b) { return service.propose(Principal.from(jwt), b.defId(), b.workflowKey(), b.version(), b.states(), b.transitions()); }
    @GetMapping("/definitions") ResponseEntity<List<DefinitionView>> definitions(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.definitionsPage(Principal.from(jwt), cursor, limit).response(); }
    @GetMapping("/definitions/{id}") DefinitionView definition(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.detail(Principal.from(jwt), id); }
    @PostMapping("/definitions/{id}/decision") DefinitionView decide(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody DecideBody b) { return service.decide(Principal.from(jwt), id, b.decision(), b.approvalRef()); }
    @PostMapping("/definitions/{id}/simulation") Simulation simulate(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody SimulateBody b) { return service.simulate(Principal.from(jwt), id, b.path()); }
    @PostMapping("/instances") InstanceView start(@AuthenticationPrincipal Jwt jwt, @RequestBody StartBody b) { return service.start(Principal.from(jwt), b.instanceId(), b.defId(), b.subjectRef()); }
    @GetMapping("/instances") ResponseEntity<List<InstanceView>> instances(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.instancesPage(Principal.from(jwt), cursor, limit).response(); }
    @GetMapping("/instances/{id}") InstanceView instance(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.instanceDetail(Principal.from(jwt), id); }
    @PostMapping("/instances/{id}/transitions") InstanceView advance(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody AdvanceBody b) { return service.advance(Principal.from(jwt), id, b.toState(), b.noteRef()); }
    @GetMapping("/report") Report report(@AuthenticationPrincipal Jwt jwt) { return service.report(Principal.from(jwt)); }
    @GetMapping("/report/export") org.springframework.http.ResponseEntity<byte[]> exportReport(@AuthenticationPrincipal Jwt jwt) {
        return exporter.csv(Principal.from(jwt), "workflows-report", "workflow_operations", () -> forExport(service.report(Principal.from(jwt))));
    }
    /** The CSV shows where work is stuck, never which person or case it concerns. */
    record StuckLine(String workflowKey, String state, long hoursInState, int timeoutHours) {}
    record ReportFile(long running, long finished, List<StuckLine> stuck, java.util.Map<String, Long> byDefinition) {}
    static ReportFile forExport(Report r) {
        return new ReportFile(r.running(), r.finished(), r.stuck().stream().map(s -> new StuckLine(s.workflowKey(), s.state(), s.hoursInState(), s.timeoutHours())).toList(), r.byDefinition());
    }
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.medisentria.reporting.ReportExporter exporter;
}

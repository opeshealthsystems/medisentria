package com.opeshealth.medisentria.programmes;

import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.programmes.ProgrammeEngineService.*;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

/**
 * One controller for every programme on the shared engine; the programme is the first path segment and must be in the catalogue (otherwise 404). Typed commands only: there is no generic
 * create or update, no status override, no export of rows, and no input for a regimen, dose or diagnosis. Scope comes from the verified token.
 */
@RestController
@RequestMapping("/api/v1/programmes/{programme}")
class ProgrammeEngineController {
    record DecisionBody(String decision, String approvalRef) {}
    record AssignBody(UUID assignmentId, String clinician) {}
    record DoneBody(String outcomeRef) {}
    record AckBody(UUID newEnrolmentId) {}

    private final ProgrammeEngineService service;
    ProgrammeEngineController(ProgrammeEngineService service) { this.service = service; }

    @GetMapping("/definition") DefinitionView active(@AuthenticationPrincipal Jwt jwt, @PathVariable String programme) { return service.activeDefinition(Principal.from(jwt), programme); }
    @GetMapping("/definitions") List<DefinitionView> definitions(@AuthenticationPrincipal Jwt jwt, @PathVariable String programme) { return service.definitions(Principal.from(jwt), programme); }
    @PostMapping("/definitions") DefinitionView propose(@AuthenticationPrincipal Jwt jwt, @PathVariable String programme, @RequestBody DefineCommand b) { return service.proposeDefinition(Principal.from(jwt), programme, b); }
    @PostMapping("/definitions/{id}/decision") DefinitionView decide(@AuthenticationPrincipal Jwt jwt, @PathVariable String programme, @PathVariable UUID id, @RequestBody DecisionBody b) { return service.decideDefinition(Principal.from(jwt), programme, id, b.decision(), b.approvalRef()); }

    @GetMapping("/records") Workspace records(@AuthenticationPrincipal Jwt jwt, @PathVariable String programme, @RequestParam(required = false) String status, @RequestParam(required = false) String search,
        @RequestParam(required = false) String from, @RequestParam(required = false) String to, @RequestParam(required = false) String cursor) { return service.list(Principal.from(jwt), programme, status, search, from, to, cursor); }
    @PostMapping("/records") EnrolmentView enrol(@AuthenticationPrincipal Jwt jwt, @PathVariable String programme, @RequestBody EnrolCommand b) { return service.enrol(Principal.from(jwt), programme, b); }
    @GetMapping("/records/{id}") EnrolmentView record(@AuthenticationPrincipal Jwt jwt, @PathVariable String programme, @PathVariable UUID id) { return service.detail(Principal.from(jwt), programme, id); }
    @PostMapping("/records/{id}/assignment") EnrolmentView assign(@AuthenticationPrincipal Jwt jwt, @PathVariable String programme, @PathVariable UUID id, @RequestBody AssignBody b) { return service.assign(Principal.from(jwt), programme, id, b.assignmentId(), b.clinician()); }
    @PostMapping("/records/{id}/events") EnrolmentView event(@AuthenticationPrincipal Jwt jwt, @PathVariable String programme, @PathVariable UUID id, @RequestBody EventCommand b) { return service.record(Principal.from(jwt), programme, id, b); }
    @PostMapping("/records/{id}/follow-ups") EnrolmentView followUp(@AuthenticationPrincipal Jwt jwt, @PathVariable String programme, @PathVariable UUID id, @RequestBody FollowUpCommand b) { return service.assignFollowUp(Principal.from(jwt), programme, id, b); }
    @PostMapping("/records/{id}/follow-ups/{followUpId}/done") EnrolmentView followUpDone(@AuthenticationPrincipal Jwt jwt, @PathVariable String programme, @PathVariable UUID id, @PathVariable UUID followUpId, @RequestBody DoneBody b) { return service.completeFollowUp(Principal.from(jwt), programme, id, followUpId, b.outcomeRef()); }
    @PostMapping("/records/{id}/transfers") EnrolmentView transfer(@AuthenticationPrincipal Jwt jwt, @PathVariable String programme, @PathVariable UUID id, @RequestBody TransferCommand b) { return service.requestTransfer(Principal.from(jwt), programme, id, b); }
    @PostMapping("/records/{id}/transfers/{transferId}/acknowledge") EnrolmentView acknowledge(@AuthenticationPrincipal Jwt jwt, @PathVariable String programme, @PathVariable UUID id, @PathVariable UUID transferId, @RequestBody AckBody b) { return service.acknowledgeTransfer(Principal.from(jwt), programme, id, transferId, b.newEnrolmentId()); }
    @PostMapping("/records/{id}/reconciliation") EnrolmentView reconcile(@AuthenticationPrincipal Jwt jwt, @PathVariable String programme, @PathVariable UUID id, @RequestBody ReconcileCommand b) { return service.reconcile(Principal.from(jwt), programme, id, b); }
    @GetMapping("/eligible-episodes") List<Eligible> eligible(@AuthenticationPrincipal Jwt jwt, @PathVariable String programme) { return service.eligible(Principal.from(jwt), programme); }
    @GetMapping("/report") Report report(@AuthenticationPrincipal Jwt jwt, @PathVariable String programme, @RequestParam(required = false) String from, @RequestParam(required = false) String to) { return service.report(Principal.from(jwt), programme, from, to); }
}

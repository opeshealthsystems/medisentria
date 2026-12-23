package com.opeshealth.medisentria.programmes;

import org.springframework.http.ResponseEntity;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.reporting.MalariaReportService;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

/** Typed commands only; scope comes from the verified token. No generic create/update and no treatment dose input exists. */
@RestController
@RequestMapping("/api/v1/programmes/malaria")
class MalariaController {
    record DefinitionBody(UUID definitionId, UUID policyId) {}
    record DecisionBody(String decision, String approvalRef) {}
    record LinkBody(UUID recordId, UUID episodeId, UUID definitionId) {}
    record EvidenceBody(UUID evidenceId, String kind, String evidenceRef, String resultCode, Instant occurredOn) {}
    record ReconcileBody(UUID reconciliationId, String decision, UUID relatedRecordId, String reasonCode) {}

    private final MalariaService service;
    private final MalariaReportService reports;
    MalariaController(MalariaService service, MalariaReportService reports) { this.service = service; this.reports = reports; }

    @PostMapping("/definitions") MalariaService.DefinitionView propose(@AuthenticationPrincipal Jwt jwt, @RequestBody DefinitionBody b) { return service.proposeDefinition(Principal.from(jwt), b.definitionId(), b.policyId()); }
    @PostMapping("/definitions/{id}/decision") MalariaService.DefinitionView decide(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody DecisionBody b) { return service.decideDefinition(Principal.from(jwt), id, b.decision(), b.approvalRef()); }
    @GetMapping("/definitions") ResponseEntity<List<MalariaService.DefinitionView>> definitions(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.definitionsPage(Principal.from(jwt), cursor, limit).response(); }

    @PostMapping("/records") MalariaService.RecordView link(@AuthenticationPrincipal Jwt jwt, @RequestBody LinkBody b) { return service.link(Principal.from(jwt), b.recordId(), b.episodeId(), b.definitionId()); }
    @GetMapping("/records") List<MalariaService.RecordView> records(@AuthenticationPrincipal Jwt jwt, com.opeshealth.medisentria.foundation.ListFilter filter, @RequestParam(defaultValue = "0") int page) { return service.list(Principal.from(jwt), filter, page); }
    @GetMapping("/records/{id}") MalariaService.RecordView record(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.detail(Principal.from(jwt), id); }
    @PostMapping("/records/{id}/evidence") MalariaService.RecordView evidence(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody EvidenceBody b) { return service.addEvidence(Principal.from(jwt), id, b.evidenceId(), b.kind(), b.evidenceRef(), b.resultCode(), b.occurredOn()); }
    @PostMapping("/records/{id}/reconciliation") MalariaService.RecordView reconcile(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ReconcileBody b) { return service.reconcile(Principal.from(jwt), b.reconciliationId(), id, b.decision(), b.relatedRecordId(), b.reasonCode()); }
    @GetMapping("/eligible-episodes") List<MalariaService.Eligible> eligible(@AuthenticationPrincipal Jwt jwt) { return service.eligible(Principal.from(jwt)); }
    @GetMapping("/report") MalariaService.Dashboard report(@AuthenticationPrincipal Jwt jwt) { return service.report(Principal.from(jwt)); }
    @GetMapping("/report/explore") MalariaReportService.View explore(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String from, @RequestParam(required = false) String to, @RequestParam(required = false) String area) { return reports.explore(Principal.from(jwt), from, to, area); }
    @GetMapping("/report/export") org.springframework.http.ResponseEntity<String> exportReport(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String from, @RequestParam(required = false) String to, @RequestParam(required = false) String area) {
        return org.springframework.http.ResponseEntity.ok().header("Content-Disposition", "attachment; filename=\"report.csv\"").header("Cache-Control", "no-store")
            .contentType(org.springframework.http.MediaType.parseMediaType("text/csv")).body(reports.exportCsv(Principal.from(jwt), from, to, area));
    }
}

package com.opeshealth.medisentria.programmes;

import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.programmes.VaccinationCampaignService.*;
import java.time.LocalDate;
import java.util.List;
import org.springframework.http.ResponseEntity;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/programmes/vaccination-campaigns")
class VaccinationCampaignController {
    record PlanBody(UUID campaignId, String campaignRef, String name, String vaccineCode, String roundLabel, LocalDate startsOn, LocalDate endsOn) {}
    record TargetBody(UUID targetId, String areaRef, int targetSize, String sourceRef) {}
    record DecisionBody(String decision, String approvalRef) {}
    record AssignBody(UUID assignmentId, String siteRef, String teamRef, String siteLead, String lotRef, int dosesIssued) {}
    record EvidenceBody(UUID assignmentId, UUID evidenceId, LocalDate day, int administered, int wasted, int returned, String evidenceRef) {}
    record VoidBody(String reasonCode) {}
    record ReconcileBody(UUID assignmentId, String reasonCode) {}
    record CloseBody(String reviewRef) {}
    private final VaccinationCampaignService service;
    VaccinationCampaignController(VaccinationCampaignService service) { this.service = service; }

    @PostMapping("/campaigns") CampaignView plan(@AuthenticationPrincipal Jwt jwt, @RequestBody PlanBody b) { return service.plan(Principal.from(jwt), b.campaignId(), b.campaignRef(), b.name(), b.vaccineCode(), b.roundLabel(), b.startsOn(), b.endsOn()); }
    @GetMapping("/campaigns") ResponseEntity<List<CampaignView>> list(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.campaignsPage(Principal.from(jwt), cursor, limit).response(); }
    @GetMapping("/campaigns/{id}") CampaignView detail(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.detail(Principal.from(jwt), id); }
    @PostMapping("/campaigns/{id}/targets") CampaignView target(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody TargetBody b) { return service.proposeTarget(Principal.from(jwt), id, b.targetId(), b.areaRef(), b.targetSize(), b.sourceRef()); }
    @PostMapping("/campaigns/{id}/targets/{targetId}/decision") CampaignView decide(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @PathVariable UUID targetId, @RequestBody DecisionBody b) { return service.decideTarget(Principal.from(jwt), id, targetId, b.decision(), b.approvalRef()); }
    @PostMapping("/campaigns/{id}/assignments") CampaignView assign(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody AssignBody b) { return service.assign(Principal.from(jwt), id, b.assignmentId(), b.siteRef(), b.teamRef(), b.siteLead(), b.lotRef(), b.dosesIssued()); }
    @PostMapping("/campaigns/{id}/evidence") CampaignView evidence(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody EvidenceBody b) { return service.recordEvidence(Principal.from(jwt), id, b.assignmentId(), b.evidenceId(), b.day(), b.administered(), b.wasted(), b.returned(), b.evidenceRef()); }
    @PostMapping("/campaigns/{id}/evidence/{evidenceId}/void") CampaignView voidEvidence(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @PathVariable UUID evidenceId, @RequestBody VoidBody b) { return service.voidEvidence(Principal.from(jwt), id, evidenceId, b.reasonCode()); }
    @PostMapping("/campaigns/{id}/reconcile") CampaignView reconcile(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ReconcileBody b) { return service.reconcile(Principal.from(jwt), id, b.assignmentId(), b.reasonCode()); }
    @PostMapping("/campaigns/{id}/close") CampaignView close(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody CloseBody b) { return service.close(Principal.from(jwt), id, b.reviewRef()); }
    @GetMapping("/report") Report report(@AuthenticationPrincipal Jwt jwt) { return service.report(Principal.from(jwt)); }
    /** Governed aggregate CSV of the same report: gate and scope apply, then a REPORT_EXPORT audit event is appended (fail closed). */
    @GetMapping("/report/export") org.springframework.http.ResponseEntity<byte[]> export(@AuthenticationPrincipal Jwt jwt) { return exporter.csv(Principal.from(jwt), "vaccination-campaigns-report", "vaccination_campaigns", () -> service.report(Principal.from(jwt))); }
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.medisentria.reporting.ReportExporter exporter;
}

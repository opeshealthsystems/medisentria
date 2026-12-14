package com.opeshealth.medisentria.programmes;

import org.springframework.http.ResponseEntity;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.programmes.PreventionCampaignService.*;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/programmes/prevention-campaigns")
class PreventionCampaignController {
    record PlanBody(UUID campaignId, String campaignRef, String name, String interventionCode, String roundRef, String areaCode, String ageBand, String sex, int populationYear, LocalDate startsOn, LocalDate endsOn) {}
    record DecisionBody(String decision, String approvalRef) {}
    record AllocateBody(UUID allocationId, String siteRef, String lotRef, String supervisor, int quantity) {}
    record DeliveryBody(UUID allocationId, UUID deliveryId, String deliveryRef, String evidenceKind, String cohortRef, int personsReached, int quantity, LocalDate day) {}
    record ReconcileBody(UUID allocationId, int unusedReturned, String reasonCode) {}
    record CloseBody(String reviewRef) {}
    record VoidBody(UUID deliveryId, String reasonCode) {}
    record ExportBody(UUID exportId, String recipientRef) {}
    private final PreventionCampaignService service;
    PreventionCampaignController(PreventionCampaignService service) { this.service = service; }

    @PostMapping("/campaigns") CampaignView plan(@AuthenticationPrincipal Jwt jwt, @RequestBody PlanBody b) { return service.plan(Principal.from(jwt), b.campaignId(), b.campaignRef(), b.name(), b.interventionCode(), b.roundRef(), b.areaCode(), b.ageBand(), b.sex(), b.populationYear(), b.startsOn(), b.endsOn()); }
    @GetMapping("/campaigns") ResponseEntity<List<Summary>> list(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String status, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.campaignsPage(Principal.from(jwt), status, cursor, limit).response(); }
    @GetMapping("/campaigns/{id}") CampaignView detail(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.detail(Principal.from(jwt), id); }
    @PostMapping("/campaigns/{id}/decision") CampaignView decide(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody DecisionBody b) { return service.decide(Principal.from(jwt), id, b.decision(), b.approvalRef()); }
    @PostMapping("/campaigns/{id}/allocations") CampaignView allocate(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody AllocateBody b) { return service.allocate(Principal.from(jwt), id, b.allocationId(), b.siteRef(), b.lotRef(), b.supervisor(), b.quantity()); }
    @PostMapping("/campaigns/{id}/deliveries") CampaignView deliver(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody DeliveryBody b) { return service.deliver(Principal.from(jwt), id, b.allocationId(), b.deliveryId(), b.deliveryRef(), b.evidenceKind(), b.cohortRef(), b.personsReached(), b.quantity(), b.day()); }
    @PostMapping("/campaigns/{id}/reconcile") CampaignView reconcile(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ReconcileBody b) { return service.reconcile(Principal.from(jwt), id, b.allocationId(), b.unusedReturned(), b.reasonCode()); }
    @PostMapping("/campaigns/{id}/close") CampaignView close(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody CloseBody b) { return service.close(Principal.from(jwt), id, b.reviewRef()); }
    @PostMapping("/campaigns/{id}/voids") CampaignView voidDelivery(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody VoidBody b) { return service.voidDelivery(Principal.from(jwt), id, b.deliveryId(), b.reasonCode()); }
    @GetMapping("/report") Report report(@AuthenticationPrincipal Jwt jwt) { return service.report(Principal.from(jwt)); }
    @PostMapping("/exports") ExportView requestExport(@AuthenticationPrincipal Jwt jwt, @RequestBody ExportBody b) { return service.requestExport(Principal.from(jwt), b.exportId(), b.recipientRef()); }
    @GetMapping("/exports") ResponseEntity<List<ExportView>> exports(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.exportsPage(Principal.from(jwt), cursor, limit).response(); }
    @PostMapping("/exports/{id}/decision") ExportView decideExport(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody DecisionBody b) { return service.decideExport(Principal.from(jwt), id, b.decision(), b.approvalRef()); }
    @GetMapping("/exports/{id}/download") org.springframework.http.ResponseEntity<String> download(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        ExportFile f = service.downloadExport(Principal.from(jwt), id);
        return org.springframework.http.ResponseEntity.ok().header("Content-Disposition", "attachment; filename=\"" + f.fileName() + "\"").header("X-Content-SHA256", f.contentHash())
            .contentType(org.springframework.http.MediaType.parseMediaType("text/csv; charset=utf-8")).body(f.content());
    }
}

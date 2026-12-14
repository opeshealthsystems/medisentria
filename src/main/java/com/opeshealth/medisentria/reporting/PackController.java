package com.opeshealth.medisentria.reporting;

import org.springframework.http.ResponseEntity;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.reporting.PackService.*;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/reports/programme-definitions")
class PackController {
    record DraftBody(UUID packId, String programmeRef, String versionLabel, String environment, UUID casePolicyId, UUID workflowDefId, UUID formId, UUID valueSetReleaseId, String reportPolicyRef, List<FixtureDef> fixtures) {}
    record RunBody(UUID runId) {}
    record ApprovalBody(String approvalRef) {}
    record ActivateBody(String approvalRef, LocalDate effectiveFrom) {}
    record RetireBody(String approvalRef, LocalDate effectiveTo) {}
    private final PackService service;
    PackController(PackService service) { this.service = service; }

    @PostMapping PackView draft(@AuthenticationPrincipal Jwt jwt, @RequestBody DraftBody b) {
        return service.draft(Principal.from(jwt), new DraftCommand(b.packId(), b.programmeRef(), b.versionLabel(), b.environment(), b.casePolicyId(), b.workflowDefId(), b.formId(), b.valueSetReleaseId(), b.reportPolicyRef(), b.fixtures()));
    }
    @GetMapping ResponseEntity<List<PackView>> packs(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.packsPage(Principal.from(jwt), cursor, limit).response(); }
    @GetMapping("/{id}") PackView detail(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.detail(Principal.from(jwt), id); }
    @PostMapping("/{id}/fixture-runs") PackView runFixtures(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody RunBody b) { return service.runFixtures(Principal.from(jwt), id, b.runId()); }
    @PostMapping("/{id}/clinical-sign-off") PackView sign(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ApprovalBody b) { return service.clinicalSignOff(Principal.from(jwt), id, b.approvalRef()); }
    @PostMapping("/{id}/authority-approval") PackView approve(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ApprovalBody b) { return service.authorityApproval(Principal.from(jwt), id, b.approvalRef()); }
    @PostMapping("/{id}/activation") PackView activate(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ActivateBody b) { return service.activate(Principal.from(jwt), id, b.approvalRef(), b.effectiveFrom()); }
    @PostMapping("/{id}/retirement") PackView retire(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody RetireBody b) { return service.retire(Principal.from(jwt), id, b.approvalRef(), b.effectiveTo()); }
    @GetMapping("/active") ActiveAt activeAt(@AuthenticationPrincipal Jwt jwt, @RequestParam String programmeRef, @RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) LocalDate date) { return service.activeAt(Principal.from(jwt), programmeRef, date == null ? LocalDate.now() : date); }
    @GetMapping("/references") References references(@AuthenticationPrincipal Jwt jwt) { return service.references(Principal.from(jwt)); }
    @GetMapping("/report") Report report(@AuthenticationPrincipal Jwt jwt) { return service.report(Principal.from(jwt)); }
}

package com.opeshealth.medisentria.governance;

import org.springframework.http.ResponseEntity;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.governance.ConsentGovernanceService.*;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/governance/consent")
class ConsentGovernanceController {
    record RegisterBody(UUID policyId, String policyRef, int version, String purposeCode, String controllerRef, String legalBasis, String statutoryRef, boolean statutoryRequired,
                        String scopeRef, String recipientRef, String retentionPolicy) {}
    record TransitionBody(String state, String approvalRef) {}
    record ConsentBody(UUID consentId, String subjectRef, String evidenceKind, String sourceRef) {}
    record WithdrawBody(String sourceRef) {}
    record AckBody(String receiptRef) {}
    record CaseBody(UUID caseId, String subjectRef, String caseType) {}
    record DecideBody(String outcome, String decisionRef) {}
    private final ConsentGovernanceService service;
    ConsentGovernanceController(ConsentGovernanceService service) { this.service = service; }

    @PostMapping("/policies") PolicyView register(@AuthenticationPrincipal Jwt jwt, @RequestBody RegisterBody b) {
        return service.register(Principal.from(jwt), b.policyId(), b.policyRef(), b.version(), b.purposeCode(), b.controllerRef(), b.legalBasis(), b.statutoryRef(), b.statutoryRequired(), b.scopeRef(), b.recipientRef(), b.retentionPolicy());
    }
    @GetMapping("/policies") ResponseEntity<List<PolicyView>> policies(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String status, @RequestParam(required = false) String search, @RequestParam(required = false) String cursor,
        @RequestParam(required = false) Integer limit) { return service.policiesPage(Principal.from(jwt), status, search, cursor, limit).response(); }
    @GetMapping("/policies/{id}") PolicyView detail(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.detail(Principal.from(jwt), id); }
    @PostMapping("/policies/{id}/state") PolicyView transition(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody TransitionBody b) { return service.transition(Principal.from(jwt), id, b.state(), b.approvalRef()); }
    @PostMapping("/policies/{id}/consents") PolicyView consent(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ConsentBody b) { return service.recordConsent(Principal.from(jwt), id, b.consentId(), b.subjectRef(), b.evidenceKind(), b.sourceRef()); }
    @PostMapping("/policies/{id}/consents/{consentId}/withdraw") PolicyView withdraw(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @PathVariable UUID consentId, @RequestBody WithdrawBody b) { return service.withdraw(Principal.from(jwt), id, consentId, b.sourceRef()); }
    @PostMapping("/policies/{id}/notices/{noticeId}/acknowledge") PolicyView ack(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @PathVariable UUID noticeId, @RequestBody AckBody b) { return service.acknowledgeNotice(Principal.from(jwt), id, noticeId, b.receiptRef()); }
    @PostMapping("/policies/{id}/rights-cases") PolicyView openCase(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody CaseBody b) { return service.openRightsCase(Principal.from(jwt), id, b.caseId(), b.subjectRef(), b.caseType()); }
    @PostMapping("/policies/{id}/rights-cases/{caseId}/decision") PolicyView decide(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @PathVariable UUID caseId, @RequestBody DecideBody b) { return service.decideRightsCase(Principal.from(jwt), id, caseId, b.outcome(), b.decisionRef()); }
    @GetMapping(value = "/export", produces = "text/csv") org.springframework.http.ResponseEntity<String> export(@AuthenticationPrincipal Jwt jwt) {
        return org.springframework.http.ResponseEntity.ok().header("Content-Disposition", "attachment; filename=consent-policies.csv").header("Cache-Control", "no-store").body(service.exportCsv(Principal.from(jwt)));
    }
    @GetMapping("/report") Report report(@AuthenticationPrincipal Jwt jwt) { return service.report(Principal.from(jwt)); }
}

package com.opeshealth.medisentria.patients;

import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.patients.PatientIdentityService.*;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

/** Typed commands only; identifiers and demographics travel in request bodies, never in URLs. */
@RestController
@RequestMapping("/api/v1/identity/patients")
class PatientIdentityController {
    record SearchBody(String identifierIssuer, String identifierValue) {}
    record DismissBody(String reasonCode) {}
    record MergeBody(UUID changeId, UUID candidateId, UUID survivorRecordId, int targetVersion, int otherVersion, String reasonCode, String evidenceRef) {}
    record UnmergeBody(UUID changeId, int linkVersion, String reasonCode, String evidenceRef) {}
    record DecisionBody(String decision, String reasonCode) {}
    record PermitBody(UUID permitId, String sourceNamespace, String permitRef) {}
    record NationalBody(String nationalPseudonym) {}
    private final PatientIdentityService service;
    PatientIdentityController(PatientIdentityService service) { this.service = service; }

    @GetMapping("/records") PageOf list(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String status, @RequestParam(required = false) LocalDate periodStart,
        @RequestParam(required = false) LocalDate periodEnd, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) {
        return service.list(Principal.from(jwt), status, periodStart, periodEnd, cursor, limit);
    }
    @PostMapping("/records") Registration register(@AuthenticationPrincipal Jwt jwt, @RequestBody RegisterCommand b) { return service.register(Principal.from(jwt), b); }
    @PostMapping("/search") SearchResult search(@AuthenticationPrincipal Jwt jwt, @RequestBody SearchBody b) { return service.search(Principal.from(jwt), b.identifierIssuer(), b.identifierValue()); }
    @GetMapping("/records/{recordId}") Detail detail(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID recordId) { return service.detail(Principal.from(jwt), recordId); }
    @PostMapping("/records/{recordId}/unmerge") ChangeView unmerge(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID recordId, @RequestBody UnmergeBody b) {
        return service.proposeUnmerge(Principal.from(jwt), b.changeId(), recordId, b.linkVersion(), b.reasonCode(), b.evidenceRef());
    }
    @PostMapping("/records/{recordId}/national-link") RecordView national(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID recordId, @RequestBody NationalBody b) {
        return service.nationalLink(Principal.from(jwt), recordId, b.nationalPseudonym());
    }
    @PostMapping("/candidates/{candidateId}/dismiss") CandidateView dismiss(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID candidateId, @RequestBody DismissBody b) { return service.dismiss(Principal.from(jwt), candidateId, b.reasonCode()); }
    @PostMapping("/merges") ChangeView merge(@AuthenticationPrincipal Jwt jwt, @RequestBody MergeBody b) {
        return service.proposeMerge(Principal.from(jwt), b.changeId(), b.candidateId(), b.survivorRecordId(), b.targetVersion(), b.otherVersion(), b.reasonCode(), b.evidenceRef());
    }
    @PostMapping("/changes/{changeId}/decision") ChangeView decide(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID changeId, @RequestBody DecisionBody b) { return service.decide(Principal.from(jwt), changeId, b.decision(), b.reasonCode()); }
    @GetMapping("/permits") List<PermitView> permits(@AuthenticationPrincipal Jwt jwt) { return service.permits(Principal.from(jwt)); }
    @PostMapping("/permits") PermitView permit(@AuthenticationPrincipal Jwt jwt, @RequestBody PermitBody b) { return service.permit(Principal.from(jwt), b.permitId(), b.sourceNamespace(), b.permitRef()); }
    @GetMapping("/report") Report report(@AuthenticationPrincipal Jwt jwt) { return service.report(Principal.from(jwt)); }
    @GetMapping("/report/export") org.springframework.http.ResponseEntity<byte[]> exportReport(@AuthenticationPrincipal Jwt jwt) {
        return exporter.csv(Principal.from(jwt), "identity-patients-report", "patient_identity", () -> service.report(Principal.from(jwt)));
    }
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.medisentria.reporting.ReportExporter exporter;
}

package com.opeshealth.medisentria.portal;

import org.springframework.http.ResponseEntity;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.portal.PortalService.*;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/integrations/developer-portal")
class PortalController {
    record RegisterBody(UUID clientId, String name, String environment, String contractVersion, String certFingerprint, int rateLimitPerMinute, List<String> scopes, String facilityCode) {}
    record ConformanceBody(boolean passed, String suiteRef) {}
    record DecideBody(String decision, String approvalRef, String agreementRef, java.time.LocalDate agreementEnds) {}
    record AgreementBody(String agreementRef, java.time.LocalDate agreementEnds) {}
    record IssueBody(UUID credentialId) {}
    record RevokeBody(String reference) {}
    record VerifyBody(UUID clientId, String secret) {}
    private final PortalService service;
    PortalController(PortalService service) { this.service = service; }

    @PostMapping("/clients") ClientView register(@AuthenticationPrincipal Jwt jwt, @RequestBody RegisterBody b) { return service.register(Principal.from(jwt), b.clientId(), b.name(), b.environment(), b.contractVersion(), b.certFingerprint(), b.rateLimitPerMinute(), b.scopes(), b.facilityCode()); }
    @GetMapping("/clients") ResponseEntity<List<ClientView>> list(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.listPage(Principal.from(jwt), cursor, limit).response(); }
    @GetMapping("/clients/{id}") ClientView detail(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.detail(Principal.from(jwt), id); }
    @PostMapping("/clients/{id}/conformance") ClientView conformance(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ConformanceBody b) { return service.recordConformance(Principal.from(jwt), id, b.passed(), b.suiteRef()); }
    @PostMapping("/clients/{id}/decision") ClientView decide(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody DecideBody b) { return service.decide(Principal.from(jwt), id, b.decision(), b.approvalRef(), b.agreementRef(), b.agreementEnds()); }
    @PostMapping("/clients/{id}/agreement") ClientView agreement(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody AgreementBody b) { return service.renewAgreement(Principal.from(jwt), id, b.agreementRef(), b.agreementEnds()); }
    @PostMapping("/clients/{id}/credentials") Issued issue(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody IssueBody b) { return service.issue(Principal.from(jwt), id, b.credentialId()); }
    @PostMapping("/credentials/{id}/revocation") ClientView revoke(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody RevokeBody b) { return service.revokeCredential(Principal.from(jwt), id, b.reference()); }
    @PostMapping("/verification") Verification verify(@AuthenticationPrincipal Jwt jwt, @RequestBody VerifyBody b) { return service.verify(Principal.from(jwt), b.clientId(), b.secret()); }
    @GetMapping("/report") Report report(@AuthenticationPrincipal Jwt jwt) { return service.report(Principal.from(jwt)); }
    @GetMapping("/report/export") org.springframework.http.ResponseEntity<byte[]> exportReport(@AuthenticationPrincipal Jwt jwt) {
        return exporter.csv(Principal.from(jwt), "developer-portal-report", "api_access", () -> service.report(Principal.from(jwt)));
    }
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.medisentria.reporting.ReportExporter exporter;
}

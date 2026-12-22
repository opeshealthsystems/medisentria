package com.opeshealth.medisentria.foundation.support;

import org.springframework.http.ResponseEntity;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.foundation.support.SupportCaseService.*;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

/** Typed support case commands; no generic update. */
@RestController
@RequestMapping("/api/v1/support/incidents")
class SupportCaseController {
    record OpenBody(UUID caseId, String ticketRef, String category, String severity, String summary, String attachmentRef, String redactionRef) {}
    record ClassifyBody(String category, String severity, String routeRef, String responsePlanRef) {}
    record AccessBody(String scopeRef, Integer minutes, String justificationRef) {}
    record ApproveBody(String approvalRef) {}
    record RevokeBody(String reasonCode) {}
    record ResolveBody(String closureRef) {}
    private final SupportCaseService service;
    SupportCaseController(SupportCaseService service) { this.service = service; }

    @PostMapping("/cases") CaseView open(@AuthenticationPrincipal Jwt jwt, @RequestBody OpenBody b) { return service.open(Principal.from(jwt), b.caseId(), b.ticketRef(), b.category(), b.severity(), b.summary(), b.attachmentRef(), b.redactionRef()); }
    @GetMapping("/cases") ResponseEntity<List<CaseView>> list(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String status, @RequestParam(required = false) Instant from, @RequestParam(required = false) Instant to, @RequestParam(required = false) String search, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.casesPage(Principal.from(jwt), status, from, to, search, cursor, limit).response(); }
    record AccessActive(UUID caseId, String scopeRef, boolean active) {}
    @GetMapping("/cases/{id}/access/active") AccessActive accessActive(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestParam String scopeRef) { return new AccessActive(id, scopeRef, service.accessActive(Principal.from(jwt), id, scopeRef)); }
    @GetMapping("/cases/{id}") CaseView detail(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.detail(Principal.from(jwt), id); }
    @PostMapping("/cases/{id}/classify") CaseView classify(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ClassifyBody b) { return service.classify(Principal.from(jwt), id, b.category(), b.severity(), b.routeRef(), b.responsePlanRef()); }
    @PostMapping("/cases/{id}/access") CaseView access(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody AccessBody b) { if (b.minutes() == null) throw new IllegalArgumentException("Missing minutes"); return service.requestAccess(Principal.from(jwt), id, b.scopeRef(), b.minutes(), b.justificationRef()); }
    @PostMapping("/cases/{id}/access/approve") CaseView approve(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ApproveBody b) { return service.approveAccess(Principal.from(jwt), id, b.approvalRef()); }
    @PostMapping("/cases/{id}/access/revoke") CaseView revoke(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody RevokeBody b) { return service.revokeAccess(Principal.from(jwt), id, b.reasonCode()); }
    @PostMapping("/cases/{id}/resolve") CaseView resolve(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ResolveBody b) { return service.resolve(Principal.from(jwt), id, b.closureRef()); }
    @GetMapping("/report") Report report(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) Instant from, @RequestParam(required = false) Instant to) { return service.report(Principal.from(jwt), from, to); }
    @GetMapping("/report/export") org.springframework.http.ResponseEntity<byte[]> exportReport(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) Instant from, @RequestParam(required = false) Instant to) {
        return exporter.csv(Principal.from(jwt), "support-incidents-report", "support_operations", () -> service.report(Principal.from(jwt), from, to));
    }
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.medisentria.reporting.ReportExporter exporter;
}

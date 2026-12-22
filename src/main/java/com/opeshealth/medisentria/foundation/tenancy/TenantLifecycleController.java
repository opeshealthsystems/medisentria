package com.opeshealth.medisentria.foundation.tenancy;

import org.springframework.http.ResponseEntity;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.foundation.tenancy.TenantLifecycleService.*;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

/** Typed lifecycle commands for organisation tenancies; no generic update. */
@RestController
@RequestMapping("/api/v1/administration/organisations")
class TenantLifecycleController {
    record RequestBody_(UUID requestId, String organisationRef, String registrationRef, UUID tenantId, String controllerRef, List<String> productEntitlements) {}
    record VerifyBody(String authorityRef, String legalEntityRef) {}
    record ApproveBody(String approvalRef, List<String> productEntitlements) {}
    record ReasonBody(String reasonCode, String continuityRef) {}
    record ReactivateBody(String approvalRef) {}
    record AmendBody(List<String> productEntitlements, String continuityRef) {}
    record OffboardBody(String exportRef, String revocationRef) {}
    private final TenantLifecycleService service;
    TenantLifecycleController(TenantLifecycleService service) { this.service = service; }

    @PostMapping("/tenancies") TenancyView request(@AuthenticationPrincipal Jwt jwt, @RequestBody RequestBody_ b) { return service.request(Principal.from(jwt), b.requestId(), b.organisationRef(), b.registrationRef(), b.tenantId(), b.controllerRef(), b.productEntitlements()); }
    @GetMapping("/tenancies") ResponseEntity<List<TenancyView>> list(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String status, @RequestParam(required = false) String search, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.tenanciesPage(Principal.from(jwt), status, search, cursor, limit).response(); }
    @GetMapping("/tenancies/{id}") TenancyView detail(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.detail(Principal.from(jwt), id); }
    @PostMapping("/tenancies/{id}/verify") TenancyView verify(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody VerifyBody b) { return service.verify(Principal.from(jwt), id, b.authorityRef(), b.legalEntityRef()); }
    @PostMapping("/tenancies/{id}/approve") TenancyView approve(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ApproveBody b) { return service.approve(Principal.from(jwt), id, b.approvalRef(), b.productEntitlements()); }
    @PostMapping("/tenancies/{id}/reject") TenancyView reject(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ReasonBody b) { return service.reject(Principal.from(jwt), id, b.reasonCode()); }
    @PostMapping("/tenancies/{id}/suspend") TenancyView suspend(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ReasonBody b) { return service.suspend(Principal.from(jwt), id, b.reasonCode(), b.continuityRef()); }
    @PostMapping("/tenancies/{id}/reactivate") TenancyView reactivate(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ReactivateBody b) { return service.reactivate(Principal.from(jwt), id, b.approvalRef()); }
    @PostMapping("/tenancies/{id}/entitlements") TenancyView amend(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody AmendBody b) { return service.amend(Principal.from(jwt), id, b.productEntitlements(), b.continuityRef()); }
    @PostMapping("/tenancies/{id}/offboard") TenancyView offboard(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody OffboardBody b) { return service.offboard(Principal.from(jwt), id, b.exportRef(), b.revocationRef()); }
    @GetMapping("/report") Report report(@AuthenticationPrincipal Jwt jwt) { return service.report(Principal.from(jwt)); }
    @GetMapping("/report/export") org.springframework.http.ResponseEntity<byte[]> exportReport(@AuthenticationPrincipal Jwt jwt) {
        return exporter.csv(Principal.from(jwt), "organisations-report", "tenant_lifecycle", () -> service.report(Principal.from(jwt)));
    }
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.medisentria.reporting.ReportExporter exporter;
}

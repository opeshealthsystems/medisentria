package com.opeshealth.medisentria.foundation.entitlement;

import org.springframework.http.ResponseEntity;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.foundation.entitlement.EntitlementService.*;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/administration/subscriptions")
class EntitlementController {
    record SelectBody(UUID entitlementId, String orgRef, String planRef, String planKind, String sponsorRef, String contractRef, int seats, List<String> features, LocalDate validFrom, LocalDate validTo) {}
    record DecisionBody(String decisionRef) {}
    record RenewBody(LocalDate validTo, String contractRef) {}
    record ChangeBody(int seats, List<String> features, String decisionRef) {}
    record ReasonBody(String reasonCode) {}
    private final EntitlementService service;
    EntitlementController(EntitlementService service) { this.service = service; }

    @PostMapping("/entitlements") EntitlementView select(@AuthenticationPrincipal Jwt jwt, @RequestBody SelectBody b) {
        return service.select(Principal.from(jwt), b.entitlementId(), b.orgRef(), b.planRef(), b.planKind(), b.sponsorRef(), b.contractRef(), b.seats(), b.features(), b.validFrom(), b.validTo());
    }
    @GetMapping("/entitlements") ResponseEntity<List<EntitlementView>> list(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String status, @RequestParam(required = false) String search, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.listPage(Principal.from(jwt), status, search, cursor, limit).response(); }
    @GetMapping(value = "/entitlements/export", produces = "text/csv") org.springframework.http.ResponseEntity<String> export(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String status, @RequestParam(required = false) String search) {
        return org.springframework.http.ResponseEntity.ok().header("Content-Disposition", "attachment; filename=subscriptions.csv").contentType(org.springframework.http.MediaType.parseMediaType("text/csv")).body(service.exportCsv(Principal.from(jwt), status, search));
    }
    @GetMapping("/feature-check") Access featureCheck(@AuthenticationPrincipal Jwt jwt, @RequestParam String orgRef, @RequestParam String feature) { return service.requireFeature(Principal.from(jwt), orgRef, feature); }
    @GetMapping("/entitlements/{id}") EntitlementView detail(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.detail(Principal.from(jwt), id); }
    @PostMapping("/entitlements/{id}/approve") EntitlementView approve(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody DecisionBody b) { return service.approve(Principal.from(jwt), id, b.decisionRef()); }
    @PostMapping("/entitlements/{id}/activate") EntitlementView activate(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.activate(Principal.from(jwt), id); }
    @PostMapping("/entitlements/{id}/renew") EntitlementView renew(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody RenewBody b) { return service.renew(Principal.from(jwt), id, b.validTo(), b.contractRef()); }
    @PostMapping("/entitlements/{id}/change") EntitlementView change(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ChangeBody b) { return service.change(Principal.from(jwt), id, b.seats(), b.features(), b.decisionRef()); }
    @PostMapping("/entitlements/{id}/payment-lapse") EntitlementView lapse(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ReasonBody b) { return service.recordPaymentLapse(Principal.from(jwt), id, b.reasonCode()); }
    @PostMapping("/entitlements/{id}/payment-restore") EntitlementView restore(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.restorePayment(Principal.from(jwt), id); }
    @PostMapping("/entitlements/{id}/expire") EntitlementView expire(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ReasonBody b) { return service.expire(Principal.from(jwt), id, b.reasonCode()); }
    @GetMapping("/access") Access access(@AuthenticationPrincipal Jwt jwt, @RequestParam String orgRef, @RequestParam String feature) { return service.access(Principal.from(jwt), orgRef, feature); }
    @GetMapping("/report") Report report(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate periodStart,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate periodEnd) { return service.report(Principal.from(jwt), periodStart, periodEnd); }
    @GetMapping("/report/export") org.springframework.http.ResponseEntity<byte[]> exportReport(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate periodStart,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate periodEnd) {
        return exporter.csv(Principal.from(jwt), "subscriptions-report", "subscription_licensing", () -> service.report(Principal.from(jwt), periodStart, periodEnd));
    }
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.medisentria.reporting.ReportExporter exporter;
}

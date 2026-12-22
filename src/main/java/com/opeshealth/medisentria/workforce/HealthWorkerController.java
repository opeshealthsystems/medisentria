package com.opeshealth.medisentria.workforce;

import org.springframework.http.ResponseEntity;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.workforce.HealthWorkerService.*;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/administration/health-workers")
class HealthWorkerController {
    record InviteBody(UUID workerId, String practitionerRef, String facilityRef, String cadreCode) {}
    record VerifyBody(String licenceRef, LocalDate licenceExpiry, String appointmentRef) {}
    record GrantBody(String scopeRef, LocalDate assignmentStart, LocalDate assignmentEnd) {}
    record ReasonBody(String reasonCode) {}
    private final HealthWorkerService service;
    HealthWorkerController(HealthWorkerService service) { this.service = service; }

    @PostMapping("/workers") WorkerView invite(@AuthenticationPrincipal Jwt jwt, @RequestBody InviteBody b) { return service.invite(Principal.from(jwt), b.workerId(), b.practitionerRef(), b.facilityRef(), b.cadreCode()); }
    @GetMapping("/workers") ResponseEntity<List<WorkerView>> workers(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String status, @RequestParam(required = false) String search, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.workersPage(Principal.from(jwt), status, search, cursor, limit).response(); }
    @GetMapping("/workers/{id}") WorkerView detail(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.detail(Principal.from(jwt), id); }
    @PostMapping("/workers/{id}/verify") WorkerView verify(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody VerifyBody b) { return service.verify(Principal.from(jwt), id, b.licenceRef(), b.licenceExpiry(), b.appointmentRef()); }
    @PostMapping("/workers/{id}/grant") WorkerView grant(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody GrantBody b) { return service.grantScope(Principal.from(jwt), id, b.scopeRef(), b.assignmentStart(), b.assignmentEnd()); }
    @PostMapping("/workers/{id}/licence-revocation") WorkerView revokeLicence(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ReasonBody b) { return service.revokeLicence(Principal.from(jwt), id, b.reasonCode()); }
    @PostMapping("/workers/{id}/revoke") WorkerView revoke(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ReasonBody b) { return service.revokeAssignment(Principal.from(jwt), id, b.reasonCode()); }
    @GetMapping("/workers/{id}/authority") Authority authority(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestParam String actionClass) { return service.authority(Principal.from(jwt), id, actionClass); }
    @GetMapping("/report") Report report(@AuthenticationPrincipal Jwt jwt) { return service.report(Principal.from(jwt)); }
    @GetMapping("/report/export") org.springframework.http.ResponseEntity<byte[]> exportReport(@AuthenticationPrincipal Jwt jwt) {
        return exporter.csv(Principal.from(jwt), "health-workers-report", "workforce_registry", () -> service.report(Principal.from(jwt)));
    }
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.medisentria.reporting.ReportExporter exporter;
}

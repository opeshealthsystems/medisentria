package com.opeshealth.medisentria.reporting;

import org.springframework.http.ResponseEntity;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.reporting.DashboardService.*;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/dashboard")
class DashboardController {
    record GenerateBody(UUID snapshotId, String definitionVersion, String recipientRef) {}
    record DecideBody(String decision, String approvalRef, boolean acknowledgeLimits) {}
    private final DashboardService service;
    DashboardController(DashboardService service) { this.service = service; }

    @GetMapping("/figures") Dashboard figures(@AuthenticationPrincipal Jwt jwt) { return service.dashboard(Principal.from(jwt)); }
    @PostMapping("/snapshots") SnapshotView generate(@AuthenticationPrincipal Jwt jwt, @RequestBody GenerateBody b) { return service.generate(Principal.from(jwt), b.snapshotId(), b.definitionVersion(), b.recipientRef()); }
    @GetMapping("/snapshots") ResponseEntity<List<SnapshotView>> list(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.listPage(Principal.from(jwt), cursor, limit).response(); }
    @GetMapping("/snapshots/{id}") SnapshotView detail(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.detail(Principal.from(jwt), id); }
    @PostMapping("/snapshots/{id}/decision") SnapshotView decide(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody DecideBody b) { return service.decide(Principal.from(jwt), id, b.decision(), b.approvalRef(), b.acknowledgeLimits()); }
    @PostMapping("/snapshots/{id}/export") SnapshotView export(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.export(Principal.from(jwt), id); }
}

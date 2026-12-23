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
    record GenerateBody(UUID snapshotId, String definitionVersion, String recipientRef, String from, String to, String programme, String area) {}
    record DecideBody(String decision, String approvalRef, boolean acknowledgeLimits) {}
    private final DashboardService service;
    private final DashboardExploreService explore;
    DashboardController(DashboardService service, DashboardExploreService explore) { this.service = service; this.explore = explore; }

    @GetMapping("/explore") DashboardExploreService.Explore explore(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String from, @RequestParam(required = false) String to,
        @RequestParam(required = false) String programme, @RequestParam(required = false) String area) { return explore.explore(Principal.from(jwt), from, to, programme, area); }

    @GetMapping("/figures") Dashboard figures(@AuthenticationPrincipal Jwt jwt) { return service.dashboard(Principal.from(jwt)); }
    @PostMapping("/snapshots") SnapshotView generate(@AuthenticationPrincipal Jwt jwt, @RequestBody GenerateBody b) { return service.generate(Principal.from(jwt), b.snapshotId(), b.definitionVersion(), b.recipientRef(), new Selection(b.from(), b.to(), b.programme(), b.area(), null)); }
    @GetMapping("/snapshots") ResponseEntity<List<SnapshotView>> list(@AuthenticationPrincipal Jwt jwt, com.opeshealth.medisentria.foundation.ListFilter filter, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.listPage(Principal.from(jwt), filter, cursor, limit).response(); }
    @GetMapping("/snapshots/{id}") SnapshotView detail(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.detail(Principal.from(jwt), id); }
    @PostMapping("/snapshots/{id}/decision") SnapshotView decide(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody DecideBody b) { return service.decide(Principal.from(jwt), id, b.decision(), b.approvalRef(), b.acknowledgeLimits()); }
    @PostMapping("/snapshots/{id}/export") SnapshotView export(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.export(Principal.from(jwt), id); }
}

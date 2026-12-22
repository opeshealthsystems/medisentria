package com.opeshealth.medisentria.reporting;

import org.springframework.http.ResponseEntity;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.reporting.MapService.*;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/analytics/maps")
class MapController {
    record DecideBody(String decision, String approvalRef) {}
    record ExportBody(String recipientRef) {}
    private final MapService service;
    MapController(MapService service) { this.service = service; }

    @PostMapping SnapshotView create(@AuthenticationPrincipal Jwt jwt, @RequestBody CreateCommand b) { return service.create(Principal.from(jwt), b); }
    @GetMapping ResponseEntity<List<SnapshotView>> list(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.listPage(Principal.from(jwt), cursor, limit).response(); }
    @GetMapping("/report") Report report(@AuthenticationPrincipal Jwt jwt) { return service.report(Principal.from(jwt)); }
    @GetMapping("/report/export") org.springframework.http.ResponseEntity<byte[]> exportReport(@AuthenticationPrincipal Jwt jwt) {
        return exporter.csv(Principal.from(jwt), "maps-report", "geospatial_analysis", () -> service.report(Principal.from(jwt)));
    }
    @GetMapping("/{id}") SnapshotView detail(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.detail(Principal.from(jwt), id); }
    @PostMapping("/{id}/decision") SnapshotView decide(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody DecideBody b) { return service.decide(Principal.from(jwt), id, b.decision(), b.approvalRef()); }
    @PostMapping("/{id}/export") SnapshotView export(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ExportBody b) { return service.export(Principal.from(jwt), id, b.recipientRef()); }
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.medisentria.reporting.ReportExporter exporter;
}

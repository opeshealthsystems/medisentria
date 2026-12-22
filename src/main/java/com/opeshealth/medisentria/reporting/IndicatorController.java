package com.opeshealth.medisentria.reporting;

import org.springframework.http.ResponseEntity;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.reporting.IndicatorService.*;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/analytics/indicators")
class IndicatorController {
    record DecideBody(String decision, String approvalRef) {}
    record RetireBody(String approvalRef) {}
    record GenerateBody(UUID snapshotId, String period) {}
    private final IndicatorService service;
    IndicatorController(IndicatorService service) { this.service = service; }

    @PostMapping IndicatorView define(@AuthenticationPrincipal Jwt jwt, @RequestBody DefineCommand b) { return service.define(Principal.from(jwt), b); }
    @GetMapping ResponseEntity<List<IndicatorView>> list(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.listPage(Principal.from(jwt), cursor, limit).response(); }
    @GetMapping("/report") Report report(@AuthenticationPrincipal Jwt jwt) { return service.report(Principal.from(jwt)); }
    @GetMapping("/report/export") org.springframework.http.ResponseEntity<byte[]> exportReport(@AuthenticationPrincipal Jwt jwt) {
        return exporter.csv(Principal.from(jwt), "indicators-report", "national_indicators", () -> service.report(Principal.from(jwt)));
    }
    @GetMapping("/snapshots/{id}") SnapshotView snapshot(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.snapshotDetail(Principal.from(jwt), id); }
    @GetMapping("/{id}") IndicatorView detail(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.detail(Principal.from(jwt), id); }
    @PostMapping("/{id}/fixtures") IndicatorView fixture(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody FixtureCommand b) { return service.addFixture(Principal.from(jwt), id, b); }
    @PostMapping("/{id}/decision") IndicatorView decide(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody DecideBody b) { return service.decide(Principal.from(jwt), id, b.decision(), b.approvalRef()); }
    @PostMapping("/{id}/retirement") IndicatorView retire(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody RetireBody b) { return service.retire(Principal.from(jwt), id, b.approvalRef()); }
    @PostMapping("/{id}/snapshots") SnapshotView generate(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody GenerateBody b) { return service.generate(Principal.from(jwt), b.snapshotId(), id, b.period()); }
    @GetMapping("/{id}/snapshots") ResponseEntity<List<SnapshotView>> snapshots(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.snapshotsPage(Principal.from(jwt), id, cursor, limit).response(); }
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.medisentria.reporting.ReportExporter exporter;
}

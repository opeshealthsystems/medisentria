package com.opeshealth.medisentria.reporting;

import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.reporting.FacilityMalariaReportService.*;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/programmes/malaria-facility-reports")
class FacilityMalariaReportController {
    record ReviewBody(String decision, String reason) {}
    record DecisionBody(String decision, String approvalRef) {}
    private final FacilityMalariaReportService service;
    private final ReportExporter exporter;
    FacilityMalariaReportController(FacilityMalariaReportService service, ReportExporter exporter) { this.service = service; this.exporter = exporter; }

    @GetMapping("/options") Options options(@AuthenticationPrincipal Jwt jwt) { return service.options(Principal.from(jwt)); }
    @GetMapping("/indicator-lists") ResponseEntity<List<ListView>> lists(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.lists(Principal.from(jwt), cursor, limit).response(); }
    @PostMapping("/indicator-lists") ListView proposeList(@AuthenticationPrincipal Jwt jwt, @RequestBody ListCommand b) { return service.proposeList(Principal.from(jwt), b); }
    @PostMapping("/indicator-lists/{id}/decision") ListView decideList(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody DecisionBody b) { return service.decideList(Principal.from(jwt), id, b.decision(), b.approvalRef()); }
    @GetMapping ResponseEntity<List<ReportView>> page(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String facilityCode, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.page(Principal.from(jwt), facilityCode, cursor, limit).response(); }
    @PostMapping ReportView prepare(@AuthenticationPrincipal Jwt jwt, @RequestBody PrepareCommand b) { return service.prepare(Principal.from(jwt), b); }
    @GetMapping("/{id}") ReportView detail(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.detail(Principal.from(jwt), id); }
    @PostMapping("/{id}/decision") ReportView decide(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ReviewBody b) { return service.decide(Principal.from(jwt), id, b.decision(), b.reason()); }
    @GetMapping("/{id}/export") ResponseEntity<byte[]> export(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return exporter.text(Principal.from(jwt), "facility-malaria-report", "malaria_programme", () -> service.exportCsv(Principal.from(jwt), id)); }
}

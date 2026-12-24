package com.opeshealth.medisentria.reporting;

import org.springframework.http.ResponseEntity;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.reporting.DataQualityService.*;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/reports/data-quality")
class DataQualityController {
    record AssignBody(String owner) {}
    record CorrectBody(String correctionRef) {}
    record VerifyBody(boolean accept) {}
    private final DataQualityService service;
    DataQualityController(DataQualityService service) { this.service = service; }

    @PostMapping("/detections") DetectionResult detect(@AuthenticationPrincipal Jwt jwt) { return service.detect(Principal.from(jwt)); }
    @GetMapping("/issues") ResponseEntity<List<IssueView>> list(@AuthenticationPrincipal Jwt jwt, com.opeshealth.medisentria.foundation.ListFilter filter, @RequestParam(required = false) String rule, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.listPage(Principal.from(jwt), filter, rule, cursor, limit).response(); }
    @GetMapping("/issues/{id}") IssueView detail(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.detail(Principal.from(jwt), id); }
    @PostMapping("/issues/{id}/assignment") IssueView assign(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody AssignBody b) { return service.assign(Principal.from(jwt), id, b.owner()); }
    @PostMapping("/issues/{id}/correction") IssueView correct(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody CorrectBody b) { return service.reportCorrection(Principal.from(jwt), id, b.correctionRef()); }
    @PostMapping("/issues/{id}/verification") IssueView verify(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody VerifyBody b) { return service.verify(Principal.from(jwt), id, b.accept()); }
    @GetMapping("/report") Report report(@AuthenticationPrincipal Jwt jwt) { return service.report(Principal.from(jwt)); }
    @GetMapping("/report/export") org.springframework.http.ResponseEntity<byte[]> exportReport(@AuthenticationPrincipal Jwt jwt) {
        return exporter.csv(Principal.from(jwt), "data-quality-report", "data_quality", () -> service.report(Principal.from(jwt)));
    }
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.medisentria.reporting.ReportExporter exporter;
}

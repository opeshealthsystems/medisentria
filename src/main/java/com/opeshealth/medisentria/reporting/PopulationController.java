package com.opeshealth.medisentria.reporting;

import org.springframework.http.ResponseEntity;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.reporting.PopulationService.*;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/analytics/population")
class PopulationController {
    record DecideBody(String decision, String approvalRef) {}
    private final PopulationService service;
    PopulationController(PopulationService service) { this.service = service; }

    @PostMapping VersionView propose(@AuthenticationPrincipal Jwt jwt, @RequestBody ProposeCommand b) { return service.propose(Principal.from(jwt), b); }
    @GetMapping ResponseEntity<List<VersionView>> list(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.listPage(Principal.from(jwt), cursor, limit).response(); }
    @GetMapping("/report") Report report(@AuthenticationPrincipal Jwt jwt, @RequestParam(defaultValue = "" + PopulationService.DEFAULT_STALE_YEARS) int staleYears) { return service.report(Principal.from(jwt), staleYears); }
    @GetMapping("/report/export") org.springframework.http.ResponseEntity<byte[]> exportReport(@AuthenticationPrincipal Jwt jwt, @RequestParam(defaultValue = "" + PopulationService.DEFAULT_STALE_YEARS) int staleYears) {
        return exporter.csv(Principal.from(jwt), "population-report", "population_denominators", () -> service.report(Principal.from(jwt), staleYears));
    }
    @GetMapping("/denominator") LookupView lookup(@AuthenticationPrincipal Jwt jwt, @RequestParam String areaCode, @RequestParam String ageBand, @RequestParam String sex, @RequestParam int year) {
        return service.lookup(Principal.from(jwt), areaCode, ageBand, sex, year);
    }
    @GetMapping("/{id}") VersionView detail(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.detail(Principal.from(jwt), id); }
    @PostMapping("/{id}/decision") VersionView decide(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody DecideBody b) { return service.decide(Principal.from(jwt), id, b.decision(), b.approvalRef()); }
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.medisentria.reporting.ReportExporter exporter;
}

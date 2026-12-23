package com.opeshealth.medisentria.surveillance;

import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.surveillance.LaboratoryService.*;
import java.util.List;
import org.springframework.http.ResponseEntity;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/surveillance/laboratory")
class LaboratoryController {
    record VerifyBody(String decision, String reasonCode) {}
    record LinkBody(UUID episodeId) {}
    record DenominatorBody(UUID denominatorId, String testCode, String period, int testsPerformed, String basisRef) {}
    record DecideBody(String decision, String approvalRef) {}
    private final LaboratoryService service;
    LaboratoryController(LaboratoryService service) { this.service = service; }

    @PostMapping("/results") ResultView receive(@AuthenticationPrincipal Jwt jwt, @RequestBody ReceiveCommand b) { return service.receive(Principal.from(jwt), b); }
    @GetMapping("/results") ResponseEntity<List<ResultView>> results(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.resultsPage(Principal.from(jwt), cursor, limit).response(); }
    @GetMapping("/results/{id}") ResultView detail(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.detail(Principal.from(jwt), id); }
    @PostMapping("/results/{id}/verification") ResultView verify(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody VerifyBody b) { return service.verify(Principal.from(jwt), id, b.decision(), b.reasonCode()); }
    @PostMapping("/results/{id}/withdrawal") ResultView withdraw(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody VerifyBody b) { return service.withdraw(Principal.from(jwt), id, b.reasonCode()); }
    @PostMapping("/results/{id}/episode") ResultView link(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody LinkBody b) { return service.link(Principal.from(jwt), id, b.episodeId()); }
    @PostMapping("/denominators") DenominatorView propose(@AuthenticationPrincipal Jwt jwt, @RequestBody DenominatorBody b) { return service.proposeDenominator(Principal.from(jwt), b.denominatorId(), b.testCode(), b.period(), b.testsPerformed(), b.basisRef()); }
    @GetMapping("/denominators") ResponseEntity<List<DenominatorView>> denominators(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.denominatorsPage(Principal.from(jwt), cursor, limit).response(); }
    @PostMapping("/denominators/{id}/decision") DenominatorView decide(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody DecideBody b) { return service.decideDenominator(Principal.from(jwt), id, b.decision(), b.approvalRef()); }
    @GetMapping("/report") Report report(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String period) { return service.report(Principal.from(jwt), period); }
    /** Governed aggregate CSV of the same report: gate and scope apply, then a REPORT_EXPORT audit event is appended (fail closed). */
    @GetMapping("/report/export") org.springframework.http.ResponseEntity<byte[]> exportReport(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String period) { return exporter.csv(Principal.from(jwt), "laboratory-report", "laboratory_surveillance", () -> service.report(Principal.from(jwt), period)); }
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.medisentria.reporting.ReportExporter exporter;
}

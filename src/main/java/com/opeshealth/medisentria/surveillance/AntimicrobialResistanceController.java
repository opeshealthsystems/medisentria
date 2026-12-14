package com.opeshealth.medisentria.surveillance;

import org.springframework.http.ResponseEntity;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.surveillance.AntimicrobialResistanceService.*;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/surveillance/antimicrobial-resistance")
class AntimicrobialResistanceController {
    record ReceiveBody(UUID observationId, UUID labResultId, String isolateRef, String organismCode, String antimicrobialCode, String method, String breakpointVersion, String interpretation, LocalDate collectedOn, UUID facilityRef) {}
    record ValidateBody(String decision, String reasonCode) {}
    record AggregateBody(UUID aggregateId, String period, String scopeRef, String definitionVersion) {}
    record DecisionBody(String decision, String approvalRef) {}
    private final AntimicrobialResistanceService service;
    AntimicrobialResistanceController(AntimicrobialResistanceService service) { this.service = service; }

    @PostMapping("/observations") ObservationView receive(@AuthenticationPrincipal Jwt jwt, @RequestBody ReceiveBody b) {
        return service.receive(Principal.from(jwt), new ReceiveCommand(b.observationId(), b.labResultId(), b.isolateRef(), b.organismCode(), b.antimicrobialCode(), b.method(), b.breakpointVersion(), b.interpretation(), b.collectedOn(), b.facilityRef()));
    }
    @GetMapping("/observations") ResponseEntity<List<ObservationView>> observations(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String period, @RequestParam(required = false) String state,
        @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) {
        return service.observationsPage(Principal.from(jwt), period, state, cursor, limit).response();
    }
    @GetMapping("/observations/{id}") ObservationView detail(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.detail(Principal.from(jwt), id); }
    @PostMapping("/observations/{id}/validation") ObservationView validate(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ValidateBody b) { return service.validate(Principal.from(jwt), id, b.decision(), b.reasonCode()); }
    @PostMapping("/aggregates") AggregateView submit(@AuthenticationPrincipal Jwt jwt, @RequestBody AggregateBody b) { return service.submitAggregate(Principal.from(jwt), b.aggregateId(), b.period(), b.scopeRef(), b.definitionVersion()); }
    @GetMapping("/aggregates") ResponseEntity<List<AggregateView>> aggregates(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.aggregatesPage(Principal.from(jwt), cursor, limit).response(); }
    @GetMapping("/aggregates/{id}") AggregateView aggregate(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.aggregateDetail(Principal.from(jwt), id); }
    @PostMapping("/aggregates/{id}/decision") AggregateView decide(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody DecisionBody b) { return service.decideAggregate(Principal.from(jwt), id, b.decision(), b.approvalRef()); }
    @GetMapping("/report") Report report(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String period) { return service.report(Principal.from(jwt), period); }
    @GetMapping("/report/export") org.springframework.http.ResponseEntity<byte[]> export(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String period) { return exporter.csv(Principal.from(jwt), "antimicrobial-resistance-report", "antimicrobial_resistance", () -> service.report(Principal.from(jwt), period)); }
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.medisentria.reporting.ReportExporter exporter;
}

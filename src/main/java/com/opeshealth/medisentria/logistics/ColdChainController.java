package com.opeshealth.medisentria.logistics;

import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.logistics.ColdChainService.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.springframework.http.ResponseEntity;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/logistics/cold-chain")
class ColdChainController {
    record SensorBody(String sensorRef, String locationRef) {}
    record CalibrationBody(UUID calibrationId, String calibrationRef, LocalDate validFrom, LocalDate validUntil) {}
    record LotBody(UUID lotId, String lotRef, String productRef, String locationRef) {}
    record PolicyBody(UUID policyId, String productRef, String versionLabel, BigDecimal minC, BigDecimal maxC, int maxMinutesOutside) {}
    record LinkBody(UUID linkId, String locationRef, UUID facilityRef) {}
    record PolicyDecisionBody(String decision, String approvalRef) {}
    record ReadingBody(UUID readingId, String sensorRef, String lotRef, BigDecimal reading, String unit, Instant observedAt) {}
    record QuarantineBody(UUID requestId, String reasonCode) {}
    record ResponseBody(String decision, String ref, String reasonCode) {}
    record DispositionBody(String decision, String basisRef) {}
    record ReconcileBody(String executionRef) {}
    private final ColdChainService service;
    ColdChainController(ColdChainService service) { this.service = service; }

    @PostMapping("/sensors") SensorView sensor(@AuthenticationPrincipal Jwt jwt, @RequestBody SensorBody b) { return service.registerSensor(Principal.from(jwt), b.sensorRef(), b.locationRef()); }
    @GetMapping("/sensors") ResponseEntity<List<SensorView>> sensors(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.sensorsPage(Principal.from(jwt), cursor, limit).response(); }
    @PostMapping("/sensors/{sensorRef}/calibrations") SensorView calibration(@AuthenticationPrincipal Jwt jwt, @PathVariable String sensorRef, @RequestBody CalibrationBody b) { return service.recordCalibration(Principal.from(jwt), b.calibrationId(), sensorRef, b.calibrationRef(), b.validFrom(), b.validUntil()); }
    @PostMapping("/lots") LotView lot(@AuthenticationPrincipal Jwt jwt, @RequestBody LotBody b) { return service.registerLot(Principal.from(jwt), b.lotId(), b.lotRef(), b.productRef(), b.locationRef()); }
    @GetMapping("/lots") ResponseEntity<List<LotView>> lots(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.lotsPage(Principal.from(jwt), cursor, limit).response(); }
    @PostMapping("/policies") PolicyView propose(@AuthenticationPrincipal Jwt jwt, @RequestBody PolicyBody b) { return service.proposePolicy(Principal.from(jwt), b.policyId(), b.productRef(), b.versionLabel(), b.minC(), b.maxC(), b.maxMinutesOutside()); }
    @GetMapping("/policies") ResponseEntity<List<PolicyView>> policies(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.policiesPage(Principal.from(jwt), cursor, limit).response(); }
    @PostMapping("/policies/{id}/decision") PolicyView decide(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody PolicyDecisionBody b) { return service.decidePolicy(Principal.from(jwt), id, b.decision(), b.approvalRef()); }
    @PostMapping("/links") LinkView link(@AuthenticationPrincipal Jwt jwt, @RequestBody LinkBody b) { return service.proposeLink(Principal.from(jwt), b.linkId(), b.locationRef(), b.facilityRef()); }
    @GetMapping("/links") ResponseEntity<List<LinkView>> links(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.linksPage(Principal.from(jwt), cursor, limit).response(); }
    @PostMapping("/links/{id}/decision") LinkView decideLink(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody PolicyDecisionBody b) { return service.decideLink(Principal.from(jwt), id, b.decision(), b.approvalRef()); }
    @PostMapping("/readings") ReadingView ingest(@AuthenticationPrincipal Jwt jwt, @RequestBody ReadingBody b) { return service.ingest(Principal.from(jwt), b.readingId(), b.sensorRef(), b.lotRef(), b.reading(), b.unit(), b.observedAt()); }
    @GetMapping("/readings") ResponseEntity<List<ReadingView>> readings(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String sensorRef, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.readingsPage(Principal.from(jwt), sensorRef, cursor, limit).response(); }
    @GetMapping("/alerts") List<AlertView> alerts(@AuthenticationPrincipal Jwt jwt) { return service.alerts(Principal.from(jwt)); }
    @GetMapping("/excursions") ResponseEntity<List<ExcursionView>> excursions(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.excursionsPage(Principal.from(jwt), cursor, limit).response(); }
    @GetMapping("/excursions/{id}") ExcursionView detail(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.detail(Principal.from(jwt), id); }
    @PostMapping("/excursions/{id}/quarantine-requests") ExcursionView request(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody QuarantineBody b) { return service.requestQuarantine(Principal.from(jwt), id, b.requestId(), b.reasonCode()); }
    @PostMapping("/excursions/{id}/quarantine-response") ExcursionView respond(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ResponseBody b) { return service.respondQuarantine(Principal.from(jwt), id, b.decision(), b.ref(), b.reasonCode()); }
    @PostMapping("/excursions/{id}/disposition") ExcursionView dispose(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody DispositionBody b) { return service.dispose(Principal.from(jwt), id, b.decision(), b.basisRef()); }
    @PostMapping("/excursions/{id}/reconcile") ExcursionView reconcile(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ReconcileBody b) { return service.reconcile(Principal.from(jwt), id, b.executionRef()); }
    @GetMapping("/report") Report report(@AuthenticationPrincipal Jwt jwt) { return service.report(Principal.from(jwt)); }
    /** Governed aggregate CSV of the same report: gate and scope apply, then a REPORT_EXPORT audit event is appended (fail closed). */
    @GetMapping("/report/export") org.springframework.http.ResponseEntity<byte[]> exportReport(@AuthenticationPrincipal Jwt jwt) { return exporter.csv(Principal.from(jwt), "cold-chain-report", "cold_chain_monitoring", () -> service.report(Principal.from(jwt))); }
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.medisentria.reporting.ReportExporter exporter;
}

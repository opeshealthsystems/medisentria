package com.opeshealth.medisentria.programmes;

import com.opeshealth.medisentria.foundation.Principal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

/** Typed commands only; scope comes from the verified token. No diagnosis, measurement value, medicine or dose input exists. */
@RestController
@RequestMapping("/api/v1/programmes/noncommunicable-diseases")
class NcdController {
    record EnrolBody(UUID recordId, UUID episodeId, String enrolmentRef, String carePlanRef, String facilityRef) {}
    record MonitoringBody(UUID monitoringId, String kind, String sourceEvidence, String resultCode, Instant occurredOn) {}
    record VerifyBody(String decision, String reasonCode) {}
    record FollowUpBody(UUID assignmentId, String assignee, LocalDate dueOn, String reasonCode) {}

    private final NcdService service;
    NcdController(NcdService service) { this.service = service; }

    @PostMapping("/records") NcdService.RecordView enrol(@AuthenticationPrincipal Jwt jwt, @RequestBody EnrolBody b) { return service.enrol(Principal.from(jwt), b.recordId(), b.episodeId(), b.enrolmentRef(), b.carePlanRef(), b.facilityRef()); }
    @GetMapping("/records") List<NcdService.RecordView> records(@AuthenticationPrincipal Jwt jwt, @RequestParam(defaultValue = "0") int page, @RequestParam(required = false) String show, @RequestParam(required = false) String search,
        @RequestParam(required = false) Integer limit) { return service.list(Principal.from(jwt), page, show, search, limit); }
    @GetMapping("/records/{id}") NcdService.RecordView record(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.detail(Principal.from(jwt), id); }
    @PostMapping("/records/{id}/monitoring") NcdService.RecordView monitoring(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody MonitoringBody b) { return service.addMonitoring(Principal.from(jwt), id, b.monitoringId(), b.kind(), b.sourceEvidence(), b.resultCode(), b.occurredOn()); }
    @PostMapping("/records/{id}/monitoring/{monitoringId}/verification") NcdService.RecordView verify(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @PathVariable UUID monitoringId, @RequestBody VerifyBody b) { return service.verifyMonitoring(Principal.from(jwt), id, monitoringId, b.decision(), b.reasonCode()); }
    @PostMapping("/records/{id}/follow-up") NcdService.RecordView followUp(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody FollowUpBody b) { return service.assignFollowUp(Principal.from(jwt), id, b.assignmentId(), b.assignee(), b.dueOn(), b.reasonCode()); }
    @GetMapping("/cohort") List<NcdService.Eligible> cohort(@AuthenticationPrincipal Jwt jwt) { return service.eligible(Principal.from(jwt)); }
    @GetMapping("/report") NcdService.Report report(@AuthenticationPrincipal Jwt jwt) { return service.report(Principal.from(jwt)); }
    @GetMapping("/report/export") org.springframework.http.ResponseEntity<byte[]> exportReport(@AuthenticationPrincipal Jwt jwt) { return exporter.text(Principal.from(jwt), "noncommunicable-diseases-report", NcdService.PURPOSE_NAME, () -> service.exportCsv(Principal.from(jwt))); }
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.medisentria.reporting.ReportExporter exporter;
    @GetMapping("/facilities") List<ProgrammeFacility.Option> facilities(@AuthenticationPrincipal Jwt jwt, @RequestParam(defaultValue = "0") int page) { return service.facilityOptions(Principal.from(jwt), page); }
}

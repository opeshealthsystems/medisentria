package com.opeshealth.medisentria.programmes;

import com.opeshealth.medisentria.foundation.Principal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

/** Typed commands only; scope comes from the verified token. No diagnosis, regimen, drug or dose input exists. */
@RestController
@RequestMapping("/api/v1/programmes/tuberculosis")
class TuberculosisController {
    record EnrolBody(UUID recordId, UUID episodeId, String enrolmentRef, String facilityRef) {}
    record MilestoneBody(UUID milestoneId, String kind, String sourceEvidence, String resultCode, Instant occurredOn) {}
    record DecisionBody(String decision, String reasonCode) {}
    record TransferBody(UUID transferId, String transferRef, String toFacility) {}
    record FollowUpBody(UUID assignmentId, String assignee, LocalDate dueOn, String reasonCode) {}

    private final TuberculosisService service;
    TuberculosisController(TuberculosisService service) { this.service = service; }

    @PostMapping("/records") TuberculosisService.RecordView enrol(@AuthenticationPrincipal Jwt jwt, @RequestBody EnrolBody b) { return service.enrol(Principal.from(jwt), b.recordId(), b.episodeId(), b.enrolmentRef(), b.facilityRef()); }
    @GetMapping("/records") List<TuberculosisService.RecordView> records(@AuthenticationPrincipal Jwt jwt, @RequestParam(defaultValue = "0") int page, @RequestParam(required = false) String show, @RequestParam(required = false) String search,
        @RequestParam(required = false) Integer limit) { return service.list(Principal.from(jwt), page, show, search, limit); }
    @GetMapping("/records/{id}") TuberculosisService.RecordView record(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.detail(Principal.from(jwt), id); }
    @PostMapping("/records/{id}/milestones") TuberculosisService.RecordView milestone(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody MilestoneBody b) { return service.addMilestone(Principal.from(jwt), id, b.milestoneId(), b.kind(), b.sourceEvidence(), b.resultCode(), b.occurredOn()); }
    @PostMapping("/records/{id}/milestones/{milestoneId}/verification") TuberculosisService.RecordView verify(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @PathVariable UUID milestoneId, @RequestBody DecisionBody b) { return service.verifyMilestone(Principal.from(jwt), id, milestoneId, b.decision(), b.reasonCode()); }
    @PostMapping("/records/{id}/transfers") TuberculosisService.RecordView transfer(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody TransferBody b) { return service.requestTransfer(Principal.from(jwt), id, b.transferId(), b.transferRef(), b.toFacility()); }
    @PostMapping("/records/{id}/transfers/{transferId}/acknowledgement") TuberculosisService.RecordView acknowledge(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @PathVariable UUID transferId, @RequestBody DecisionBody b) { return service.acknowledgeTransfer(Principal.from(jwt), id, transferId, b.decision(), b.reasonCode()); }
    @PostMapping("/records/{id}/follow-up") TuberculosisService.RecordView followUp(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody FollowUpBody b) { return service.assignFollowUp(Principal.from(jwt), id, b.assignmentId(), b.assignee(), b.dueOn(), b.reasonCode()); }
    @GetMapping("/eligible-episodes") List<TuberculosisService.Eligible> eligible(@AuthenticationPrincipal Jwt jwt) { return service.eligible(Principal.from(jwt)); }
    @GetMapping("/report") TuberculosisService.Report report(@AuthenticationPrincipal Jwt jwt) { return service.report(Principal.from(jwt)); }
    @GetMapping("/report/export") org.springframework.http.ResponseEntity<byte[]> exportReport(@AuthenticationPrincipal Jwt jwt) { return exporter.text(Principal.from(jwt), "tuberculosis-report", TuberculosisService.PURPOSE_NAME, () -> service.exportCsv(Principal.from(jwt))); }
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.medisentria.reporting.ReportExporter exporter;
}

package com.opeshealth.medisentria.programmes;

import com.opeshealth.medisentria.foundation.Principal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

/** Typed commands only; scope comes from the verified token. No diagnosis, regimen or dose input exists. */
@RestController
@RequestMapping("/api/v1/programmes/hiv")
class HivController {
    record EnrolBody(UUID recordId, UUID episodeId, String enrolmentRef, String facilityRef) {}
    record MilestoneBody(UUID milestoneId, String kind, String sourceEvidence, String resultCode, Instant occurredOn) {}
    record VerifyBody(String decision, String reasonCode) {}
    record FollowUpBody(UUID assignmentId, String assignee, LocalDate dueOn, String reasonCode) {}

    private final HivService service;
    HivController(HivService service) { this.service = service; }

    @PostMapping("/records") HivService.RecordView enrol(@AuthenticationPrincipal Jwt jwt, @RequestBody EnrolBody b) { return service.enrol(Principal.from(jwt), b.recordId(), b.episodeId(), b.enrolmentRef(), b.facilityRef()); }
    @GetMapping("/records") List<HivService.RecordView> records(@AuthenticationPrincipal Jwt jwt, @RequestParam(defaultValue = "0") int page, @RequestParam(required = false) String show, @RequestParam(required = false) String search,
        @RequestParam(required = false) Integer limit) { return service.list(Principal.from(jwt), page, show, search, limit); }
    @GetMapping("/records/{id}") HivService.RecordView record(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.detail(Principal.from(jwt), id); }
    @PostMapping("/records/{id}/milestones") HivService.RecordView milestone(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody MilestoneBody b) { return service.addMilestone(Principal.from(jwt), id, b.milestoneId(), b.kind(), b.sourceEvidence(), b.resultCode(), b.occurredOn()); }
    @PostMapping("/records/{id}/milestones/{milestoneId}/verification") HivService.RecordView verify(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @PathVariable UUID milestoneId, @RequestBody VerifyBody b) { return service.verifyMilestone(Principal.from(jwt), id, milestoneId, b.decision(), b.reasonCode()); }
    @PostMapping("/records/{id}/follow-up") HivService.RecordView followUp(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody FollowUpBody b) { return service.assignFollowUp(Principal.from(jwt), id, b.assignmentId(), b.assignee(), b.dueOn(), b.reasonCode()); }
    @GetMapping("/eligible-episodes") List<HivService.Eligible> eligible(@AuthenticationPrincipal Jwt jwt) { return service.eligible(Principal.from(jwt)); }
    @GetMapping("/report") HivService.Report report(@AuthenticationPrincipal Jwt jwt) { return service.report(Principal.from(jwt)); }
    @GetMapping("/report/export") org.springframework.http.ResponseEntity<byte[]> exportReport(@AuthenticationPrincipal Jwt jwt) { return exporter.text(Principal.from(jwt), "hiv-report", HivService.PURPOSE_NAME, () -> service.exportCsv(Principal.from(jwt))); }
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.medisentria.reporting.ReportExporter exporter;
    @GetMapping("/facilities") List<ProgrammeFacility.Option> facilities(@AuthenticationPrincipal Jwt jwt, @RequestParam(defaultValue = "0") int page) { return service.facilityOptions(Principal.from(jwt), page); }
}

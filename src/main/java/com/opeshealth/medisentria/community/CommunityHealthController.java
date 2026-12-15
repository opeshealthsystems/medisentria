package com.opeshealth.medisentria.community;

import org.springframework.http.ResponseEntity;
import com.opeshealth.medisentria.community.CommunityHealthService.*;
import com.opeshealth.medisentria.foundation.Principal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/community/health-workers")
class CommunityHealthController {
    record AssignBody(UUID taskId, UUID workerId, String catchmentRef, String householdLink, LocalDate dueDate) {}
    record CaptureBody(Instant visitTime, Instant capturedAt, UUID deviceRef, String outcomeCode, String signature) {}
    record ReferBody(String referralRef, String channel) {}
    record AckBody(String referralRef) {}
    record ReviewBody(String decision) {}
    private final CommunityHealthService service;
    CommunityHealthController(CommunityHealthService service) { this.service = service; }

    @PostMapping("/tasks") TaskView assign(@AuthenticationPrincipal Jwt jwt, @RequestBody AssignBody b) { return service.assign(Principal.from(jwt), b.taskId(), b.workerId(), b.catchmentRef(), b.householdLink(), b.dueDate()); }
    @GetMapping("/tasks") ResponseEntity<List<TaskView>> tasks(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String status, @RequestParam(required = false) String search, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.tasksPage(Principal.from(jwt), status, search, cursor, limit).response(); }
    @GetMapping("/tasks/{id}") TaskView detail(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.detail(Principal.from(jwt), id); }
    @PostMapping("/tasks/{id}/visit") TaskView capture(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody CaptureBody b) { return service.captureVisit(Principal.from(jwt), id, b.visitTime(), b.capturedAt(), b.deviceRef(), b.outcomeCode(), b.signature()); }
    @PostMapping("/tasks/{id}/referrals") TaskView refer(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ReferBody b) { return service.refer(Principal.from(jwt), id, b.referralRef(), b.channel()); }
    @PostMapping("/tasks/{id}/referrals/acknowledge") TaskView ack(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody AckBody b) { return service.acknowledge(Principal.from(jwt), id, b.referralRef()); }
    @PostMapping("/tasks/{id}/review") TaskView review(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ReviewBody b) { return service.review(Principal.from(jwt), id, b.decision()); }
    @GetMapping("/report") Report report(@AuthenticationPrincipal Jwt jwt) { return service.report(Principal.from(jwt)); }
    @GetMapping("/report/export") org.springframework.http.ResponseEntity<byte[]> export(@AuthenticationPrincipal Jwt jwt) { return exporter.csv(Principal.from(jwt), "community-health-workers-report", "community_health", () -> service.report(Principal.from(jwt))); }
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.medisentria.reporting.ReportExporter exporter;
}

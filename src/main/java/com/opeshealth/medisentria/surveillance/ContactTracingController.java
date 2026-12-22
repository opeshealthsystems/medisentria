package com.opeshealth.medisentria.surveillance;

import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.surveillance.ContactTracingService.*;
import java.time.LocalDate;
import java.util.List;
import org.springframework.http.ResponseEntity;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/surveillance/contacts")
class ContactTracingController {
    record CreateBody(UUID contactId, String personLink, LocalDate exposureDate, String exposureKind, String purposeRef, LocalDate retentionUntil) {}
    record AssignBody(UUID assignmentId, String assignee) {}
    record OutcomeBody(UUID outcomeId, String outcome, String noteRef) {}
    record CloseBody(String reasonCode) {}
    private final ContactTracingService service;
    ContactTracingController(ContactTracingService service) { this.service = service; }

    record PurposeDecisionBody(String decision, String approvalRef) {}
    @PostMapping("/purposes") PurposeView proposePurpose(@AuthenticationPrincipal Jwt jwt, @RequestBody PurposeCommand b) { return service.proposePurpose(Principal.from(jwt), b); }
    @GetMapping("/purposes") ResponseEntity<List<PurposeView>> purposes(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.purposesPage(Principal.from(jwt), cursor, limit).response(); }
    @PostMapping("/purposes/{id}/decision") PurposeView decidePurpose(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody PurposeDecisionBody b) { return service.decidePurpose(Principal.from(jwt), id, b.decision(), b.approvalRef()); }
    @PostMapping("/retention-runs") RetentionRun applyRetention(@AuthenticationPrincipal Jwt jwt) { return service.applyRetention(Principal.from(jwt)); }
    @GetMapping("/sets") ResponseEntity<List<SetView>> sets(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.setsPage(Principal.from(jwt), cursor, limit).response(); }
    @GetMapping("/assigned") ResponseEntity<List<ContactView>> assigned(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.assignedPage(Principal.from(jwt), cursor, limit).response(); }
    @GetMapping("/report") Report report(@AuthenticationPrincipal Jwt jwt) { return service.report(Principal.from(jwt)); }
    @GetMapping("/report/published") ContactTracingService.PublishedReport published(@AuthenticationPrincipal Jwt jwt) { return service.publishedReport(Principal.from(jwt)); }
    @GetMapping("/incidents/{incidentId}") ResponseEntity<IncidentContacts> forIncident(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID incidentId, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.forIncidentPage(Principal.from(jwt), incidentId, cursor, limit).response(); }
    @PostMapping("/incidents/{incidentId}/contacts") ContactView create(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID incidentId, @RequestBody CreateBody b) {
        return service.create(Principal.from(jwt), b.contactId(), incidentId, b.personLink(), b.exposureDate(), b.exposureKind(), b.purposeRef(), b.retentionUntil());
    }
    @PostMapping("/incidents/{incidentId}/close") SetView close(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID incidentId, @RequestBody CloseBody b) { return service.close(Principal.from(jwt), incidentId, b.reasonCode()); }
    @GetMapping("/{contactId}") ContactView detail(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID contactId) { return service.detail(Principal.from(jwt), contactId); }
    @PostMapping("/{contactId}/assignments") ContactView assign(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID contactId, @RequestBody AssignBody b) { return service.assign(Principal.from(jwt), contactId, b.assignmentId(), b.assignee()); }
    @PostMapping("/{contactId}/outcomes") ContactView outcome(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID contactId, @RequestBody OutcomeBody b) { return service.recordOutcome(Principal.from(jwt), contactId, b.outcomeId(), b.outcome(), b.noteRef()); }
    @PostMapping("/{contactId}/escalation/acknowledge") ContactView acknowledge(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID contactId) { return service.acknowledgeEscalation(Principal.from(jwt), contactId); }
    /** Governed aggregate CSV of the same report: gate and scope apply, then a REPORT_EXPORT audit event is appended (fail closed). */
    @GetMapping("/report/export") org.springframework.http.ResponseEntity<byte[]> exportReport(@AuthenticationPrincipal Jwt jwt) { return exporter.csv(Principal.from(jwt), "contacts-report", "contact_tracing", () -> service.publishedReport(Principal.from(jwt))); }
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.medisentria.reporting.ReportExporter exporter;
}

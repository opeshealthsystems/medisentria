package com.opeshealth.medisentria.civilregistration;

import org.springframework.http.ResponseEntity;
import com.opeshealth.medisentria.civilregistration.CivilRegistrationService.*;
import com.opeshealth.medisentria.foundation.Principal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/integrations/civil-registration")
class CivilRegistrationController {
    record PrepareBody(UUID noticeId, String noticeRef, String eventType, LocalDate eventDate, String personLink, UUID mortalityRecordId, String evidenceRef, String recipientRef, UUID correctsNoticeId, UUID facilityRef) {}
    record ValidateBody(String issuerRef) {}
    record SendBody(UUID attemptId) {}
    record ReceiptBody(UUID receiptId, String noticeRef, String outcome, String registrationReference, String reasonCode, String eventType, LocalDate eventDate, String registryPersonLink) {}
    private final CivilRegistrationService service;
    CivilRegistrationController(CivilRegistrationService service) { this.service = service; }

    @PostMapping("/notices") NoticeView prepare(@AuthenticationPrincipal Jwt jwt, @RequestBody PrepareBody b) { return service.prepare(Principal.from(jwt), b.noticeId(), b.noticeRef(), b.eventType(), b.eventDate(), b.personLink(), b.mortalityRecordId(), b.evidenceRef(), b.recipientRef(), b.correctsNoticeId(), b.facilityRef()); }
    @GetMapping("/notices") ResponseEntity<List<Summary>> notices(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String state, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.noticesPage(Principal.from(jwt), state, cursor, limit).response(); }
    @GetMapping("/notices/{id}") NoticeView detail(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.detail(Principal.from(jwt), id); }
    @PostMapping("/notices/{id}/validation") NoticeView validate(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ValidateBody b) { return service.validate(Principal.from(jwt), id, b.issuerRef()); }
    @PostMapping("/notices/{id}/dispatch") NoticeView send(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody SendBody b) { return service.send(Principal.from(jwt), id, b.attemptId()); }
    @PostMapping("/receipts") ReceiptView receive(@AuthenticationPrincipal Jwt jwt, @RequestBody ReceiptBody b) { return service.receive(Principal.from(jwt), b.receiptId(), b.noticeRef(), b.outcome(), b.registrationReference(), b.reasonCode(), b.eventType(), b.eventDate(), b.registryPersonLink()); }
    @GetMapping("/receipts") ResponseEntity<List<ReceiptView>> quarantined(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.quarantinedPage(Principal.from(jwt), cursor, limit).response(); }
    @GetMapping("/report") Report report(@AuthenticationPrincipal Jwt jwt) { return service.report(Principal.from(jwt)); }
    @GetMapping("/report/export") org.springframework.http.ResponseEntity<byte[]> export(@AuthenticationPrincipal Jwt jwt) { return exporter.csv(Principal.from(jwt), "civil-registration-report", "civil_registration", () -> service.report(Principal.from(jwt))); }
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.medisentria.reporting.ReportExporter exporter;
}

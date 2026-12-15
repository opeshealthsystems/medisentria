package com.opeshealth.medisentria.surveillance;

import org.springframework.http.ResponseEntity;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.surveillance.MortalityService.*;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/surveillance/mortality")
class MortalityController {
    record ReceiveBody(UUID recordId, String recordRef, UUID episodeId, UUID outcomeId, String outcome, Instant eventTime, String evidenceKind, String evidenceRef, Integer sourceVersion) {}
    record CorrectBody(UUID outcomeId, UUID supersedesOutcomeId, String outcome, Instant eventTime, String evidenceKind, String evidenceRef, Integer sourceVersion, String reasonCode) {}
    record CertifyBody(UUID certificateId, UUID supersedesCertificateId, String reasonCode, String certifierRef, String manner, String pregnancy, String autopsy, List<MortalityRules.Line> lines) {}
    record CodeBody(UUID codingId, UUID certificateId, UUID releaseId, UUID supersedesCodingId, String reasonCode, String underlyingCauseCode, List<String> contributing) {}
    record ReviewBody(UUID reviewId, String finding, String reviewRef) {}
    private final MortalityService service;
    MortalityController(MortalityService service) { this.service = service; }

    @PostMapping("/records") RecordView receive(@AuthenticationPrincipal Jwt jwt, @RequestBody ReceiveBody b) { return service.receive(Principal.from(jwt), b.recordId(), b.recordRef(), b.episodeId(), b.outcomeId(), b.outcome(), b.eventTime(), b.evidenceKind(), b.evidenceRef(), b.sourceVersion()); }
    @GetMapping("/records") ResponseEntity<List<Summary>> records(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String status, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.recordsPage(Principal.from(jwt), status, cursor, limit).response(); }
    @GetMapping("/records/{id}") RecordView detail(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.detail(Principal.from(jwt), id); }
    @PostMapping("/records/{id}/outcomes") RecordView correct(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody CorrectBody b) { return service.correctOutcome(Principal.from(jwt), id, b.outcomeId(), b.supersedesOutcomeId(), b.outcome(), b.eventTime(), b.evidenceKind(), b.evidenceRef(), b.sourceVersion(), b.reasonCode()); }
    @PostMapping("/records/{id}/certificates") RecordView certify(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody CertifyBody b) { return service.certify(Principal.from(jwt), id, b.certificateId(), b.supersedesCertificateId(), b.reasonCode(), b.certifierRef(), b.manner(), b.pregnancy(), b.autopsy(), b.lines()); }
    @PostMapping("/records/{id}/codings") RecordView code(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody CodeBody b) { return service.code(Principal.from(jwt), id, b.codingId(), b.certificateId(), b.releaseId(), b.supersedesCodingId(), b.reasonCode(), b.underlyingCauseCode(), b.contributing()); }
    @PostMapping("/records/{id}/reviews") RecordView review(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ReviewBody b) { return service.review(Principal.from(jwt), id, b.reviewId(), b.finding(), b.reviewRef()); }
    @GetMapping("/definition") MccdDefinition.Definition definition(@AuthenticationPrincipal Jwt jwt) { return service.definition(Principal.from(jwt)); }
    @GetMapping("/report") Report report(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) Instant from, @RequestParam(required = false) Instant to) { return service.report(Principal.from(jwt), from, to); }
    @GetMapping("/report/export") org.springframework.http.ResponseEntity<byte[]> export(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) Instant from, @RequestParam(required = false) Instant to) { return exporter.csv(Principal.from(jwt), "mortality-report", "mortality_surveillance", () -> service.report(Principal.from(jwt), from, to)); }
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.medisentria.reporting.ReportExporter exporter;
}

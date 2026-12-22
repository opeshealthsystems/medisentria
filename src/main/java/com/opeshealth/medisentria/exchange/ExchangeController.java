package com.opeshealth.medisentria.exchange;

import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.exchange.ExchangeService.*;
import java.time.Instant;
import java.util.List;
import org.springframework.http.ResponseEntity;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/integrations/exchanges")
class ExchangeController {
    record InboundBody(String sourceNamespace, String eventId, String sourceRef, int sourceVersion, String contractVersion, String payload, String hash) {}
    record OutboundBody(UUID eventId, String destination, String purpose, String contractVersion, String payload) {}
    record AttemptBody(UUID attemptId) {}
    record AckBody(String receiptRef) {}
    private final ExchangeService service;
    ExchangeController(ExchangeService service) { this.service = service; }

    @PostMapping("/inbound") Receipt receive(@AuthenticationPrincipal Jwt jwt, @RequestBody InboundBody b) { return service.receive(Principal.from(jwt), b.sourceNamespace(), b.eventId(), b.sourceRef(), b.sourceVersion(), b.contractVersion(), b.payload(), b.hash()); }
    @PostMapping("/inbound/redrive") int redrive(@AuthenticationPrincipal Jwt jwt) { return service.redriveInbox(Principal.from(jwt)); }
    @GetMapping("/inbound") ResponseEntity<List<InboxView>> inbox(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.inboxPage(Principal.from(jwt), cursor, limit).response(); }
    @PostMapping("/outbound") OutboxView enqueue(@AuthenticationPrincipal Jwt jwt, @RequestBody OutboundBody b) { return service.enqueue(Principal.from(jwt), b.eventId(), b.destination(), b.purpose(), b.contractVersion(), b.payload()); }
    @GetMapping("/outbound") ResponseEntity<List<OutboxView>> outbox(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.outboxPage(Principal.from(jwt), cursor, limit).response(); }
    @GetMapping("/outbound/{id}") OutboxView outboxDetail(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.outboxDetail(Principal.from(jwt), id); }
    @PostMapping("/outbound/{id}/delivery") OutboxView deliver(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody AttemptBody b) { return service.deliver(Principal.from(jwt), id, b.attemptId()); }
    @PostMapping("/outbound/{id}/requeue") OutboxView requeue(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.requeue(Principal.from(jwt), id); }
    @PostMapping("/outbound/{id}/acknowledgement") OutboxView ack(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody AckBody b) { return service.acknowledge(Principal.from(jwt), id, b.receiptRef()); }
    @GetMapping("/report") Report report(@AuthenticationPrincipal Jwt jwt) { return service.report(Principal.from(jwt)); }
    @GetMapping("/report/export") org.springframework.http.ResponseEntity<byte[]> exportReport(@AuthenticationPrincipal Jwt jwt) {
        return exporter.csv(Principal.from(jwt), "exchanges-report", "data_exchange", () -> service.report(Principal.from(jwt)));
    }
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.medisentria.reporting.ReportExporter exporter;
}

package com.opeshealth.medisentria.notifications;

import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.notifications.NotificationService.*;
import java.time.Instant;
import java.util.List;
import org.springframework.http.ResponseEntity;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/administration/notifications")
class NotificationController {
    record TemplateBody(UUID templateId, String templateKey, int version, String channelClass, String bodyEn, String bodyFr) {}
    record DecideBody(String decision, String approvalRef) {}
    record ConsentBody(String recipientRef, String channel, String state, String evidenceRef) {}
    record QueueBody(UUID messageId, UUID templateId, String recipientRef, String address, String channel, Instant expiresAt, Instant ackBy, Map<String, String> params) {}
    record AttemptBody(UUID attemptId) {}
    record ReceiptBody(String deliveryRef) {}
    record EscalateBody(String toRecipient) {}
    private final NotificationService service;
    NotificationController(NotificationService service) { this.service = service; }

    @PostMapping("/templates") TemplateView propose(@AuthenticationPrincipal Jwt jwt, @RequestBody TemplateBody b) { return service.proposeTemplate(Principal.from(jwt), b.templateId(), b.templateKey(), b.version(), b.channelClass(), b.bodyEn(), b.bodyFr()); }
    @GetMapping("/templates") ResponseEntity<List<TemplateView>> templates(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.templatesPage(Principal.from(jwt), cursor, limit).response(); }
    @PostMapping("/templates/{id}/decision") TemplateView decide(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody DecideBody b) { return service.decideTemplate(Principal.from(jwt), id, b.decision(), b.approvalRef()); }
    @PostMapping("/consents") void consent(@AuthenticationPrincipal Jwt jwt, @RequestBody ConsentBody b) { service.recordConsent(Principal.from(jwt), b.recipientRef(), b.channel(), b.state(), b.evidenceRef()); }
    @PostMapping("/messages") MessageView queue(@AuthenticationPrincipal Jwt jwt, @RequestBody QueueBody b) { return service.queue(Principal.from(jwt), b.messageId(), b.templateId(), b.recipientRef(), b.address(), b.channel(), b.expiresAt(), b.ackBy(), b.params()); }
    @GetMapping("/messages") ResponseEntity<List<MessageView>> list(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.listPage(Principal.from(jwt), cursor, limit).response(); }
    @GetMapping("/messages/{id}") MessageView detail(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestParam(defaultValue = "en") String lang) { return service.detail(Principal.from(jwt), id, lang); }
    @PostMapping("/messages/{id}/dispatch") MessageView dispatch(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody AttemptBody b) { return service.dispatch(Principal.from(jwt), id, b.attemptId()); }
    @PostMapping("/messages/{id}/receipt") MessageView receipt(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ReceiptBody b) { return service.recordReceipt(Principal.from(jwt), id, b.deliveryRef()); }
    @PostMapping("/messages/{id}/acknowledgement") MessageView ack(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.acknowledge(Principal.from(jwt), id); }
    @PostMapping("/messages/{id}/escalation") MessageView escalate(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody EscalateBody b) { return service.escalate(Principal.from(jwt), id, b.toRecipient()); }
    @GetMapping("/inbox") ResponseEntity<List<MessageView>> inbox(@AuthenticationPrincipal Jwt jwt, @RequestParam(defaultValue = "en") String lang, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.inboxPage(Principal.from(jwt), lang, cursor, limit).response(); }
    @GetMapping("/report") Report report(@AuthenticationPrincipal Jwt jwt) { return service.report(Principal.from(jwt)); }
    @GetMapping("/report/export") org.springframework.http.ResponseEntity<byte[]> exportReport(@AuthenticationPrincipal Jwt jwt) {
        return exporter.csv(Principal.from(jwt), "notifications-report", "communication", () -> service.report(Principal.from(jwt)));
    }
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.medisentria.reporting.ReportExporter exporter;
}

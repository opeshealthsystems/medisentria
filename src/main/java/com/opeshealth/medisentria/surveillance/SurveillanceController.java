package com.opeshealth.medisentria.surveillance;

import com.opeshealth.medisentria.foundation.Principal;
import java.util.List;
import org.springframework.http.ResponseEntity;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

/** Typed commands for each material transition; no generic create/update. Scope comes from the verified token only. */
@RestController
@RequestMapping("/api/v1/surveillance")
class SurveillanceController {
    record DecisionBody(String decision, String approvalRef) {}
    record ClassifyBody(String classification) {}
    record ReasonBody(String reasonCode) {}
    record SendBody(String route) {}
    record ReceiptBody(String receiptRef) {}

    record SplitBody(UUID episodeId, String reasonCode) {}
    record CorrectBody(String classification, String reasonCode) {}

    private final SurveillanceService service;
    private final EpisodeService episodes;
    SurveillanceController(SurveillanceService service, EpisodeService episodes) { this.service = service; this.episodes = episodes; }

    @PostMapping("/policies") SurveillanceService.PolicyView propose(@AuthenticationPrincipal Jwt jwt, @RequestBody SurveillanceService.PolicyCommand body) { return service.proposePolicy(Principal.from(jwt), body); }
    @PostMapping("/policies/{id}/decision") SurveillanceService.PolicyView decide(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody DecisionBody body) { return service.decidePolicy(Principal.from(jwt), id, body.decision(), body.approvalRef()); }
    @GetMapping("/policies") ResponseEntity<List<SurveillanceService.PolicyView>> policies(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.policiesPage(Principal.from(jwt), cursor, limit).response(); }

    @PostMapping("/signals") SurveillanceService.SignalView ingest(@AuthenticationPrincipal Jwt jwt, @RequestBody SurveillanceService.IngestCommand body) { return service.ingest(Principal.from(jwt), body); }
    @PostMapping("/signals/{id}/reevaluation") SurveillanceService.SignalView reevaluate(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.reevaluate(Principal.from(jwt), id); }
    @PostMapping("/signals/{id}/classification") SurveillanceService.SignalView classify(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ClassifyBody body) { return service.classify(Principal.from(jwt), id, body.classification()); }
    @PostMapping("/signals/{id}/retraction") SurveillanceService.SignalView retract(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ReasonBody body) { return service.retract(Principal.from(jwt), id, body.reasonCode()); }
    @GetMapping("/signals") ResponseEntity<List<SurveillanceService.SignalView>> signals(@AuthenticationPrincipal Jwt jwt, com.opeshealth.medisentria.foundation.ListFilter filter, @RequestParam(required = false) String state, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.signalsPage(Principal.from(jwt), state, filter, cursor, limit).response(); }
    @GetMapping("/signals/{id}") SurveillanceService.SignalView signal(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.signalDetail(Principal.from(jwt), id); }

    @PostMapping("/notifications") SurveillanceService.NotificationView prepare(@AuthenticationPrincipal Jwt jwt, @RequestBody SurveillanceService.PrepareCommand body) { return service.prepare(Principal.from(jwt), body); }
    @PostMapping("/notifications/{id}/dispatch") SurveillanceService.NotificationView send(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody SendBody body) { return service.send(Principal.from(jwt), id, body.route()); }
    /** Sends what is queued and due now. Its own path word, so it can never be taken for a notification id. */
    @PostMapping("/notification-deliveries") NotificationDeliveryService.RunResult sendWaiting(@AuthenticationPrincipal Jwt jwt) { return deliveries.sendWaiting(Principal.from(jwt)); }
    @org.springframework.beans.factory.annotation.Autowired private NotificationDeliveryService deliveries;
    @PostMapping("/notifications/{id}/receipt") SurveillanceService.NotificationView acknowledge(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ReceiptBody body) { return service.acknowledge(Principal.from(jwt), id, body.receiptRef()); }
    @PostMapping("/notifications/{id}/escalation") SurveillanceService.NotificationView escalate(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ReasonBody body) { return service.escalate(Principal.from(jwt), id, body.reasonCode()); }
    @GetMapping("/signals/{id}/person") PersonCheckService.PersonCheck person(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return persons.check(Principal.from(jwt), id); }
    @org.springframework.beans.factory.annotation.Autowired private PersonCheckService persons;
    @GetMapping("/signals/{id}/evidence") CaseEvidenceService.EvidenceView evidence(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return evidence.evidence(Principal.from(jwt), id); }
    @PostMapping("/signals/{id}/evidence-review") CaseEvidenceService.EvidenceView review(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody CaseEvidenceService.ReviewCommand body) { return evidence.review(Principal.from(jwt), id, body); }
    @GetMapping("/evidence-reviews") ResponseEntity<List<CaseEvidenceService.ReviewItem>> evidenceReviews(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return evidence.reviewsPage(Principal.from(jwt), cursor, limit).response(); }
    @org.springframework.beans.factory.annotation.Autowired private CaseEvidenceService evidence;
    @GetMapping("/signals/{id}/follow-up") CaseMessageService.FollowUp followUp(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return messages.followUp(Principal.from(jwt), id); }
    @PostMapping("/signals/{id}/severity") CaseMessageService.FollowUp severity(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody SeverityBody body) { return messages.severity(Principal.from(jwt), id, body.severity()); }
    @PostMapping("/signals/{id}/correction-requests") CaseMessageService.FollowUp askCorrection(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody CorrectionRequestBody body) { return messages.requestCorrection(Principal.from(jwt), id, body.messageId(), body.reasonCode()); }
    @GetMapping("/case-messages") ResponseEntity<List<CaseMessageService.MessageView>> caseMessages(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return messages.waiting(Principal.from(jwt), cursor, limit).response(); }
    @PostMapping("/case-messages/{id}/answer") CaseMessageService.FollowUp answer(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody CaseMessageService.AnswerCommand body) { return messages.answer(Principal.from(jwt), id, body); }
    @org.springframework.beans.factory.annotation.Autowired private CaseMessageService messages;
    record SeverityBody(String severity) {}
    record CorrectionRequestBody(UUID messageId, String reasonCode) {}
    @GetMapping("/case-suggestions") ResponseEntity<List<CaseSuggestionService.SuggestionView>> suggestions(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String state, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return suggestions.suggestionsPage(Principal.from(jwt), state, cursor, limit).response(); }
    @PostMapping("/case-suggestions/{id}/acceptance") CaseSuggestionService.SuggestionView accept(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody CaseSuggestionService.AcceptCommand body) { return suggestions.accept(Principal.from(jwt), id, body); }
    @PostMapping("/case-suggestions/{id}/dismissal") CaseSuggestionService.SuggestionView dismiss(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ReasonBody body) { return suggestions.dismiss(Principal.from(jwt), id, body.reasonCode()); }
    @GetMapping("/laboratory-links") ResponseEntity<List<CaseSuggestionService.LinkView>> links(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return suggestions.linksPage(Principal.from(jwt), cursor, limit).response(); }
    @PostMapping("/laboratory-links") CaseSuggestionService.LinkView proposeLink(@AuthenticationPrincipal Jwt jwt, @RequestBody CaseSuggestionService.LinkCommand body) { return suggestions.proposeLink(Principal.from(jwt), body); }
    @PostMapping("/laboratory-links/{id}/decision") CaseSuggestionService.LinkView decideLink(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody DecisionBody body) { return suggestions.decideLink(Principal.from(jwt), id, body.decision(), body.approvalRef()); }
    @org.springframework.beans.factory.annotation.Autowired private CaseSuggestionService suggestions;
    @GetMapping("/notifications") ResponseEntity<List<SurveillanceService.NotificationView>> notifications(@AuthenticationPrincipal Jwt jwt, com.opeshealth.medisentria.foundation.ListFilter filter, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.notificationsPage(Principal.from(jwt), filter, cursor, limit).response(); }
    @GetMapping("/notifications/{id}") SurveillanceService.NotificationView notification(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.notificationDetail(Principal.from(jwt), id); }
    @GetMapping("/report") SurveillanceService.Report report(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String from, @RequestParam(required = false) String to) { return service.report(Principal.from(jwt), new com.opeshealth.medisentria.foundation.ListFilter(from, to, null, null)); }

    /** Open notifications and owed facility reports, nearest deadline first. */
    @GetMapping("/work") ResponseEntity<List<SurveillanceWorkService.WorkItem>> work(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return work.workPage(Principal.from(jwt), cursor, limit).response(); }
    /** Active facilities whose surveillance data is missing. */
    @GetMapping("/sources") SurveillanceWorkService.Sources sources(@AuthenticationPrincipal Jwt jwt) { return work.sources(Principal.from(jwt)); }
    @org.springframework.beans.factory.annotation.Autowired private SurveillanceWorkService work;

    /** Corrections owed to an authority that nobody has finished; with a notification id, all of that notification's corrections. */
    @GetMapping("/notification-corrections") ResponseEntity<List<NotificationCorrectionService.CorrectionView>> corrections(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) UUID notificationId, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return corrections.page(Principal.from(jwt), notificationId, cursor, limit).response(); }
    @PostMapping("/notification-corrections/{id}/dispatch") NotificationCorrectionService.CorrectionView sendCorrection(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody SendBody body) { return corrections.send(Principal.from(jwt), id, body.route()); }
    @PostMapping("/notification-corrections/{id}/receipt") NotificationCorrectionService.CorrectionView correctionReceipt(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ReceiptBody body) { return corrections.acknowledge(Principal.from(jwt), id, body.receiptRef()); }
    @org.springframework.beans.factory.annotation.Autowired private NotificationCorrectionService corrections;

    /** Which notifications the system prepares, and to whom corrections go out, by itself: proposed by one person, approved by another. */
    @GetMapping("/notification-settings") ResponseEntity<List<NotificationAutomationService.SettingView>> notificationSettings(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return automation.page(Principal.from(jwt), cursor, limit).response(); }
    @PostMapping("/notification-settings") NotificationAutomationService.SettingView proposeSetting(@AuthenticationPrincipal Jwt jwt, @RequestBody NotificationAutomationService.SettingCommand body) { return automation.propose(Principal.from(jwt), body); }
    @PostMapping("/notification-settings/{id}/decision") NotificationAutomationService.SettingView decideSetting(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody DecisionBody body) { return automation.decide(Principal.from(jwt), id, body.decision(), body.approvalRef()); }
    @org.springframework.beans.factory.annotation.Autowired private NotificationAutomationService automation;

    @PostMapping("/episodes") EpisodeService.EpisodeView attach(@AuthenticationPrincipal Jwt jwt, @RequestBody EpisodeService.AttachCommand body) { return episodes.attach(Principal.from(jwt), body); }
    @PostMapping("/signals/{id}/split") EpisodeService.EpisodeView split(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody SplitBody body) { return episodes.split(Principal.from(jwt), id, body.episodeId(), body.reasonCode()); }
    @GetMapping("/signals/{id}/episode-candidates") List<UUID> candidates(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return episodes.candidateEpisodes(Principal.from(jwt), id); }
    @PostMapping("/episodes/{id}/correction") EpisodeService.EpisodeView correct(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody CorrectBody body) { return episodes.correct(Principal.from(jwt), id, body.classification(), body.reasonCode()); }
    @GetMapping("/episodes") ResponseEntity<List<EpisodeService.EpisodeView>> episodeList(@AuthenticationPrincipal Jwt jwt, com.opeshealth.medisentria.foundation.ListFilter filter, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return episodes.listPage(Principal.from(jwt), filter, cursor, limit).response(); }
    @GetMapping("/episodes/{id}") EpisodeService.EpisodeView episode(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return episodes.detail(Principal.from(jwt), id); }
    @GetMapping("/episode-report") EpisodeService.EpisodeReport episodeReport(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String from, @RequestParam(required = false) String to) { return episodes.report(Principal.from(jwt), new com.opeshealth.medisentria.foundation.ListFilter(from, to, null, null)); }
    /** Governed aggregate CSV of the same report: gate and scope apply, then a REPORT_EXPORT audit event is appended (fail closed). */
    @GetMapping("/report/export") org.springframework.http.ResponseEntity<byte[]> exportReport(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String from, @RequestParam(required = false) String to) { return exporter.csv(Principal.from(jwt), "surveillance-report", "disease_surveillance", () -> service.report(Principal.from(jwt), new com.opeshealth.medisentria.foundation.ListFilter(from, to, null, null))); }
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.medisentria.reporting.ReportExporter exporter;
    /** Governed aggregate CSV of the same report: gate and scope apply, then a REPORT_EXPORT audit event is appended (fail closed). */
    @GetMapping("/episode-report/export") org.springframework.http.ResponseEntity<byte[]> exportEpisodeReport(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String from, @RequestParam(required = false) String to) { return exporter.csv(Principal.from(jwt), "surveillance-episode-report", "disease_surveillance", () -> episodes.report(Principal.from(jwt), new com.opeshealth.medisentria.foundation.ListFilter(from, to, null, null))); }
}

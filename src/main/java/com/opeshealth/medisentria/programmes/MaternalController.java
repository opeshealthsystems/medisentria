package com.opeshealth.medisentria.programmes;

import org.springframework.http.ResponseEntity;
import com.opeshealth.medisentria.foundation.Principal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

/** Typed commands only; scope comes from the verified token. Personal details travel in request bodies, never in URLs. */
@RestController
@RequestMapping("/api/v1/programmes/maternal-health")
class MaternalController {
    record RegisterBody(MaternalService.PersonCommand person, MaternalService.PersonDecision decision) {}
    record DecisionBody(String decision, String reasonCode) {}
    record LinkBody(UUID linkId, UUID newbornId, String evidenceRef) {}
    record EventBody(UUID eventId, String serviceCode, String visitRef, UUID newbornId, String outcome, Instant eventTime) {}
    record ReferralBody(UUID referralId, String reasonCode, String destinationRef) {}

    private final MaternalService service;
    MaternalController(MaternalService service) { this.service = service; }

    @PostMapping("/people/candidates") List<MaternalService.Candidate> candidates(@AuthenticationPrincipal Jwt jwt, @RequestBody MaternalService.PersonCommand b) { return service.findCandidates(Principal.from(jwt), b); }
    @PostMapping("/people") MaternalService.Registration register(@AuthenticationPrincipal Jwt jwt, @RequestBody RegisterBody b) { return service.registerPerson(Principal.from(jwt), b.person(), b.decision()); }
    @PostMapping("/records") MaternalService.EpisodeView open(@AuthenticationPrincipal Jwt jwt, @RequestBody MaternalService.EpisodeCommand b) { return service.openEpisode(Principal.from(jwt), b); }
    @GetMapping("/records") ResponseEntity<List<MaternalService.EpisodeView>> records(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit,
        @RequestParam(required = false) String show, @RequestParam(required = false) String search) { return service.listPage(Principal.from(jwt), cursor, limit, show, search).response(); }
    @GetMapping("/records/{id}") MaternalService.EpisodeView record(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.detail(Principal.from(jwt), id); }
    @PostMapping("/records/{id}/decision") MaternalService.EpisodeView decide(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody DecisionBody b) { return service.decideEpisode(Principal.from(jwt), id, b.decision(), b.reasonCode()); }
    @PostMapping("/records/{id}/newborn-links") MaternalService.EpisodeView link(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody LinkBody b) { return service.proposeNewbornLink(Principal.from(jwt), id, b.linkId(), b.newbornId(), b.evidenceRef()); }
    @PostMapping("/records/{id}/newborn-links/{linkId}/review") MaternalService.EpisodeView review(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @PathVariable UUID linkId, @RequestBody DecisionBody b) { return service.reviewNewbornLink(Principal.from(jwt), id, linkId, b.decision(), b.reasonCode()); }
    @PostMapping("/records/{id}/events") MaternalService.EpisodeView event(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody EventBody b) { return service.recordEvent(Principal.from(jwt), id, b.eventId(), b.serviceCode(), b.visitRef(), b.newbornId(), b.outcome(), b.eventTime()); }
    @PostMapping("/records/{id}/events/{eventId}/verification") MaternalService.EpisodeView verify(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @PathVariable UUID eventId, @RequestBody DecisionBody b) { return service.verifyEvent(Principal.from(jwt), id, eventId, b.decision(), b.reasonCode()); }
    @PostMapping("/records/{id}/referrals") MaternalService.EpisodeView refer(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ReferralBody b) { return service.refer(Principal.from(jwt), id, b.referralId(), b.reasonCode(), b.destinationRef()); }
    @GetMapping("/report") MaternalService.Report report(@AuthenticationPrincipal Jwt jwt) { return service.report(Principal.from(jwt)); }
    @GetMapping("/report/export") org.springframework.http.ResponseEntity<byte[]> export(@AuthenticationPrincipal Jwt jwt) { return exporter.csv(Principal.from(jwt), "maternal-health-report", "maternal_health", () -> service.report(Principal.from(jwt))); }
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.medisentria.reporting.ReportExporter exporter;
}

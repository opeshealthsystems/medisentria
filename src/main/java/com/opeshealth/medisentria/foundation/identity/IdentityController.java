package com.opeshealth.medisentria.foundation.identity;

import com.opeshealth.medisentria.foundation.Principal;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/foundation/identity")
class IdentityController {
    record InviteBody(String subject, String invitationRef) {}
    record SessionBody(String purpose) {}
    record SuspendBody(String subject, boolean suspended) {}
    private final IdentityService service;
    IdentityController(IdentityService service) { this.service = service; }
    @PostMapping("/invitations") IdentityService.EventView invite(@AuthenticationPrincipal Jwt jwt, @RequestBody InviteBody b) { return service.invite(Principal.from(jwt), b.subject(), b.invitationRef()); }
    @PostMapping("/mfa-enrollments") IdentityService.EventView mfa(@AuthenticationPrincipal Jwt jwt) { return service.enrollMfa(Principal.from(jwt)); }
    @PostMapping("/sessions") IdentityService.EventView session(@AuthenticationPrincipal Jwt jwt, @RequestBody SessionBody b) {
        return service.registerSession(Principal.from(jwt), b.purpose(), jwt.getExpiresAt());
    }
    @PostMapping("/revocations") IdentityService.EventView revoke(@AuthenticationPrincipal Jwt jwt, @RequestBody IdentityService.Revocation b) { return service.revoke(Principal.from(jwt), b); }
    @PostMapping("/suspensions") IdentityService.EventView suspend(@AuthenticationPrincipal Jwt jwt, @RequestBody SuspendBody b) { return service.setSuspended(Principal.from(jwt), b.subject(), b.suspended()); }
    @GetMapping("/report") org.springframework.http.ResponseEntity<IdentityService.Report> report(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) java.time.Instant from, @RequestParam(required = false) java.time.Instant to,
            @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) {
        return service.reportPage(Principal.from(jwt), from, to, cursor, limit).response();
    }
    @GetMapping("/report/events/{seq}") IdentityService.EventView reportEvent(@AuthenticationPrincipal Jwt jwt, @PathVariable long seq) { return service.eventBySeq(Principal.from(jwt), seq); }
    @GetMapping("/report/events") org.springframework.http.ResponseEntity<java.util.List<IdentityService.EventView>> reportEvents(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) java.time.Instant from,
            @RequestParam(required = false) java.time.Instant to, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) {
        return service.eventsPage(Principal.from(jwt), from, to, cursor, limit).response();
    }
    @GetMapping(value = "/report/export", produces = "text/csv") org.springframework.http.ResponseEntity<String> export(@AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) java.time.Instant from, @RequestParam(required = false) java.time.Instant to) {
        return org.springframework.http.ResponseEntity.ok().header("Content-Disposition", "attachment; filename=account-security-events.csv")
            .contentType(org.springframework.http.MediaType.parseMediaType("text/csv")).body(service.exportCsv(Principal.from(jwt), from, to));
    }
    @GetMapping("/accounts") IdentityService.AccountPage accounts(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String status,
            @RequestParam(required = false) String search, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        return service.accounts(Principal.from(jwt), status, search, cursor, limit);
    }
    @GetMapping("/accounts/{subject}") IdentityService.AccountDetail account(@AuthenticationPrincipal Jwt jwt, @PathVariable String subject) { return service.account(Principal.from(jwt), subject); }
}

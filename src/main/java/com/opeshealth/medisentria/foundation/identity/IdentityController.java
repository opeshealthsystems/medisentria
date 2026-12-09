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
    @GetMapping("/report") IdentityService.Report report(@AuthenticationPrincipal Jwt jwt) { return service.report(Principal.from(jwt)); }
}

package com.opeshealth.medisentria.foundation.access;

import com.opeshealth.medisentria.foundation.Principal;
import java.util.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/foundation/access")
class AccessController {
    record DecisionBody(String decision, String approvalRef) {}
    private final AccessService service;
    AccessController(AccessService service) { this.service = service; }
    @PostMapping("/grants") AccessService.GrantView request(@AuthenticationPrincipal Jwt jwt, @RequestBody AccessService.RequestCommand body) {
        return service.request(Principal.from(jwt), body);
    }
    @PostMapping("/grants/{grantId}/decision") AccessService.GrantView decide(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID grantId, @RequestBody DecisionBody body) {
        return service.decide(Principal.from(jwt), grantId, body.decision(), body.approvalRef());
    }
    @GetMapping("/grants") List<AccessService.GrantView> list(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String subject) {
        return service.list(Principal.from(jwt), subject);
    }
    @GetMapping("/me") AccessService.MyAccess me(@AuthenticationPrincipal Jwt jwt) { return service.myAccess(Principal.from(jwt)); }
    @GetMapping("/report") AccessService.ExpiryReport report(@AuthenticationPrincipal Jwt jwt) { return service.report(Principal.from(jwt)); }
}

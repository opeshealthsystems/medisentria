package com.opeshealth.medisentria.foundation.settings;

import com.opeshealth.medisentria.foundation.Principal;
import java.util.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/foundation/settings")
class SettingsController {
    record ProposalBody(UUID proposalId, String key, Long value, String reason) {}
    record DecisionBody(String decision, String reason) {}
    private final SettingsService service;
    SettingsController(SettingsService service) { this.service = service; }
    @GetMapping SettingsService.Catalogue catalogue(@AuthenticationPrincipal Jwt jwt) { return service.catalogue(Principal.from(jwt)); }
    @GetMapping("/visible") SettingsService.Visible visible(@AuthenticationPrincipal Jwt jwt) { return service.visible(Principal.from(jwt)); }
    @GetMapping("/history/{key}") List<SettingsService.Change> history(@AuthenticationPrincipal Jwt jwt, @PathVariable String key) { return service.history(Principal.from(jwt), key); }
    @PostMapping("/proposals") SettingsService.Change propose(@AuthenticationPrincipal Jwt jwt, @RequestBody ProposalBody body) {
        return service.propose(Principal.from(jwt), body.proposalId(), body.key(), body.value(), body.reason());
    }
    @PostMapping("/proposals/{proposalId}/decision") SettingsService.Change decide(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID proposalId, @RequestBody DecisionBody body) {
        return service.decide(Principal.from(jwt), proposalId, body.decision(), body.reason());
    }
}

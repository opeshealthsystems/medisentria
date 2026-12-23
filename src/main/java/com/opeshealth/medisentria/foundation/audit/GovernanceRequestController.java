package com.opeshealth.medisentria.foundation.audit;

import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.foundation.audit.GovernanceRequestService.*;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/foundation/audit/governance-requests")
class GovernanceRequestController {
    private final GovernanceRequestService service;
    GovernanceRequestController(GovernanceRequestService service) { this.service = service; }
    @GetMapping ResponseEntity<List<RequestView>> list(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.page(Principal.from(jwt), cursor, limit).response(); }
    @PostMapping RequestView open(@AuthenticationPrincipal Jwt jwt, @RequestBody OpenCommand body) { return service.open(Principal.from(jwt), body); }
    @PostMapping("/{id}/decision") RequestView decide(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody DecisionCommand body) { return service.decide(Principal.from(jwt), id, body); }
}

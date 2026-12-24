package com.opeshealth.medisentria.foundation.access;

import com.opeshealth.medisentria.foundation.ListFilter;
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
    @GetMapping("/grants") org.springframework.http.ResponseEntity<List<AccessService.GrantView>> list(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String subject, @RequestParam(required = false) String role, ListFilter filter,
            @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) {
        return service.listPage(Principal.from(jwt), subject, role, filter, cursor, limit).response();
    }
    @GetMapping("/register") AccessService.GrantPage register(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String state, @RequestParam(required = false) String role,
            @RequestParam(required = false) String search, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        return service.register(Principal.from(jwt), state, role, search, cursor, limit);
    }
    @GetMapping("/grants/{grantId}") AccessService.GrantDetail detail(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID grantId) { return service.detail(Principal.from(jwt), grantId); }
    @GetMapping("/view-scope") ViewScopeService.ViewScope viewScope(@AuthenticationPrincipal Jwt jwt, @RequestParam String capability) { return viewScopes.of(Principal.from(jwt), capability); }
    @GetMapping("/facility-names") List<ViewScopeService.FacilityName> facilityNames(@AuthenticationPrincipal Jwt jwt, @RequestParam String capability) { return viewScopes.facilityNames(Principal.from(jwt), capability); }
    @org.springframework.beans.factory.annotation.Autowired private ViewScopeService viewScopes;
    @GetMapping("/me") AccessService.MyAccess me(@AuthenticationPrincipal Jwt jwt) { return service.myAccess(Principal.from(jwt)); }
    @GetMapping("/report") AccessService.ExpiryReport report(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String from, @RequestParam(required = false) String to) { return service.report(Principal.from(jwt), new com.opeshealth.medisentria.foundation.ListFilter(from, to, null, null)); }
}

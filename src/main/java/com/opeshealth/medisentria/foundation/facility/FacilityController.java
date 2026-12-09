package com.opeshealth.medisentria.foundation.facility;

import com.opeshealth.medisentria.foundation.Principal;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/foundation/facilities")
class FacilityController {
    private final FacilityService service;
    FacilityController(FacilityService service) { this.service = service; }
    @PostMapping FacilityService.FacilityView submit(@AuthenticationPrincipal Jwt jwt, @RequestBody FacilityService.SubmitCommand body) { return service.submit(Principal.from(jwt), body); }
    @PostMapping("/{ref}/duplicate-resolution") FacilityService.FacilityView resolve(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID ref) { return service.resolveDuplicate(Principal.from(jwt), ref); }
    @PostMapping("/{ref}/approval") FacilityService.FacilityView approve(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID ref) { return service.approve(Principal.from(jwt), ref); }
    @PostMapping("/{ref}/activation") FacilityService.FacilityView activate(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID ref) { return service.activate(Principal.from(jwt), ref); }
    @GetMapping("/{ref}") FacilityService.FacilityView get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID ref) { return service.get(Principal.from(jwt), ref); }
    @GetMapping("/report") FacilityService.Report report(@AuthenticationPrincipal Jwt jwt) { return service.report(Principal.from(jwt)); }
}

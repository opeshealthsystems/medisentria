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
    @GetMapping("/review-queue") FacilityService.QueuePage queue(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String state, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) { return service.reviewQueue(Principal.from(jwt), state, cursor, limit); }
    @GetMapping("/{ref}") FacilityService.FacilityView get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID ref) { return service.get(Principal.from(jwt), ref); }
    @PostMapping("/{ref}/suspension") FacilityService.FacilityView suspend(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID ref, @RequestBody SuspendBody body) { return service.suspend(Principal.from(jwt), ref, body == null ? null : body.reasonCode()); }
    @GetMapping java.util.List<FacilityService.FacilityView> register(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String state, @RequestParam(required = false) String geographyCode, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "100") int size) { return service.register(Principal.from(jwt), state, geographyCode, page, size); }
    @GetMapping(value = "/export", produces = "text/csv") org.springframework.http.ResponseEntity<String> export(@AuthenticationPrincipal Jwt jwt) {
        return org.springframework.http.ResponseEntity.ok().header("Content-Disposition", "attachment; filename=facility-register.csv").header("Cache-Control", "no-store").body(service.exportCsv(Principal.from(jwt)));
    }
    record SuspendBody(String reasonCode) {}
    @GetMapping("/report") FacilityService.Report report(@AuthenticationPrincipal Jwt jwt) { return service.report(Principal.from(jwt)); }
}

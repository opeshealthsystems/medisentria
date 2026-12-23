package com.opeshealth.medisentria.programmes;

import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.programmes.VaccinationCertificateService.*;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
class VaccinationCertificateController {
    private static final String BASE = "/api/v1/programmes/vaccination-certificates";
    record DecisionBody(String decision, String approvalRef) {}
    record ReasonBody(String reasonCode) {}
    private final VaccinationCertificateService service;
    VaccinationCertificateController(VaccinationCertificateService service) { this.service = service; }

    @GetMapping(BASE + "/rules") List<RuleView> rules(@AuthenticationPrincipal Jwt jwt) { return service.rules(Principal.from(jwt)); }
    @PostMapping(BASE + "/rules") RuleView propose(@AuthenticationPrincipal Jwt jwt, @RequestBody RuleCommand body) { return service.propose(Principal.from(jwt), body); }
    @PostMapping(BASE + "/rules/{id}/decision") RuleView decide(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody DecisionBody body) { return service.decide(Principal.from(jwt), id, body.decision(), body.approvalRef()); }
    @GetMapping(BASE) ResponseEntity<List<CertificateView>> list(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) UUID personId, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.page(Principal.from(jwt), personId, cursor, limit).response(); }
    @PostMapping(BASE) CertificateView issue(@AuthenticationPrincipal Jwt jwt, @RequestBody IssueCommand body) { return service.issue(Principal.from(jwt), body); }
    @GetMapping(BASE + "/{id}") CertificateView detail(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.detail(Principal.from(jwt), id); }
    @PostMapping(BASE + "/{id}/cancellation") CertificateView cancel(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ReasonBody body) { return service.cancel(Principal.from(jwt), id, body.reasonCode()); }

    /** Open to everyone: keys and cancelled fingerprints, no personal data. */
    @GetMapping("/api/v1/public/certificate-trust") ResponseEntity<Trust> trust() { return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.trust()); }
    @GetMapping("/api/v1/public/certificate-status/{number}") ResponseEntity<Map<String, String>> status(@PathVariable String number) { return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Map.of("state", service.status(number))); }
}

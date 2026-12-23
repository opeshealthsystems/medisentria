package com.opeshealth.medisentria.myhealth;

import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.myhealth.MyHealthService.*;
import com.opeshealth.medisentria.programmes.VaccinationCertificateService.CertificateView;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

/** The person's own app. Needs a sign-in with the citizen permission; whose record it is comes from the link made by a health centre, never from the request. */
@RestController
@RequestMapping("/api/v1/my-health")
class MyHealthController {
    record BlockBody(String reasonCode) {}
    private final MyHealthService s;
    MyHealthController(MyHealthService s) { this.s = s; }

    @GetMapping Overview overview(@AuthenticationPrincipal Jwt j) { return s.overview(Principal.from(j)); }
    @PostMapping("/link/preview") Preview preview(@AuthenticationPrincipal Jwt j, @RequestBody CodeCommand b) { return s.preview(Principal.from(j), b); }
    @PostMapping("/link") Overview link(@AuthenticationPrincipal Jwt j, @RequestBody CodeCommand b) { return s.link(Principal.from(j), b); }
    @PostMapping("/certificates/{id}/block") CertificateView block(@AuthenticationPrincipal Jwt j, @PathVariable UUID id, @RequestBody BlockBody b) { return s.block(Principal.from(j), id, b.reasonCode()); }
    @PostMapping("/preferences") Preferences prefer(@AuthenticationPrincipal Jwt j, @RequestBody Preferences b) { return s.prefer(Principal.from(j), b); }
    @GetMapping("/access") List<Access> access(@AuthenticationPrincipal Jwt j) { return s.whoLooked(Principal.from(j)); }
    @GetMapping("/centres") List<Centre> centres(@AuthenticationPrincipal Jwt j) { return s.centres(Principal.from(j)); }
    @GetMapping("/area") Area area(@AuthenticationPrincipal Jwt j, @RequestParam(required = false) String region) { return s.area(Principal.from(j), region); }
    @GetMapping("/concerns") List<Concern> concerns(@AuthenticationPrincipal Jwt j) { return s.concerns(Principal.from(j)); }
    @PostMapping("/concerns") List<Concern> report(@AuthenticationPrincipal Jwt j, @RequestBody ConcernCommand b) { return s.report(Principal.from(j), b); }
    @GetMapping("/messages") List<Conversation> threads(@AuthenticationPrincipal Jwt j) { return s.threads(Principal.from(j)); }
    @PostMapping("/messages") Conversation ask(@AuthenticationPrincipal Jwt j, @RequestBody ThreadCommand b) { return s.ask(Principal.from(j), b); }
    @GetMapping("/messages/{id}") Conversation thread(@AuthenticationPrincipal Jwt j, @PathVariable UUID id) { return s.thread(Principal.from(j), id); }
    @PostMapping("/messages/{id}") Conversation write(@AuthenticationPrincipal Jwt j, @PathVariable UUID id, @RequestBody MessageCommand b) { return s.write(Principal.from(j), id, b); }
    @GetMapping("/corrections") List<Correction> corrections(@AuthenticationPrincipal Jwt j) { return s.corrections(Principal.from(j)); }
    @PostMapping("/corrections") List<Correction> correct(@AuthenticationPrincipal Jwt j, @RequestBody CorrectionCommand b) { return s.correct(Principal.from(j), b); }
}

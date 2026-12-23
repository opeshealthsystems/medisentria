package com.opeshealth.medisentria.surveillance;

import com.opeshealth.medisentria.foundation.Principal;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

/** The receiving side of the notification contract, and its review list. The body is read as bytes so that the contract's own size and content rules apply before anything is parsed. */
@RestController
@RequestMapping("/api/v1/surveillance/notification-intake")
class NotificationIntakeController {
    private final NotificationIntakeService service;
    NotificationIntakeController(NotificationIntakeService service) { this.service = service; }

    @PostMapping(consumes = "application/json") NotificationContract.Receipt receive(@AuthenticationPrincipal Jwt jwt, @RequestBody byte[] body) { return service.receive(Principal.from(jwt), body); }
    @GetMapping ResponseEntity<List<NotificationIntakeService.IntakeView>> list(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String state, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) {
        return service.page(Principal.from(jwt), state, cursor, limit).response();
    }
    /** Each accepted notification once, with the facts that hold after its corrections. */
    @GetMapping("/summary") NotificationIntakeService.Summary summary(@AuthenticationPrincipal Jwt jwt) { return service.summary(Principal.from(jwt)); }
    @PostMapping("/{id}/decision") NotificationIntakeService.IntakeView decide(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody NotificationIntakeService.DecisionCommand body) { return service.decide(Principal.from(jwt), id, body); }
}

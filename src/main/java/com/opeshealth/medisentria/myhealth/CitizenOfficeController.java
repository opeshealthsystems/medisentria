package com.opeshealth.medisentria.myhealth;

import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.myhealth.CitizenOfficeService.*;
import com.opeshealth.medisentria.myhealth.MyHealthService.*;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

/** Staff side of the citizen app. Typed commands only; every permission is decided in the service. */
@RestController
@RequestMapping("/api/v1/community/citizen-requests")
class CitizenOfficeController {
    record CodeBody(String identityRef) {}
    record ActBody(String state, String reference, UUID messageId, String body) { MessageCommand message() { return new MessageCommand(messageId, body); } }
    record NoticeDecision(String state, String approvalRef) {}
    private final CitizenOfficeService s;
    CitizenOfficeController(CitizenOfficeService s) { this.s = s; }

    @GetMapping("/people/{id}") Link link(@AuthenticationPrincipal Jwt j, @PathVariable UUID id) { return s.link(Principal.from(j), id); }
    @PostMapping("/people/{id}/code") Code code(@AuthenticationPrincipal Jwt j, @PathVariable UUID id, @RequestBody CodeBody b) { return s.code(Principal.from(j), id, b.identityRef()); }
    @PostMapping("/people/{id}/children") Link child(@AuthenticationPrincipal Jwt j, @PathVariable UUID id, @RequestBody ChildCommand b) { return s.child(Principal.from(j), id, b); }
    @GetMapping("/inbox") List<Item> inbox(@AuthenticationPrincipal Jwt j) { return s.inbox(Principal.from(j)); }
    @GetMapping("/inbox/{id}") Item open(@AuthenticationPrincipal Jwt j, @PathVariable UUID id) { return s.open(Principal.from(j), id); }
    @PostMapping("/inbox/{id}") Item answer(@AuthenticationPrincipal Jwt j, @PathVariable UUID id, @RequestBody MessageCommand b) { return s.answer(Principal.from(j), id, b); }
    @PostMapping("/inbox/{id}/decision") Item decide(@AuthenticationPrincipal Jwt j, @PathVariable UUID id, @RequestBody ActBody b) { return s.decide(Principal.from(j), id, b.state(), b.message()); }
    @GetMapping("/concerns") List<ConcernItem> concerns(@AuthenticationPrincipal Jwt j) { return s.concerns(Principal.from(j)); }
    @GetMapping("/concerns/{id}") ConcernItem concern(@AuthenticationPrincipal Jwt j, @PathVariable UUID id) { return s.concern(Principal.from(j), id); }
    @PostMapping("/concerns/{id}") ConcernItem act(@AuthenticationPrincipal Jwt j, @PathVariable UUID id, @RequestBody ActBody b) { return s.act(Principal.from(j), id, b.state(), b.reference(), b.message()); }
    @GetMapping("/centres") List<Centre> centres(@AuthenticationPrincipal Jwt j) { return s.centres(Principal.from(j)); }
    @PostMapping("/centres") List<Centre> centre(@AuthenticationPrincipal Jwt j, @RequestBody CentreCommand b) { return s.centre(Principal.from(j), b); }
    @GetMapping("/notices") List<NoticeItem> notices(@AuthenticationPrincipal Jwt j) { return s.notices(Principal.from(j)); }
    @PostMapping("/notices") List<NoticeItem> propose(@AuthenticationPrincipal Jwt j, @RequestBody NoticeCommand b) { return s.propose(Principal.from(j), b); }
    @PostMapping("/notices/{id}/decision") List<NoticeItem> decideNotice(@AuthenticationPrincipal Jwt j, @PathVariable UUID id, @RequestBody NoticeDecision b) { return s.decideNotice(Principal.from(j), id, b.state(), b.approvalRef()); }
}

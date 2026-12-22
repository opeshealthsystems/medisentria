package com.opeshealth.medisentria.administration;

import org.springframework.http.ResponseEntity;
import com.opeshealth.medisentria.administration.LocalisationService.*;
import com.opeshealth.medisentria.foundation.Principal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/administration/languages")
class LocalisationController {
    record DraftBody(UUID releaseId, String policyRef, String version, String calendarRef, String jurisdiction, String timezone, String currency) {}
    record LabelBody(String key, String locale, String text) {}
    record DayBody(LocalDate day, String nameEn, String nameFr) {}
    record DecisionBody(String decision, String approvalRef, String reasonCode) {}
    private final LocalisationService service;
    LocalisationController(LocalisationService service) { this.service = service; }

    @PostMapping("/releases") ReleaseView draft(@AuthenticationPrincipal Jwt jwt, @RequestBody DraftBody b) { return service.draft(Principal.from(jwt), b.releaseId(), b.policyRef(), b.version(), b.calendarRef(), b.jurisdiction(), b.timezone(), b.currency()); }
    @GetMapping("/releases") ResponseEntity<List<ReleaseView>> list(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String status, @RequestParam(required = false) String search, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.listPage(Principal.from(jwt), status, search, cursor, limit).response(); }
    @GetMapping("/releases/{id}") ReleaseView detail(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.detail(Principal.from(jwt), id); }
    @PostMapping("/releases/{id}/labels") ReleaseView label(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody LabelBody b) { return service.addLabel(Principal.from(jwt), id, b.key(), b.locale(), b.text()); }
    @PostMapping("/releases/{id}/calendar") ReleaseView day(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody DayBody b) { return service.addCalendarDay(Principal.from(jwt), id, b.day(), b.nameEn(), b.nameFr()); }
    @PostMapping("/releases/{id}/submission") ReleaseView submit(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.submit(Principal.from(jwt), id); }
    @PostMapping("/releases/{id}/decision") ReleaseView decide(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody DecisionBody b) { return service.decide(Principal.from(jwt), id, b.decision(), b.approvalRef(), b.reasonCode()); }
    @PostMapping("/releases/{id}/activation") ReleaseView activate(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.activate(Principal.from(jwt), id); }
    @GetMapping("/report") Report report(@AuthenticationPrincipal Jwt jwt) { return service.report(Principal.from(jwt)); }
    @GetMapping("/report/export") org.springframework.http.ResponseEntity<byte[]> exportReport(@AuthenticationPrincipal Jwt jwt) {
        return exporter.csv(Principal.from(jwt), "languages-report", "localisation", () -> service.report(Principal.from(jwt)));
    }
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.medisentria.reporting.ReportExporter exporter;
}

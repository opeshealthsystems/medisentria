package com.opeshealth.medisentria.programmes;

import com.opeshealth.medisentria.foundation.Principal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

/** Typed commands only; scope comes from the verified token. No generic create/update, no individual dose input. */
@RestController
@RequestMapping("/api/v1/programmes/neglected-tropical-diseases")
class NtdController {
    record ActivateBody(UUID programmeId, UUID packId, String indicatorVersion) {}
    record CohortBody(UUID cohortId, String kind, String cohortRef, String areaCode, String ageBand, String sex, Integer referenceYear, String facilityRef) {}
    record CaseBody(UUID caseId, UUID episodeId) {}
    record EventBody(UUID eventId, String kind, Integer peopleCount, String eventRef, LocalDate occurredOn) {}
    record ReviewBody(UUID reviewId, String decision, String reasonCode) {}

    private final NtdService service;
    NtdController(NtdService service) { this.service = service; }

    @GetMapping("/packages") List<NtdService.PackOption> packages(@AuthenticationPrincipal Jwt jwt) { return service.activatable(Principal.from(jwt)); }
    @PostMapping("/records") NtdService.ProgrammeView activate(@AuthenticationPrincipal Jwt jwt, @RequestBody ActivateBody b) { return service.activate(Principal.from(jwt), b.programmeId(), b.packId(), b.indicatorVersion()); }
    @GetMapping("/records") List<NtdService.ProgrammeView> list(@AuthenticationPrincipal Jwt jwt, @RequestParam(defaultValue = "0") int page) { return service.list(Principal.from(jwt), page); }
    @GetMapping("/records/{id}") NtdService.ProgrammeView detail(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.detail(Principal.from(jwt), id); }
    @PostMapping("/records/{id}/cohorts") NtdService.ProgrammeView cohort(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody CohortBody b) {
        return service.registerCohort(Principal.from(jwt), id, b.cohortId(), b.kind(), b.cohortRef(), b.areaCode(), b.ageBand(), b.sex(), b.referenceYear(), b.facilityRef());
    }
    @PostMapping("/records/{id}/cohorts/{cohortId}/cases") NtdService.ProgrammeView linkCase(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @PathVariable UUID cohortId, @RequestBody CaseBody b) {
        return service.linkCase(Principal.from(jwt), id, cohortId, b.caseId(), b.episodeId());
    }
    @PostMapping("/records/{id}/cohorts/{cohortId}/events") NtdService.ProgrammeView event(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @PathVariable UUID cohortId, @RequestBody EventBody b) {
        return service.recordEvent(Principal.from(jwt), id, cohortId, b.eventId(), b.kind(), b.peopleCount(), b.eventRef(), b.occurredOn());
    }
    @PostMapping("/records/{id}/events/{eventId}/review") NtdService.ProgrammeView review(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @PathVariable UUID eventId, @RequestBody ReviewBody b) {
        return service.reviewEvent(Principal.from(jwt), id, eventId, b.reviewId(), b.decision(), b.reasonCode());
    }
    @GetMapping("/records/{id}/eligible-episodes") List<NtdService.Eligible> eligible(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.eligible(Principal.from(jwt), id); }
    @GetMapping("/report") NtdService.Report report(@AuthenticationPrincipal Jwt jwt) { return service.report(Principal.from(jwt)); }
    @GetMapping("/report/export") org.springframework.http.ResponseEntity<String> exportReport(@AuthenticationPrincipal Jwt jwt) {
        return org.springframework.http.ResponseEntity.ok().header("Content-Disposition", "attachment; filename=\"report.csv\"").header("Cache-Control", "no-store")
            .contentType(org.springframework.http.MediaType.parseMediaType("text/csv")).body(service.exportCsv(Principal.from(jwt)));
    }
    @GetMapping("/facilities") List<ProgrammeFacility.Option> facilities(@AuthenticationPrincipal Jwt jwt, @RequestParam(defaultValue = "0") int page) { return service.facilityOptions(Principal.from(jwt), page); }
}

package com.opeshealth.medisentria.programmes;

import com.opeshealth.medisentria.foundation.ListFilter;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.programmes.ImmunisationService.*;
import java.util.List;
import org.springframework.http.ResponseEntity;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

/** Typed commands only. Person details travel in request bodies, never in URLs. Scope comes from the verified token. */
@RestController
@RequestMapping("/api/v1/programmes/immunisation")
class ImmunisationController {
    record DecisionBody(String decision, String approvalRef) {}
    record RegisterBody(UUID requestId, String familyName, String givenName, java.time.LocalDate birthDate, String gender, String phone, PersonDecision decision) {}
    record ReasonBody(String reasonCode) {}
    record UnknownBody(UUID eventId, String vaccineCode, String reasonCode) {}

    private final ImmunisationService service;
    ImmunisationController(ImmunisationService service) { this.service = service; }

    private static PersonCommand cmd(RegisterBody b) { return new PersonCommand(b.requestId(), b.familyName(), b.givenName(), b.birthDate(), b.gender(), b.phone()); }

    @PostMapping("/schedules") ScheduleView propose(@AuthenticationPrincipal Jwt jwt, @RequestBody ScheduleCommand b) { return service.proposeSchedule(Principal.from(jwt), b); }
    @PostMapping("/schedules/{id}/decision") ScheduleView decide(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody DecisionBody b) { return service.decideSchedule(Principal.from(jwt), id, b.decision(), b.approvalRef()); }
    @GetMapping("/schedules") ResponseEntity<List<ScheduleView>> schedules(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.schedulesPage(Principal.from(jwt), cursor, limit).response(); }

    @PostMapping("/person-matches") List<Candidate> matches(@AuthenticationPrincipal Jwt jwt, @RequestBody RegisterBody b) { return service.findCandidates(Principal.from(jwt), cmd(b)); }
    @PostMapping("/people") Registration register(@AuthenticationPrincipal Jwt jwt, @RequestBody RegisterBody b) { return service.registerPerson(Principal.from(jwt), cmd(b), b.decision()); }
    @GetMapping("/people") ResponseEntity<List<PersonView>> people(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.peoplePage(Principal.from(jwt), cursor, limit).response(); }
    /** The filter may hold a name, so it travels in the body; only the page position is in the address. */
    @PostMapping("/people/search") ResponseEntity<List<PersonView>> search(@AuthenticationPrincipal Jwt jwt, @RequestBody ListFilter filter, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.searchPeople(Principal.from(jwt), filter, cursor, limit).response(); }
    @GetMapping("/people/{id}") PersonView person(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.detail(Principal.from(jwt), id); }
    @PostMapping("/people/{id}/doses") PersonView dose(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody DoseCommand b) { return service.recordDose(Principal.from(jwt), id, b); }
    @PostMapping("/people/{id}/unknown-history") PersonView unknown(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody UnknownBody b) { return service.declareUnknownHistory(Principal.from(jwt), id, b.eventId(), b.vaccineCode(), b.reasonCode()); }
    @PostMapping("/doses/{id}/void") PersonView voidDose(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ReasonBody b) { return service.voidDose(Principal.from(jwt), id, b.reasonCode()); }
    @GetMapping("/report") Report report(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String from, @RequestParam(required = false) String to) { return service.report(Principal.from(jwt), new com.opeshealth.medisentria.foundation.ListFilter(from, to, null, null)); }
    /** Governed aggregate CSV of the same report: gate and scope apply, then a REPORT_EXPORT audit event is appended (fail closed). */
    @GetMapping("/report/export") org.springframework.http.ResponseEntity<byte[]> export(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String from, @RequestParam(required = false) String to) { return exporter.csv(Principal.from(jwt), "immunisation-report", "immunisation_programme", () -> service.report(Principal.from(jwt), new com.opeshealth.medisentria.foundation.ListFilter(from, to, null, null))); }
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.medisentria.reporting.ReportExporter exporter;
}

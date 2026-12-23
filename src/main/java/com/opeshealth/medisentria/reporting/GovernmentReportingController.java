package com.opeshealth.medisentria.reporting;

import org.springframework.http.ResponseEntity;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.reporting.GovernmentReportingService.*;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

/** Typed commands only. The only outbound route is the configured adapter: a clearly labelled test receiver, and DHIS2 when the operator connected it. */
@RestController
@RequestMapping("/api/v1/reports/government")
class GovernmentReportingController {
    record DecisionBody(String decision, String approvalRef) {}
    record PrepareBody(UUID reportId, UUID mappingId, String period, String orgUnitRef, Instant dueAt) {}
    record ReviseBody(UUID reportId, UUID mappingId) {}
    record ReviewDecisionBody(UUID decisionId, String kind, String decision, String basisRef) {}
    record SendBody(UUID attemptId) {}

    record FromMalariaBody(UUID reportId, UUID mappingId, UUID malariaReportId, Instant dueAt) {}

    private final GovernmentReportingService service;
    private final OrgUnitFileService files;
    GovernmentReportingController(GovernmentReportingService service, OrgUnitFileService files) { this.service = service; this.files = files; }

    @PostMapping("/mappings") MappingView propose(@AuthenticationPrincipal Jwt jwt, @RequestBody MappingCommand b) { return service.proposeMapping(Principal.from(jwt), b); }
    @PostMapping("/mappings/{id}/decision") MappingView decide(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody DecisionBody b) { return service.decideMapping(Principal.from(jwt), id, b.decision(), b.approvalRef()); }
    @GetMapping("/mappings") ResponseEntity<List<MappingView>> mappings(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.mappingsPage(Principal.from(jwt), cursor, limit).response(); }
    @GetMapping("/routes") List<RouteView> routes(@AuthenticationPrincipal Jwt jwt) { return service.routes(Principal.from(jwt)); }
    @PostMapping("/org-units") OrgUnitView proposeOrgUnit(@AuthenticationPrincipal Jwt jwt, @RequestBody OrgUnitCommand b) { return service.proposeOrgUnit(Principal.from(jwt), b); }
    @PostMapping("/org-units/{id}/decision") OrgUnitView decideOrgUnit(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody DecisionBody b) { return service.decideOrgUnit(Principal.from(jwt), id, b.decision(), b.approvalRef()); }
    @GetMapping("/org-units") ResponseEntity<List<OrgUnitView>> orgUnits(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String recipientRef, @RequestParam(defaultValue = "false") boolean usable, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.orgUnitsPage(Principal.from(jwt), recipientRef, usable, cursor, limit).response(); }
    @GetMapping("/org-units/coverage") OrgUnitFileService.Coverage coverage(@AuthenticationPrincipal Jwt jwt, @RequestParam String recipientRef) { return files.coverage(Principal.from(jwt), recipientRef); }
    @GetMapping("/org-units/export") ResponseEntity<byte[]> exportOrgUnits(@AuthenticationPrincipal Jwt jwt, @RequestParam String recipientRef) { return exporter.text(Principal.from(jwt), "recipient-unit-codes", "government_reporting", () -> files.exportCsv(Principal.from(jwt), recipientRef)); }
    @PostMapping("/org-units/files/check") OrgUnitFileService.FileCheck checkFile(@AuthenticationPrincipal Jwt jwt, @RequestBody OrgUnitFileService.FileCommand b) { return files.check(Principal.from(jwt), b); }
    @PostMapping("/org-units/files") OrgUnitFileService.BatchView proposeFile(@AuthenticationPrincipal Jwt jwt, @RequestBody OrgUnitFileService.FileCommand b) { return files.propose(Principal.from(jwt), b); }
    @GetMapping("/org-units/files") ResponseEntity<List<OrgUnitFileService.BatchView>> files(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return files.list(Principal.from(jwt), cursor, limit).response(); }
    @GetMapping("/org-units/files/{id}/changes") ResponseEntity<List<OrgUnitFileService.Change>> fileChanges(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return files.changes(Principal.from(jwt), id, cursor, limit).response(); }
    @PostMapping("/org-units/files/{id}/decision") OrgUnitFileService.BatchView decideFile(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody DecisionBody b) { return files.decide(Principal.from(jwt), id, b.decision(), b.approvalRef()); }
    @GetMapping("/malaria-reports") List<MalariaSource> malariaSources(@AuthenticationPrincipal Jwt jwt) { return service.malariaSources(Principal.from(jwt)); }
    @PostMapping("/submissions/from-malaria-report") ReportView prepareFromMalaria(@AuthenticationPrincipal Jwt jwt, @RequestBody FromMalariaBody b) { return service.prepareFromMalariaReport(Principal.from(jwt), b.reportId(), b.mappingId(), b.malariaReportId(), b.dueAt()); }
    @PostMapping("/submissions/{id}/review-decisions") ReportView decide(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ReviewDecisionBody b) { return service.decide(Principal.from(jwt), id, b.decisionId(), b.kind(), b.decision(), b.basisRef()); }
    @PostMapping("/submissions") ReportView prepare(@AuthenticationPrincipal Jwt jwt, @RequestBody PrepareBody b) { return service.prepare(Principal.from(jwt), b.reportId(), b.mappingId(), b.period(), b.orgUnitRef(), b.dueAt()); }
    @PostMapping("/submissions/{id}/revision") ReportView revise(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ReviseBody b) { return service.revise(Principal.from(jwt), b.reportId(), id, b.mappingId()); }
    @PostMapping("/submissions/{id}/validation") ReportView validate(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.validate(Principal.from(jwt), id); }
    @PostMapping("/submissions/{id}/approval") ReportView approve(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.approve(Principal.from(jwt), id); }
    @PostMapping("/submissions/{id}/dispatch") ReportView send(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody SendBody b) { return service.send(Principal.from(jwt), id, b.attemptId()); }
    @PostMapping("/submissions/{id}/reconciliation") ReportView reconcile(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.reconcile(Principal.from(jwt), id); }
    @GetMapping("/submissions") ResponseEntity<List<ReportView>> list(@AuthenticationPrincipal Jwt jwt, com.opeshealth.medisentria.foundation.ListFilter filter, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.listPage(Principal.from(jwt), filter, cursor, limit).response(); }
    @GetMapping("/submissions/{id}") ReportView detail(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.detail(Principal.from(jwt), id); }
    @GetMapping("/summary") Summary summary(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String periodStart, @RequestParam(required = false) String periodEnd) { return service.summary(Principal.from(jwt), periodStart, periodEnd); }
    /** Governed aggregate CSV of the same report: gate and scope apply, then a REPORT_EXPORT audit event is appended (fail closed). */
    @GetMapping("/report/export") org.springframework.http.ResponseEntity<byte[]> exportReport(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String periodStart, @RequestParam(required = false) String periodEnd) { return exporter.csv(Principal.from(jwt), "facility-reporting-report", "government_reporting", () -> service.summary(Principal.from(jwt), periodStart, periodEnd)); }
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.medisentria.reporting.ReportExporter exporter;
}

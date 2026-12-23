package com.opeshealth.medisentria.foundation.geography;

import com.opeshealth.medisentria.foundation.ListFilter;
import com.opeshealth.medisentria.foundation.Principal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/foundation/geography")
class GeographyController {
    record PublishBody(String approvalRef) {}
    private final GeographyService service;
    GeographyController(GeographyService service) { this.service = service; }
    @PostMapping("/versions") GeographyService.VersionView importVersion(@AuthenticationPrincipal Jwt jwt, @RequestBody GeographyService.ImportCommand body) { return service.importVersion(Principal.from(jwt), body); }
    @PostMapping("/versions/{versionId}/publication") GeographyService.VersionView publish(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID versionId, @RequestBody PublishBody body) { return service.publish(Principal.from(jwt), versionId, body.approvalRef()); }
    @GetMapping("/versions") org.springframework.http.ResponseEntity<List<GeographyService.VersionView>> versions(@AuthenticationPrincipal Jwt jwt, ListFilter filter, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.versionsPage(Principal.from(jwt), filter, cursor, limit).response(); }
    @GetMapping("/versions/{versionId}") GeographyService.VersionView version(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID versionId) { return service.versionById(Principal.from(jwt), versionId); }
    @GetMapping("/versions/{versionId}/units") List<GeographyService.UnitView> units(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID versionId, @RequestParam(required = false) String search, @RequestParam(defaultValue = "0") int page) { return service.versionUnits(Principal.from(jwt), versionId, search, page); }
    @GetMapping("/versions/{versionId}/comparison") GeographyService.Comparison compare(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID versionId) { return service.compare(Principal.from(jwt), versionId); }
    @GetMapping("/units") List<GeographyService.UnitView> asOf(@AuthenticationPrincipal Jwt jwt, @RequestParam LocalDate asOf) { return service.asOf(Principal.from(jwt), asOf); }
    @GetMapping("/report") GeographyService.Report report(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String from, @RequestParam(required = false) String to) { return service.report(Principal.from(jwt), new ListFilter(from, to, null, null)); }
}

package com.opeshealth.medisentria.foundation.exports;

import com.opeshealth.medisentria.foundation.Principal;
import java.util.List;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/foundation/data-exports")
class DataExportController {
    record DecisionBody(String decision, String approvalRef) {}
    private final DataExportService service;
    DataExportController(DataExportService service) { this.service = service; }

    @PostMapping DataExportService.View request(@AuthenticationPrincipal Jwt jwt, @RequestBody DataExportService.Command b) { return service.request(Principal.from(jwt), b); }
    @GetMapping ResponseEntity<List<DataExportService.View>> list(@AuthenticationPrincipal Jwt jwt, @RequestParam String kind, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.page(Principal.from(jwt), kind, cursor, limit).response(); }
    @PostMapping("/{id}/decision") DataExportService.View decide(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody DecisionBody b) { return service.decide(Principal.from(jwt), id, b.decision(), b.approvalRef()); }
    @GetMapping("/{id}/download") ResponseEntity<String> download(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        var f = service.download(Principal.from(jwt), id);
        return ResponseEntity.ok().header("Content-Disposition", "attachment; filename=\"" + f.name() + "\"").header("Cache-Control", "no-store").header("X-Content-SHA256", f.hash())
            .contentType(MediaType.parseMediaType("text/csv; charset=utf-8")).body(f.content());
    }
}

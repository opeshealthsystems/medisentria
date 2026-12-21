package com.opeshealth.medisentria.foundation.audit;

import com.opeshealth.medisentria.foundation.Principal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/foundation/audit")
class AuditEvidenceController {
    record ExportBody(UUID exportId, Instant periodStart, Instant periodEnd, String recipientRef) {}
    record DecisionBody(String decision, String approvalRef) {}
    private final AuditEvidenceService service;
    AuditEvidenceController(AuditEvidenceService service) { this.service = service; }

    @GetMapping("/search") List<AuditService.Row> search(@AuthenticationPrincipal Jwt jwt, @RequestParam Instant from, @RequestParam Instant to,
            @RequestParam(required = false) String decision, @RequestParam(defaultValue = "0") long afterSeq, @RequestParam(defaultValue = "50") int limit) {
        return service.search(Principal.from(jwt), from, to, decision, afterSeq, limit);
    }
    @GetMapping("/register") AuditEvidenceService.Page register(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) Instant from, @RequestParam(required = false) Instant to,
            @RequestParam(required = false) String actor, @RequestParam(required = false) String action, @RequestParam(required = false) String resourceType,
            @RequestParam(required = false) String decision, @RequestParam(required = false) Long beforeSeq, @RequestParam(defaultValue = "50") int limit) {
        return service.register(Principal.from(jwt), from, to, actor, action, resourceType, decision, beforeSeq, limit);
    }
    @GetMapping("/register/{seq}") AuditService.Row event(@AuthenticationPrincipal Jwt jwt, @PathVariable long seq) { return service.event(Principal.from(jwt), seq); }
    @PostMapping("/exports") AuditEvidenceService.ExportView request(@AuthenticationPrincipal Jwt jwt, @RequestBody ExportBody b) {
        return service.requestExport(Principal.from(jwt), b.exportId(), b.periodStart(), b.periodEnd(), b.recipientRef());
    }
    @GetMapping("/exports") ResponseEntity<List<AuditEvidenceService.ExportView>> exports(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.exportsPage(Principal.from(jwt), cursor, limit).response(); }
    @PostMapping("/exports/{id}/decision") AuditEvidenceService.ExportView decide(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody DecisionBody b) {
        return service.decide(Principal.from(jwt), id, b.decision(), b.approvalRef());
    }
    @GetMapping("/exports/{id}/download") ResponseEntity<String> download(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        var f = service.download(Principal.from(jwt), id);
        return ResponseEntity.ok().header("Content-Disposition", "attachment; filename=\"" + f.fileName() + "\"").header("X-Content-SHA256", f.contentHash())
            .contentType(MediaType.parseMediaType("text/csv; charset=utf-8")).body(f.content());
    }
}

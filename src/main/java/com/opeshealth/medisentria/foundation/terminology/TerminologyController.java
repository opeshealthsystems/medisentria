package com.opeshealth.medisentria.foundation.terminology;

import com.opeshealth.medisentria.foundation.ListFilter;
import com.opeshealth.medisentria.foundation.Principal;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/foundation/terminology")
class TerminologyController {
    record ApprovalBody(String approvalRef) {}
    record RollbackBody(String systemUri, String approvalRef) {}
    private final TerminologyService service;
    TerminologyController(TerminologyService service) { this.service = service; }
    @PostMapping("/releases") TerminologyService.ReleaseView importRelease(@AuthenticationPrincipal Jwt jwt, @RequestBody TerminologyService.ImportCommand body) { return service.importRelease(Principal.from(jwt), body); }
    @GetMapping("/releases") org.springframework.http.ResponseEntity<List<TerminologyService.ReleaseView>> releases(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String system, ListFilter filter,
            @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) {
        return service.releasesPage(Principal.from(jwt), system, filter, cursor, limit).response();
    }
    @GetMapping("/history") List<TerminologyService.Pointer> history(@AuthenticationPrincipal Jwt jwt, @RequestParam String system) { return service.history(Principal.from(jwt), system); }
    @GetMapping("/releases/{id}") TerminologyService.ReleaseView release(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.releaseById(Principal.from(jwt), id); }
    @GetMapping("/releases/{id}/concepts") List<TerminologyService.ConceptView> concepts(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestParam(required = false) String search, @RequestParam(defaultValue = "0") int page) { return service.concepts(Principal.from(jwt), id, search, page); }
    @GetMapping("/releases/{id}/impact") TerminologyService.Impact impact(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.impact(Principal.from(jwt), id); }
    @PostMapping("/releases/{id}/publication") TerminologyService.ReleaseView publish(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ApprovalBody body) { return service.publish(Principal.from(jwt), id, body.approvalRef()); }
    @PostMapping("/rollbacks") TerminologyService.ReleaseView rollback(@AuthenticationPrincipal Jwt jwt, @RequestBody RollbackBody body) { return service.rollback(Principal.from(jwt), body.systemUri(), body.approvalRef()); }
    @GetMapping("/codes") List<TerminologyService.ConceptView> lookup(@AuthenticationPrincipal Jwt jwt, @RequestParam String system, @RequestParam String code, @RequestParam(required = false) UUID release) {
        return service.lookup(Principal.from(jwt), system, code, release);
    }
}

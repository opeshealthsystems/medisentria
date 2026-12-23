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
    /** Base64; empty in platform mode. */
    record SignatureBody(String signature) {}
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
    @GetMapping("/releases/{id}/signature") TerminologyService.SignatureView signature(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.signature(Principal.from(jwt), id); }
    @PostMapping("/releases/{id}/signature") TerminologyService.SignatureView sign(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody SignatureBody body) { return service.sign(Principal.from(jwt), id, body.signature()); }
    @PostMapping("/releases/{id}/signature/verification") TerminologyService.SignatureView verifySignature(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.verifySignature(Principal.from(jwt), id); }
    @GetMapping("/releases/{id}/statement") org.springframework.http.ResponseEntity<byte[]> statement(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return org.springframework.http.ResponseEntity.ok().contentType(org.springframework.http.MediaType.APPLICATION_OCTET_STREAM)
            .header("Content-Disposition", "attachment; filename=\"code-set-" + id + ".txt\"").body(service.statement(Principal.from(jwt), id));
    }
    @PostMapping("/rollbacks") TerminologyService.ReleaseView rollback(@AuthenticationPrincipal Jwt jwt, @RequestBody RollbackBody body) { return service.rollback(Principal.from(jwt), body.systemUri(), body.approvalRef()); }
    @GetMapping("/codes") List<TerminologyService.ConceptView> lookup(@AuthenticationPrincipal Jwt jwt, @RequestParam String system, @RequestParam String code, @RequestParam(required = false) UUID release) {
        return service.lookup(Principal.from(jwt), system, code, release);
    }
}

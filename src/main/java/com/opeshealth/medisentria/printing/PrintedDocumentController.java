package com.opeshealth.medisentria.printing;

import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.printing.PrintedDocumentService.*;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
class PrintedDocumentController {
    private static final String BASE = "/api/v1/foundation/printed-documents";
    private final PrintedDocumentService service;
    PrintedDocumentController(PrintedDocumentService service) { this.service = service; }

    @PostMapping(BASE) DocumentView register(@AuthenticationPrincipal Jwt jwt, @RequestBody RegisterCommand body) { return service.register(Principal.from(jwt), body); }
    @GetMapping(BASE) ResponseEntity<List<DocumentView>> mine(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.mine(Principal.from(jwt), cursor, limit).response(); }
    @PostMapping(BASE + "/{id}/withdrawal") DocumentView withdraw(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.withdraw(Principal.from(jwt), id); }

    /** A question with a long list of references, so it is asked in the body. It changes nothing. */
    @PostMapping(BASE + "/facility-names") Map<UUID, String> names(@AuthenticationPrincipal Jwt jwt, @RequestBody List<UUID> refs) { return service.facilityNames(Principal.from(jwt), refs); }

    /** Open to everyone: whether a number is genuine, and nothing about what the document says. */
    @GetMapping("/api/v1/public/document-status/{number}") ResponseEntity<PublicAnswer> status(@PathVariable String number) { return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.status(number)); }
}

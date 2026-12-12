package com.opeshealth.medisentria.imports;

import com.opeshealth.medisentria.foundation.Principal;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

/** Import centre API. Scope and identity come from the token; the upload body carries the CSV text (at most 2 MB). */
@RestController
@RequestMapping("/api/v1/imports")
class ImportController {
    private final ImportService service;
    ImportController(ImportService service) { this.service = service; }

    record RejectBody(String reasonCode) {}
    private static final MediaType CSV = new MediaType("text", "csv", java.nio.charset.StandardCharsets.UTF_8);
    private static ResponseEntity<String> csv(String name, String body) {
        return ResponseEntity.ok().contentType(CSV).header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + name + "\"")
            .header("X-Content-Type-Options", "nosniff").body(body);
    }

    @GetMapping("/datasets") List<ImportService.DatasetView> datasets(@AuthenticationPrincipal Jwt jwt) { return service.catalogue(Principal.from(jwt)); }
    @GetMapping("/datasets/{code}/template") ResponseEntity<String> template(@AuthenticationPrincipal Jwt jwt, @PathVariable String code) {
        return csv(code + "-template.csv", service.template(Principal.from(jwt), code));
    }
    @GetMapping("/datasets/{code}/guide") ResponseEntity<String> guide(@AuthenticationPrincipal Jwt jwt, @PathVariable String code) {
        return csv(code + "-guide.csv", service.guide(Principal.from(jwt), code));
    }
    @PostMapping("/batches") ImportService.BatchView upload(@AuthenticationPrincipal Jwt jwt, @RequestBody ImportService.UploadCommand body) { return service.upload(Principal.from(jwt), body); }
    @GetMapping("/batches") ImportService.Page batches(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String state, @RequestParam(required = false) String dataset,
                                                     @RequestParam(required = false) Long cursor) { return service.batches(Principal.from(jwt), state, dataset, cursor); }
    @GetMapping("/batches/{id}") ImportService.Detail detail(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.detail(Principal.from(jwt), id); }
    @GetMapping("/batches/{id}/errors") ResponseEntity<String> errors(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return csv("import-" + id + "-errors.csv", service.errorReport(Principal.from(jwt), id));
    }
    @PostMapping("/batches/{id}/approval") ImportService.BatchView approve(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.approve(Principal.from(jwt), id); }
    @PostMapping("/batches/{id}/rejection") ImportService.BatchView reject(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody RejectBody body) {
        return service.reject(Principal.from(jwt), id, body.reasonCode());
    }
}

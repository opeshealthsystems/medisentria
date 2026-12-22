package com.opeshealth.medisentria.documents;

import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.documents.DocumentService.*;
import java.time.LocalDate;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/documents")
class DocumentController {
    record UploadBody(UUID docId, String subjectRef, String classification, String contentType, LocalDate retentionUntil, String contentBase64) {}
    record HoldBody(boolean place, String reference) {}
    record DisposeBody(String approvalRef) {}
    private final DocumentService service;
    DocumentController(DocumentService service) { this.service = service; }

    @PostMapping DocumentView upload(@AuthenticationPrincipal Jwt jwt, @RequestBody UploadBody b) {
        byte[] bytes;
        try { bytes = Base64.getDecoder().decode(b.contentBase64()); } catch (Exception e) { throw new IllegalArgumentException("Invalid content"); }
        return service.upload(Principal.from(jwt), b.docId(), b.subjectRef(), b.classification(), b.contentType(), b.retentionUntil(), bytes);
    }
    @GetMapping ResponseEntity<List<DocumentView>> list(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String subjectRef, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.listPage(Principal.from(jwt), subjectRef, cursor, limit).response(); }
    @GetMapping("/{id}") DocumentView detail(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.detail(Principal.from(jwt), id); }
    @PostMapping("/{id}/scan") DocumentView scan(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.scan(Principal.from(jwt), id); }
    @GetMapping("/{id}/content") ResponseEntity<byte[]> content(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        Content c = service.read(Principal.from(jwt), id);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(c.contentType())).cacheControl(CacheControl.noStore())
            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"document\"").header("X-Content-Type-Options", "nosniff").header("X-Content-SHA256", c.sha256()).body(c.bytes());
    }
    @PostMapping("/{id}/hold") DocumentView hold(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody HoldBody b) { return service.hold(Principal.from(jwt), id, b.place(), b.reference()); }
    @PostMapping("/{id}/disposal") DocumentView dispose(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody DisposeBody b) { return service.dispose(Principal.from(jwt), id, b.approvalRef()); }
    @GetMapping("/report") Report report(@AuthenticationPrincipal Jwt jwt) { return service.report(Principal.from(jwt)); }
    @GetMapping("/report/export") org.springframework.http.ResponseEntity<byte[]> exportReport(@AuthenticationPrincipal Jwt jwt) {
        return exporter.csv(Principal.from(jwt), "documents-report", "document_management", () -> service.report(Principal.from(jwt)));
    }
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.medisentria.reporting.ReportExporter exporter;
}

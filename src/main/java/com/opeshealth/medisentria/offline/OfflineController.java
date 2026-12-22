package com.opeshealth.medisentria.offline;

import org.springframework.http.ResponseEntity;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.offline.OfflineService.*;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/synchronisation")
class OfflineController {
    record EnrollBody(UUID deviceRef, String label, String operatorSubject, String publicKey, Instant expiresAt) {}
    record ReasonBody(String reasonRef) {}
    record EvidenceBody(String evidenceRef) {}
    record BatchBody(List<Tx> transactions) {}
    record ResolveBody(String decision, String rationaleRef) {}
    private final OfflineService service;
    OfflineController(OfflineService service) { this.service = service; }

    @PostMapping("/devices") DeviceView enroll(@AuthenticationPrincipal Jwt jwt, @RequestBody EnrollBody b) { return service.enroll(Principal.from(jwt), b.deviceRef(), b.label(), b.operatorSubject(), b.publicKey(), b.expiresAt()); }
    @GetMapping("/devices") ResponseEntity<List<DeviceView>> list(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.listPage(Principal.from(jwt), cursor, limit).response(); }
    @GetMapping("/devices/{id}") DeviceView detail(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.detail(Principal.from(jwt), id); }
    @PostMapping("/devices/{id}/revocation") DeviceView revoke(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ReasonBody b) { return service.revoke(Principal.from(jwt), id, b.reasonRef()); }
    @PostMapping("/devices/{id}/wipe-confirmation") DeviceView wipe(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody EvidenceBody b) { return service.confirmWipe(Principal.from(jwt), id, b.evidenceRef()); }
    @GetMapping("/devices/{id}/reference-data") ReferenceData reference(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.referenceData(Principal.from(jwt), id); }
    @PostMapping("/devices/{id}/batches") BatchResult sync(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody BatchBody b) { return service.sync(Principal.from(jwt), id, b.transactions()); }
    @GetMapping("/devices/{id}/transactions") ResponseEntity<List<TxView>> transactions(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) { return service.transactionsPage(Principal.from(jwt), id, cursor, limit).response(); }
    @PostMapping("/devices/{id}/transactions/{seq}/resolution") TxView resolve(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @PathVariable long seq, @RequestBody ResolveBody b) { return service.resolve(Principal.from(jwt), id, seq, b.decision(), b.rationaleRef()); }
    @GetMapping("/report") Report report(@AuthenticationPrincipal Jwt jwt) { return service.report(Principal.from(jwt)); }
    @GetMapping("/report/export") org.springframework.http.ResponseEntity<byte[]> exportReport(@AuthenticationPrincipal Jwt jwt) {
        return exporter.csv(Principal.from(jwt), "synchronisation-report", "offline_operations", () -> forExport(service.report(Principal.from(jwt))));
    }
    /** The CSV carries counts only, not the device identifiers. */
    record ReportFile(java.util.Map<String, Long> devicesByState, long wipeOutstanding, long transactions, long applied, long conflictsOpen, java.util.Map<String, Long> rejectedByReason, long maxBacklogSeconds) {}
    static ReportFile forExport(Report r) {
        return new ReportFile(r.devicesByState(), r.wipeOutstanding(), r.transactions(), r.applied(), r.conflictsOpen(), r.rejectedByReason(), r.maxBacklogSeconds());
    }
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.medisentria.reporting.ReportExporter exporter;
}

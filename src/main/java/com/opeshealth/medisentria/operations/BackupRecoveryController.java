package com.opeshealth.medisentria.operations;

import org.springframework.http.ResponseEntity;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.operations.BackupRecoveryService.*;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

/** Typed backup and recovery commands; no generic update. */
@RestController
@RequestMapping("/api/v1/operations/backups")
class BackupRecoveryController {
    record ScheduleBody(UUID backupId, String backupRef, String serviceRef, String storageRegion, String encryptionKeyRef, Instant watermark, String expectedChecksum, Long inventoryCount) {}
    record ValidateBody(String observedChecksum, Long observedCount, String evidenceRef) {}
    record RestoreBody(String targetRef, Instant startedAt, Instant completedAt, String evidenceRef) {}
    record ExerciseBody(Long sourceEvents, Long replayedEvents, Boolean ledgerConsistent, String evidenceRef) {}
    private final BackupRecoveryService service;
    BackupRecoveryController(BackupRecoveryService service) { this.service = service; }

    @PostMapping("/records") BackupView schedule(@AuthenticationPrincipal Jwt jwt, @RequestBody ScheduleBody b) {
        return service.schedule(Principal.from(jwt), b.backupId(), b.backupRef(), b.serviceRef(), b.storageRegion(), b.encryptionKeyRef(), b.watermark(), b.expectedChecksum(), b.inventoryCount());
    }
    @GetMapping("/records") ResponseEntity<List<BackupView>> list(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String status, @RequestParam(required = false) String search,
                                                  @RequestParam(required = false) Instant periodStart, @RequestParam(required = false) Instant periodEnd, @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) {
        return service.backupsPage(Principal.from(jwt), status, search, periodStart, periodEnd, cursor, limit).response();
    }
    @GetMapping("/records/{id}") BackupView detail(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { return service.detail(Principal.from(jwt), id); }
    @PostMapping("/records/{id}/validate") BackupView validate(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ValidateBody b) { return service.validate(Principal.from(jwt), id, b.observedChecksum(), b.observedCount(), b.evidenceRef()); }
    @PostMapping("/records/{id}/restore") BackupView restore(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody RestoreBody b) { return service.restore(Principal.from(jwt), id, b.targetRef(), b.startedAt(), b.completedAt(), b.evidenceRef()); }
    @PostMapping("/records/{id}/exercise") BackupView exercise(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody ExerciseBody b) { return service.exercise(Principal.from(jwt), id, b.sourceEvents(), b.replayedEvents(), b.ledgerConsistent(), b.evidenceRef()); }
    @GetMapping("/report") Report report(@AuthenticationPrincipal Jwt jwt) { return service.report(Principal.from(jwt)); }
    @GetMapping("/report/export") org.springframework.http.ResponseEntity<byte[]> exportReport(@AuthenticationPrincipal Jwt jwt) {
        return exporter.csv(Principal.from(jwt), "backups-report", "backup_recovery", () -> service.report(Principal.from(jwt)));
    }
    @org.springframework.beans.factory.annotation.Autowired private com.opeshealth.medisentria.reporting.ReportExporter exporter;
}

package com.opeshealth.medisentria.operations;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CORE-23 backup and disaster recovery (authority: RecoveryExercise). Workflow: an SRE schedules an encrypted backup into a Cameroon-approved storage region; an SRE or security
 * administrator other than the scheduler validates inventory and checksum (a mismatch quarantines the backup); an SRE restores a validated backup into an isolated environment
 * (step-up; the production service is never a restore target); a security administrator other than the restorer runs the integrity and failover exercise (step-up), recording
 * ledger/event replay consistency: a mismatch is a FAILED exercise, never a pass. Auditors read. Report: RPO, RTO and restore success; missing values are null, never zero.
 * Native implementation (binding reuse decision for CORE-23: NATIVE, no useful HealthCore code).
 * Gaps: the approved storage regions are a fixed list here, not a governed configuration; checksums, restore timings and replay counts are reported by the operator, the
 * service does not run backups or restores itself; no OHN ops integration.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class BackupRecoveryService {
    static final Set<String> PURPOSE = Set.of("backup_recovery");
    public static final Gate.Requirement SCHEDULE = Gate.Requirement.of(Set.of("sre"), PURPOSE, false);
    public static final Gate.Requirement VALIDATE = Gate.Requirement.of(Set.of("sre", "security_admin"), PURPOSE, false);
    public static final Gate.Requirement RESTORE = Gate.Requirement.of(Set.of("sre"), PURPOSE, true);
    public static final Gate.Requirement EXERCISE = Gate.Requirement.of(Set.of("security_admin"), PURPOSE, true);
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("sre", "security_admin", "auditor"), PURPOSE, false);
    static final Set<String> STATES = Set.of("SCHEDULED", "VALIDATED", "QUARANTINED", "RESTORED", "PASSED", "FAILED");
    static final String ISOLATED_PREFIX = "isolated:";

    public record Event(String state, String evidenceRef, String detailRef, String reasonCode, Long n1, Long n2, Instant startedAt, Instant completedAt, String actor, Instant at) {}
    public record BackupView(UUID backupId, String backupRef, String serviceRef, String storageRegion, String encryptionKeyRef, Instant watermark, String expectedChecksum,
        long inventoryCount, String status, String scheduledBy, String validatedBy, String restoredBy, String restoreTarget, Instant restoreTime, Double rpoMinutes,
        Double rtoMinutes, String evidenceRef, String reasonCode, List<Event> timeline, Instant createdAt) {}
    public record Report(long backups, long scheduled, long validated, long quarantined, long restored, long passed, long failed, Double restoreSuccessRate,
        Double meanRpoMinutes, Double meanRtoMinutes, Double maxRtoMinutes, long unresolvedExceptions, Instant sourceWatermark) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    public BackupRecoveryService(JdbcTemplate db, Gate gate, AuditService audit) { this.db = db; this.gate = gate; this.audit = audit; }

    private static Instant ts(Timestamp t) { return t == null ? null : t.toInstant(); }
    private static Long lng(java.sql.ResultSet rs, int i) throws java.sql.SQLException { long v = rs.getLong(i); return rs.wasNull() ? null : v; }
    static Double minutes(Instant from, Instant to) { return from == null || to == null ? null : Math.round(Duration.between(from, to).toMillis() / 600.0) / 100.0; }

    /** The derived state: the latest event, or SCHEDULED when there is none. */
    static String state(List<Event> timeline) { return timeline.isEmpty() ? "SCHEDULED" : timeline.getLast().state(); }

    /** A restore target is acceptable only when it is explicitly an isolated environment and is not the service being recovered. */
    static boolean isolatedTarget(String target, String serviceRef) { return target.startsWith(ISOLATED_PREFIX) && target.length() > ISOLATED_PREFIX.length() && !target.equals(serviceRef); }

    private BackupView view(Principal p, UUID id) {
        UUID t = p.scope().tenantId();
        var r = db.query("select backup_ref,service_ref,storage_region,encryption_key_ref,watermark,expected_checksum,inventory_count,scheduled_by,created_at from br_backup where tenant_id=? and backup_id=?",
            (rs, n) -> new Object[] { rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), ts(rs.getTimestamp(5)), rs.getString(6), rs.getLong(7), rs.getString(8), ts(rs.getTimestamp(9)) }, t, id);
        if (r.isEmpty()) throw new FoundationExceptions.Missing();
        Object[] o = r.getFirst();
        List<Event> timeline = db.query("select state,evidence_ref,detail_ref,reason_code,n1,n2,started_at,completed_at,actor,occurred_at from br_event where tenant_id=? and backup_id=? order by seq",
            (rs, n) -> new Event(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), lng(rs, 5), lng(rs, 6), ts(rs.getTimestamp(7)), ts(rs.getTimestamp(8)), rs.getString(9), ts(rs.getTimestamp(10))), t, id);
        String validatedBy = null, restoredBy = null, target = null, reason = null, evidence = null;
        Instant restoreTime = null; Double rto = null;
        for (Event e : timeline) {
            if (e.state().equals("VALIDATED") || e.state().equals("QUARANTINED")) validatedBy = e.actor();
            if (e.state().equals("RESTORED")) { restoredBy = e.actor(); target = e.detailRef(); restoreTime = e.completedAt(); rto = minutes(e.startedAt(), e.completedAt()); }
            if (e.reasonCode() != null) reason = e.reasonCode();
            evidence = e.evidenceRef();
        }
        Instant watermark = (Instant) o[4], created = (Instant) o[8];
        return new BackupView(id, (String) o[0], (String) o[1], (String) o[2], (String) o[3], watermark, (String) o[5], (Long) o[6], state(timeline), (String) o[7],
            validatedBy, restoredBy, target, restoreTime, minutes(watermark, created), rto, evidence, reason, timeline, created);
    }

    private void event(Principal p, UUID id, String state, String evidence, String detail, String reason, Long n1, Long n2, Instant started, Instant completed) {
        db.update("insert into br_event(tenant_id,backup_id,state,evidence_ref,detail_ref,reason_code,n1,n2,started_at,completed_at,actor) values (?,?,?,?,?,?,?,?,?,?,?)",
            p.scope().tenantId(), id, state, evidence, detail, reason, n1, n2, started == null ? null : Timestamp.from(started), completed == null ? null : Timestamp.from(completed), p.actor());
    }

    private static FoundationExceptions.Conflict invalid(BackupView v) { return new FoundationExceptions.Conflict("INVALID_STATE_" + v.status()); }

    /** Schedules an encrypted backup. Replaying the same id with the same content returns the stored record. */
    @Transactional
    public BackupView schedule(Principal p, UUID backupId, String backupRef, String serviceRef, String storageRegion, String encryptionKeyRef, Instant watermark,
                               String expectedChecksum, Long inventoryCount) {
        gate.require(p, "BACKUP_SCHEDULE", SCHEDULE);
        Check.required(backupId, "backupId"); Check.match(backupRef, Check.REF, "backupRef"); Check.match(serviceRef, Check.REF, "serviceRef");
        Check.match(storageRegion, Check.CODE, "storageRegion"); Check.required(watermark, "watermark"); Check.match(expectedChecksum, Check.REF, "expectedChecksum");
        Check.required(inventoryCount, "inventoryCount");
        if (inventoryCount < 0) throw new IllegalArgumentException("Invalid inventoryCount");
        if (watermark.isAfter(Instant.now().plusSeconds(60))) throw new IllegalArgumentException("Invalid watermark");
        if (encryptionKeyRef != null) Check.match(encryptionKeyRef, Check.REF, "encryptionKeyRef");
        watermark = watermark.truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        UUID t = p.scope().tenantId();
        var prior = db.query("select backup_ref,service_ref,storage_region,encryption_key_ref,watermark,expected_checksum,inventory_count from br_backup where tenant_id=? and backup_id=?",
            (rs, n) -> Arrays.asList(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), ts(rs.getTimestamp(5)), rs.getString(6), rs.getLong(7)), t, backupId);
        if (!prior.isEmpty()) {
            if (prior.getFirst().equals(Arrays.asList(backupRef, serviceRef, storageRegion, encryptionKeyRef, watermark, expectedChecksum, inventoryCount))) return view(p, backupId);
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        if (encryptionKeyRef == null) throw gate.reject(p, "BACKUP_SCHEDULE", "br_backup", backupId.toString(), "backup_recovery", "UNENCRYPTED_BACKUP");
        if (!com.opeshealth.medisentria.foundation.settings.CountryProfile.current().backupStorageRegions().contains(storageRegion)) throw gate.reject(p, "BACKUP_SCHEDULE", "br_backup", backupId.toString(), "backup_recovery", "STORAGE_NOT_APPROVED");
        if (!db.queryForList("select 1 from br_backup where tenant_id=? and backup_ref=?", Integer.class, t, backupRef).isEmpty())
            throw gate.reject(p, "BACKUP_SCHEDULE", "br_backup", backupId.toString(), "backup_recovery", "BACKUP_REF_EXISTS");
        db.update("insert into br_backup(tenant_id,backup_id,backup_ref,service_ref,storage_region,encryption_key_ref,watermark,expected_checksum,inventory_count,scheduled_by) values (?,?,?,?,?,?,?,?,?,?)",
            t, backupId, backupRef, serviceRef, storageRegion, encryptionKeyRef, Timestamp.from(watermark), expectedChecksum, inventoryCount, p.actor());
        audit.record(p, "BACKUP_SCHEDULE", "br_backup", backupId.toString(), "backup_recovery", "SCHEDULED");
        return view(p, backupId);
    }

    /** Someone other than the scheduler checks the inventory and checksum. A mismatch quarantines the backup (recorded, never restorable). */
    @Transactional
    public BackupView validate(Principal p, UUID id, String observedChecksum, Long observedCount, String evidenceRef) {
        gate.require(p, "BACKUP_VALIDATE", VALIDATE);
        Check.match(observedChecksum, Check.REF, "observedChecksum"); Check.required(observedCount, "observedCount"); Check.match(evidenceRef, Check.REF, "evidenceRef");
        BackupView v = view(p, id);
        if (v.status().equals("VALIDATED") || v.status().equals("QUARANTINED")) {
            Event last = v.timeline().getLast();
            if (last.actor().equals(p.actor()) && observedChecksum.equals(last.detailRef()) && observedCount.equals(last.n1()) && evidenceRef.equals(last.evidenceRef())) return v;
            throw invalid(v);
        }
        if (!v.status().equals("SCHEDULED")) throw invalid(v);
        if (p.actor().equals(v.scheduledBy())) throw gate.reject(p, "BACKUP_VALIDATE", "br_backup", id.toString(), "backup_recovery", "SELF_VALIDATION");
        String reason = !observedChecksum.equals(v.expectedChecksum()) ? "CHECKSUM_MISMATCH" : observedCount != v.inventoryCount() ? "INVENTORY_MISMATCH" : null;
        String state = reason == null ? "VALIDATED" : "QUARANTINED";
        event(p, id, state, evidenceRef, observedChecksum, reason, observedCount, null, null, null);
        audit.record(p, "BACKUP_VALIDATE", "br_backup", id.toString(), "backup_recovery", reason == null ? state : reason);
        return view(p, id);
    }

    /** Restores a validated backup into an isolated environment. The production service is never a target. Requires step-up. */
    @Transactional
    public BackupView restore(Principal p, UUID id, String targetRef, Instant startedAt, Instant completedAt, String evidenceRef) {
        gate.require(p, "BACKUP_RESTORE", RESTORE);
        Check.match(targetRef, Check.REF, "targetRef"); Check.required(startedAt, "startedAt"); Check.required(completedAt, "completedAt"); Check.match(evidenceRef, Check.REF, "evidenceRef");
        startedAt = startedAt.truncatedTo(java.time.temporal.ChronoUnit.MICROS); completedAt = completedAt.truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        if (completedAt.isBefore(startedAt) || completedAt.isAfter(Instant.now().plusSeconds(60))) throw new IllegalArgumentException("Invalid completedAt");
        BackupView v = view(p, id);
        if (v.status().equals("RESTORED") && p.actor().equals(v.restoredBy()) && targetRef.equals(v.restoreTarget()) && completedAt.equals(v.restoreTime())) return v;
        if (!v.status().equals("VALIDATED")) {
            if (v.status().equals("QUARANTINED")) throw gate.reject(p, "BACKUP_RESTORE", "br_backup", id.toString(), "backup_recovery", "BACKUP_QUARANTINED");
            throw invalid(v);
        }
        boolean production = !isolatedTarget(targetRef, v.serviceRef())
            || !db.queryForList("select 1 from br_backup where tenant_id=? and service_ref=?", Integer.class, p.scope().tenantId(), targetRef).isEmpty();
        if (production) throw gate.reject(p, "BACKUP_RESTORE", "br_backup", id.toString(), "backup_recovery", "RESTORE_TARGETS_PRODUCTION");
        event(p, id, "RESTORED", evidenceRef, targetRef, null, null, null, startedAt, completedAt);
        audit.record(p, "BACKUP_RESTORE", "br_backup", id.toString(), "backup_recovery", "RESTORED");
        return view(p, id);
    }

    /** A security administrator other than the restorer runs the integrity and failover exercise. Replay or ledger inconsistency fails the exercise. Requires step-up. */
    @Transactional
    public BackupView exercise(Principal p, UUID id, Long sourceEvents, Long replayedEvents, Boolean ledgerConsistent, String evidenceRef) {
        gate.require(p, "RECOVERY_EXERCISE", EXERCISE);
        Check.required(sourceEvents, "sourceEvents"); Check.required(replayedEvents, "replayedEvents"); Check.required(ledgerConsistent, "ledgerConsistent");
        Check.match(evidenceRef, Check.REF, "evidenceRef");
        if (sourceEvents < 0 || replayedEvents < 0) throw new IllegalArgumentException("Invalid event counts");
        BackupView v = view(p, id);
        if (v.status().equals("PASSED") || v.status().equals("FAILED")) {
            Event last = v.timeline().getLast();
            if (last.actor().equals(p.actor()) && sourceEvents.equals(last.n1()) && replayedEvents.equals(last.n2()) && evidenceRef.equals(last.evidenceRef())) return v;
            throw invalid(v);
        }
        if (!v.status().equals("RESTORED")) throw invalid(v);
        if (p.actor().equals(v.restoredBy())) throw gate.reject(p, "RECOVERY_EXERCISE", "br_backup", id.toString(), "backup_recovery", "SELF_EXERCISE");
        String reason = !sourceEvents.equals(replayedEvents) ? "REPLAY_INCONSISTENT" : !ledgerConsistent ? "LEDGER_INCONSISTENT" : null;
        String state = reason == null ? "PASSED" : "FAILED";
        event(p, id, state, evidenceRef, null, reason, sourceEvents, replayedEvents, null, null);
        audit.record(p, "RECOVERY_EXERCISE", "br_backup", id.toString(), "backup_recovery", reason == null ? state : reason);
        return view(p, id);
    }

    @Transactional(readOnly = true)
    public BackupView detail(Principal p, UUID id) { gate.require(p, "BACKUP_READ", READ); return view(p, id); }

    /** Backups, newest first, optionally filtered by status, scheduling period and a search over backup and service references. */
    @Transactional(readOnly = true)
    public List<BackupView> backups(Principal p, String status, String search, Instant from, Instant to) { return Keyset.all((c, n) -> backupsPage(p, status, search, from, to, c, n)); }

    @Transactional(readOnly = true)
    public Keyset.Page<BackupView> backupsPage(Principal p, String status, String search, Instant from, Instant to, String cursor, Integer limit) {
        gate.require(p, "BACKUP_LIST", READ);
        if (status != null && !status.isBlank()) Check.in(status, STATES, "status");
        String q = search == null ? "" : search.trim().toLowerCase(Locale.ROOT);
        if (q.length() > 200) throw new IllegalArgumentException("Invalid search");
        // The period, the derived status and the search all run in SQL before the page cut.
        String st = status == null || status.isBlank() ? null : status;
        return Keyset.ofIds(db, "br_backup", "backup_id", "created_at", " and (?::timestamptz is null or created_at>=?::timestamptz) and (?::timestamptz is null or created_at<?::timestamptz) and (?::text is null or coalesce((select e.state from br_event e where e.tenant_id=br_backup.tenant_id and e.backup_id=br_backup.backup_id order by e.seq desc limit 1),'SCHEDULED')=?) and (?='' or strpos(lower(backup_ref),?)>0 or strpos(lower(service_ref),?)>0)",
            p.scope().tenantId(), new Object[] { tsOrNull(from), tsOrNull(from), tsOrNull(to), tsOrNull(to), st, st, q, q, q }, cursor, limit, i -> view(p, i));
    }
    private static Timestamp tsOrNull(Instant i) { return i == null ? null : Timestamp.from(i); }

    private static Double mean(double sum, double count) { return count == 0 ? null : Math.round(sum / count * 100) / 100.0; }

    /** RPO, RTO and restore success. Success rate, RPO and RTO are null (not zero) when nothing has been measured. */
    @Transactional(readOnly = true)
    public Report report(Principal p) {
        gate.require(p, "BACKUP_REPORT", READ);
        UUID t = p.scope().tenantId();
        // One row per backup, read in a single pass: its latest state, its last restore and its latest event.
        Map<String, Long> n = new HashMap<>(); double[] rpo = new double[2], rto = { 0, 0, Double.NEGATIVE_INFINITY }; Instant[] mark = new Instant[1];
        db.query("select l.state,b.watermark,b.created_at,r.started_at,r.completed_at,l.occurred_at from br_backup b left join (select distinct on (backup_id) backup_id,state,max(occurred_at) over (partition by backup_id) as occurred_at from br_event where tenant_id=? order by backup_id,seq desc) l on l.backup_id=b.backup_id"
            + " left join (select distinct on (backup_id) backup_id,started_at,completed_at from br_event where tenant_id=? and state='RESTORED' order by backup_id,seq desc) r on r.backup_id=b.backup_id where b.tenant_id=?", (org.springframework.jdbc.core.RowCallbackHandler) rs -> {
                n.merge(rs.getString(1) == null ? "SCHEDULED" : rs.getString(1), 1L, Long::sum);
                Instant created = ts(rs.getTimestamp(3)), last = ts(rs.getTimestamp(6));
                Double lost = minutes(ts(rs.getTimestamp(2)), created), took = minutes(ts(rs.getTimestamp(4)), ts(rs.getTimestamp(5)));
                if (lost != null) { rpo[0] += lost; rpo[1]++; }
                if (took != null) { rto[0] += took; rto[1]++; rto[2] = Math.max(rto[2], took); }
                for (Instant at : new Instant[] { created, last }) if (at != null && (mark[0] == null || at.isAfter(mark[0]))) mark[0] = at;
            }, t, t, t);
        java.util.function.ToLongFunction<String> of = x -> n.getOrDefault(x, 0L);
        long passed = of.applyAsLong("PASSED"), failed = of.applyAsLong("FAILED");
        Double rate = passed + failed == 0 ? null : Math.round(passed * 10000.0 / (passed + failed)) / 100.0;
        return new Report(n.values().stream().mapToLong(Long::longValue).sum(), of.applyAsLong("SCHEDULED"), of.applyAsLong("VALIDATED"), of.applyAsLong("QUARANTINED"), of.applyAsLong("RESTORED"), passed, failed, rate,
            mean(rpo[0], rpo[1]), mean(rto[0], rto[1]), rto[1] == 0 ? null : rto[2], of.applyAsLong("QUARANTINED") + failed, mark[0]);
    }
}

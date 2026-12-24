package com.opeshealth.medisentria.foundation.audit;

import com.opeshealth.medisentria.DatabaseScope;
import com.opeshealth.medisentria.Scope;
import com.opeshealth.medisentria.foundation.Check;
import com.opeshealth.medisentria.foundation.FoundationExceptions;
import com.opeshealth.medisentria.foundation.Principal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * CORE-17. Append-only audit with a per-tenant SHA-256 hash chain, stored with forced row security.
 * Chain construction is adapted from HealthCore ClinicalAuditService (genesis hash, canonical pipe-joined fields,
 * chain verification). It is re-implemented on JDBC/Flyway/RLS rather than imported, because the upstream
 * implementation depends on JPA and Liquibase.
 *
 * Only opaque identifiers and reason codes are stored: no free text and no patient data.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class AuditService {
    public static final String GENESIS = "0".repeat(64);
    public record Receipt(long seq, String hash, UUID eventId) {}
    public record Row(long seq, UUID eventId, String actor, String action, String resourceType, String resourceRef,
                      String purpose, String decision, String reasonCode, String correlationId, Instant occurredAt,
                      String prevHash, String hash, String resourceVersion) {}
    public record Verification(boolean valid, long verifiedCount, Long brokenAtSeq, String problem) {}
    public record Coverage(long total, long allowed, long denied, Map<String, Long> byAction, Verification integrity) {}

    private final JdbcTemplate db;
    public AuditService(JdbcTemplate db) { this.db = db; }

    private static final org.springframework.jdbc.core.RowMapper<Row> MAP = (rs, i) -> new Row(rs.getLong("seq"),
        rs.getObject("event_id", UUID.class), rs.getString("actor"), rs.getString("action"), rs.getString("resource_type"),
        rs.getString("resource_ref"), rs.getString("purpose"), rs.getString("decision"), rs.getString("reason_code"),
        rs.getString("correlation_id"), rs.getObject("occurred_at", java.time.OffsetDateTime.class).toInstant(),
        rs.getString("prev_hash"), rs.getString("hash"), rs.getString("resource_version"));
    private static final String COLUMNS = "seq,event_id,actor,action,resource_type,resource_ref,purpose,decision,reason_code,correlation_id,occurred_at,prev_hash,hash,resource_version";

    /** Success path: joins the caller's transaction, so an unavailable audit store rolls the operation back (fail closed). */
    @Transactional(propagation = Propagation.MANDATORY)
    public Receipt record(Principal p, String action, String resourceType, String resourceRef, String purpose, String reasonCode) {
        return append(p, action, resourceType, resourceRef, purpose, "ALLOW", reasonCode, null);
    }

    /** As above, naming the version (revision, definition or release) of the record acted on. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Receipt record(Principal p, String action, String resourceType, String resourceRef, String purpose, String reasonCode, String resourceVersion) {
        return append(p, action, resourceType, resourceRef, purpose, "ALLOW", reasonCode, resourceVersion);
    }

    /** Denial/rejection path: separate transaction, so the evidence survives the rolled-back operation. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Receipt recordDenial(Principal p, String action, String resourceType, String resourceRef, String purpose, String reasonCode) {
        return append(p, action, resourceType, resourceRef, purpose, "DENY", reasonCode, null);
    }

    /** An action admitted only as a named exception (suspended tenant): committed on its own before the operation runs, so it exists whatever the outcome. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Receipt recordException(Principal p, String action, String resourceType, String resourceRef, String purpose, String reasonCode) {
        return append(p, action, resourceType, resourceRef, purpose, "ALLOW", reasonCode, null);
    }

    private Receipt append(Principal p, String action, String resourceType, String resourceRef, String purpose, String decision, String reason, String version) {
        Scope scope = p.scope();
        DatabaseScope.bind(db, scope);
        String correlation = correlation();
        String ref = resourceRef == null || !Check.REF.matcher(resourceRef).matches() ? "redacted:" + sha256(String.valueOf(resourceRef)).substring(0, 32) : resourceRef;
        String actor = safeActor(scope.actor());
        String cleanReason = reason != null && reason.matches("[A-Z0-9_.:-]{1,100}") ? reason : "UNSPECIFIED";
        String cleanVersion = version == null || version.isBlank() ? null : version.matches("[A-Za-z0-9_.:-]{1,100}") ? version : "redacted:" + sha256(version).substring(0, 32);
        String tenant = scope.tenantId().toString();
        // Serialise appends per tenant so the chain has no forks. Released at commit/rollback.
        db.queryForObject("select count(*) from (select pg_advisory_xact_lock(hashtextextended(?,0))) t", Long.class, tenant);
        var head = db.query("select seq,hash from audit_event where tenant_id=? order by seq desc limit 1",
            (rs, i) -> new Object[]{rs.getLong(1), rs.getString(2)}, scope.tenantId());
        long seq = head.isEmpty() ? 1 : (Long) head.getFirst()[0] + 1;
        String prev = head.isEmpty() ? GENESIS : (String) head.getFirst()[1];
        Instant at = Instant.now().truncatedTo(ChronoUnit.MICROS);
        String hash = hash(prev, tenant, seq, actor, action, resourceType, ref, decision, purpose, cleanReason, correlation, at, cleanVersion);
        UUID eventId = UUID.randomUUID();
        db.update("insert into audit_event(tenant_id,seq,event_id,actor,action,resource_type,resource_ref,purpose,decision,reason_code,correlation_id,occurred_at,prev_hash,hash,resource_version) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
            scope.tenantId(), seq, eventId, actor, action, resourceType, ref, purpose, decision, cleanReason, correlation,
            java.sql.Timestamp.from(at), prev, hash, cleanVersion);
        return new Receipt(seq, hash, eventId);
    }

    /** Adapted from HealthCore ClinicalAuditService.computeSha256, extended with purpose, decision, reason, correlation and time. */
    public static String hash(String prev, String tenant, long seq, String actor, String action, String resourceType,
                              String resourceRef, String decision, String purpose, String reason, String correlation, Instant at) {
        return sha256(String.join("|", prev, tenant, Long.toString(seq), actor, action, resourceType, resourceRef,
            decision, purpose, reason, correlation, at.toString()));
    }
    /**
     * The hash of an event that names a record version: the same fields followed by the version. Without a version it is exactly the hash above, so events written before
     * versions existed still verify; adding, changing or removing a version afterwards changes the recomputed hash.
     */
    public static String hash(String prev, String tenant, long seq, String actor, String action, String resourceType,
                              String resourceRef, String decision, String purpose, String reason, String correlation, Instant at, String version) {
        if (version == null) return hash(prev, tenant, seq, actor, action, resourceType, resourceRef, decision, purpose, reason, correlation, at);
        return sha256(String.join("|", prev, tenant, Long.toString(seq), actor, action, resourceType, resourceRef,
            decision, purpose, reason, correlation, at.toString(), "version=" + version));
    }
    static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException ex) { throw new IllegalStateException(ex); }
    }
    static String safeActor(String actor) {
        return actor != null && Check.OPAQUE.matcher(actor).matches() ? actor : "redacted:" + sha256(String.valueOf(actor)).substring(0, 32);
    }
    private static String correlation() {
        String id = org.slf4j.MDC.get("correlationId");
        return id != null && id.matches("[A-Za-z0-9_.:-]{1,100}") ? id : UUID.randomUUID().toString();
    }

    @Transactional(readOnly = true)
    public Verification verify(Scope scope) {
        DatabaseScope.bind(db, scope);
        String expectedPrev = GENESIS;
        long expectedSeq = 1;
        // The chain is read in pieces, so checking a long audit trail never holds it all in memory.
        while (true) {
            var rows = db.query("select " + COLUMNS + " from audit_event where tenant_id=? and seq>=? order by seq limit " + VERIFY_BATCH, MAP, scope.tenantId(), expectedSeq);
            if (expectedSeq == 1 && !db.queryForList("select 1 from audit_event where tenant_id=? and seq<1 limit 1", Integer.class, scope.tenantId()).isEmpty()) return new Verification(false, 0, 0L, "SEQUENCE_OR_PREV_HASH_MISMATCH");
            for (Row row : rows) {
                if (row.seq() != expectedSeq || !expectedPrev.equals(row.prevHash()))
                    return new Verification(false, expectedSeq - 1, row.seq(), "SEQUENCE_OR_PREV_HASH_MISMATCH");
                String recomputed = hash(row.prevHash(), scope.tenantId().toString(), row.seq(), row.actor(), row.action(),
                    row.resourceType(), row.resourceRef(), row.decision(), row.purpose(), row.reasonCode(), row.correlationId(), row.occurredAt(), row.resourceVersion());
                if (!recomputed.equals(row.hash())) return new Verification(false, expectedSeq - 1, row.seq(), "HASH_MISMATCH");
                expectedPrev = row.hash();
                expectedSeq++;
            }
            if (rows.size() < VERIFY_BATCH) return new Verification(true, expectedSeq - 1, null, null);
        }
    }
    private static final int VERIFY_BATCH = 5000;

    @Transactional(readOnly = true)
    public List<Row> export(Scope scope, long afterSeq, int limit) {
        DatabaseScope.bind(db, scope);
        if (limit < 1 || limit > 500) throw new IllegalArgumentException("Invalid limit");
        return db.query("select " + COLUMNS + " from audit_event where tenant_id=? and seq>? order by seq limit ?", MAP,
            scope.tenantId(), Math.max(afterSeq, 0), limit);
    }

    public record Figures(long total, long allowed, long denied, Map<String, Long> byAction) {}
    @Transactional(readOnly = true)
    public Coverage coverage(Scope scope) { Figures f = figures(scope); return new Coverage(f.total(), f.allowed(), f.denied(), f.byAction(), verify(scope)); }

    /** The counts of the coverage report alone, without checking the chain again: for a page that is opened often. */
    @Transactional(readOnly = true)
    public Figures figures(Scope scope) {
        DatabaseScope.bind(db, scope);
        Map<String, Long> byAction = new TreeMap<>();
        long[] totals = new long[3];
        db.query("select action,decision,count(*) from audit_event where tenant_id=? group by action,decision",
            (org.springframework.jdbc.core.RowCallbackHandler) rs -> {
                long n = rs.getLong(3);
                byAction.merge(rs.getString(1), n, Long::sum);
                totals[0] += n;
                if ("DENY".equals(rs.getString(2))) totals[2] += n; else totals[1] += n;
            }, scope.tenantId());
        return new Figures(totals[0], totals[1], totals[2], byAction);
    }

    @Transactional(readOnly = true)
    public Map<String, Long> deniedByReason(Scope scope) {
        DatabaseScope.bind(db, scope);
        Map<String, Long> out = new TreeMap<>();
        db.query("select reason_code,count(*) from audit_event where tenant_id=? and decision='DENY' group by reason_code",
            (org.springframework.jdbc.core.RowCallbackHandler) rs -> out.put(rs.getString(1), rs.getLong(2)), scope.tenantId());
        return out;
    }

    /** Denials by reason within an optional period [from, to). */
    public Map<String, Long> deniedByReason(Scope scope, java.time.Instant from, java.time.Instant to) {
        if (from == null && to == null) return deniedByReason(scope);
        DatabaseScope.bind(db, scope);
        Map<String, Long> out = new TreeMap<>();
        java.sql.Timestamp f = from == null ? null : java.sql.Timestamp.from(from), t = to == null ? null : java.sql.Timestamp.from(to);
        db.query("select reason_code,count(*) from audit_event where tenant_id=? and decision='DENY' and (?::timestamptz is null or occurred_at>=?::timestamptz)"
            + " and (?::timestamptz is null or occurred_at<?::timestamptz) group by reason_code",
            (org.springframework.jdbc.core.RowCallbackHandler) rs -> out.put(rs.getString(1), rs.getLong(2)), scope.tenantId(), f, f, t, t);
        return out;
    }

    public static FoundationExceptions.Unavailable unavailable() { return new FoundationExceptions.Unavailable("AUDIT_UNAVAILABLE"); }
}

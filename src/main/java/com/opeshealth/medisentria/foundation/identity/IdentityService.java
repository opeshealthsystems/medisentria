package com.opeshealth.medisentria.foundation.identity;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.access.AccessService;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CORE-06 authentication and identity policy. Token verification (issuer, audience, signature, expiry, scope claims)
 * is done by the unchanged SecurityConfiguration. This service adds what the token alone cannot express:
 * invited accounts, MFA enrolment evidence, purpose-scoped session registration, and revocation or suspension
 * that is enforced on every foundation operation by Gate.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class IdentityService {
    public static final Gate.Requirement ADMIN = Gate.Requirement.of(Set.of("security_admin", "tenant_admin"), Set.of("foundation_administration"), false);
    public static final Gate.Requirement CONTAIN = Gate.Requirement.of(Set.of("security_admin"), Set.of("foundation_administration"), true);
    public static final Gate.Requirement REVIEW = Gate.Requirement.of(Set.of("security_admin", "auditor"), Set.of("foundation_administration", "audit_review"), false);

    public record EventView(long seq, String eventType, String subject, String sessionRef, String deviceRef, String purpose, String actor, Instant occurredAt) {}
    public record Report(List<EventView> revocationsAndSuspensions, Map<String, Long> deniedByReason, long registeredSessions) {}
    public record Revocation(String kind, String target) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    public IdentityService(JdbcTemplate db, Gate gate, AuditService audit) { this.db = db; this.gate = gate; this.audit = audit; }

    private static final org.springframework.jdbc.core.RowMapper<EventView> MAP = (rs, i) -> new EventView(rs.getLong("seq"), rs.getString("event_type"),
        rs.getString("subject"), rs.getString("session_ref"), rs.getString("device_ref"), rs.getString("purpose"), rs.getString("actor"),
        rs.getObject("occurred_at", java.time.OffsetDateTime.class).toInstant());

    @Transactional
    public EventView invite(Principal p, String subject, String invitationRef) {
        gate.require(p, "IDENTITY_INVITE", ADMIN);
        Check.match(subject, Check.OPAQUE, "subject"); Check.match(invitationRef, Check.REF, "invitationRef");
        var existing = db.query("select * from identity_event where tenant_id=? and event_type='INVITED' and subject=? order by seq limit 1", MAP, p.scope().tenantId(), subject);
        if (!existing.isEmpty()) {
            String ref = db.queryForObject("select detail_ref from identity_event where tenant_id=? and seq=?", String.class, p.scope().tenantId(), existing.getFirst().seq());
            if (invitationRef.equals(ref)) return existing.getFirst();
            throw new FoundationExceptions.Conflict("ACCOUNT_ALREADY_INVITED");
        }
        db.update("insert into identity_event(tenant_id,event_type,subject,detail_ref,actor) values (?,?,?,?,?)", p.scope().tenantId(), "INVITED", subject, invitationRef, p.actor());
        audit.record(p, "IDENTITY_INVITE", "account", subject, "foundation_administration", "INVITED");
        return last(p, "INVITED", subject);
    }

    /** Self-service: records that the issuer asserted MFA for this subject. Without that assertion the call is refused. */
    @Transactional
    public EventView enrollMfa(Principal p) {
        gate.requireAuthenticated(p, "IDENTITY_MFA_ENROLL");
        if (!p.amr().contains("mfa")) throw gate.reject(p, "IDENTITY_MFA_ENROLL", "account", p.actor(), "foundation_administration", "MFA_NOT_ASSERTED_BY_ISSUER");
        var existing = db.query("select * from identity_event where tenant_id=? and event_type='MFA_ENROLLED' and subject=? order by seq limit 1", MAP, p.scope().tenantId(), p.actor());
        if (!existing.isEmpty()) return existing.getFirst();
        db.update("insert into identity_event(tenant_id,event_type,subject,actor) values (?,?,?,?)", p.scope().tenantId(), "MFA_ENROLLED", p.actor(), p.actor());
        audit.record(p, "IDENTITY_MFA_ENROLL", "account", p.actor(), "foundation_administration", "MFA_ENROLLED");
        return last(p, "MFA_ENROLLED", p.actor());
    }

    /** Self-service: registers the presented session with a declared purpose so it can later be revoked individually. */
    @Transactional
    public EventView registerSession(Principal p, String purpose, Instant expiresAt) {
        gate.requireAuthenticated(p, "IDENTITY_SESSION_REGISTER");
        Check.in(purpose, AccessService.PURPOSES, "purpose");
        if (p.jti() == null) throw gate.reject(p, "IDENTITY_SESSION_REGISTER", "session", p.actor(), purpose, "TOKEN_ID_REQUIRED");
        var existing = db.query("select * from identity_event where tenant_id=? and event_type='SESSION_ISSUED' and session_ref=? limit 1", MAP, p.scope().tenantId(), p.jti());
        if (!existing.isEmpty()) {
            if (existing.getFirst().purpose().equals(purpose) && existing.getFirst().subject().equals(p.actor())) return existing.getFirst();
            throw new FoundationExceptions.Conflict("SESSION_ALREADY_REGISTERED");
        }
        db.update("insert into identity_event(tenant_id,event_type,subject,session_ref,device_ref,purpose,actor,expires_at) values (?,?,?,?,?,?,?,?)",
            p.scope().tenantId(), "SESSION_ISSUED", p.actor(), p.jti(), p.deviceId(), purpose, p.actor(), expiresAt == null ? null : java.sql.Timestamp.from(expiresAt));
        audit.record(p, "IDENTITY_SESSION_REGISTER", "session", p.jti(), purpose, "SESSION_REGISTERED");
        return last(p, "SESSION_ISSUED", p.actor());
    }

    /**
     * CORE-22 wiring: issues a support-access session for the requesting agent, bound to one named scope and expiring on its own.
     * Called only from a support-access approval that has already passed the approver's gate and separation-of-duties checks.
     * Idempotent per session reference.
     */
    @Transactional
    public void issueSupportSession(Principal approver, String subject, String sessionRef, String scopeRef, Instant expiresAt) {
        Check.match(subject, Check.OPAQUE, "subject"); Check.match(sessionRef, Check.REF, "sessionRef"); Check.match(scopeRef, Check.REF, "scopeRef");
        Check.required(expiresAt, "expiresAt");
        if (!db.queryForList("select 1 from identity_event where tenant_id=? and event_type='SESSION_ISSUED' and session_ref=? limit 1", Integer.class, approver.scope().tenantId(), sessionRef).isEmpty()) return;
        db.update("insert into identity_event(tenant_id,event_type,subject,session_ref,purpose,detail_ref,actor,expires_at) values (?,?,?,?,?,?,?,?)",
            approver.scope().tenantId(), "SESSION_ISSUED", subject, sessionRef, "support_operations", scopeRef, approver.actor(), java.sql.Timestamp.from(expiresAt));
        audit.record(approver, "IDENTITY_SUPPORT_SESSION_ISSUE", "session", sessionRef, "support_operations", "SESSION_ISSUED");
    }

    /** CORE-22 wiring: revokes a support-access session when the access is revoked or the case resolved. No-op if never issued or already revoked. */
    @Transactional
    public void revokeSupportSession(Principal actor, String sessionRef) {
        Check.match(sessionRef, Check.REF, "sessionRef");
        UUID t = actor.scope().tenantId();
        var issued = db.queryForList("select subject from identity_event where tenant_id=? and event_type='SESSION_ISSUED' and session_ref=? limit 1", String.class, t, sessionRef);
        if (issued.isEmpty()) return;
        if (!db.queryForList("select 1 from identity_event where tenant_id=? and event_type='SESSION_REVOKED' and session_ref=? limit 1", Integer.class, t, sessionRef).isEmpty()) return;
        db.update("insert into identity_event(tenant_id,event_type,subject,session_ref,purpose,actor) values (?,?,?,?,?,?)", t, "SESSION_REVOKED", issued.getFirst(), sessionRef, "support_operations", actor.actor());
        audit.record(actor, "IDENTITY_SUPPORT_SESSION_REVOKE", "session", sessionRef, "support_operations", "SESSION_REVOKED");
    }

    /** Whether a support-access session is live: issued, not revoked, not expired, and its subject is neither suspended nor revoked since issue. */
    @Transactional(readOnly = true)
    public boolean supportSessionActive(Principal p, String sessionRef, Instant now) {
        com.opeshealth.medisentria.DatabaseScope.bind(db, p.scope());
        UUID tenantId = p.scope().tenantId();
        var rows = db.queryForList("select event_type, subject, expires_at, seq from identity_event where tenant_id=? and session_ref=? order by seq", tenantId, sessionRef);
        if (rows.isEmpty() || !"SESSION_ISSUED".equals(rows.getFirst().get("event_type"))) return false;
        if (rows.stream().anyMatch(r -> "SESSION_REVOKED".equals(r.get("event_type")))) return false;
        var exp = (java.sql.Timestamp) rows.getFirst().get("expires_at");
        if (exp == null || !now.isBefore(exp.toInstant())) return false;
        String subject = (String) rows.getFirst().get("subject"); long seq = ((Number) rows.getFirst().get("seq")).longValue();
        // Latest suspension state regardless of when the session was issued (as Gate.sessionProblem does); subject revocation since issue.
        var status = db.queryForList("select event_type from identity_event where tenant_id=? and subject=? and event_type in ('SUSPENDED','REACTIVATED') order by seq desc limit 1", String.class, tenantId, subject);
        if (!status.isEmpty() && status.getFirst().equals("SUSPENDED")) return false;
        return db.queryForList("select 1 from identity_event where tenant_id=? and subject=? and seq>? and event_type='SUBJECT_REVOKED' limit 1", Integer.class, tenantId, subject, seq).isEmpty();
    }

    /** Containment after a stolen token or device: takes effect for new requests immediately. Needs step-up. */
    @Transactional
    public EventView revoke(Principal p, Revocation r) {
        gate.require(p, "IDENTITY_REVOKE", CONTAIN);
        Check.required(r, "revocation");
        String type; String subject = null; String session = null; String device = null;
        switch (Check.in(r.kind(), Set.of("SESSION", "DEVICE", "SUBJECT"), "kind")) {
            case "SESSION" -> { type = "SESSION_REVOKED"; session = Check.match(r.target(), Check.REF, "target");
                var known = db.queryForList("select subject from identity_event where tenant_id=? and event_type='SESSION_ISSUED' and session_ref=? limit 1", String.class, p.scope().tenantId(), session);
                subject = known.isEmpty() ? null : known.getFirst(); }
            case "DEVICE" -> { type = "DEVICE_REVOKED"; device = Check.match(r.target(), Check.OPAQUE, "target"); }
            default -> { type = "SUBJECT_REVOKED"; subject = Check.match(r.target(), Check.OPAQUE, "target"); }
        }
        db.update("insert into identity_event(tenant_id,event_type,subject,session_ref,device_ref,actor) values (?,?,?,?,?,?)",
            p.scope().tenantId(), type, subject, session, device, p.actor());
        audit.record(p, "IDENTITY_REVOKE", "identity", r.kind() + ":" + r.target(), "foundation_administration", type);
        return db.query("select * from identity_event where tenant_id=? order by seq desc limit 1", MAP, p.scope().tenantId()).getFirst();
    }

    @Transactional
    public EventView setSuspended(Principal p, String subject, boolean suspended) {
        gate.require(p, suspended ? "IDENTITY_SUSPEND" : "IDENTITY_REACTIVATE", CONTAIN);
        Check.match(subject, Check.OPAQUE, "subject");
        if (subject.equals(p.actor())) throw gate.reject(p, "IDENTITY_SUSPEND", "account", subject, "foundation_administration", "SELF_SUSPENSION");
        String type = suspended ? "SUSPENDED" : "REACTIVATED";
        db.update("insert into identity_event(tenant_id,event_type,subject,actor) values (?,?,?,?)", p.scope().tenantId(), type, subject, p.actor());
        audit.record(p, "IDENTITY_" + (suspended ? "SUSPEND" : "REACTIVATE"), "account", subject, "foundation_administration", type);
        return last(p, type, subject);
    }

    /** Report: authentication anomalies and revoked sessions. */
    @Transactional(readOnly = true)
    public Report report(Principal p) {
        gate.require(p, "IDENTITY_REPORT", REVIEW);
        var events = db.query("select * from identity_event where tenant_id=? and event_type in ('SESSION_REVOKED','DEVICE_REVOKED','SUBJECT_REVOKED','SUSPENDED','REACTIVATED') order by seq desc limit 200", MAP, p.scope().tenantId());
        Long sessions = db.queryForObject("select count(*) from identity_event where tenant_id=? and event_type='SESSION_ISSUED'", Long.class, p.scope().tenantId());
        return new Report(events, audit.deniedByReason(p.scope()), sessions == null ? 0 : sessions);
    }

    private EventView last(Principal p, String type, String subject) {
        return db.query("select * from identity_event where tenant_id=? and event_type=? and subject=? order by seq desc limit 1", MAP, p.scope().tenantId(), type, subject).getFirst();
    }
}

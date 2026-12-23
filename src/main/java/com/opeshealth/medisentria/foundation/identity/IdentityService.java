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
    /** Derived account view: status from the latest suspension/revocation event, MFA from enrolment evidence. */
    public record Account(String subject, String status, String mfaStatus, Instant sessionExpiry, String deviceRef, Instant lastEventAt) {}
    public record AccountPage(List<Account> items, String nextCursor) {}
    public record AccountDetail(Account account, List<EventView> timeline) {}
    public static final Set<String> ACCOUNT_STATUSES = Set.of("ACTIVE", "SUSPENDED", "REVOKED");
    /** Governed export: reviewer roles with fresh step-up. */
    public static final Gate.Requirement EXPORT = Gate.Requirement.of(Set.of("security_admin", "auditor"), Set.of("foundation_administration", "audit_review"), true);

    private final JdbcTemplate db;
    private final Gate gate;
    private final TenantSuspension suspension;
    private final AuditService audit;
    public IdentityService(JdbcTemplate db, Gate gate, AuditService audit, TenantSuspension suspension) { this.db = db; this.gate = gate; this.audit = audit; this.suspension = suspension; }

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
        if (suspension.blocked(p)) return false;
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
    public Report report(Principal p) { return report(p, null, null); }

    /** Report for an optional period [from, to). */
    @Transactional(readOnly = true)
    public Report report(Principal p, Instant from, Instant to) {
        gate.require(p, "IDENTITY_REPORT", REVIEW);
        period(from, to);
        // Every containment event of the period, read page by page (the web reads eventsPage and the report's first page).
        var events = Keyset.all((c, n) -> eventsPageOf(p, from, to, c, n));
        Long sessions = db.queryForObject("select count(*) from identity_event where tenant_id=? and event_type='SESSION_ISSUED'" + PERIOD, Long.class,
            p.scope().tenantId(), ts(from), ts(from), ts(to), ts(to));
        return new Report(events, audit.deniedByReason(p.scope(), from, to), sessions == null ? 0 : sessions);
    }

    /** The report with its first page of events (newest first) and the cursor of the next page; the counts cover the whole period. */
    @Transactional(readOnly = true)
    public Keyset.Paged<Report> reportPage(Principal p, Instant from, Instant to, String cursor, Integer limit) {
        gate.require(p, "IDENTITY_REPORT", REVIEW);
        period(from, to);
        var pg = eventsPageOf(p, from, to, cursor, limit);
        Long sessions = db.queryForObject("select count(*) from identity_event where tenant_id=? and event_type='SESSION_ISSUED'" + PERIOD, Long.class,
            p.scope().tenantId(), ts(from), ts(from), ts(to), ts(to));
        return new Keyset.Paged<>(new Report(pg.items(), audit.deniedByReason(p.scope(), from, to), sessions == null ? 0 : sessions), pg.nextCursor());
    }

    /** One keyset page of the containment events of a period, newest first. */
    @Transactional(readOnly = true)
    public Keyset.Page<EventView> eventsPage(Principal p, Instant from, Instant to, String cursor, Integer limit) {
        gate.require(p, "IDENTITY_REPORT", REVIEW);
        period(from, to);
        return eventsPageOf(p, from, to, cursor, limit);
    }

    /** One containment event by its number, so the event's record page does not depend on it being in the first page of the list. */
    @Transactional(readOnly = true)
    public EventView eventBySeq(Principal p, long seq) {
        gate.require(p, "IDENTITY_REPORT", REVIEW);
        var rows = db.query("select * from identity_event where tenant_id=? and event_type in " + CONTAINMENT + " and seq=?", MAP, p.scope().tenantId(), seq);
        if (rows.isEmpty()) throw new FoundationExceptions.Missing();
        return rows.getFirst();
    }

    private Keyset.Page<EventView> eventsPageOf(Principal p, Instant from, Instant to, String cursor, Integer limit) {
        Long after = Keyset.afterSeq(cursor);
        int size = Keyset.size(limit);
        var rows = db.query("select * from identity_event where tenant_id=? and event_type in " + CONTAINMENT + PERIOD + " and (?::bigint is null or seq<?) order by seq desc limit ?", MAP,
            p.scope().tenantId(), ts(from), ts(from), ts(to), ts(to), after, after, size + 1);
        return Keyset.seqPage(rows, size, EventView::seq);
    }

    private static final String CONTAINMENT = "('SESSION_REVOKED','DEVICE_REVOKED','SUBJECT_REVOKED','SUSPENDED','REACTIVATED')";
    private static final String PERIOD = " and (?::timestamptz is null or occurred_at>=?::timestamptz) and (?::timestamptz is null or occurred_at<?::timestamptz)";
    private static java.sql.Timestamp ts(Instant i) { return i == null ? null : java.sql.Timestamp.from(i); }
    private static void period(Instant from, Instant to) {
        if (from != null && to != null && !from.isBefore(to)) throw new IllegalArgumentException("period: from must be before to");
    }

    private static final String ACCOUNTS = """
        select s.subject,
          case when (select e.event_type from identity_event e where e.tenant_id=s.tenant_id and e.subject=s.subject
                  and e.event_type in ('SUSPENDED','REACTIVATED') order by e.seq desc limit 1)='SUSPENDED' then 'SUSPENDED'
            when (select e.event_type from identity_event e where e.tenant_id=s.tenant_id and e.subject=s.subject
                  and e.event_type in ('SUBJECT_REVOKED','REACTIVATED','INVITED') order by e.seq desc limit 1)='SUBJECT_REVOKED' then 'REVOKED'
            else 'ACTIVE' end as status,
          case when exists(select 1 from identity_event e where e.tenant_id=s.tenant_id and e.subject=s.subject and e.event_type='MFA_ENROLLED')
            then 'ENROLLED' else 'NOT_ENROLLED' end as mfa_status,
          (select max(e.expires_at) from identity_event e where e.tenant_id=s.tenant_id and e.subject=s.subject and e.event_type='SESSION_ISSUED') as session_expiry,
          (select e.device_ref from identity_event e where e.tenant_id=s.tenant_id and e.subject=s.subject and e.device_ref is not null order by e.seq desc limit 1) as device_ref,
          s.last_at
        from (select tenant_id, subject, max(occurred_at) as last_at from identity_event where tenant_id=? and subject is not null group by tenant_id, subject) s
        """;
    private static final org.springframework.jdbc.core.RowMapper<Account> ACCOUNT = (rs, i) -> new Account(rs.getString("subject"), rs.getString("status"),
        rs.getString("mfa_status"), rs.getObject("session_expiry", java.time.OffsetDateTime.class) == null ? null : rs.getObject("session_expiry", java.time.OffsetDateTime.class).toInstant(),
        rs.getString("device_ref"), rs.getObject("last_at", java.time.OffsetDateTime.class).toInstant());

    /** CORE-06-P01: server-paginated account register (keyset on subject), filtered by status and subject substring. */
    @Transactional(readOnly = true)
    public AccountPage accounts(Principal p, String status, String search, String cursor, int limit) { return accounts(p, new ListFilter(null, null, status, search), cursor, limit); }
    /** The period is the day of the account's latest event. */
    @Transactional(readOnly = true)
    public AccountPage accounts(Principal p, ListFilter filter, String cursor, int limit) {
        gate.require(p, "IDENTITY_ACCOUNT_LIST", REVIEW);
        String st = filter.status() == null ? null : Check.in(filter.status(), ACCOUNT_STATUSES, "status");
        String q = filter.search() == null ? null : Check.match(filter.search(), Check.OPAQUE, "search");
        String after = cursor == null || cursor.isBlank() ? null : Check.match(cursor, Check.OPAQUE, "cursor");
        int size = Math.max(1, Math.min(limit, 200));
        List<Object> binds = new ArrayList<>(Arrays.asList(p.scope().tenantId(), st, st, q, q));
        binds.addAll(Arrays.asList(filter.periodBinds()));
        binds.addAll(Arrays.asList(after, after, size + 1));
        var rows = db.query("select * from (" + ACCOUNTS + ") a where (?::text is null or a.status=?) and (?::text is null or strpos(lower(a.subject), lower(?))>0)"
            + ListFilter.period("a.last_at") + "and (?::text is null or a.subject>?) order by a.subject limit ?", ACCOUNT, binds.toArray());
        String next = rows.size() > size ? rows.get(size - 1).subject() : null;
        return new AccountPage(rows.size() > size ? rows.subList(0, size) : rows, next);
    }

    /** CORE-06-P02: one account with its full evidence timeline. Missing when the subject has no events in this tenant. */
    @Transactional(readOnly = true)
    public AccountDetail account(Principal p, String subject) {
        gate.require(p, "IDENTITY_ACCOUNT_READ", REVIEW);
        Check.match(subject, Check.OPAQUE, "subject");
        var acc = db.query("select * from (" + ACCOUNTS + ") a where a.subject=?", ACCOUNT, p.scope().tenantId(), subject);
        if (acc.isEmpty()) throw new FoundationExceptions.Missing();
        var timeline = db.query("select * from identity_event where tenant_id=? and subject=? order by seq", MAP, p.scope().tenantId(), subject);
        return new AccountDetail(acc.getFirst(), timeline);
    }

    /** CORE-06-P03: governed CSV export of containment events for a period. Step-up required; audited with row count. No session tokens beyond their reference. */
    @Transactional
    public String exportCsv(Principal p, Instant from, Instant to) {
        gate.require(p, "IDENTITY_EXPORT", EXPORT);
        period(from, to);
        var rows = db.query("select * from identity_event where tenant_id=? and event_type in " + CONTAINMENT + PERIOD + " order by seq", MAP,
            p.scope().tenantId(), ts(from), ts(from), ts(to), ts(to));
        StringBuilder out = new StringBuilder("seq,event_type,subject,session_ref,device_ref,actor,occurred_at\n");
        for (EventView e : rows) out.append(e.seq()).append(',').append(e.eventType()).append(',').append(csv(e.subject())).append(',').append(csv(e.sessionRef()))
            .append(',').append(csv(e.deviceRef())).append(',').append(csv(e.actor())).append(',').append(e.occurredAt()).append('\n');
        audit.record(p, "IDENTITY_EXPORT", "identity_report", p.scope().tenantId().toString(), "foundation_administration", "EXPORTED_" + rows.size());
        return out.toString();
    }
    private static String csv(String v) { return com.opeshealth.medisentria.foundation.facility.FacilityService.csv(v); }

    private EventView last(Principal p, String type, String subject) {
        return db.query("select * from identity_event where tenant_id=? and event_type=? and subject=? order by seq desc limit 1", MAP, p.scope().tenantId(), type, subject).getFirst();
    }
}

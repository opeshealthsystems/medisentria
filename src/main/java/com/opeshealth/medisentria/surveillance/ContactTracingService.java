package com.opeshealth.medisentria.surveillance;

import com.opeshealth.medisentria.foundation.settings.Settings;
import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * MS-08 contact tracing. Contacts hang off one outbreak incident (MS-07) that is under investigation or confirmed, and are opaque person references, never names. Workflow: record an
 * exposure under a purpose reference, assign a tracer, the assigned tracer records outcomes, a SYMPTOMATIC outcome always records an escalation to the incident commander, and once the
 * set's retention date passes (or closure is recorded) the contacts are restricted to the privacy officer. Invariants: a tracer sees only contacts assigned to them; no operation lists
 * contacts across incidents (reads are per incident or per assigned contact, and the report is aggregate only). The purpose must be the newest approved version in the
 * purpose register (approved by a privacy officer other than the proposer), and the set's retention date may not exceed what that purpose allows; retention is enforced
 * by restriction and a recorded closure, never by deleting contact, outcome, audit or evidence rows. The operational report is unsuppressed for authorised roles; the publishable report applies small-count and differencing suppression.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class ContactTracingService {
    static final Set<String> PURPOSE = Set.of("contact_tracing");
    static final Set<String> KINDS = Set.of("HOUSEHOLD", "HEALTHCARE", "COMMUNITY", "TRAVEL", "OCCUPATIONAL", "OTHER");
    static final Set<String> OUTCOMES = Set.of("REACHED", "UNREACHABLE", "SYMPTOMATIC", "CLEARED");
    public static final Gate.Requirement CREATE = Gate.Requirement.of(Set.of("incident_commander"), PURPOSE, false);
    public static final Gate.Requirement ASSIGN = Gate.Requirement.of(Set.of("incident_commander"), PURPOSE, false);
    public static final Gate.Requirement ACKNOWLEDGE = Gate.Requirement.of(Set.of("incident_commander"), PURPOSE, false);
    public static final Gate.Requirement OUTCOME = Gate.Requirement.of(Set.of("contact_tracer"), PURPOSE, false);
    public static final Gate.Requirement INCIDENT_READ = Gate.Requirement.of(Set.of("incident_commander", "district_officer"), PURPOSE, false);
    public static final Gate.Requirement PRIVACY = Gate.Requirement.of(Set.of("privacy_officer"), PURPOSE, false);
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("incident_commander", "district_officer", "contact_tracer", "privacy_officer"), PURPOSE, false);
    public static final Gate.Requirement REPORT = Gate.Requirement.of(Set.of("incident_commander", "district_officer", "privacy_officer"), PURPOSE, false);
    public static final Gate.Requirement PURPOSE_PROPOSE = Gate.Requirement.of(Set.of("incident_commander", "privacy_officer"), PURPOSE, false);

    public record PurposeCommand(UUID purposeId, String purposeRef, String description, String legalBasis, int maxRetentionDays) {}
    /** {@code inForce}: approved and no newer version of the same reference is approved. */
    public record PurposeView(UUID purposeId, String purposeRef, int version, String description, String legalBasis, int maxRetentionDays, String proposedBy, String state, String decidedBy,
        String approvalRef, boolean inForce, Instant createdAt) {}
    public record RetentionRun(int closed, LocalDate asOf) {}

    public record ContactView(UUID contactId, UUID incidentId, String personLink, LocalDate exposureDate, String exposureKind, String purposeRef, String assignee, String outcome, Instant outcomeAt,
        boolean escalated, Instant escalatedAt, Instant escalationAcknowledgedAt, Instant createdAt, Integer purposeVersion) {}
    public record SetView(UUID incidentId, String incidentRef, String conditionCode, LocalDate retentionUntil, boolean restricted, Instant closedAt, long contacts, long assigned) {}
    public record IncidentContacts(SetView set, List<ContactView> contacts) {}
    /** Aggregate only: no identifiers. Rates are null, never zero, when there is nothing to divide by. */
    public record Report(long sets, long restrictedSets, long contacts, long assigned, long followedUp, long unreachable, long escalations, long escalationsAcknowledged, Double completionPercent, Double meanEscalationHours) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    public ContactTracingService(JdbcTemplate db, Gate gate, AuditService audit) { this.db = db; this.gate = gate; this.audit = audit; }

    private static final String ASSIGNEE = "(select a.assignee from ct_assignment a where a.tenant_id=c.tenant_id and a.contact_id=c.contact_id order by a.seq desc limit 1)";
    private static final String LATEST = "(select o.outcome from ct_outcome o where o.tenant_id=c.tenant_id and o.contact_id=c.contact_id order by o.seq desc limit 1)";
    private static final String LATEST_AT = "(select o.occurred_at from ct_outcome o where o.tenant_id=c.tenant_id and o.contact_id=c.contact_id order by o.seq desc limit 1)";
    private static final String COLUMNS = "select c.contact_id,c.incident_id,c.person_link,c.exposure_date,c.exposure_kind,c.purpose_ref,c.created_at," + ASSIGNEE + " as asg," + LATEST + " as lo," + LATEST_AT + " as lat,"
        + "(select e.occurred_at from ct_escalation e where e.tenant_id=c.tenant_id and e.contact_id=c.contact_id) as esc,"
        + "(select k.occurred_at from ct_escalation_ack k where k.tenant_id=c.tenant_id and k.contact_id=c.contact_id) as ack,"
        + "(select pu.version from ct_purpose pu where pu.tenant_id=c.tenant_id and pu.purpose_id=c.purpose_id) as pv from ct_contact c ";
    private static final String EXPIRED = "(s.retention_until<current_date or exists(select 1 from ct_closure z where z.tenant_id=s.tenant_id and z.incident_id=s.incident_id))";

    private static ContactView map(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
        return new ContactView(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getObject(4, LocalDate.class), rs.getString(5), rs.getString(6), rs.getString("asg"), rs.getString("lo"),
            rs.getTimestamp("lat") == null ? null : rs.getTimestamp("lat").toInstant(), rs.getTimestamp("esc") != null, rs.getTimestamp("esc") == null ? null : rs.getTimestamp("esc").toInstant(),
            rs.getTimestamp("ack") == null ? null : rs.getTimestamp("ack").toInstant(), rs.getTimestamp(7).toInstant(), (Integer) rs.getObject("pv"));
    }

    private ContactView contact(UUID t, UUID contactId) {
        var r = db.query(COLUMNS + "where c.tenant_id=? and c.contact_id=?", ContactTracingService::map, t, contactId);
        if (r.isEmpty()) throw new FoundationExceptions.Missing();
        return r.getFirst();
    }

    private boolean restricted(UUID t, UUID incidentId) {
        return Boolean.TRUE.equals(db.queryForObject("select " + EXPIRED + " from ct_set s where s.tenant_id=? and s.incident_id=?", Boolean.class, t, incidentId));
    }

    /** Applies the read rules to one contact: restricted sets are for the privacy officer only; otherwise commanders and district officers see the incident's contacts and a tracer only their own. */
    private void mayRead(Principal p, String action, ContactView c) {
        UUID t = p.scope().tenantId();
        if (restricted(t, c.incidentId())) { if (!gate.can(p, PRIVACY)) throw gate.reject(p, action, "ct_contact", c.contactId().toString(), "contact_tracing", "CONTACTS_RESTRICTED"); return; }
        if (gate.can(p, INCIDENT_READ)) return;
        if (gate.can(p, OUTCOME) && p.actor().equals(c.assignee())) return;
        throw gate.deny(p, action, "ct_contact", gate.can(p, OUTCOME) ? "NOT_ASSIGNED_TRACER" : "NO_ACTIVE_GRANT", "contact_tracing");
    }

    private SetView setView(UUID t, UUID incidentId) {
        var r = db.query("select i.incident_ref,i.condition_code,s.retention_until," + EXPIRED + ",(select z.occurred_at from ct_closure z where z.tenant_id=s.tenant_id and z.incident_id=s.incident_id),"
            + "(select count(*) from ct_contact c where c.tenant_id=s.tenant_id and c.incident_id=s.incident_id),(select count(*) from ct_contact c where c.tenant_id=s.tenant_id and c.incident_id=s.incident_id and " + ASSIGNEE + " is not null)"
            + " from ct_set s join ob_incident i on i.tenant_id=s.tenant_id and i.incident_id=s.incident_id where s.tenant_id=? and s.incident_id=?",
            (rs, n) -> new SetView(incidentId, rs.getString(1), rs.getString(2), rs.getObject(3, LocalDate.class), rs.getBoolean(4), rs.getTimestamp(5) == null ? null : rs.getTimestamp(5).toInstant(), rs.getLong(6), rs.getLong(7)), t, incidentId);
        if (r.isEmpty()) throw new FoundationExceptions.Missing();
        return r.getFirst();
    }

    private static boolean same(ContactView c, UUID incidentId, String personLink, LocalDate date, String kind, String purposeRef) {
        return c.incidentId().equals(incidentId) && c.personLink().equals(personLink) && c.exposureDate().equals(date) && c.exposureKind().equals(kind) && c.purposeRef().equals(purposeRef);
    }

    /** Records an exposure linkage under a purpose reference. The incident must be under investigation or confirmed; the first contact fixes the set's retention date. Replays return the stored contact. */
    @Transactional
    public ContactView create(Principal p, UUID contactId, UUID incidentId, String personLink, LocalDate exposureDate, String exposureKind, String purposeRef, LocalDate retentionUntil) {
        gate.require(p, "CONTACT_CREATE", CREATE);
        Check.required(contactId, "contactId"); Check.required(incidentId, "incidentId"); Check.match(personLink, Check.OPAQUE, "personLink"); Check.required(exposureDate, "exposureDate");
        Check.in(exposureKind, KINDS, "exposureKind"); Check.match(purposeRef, Check.REF, "purposeRef");
        UUID t = p.scope().tenantId();
        var prior = db.query(COLUMNS + "where c.tenant_id=? and c.contact_id=?", ContactTracingService::map, t, contactId);
        if (!prior.isEmpty()) { if (same(prior.getFirst(), incidentId, personLink, exposureDate, exposureKind, purposeRef)) return prior.getFirst(); throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        var st = db.queryForList("select coalesce((select s.state from ob_state s where s.tenant_id=i.tenant_id and s.incident_id=i.incident_id order by s.seq desc limit 1),'OPEN') from ob_incident i where i.tenant_id=? and i.incident_id=?", String.class, t, incidentId);
        if (st.isEmpty()) throw new FoundationExceptions.Missing();
        if (!st.getFirst().equals("INVESTIGATING") && !st.getFirst().equals("CONFIRMED")) throw gate.reject(p, "CONTACT_CREATE", "ob_incident", incidentId.toString(), "contact_tracing", "INCIDENT_NOT_ACTIVE");
        if (exposureDate.isAfter(LocalDate.now().plusDays(1))) throw new IllegalArgumentException("Invalid exposureDate");
        var purpose = db.query("select * from (" + PURPOSE_SELECT + ") x where x.tenant_id=? and x.purpose_ref=? and x.in_force", P_MAP, t, purposeRef);
        if (purpose.isEmpty()) throw gate.reject(p, "CONTACT_CREATE", "ct_contact", contactId.toString(), "contact_tracing", "PURPOSE_NOT_APPROVED");
        var set = db.queryForList("select s.retention_until from ct_set s where s.tenant_id=? and s.incident_id=?", LocalDate.class, t, incidentId);
        if (set.isEmpty()) {
            if (retentionUntil == null || !retentionUntil.isAfter(LocalDate.now())) throw new IllegalArgumentException("Invalid retentionUntil");
            if (retentionUntil.isAfter(LocalDate.now().plusDays(purpose.getFirst().maxRetentionDays())))
                throw gate.reject(p, "CONTACT_CREATE", "ct_contact", contactId.toString(), "contact_tracing", "RETENTION_EXCEEDS_PURPOSE");
            db.update("insert into ct_set(tenant_id,incident_id,retention_until,created_by) values (?,?,?,?)", t, incidentId, retentionUntil, p.actor());
        } else {
            if (restricted(t, incidentId)) throw gate.reject(p, "CONTACT_CREATE", "ob_incident", incidentId.toString(), "contact_tracing", "CONTACTS_RESTRICTED");
            if (retentionUntil != null && !retentionUntil.equals(set.getFirst())) throw new FoundationExceptions.Conflict("RETENTION_MISMATCH");
            // Every linkage is checked against its own purpose: the set's fixed retention date must be within what this purpose allows today.
            if (set.getFirst().isAfter(LocalDate.now().plusDays(purpose.getFirst().maxRetentionDays())))
                throw gate.reject(p, "CONTACT_CREATE", "ct_contact", contactId.toString(), "contact_tracing", "RETENTION_EXCEEDS_PURPOSE");
        }
        if (!db.queryForList("select 1 from ct_contact where tenant_id=? and incident_id=? and person_link=?", Integer.class, t, incidentId, personLink).isEmpty()) throw new FoundationExceptions.Conflict("CONTACT_EXISTS");
        db.update("insert into ct_contact(tenant_id,contact_id,incident_id,person_link,exposure_date,exposure_kind,purpose_ref,purpose_id,created_by) values (?,?,?,?,?,?,?,?,?)",
            t, contactId, incidentId, personLink, exposureDate, exposureKind, purposeRef, purpose.getFirst().purposeId(), p.actor());
        audit.record(p, "CONTACT_CREATE", "ct_contact", contactId.toString(), "contact_tracing", "LINKED");
        return contact(t, contactId);
    }

    /** The commander assigns (or reassigns) a contact's follow-up to someone who currently holds the contact tracer role. */
    @Transactional
    public ContactView assign(Principal p, UUID contactId, UUID assignmentId, String assignee) {
        gate.require(p, "CONTACT_ASSIGN", ASSIGN);
        Check.required(contactId, "contactId"); Check.required(assignmentId, "assignmentId"); Check.match(assignee, Check.OPAQUE, "assignee");
        UUID t = p.scope().tenantId();
        ContactView c = contact(t, contactId);
        var prior = db.query("select contact_id,assignee from ct_assignment where tenant_id=? and assignment_id=?", (rs, n) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2) }, t, assignmentId);
        if (!prior.isEmpty()) { if (prior.getFirst()[0].equals(contactId) && prior.getFirst()[1].equals(assignee)) return c; throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        if (restricted(t, c.incidentId())) throw gate.reject(p, "CONTACT_ASSIGN", "ct_contact", contactId.toString(), "contact_tracing", "CONTACTS_RESTRICTED");
        if (assignee.equals(c.assignee())) return c;
        Long grants = db.queryForObject("select count(*) from access_grant g where g.tenant_id=? and g.subject=? and g.role='contact_tracer' and g.purpose='contact_tracing' and g.resource_scope='tenant' and g.valid_from<=clock_timestamp() and g.valid_to>clock_timestamp()"
            + " and exists(select 1 from access_grant_event e where e.tenant_id=g.tenant_id and e.grant_id=g.grant_id and e.state='APPROVED')"
            + " and not exists(select 1 from access_grant_event e where e.tenant_id=g.tenant_id and e.grant_id=g.grant_id and e.state in ('REVOKED','REJECTED'))", Long.class, t, assignee);
        if (grants == null || grants == 0) throw gate.reject(p, "CONTACT_ASSIGN", "ct_contact", contactId.toString(), "contact_tracing", "ASSIGNEE_NOT_TRACER");
        db.update("insert into ct_assignment(tenant_id,assignment_id,contact_id,assignee,actor) values (?,?,?,?,?)", t, assignmentId, contactId, assignee, p.actor());
        audit.record(p, "CONTACT_ASSIGN", "ct_contact", contactId.toString(), "contact_tracing", "ASSIGNED");
        return contact(t, contactId);
    }

    /** The assigned tracer records an outcome. SYMPTOMATIC always records an escalation to the incident commander in the same transaction. */
    @Transactional
    public ContactView recordOutcome(Principal p, UUID contactId, UUID outcomeId, String outcome, String noteRef) {
        gate.require(p, "CONTACT_OUTCOME", OUTCOME);
        Check.required(contactId, "contactId"); Check.required(outcomeId, "outcomeId"); Check.in(outcome, OUTCOMES, "outcome");
        if (noteRef != null) Check.match(noteRef, Check.REF, "noteRef");
        UUID t = p.scope().tenantId();
        ContactView c = contact(t, contactId);
        if (!p.actor().equals(c.assignee())) throw gate.deny(p, "CONTACT_OUTCOME", "ct_contact", "NOT_ASSIGNED_TRACER", "contact_tracing");
        var prior = db.query("select contact_id,outcome,note_ref from ct_outcome where tenant_id=? and outcome_id=?", (rs, n) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3) }, t, outcomeId);
        if (!prior.isEmpty()) { Object[] o = prior.getFirst(); if (o[0].equals(contactId) && o[1].equals(outcome) && Objects.equals(o[2], noteRef)) return c; throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        if (restricted(t, c.incidentId())) throw gate.reject(p, "CONTACT_OUTCOME", "ct_contact", contactId.toString(), "contact_tracing", "CONTACTS_RESTRICTED");
        db.update("insert into ct_outcome(tenant_id,outcome_id,contact_id,outcome,note_ref,actor) values (?,?,?,?,?,?)", t, outcomeId, contactId, outcome, noteRef, p.actor());
        audit.record(p, "CONTACT_OUTCOME", "ct_contact", contactId.toString(), "contact_tracing", outcome);
        if (outcome.equals("SYMPTOMATIC") && !c.escalated()) {
            db.update("insert into ct_escalation(tenant_id,contact_id,outcome_id,escalated_to,actor) values (?,?,?,'incident_commander',?)", t, contactId, outcomeId, p.actor());
            audit.record(p, "CONTACT_ESCALATE", "ct_contact", contactId.toString(), "contact_tracing", "ESCALATED");
        }
        return contact(t, contactId);
    }

    /** A commander acknowledges a symptomatic escalation; the time from escalation to acknowledgement is the escalation latency in the report. */
    @Transactional
    public ContactView acknowledgeEscalation(Principal p, UUID contactId) {
        gate.require(p, "CONTACT_ESCALATION_ACK", ACKNOWLEDGE);
        Check.required(contactId, "contactId");
        UUID t = p.scope().tenantId();
        ContactView c = contact(t, contactId);
        mayRead(p, "CONTACT_ESCALATION_ACK", c);
        if (!c.escalated()) throw new FoundationExceptions.Conflict("NO_ESCALATION");
        if (c.escalationAcknowledgedAt() != null) return c;
        db.update("insert into ct_escalation_ack(tenant_id,contact_id,actor) values (?,?,?)", t, contactId, p.actor());
        audit.record(p, "CONTACT_ESCALATION_ACK", "ct_contact", contactId.toString(), "contact_tracing", "ACKNOWLEDGED");
        return contact(t, contactId);
    }

    // ---------- purpose register and retention ----------
    private static final String PU_STATE = "coalesce((select e.state from ct_purpose_event e where e.tenant_id=pu.tenant_id and e.purpose_id=pu.purpose_id),'PROPOSED')";
    private static final String PURPOSE_SELECT = "select pu.tenant_id,pu.purpose_id,pu.purpose_ref,pu.version,pu.description,pu.legal_basis,pu.max_retention_days,pu.proposed_by,pu.created_at," + PU_STATE + " as state,"
        + "(select e.actor from ct_purpose_event e where e.tenant_id=pu.tenant_id and e.purpose_id=pu.purpose_id) as decided_by,"
        + "(select e.approval_ref from ct_purpose_event e where e.tenant_id=pu.tenant_id and e.purpose_id=pu.purpose_id) as approval_ref,"
        + "(" + PU_STATE + "='APPROVED' and not exists(select 1 from ct_purpose n join ct_purpose_event ne on ne.tenant_id=n.tenant_id and ne.purpose_id=n.purpose_id and ne.state='APPROVED'"
        + " where n.tenant_id=pu.tenant_id and n.purpose_ref=pu.purpose_ref and n.version>pu.version)) as in_force from ct_purpose pu";
    private static final org.springframework.jdbc.core.RowMapper<PurposeView> P_MAP = (rs, n) -> new PurposeView(rs.getObject("purpose_id", UUID.class), rs.getString("purpose_ref"), rs.getInt("version"),
        rs.getString("description"), rs.getString("legal_basis"), rs.getInt("max_retention_days"), rs.getString("proposed_by"), rs.getString("state"), rs.getString("decided_by"), rs.getString("approval_ref"),
        rs.getBoolean("in_force"), rs.getTimestamp("created_at").toInstant());
    private PurposeView purpose(UUID t, UUID id) {
        var r = db.query("select * from (" + PURPOSE_SELECT + ") x where x.tenant_id=? and x.purpose_id=?", P_MAP, t, id);
        if (r.isEmpty()) throw new FoundationExceptions.Missing();
        return r.getFirst();
    }

    /** Proposes the next numbered version of a purpose: what tracing data may be used for, under which legal basis, and the longest retention it allows. */
    @Transactional
    public PurposeView proposePurpose(Principal p, PurposeCommand c) {
        gate.require(p, "CONTACT_PURPOSE_PROPOSE", PURPOSE_PROPOSE);
        Check.required(c, "command"); Check.required(c.purposeId(), "purposeId"); Check.match(c.purposeRef(), Check.REF, "purposeRef");
        Check.text(c.description(), 2000, "description"); Check.match(c.legalBasis(), Check.REF, "legalBasis");
        if (c.maxRetentionDays() < 1 || c.maxRetentionDays() > 3650) throw new IllegalArgumentException("Invalid maxRetentionDays");
        UUID t = p.scope().tenantId();
        var prior = db.query("select * from (" + PURPOSE_SELECT + ") x where x.tenant_id=? and x.purpose_id=?", P_MAP, t, c.purposeId());
        if (!prior.isEmpty()) {
            PurposeView o = prior.getFirst();
            if (o.purposeRef().equals(c.purposeRef()) && o.description().equals(c.description()) && o.legalBasis().equals(c.legalBasis()) && o.maxRetentionDays() == c.maxRetentionDays()) return o;
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        db.queryForList("select pg_advisory_xact_lock(hashtextextended(?, 0))", Object.class, "ct_purpose|" + t + "|" + c.purposeRef());
        int next = db.queryForObject("select coalesce(max(version),0)+1 from ct_purpose where tenant_id=? and purpose_ref=?", Integer.class, t, c.purposeRef());
        db.update("insert into ct_purpose(tenant_id,purpose_id,purpose_ref,version,description,legal_basis,max_retention_days,proposed_by) values (?,?,?,?,?,?,?,?)",
            t, c.purposeId(), c.purposeRef(), next, c.description(), c.legalBasis(), c.maxRetentionDays(), p.actor());
        audit.record(p, "CONTACT_PURPOSE_PROPOSE", "ct_purpose", c.purposeId().toString(), "contact_tracing", "PROPOSED");
        return purpose(t, c.purposeId());
    }

    /** A privacy officer other than the proposer approves or rejects a purpose version. A decision is final. */
    @Transactional
    public PurposeView decidePurpose(Principal p, UUID id, String decision, String approvalRef) {
        Check.required(id, "purposeId"); Check.in(decision, Set.of("APPROVE", "REJECT"), "decision"); Check.match(approvalRef, Check.REF, "approvalRef");
        gate.require(p, "CONTACT_PURPOSE_DECIDE", PRIVACY);
        UUID t = p.scope().tenantId();
        PurposeView v = purpose(t, id);
        String target = decision.equals("APPROVE") ? "APPROVED" : "REJECTED";
        if (v.state().equals(target)) return v;
        if (!v.state().equals("PROPOSED")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + v.state());
        if (v.proposedBy().equals(p.actor())) throw gate.reject(p, "CONTACT_PURPOSE_DECIDE", "ct_purpose", id.toString(), "contact_tracing", "SELF_APPROVAL");
        db.update("insert into ct_purpose_event(tenant_id,purpose_id,state,approval_ref,actor) values (?,?,?,?,?)", t, id, target, approvalRef, p.actor());
        audit.record(p, "CONTACT_PURPOSE_DECIDE", "ct_purpose", id.toString(), "contact_tracing", target);
        return purpose(t, id);
    }

    /** The register; versions awaiting a decision and versions in force are listed before the cap applies. */
    @Transactional(readOnly = true)
    public List<PurposeView> purposes(Principal p) { return Keyset.all((c, n) -> purposesPage(p, c, n)); }

    @Transactional(readOnly = true)
    public Keyset.Page<PurposeView> purposesPage(Principal p, String cursor, Integer limit) {
        gate.require(p, "CONTACT_PURPOSE_LIST", READ);
        UUID t = p.scope().tenantId();
        var after = Keyset.after(cursor);
        int size = Keyset.size(limit);
        return Keyset.register(cursor,
            () -> db.query("select * from (" + PURPOSE_SELECT + ") x where x.tenant_id=? and (x.state='PROPOSED' or x.in_force) order by (x.state='PROPOSED') desc, x.in_force desc, x.purpose_ref, x.version desc", P_MAP, t),
            () -> Keyset.page(db.query("select * from (" + PURPOSE_SELECT + ") x where x.tenant_id=? and not (x.state='PROPOSED' or x.in_force) and " + Keyset.seek("x.created_at", "x.purpose_id") + Keyset.order("x.created_at", "x.purpose_id") + "limit ?",
                Keyset.keyed(P_MAP, "created_at", "purpose_id"), Keyset.binds(after, size, t)), size));
    }

    /**
     * Retention run by the privacy officer: every contact set past its retention date and not yet closed gets a closure (RETENTION_EXPIRED), so its contacts are restricted to the
     * privacy officer. Nothing is deleted: contacts, outcomes, escalations, audit and evidence rows stay append-only. Re-running finds nothing new.
     */
    @Transactional
    public RetentionRun applyRetention(Principal p) {
        gate.require(p, "CONTACT_RETENTION_RUN", PRIVACY);
        UUID t = p.scope().tenantId();
        List<UUID> due = db.queryForList("select s.incident_id from ct_set s where s.tenant_id=? and s.retention_until<current_date"
            + " and not exists(select 1 from ct_closure z where z.tenant_id=s.tenant_id and z.incident_id=s.incident_id) order by s.incident_id", UUID.class, t);
        int closed = 0;
        for (UUID incident : due) { // a concurrent run or manual closure may win the unique row: count only what this run recorded
            if (db.update("insert into ct_closure(tenant_id,incident_id,reason_code,actor) values (?,?,'RETENTION_EXPIRED',?) on conflict do nothing", t, incident, p.actor()) == 0) continue;
            closed++;
            audit.record(p, "CONTACT_RETENTION_CLOSE", "ct_set", incident.toString(), "contact_tracing", "RESTRICTED");
        }
        audit.record(p, "CONTACT_RETENTION_RUN", "ct_set", "tenant", "contact_tracing", "CLOSED_" + closed);
        return new RetentionRun(closed, LocalDate.now());
    }

    /** The privacy officer records closure once the retention date has passed. From then on (and from the retention date itself) the contacts are restricted. */
    @Transactional
    public SetView close(Principal p, UUID incidentId, String reasonCode) {
        gate.require(p, "CONTACT_CLOSE", PRIVACY);
        Check.required(incidentId, "incidentId"); Check.match(reasonCode, Check.CODE, "reasonCode");
        UUID t = p.scope().tenantId();
        SetView s = setView(t, incidentId);
        if (s.closedAt() != null) return s;
        if (!s.retentionUntil().isBefore(LocalDate.now())) throw gate.reject(p, "CONTACT_CLOSE", "ct_set", incidentId.toString(), "contact_tracing", "RETENTION_NOT_REACHED");
        db.update("insert into ct_closure(tenant_id,incident_id,reason_code,actor) values (?,?,?,?)", t, incidentId, reasonCode, p.actor());
        audit.record(p, "CONTACT_CLOSE", "ct_set", incidentId.toString(), "contact_tracing", "CLOSED");
        return setView(t, incidentId);
    }

    @Transactional(readOnly = true)
    public ContactView detail(Principal p, UUID contactId) {
        gate.require(p, "CONTACT_READ", READ);
        ContactView c = contact(p.scope().tenantId(), contactId);
        mayRead(p, "CONTACT_READ", c);
        return c;
    }

    /** One incident's contacts, filtered to what the caller may see, read page by page (in-process callers); the web reads forIncidentPage. There is deliberately no operation that spans incidents. */
    @Transactional(readOnly = true)
    public IncidentContacts forIncident(Principal p, UUID incidentId) {
        List<ContactView> all = new java.util.ArrayList<>();
        SetView set = null; String cursor = null;
        do {
            var pg = forIncidentPage(p, incidentId, cursor, Keyset.MAX_SIZE);
            set = pg.item().set(); all.addAll(pg.item().contacts()); cursor = pg.nextCursor();
        } while (cursor != null);
        return new IncidentContacts(set, all);
    }

    /** The contacts of one incident, newest first, one keyset page at a time (the set summary is repeated on every page). */
    @Transactional(readOnly = true)
    public Keyset.Paged<IncidentContacts> forIncidentPage(Principal p, UUID incidentId, String cursor, Integer limit) {
        gate.require(p, "CONTACT_LIST", READ);
        UUID t = p.scope().tenantId();
        SetView s = setView(t, incidentId);
        boolean all;
        if (s.restricted()) { if (!gate.can(p, PRIVACY)) throw gate.reject(p, "CONTACT_LIST", "ct_set", incidentId.toString(), "contact_tracing", "CONTACTS_RESTRICTED"); all = true; }
        else if (gate.can(p, INCIDENT_READ)) all = true;
        else if (gate.can(p, OUTCOME)) all = false;
        else throw gate.deny(p, "CONTACT_LIST", "ct_set", "NO_ACTIVE_GRANT", "contact_tracing");
        var after = Keyset.after(cursor);
        int size = Keyset.size(limit);
        var rows = db.query(COLUMNS + "where c.tenant_id=? and c.incident_id=?" + (all ? "" : " and " + ASSIGNEE + "=?") + " and " + Keyset.seek("c.created_at", "c.contact_id") + Keyset.order("c.created_at", "c.contact_id") + "limit ?",
            Keyset.keyed(ContactTracingService::map, "created_at", "contact_id"), all ? Keyset.binds(after, size, t, incidentId) : Keyset.binds(after, size, t, incidentId, p.actor()));
        var pg = Keyset.page(rows, size);
        return new Keyset.Paged<>(new IncidentContacts(s, pg.items()), pg.nextCursor());
    }

    /** The caller's own assigned contacts (tracers). Contacts of restricted sets are never included. First page only; see assignedPage. */
    @Transactional(readOnly = true)
    public List<ContactView> assigned(Principal p) { return assignedPage(p, null, null).items(); }

    @Transactional(readOnly = true)
    public Keyset.Page<ContactView> assignedPage(Principal p, String cursor, Integer limit) {
        gate.require(p, "CONTACT_ASSIGNED_LIST", OUTCOME);
        var after = Keyset.after(cursor);
        int size = Keyset.size(limit);
        var rows = db.query(COLUMNS + "join ct_set s on s.tenant_id=c.tenant_id and s.incident_id=c.incident_id where c.tenant_id=? and c.contact_id in (select x.contact_id from ct_assignment x where x.tenant_id=? and x.assignee=?) and " + ASSIGNEE + "=? and not " + EXPIRED + " and " + Keyset.seek("c.created_at", "c.contact_id")
            + Keyset.order("c.created_at", "c.contact_id") + "limit ?", Keyset.keyed(ContactTracingService::map, "created_at", "contact_id"), Keyset.binds(after, size, p.scope().tenantId(), p.scope().tenantId(), p.actor(), p.actor())); // the first two find this person's contacts by index before the latest assignment is checked
        return Keyset.page(rows, size);
    }

    /** Contact sets (counts only, no contacts or person references). Tracers see only sets that hold a contact assigned to them. */
    @Transactional(readOnly = true)
    public List<SetView> sets(Principal p) { return setsPage(p, null, null).items(); }

    @Transactional(readOnly = true)
    public Keyset.Page<SetView> setsPage(Principal p, String cursor, Integer limit) {
        gate.require(p, "CONTACT_SET_LIST", READ);
        UUID t = p.scope().tenantId();
        boolean all = gate.can(p, INCIDENT_READ) || gate.can(p, PRIVACY);
        var after = Keyset.after(cursor);
        int size = Keyset.size(limit);
        var map = Keyset.keyed((rs, i) -> rs.getObject("incident_id", UUID.class), "created_at", "incident_id");
        var ids = all ? db.query("select incident_id, created_at from ct_set where tenant_id=? and " + Keyset.seek("created_at", "incident_id") + Keyset.order("created_at", "incident_id") + "limit ?", map, Keyset.binds(after, size, t))
            : db.query("select s.incident_id, s.created_at from ct_set s where s.tenant_id=? and not " + EXPIRED + " and exists(select 1 from ct_contact c where c.tenant_id=s.tenant_id and c.incident_id=s.incident_id and " + ASSIGNEE + "=?) and "
                + Keyset.seek("s.created_at", "s.incident_id") + Keyset.order("s.created_at", "s.incident_id") + "limit ?", map, Keyset.binds(after, size, t, p.actor()));
        var pg = Keyset.page(ids, size);
        return new Keyset.Page<>(pg.items().stream().map(i -> setView(t, i)).toList(), pg.nextCursor());
    }

    /** Follow-up completion rate and escalation latency. Aggregate only. */
    @Transactional(readOnly = true)
    public Report report(Principal p) {
        gate.require(p, "CONTACT_REPORT", REPORT);
        UUID t = p.scope().tenantId();
        long[] c = db.queryForObject("select count(*),count(*) filter (where asg is not null),count(*) filter (where lo in ('REACHED','SYMPTOMATIC','CLEARED')),count(*) filter (where lo='UNREACHABLE') from (select " + ASSIGNEE + " as asg," + LATEST + " as lo from ct_contact c where c.tenant_id=?) x",
            (rs, n) -> new long[] { rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4) }, t);
        long[] s = db.queryForObject("select count(*),count(*) filter (where " + EXPIRED + ") from ct_set s where s.tenant_id=?", (rs, n) -> new long[] { rs.getLong(1), rs.getLong(2) }, t);
        var e = db.queryForObject("select count(*),count(k.seq),avg(extract(epoch from (k.occurred_at-e.occurred_at))/3600.0) from ct_escalation e left join ct_escalation_ack k on k.tenant_id=e.tenant_id and k.contact_id=e.contact_id where e.tenant_id=?",
            (rs, n) -> new Object[] { rs.getLong(1), rs.getLong(2), rs.getObject(3) }, t);
        Double mean = e[2] == null ? null : Math.round(((Number) e[2]).doubleValue() * 100) / 100.0;
        Double rate = c[1] == 0 ? null : Math.round(c[2] * 1000.0 / c[1]) / 10.0;
        return new Report(s[0], s[1], c[0], c[1], c[2], c[3], (Long) e[0], (Long) e[1], rate, mean);
    }
    /** Publishable form of the report: small non-zero counts and the counts they could be recovered from are suppressed (null, never zero); rates are withheld when their inputs are. */
    public record PublishedReport(List<com.opeshealth.medisentria.reporting.Disclosure.Figure> figures, Double completionPercent, Double meanEscalationHours, int threshold) {}

    @Transactional(readOnly = true)
    public PublishedReport publishedReport(Principal p) {
        Report r = report(p);
        var raw = new java.util.LinkedHashMap<String, Long>();
        raw.put("CONTACTS", r.contacts()); raw.put("CONTACTS_ASSIGNED", r.assigned()); raw.put("CONTACTS_FOLLOWED_UP", r.followedUp()); raw.put("CONTACTS_UNREACHABLE", r.unreachable());
        raw.put("CONTACT_ESCALATIONS", r.escalations()); raw.put("CONTACT_ESCALATIONS_ACKNOWLEDGED", r.escalationsAcknowledged());
        int th = Settings.smallCountThreshold(db, p.scope().tenantId());
        var figs = com.opeshealth.medisentria.reporting.Disclosure.apply(raw, th);
        java.util.function.Predicate<String> ok = k -> figs.stream().anyMatch(f -> f.key().equals(k) && "OK".equals(f.status()));
        return new PublishedReport(figs, ok.test("CONTACTS_FOLLOWED_UP") && ok.test("CONTACTS_ASSIGNED") ? r.completionPercent() : null,
            ok.test("CONTACT_ESCALATIONS_ACKNOWLEDGED") ? r.meanEscalationHours() : null, th);
    }

}

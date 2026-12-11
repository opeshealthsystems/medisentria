package com.opeshealth.medisentria.surveillance;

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
 * contacts across incidents (reads are per incident or per assigned contact, and the report is aggregate only). Gap: the purpose is a reference supplied by the commander, not yet checked
 * against a governed purpose register; the operational report is unsuppressed for authorised roles; the publishable report applies small-count and differencing suppression.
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

    public record ContactView(UUID contactId, UUID incidentId, String personLink, LocalDate exposureDate, String exposureKind, String purposeRef, String assignee, String outcome, Instant outcomeAt,
        boolean escalated, Instant escalatedAt, Instant escalationAcknowledgedAt, Instant createdAt) {}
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
        + "(select k.occurred_at from ct_escalation_ack k where k.tenant_id=c.tenant_id and k.contact_id=c.contact_id) as ack from ct_contact c ";
    private static final String EXPIRED = "(s.retention_until<current_date or exists(select 1 from ct_closure z where z.tenant_id=s.tenant_id and z.incident_id=s.incident_id))";

    private static ContactView map(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
        return new ContactView(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getObject(4, LocalDate.class), rs.getString(5), rs.getString(6), rs.getString("asg"), rs.getString("lo"),
            rs.getTimestamp("lat") == null ? null : rs.getTimestamp("lat").toInstant(), rs.getTimestamp("esc") != null, rs.getTimestamp("esc") == null ? null : rs.getTimestamp("esc").toInstant(),
            rs.getTimestamp("ack") == null ? null : rs.getTimestamp("ack").toInstant(), rs.getTimestamp(7).toInstant());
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
        var set = db.queryForList("select s.retention_until from ct_set s where s.tenant_id=? and s.incident_id=?", LocalDate.class, t, incidentId);
        if (set.isEmpty()) {
            if (retentionUntil == null || !retentionUntil.isAfter(LocalDate.now())) throw new IllegalArgumentException("Invalid retentionUntil");
            db.update("insert into ct_set(tenant_id,incident_id,retention_until,created_by) values (?,?,?,?)", t, incidentId, retentionUntil, p.actor());
        } else {
            if (restricted(t, incidentId)) throw gate.reject(p, "CONTACT_CREATE", "ob_incident", incidentId.toString(), "contact_tracing", "CONTACTS_RESTRICTED");
            if (retentionUntil != null && !retentionUntil.equals(set.getFirst())) throw new FoundationExceptions.Conflict("RETENTION_MISMATCH");
        }
        if (!db.queryForList("select 1 from ct_contact where tenant_id=? and incident_id=? and person_link=?", Integer.class, t, incidentId, personLink).isEmpty()) throw new FoundationExceptions.Conflict("CONTACT_EXISTS");
        db.update("insert into ct_contact(tenant_id,contact_id,incident_id,person_link,exposure_date,exposure_kind,purpose_ref,created_by) values (?,?,?,?,?,?,?,?)", t, contactId, incidentId, personLink, exposureDate, exposureKind, purposeRef, p.actor());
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

    /** One incident's contacts, filtered to what the caller may see. There is deliberately no operation that spans incidents. */
    @Transactional(readOnly = true)
    public IncidentContacts forIncident(Principal p, UUID incidentId) {
        gate.require(p, "CONTACT_LIST", READ);
        UUID t = p.scope().tenantId();
        SetView s = setView(t, incidentId);
        boolean all;
        if (s.restricted()) { if (!gate.can(p, PRIVACY)) throw gate.reject(p, "CONTACT_LIST", "ct_set", incidentId.toString(), "contact_tracing", "CONTACTS_RESTRICTED"); all = true; }
        else if (gate.can(p, INCIDENT_READ)) all = true;
        else if (gate.can(p, OUTCOME)) all = false;
        else throw gate.deny(p, "CONTACT_LIST", "ct_set", "NO_ACTIVE_GRANT", "contact_tracing");
        var rows = db.query(COLUMNS + "where c.tenant_id=? and c.incident_id=?" + (all ? "" : " and " + ASSIGNEE + "=?") + " order by c.created_at,c.contact_id", ContactTracingService::map,
            all ? new Object[] { t, incidentId } : new Object[] { t, incidentId, p.actor() });
        return new IncidentContacts(s, rows);
    }

    /** The caller's own assigned contacts (tracers). Contacts of restricted sets are never included. */
    @Transactional(readOnly = true)
    public List<ContactView> assigned(Principal p) {
        gate.require(p, "CONTACT_ASSIGNED_LIST", OUTCOME);
        return db.query(COLUMNS + "join ct_set s on s.tenant_id=c.tenant_id and s.incident_id=c.incident_id where c.tenant_id=? and " + ASSIGNEE + "=? and not " + EXPIRED + " order by c.created_at,c.contact_id", ContactTracingService::map, p.scope().tenantId(), p.actor());
    }

    /** Contact sets (counts only, no contacts or person references). Tracers see only sets that hold a contact assigned to them. */
    @Transactional(readOnly = true)
    public List<SetView> sets(Principal p) {
        gate.require(p, "CONTACT_SET_LIST", READ);
        UUID t = p.scope().tenantId();
        boolean all = gate.can(p, INCIDENT_READ) || gate.can(p, PRIVACY);
        List<UUID> ids = all ? db.queryForList("select incident_id from ct_set where tenant_id=? order by created_at desc limit 200", UUID.class, t)
            : db.queryForList("select s.incident_id from ct_set s where s.tenant_id=? and not " + EXPIRED + " and exists(select 1 from ct_contact c where c.tenant_id=s.tenant_id and c.incident_id=s.incident_id and " + ASSIGNEE + "=?) order by s.created_at desc limit 200", UUID.class, t, p.actor());
        return ids.stream().map(i -> setView(t, i)).toList();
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
        int th = com.opeshealth.medisentria.reporting.Disclosure.DEFAULT_THRESHOLD;
        var figs = com.opeshealth.medisentria.reporting.Disclosure.apply(raw, th);
        java.util.function.Predicate<String> ok = k -> figs.stream().anyMatch(f -> f.key().equals(k) && "OK".equals(f.status()));
        return new PublishedReport(figs, ok.test("CONTACTS_FOLLOWED_UP") && ok.test("CONTACTS_ASSIGNED") ? r.completionPercent() : null,
            ok.test("CONTACT_ESCALATIONS_ACKNOWLEDGED") ? r.meanEscalationHours() : null, th);
    }

}

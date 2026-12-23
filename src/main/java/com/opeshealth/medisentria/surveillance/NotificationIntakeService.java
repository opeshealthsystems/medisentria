package com.opeshealth.medisentria.surveillance;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import com.opeshealth.medisentria.foundation.facility.FacilityEligibility;
import com.opeshealth.medisentria.foundation.settings.CountryProfile;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * MS-04 national intake: receives the notification contract from a sending system, once per idempotency key. A message with a problem (invalid value, unknown facility, unknown condition,
 * repeated reference) is held with its reasons until a person accepts it with corrections or rejects it; the sender asks again with the same key and gets the current answer.
 * Accepting is the authority's receipt. It opens no case here: the message identifies no person.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class NotificationIntakeService {
    static final String PURPOSE = "disease_surveillance";
    /** The sending system. A facility-scoped right limits it to that facility's notifications. */
    public static final Gate.Requirement RECEIVE = Gate.Requirement.of(Set.of("exchange_client"), Set.of(PURPOSE), false);
    public static final Gate.Requirement REVIEW = Gate.Requirement.of(Set.of("government_reviewer", "district_officer"), Set.of(PURPOSE), false);
    static final Set<String> STATES = Set.of("HELD", "ACCEPTED", "REJECTED");
    /** What a reviewer can put right; the others mean the message itself is unusable and must be sent again. */
    private static final Set<String> CORRECTABLE = Set.of("FACILITY_UNKNOWN", "FACILITY_NOT_VERIFIED", "CONDITION_UNKNOWN", "FACILITY_NOT_ALLOWED_FOR_SENDER");

    public record IntakeView(UUID intakeId, String sender, String notificationReference, String codeSystem, String codeVersion, String conditionCode, String facilityOfficialCode, Instant eventTime,
                             String classification, Instant deadline, String legalBasis, boolean facilityVerified, String state, List<String> problems, boolean correctable, String receiptRef, Instant receivedAt,
                             String decidedBy, Instant decidedAt, String decisionReason) {}
    public record DecisionCommand(String decision, String reasonCode, String facilityOfficialCode, String conditionCode) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    private final SurveillanceService surveillance;
    public NotificationIntakeService(JdbcTemplate db, Gate gate, AuditService audit, SurveillanceService surveillance) { this.db = db; this.gate = gate; this.audit = audit; this.surveillance = surveillance; }

    private static final String SELECT = "select i.*,x.decision,x.reason_code,x.actor as decided_by,x.occurred_at as decided_at,coalesce(x.facility_official_code,i.facility_official_code) as facility_now,"
        + "coalesce(x.condition_code,i.condition_code) as condition_now from notification_intake i left join notification_intake_decision x on x.tenant_id=i.tenant_id and x.intake_id=i.intake_id where i.tenant_id=? ";
    private static final String STATE = "(case when x.decision='ACCEPT' then 'ACCEPTED' when x.decision='REJECT' then 'REJECTED' when i.problems is null then 'ACCEPTED' else 'HELD' end)";
    private static Instant at(java.sql.ResultSet rs, String c) throws java.sql.SQLException { Timestamp t = rs.getTimestamp(c); return t == null ? null : t.toInstant(); }
    private static final RowMapper<IntakeView> MAP = (rs, n) -> {
        UUID id = rs.getObject("intake_id", UUID.class);
        String decision = rs.getString("decision"), problems = rs.getString("problems");
        List<String> list = problems == null ? List.of() : List.of(problems.split(","));
        String state = decision == null ? (problems == null ? "ACCEPTED" : "HELD") : decision.equals("ACCEPT") ? "ACCEPTED" : "REJECTED";
        return new IntakeView(id, rs.getString("sender"), rs.getString("notification_reference"), rs.getString("code_system"), rs.getString("code_version"), rs.getString("condition_now"), rs.getString("facility_now"),
            at(rs, "event_time"), rs.getString("classification"), at(rs, "deadline"), rs.getString("legal_basis"), rs.getBoolean("facility_verified"), state, list, CORRECTABLE.containsAll(list),
            state.equals("ACCEPTED") ? "receipt:" + id : null, at(rs, "received_at"), rs.getString("decided_by"), at(rs, "decided_at"), rs.getString("reason_code"));
    };

    private static String valid(String v, java.util.regex.Pattern pattern, int max, String problem, List<String> problems) {
        if (v != null && !v.isBlank() && v.length() <= max && pattern.matcher(v).matches()) return v;
        problems.add(problem);
        return null;
    }
    private static Instant time(String v, String problem, List<String> problems) {
        try {
            Instant t = Instant.parse(v);
            if (t.isAfter(Instant.parse("2000-01-01T00:00:00Z")) && t.isBefore(Instant.parse("2200-01-01T00:00:00Z"))) return t;
        } catch (RuntimeException ignored) { /* reported below */ }
        problems.add(problem);
        return null;
    }
    private static final java.util.regex.Pattern TOKEN = java.util.regex.Pattern.compile("[A-Za-z0-9][A-Za-z0-9_.:/#-]*"), TEXT = java.util.regex.Pattern.compile("[^\\p{Cntrl}]+");

    /** Receives one message and answers with the contract's receipt. The body is refused outright only when it is not this contract; every other problem holds it for a person. */
    @Transactional
    public NotificationContract.Receipt receive(Principal p, byte[] body) {
        Set<UUID> allowed = gate.requireScoped(p, "NOTIFICATION_INTAKE_RECEIVE", RECEIVE);
        UUID t = p.scope().tenantId();
        Map<String, String> m = NotificationContract.read(body);
        String key = Check.match(m.get("idempotencyKey"), java.util.regex.Pattern.compile("[A-Za-z0-9_.:-]{8,100}"), "idempotencyKey");
        if (!NotificationContract.VERSION.equals(m.get("contractVersion"))) throw gate.reject(p, "NOTIFICATION_INTAKE_RECEIVE", "notification_intake", key, PURPOSE, "UNSUPPORTED_CONTRACT");
        // Anything beyond the agreed fields could identify a person: refused and not stored.
        if (!NotificationContract.FIELDS.containsAll(m.keySet())) throw gate.reject(p, "NOTIFICATION_INTAKE_RECEIVE", "notification_intake", key, PURPOSE, "UNEXPECTED_FIELD");
        String hash = NotificationContract.sha256(NotificationContract.write(m));
        db.queryForList("select pg_advisory_xact_lock(hashtextextended(?, 0))", Object.class, "notification_intake|" + t + "|" + p.actor());
        var prior = db.query("select intake_id,content_hash from notification_intake where tenant_id=? and sender=? and idempotency_key=?", (rs, i) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2) }, t, p.actor(), key);
        if (!prior.isEmpty()) {
            if (!hash.equals(prior.getFirst()[1])) throw gate.reject(p, "NOTIFICATION_INTAKE_RECEIVE", "notification_intake", key, PURPOSE, "IDEMPOTENCY_KEY_REUSED");
            return receipt(key, view(t, (UUID) prior.getFirst()[0]));
        }
        List<String> problems = new ArrayList<>();
        String reference = valid(m.get("notificationReference"), TOKEN, 200, "INVALID_REFERENCE", problems), system = valid(m.get("codeSystem"), TOKEN, 160, "INVALID_CODE_SYSTEM", problems),
            version = valid(m.get("codeVersion"), TOKEN, 80, "INVALID_CODE_VERSION", problems), code = valid(m.get("conditionCode"), TOKEN, 80, "INVALID_CONDITION", problems),
            facility = valid(m.get("facilityOfficialCode"), TOKEN, 50, "INVALID_FACILITY_CODE", problems), legal = valid(m.get("legalBasis"), TEXT, 200, "INVALID_LEGAL_BASIS", problems),
            classification = SurveillanceService.CLASSIFICATIONS.contains(Objects.toString(m.get("classification"), "")) ? m.get("classification") : null;
        if (classification == null) problems.add("INVALID_CLASSIFICATION");
        Instant event = time(m.get("eventTime"), "INVALID_EVENT_TIME", problems), deadline = time(m.get("deadline"), "INVALID_DEADLINE", problems);
        if (event != null && event.isAfter(Instant.now().plus(Duration.ofMinutes(5)))) problems.add("EVENT_IN_FUTURE");
        UUID facilityRef = facility == null ? null : facility(t, facility);
        boolean verified = facilityRef != null && FacilityEligibility.eligible(db, t, facilityRef);
        problems.addAll(registerProblems(t, facility, facilityRef, verified, system, version, code));
        if (facilityRef != null && allowed != null && !allowed.contains(facilityRef)) problems.add("FACILITY_NOT_ALLOWED_FOR_SENDER");
        if (reference != null && Boolean.TRUE.equals(db.queryForObject("select exists(select 1 from notification_intake i left join notification_intake_decision x on x.tenant_id=i.tenant_id and x.intake_id=i.intake_id"
            + " where i.tenant_id=? and i.sender=? and i.notification_reference=? and x.decision is distinct from 'REJECT')", Boolean.class, t, p.actor(), reference))) problems.add("REFERENCE_REPEATED");
        UUID id = UUID.randomUUID();
        db.update("insert into notification_intake(tenant_id,intake_id,sender,idempotency_key,contract_version,content_hash,notification_reference,code_system,code_version,condition_code,facility_official_code,event_time,classification,"
            + "deadline,legal_basis,facility_verified,problems) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)", t, id, p.actor(), key, NotificationContract.VERSION, hash, reference, system, version, code, facility,
            event == null ? null : Timestamp.from(event), classification, deadline == null ? null : Timestamp.from(deadline), legal, verified, problems.isEmpty() ? null : String.join(",", problems));
        audit.record(p, "NOTIFICATION_INTAKE_RECEIVE", "notification_intake", id.toString(), PURPOSE, problems.isEmpty() ? "ACCEPTED" : "HELD_" + problems.getFirst());
        return receipt(key, view(t, id));
    }
    private static NotificationContract.Receipt receipt(String key, IntakeView v) {
        return new NotificationContract.Receipt(NotificationContract.VERSION, key, v.state(), v.receiptRef(), v.state().equals("ACCEPTED") ? null : v.state().equals("HELD") ? v.problems().getFirst()
            : v.decisionReason().toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "_"), v.receivedAt().toString());
    }

    /** What our own registers say: facility and condition. The same check runs again on what a reviewer corrected. */
    private List<String> registerProblems(UUID t, String facility, UUID facilityRef, boolean verified, String system, String version, String code) {
        List<String> out = new ArrayList<>();
        if (facility != null && facilityRef == null) out.add("FACILITY_UNKNOWN");
        // As when sending: an unverified facility is flagged and never holds back an alert, unless the installation decided otherwise.
        if (facilityRef != null && !verified && CountryProfile.current().unverifiedFacilityNotifications() == CountryProfile.UnverifiedFacility.BLOCK) out.add("FACILITY_NOT_VERIFIED");
        if (system != null && version != null && code != null && !surveillance.governed(t, system, version, code)) out.add("CONDITION_UNKNOWN");
        return out;
    }
    /** The registered facility whose current registration carries this official code; one only applied for is not known yet. */
    private UUID facility(UUID t, String officialCode) {
        return db.queryForList("select f.facility_ref from facility_submission f where f.tenant_id=? and f.official_code=? and f.revision=(select max(g.revision) from facility_submission g where g.tenant_id=f.tenant_id and g.facility_ref=f.facility_ref)"
            + " and exists(select 1 from facility_event e where e.tenant_id=f.tenant_id and e.facility_ref=f.facility_ref and e.state in ('APPROVED','ACTIVATED')) order by f.submitted_at desc limit 1", UUID.class, t, officialCode).stream().findFirst().orElse(null);
    }

    @Transactional(readOnly = true)
    public Keyset.Page<IntakeView> page(Principal p, String state, String cursor, Integer limit) {
        gate.require(p, "NOTIFICATION_INTAKE_LIST", REVIEW);
        String wanted = state == null || state.isBlank() ? null : Check.in(state, STATES, "state");
        int size = Keyset.size(limit);
        List<Object> binds = new ArrayList<>(List.of(p.scope().tenantId()));
        if (wanted != null) binds.add(wanted);
        return Keyset.page(db.query(SELECT + (wanted == null ? "" : "and " + STATE + "=? ") + "and " + Keyset.seek("i.received_at", "i.intake_id") + Keyset.order("i.received_at", "i.intake_id") + "limit ?",
            Keyset.keyed(MAP, "received_at", "intake_id"), Keyset.binds(Keyset.after(cursor), size, binds.toArray())), size);
    }

    /** A person resolves a held message. Accepting needs every register problem gone, with the corrections given here; nothing is accepted by default. */
    @Transactional
    public IntakeView decide(Principal p, UUID id, DecisionCommand c) {
        gate.require(p, "NOTIFICATION_INTAKE_DECIDE", REVIEW);
        Check.required(c, "command"); Check.in(c.decision(), Set.of("ACCEPT", "REJECT"), "decision"); Check.match(c.reasonCode(), Check.CODE, "reasonCode");
        if (c.facilityOfficialCode() != null) Check.match(c.facilityOfficialCode(), java.util.regex.Pattern.compile("[A-Za-z0-9][A-Za-z0-9_.:/#-]{0,49}"), "facilityOfficialCode");
        if (c.conditionCode() != null) Check.match(c.conditionCode(), java.util.regex.Pattern.compile("[A-Za-z0-9][A-Za-z0-9_.:/#-]{0,79}"), "conditionCode");
        UUID t = p.scope().tenantId();
        db.queryForList("select pg_advisory_xact_lock(hashtextextended(?, 0))", Object.class, "notification_intake_decision|" + t + "|" + id);
        IntakeView v = view(t, id);
        String target = c.decision().equals("ACCEPT") ? "ACCEPTED" : "REJECTED";
        if (v.decidedBy() != null && v.state().equals(target) && c.reasonCode().equals(v.decisionReason())) return v;
        if (!v.state().equals("HELD")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + v.state());
        if (v.sender().equals(p.actor())) throw gate.reject(p, "NOTIFICATION_INTAKE_DECIDE", "notification_intake", id.toString(), PURPOSE, "SELF_REVIEW_INTAKE");
        if (target.equals("ACCEPTED")) {
            String facility = c.facilityOfficialCode() == null ? v.facilityOfficialCode() : c.facilityOfficialCode(), code = c.conditionCode() == null ? v.conditionCode() : c.conditionCode();
            UUID ref = facility == null ? null : facility(t, facility);
            if (!v.correctable()) throw gate.reject(p, "NOTIFICATION_INTAKE_DECIDE", "notification_intake", id.toString(), PURPOSE, "INTAKE_MESSAGE_INVALID");
            if (!registerProblems(t, facility, ref, ref != null && FacilityEligibility.eligible(db, t, ref), v.codeSystem(), v.codeVersion(), code).isEmpty())
                throw gate.reject(p, "NOTIFICATION_INTAKE_DECIDE", "notification_intake", id.toString(), PURPOSE, "INTAKE_STILL_UNRESOLVED");
        }
        boolean accept = target.equals("ACCEPTED");
        db.update("insert into notification_intake_decision(tenant_id,intake_id,decision,reason_code,facility_official_code,condition_code,actor) values (?,?,?,?,?,?,?)", t, id, c.decision(), c.reasonCode(),
            accept ? c.facilityOfficialCode() : null, accept ? c.conditionCode() : null, p.actor());
        audit.record(p, "NOTIFICATION_INTAKE_DECIDE", "notification_intake", id.toString(), PURPOSE, target);
        return view(t, id);
    }
    private IntakeView view(UUID t, UUID id) { return db.query(SELECT + "and i.intake_id=?", MAP, t, id).stream().findFirst().orElseThrow(FoundationExceptions.Missing::new); }
}

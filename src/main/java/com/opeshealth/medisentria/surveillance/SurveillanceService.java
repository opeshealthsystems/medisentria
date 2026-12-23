package com.opeshealth.medisentria.surveillance;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * MS-03 case signals and MS-04 notifiable-disease notifications, with the minimal governed case policy they need.
 * A signal opens as a candidate only when an approved policy matches the exact code system, version and condition code
 * (no broad matching); otherwise it is quarantined. A person classifies; the system never diagnoses.
 * A notification is not successful until a receipt is recorded; a missing receipt past the deadline is overdue.
 * It is delivered by a person and recorded here, or (where the operator configured it) by NotificationDeliveryService.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class SurveillanceService {
    static final Set<String> CLASSIFICATIONS = Set.of("SUSPECTED", "PROBABLE", "CONFIRMED");
    static final Set<String> ROUTES = Set.of("FACILITY", "OHN", "DIRECT");
    static final Set<String> PURPOSE = Set.of("disease_surveillance");
    public static final Gate.Requirement POLICY_PROPOSE = Gate.Requirement.of(Set.of("government_reviewer"), PURPOSE, false);
    public static final Gate.Requirement POLICY_DECIDE = Gate.Requirement.of(Set.of("government_reviewer"), PURPOSE, true);
    public static final Gate.Requirement INGEST = Gate.Requirement.of(Set.of("surveillance_officer"), PURPOSE, false);
    public static final Gate.Requirement REVIEW = Gate.Requirement.of(Set.of("surveillance_officer", "district_officer"), PURPOSE, false);
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("surveillance_officer", "district_officer", "government_reviewer"), PURPOSE, false);
    public static final Gate.Requirement RECEIPT = Gate.Requirement.of(Set.of("district_officer", "government_reviewer"), PURPOSE, false);

    /** One version of a case definition. {@code criteria} is the classification text (suspected/probable/confirmed) as approved by the authority. */
    public record PolicyCommand(UUID policyId, String codeSystem, String codeVersion, String diseaseCode, int notifyWithinHours, String legalBasis, int episodeWindowDays, String criteria) {
        public PolicyCommand(UUID policyId, String codeSystem, String codeVersion, String diseaseCode, int notifyWithinHours, String legalBasis, int episodeWindowDays) {
            this(policyId, codeSystem, codeVersion, diseaseCode, notifyWithinHours, legalBasis, episodeWindowDays, null);
        }
    }
    /** {@code effective}: approved and no newer version of the same definition is approved, so it governs new signals. */
    public record PolicyView(UUID policyId, String codeSystem, String codeVersion, String diseaseCode, int notifyWithinHours, String legalBasis, int episodeWindowDays, String proposedBy, String state,
                             int definitionVersion, String criteria, boolean effective) {}
    /** {@code onsetDate}: symptom onset (UTC date), optional; never in the future and never after the report (event) date. */
    public record IngestCommand(UUID signalId, String evidenceRef, String sourceVersion, String patientLink, String codeSystem, String codeVersion, String conditionCode, Instant eventTime, java.time.LocalDate onsetDate) {
        public IngestCommand(UUID signalId, String evidenceRef, String sourceVersion, String patientLink, String codeSystem, String codeVersion, String conditionCode, Instant eventTime) {
            this(signalId, evidenceRef, sourceVersion, patientLink, codeSystem, codeVersion, conditionCode, eventTime, null);
        }
    }
    /** {@code notificationProblem}: why the system could not prepare the notification this case still needs; otherwise null. */
    public record SignalView(UUID signalId, String evidenceRef, String sourceVersion, String patientLink, String codeSystem, String codeVersion, String conditionCode,
                             Instant eventTime, UUID policyId, String state, String classification, String reasonCode, String ingestedBy, Instant ingestedAt,
                             UUID notificationId, String notificationState, UUID episodeId, Integer casePolicyVersion, java.time.LocalDate onsetDate,
                             String notificationProblem) {}
    public record PrepareCommand(UUID notificationId, UUID signalId, String recipientRef) {}
    /** {@code sentBy}: who decided to send it, or delivered it. {@code heldBackReason}: why the system prepared it but could not send it by itself; {@code withdrawnReason}: why it was withdrawn. */
    public record NotificationView(UUID notificationId, UUID signalId, String recipientRef, String legalBasis, Instant deadline, int version, String state,
                                   String route, String receiptRef, boolean overdue, String createdBy, boolean facilityEligible,
                                   boolean sendingConfigured, NotificationDeliveryService.Delivery delivery, boolean preparedBySystem, String sentBy, String heldBackReason, String withdrawnReason) {}
    public record Report(long signalsPendingClassification, long quarantined, long classified, Long averageIngestionLatencyMinutes,
                         long notificationsAcknowledgedOnTime, long notificationsAwaitingReceipt, long notificationsOverdue, long notificationsEscalated) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    private final NotificationDeliveryService delivery;
    private final OneHealthAlertService oneHealth;
    private final CaseMessageService messages;
    private final NotificationCorrectionService corrections;
    private final NotificationAutomationService automation;
    /** Looked up when needed: the evidence check reads cases through this service. */
    private final org.springframework.beans.factory.ObjectProvider<CaseEvidenceService> evidence;
    public SurveillanceService(JdbcTemplate db, Gate gate, AuditService audit, NotificationDeliveryService delivery, OneHealthAlertService oneHealth, CaseMessageService messages, NotificationCorrectionService corrections, NotificationAutomationService automation, org.springframework.beans.factory.ObjectProvider<CaseEvidenceService> evidence) { this.automation = automation; this.messages = messages; this.corrections = corrections; this.evidence = evidence; this.db = db; this.gate = gate; this.audit = audit; this.delivery = delivery; this.oneHealth = oneHealth; }

    // ---------- policy ----------
    private static final String POLICY_STATE = "(case when exists(select 1 from case_policy_event e where e.tenant_id=c.tenant_id and e.policy_id=c.policy_id and e.state='REJECTED') then 'REJECTED'"
        + " when exists(select 1 from case_policy_event e where e.tenant_id=c.tenant_id and e.policy_id=c.policy_id and e.state='APPROVED') then 'APPROVED' else 'PROPOSED' end)";
    /** Same definition: exact code system, code version and condition code. */
    private static final String SAME_DEF = "x.tenant_id=c.tenant_id and x.code_system=c.code_system and x.code_version=c.code_version and x.disease_code=c.disease_code";
    /** The stored version, or (rows proposed before versions were stored) the proposal order within the definition. */
    private static final String POLICY_VERSION = "coalesce(c.definition_version,(select count(*) from case_policy x where " + SAME_DEF + " and x.proposed_at<=c.proposed_at))::int";
    private static final String APPROVED_X = "exists(select 1 from case_policy_event e where e.tenant_id=x.tenant_id and e.policy_id=x.policy_id and e.state='APPROVED')"
        + " and not exists(select 1 from case_policy_event e where e.tenant_id=x.tenant_id and e.policy_id=x.policy_id and e.state='REJECTED')";
    private static final String POLICY_VERSION_X = "coalesce(x.definition_version,(select count(*) from case_policy y where y.tenant_id=x.tenant_id and y.code_system=x.code_system and y.code_version=x.code_version and y.disease_code=x.disease_code and y.proposed_at<=x.proposed_at))";
    private static final RowMapper<PolicyView> POLICY_MAP = (rs, i) -> new PolicyView(rs.getObject("policy_id", UUID.class), rs.getString("code_system"), rs.getString("code_version"),
        rs.getString("condition_code"), rs.getInt("notify_within_hours"), rs.getString("legal_basis"), rs.getInt("episode_window_days"), rs.getString("proposed_by"), rs.getString("state"),
        rs.getInt("definition_version"), rs.getString("criteria"), rs.getBoolean("effective"));
    private static final String POLICY_INNER = "(select c.policy_id,c.code_system,c.code_version,c.disease_code as condition_code,c.notify_within_hours,c.legal_basis,c.episode_window_days,c.proposed_by,c.proposed_at,c.tenant_id,"
        + POLICY_STATE + " as state," + POLICY_VERSION + " as definition_version,c.criteria from case_policy c) c0 ";
    private static final String EFFECTIVE = "(c0.state='APPROVED' and not exists(select 1 from case_policy x where x.tenant_id=c0.tenant_id and x.code_system=c0.code_system and x.code_version=c0.code_version"
        + " and x.disease_code=c0.condition_code and " + APPROVED_X + " and " + POLICY_VERSION_X + ">c0.definition_version))";
    private static final String POLICY_SELECT = "select c0.*," + EFFECTIVE + " as effective from " + POLICY_INNER;

    @Transactional
    public PolicyView proposePolicy(Principal p, PolicyCommand c) {
        gate.require(p, "POLICY_PROPOSE", POLICY_PROPOSE);
        Check.required(c, "command"); Check.required(c.policyId(), "policyId");
        Check.text(c.codeSystem(), 160, "codeSystem"); Check.text(c.codeVersion(), 80, "codeVersion"); Check.text(c.diseaseCode(), 80, "diseaseCode"); Check.text(c.legalBasis(), 200, "legalBasis");
        if (c.notifyWithinHours() < 1 || c.notifyWithinHours() > 720) throw new IllegalArgumentException("Invalid notifyWithinHours");
        if (c.episodeWindowDays() < 1 || c.episodeWindowDays() > 365) throw new IllegalArgumentException("Invalid episodeWindowDays");
        if (c.criteria() != null) Check.text(c.criteria(), 2000, "criteria");
        var existing = db.query(POLICY_SELECT + "where c0.tenant_id=? and c0.policy_id=?", POLICY_MAP, p.scope().tenantId(), c.policyId());
        if (!existing.isEmpty()) {
            PolicyView o = existing.getFirst();
            if (o.codeSystem().equals(c.codeSystem()) && o.codeVersion().equals(c.codeVersion()) && o.diseaseCode().equals(c.diseaseCode())
                && o.notifyWithinHours() == c.notifyWithinHours() && o.legalBasis().equals(c.legalBasis()) && o.episodeWindowDays() == c.episodeWindowDays()
                && Objects.equals(o.criteria(), c.criteria())) return o;
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        // Number the version: serialise proposals of one definition so two never claim the same number (a unique index backs this).
        db.queryForList("select pg_advisory_xact_lock(hashtextextended(?, 0))", Object.class, "case_policy|" + p.scope().tenantId() + "|" + c.codeSystem() + "|" + c.codeVersion() + "|" + c.diseaseCode());
        int next = db.queryForObject("select count(*)+1 from case_policy where tenant_id=? and code_system=? and code_version=? and disease_code=?", Integer.class,
            p.scope().tenantId(), c.codeSystem(), c.codeVersion(), c.diseaseCode());
        db.update("insert into case_policy(tenant_id,policy_id,code_system,code_version,disease_code,notify_within_hours,legal_basis,episode_window_days,proposed_by,definition_version,criteria) values (?,?,?,?,?,?,?,?,?,?,?)",
            p.scope().tenantId(), c.policyId(), c.codeSystem(), c.codeVersion(), c.diseaseCode(), c.notifyWithinHours(), c.legalBasis(), c.episodeWindowDays(), p.actor(), next, c.criteria());
        audit.record(p, "POLICY_PROPOSE", "case_policy", c.policyId().toString(), "disease_surveillance", "PROPOSED", String.valueOf(next));
        return policy(p, c.policyId());
    }

    @Transactional
    public PolicyView decidePolicy(Principal p, UUID policyId, String decision, String approvalRef) {
        Check.required(policyId, "policyId"); Check.in(decision, Set.of("APPROVE", "REJECT"), "decision"); Check.match(approvalRef, Check.REF, "approvalRef");
        gate.require(p, "POLICY_" + decision, POLICY_DECIDE);
        PolicyView v = policy(p, policyId);
        String target = decision.equals("APPROVE") ? "APPROVED" : "REJECTED";
        if (v.state().equals(target)) return v;
        if (!v.state().equals("PROPOSED")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + v.state());
        if (v.proposedBy().equals(p.actor())) throw gate.reject(p, "POLICY_" + decision, "case_policy", policyId.toString(), "disease_surveillance", "SELF_APPROVAL");
        // A version decided after a newer version of the same definition was approved can never become the one in force.
        if (target.equals("APPROVED") && Boolean.TRUE.equals(db.queryForObject("select exists(select 1 from " + POLICY_INNER + " where c0.tenant_id=? and c0.code_system=? and c0.code_version=? and c0.condition_code=?"
                + " and c0.state='APPROVED' and c0.definition_version>?)", Boolean.class, p.scope().tenantId(), v.codeSystem(), v.codeVersion(), v.diseaseCode(), v.definitionVersion())))
            throw gate.reject(p, "POLICY_" + decision, "case_policy", policyId.toString(), "disease_surveillance", "SUPERSEDED_VERSION");
        db.update("insert into case_policy_event(tenant_id,policy_id,state,actor,approval_ref) values (?,?,?,?,?)", p.scope().tenantId(), policyId, target, p.actor(), approvalRef);
        audit.record(p, "POLICY_" + decision, "case_policy", policyId.toString(), "disease_surveillance", target, String.valueOf(v.definitionVersion()));
        return policy(p, policyId);
    }

    /** Every policy version, read page by page; the web reads policiesPage. */
    @Transactional(readOnly = true)
    public List<PolicyView> policies(Principal p) { return Keyset.all((c, n) -> policiesPage(p, c, n)); }

    /** Versions awaiting a decision and versions in force come first (all of them, on the first page); the older history follows newest first. */
    @Transactional(readOnly = true)
    public Keyset.Page<PolicyView> policiesPage(Principal p, String cursor, Integer limit) {
        gate.require(p, "POLICY_LIST", READ);
        UUID t = p.scope().tenantId();
        var after = Keyset.after(cursor);
        int size = Keyset.size(limit);
        return Keyset.register(cursor,
            () -> db.query(POLICY_SELECT + "where c0.tenant_id=? and (c0.state='PROPOSED' or " + EFFECTIVE + ") order by (c0.state='PROPOSED') desc, effective desc, c0.condition_code, c0.code_system, c0.code_version, c0.definition_version desc, c0.proposed_at desc", POLICY_MAP, t),
            () -> Keyset.page(db.query(POLICY_SELECT + "where c0.tenant_id=? and not (c0.state='PROPOSED' or " + EFFECTIVE + ") and " + Keyset.seek("c0.proposed_at", "c0.policy_id") + Keyset.order("c0.proposed_at", "c0.policy_id") + "limit ?",
                Keyset.keyed(POLICY_MAP, "proposed_at", "policy_id"), Keyset.binds(after, size, t)), size));
    }
    /** For other programme modules: the approved policy an item is anchored to (caller enforces its own authorisation). */
    public PolicyView policyFor(Principal p, UUID id) { return policy(p, id); }
    PolicyView policy(Principal p, UUID id) {
        var rows = db.query(POLICY_SELECT + "where c0.tenant_id=? and c0.policy_id=?", POLICY_MAP, p.scope().tenantId(), id);
        if (rows.isEmpty()) throw new FoundationExceptions.Missing();
        return rows.getFirst();
    }
    /** Whether an approved case rule covers exactly this code; for the national intake (the caller has authorised and bound the transaction). */
    boolean governed(UUID tenant, String system, String version, String code) { return approvedPolicy(tenant, system, version, code).isPresent(); }
    /** The latest approved policy for exactly this code system, version and condition code; nothing broader matches. */
    private Optional<UUID> approvedPolicy(UUID tenant, String system, String version, String code) {
        var rows = db.query("select c.policy_id from case_policy c where c.tenant_id=? and c.code_system=? and c.code_version=? and c.disease_code=? and " + POLICY_STATE + "='APPROVED' order by " + POLICY_VERSION + " desc limit 1",
            (rs, i) -> rs.getObject(1, UUID.class), tenant, system, version, code);
        return rows.stream().findFirst();
    }

    // ---------- facility scope ----------
    /** Facility-scope filter on a case_signal alias {@code s}, applied inside the query (before any LIMIT). Binds the facility array twice. */
    private static final String IN_SCOPE = " and (?::uuid[] is null or s.facility_id = any(?::uuid[])) ";
    private static UUID[] arr(Set<UUID> f) { return f == null ? null : f.toArray(UUID[]::new); }
    /** Authorises the caller and returns the facilities they may see, or null for a tenant-wide grant. */
    private UUID[] scope(Principal p, String action, Gate.Requirement r) { return arr(gate.requireScoped(p, action, r)); }

    // ---------- signals ----------
    /** Serialises everything that decides on one case: classification, withdrawal, and the notification prepared for it. Taken before the lock of a notification. */
    private void lockSignal(Principal p, UUID id) { db.queryForList("select pg_advisory_xact_lock(hashtextextended(?, 0))", Object.class, "case_signal|" + p.scope().tenantId() + "|" + id); }
    private static final String SIG_STATE = "(select e.state from case_signal_event e where e.tenant_id=s.tenant_id and e.signal_id=s.signal_id order by e.seq desc limit 1)";
    private static final String SIG_CLASS = "(select e.classification from case_signal_event e where e.tenant_id=s.tenant_id and e.signal_id=s.signal_id and e.state='CLASSIFIED' order by e.seq desc limit 1)";
    private static final String SIG_REASON = "(select e.reason_code from case_signal_event e where e.tenant_id=s.tenant_id and e.signal_id=s.signal_id order by e.seq desc limit 1)";
    /** The version of the case definition a signal (alias s) was judged by. */
    static final String SIG_POLICY_VERSION = "(select " + POLICY_VERSION + " from case_policy c where c.tenant_id=s.tenant_id and c.policy_id=(select e.policy_id from case_signal_event e where e.tenant_id=s.tenant_id and e.signal_id=s.signal_id and e.policy_id is not null order by e.seq desc limit 1))";
    private static final String SIG_SELECT = "select s.onset_date,s.signal_id,s.evidence_ref,s.source_version,s.patient_link,s.code_system,s.code_version,s.condition_code,s.event_time,"
        + "(select e.policy_id from case_signal_event e where e.tenant_id=s.tenant_id and e.signal_id=s.signal_id and e.policy_id is not null order by e.seq desc limit 1) as policy_id,"
        + SIG_STATE + " as state," + SIG_CLASS + " as classification," + SIG_REASON + " as reason_code,s.ingested_by,s.ingested_at,"
        + "(select case when l.action='LINKED' then l.episode_id end from episode_signal_link l where l.tenant_id=s.tenant_id and l.signal_id=s.signal_id order by l.seq desc limit 1) as episode_id,"
        + SIG_POLICY_VERSION + " as case_policy_version,"
        + NotificationAutomationService.PROBLEM + " as notification_problem,n.notification_id," + "(select e.state from notification_event e where e.tenant_id=n.tenant_id and e.notification_id=n.notification_id order by e.seq desc limit 1) as notification_state"
        + " from case_signal s left join lateral (select m.tenant_id,m.notification_id from notification m where m.tenant_id=s.tenant_id and m.signal_id=s.signal_id order by m.notification_version desc limit 1) n on true ";
    private static final RowMapper<SignalView> SIG_MAP = (rs, i) -> new SignalView(rs.getObject("signal_id", UUID.class), rs.getString("evidence_ref"), rs.getString("source_version"),
        rs.getString("patient_link"), rs.getString("code_system"), rs.getString("code_version"), rs.getString("condition_code"),
        rs.getObject("event_time", java.time.OffsetDateTime.class).toInstant(), rs.getObject("policy_id", UUID.class), rs.getString("state"), rs.getString("classification"),
        rs.getString("reason_code"), rs.getString("ingested_by"), rs.getObject("ingested_at", java.time.OffsetDateTime.class).toInstant(),
        rs.getObject("notification_id", UUID.class), rs.getString("notification_state"), rs.getObject("episode_id", UUID.class),
        (Integer) rs.getObject("case_policy_version"), rs.getObject("onset_date", java.time.LocalDate.class), rs.getString("notification_problem"));

    @Transactional
    public SignalView ingest(Principal p, IngestCommand c) {
        return ingestAt(p, c, p.scope().facilityId());
    }

    /** Reports the case for this facility. Another facility than the caller's own is only for an accepted laboratory suggestion, which belongs where the result was received. */
    SignalView ingestAt(Principal p, IngestCommand c, UUID facility) {
        UUID[] fac = scope(p, "SIGNAL_INGEST", INGEST);
        Check.required(c, "command"); Check.required(c.signalId(), "signalId"); Check.required(c.eventTime(), "eventTime");
        if (fac != null && !Arrays.asList(fac).contains(facility))
            throw gate.reject(p, "SIGNAL_INGEST", "case_signal", c.signalId().toString(), "disease_surveillance", "FACILITY_OUT_OF_SCOPE");
        Check.match(c.evidenceRef(), Check.REF, "evidenceRef"); Check.text(c.sourceVersion(), 80, "sourceVersion"); Check.match(c.patientLink(), Check.REF, "patientLink");
        Check.text(c.codeSystem(), 160, "codeSystem"); Check.text(c.codeVersion(), 80, "codeVersion"); Check.text(c.conditionCode(), 80, "conditionCode");
        Instant when = c.eventTime().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        if (when.isAfter(Instant.now().plus(Duration.ofMinutes(5)))) throw gate.reject(p, "SIGNAL_INGEST", "case_signal", c.signalId().toString(), "disease_surveillance", "EVENT_IN_FUTURE");
        if (c.onsetDate() != null) {
            if (c.onsetDate().isAfter(java.time.LocalDate.now())) throw gate.reject(p, "SIGNAL_INGEST", "case_signal", c.signalId().toString(), "disease_surveillance", "ONSET_IN_FUTURE");
            if (c.onsetDate().isAfter(when.atZone(java.time.ZoneId.systemDefault()).toLocalDate())) throw gate.reject(p, "SIGNAL_INGEST", "case_signal", c.signalId().toString(), "disease_surveillance", "ONSET_AFTER_REPORT");
        }
        var same = db.query(SIG_SELECT + "where s.tenant_id=? and s.signal_id=?", SIG_MAP, p.scope().tenantId(), c.signalId());
        if (!same.isEmpty()) {
            signal(p, c.signalId(), fac); // a replay never reveals a signal outside the caller's current facilities
            SignalView o = same.getFirst();
            if (o.evidenceRef().equals(c.evidenceRef()) && o.sourceVersion().equals(c.sourceVersion()) && o.patientLink().equals(c.patientLink()) && o.codeSystem().equals(c.codeSystem())
                && o.codeVersion().equals(c.codeVersion()) && o.conditionCode().equals(c.conditionCode()) && o.eventTime().equals(when)
                && Objects.equals(o.onsetDate(), c.onsetDate())) return o;
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        var dup = db.query("select signal_id from case_signal where tenant_id=? and evidence_ref=? and source_version=?", (rs, i) -> rs.getObject(1, UUID.class), p.scope().tenantId(), c.evidenceRef(), c.sourceVersion());
        if (!dup.isEmpty()) throw new FoundationExceptions.Conflict("DUPLICATE_EVIDENCE");
        Optional<UUID> policy = approvedPolicy(p.scope().tenantId(), c.codeSystem(), c.codeVersion(), c.conditionCode());
        db.update("insert into case_signal(tenant_id,signal_id,facility_id,evidence_ref,source_version,patient_link,code_system,code_version,condition_code,event_time,policy_id,ingested_by,onset_date) values (?,?,?,?,?,?,?,?,?,?,?,?,?)",
            p.scope().tenantId(), c.signalId(), facility, c.evidenceRef(), c.sourceVersion(), c.patientLink(), c.codeSystem(), c.codeVersion(), c.conditionCode(),
            java.sql.Timestamp.from(when), policy.orElse(null), p.actor(), c.onsetDate() == null ? null : java.sql.Date.valueOf(c.onsetDate()));
        db.update("insert into case_signal_event(tenant_id,signal_id,state,reason_code,policy_id,actor) values (?,?,?,?,?,?)", p.scope().tenantId(), c.signalId(),
            policy.isPresent() ? "CANDIDATE" : "QUARANTINED", policy.isPresent() ? null : "NO_APPROVED_POLICY", policy.orElse(null), p.actor());
        audit.record(p, "SIGNAL_INGEST", "case_signal", c.signalId().toString(), "disease_surveillance", policy.isPresent() ? "CANDIDATE" : "QUARANTINED_NO_APPROVED_POLICY", c.sourceVersion());
        if (policy.isPresent()) oneHealth.onHumanCase(p, c.codeSystem(), c.codeVersion(), c.conditionCode());
        return signal(p, c.signalId(), fac);
    }

    /** After a policy is approved, a quarantined signal can be evaluated again. Candidates and classified signals are never changed. */
    @Transactional
    public SignalView reevaluate(Principal p, UUID signalId) {
        UUID[] fac = scope(p, "SIGNAL_REEVALUATE", INGEST);
        SignalView s = signal(p, signalId, fac);
        if (!s.state().equals("QUARANTINED")) return s;
        Optional<UUID> policy = approvedPolicy(p.scope().tenantId(), s.codeSystem(), s.codeVersion(), s.conditionCode());
        if (policy.isEmpty()) throw gate.reject(p, "SIGNAL_REEVALUATE", "case_signal", signalId.toString(), "disease_surveillance", "NO_APPROVED_POLICY");
        db.update("insert into case_signal_event(tenant_id,signal_id,state,policy_id,actor) values (?,?,'CANDIDATE',?,?)", p.scope().tenantId(), signalId, policy.get(), p.actor());
        audit.record(p, "SIGNAL_REEVALUATE", "case_signal", signalId.toString(), "disease_surveillance", "CANDIDATE", s.sourceVersion());
        oneHealth.onHumanCase(p, s.codeSystem(), s.codeVersion(), s.conditionCode());
        return signal(p, signalId);
    }

    @Transactional
    public SignalView classify(Principal p, UUID signalId, String classification) {
        UUID[] fac = scope(p, "SIGNAL_CLASSIFY", REVIEW);
        Check.in(classification, CLASSIFICATIONS, "classification"); Check.required(signalId, "signalId");
        lockSignal(p, signalId);
        SignalView s = signal(p, signalId, fac);
        if (s.state().equals("CLASSIFIED") && classification.equals(s.classification())) return s;
        if (!s.state().equals("CANDIDATE")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + s.state());
        // A person decides: the officer who ingested the evidence may not also classify it.
        if (s.ingestedBy().equals(p.actor())) throw gate.reject(p, "SIGNAL_CLASSIFY", "case_signal", signalId.toString(), "disease_surveillance", "SELF_REVIEW");
        // Results that contradict each other hold the case back until a reviewer has decided with a reason. A suspected case is never held back, so urgent reporting goes on.
        if (!classification.equals("SUSPECTED") && evidence.getObject().conflictUnreviewed(p, s, fac)) throw gate.reject(p, "SIGNAL_CLASSIFY", "case_signal", signalId.toString(), "disease_surveillance", "CONFLICTING_RESULTS_NOT_REVIEWED");
        db.update("insert into case_signal_event(tenant_id,signal_id,state,classification,policy_id,actor) values (?,?,'CLASSIFIED',?,?,?)", p.scope().tenantId(), signalId, classification, s.policyId(), p.actor());
        audit.record(p, "SIGNAL_CLASSIFY", "case_signal", signalId.toString(), "disease_surveillance", "CLASSIFIED_" + classification, s.sourceVersion());
        automation.prepare(p, s, policy(p, s.policyId()), false);
        return signal(p, signalId);
    }

    /** Retraction removes the signal from every projection and withdraws a notification that has not been acknowledged. */
    @Transactional
    public SignalView retract(Principal p, UUID signalId, String reasonCode) {
        UUID[] fac = scope(p, "SIGNAL_RETRACT", REVIEW);
        Check.match(reasonCode, Check.CODE, "reasonCode"); Check.required(signalId, "signalId");
        lockSignal(p, signalId);
        SignalView s = signal(p, signalId, fac);
        if (s.notificationId() != null) { delivery.lock(p.scope().tenantId(), s.notificationId()); s = signal(p, signalId, fac); }
        if (s.state().equals("RETRACTED")) return s;
        db.update("insert into case_signal_event(tenant_id,signal_id,state,reason_code,policy_id,actor) values (?,?,'RETRACTED',?,?,?)", p.scope().tenantId(), signalId, reasonCode, s.policyId(), p.actor());
        if (s.notificationId() != null && !Set.of("ACKNOWLEDGED", "WITHDRAWN").contains(s.notificationState())) {
            withdraw(p, s.notificationId(), "SIGNAL_RETRACTED");
        }
        messages.changed(p, signalId, "CASE_WITHDRAWN", reasonCode);
        corrections.owed(p, signalId, "WITHDRAWN", null, reasonCode);
        audit.record(p, "SIGNAL_RETRACT", "case_signal", signalId.toString(), "disease_surveillance", "RETRACTED", s.sourceVersion());
        return signal(p, signalId);
    }

    private void withdraw(Principal p, UUID notification, String reason) {
        db.update("insert into notification_event(tenant_id,notification_id,state,reason_code,actor) values (?,?,'WITHDRAWN',?,?)", p.scope().tenantId(), notification, reason, p.actor());
        audit.record(p, "NOTIFICATION_WITHDRAW", "notification", notification.toString(), "disease_surveillance", reason);
    }

    /** Every lock a reclassification of these cases needs, before anything is written, so that two people never wait for each other. */
    void lockForReclassification(Principal p, List<UUID> signals) {
        List<UUID> ordered = signals.stream().sorted(Comparator.comparing(UUID::toString)).toList();
        ordered.forEach(s -> lockSignal(p, s));
        for (UUID s : ordered) db.queryForList("select notification_id from notification where tenant_id=? and signal_id=? order by notification_version desc limit 1", UUID.class, p.scope().tenantId(), s).forEach(n -> delivery.lock(p.scope().tenantId(), n));
    }
    /**
     * A case has a new classification. A draft the system prepared and nobody decided on is withdrawn and prepared again with the new facts; whatever went out, or was put in the queue by a person,
     * is followed by a correction. A draft an officer prepared stays: it is sent with the classification that holds at that moment.
     */
    void reclassified(Principal p, UUID signalId, String before, String classification, String reasonCode) {
        UUID t = p.scope().tenantId();
        SignalView s = signal(p, signalId);
        if (!s.state().equals("CLASSIFIED") || classification.equals(before == null ? s.classification() : before)) return;
        if (s.notificationId() != null && s.notificationState().equals("DRAFT") && NotificationAutomationService.ACTOR.equals(db.queryForObject("select created_by from notification where tenant_id=? and notification_id=?", String.class, t, s.notificationId()))) {
            String queued = delivery.queueState(t, NotificationDeliveryService.Queue.NOTIFICATION, s.notificationId());
            if (queued == null || delivery.untouched(t, s.notificationId(), NotificationAutomationService.ACTOR)) {
                withdraw(p, s.notificationId(), "SIGNAL_RECLASSIFIED");
                if (queued != null && !queued.equals("CANCELLED")) delivery.cancel(p, s.notificationId(), "SIGNAL_RECLASSIFIED");
                automation.prepare(p, s, policy(p, s.policyId()), true);
                return;
            }
        }
        corrections.owed(p, signalId, "RECLASSIFIED", classification, reasonCode);
    }

    /** First page (newest 200), kept for callers that want a plain list. */
    @Transactional(readOnly = true)
    public List<SignalView> signals(Principal p, String state) { return signalsPage(p, state, null, null).items(); }

    @Transactional(readOnly = true)
    public Keyset.Page<SignalView> signalsPage(Principal p, String state, String cursor, Integer limit) { return signalsPage(p, state, ListFilter.NONE, cursor, limit); }

    /** Keyset page, newest first; scope, state (also accepted as the filter's status), event period and text (condition, evidence reference) all run in SQL before the page limit. */
    @Transactional(readOnly = true)
    public Keyset.Page<SignalView> signalsPage(Principal p, String state, ListFilter filter, String cursor, Integer limit) {
        UUID[] fac = scope(p, "SIGNAL_LIST", READ);
        int size = Keyset.size(limit);
        String wanted = state != null && !state.isBlank() ? state : filter.status();
        if (wanted != null) Check.in(wanted, Set.of("CANDIDATE", "QUARANTINED", "CLASSIFIED", "RETRACTED", "SUSPECTED", "PROBABLE", "CONFIRMED"), "state");
        List<Object> binds = new ArrayList<>(Arrays.asList(p.scope().tenantId(), fac, fac));
        binds.addAll(Arrays.asList(filter.periodBinds()));
        String where = "where s.tenant_id=?" + IN_SCOPE + ListFilter.period("s.event_time");
        if (filter.search() != null) { where += "and (position(? in lower(s.condition_code))>0 or position(? in lower(s.evidence_ref))>0) "; binds.add(filter.search()); binds.add(filter.search()); }
        String sql = "select * from (" + SIG_SELECT + where + ") x where ";
        // A classification finds live cases only: a case that was withdrawn (discarded) keeps its old classification in the history but is found under RETRACTED.
        if (wanted != null) { sql += CLASSIFICATIONS.contains(wanted) ? "x.state='CLASSIFIED' and x.classification=? and " : "x.state=? and "; binds.add(wanted); }
        return Keyset.page(db.query(sql + Keyset.seek("x.ingested_at", "x.signal_id") + Keyset.order("x.ingested_at", "x.signal_id") + "limit ?",
            Keyset.keyed(SIG_MAP, "ingested_at", "signal_id"), Keyset.binds(Keyset.after(cursor), size, binds.toArray())), size);
    }
    @Transactional(readOnly = true)
    public SignalView signalDetail(Principal p, UUID id) { return signal(p, id, scope(p, "SIGNAL_READ", READ)); }
    SignalView signal(Principal p, UUID id) { return signal(p, id, null); }
    /** The signal when the caller may see it, otherwise empty: for lists that must not reveal a case of another facility. Not audited as a refusal. */
    Optional<SignalView> visibleSignal(Principal p, UUID id) {
        UUID[] fac = scope(p, "SIGNAL_READ", READ);
        return db.query(SIG_SELECT + "where s.tenant_id=? and s.signal_id=?" + IN_SCOPE, SIG_MAP, p.scope().tenantId(), id, fac, fac).stream().findFirst();
    }
    /** A signal outside the caller's facilities reads as not found. */
    private SignalView signal(Principal p, UUID id, UUID[] fac) {
        var rows = db.query(SIG_SELECT + "where s.tenant_id=? and s.signal_id=?" + IN_SCOPE, SIG_MAP, p.scope().tenantId(), id, fac, fac);
        if (rows.isEmpty()) {
            if (fac != null && !db.query(SIG_SELECT + "where s.tenant_id=? and s.signal_id=?", SIG_MAP, p.scope().tenantId(), id).isEmpty()) throw gate.outOfScope(p, "SIGNAL_ACCESS", "case_signal", id.toString(), "disease_surveillance");
            throw new FoundationExceptions.Missing();
        }
        return rows.getFirst();
    }

    // ---------- notifications ----------
    private static final String N_STATE = "(select e.state from notification_event e where e.tenant_id=n.tenant_id and e.notification_id=n.notification_id order by e.seq desc limit 1)";
    private static final String N_ACKNOWLEDGED = "(select max(e.occurred_at) from notification_event e where e.tenant_id=n.tenant_id and e.notification_id=n.notification_id and e.state='ACKNOWLEDGED')";
    private static final String N_SELECT = "select n.created_at,n.notification_id,n.signal_id,n.recipient_ref,n.legal_basis,n.deadline,n.notification_version,n.created_by," + N_STATE + " as state,"
        + "(select e.route from notification_event e where e.tenant_id=n.tenant_id and e.notification_id=n.notification_id and e.route is not null order by e.seq desc limit 1) as route,"
        + "(select e.receipt_ref from notification_event e where e.tenant_id=n.tenant_id and e.notification_id=n.notification_id and e.receipt_ref is not null order by e.seq desc limit 1) as receipt_ref,"
        + "(coalesce((select e.state='ACTIVATED' from facility_event e where e.tenant_id=s.tenant_id and e.facility_ref=s.facility_id order by e.revision desc, e.seq desc limit 1),false)"
        + " and coalesce((select f.licence_expiry>=current_date from facility_submission f where f.tenant_id=s.tenant_id and f.facility_ref=s.facility_id order by f.revision desc limit 1),false)) as facility_eligible,"
        + "coalesce((select e.actor from notification_event e where e.tenant_id=n.tenant_id and e.notification_id=n.notification_id and e.state='SENT' and e.route<>'DIRECT' limit 1),"
        + "case when d.state is distinct from 'CANCELLED' then coalesce((select e.actor from notification_transmission_event e where e.tenant_id=n.tenant_id and e.notification_id=n.notification_id and e.state='REQUEUED' order by e.seq desc limit 1),q.queued_by) end) as sent_by,"
        + "(select e.reason_code from notification_event e where e.tenant_id=n.tenant_id and e.notification_id=n.notification_id and e.state='WITHDRAWN' order by e.seq desc limit 1) as withdrawn_reason,"
        + "(select y.reason from notification_preparation y where y.tenant_id=n.tenant_id and y.notification_id=n.notification_id and y.outcome='HELD_BACK' order by y.seq desc limit 1) as held_back," + NotificationDeliveryService.COLUMNS
        + " from notification n join case_signal s on s.tenant_id=n.tenant_id and s.signal_id=n.signal_id" + NotificationDeliveryService.JOIN;
    private final RowMapper<NotificationView> N_MAP = this::notificationRow;
    private NotificationView notificationRow(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
        Instant deadline = rs.getObject("deadline", java.time.OffsetDateTime.class).toInstant();
        String state = rs.getString("state");
        boolean open = !Set.of("ACKNOWLEDGED", "WITHDRAWN").contains(state);
        return new NotificationView(rs.getObject("notification_id", UUID.class), rs.getObject("signal_id", UUID.class), rs.getString("recipient_ref"), rs.getString("legal_basis"),
            deadline, rs.getInt("notification_version"), state, rs.getString("route"), rs.getString("receipt_ref"), open && deadline.isBefore(Instant.now()), rs.getString("created_by"), rs.getBoolean("facility_eligible"),
            delivery.configured(rs.getObject("n_tenant", UUID.class)), delivery.map(rs), NotificationAutomationService.ACTOR.equals(rs.getString("created_by")), rs.getString("sent_by"),
            state.equals("DRAFT") && rs.getObject("q_queued_at") == null ? rs.getString("held_back") : null, state.equals("WITHDRAWN") ? rs.getString("withdrawn_reason") : null);
    }

    @Transactional
    public NotificationView prepare(Principal p, PrepareCommand c) {
        UUID[] fac = scope(p, "NOTIFICATION_PREPARE", INGEST);
        Check.required(c, "command"); Check.required(c.notificationId(), "notificationId"); Check.required(c.signalId(), "signalId"); Check.match(c.recipientRef(), Check.REF, "recipientRef");
        var same = db.query(N_SELECT + "where n.tenant_id=? and n.notification_id=?", N_MAP, p.scope().tenantId(), c.notificationId());
        if (!same.isEmpty()) {
            NotificationView o = notification(p, c.notificationId(), fac);
            if (o.signalId().equals(c.signalId()) && o.recipientRef().equals(c.recipientRef())) return o;
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        lockSignal(p, c.signalId());
        SignalView s = signal(p, c.signalId(), fac);
        if (!s.state().equals("CLASSIFIED")) throw gate.reject(p, "NOTIFICATION_PREPARE", "case_signal", c.signalId().toString(), "disease_surveillance", "SIGNAL_NOT_CLASSIFIED");
        if (s.notificationId() != null && !s.notificationState().equals("WITHDRAWN")) throw new FoundationExceptions.Conflict("NOTIFICATION_EXISTS");
        PolicyView policy = policy(p, s.policyId());
        Instant deadline = s.eventTime().plus(Duration.ofHours(policy.notifyWithinHours()));
        if (!automation.draft(p, c.notificationId(), new NotificationAutomationService.Draft(c.signalId(), c.recipientRef(), policy.legalBasis(), deadline))) throw new FoundationExceptions.Conflict("NOTIFICATION_EXISTS");
        return notification(p, c.notificationId(), fac);
    }

    /**
     * FACILITY and OHN record that a person delivered it. DIRECT queues it for this system to send, or puts it back after a refusal or the last failed attempt.
     * SENT is not success: only a receipt acknowledges it.
     */
    @Transactional
    public NotificationView send(Principal p, UUID id, String route) {
        UUID[] fac = scope(p, "NOTIFICATION_SEND", INGEST);
        Check.in(route, ROUTES, "route");
        delivery.lock(p.scope().tenantId(), id);
        NotificationView n = notification(p, id, fac);
        String queued = n.delivery() == null ? null : n.delivery().state();
        if (route.equals("DIRECT")) {
            if (!n.sendingConfigured()) throw gate.reject(p, "NOTIFICATION_SEND", "notification", id.toString(), "disease_surveillance", "NOTIFICATION_SENDING_NOT_CONFIGURED");
            if (queued != null && !Set.of("FAILED", "REFUSED", "CANCELLED").contains(queued)) return n;
            if (Set.of("FAILED", "REFUSED").contains(Objects.toString(queued, "")) && Set.of("SENT", "ESCALATED").contains(n.state()) && "DIRECT".equals(n.route())) {
                delivery.requeue(p, id);
                return notification(p, id, fac);
            }
        } else if (n.state().equals("SENT") && route.equals(n.route())) return n;
        if (!n.state().equals("DRAFT")) throw new FoundationExceptions.Conflict("ALREADY_" + n.state()); // never a second submission through another route
        // Each installation decides whether an unverified facility is only flagged (the default: an urgent alert is never held back) or refused.
        if (!n.facilityEligible() && com.opeshealth.medisentria.foundation.settings.CountryProfile.current().unverifiedFacilityNotifications() == com.opeshealth.medisentria.foundation.settings.CountryProfile.UnverifiedFacility.BLOCK)
            throw gate.reject(p, "NOTIFICATION_SEND", "notification", id.toString(), "disease_surveillance", "FACILITY_NOT_ELIGIBLE");
        if (route.equals("DIRECT")) {
            if (queued == null) delivery.queue(p, id); else delivery.requeue(p, id);
            if (!n.facilityEligible()) audit.record(p, "NOTIFICATION_SEND", "notification", id.toString(), "disease_surveillance", "FACILITY_NOT_VERIFIED");
            return notification(p, id, fac);
        }
        // An urgent notification is never held back by a queue: a person who delivers it stops the automatic sending. Not while an attempt is on its way.
        if ("SENDING".equals(queued)) throw new FoundationExceptions.Conflict("NOTIFICATION_BEING_SENT");
        if (Set.of("QUEUED", "RETRY").contains(Objects.toString(queued, ""))) delivery.cancel(p, id, "DELIVERED_BY_HAND");
        db.update("insert into notification_event(tenant_id,notification_id,state,route,actor) values (?,?,'SENT',?,?)", p.scope().tenantId(), id, route, p.actor());
        audit.record(p, "NOTIFICATION_SEND", "notification", id.toString(), "disease_surveillance", "SENT_" + route, String.valueOf(n.version()));
        if (!n.facilityEligible()) audit.record(p, "NOTIFICATION_SEND", "notification", id.toString(), "disease_surveillance", "FACILITY_NOT_VERIFIED", String.valueOf(n.version()));
        return notification(p, id, fac);
    }

    @Transactional
    public NotificationView acknowledge(Principal p, UUID id, String receiptRef) {
        UUID[] fac = scope(p, "NOTIFICATION_ACKNOWLEDGE", RECEIPT);
        Check.match(receiptRef, Check.REF, "receiptRef");
        delivery.lock(p.scope().tenantId(), id);
        NotificationView n = notification(p, id, fac);
        if (n.state().equals("ACKNOWLEDGED")) { if (receiptRef.equals(n.receiptRef())) return n; throw new FoundationExceptions.Conflict("RECEIPT_ALREADY_RECORDED"); }
        if (!Set.of("SENT", "ESCALATED").contains(n.state())) throw new FoundationExceptions.Conflict("INVALID_STATE_" + n.state());
        db.update("insert into notification_event(tenant_id,notification_id,state,receipt_ref,actor) values (?,?,'ACKNOWLEDGED',?,?)", p.scope().tenantId(), id, receiptRef, p.actor());
        audit.record(p, "NOTIFICATION_ACKNOWLEDGE", "notification", id.toString(), "disease_surveillance", "ACKNOWLEDGED", String.valueOf(n.version()));
        corrections.sendAutomatically(p, id);
        return notification(p, id, fac);
    }

    @Transactional
    public NotificationView escalate(Principal p, UUID id, String reasonCode) {
        UUID[] fac = scope(p, "NOTIFICATION_ESCALATE", RECEIPT);
        Check.match(reasonCode, Check.CODE, "reasonCode");
        delivery.lock(p.scope().tenantId(), id);
        NotificationView n = notification(p, id, fac);
        if (n.state().equals("ESCALATED")) return n;
        if (!n.state().equals("SENT")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + n.state());
        if (!n.overdue()) throw gate.reject(p, "NOTIFICATION_ESCALATE", "notification", id.toString(), "disease_surveillance", "NOT_OVERDUE");
        db.update("insert into notification_event(tenant_id,notification_id,state,reason_code,actor) values (?,?,'ESCALATED',?,?)", p.scope().tenantId(), id, reasonCode, p.actor());
        audit.record(p, "NOTIFICATION_ESCALATE", "notification", id.toString(), "disease_surveillance", "ESCALATED", String.valueOf(n.version()));
        return notification(p, id, fac);
    }

    @Transactional(readOnly = true)
    public List<NotificationView> notifications(Principal p) { return notificationsPage(p, null, null).items(); }

    @Transactional(readOnly = true)
    public Keyset.Page<NotificationView> notificationsPage(Principal p, String cursor, Integer limit) { return notificationsPage(p, ListFilter.NONE, cursor, limit); }

    /** Notifications narrowed by the period they were prepared in, state (OVERDUE finds those past their deadline without a receipt) and recipient text. */
    @Transactional(readOnly = true)
    public Keyset.Page<NotificationView> notificationsPage(Principal p, ListFilter filter, String cursor, Integer limit) {
        UUID[] fac = scope(p, "NOTIFICATION_LIST", READ);
        java.util.function.BiFunction<String, Integer, Keyset.Page<NotificationView>> raw = (c, n) -> {
            int size = Keyset.size(n);
            List<Object> binds = new ArrayList<>(Arrays.asList(p.scope().tenantId(), fac, fac));
            binds.addAll(Arrays.asList(filter.periodBinds()));
            return Keyset.page(db.query(N_SELECT + "where n.tenant_id=?" + IN_SCOPE + ListFilter.period("n.created_at") + "and " + Keyset.seek("n.created_at", "n.notification_id") + Keyset.order("n.created_at", "n.notification_id") + "limit ?",
                Keyset.keyed(N_MAP, "created_at", "notification_id"), Keyset.binds(Keyset.after(c), size, binds.toArray())), size);
        };
        return filter.scans() ? Keyset.filled(cursor, limit, raw, v -> filter.keep(listStatus(filter.status(), v), v.recipientRef())) : raw.apply(cursor, limit);
    }
    /** OVERDUE, WAITING_TO_SEND and NOT_DELIVERED are asked for like a state but cut across the states. */
    private static String listStatus(String asked, NotificationView v) {
        String d = v.delivery() == null ? "" : v.delivery().state();
        boolean hit = switch (Objects.toString(asked, "")) {
            case "OVERDUE" -> v.overdue();
            case "WAITING_TO_SEND" -> Set.of("QUEUED", "SENDING", "RETRY", "HELD").contains(d) && !Set.of("ACKNOWLEDGED", "WITHDRAWN").contains(v.state());
            case "NOT_DELIVERED" -> Set.of("REFUSED", "FAILED").contains(d) && !Set.of("ACKNOWLEDGED", "WITHDRAWN").contains(v.state());
            default -> false;
        };
        return hit ? asked : v.state();
    }
    @Transactional(readOnly = true)
    public NotificationView notificationDetail(Principal p, UUID id) { return notification(p, id, scope(p, "NOTIFICATION_READ", READ)); }
    private NotificationView notification(Principal p, UUID id, UUID[] fac) {
        var rows = db.query(N_SELECT + "where n.tenant_id=? and n.notification_id=?" + IN_SCOPE, N_MAP, p.scope().tenantId(), id, fac, fac);
        if (rows.isEmpty()) {
            if (fac != null && !db.query(N_SELECT + "where n.tenant_id=? and n.notification_id=?", N_MAP, p.scope().tenantId(), id).isEmpty()) throw gate.outOfScope(p, "NOTIFICATION_ACCESS", "notification", id.toString(), "disease_surveillance");
            throw new FoundationExceptions.Missing();
        }
        return rows.getFirst();
    }

    /** One scoped snapshot for both reports. Retracted signals and withdrawn notifications are excluded everywhere. */
    @Transactional(readOnly = true)
    public Report report(Principal p) { return report(p, ListFilter.NONE); }

    /** The same figures for signals whose event, and notifications whose preparation, falls in the period. */
    @Transactional(readOnly = true)
    public Report report(Principal p, ListFilter period) { return reportFor(p, scope(p, "SURVEILLANCE_REPORT", READ), period); }

    /** The same figures over exactly these facilities, for roll-up dashboards that enforce their own area authorisation. Missing facilities never widen the scope: an empty set reads nothing. */
    @Transactional(readOnly = true)
    public Report reportForFacilities(Principal p, Set<UUID> facilities) { return reportFor(p, arr(facilities == null ? Set.of() : facilities), ListFilter.NONE); }

    /** When surveillance data last arrived for exactly these facilities (null when none ever did, which is not the same as no cases). */
    @Transactional(readOnly = true)
    public Instant watermarkForFacilities(Principal p, Set<UUID> facilities) {
        java.sql.Timestamp t = db.queryForObject("select max(e.occurred_at) from case_signal_event e join case_signal s on s.tenant_id=e.tenant_id and s.signal_id=e.signal_id where e.tenant_id=? and s.facility_id = any(?::uuid[])",
            java.sql.Timestamp.class, p.scope().tenantId(), arr(facilities == null ? Set.of() : facilities));
        return t == null ? null : t.toInstant();
    }

    /** The same figures for in-process composition by other modules (government reporting, performance, dashboard). The caller enforces its own authorisation. */
    @Transactional(readOnly = true)
    public Report reportFor(Principal p) { return reportFor(p, null, ListFilter.NONE); }
    private Report reportFor(Principal p, UUID[] fac, ListFilter period) {
        // One statement per table: the figures must not cost more round trips when there are more cases.
        List<Object> binds = new ArrayList<>(Arrays.asList(p.scope().tenantId(), fac, fac));
        binds.addAll(Arrays.asList(period.periodBinds()));
        Object[] args = binds.toArray();
        Object[] s = db.queryForObject("select count(*) filter (where st='CANDIDATE'),count(*) filter (where st='QUARANTINED'),count(*) filter (where st='CLASSIFIED'),"
            + "floor(avg(trunc(floor(extract(epoch from (ingested_at-event_time)))/60)) filter (where st<>'RETRACTED')+0.5)::bigint from (select s.ingested_at,s.event_time," + SIG_STATE + " as st from case_signal s where s.tenant_id=?" + IN_SCOPE + ListFilter.period("s.event_time") + ") x",
            (rs, i) -> new Object[] { rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getObject(4) }, args);
        // Overdue includes a draft that was never sent.
        return db.queryForObject("select count(*) filter (where st='ACKNOWLEDGED' and ack<=deadline),count(*) filter (where st='SENT' and not late),count(*) filter (where late),count(*) filter (where st='ESCALATED')"
            + " from (select y.*,(st not in ('ACKNOWLEDGED','WITHDRAWN') and deadline<clock_timestamp()) as late from (select n.deadline," + N_STATE + " as st," + N_ACKNOWLEDGED + " as ack"
            + " from notification n join case_signal s on s.tenant_id=n.tenant_id and s.signal_id=n.signal_id where n.tenant_id=?" + IN_SCOPE + ListFilter.period("n.created_at") + ") y) x",
            (rs, i) -> new Report((Long) s[0], (Long) s[1], (Long) s[2], (Long) s[3], rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4)), args);
    }

    /**
     * Classified signals, and their notifications acknowledged on time or overdue, by the month of the event and the reporting facility (from and to inclusive).
     * For in-process composition; the caller enforces its own authorisation and disclosure control.
     */
    @Transactional(readOnly = true)
    public List<PeriodCount> monthly(Principal p, java.time.YearMonth from, java.time.YearMonth to) {
        com.opeshealth.medisentria.DatabaseScope.bind(db, p.scope());
        String month = "to_char(s.event_time at time zone current_setting('TimeZone'),'YYYY-MM')", range = " s.tenant_id=? and s.event_time>=? and s.event_time<? ";
        Object[] args = { p.scope().tenantId(), PeriodCount.start(from), PeriodCount.start(to.plusMonths(1)) };
        List<PeriodCount> out = new ArrayList<>(db.query("select " + month + ",s.facility_id,count(*) from case_signal s where" + range + "and " + SIG_STATE + "='CLASSIFIED' group by 1,2",
            (rs, i) -> new PeriodCount("SURVEILLANCE_SIGNALS_CLASSIFIED", java.time.YearMonth.parse(rs.getString(1)), rs.getObject(2, UUID.class), rs.getLong(3)), args));
        db.query("select m,facility_id,count(*) filter (where st='ACKNOWLEDGED' and ack<=deadline),count(*) filter (where st not in ('ACKNOWLEDGED','WITHDRAWN') and deadline<now()) from (select " + month + " as m,s.facility_id,n.deadline," + N_STATE + " as st,"
            + N_ACKNOWLEDGED + " as ack"
            + " from notification n join case_signal s on s.tenant_id=n.tenant_id and s.signal_id=n.signal_id where" + range + ") x group by 1,2", rs -> {
                java.time.YearMonth m = java.time.YearMonth.parse(rs.getString(1)); UUID f = rs.getObject(2, UUID.class);
                out.add(new PeriodCount("SURVEILLANCE_NOTIFICATIONS_ON_TIME", m, f, rs.getLong(3)));
                out.add(new PeriodCount("SURVEILLANCE_NOTIFICATIONS_OVERDUE", m, f, rs.getLong(4)));
            }, args);
        return out;
    }

    /** Facilities that ever sent a case signal, so an area that never reported is told apart from one that reported nothing. */
    @Transactional(readOnly = true)
    public Set<UUID> reportingFacilities(Principal p) {
        com.opeshealth.medisentria.DatabaseScope.bind(db, p.scope());
        return new HashSet<>(db.queryForList("select distinct facility_id from case_signal where tenant_id=?", UUID.class, p.scope().tenantId()));
    }
}

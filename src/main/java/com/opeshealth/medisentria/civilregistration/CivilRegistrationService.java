package com.opeshealth.medisentria.civilregistration;

import com.opeshealth.medisentria.foundation.settings.Settings;
import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import com.opeshealth.medisentria.reporting.Disclosure;
import com.opeshealth.medisentria.surveillance.MortalityRules;
import com.opeshealth.medisentria.surveillance.MortalityService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Date;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * MS-25 civil registration integration: an adapter to the national civil registration authority, not a registry. Invariants: (1) a notice is a notification, never an official registration: its state
 * is NOTIFIED-level (SENT) until an inbound receipt from the authority carries a registration reference, and no command here can create or edit a registration reference (so there is no parallel
 * registry authority); (2) the notice is prepared by one person and validated by a different one before it can be sent; (3) a death notice needs a death that MS-24 holds as established (a death
 * outcome with a certified cause) and carries the same opaque person link, so identity stays with the national MPI/OHN and nothing is matched by name or guessed (the Fellegi-Sunter matcher is
 * deliberately not used: receipts are matched only by the notice reference this system issued); (4) a correction is a new notice naming the one it corrects, never an edit; (5) a receipt that matches
 * no notice, names a different event, or contradicts what is recorded is kept as UNMATCHED or CONFLICT for people to resolve, and changes nothing; (6) the report gives pending and rejected notices
 * and the registered-versus-reported death completeness as aggregates with small-cell suppression, and a figure that cannot be computed is null, never zero.
 * Gaps: transport is the labelled TEST transport only; quarantined receipts have no resolution command yet; no live contract with a national registry exists.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class CivilRegistrationService {
    static final String PURPOSE_NAME = "civil_registration";
    static final Set<String> PURPOSE = Set.of(PURPOSE_NAME);
    static final String CONTRACT = "civil-notice-v1";
    public static final Gate.Requirement PREPARE = Gate.Requirement.of(Set.of("civil_liaison", "civil_registry_officer"), PURPOSE, false);
    public static final Gate.Requirement VALIDATE = Gate.Requirement.of(Set.of("registry_steward"), PURPOSE, false);
    public static final Gate.Requirement SEND = Gate.Requirement.of(Set.of("civil_liaison", "civil_registry_officer"), PURPOSE, false);
    public static final Gate.Requirement RECEIVE = Gate.Requirement.of(Set.of("civil_liaison", "civil_registry_officer"), PURPOSE, false);
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("civil_liaison", "civil_registry_officer", "registry_steward"), PURPOSE, false);

    public record EventView(String state, String ref, String actor, Instant at) {}
    public record ReceiptView(UUID receiptId, String noticeRef, String outcome, String registrationReference, String reasonCode, String eventType, LocalDate eventDate, String registryPersonLink,
        String matchStatus, String matchReason, UUID noticeId, String noticeState, Instant receivedAt) {}
    /** officialRegistration is true only when an inbound receipt from the authority recorded a registration reference; until then the notice is only a notification. */
    public record NoticeView(UUID noticeId, String noticeRef, String eventType, LocalDate eventDate, String personLink, UUID mortalityRecordId, String evidenceRef, String recipientRef, UUID correctsNoticeId,
        UUID supersededBy, String preparedBy, String validatedBy, String issuerRef, String state, boolean officialRegistration, String registrationReference, String rejectionReason, int attempts,
        List<EventView> events, List<ReceiptView> receipts, Instant createdAt) {}
    public record Summary(UUID noticeId, String noticeRef, String eventType, LocalDate eventDate, String state, boolean superseded, Instant createdAt) {}
    public record ReasonRow(String reasonCode, Long notices, boolean suppressed) {}
    public record Report(String definitionVersion, Instant sourceWatermark, String freshness, long prepared, long validated, long sendFailed, long pendingRegistration, long registered, long rejected,
        Long oldestPendingSeconds, List<ReasonRow> rejectedByReason, long unmatchedReceipts, long conflictingReceipts, List<Disclosure.Figure> deathCompleteness, Double registeredCompletenessPercent) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    private final List<CivilRegistryTransport> transports;
    public CivilRegistrationService(JdbcTemplate db, Gate gate, AuditService audit, List<CivilRegistryTransport> transports) { this.db = db; this.gate = gate; this.audit = audit; this.transports = transports; }

    private record Death(String patientLink, String outcome, Instant eventTime, boolean certified) {}
    private Death death(UUID t, UUID recordId) {
        var r = db.query("select r.patient_link,(select o.outcome from mort_outcome o where o.tenant_id=r.tenant_id and o.record_id=r.record_id order by o.seq desc limit 1),"
            + "(select o.event_time from mort_outcome o where o.tenant_id=r.tenant_id and o.record_id=r.record_id order by o.seq desc limit 1),"
            + "exists(select 1 from mort_certificate c where c.tenant_id=r.tenant_id and c.record_id=r.record_id) from mort_record r where r.tenant_id=? and r.record_id=?",
            (rs, n) -> new Death(rs.getString(1), rs.getString(2), rs.getTimestamp(3).toInstant(), rs.getBoolean(4)), t, recordId);
        if (r.isEmpty()) throw new FoundationExceptions.Missing();
        return r.getFirst();
    }

    private NoticeView view(Principal p, UUID id) {
        UUID t = p.scope().tenantId();
        var head = db.query("select notice_ref,event_type,event_date,person_link,mortality_record_id,evidence_ref,recipient_ref,corrects_notice_id,prepared_by,created_at,"
            + "(select c.notice_id from civil_notice c where c.tenant_id=n.tenant_id and c.corrects_notice_id=n.notice_id limit 1) from civil_notice n where n.tenant_id=? and n.notice_id=?",
            (rs, i) -> new Object[] { rs.getString(1), rs.getString(2), rs.getDate(3).toLocalDate(), rs.getString(4), rs.getObject(5, UUID.class), rs.getString(6), rs.getString(7), rs.getObject(8, UUID.class), rs.getString(9),
                rs.getTimestamp(10).toInstant(), rs.getObject(11, UUID.class) }, t, id);
        if (head.isEmpty()) throw new FoundationExceptions.Missing();
        Object[] h = head.getFirst();
        var events = db.query("select state,ref,actor,occurred_at from civil_notice_event where tenant_id=? and notice_id=? order by seq", (rs, i) -> new EventView(rs.getString(1), rs.getString(2), rs.getString(3), rs.getTimestamp(4).toInstant()), t, id);
        String state = events.isEmpty() ? "PREPARED" : events.getLast().state();
        EventView validated = events.stream().filter(e -> e.state().equals("VALIDATED")).findFirst().orElse(null);
        EventView registered = events.stream().filter(e -> e.state().equals("REGISTERED")).findFirst().orElse(null);
        EventView rejected = events.stream().filter(e -> e.state().equals("REJECTED")).findFirst().orElse(null);
        int attempts = db.queryForObject("select count(*) from civil_notice_attempt where tenant_id=? and notice_id=?", Integer.class, t, id);
        var receipts = db.query("select receipt_id,notice_ref,outcome,registration_reference,reason_code,event_type,event_date,registry_person_link,match_status,match_reason,notice_id,received_at from civil_receipt where tenant_id=? and notice_id=? order by seq",
            (rs, i) -> new ReceiptView(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getDate(7).toLocalDate(), rs.getString(8), rs.getString(9), rs.getString(10), rs.getObject(11, UUID.class), null, rs.getTimestamp(12).toInstant()), t, id)
            .stream().map(r -> new ReceiptView(r.receiptId(), r.noticeRef(), r.outcome(), r.registrationReference(), r.reasonCode(), r.eventType(), r.eventDate(), r.registryPersonLink(), r.matchStatus(), r.matchReason(), r.noticeId(), state, r.receivedAt())).toList();
        return new NoticeView(id, (String) h[0], (String) h[1], (LocalDate) h[2], (String) h[3], (UUID) h[4], (String) h[5], (String) h[6], (UUID) h[7], (UUID) h[10], (String) h[8], validated == null ? null : validated.actor(),
            validated == null ? null : validated.ref(), state, registered != null, registered == null ? null : registered.ref(), rejected == null ? null : rejected.ref(), attempts, events, receipts, (Instant) h[9]);
    }

    private static String sha256(String s) {
        try { return java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8))); }
        catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    // ------------------------------------------------------------------ commands
    /** Prepares a birth or death notification. A death notice must rest on a death MS-24 holds as established, with the same opaque person link and the date of that death. */
    @Transactional
    public NoticeView prepare(Principal p, UUID noticeId, String noticeRef, String eventType, LocalDate eventDate, String personLink, UUID mortalityRecordId, String evidenceRef, String recipientRef, UUID correctsNoticeId) {
        return prepare(p, noticeId, noticeRef, eventType, eventDate, personLink, mortalityRecordId, evidenceRef, recipientRef, correctsNoticeId, null);
    }

    /** As above, naming the activated facility that prepares the notice (required when the caller's access is facility-scoped). */
    @Transactional
    public NoticeView prepare(Principal p, UUID noticeId, String noticeRef, String eventType, LocalDate eventDate, String personLink, UUID mortalityRecordId, String evidenceRef, String recipientRef, UUID correctsNoticeId, UUID facilityRef) {
        Set<UUID> scope = gate.requireScoped(p, "CIVIL_PREPARE", PREPARE);
        Check.required(noticeId, "noticeId"); Check.match(noticeRef, Check.CODE, "noticeRef"); Check.in(eventType, Set.of("BIRTH", "DEATH"), "eventType"); Check.required(eventDate, "eventDate");
        Check.match(personLink, Check.OPAQUE, "personLink"); Check.match(evidenceRef, Check.REF, "evidenceRef"); Check.match(recipientRef, Check.REF, "recipientRef");
        if (eventType.equals("DEATH") != (mortalityRecordId != null)) throw new IllegalArgumentException("Invalid mortalityRecordId");
        UUID t = p.scope().tenantId();
        var prior = db.query("select notice_ref,event_type,event_date,person_link,mortality_record_id,evidence_ref,recipient_ref,corrects_notice_id,facility_ref from civil_notice where tenant_id=? and notice_id=?",
            (rs, i) -> new Object[] { rs.getString(1), rs.getString(2), rs.getDate(3).toLocalDate(), rs.getString(4), rs.getObject(5, UUID.class), rs.getString(6), rs.getString(7), rs.getObject(8, UUID.class), rs.getObject(9, UUID.class) }, t, noticeId);
        if (!prior.isEmpty()) {
            // A replay is authorised against the stored notice's facility first: a caller whose scope no longer covers it must not read it back this way.
            if (scope != null) inScope(p, scope, noticeId);
            Object[] o = prior.getFirst();
            if (o[0].equals(noticeRef) && o[1].equals(eventType) && o[2].equals(eventDate) && o[3].equals(personLink) && Objects.equals(o[4], mortalityRecordId) && o[5].equals(evidenceRef) && o[6].equals(recipientRef) && Objects.equals(o[7], correctsNoticeId)
                && Objects.equals(o[8], facilityRef)) return view(p, noticeId);
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        if (!db.queryForList("select 1 from civil_notice where tenant_id=? and notice_ref=?", Integer.class, t, noticeRef).isEmpty()) throw new FoundationExceptions.Conflict("NOTICE_REF_EXISTS");
        if (scope != null && (facilityRef == null || !scope.contains(facilityRef))) throw gate.reject(p, "CIVIL_PREPARE", "civil_notice", noticeId.toString(), PURPOSE_NAME, "FACILITY_OUT_OF_SCOPE");
        if (facilityRef != null && !com.opeshealth.medisentria.foundation.facility.FacilityEligibility.eligible(db, t, facilityRef))
            throw gate.reject(p, "CIVIL_PREPARE", "civil_notice", noticeId.toString(), PURPOSE_NAME, "FACILITY_NOT_ACTIVE");
        if (eventDate.isAfter(LocalDate.now().plusDays(1))) throw gate.reject(p, "CIVIL_PREPARE", "civil_notice", noticeId.toString(), PURPOSE_NAME, "EVENT_IN_FUTURE");
        if (mortalityRecordId != null) {
            Death d = death(t, mortalityRecordId);
            if (!"DIED".equals(d.outcome())) throw gate.reject(p, "CIVIL_PREPARE", "civil_notice", noticeId.toString(), PURPOSE_NAME, "DEATH_NOT_ESTABLISHED");
            if (!d.certified()) throw gate.reject(p, "CIVIL_PREPARE", "civil_notice", noticeId.toString(), PURPOSE_NAME, "DEATH_NOT_CERTIFIED");
            if (!d.patientLink().equals(personLink)) throw gate.reject(p, "CIVIL_PREPARE", "civil_notice", noticeId.toString(), PURPOSE_NAME, "PERSON_LINK_MISMATCH");
            if (!d.eventTime().atZone(java.time.ZoneId.systemDefault()).toLocalDate().equals(eventDate)) throw gate.reject(p, "CIVIL_PREPARE", "civil_notice", noticeId.toString(), PURPOSE_NAME, "EVENT_DATE_MISMATCH");
        }
        if (correctsNoticeId != null) {
            if (scope != null) inScope(p, scope, correctsNoticeId);
            NoticeView old = view(p, correctsNoticeId);
            if (old.supersededBy() != null) throw new FoundationExceptions.Conflict("STALE_CORRECTION");
            if (!old.eventType().equals(eventType) || !old.personLink().equals(personLink)) throw gate.reject(p, "CIVIL_PREPARE", "civil_notice", noticeId.toString(), PURPOSE_NAME, "CORRECTION_MISMATCH");
        } else {
            var live = db.queryForList("select n.notice_id from civil_notice n where n.tenant_id=? and n.event_type=? and n.person_link=? and not exists(select 1 from civil_notice c where c.tenant_id=n.tenant_id and c.corrects_notice_id=n.notice_id)", UUID.class, t, eventType, personLink);
            for (UUID other : live) if (!"REJECTED".equals(view(p, other).state())) throw gate.reject(p, "CIVIL_PREPARE", "civil_notice", noticeId.toString(), PURPOSE_NAME, "NOTICE_ALREADY_EXISTS");
        }
        db.update("insert into civil_notice(tenant_id,notice_id,notice_ref,event_type,event_date,person_link,mortality_record_id,evidence_ref,recipient_ref,corrects_notice_id,prepared_by,facility_ref) values (?,?,?,?,?,?,?,?,?,?,?,?)",
            t, noticeId, noticeRef, eventType, Date.valueOf(eventDate), personLink, mortalityRecordId, evidenceRef, recipientRef, correctsNoticeId, p.actor(), facilityRef);
        audit.record(p, "CIVIL_PREPARE", "civil_notice", noticeId.toString(), PURPOSE_NAME, "PREPARED");
        return view(p, noticeId);
    }

    /** Validates the issuer and the evidence. The person who prepared the notice can never validate it. */
    @Transactional
    public NoticeView validate(Principal p, UUID noticeId, String issuerRef) {
        gate.require(p, "CIVIL_VALIDATE", VALIDATE);
        Check.match(issuerRef, Check.REF, "issuerRef");
        NoticeView n = view(p, noticeId);
        if (n.validatedBy() != null) { if (n.issuerRef().equals(issuerRef)) return n; throw new FoundationExceptions.Conflict("ALREADY_VALIDATED"); }
        if (p.actor().equals(n.preparedBy())) throw gate.reject(p, "CIVIL_VALIDATE", "civil_notice", noticeId.toString(), PURPOSE_NAME, "VALIDATOR_IS_PREPARER");
        if (n.supersededBy() != null) throw gate.reject(p, "CIVIL_VALIDATE", "civil_notice", noticeId.toString(), PURPOSE_NAME, "NOTICE_SUPERSEDED");
        recheckDeath(p, n, "CIVIL_VALIDATE");
        db.update("insert into civil_notice_event(tenant_id,notice_id,state,ref,actor) values (?,?,'VALIDATED',?,?)", p.scope().tenantId(), noticeId, issuerRef, p.actor());
        audit.record(p, "CIVIL_VALIDATE", "civil_notice", noticeId.toString(), PURPOSE_NAME, "VALIDATED");
        return view(p, noticeId);
    }

    private void recheckDeath(Principal p, NoticeView n, String action) {
        if (n.mortalityRecordId() == null) return;
        Death d = death(p.scope().tenantId(), n.mortalityRecordId());
        if (!"DIED".equals(d.outcome())) throw gate.reject(p, action, "civil_notice", n.noticeId().toString(), PURPOSE_NAME, "DEATH_NO_LONGER_ESTABLISHED");
        // A corrected death date makes the prepared notice stale: it must be corrected, not validated or sent with the old date.
        if (!d.eventTime().atZone(java.time.ZoneId.systemDefault()).toLocalDate().equals(n.eventDate())) throw gate.reject(p, action, "civil_notice", n.noticeId().toString(), PURPOSE_NAME, "EVENT_DATE_MISMATCH");
    }

    /** Sends a validated notice through the transport. A success status only means the registry endpoint accepted it; the notice stays a notification until a receipt arrives. */
    @Transactional
    public NoticeView send(Principal p, UUID noticeId, UUID attemptId) {
        Set<UUID> scope = gate.requireScoped(p, "CIVIL_SEND", SEND);
        Check.required(attemptId, "attemptId");
        if (scope != null) inScope(p, scope, noticeId);
        UUID t = p.scope().tenantId();
        NoticeView n = view(p, noticeId);
        var prior = db.queryForList("select notice_id from civil_notice_attempt where tenant_id=? and attempt_id=?", UUID.class, t, attemptId);
        if (!prior.isEmpty()) { if (prior.getFirst().equals(noticeId)) return n; throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        if (Set.of("SENT", "REGISTERED", "REJECTED").contains(n.state())) return n;
        if (n.supersededBy() != null) throw gate.reject(p, "CIVIL_SEND", "civil_notice", noticeId.toString(), PURPOSE_NAME, "NOTICE_SUPERSEDED");
        if (n.validatedBy() == null) throw gate.reject(p, "CIVIL_SEND", "civil_notice", noticeId.toString(), PURPOSE_NAME, "VALIDATION_REQUIRED");
        recheckDeath(p, n, "CIVIL_SEND");
        var transport = transports.stream().filter(x -> x.supports(n.recipientRef())).findFirst().orElseThrow(() -> gate.reject(p, "CIVIL_SEND", "civil_notice", noticeId.toString(), PURPOSE_NAME, "UNKNOWN_RECIPIENT"));
        int status = transport.submit(n.recipientRef(), CONTRACT, n.noticeRef(), n.eventType(), n.eventDate().toString(), n.personLink(), n.evidenceRef());
        db.update("insert into civil_notice_attempt(tenant_id,attempt_id,notice_id,status,actor) values (?,?,?,?,?)", t, attemptId, noticeId, status, p.actor());
        boolean ok = status >= 200 && status < 300;
        db.update("insert into civil_notice_event(tenant_id,notice_id,state,ref,actor) values (?,?,?,?,?)", t, noticeId, ok ? "SENT" : "SEND_FAILED", "status:" + status, p.actor());
        audit.record(p, "CIVIL_SEND", "civil_notice", noticeId.toString(), PURPOSE_NAME, ok ? "SENT" : "SEND_FAILED");
        return view(p, noticeId);
    }

    /**
     * Inbound reconciliation of a registration receipt from the authority. Matched only by the notice reference this system issued. A receipt for no known notice is UNMATCHED, one that names
     * another event or contradicts the recorded outcome is CONFLICT; both are kept and change nothing. Only a MATCHED receipt for a SENT notice moves it to REGISTERED or REJECTED.
     */
    @Transactional
    public ReceiptView receive(Principal p, UUID receiptId, String noticeRef, String outcome, String registrationReference, String reasonCode, String eventType, LocalDate eventDate, String registryPersonLink) {
        gate.require(p, "CIVIL_RECEIVE", RECEIVE);
        Check.required(receiptId, "receiptId"); Check.match(noticeRef, Check.CODE, "noticeRef"); Check.in(outcome, Set.of("REGISTERED", "REJECTED"), "outcome"); Check.in(eventType, Set.of("BIRTH", "DEATH"), "eventType"); Check.required(eventDate, "eventDate");
        if (outcome.equals("REGISTERED")) { Check.match(registrationReference, Check.REF, "registrationReference"); if (registrationReference.length() > 120) throw new IllegalArgumentException("Invalid registrationReference"); if (reasonCode != null) throw new IllegalArgumentException("Invalid reasonCode"); }
        else { Check.match(reasonCode, Check.CODE, "reasonCode"); if (registrationReference != null) throw new IllegalArgumentException("Invalid registrationReference"); }
        if (registryPersonLink != null) Check.match(registryPersonLink, Check.OPAQUE, "registryPersonLink");
        UUID t = p.scope().tenantId();
        // Serialise receipts per notice reference so two receipts cannot both read SENT and both apply an outcome.
        db.queryForObject("select pg_advisory_xact_lock(hashtextextended(?,0))::text", String.class, "civil_receipt:" + t + ":" + noticeRef);
        String hash = sha256(String.join("|", noticeRef, outcome, String.valueOf(registrationReference), String.valueOf(reasonCode), eventType, eventDate.toString(), String.valueOf(registryPersonLink)));
        var prior = db.query("select payload_hash from civil_receipt where tenant_id=? and receipt_id=?", (rs, i) -> rs.getString(1), t, receiptId);
        if (!prior.isEmpty()) { if (prior.getFirst().equals(hash)) return receipt(t, receiptId); throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        var found = db.queryForList("select notice_id from civil_notice where tenant_id=? and notice_ref=?", UUID.class, t, noticeRef);
        String match, why = null; UUID noticeId = null; boolean apply = false;
        if (found.isEmpty()) { match = "UNMATCHED"; why = "NO_SUCH_NOTICE"; }
        else {
            noticeId = found.getFirst();
            NoticeView n = view(p, noticeId);
            if (!n.eventType().equals(eventType) || !n.eventDate().equals(eventDate)) { match = "CONFLICT"; why = "EVENT_MISMATCH"; }
            else if (n.state().equals("SENT")) { match = "MATCHED"; apply = true; }
            else if (n.state().equals("REGISTERED") || n.state().equals("REJECTED")) {
                boolean same = n.state().equals(outcome) && Objects.equals(outcome.equals("REGISTERED") ? n.registrationReference() : n.rejectionReason(), outcome.equals("REGISTERED") ? registrationReference : reasonCode);
                if (same) { match = "MATCHED"; why = "DUPLICATE_RECEIPT"; } else { match = "CONFLICT"; why = "RECEIPT_CONFLICTS_WITH_RECORDED"; }
            } else { match = "CONFLICT"; why = "NOTICE_NOT_SENT"; }
        }
        db.update("insert into civil_receipt(tenant_id,receipt_id,notice_ref,outcome,registration_reference,reason_code,event_type,event_date,registry_person_link,payload_hash,match_status,match_reason,notice_id,actor) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
            t, receiptId, noticeRef, outcome, registrationReference, reasonCode, eventType, Date.valueOf(eventDate), registryPersonLink, hash, match, why, noticeId, p.actor());
        if (apply) db.update("insert into civil_notice_event(tenant_id,notice_id,state,ref,receipt_id,actor) values (?,?,?,?,?,?)", t, noticeId, outcome, outcome.equals("REGISTERED") ? registrationReference : reasonCode, receiptId, p.actor());
        audit.record(p, "CIVIL_RECEIVE", "civil_receipt", receiptId.toString(), PURPOSE_NAME, match);
        return receipt(t, receiptId);
    }

    private ReceiptView receipt(UUID t, UUID id) {
        var r = db.query("select r.receipt_id,r.notice_ref,r.outcome,r.registration_reference,r.reason_code,r.event_type,r.event_date,r.registry_person_link,r.match_status,r.match_reason,r.notice_id,r.received_at,"
            + "(select e.state from civil_notice_event e where e.tenant_id=r.tenant_id and e.notice_id=r.notice_id order by e.seq desc limit 1) from civil_receipt r where r.tenant_id=? and r.receipt_id=?",
            (rs, i) -> new ReceiptView(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getDate(7).toLocalDate(), rs.getString(8), rs.getString(9), rs.getString(10),
                rs.getObject(11, UUID.class), rs.getObject(11) == null ? null : rs.getString(13) == null ? "PREPARED" : rs.getString(13), rs.getTimestamp(12).toInstant()), t, id);
        if (r.isEmpty()) throw new FoundationExceptions.Missing();
        return r.getFirst();
    }

    /** A facility-scoped caller may act on a notice only if it was prepared for one of their facilities; otherwise it is not found. */
    private void inScope(Principal p, Set<UUID> scope, UUID noticeId) {
        var f = db.query("select facility_ref from civil_notice where tenant_id=? and notice_id=?", (rs, i) -> rs.getObject(1, UUID.class), p.scope().tenantId(), noticeId);
        if (f.isEmpty()) throw new FoundationExceptions.Missing();
        if (f.getFirst() == null || !scope.contains(f.getFirst())) throw gate.outOfScope(p, "CIVIL_ACCESS", "civil_notice", noticeId.toString(), PURPOSE_NAME);
    }
    private static UUID[] facilityArray(Set<UUID> facilities) { return facilities == null ? null : facilities.toArray(UUID[]::new); }

    // ------------------------------------------------------------------ reads (identifiable: opening a notice and listing are audited)
    @Transactional
    public NoticeView detail(Principal p, UUID id) {
        Set<UUID> scope = gate.requireScoped(p, "CIVIL_VIEW", READ);
        if (scope != null) inScope(p, scope, id);
        NoticeView v = view(p, id);
        audit.record(p, "CIVIL_VIEW", "civil_notice", id.toString(), PURPOSE_NAME, "VIEWED");
        return v;
    }

    /** No person link in the list. */
    /** Every matching notice, read page by page; the web reads noticesPage. */
    @Transactional
    public List<Summary> notices(Principal p, String state) { return Keyset.all((c, n) -> noticesPage(p, state, c, n)); }

    @Transactional
    public Keyset.Page<Summary> noticesPage(Principal p, String state, String cursor, Integer limit) {
        UUID[] fac = facilityArray(gate.requireScoped(p, "CIVIL_LIST", READ));
        UUID t = p.scope().tenantId();
        // The facility and the derived state both run in SQL before the page cut: an older matching notice is never hidden behind newer non-matching ones.
        String st = state == null || state.isBlank() ? null : state;
        var pg = Keyset.ofIds(db, "civil_notice", "notice_id", "created_at", " and (?::uuid[] is null or facility_ref = any(?::uuid[])) and (?::text is null or coalesce((select e.state from civil_notice_event e where e.tenant_id=civil_notice.tenant_id and e.notice_id=civil_notice.notice_id order by e.seq desc limit 1),'PREPARED')=?)", t, new Object[] { fac, fac, st, st }, cursor, limit, id -> {
            NoticeView v = view(p, id);
            return new Summary(id, v.noticeRef(), v.eventType(), v.eventDate(), v.state(), v.supersededBy() != null, v.createdAt());
        });
        audit.record(p, "CIVIL_LIST", "civil_notice", "list", PURPOSE_NAME, "LISTED");
        return pg;
    }

    /** Receipts that did not match cleanly, for people to resolve. */
    @Transactional
    public List<ReceiptView> quarantined(Principal p) { return Keyset.all((c, n) -> quarantinedPage(p, c, n)); }

    private record Seq<T>(T item, long seq) {}

    @Transactional
    public Keyset.Page<ReceiptView> quarantinedPage(Principal p, String cursor, Integer limit) {
        gate.require(p, "CIVIL_RECEIPTS", READ);
        UUID t = p.scope().tenantId();
        Long after = Keyset.afterSeq(cursor);
        int size = Keyset.size(limit);
        var rows = db.query("select receipt_id, seq from civil_receipt where tenant_id=? and match_status<>'MATCHED' and (?::bigint is null or seq < ?) order by seq desc limit ?",
            (rs, n) -> new Seq<>(rs.getObject(1, UUID.class), rs.getLong(2)), t, after, after, size + 1);
        var pg = Keyset.seqPage(rows, size, Seq::seq);
        audit.record(p, "CIVIL_RECEIPTS", "civil_receipt", "list", PURPOSE_NAME, "LISTED");
        return new Keyset.Page<>(pg.items().stream().map(r -> receipt(t, r.item())).toList(), pg.nextCursor());
    }

    /** Registration gaps for exactly these facilities. Null means no data exists there (unknown, never zero). */
    public record FacilityFigures(Instant watermark, Long noticesPending, Long noticesRejected, Long deathsNotRegistered) {}

    /**
     * For roll-up dashboards that enforce their own authorisation; an empty set reads nothing. Notices count at the facility that prepared them (a notice with no facility is outside every
     * facility roll-up); a correction supersedes the notice it corrects. Deaths are the mortality records of the facility (the facility of the episode's linked case signal) whose current outcome is a death.
     */
    @Transactional(readOnly = true)
    public FacilityFigures figuresForFacilities(Principal p, Set<UUID> facilities) {
        com.opeshealth.medisentria.DatabaseScope.bind(db, p.scope());
        UUID t = p.scope().tenantId();
        UUID[] fac = (facilities == null ? Set.<UUID>of() : facilities).toArray(UUID[]::new);
        if (fac.length == 0) return new FacilityFigures(null, null, null, null);
        String state = "coalesce((select ev.state from civil_notice_event ev where ev.tenant_id=n.tenant_id and ev.notice_id=n.notice_id order by ev.seq desc limit 1),'PREPARED')";
        Object[] nt = db.queryForObject("select count(*) filter (where not sup and st in ('PREPARED','VALIDATED','SEND_FAILED','SENT')), count(*) filter (where not sup and st='REJECTED'), count(*), max(at) from ("
            + "select " + state + " st, exists(select 1 from civil_notice c where c.tenant_id=n.tenant_id and c.corrects_notice_id=n.notice_id) sup,"
            + " greatest(n.created_at,(select max(ev.occurred_at) from civil_notice_event ev where ev.tenant_id=n.tenant_id and ev.notice_id=n.notice_id)) at"
            + " from civil_notice n where n.tenant_id=? and n.facility_ref = any(?::uuid[])) x",
            (rs, i) -> new Object[] { rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getTimestamp(4) }, t, fac);
        Object[] dt = db.queryForObject("select count(*), count(*) filter (where not exists(select 1 from civil_notice n where n.tenant_id=r.tenant_id and n.mortality_record_id=r.record_id and " + state
            + "='REGISTERED' and not exists(select 1 from civil_notice c where c.tenant_id=n.tenant_id and c.corrects_notice_id=n.notice_id))), max(at) from ("
            + "select r.tenant_id, r.record_id, (select o.outcome from mort_outcome o where o.tenant_id=r.tenant_id and o.record_id=r.record_id order by o.seq desc limit 1) cur,"
            + " (select o.occurred_at from mort_outcome o where o.tenant_id=r.tenant_id and o.record_id=r.record_id order by o.seq desc limit 1) at"
            + " from mort_record r join disease_episode e on e.tenant_id=r.tenant_id and e.episode_id=r.episode_id where r.tenant_id=? and " + MortalityService.EPISODE_NEAR + " and " + MortalityService.EPISODE_FACILITY + " = any(?::uuid[])) r where cur='DIED'",
            (rs, i) -> new Object[] { rs.getLong(1), rs.getLong(2), rs.getTimestamp(3) }, t, t, fac, fac);
        long notices = (long) nt[2], deaths = (long) dt[0];
        if (notices == 0 && deaths == 0) return new FacilityFigures(null, null, null, null);
        java.sql.Timestamp a = (java.sql.Timestamp) nt[3], b = (java.sql.Timestamp) dt[2];
        java.sql.Timestamp mark = a == null ? b : b == null ? a : (a.after(b) ? a : b);
        return new FacilityFigures(mark == null ? null : mark.toInstant(), notices == 0 ? null : (Long) nt[0], notices == 0 ? null : (Long) nt[1], deaths == 0 ? null : (Long) dt[1]);
    }

    /** Pending and rejected notices, and registered-versus-reported death completeness as suppressed aggregates. */
    @Transactional
    public Report report(Principal p) {
        UUID[] fac = facilityArray(gate.requireScoped(p, "CIVIL_REPORT", READ));
        UUID t = p.scope().tenantId();
        long prepared = 0, validated = 0, failed = 0, pending = 0, registered = 0, rejected = 0;
        Instant oldest = null, watermark = null;
        Map<String, Long> reasons = new TreeMap<>();
        // Every notice with its latest step, in one pass. A corrected notice counts through the notice that replaced it.
        String notices = "with last as (select distinct on (notice_id) notice_id,state,occurred_at from civil_notice_event where tenant_id=? order by notice_id,seq desc), c as (select n.notice_id,n.created_at,n.mortality_record_id,coalesce(l.state,'PREPARED') as state,l.occurred_at,"
            + "exists(select 1 from civil_notice x where x.tenant_id=n.tenant_id and x.corrects_notice_id=n.notice_id) as superseded from civil_notice n left join last l on l.notice_id=n.notice_id where n.tenant_id=? and (?::uuid[] is null or n.facility_ref = any(?::uuid[]))) ";
        for (var g : db.query(notices + "select state,superseded,count(*),min(occurred_at),greatest(max(created_at),max(occurred_at)) from c group by 1,2",
                (rs, n) -> new Object[] { rs.getString(1), rs.getBoolean(2), rs.getLong(3), rs.getTimestamp(4), rs.getTimestamp(5).toInstant() }, t, t, fac, fac)) {
            Instant at = (Instant) g[4]; long n = (Long) g[2];
            if (watermark == null || at.isAfter(watermark)) watermark = at;
            if ((Boolean) g[1]) continue;
            switch ((String) g[0]) {
                case "PREPARED" -> prepared = n;
                case "VALIDATED" -> validated = n;
                case "SEND_FAILED" -> failed = n;
                case "SENT" -> { pending = n; oldest = ((java.sql.Timestamp) g[3]).toInstant(); }
                case "REGISTERED" -> registered = n;
                default -> rejected += n;
            }
        }
        db.query(notices + "select (select e.ref from civil_notice_event e where e.tenant_id=? and e.notice_id=c.notice_id and e.state='REJECTED' order by e.seq limit 1),count(*) from c where not superseded and state not in ('PREPARED','VALIDATED','SEND_FAILED','SENT','REGISTERED') group by 1",
            (org.springframework.jdbc.core.RowCallbackHandler) rs -> reasons.put(rs.getString(1), rs.getLong(2)), t, t, fac, fac, t);
        long reported = db.queryForObject("with o as (select distinct on (record_id) record_id,outcome from mort_outcome where tenant_id=? order by record_id,seq desc) select count(*) from mort_record r join o on o.record_id=r.record_id where r.tenant_id=? and o.outcome='DIED'", Long.class, t, t);
        // How far the latest notice of each established death has come.
        long[] deaths = db.queryForObject(notices + ", o as (select distinct on (record_id) record_id,outcome from mort_outcome where tenant_id=? order by record_id,seq desc), d as (select distinct on (c.mortality_record_id) c.mortality_record_id as record_id,c.state from c where not superseded and c.mortality_record_id is not null order by c.mortality_record_id,c.created_at desc)"
            + " select count(*) filter (where d.state in ('SENT','REGISTERED','REJECTED')),count(*) filter (where d.state='REGISTERED') from d join o on o.record_id=d.record_id join mort_record r on r.tenant_id=? and r.record_id=d.record_id where o.outcome='DIED'",
            (rs, n) -> new long[] { rs.getLong(1), rs.getLong(2) }, t, t, fac, fac, t, t);
        long notified = deaths[0], regd = deaths[1];
        Map<String, Long> raw = new LinkedHashMap<>();
        // Mortality records carry no facility, so death completeness is a tenant-wide figure: withheld (null, never zero) from a facility-scoped report.
        boolean noDenominator = reported == 0 || fac != null;
        raw.put("CIVIL_DEATHS_REPORTED", noDenominator ? null : reported); raw.put("CIVIL_DEATHS_NOTIFIED", noDenominator ? null : notified); raw.put("CIVIL_DEATHS_REGISTERED", noDenominator ? null : regd);
        int threshold = Settings.smallCountThreshold(db, t);
        List<Disclosure.Figure> figures = Disclosure.apply(raw, threshold);
        Disclosure.Figure rep = figures.get(0), reg = figures.get(2);
        Double pct = rep.value() == null || reg.value() == null || rep.value() == 0 ? null : Math.round(reg.value() * 1000.0 / rep.value()) / 10.0;
        List<ReasonRow> rows = new ArrayList<>();
        MortalityRules.suppress(reasons, threshold).forEach((k, v) -> rows.add(new ReasonRow(k, v, v == null)));
        long unmatched = db.queryForObject("select count(*) from civil_receipt where tenant_id=? and match_status='UNMATCHED'", Long.class, t);
        long conflicts = db.queryForObject("select count(*) from civil_receipt where tenant_id=? and match_status='CONFLICT'", Long.class, t);
        return new Report("civil-registration-report-1", watermark, Disclosure.freshness(watermark, Instant.now(), Settings.feedStaleAfter(db, t)), prepared, validated, failed, pending, registered, rejected,
            oldest == null ? null : Math.max(0, Duration.between(oldest, Instant.now()).toSeconds()), rows, unmatched, conflicts, figures, pct);
    }
}

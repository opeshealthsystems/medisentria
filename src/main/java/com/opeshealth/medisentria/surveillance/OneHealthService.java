package com.opeshealth.medisentria.surveillance;

import com.opeshealth.medisentria.foundation.settings.Settings;
import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import com.opeshealth.medisentria.reporting.Disclosure;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * MS-26 environmental and One Health surveillance (EnvironmentalSignal). Reuses the CORE-01 published geography (area must be a published DISTRICT or HEALTH_AREA unit: minimum
 * location precision), the MS-09 laboratory result store (HIGH confidence needs a received laboratory result), the MS-07 outbreak incident (cross-sector incident link) and the
 * reporting Disclosure rules. Invariants: (1) no automatic attribution to a human case: a signal has no case link and the view always reports humanCaseAttribution NONE;
 * (2) minimum location precision: region-level or unpublished areas are refused; (3) the capturer never validates their own signal; (4) referral, incident link and feedback need
 * a validated signal; (5) every step is an append-only event and replays are idempotent. Gap: authority feedback is recorded by the officer on the authority's behalf (no external
 * authority endpoint), and the OHN-56 incident link is the local outbreak incident only.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class OneHealthService {
    static final String PURPOSE_NAME = "one_health_surveillance";
    static final Set<String> PURPOSE = Set.of(PURPOSE_NAME);
    public static final Gate.Requirement CAPTURE = Gate.Requirement.of(Set.of("one_health_officer"), PURPOSE, false);
    public static final Gate.Requirement VALIDATE = Gate.Requirement.of(Set.of("one_health_officer", "incident_commander"), PURPOSE, false);
    public static final Gate.Requirement REFER = Gate.Requirement.of(Set.of("one_health_officer"), PURPOSE, false);
    public static final Gate.Requirement LINK = Gate.Requirement.of(Set.of("incident_commander"), PURPOSE, false);
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("one_health_officer", "incident_commander"), PURPOSE, false);
    public static final Gate.Requirement REPORT = Gate.Requirement.of(Set.of("one_health_officer", "incident_commander"), PURPOSE, false);

    public static final Set<String> SECTORS = Set.of("HUMAN", "ANIMAL", "PLANT", "ENVIRONMENT");
    public static final Set<String> CONFIDENCE = Set.of("LOW", "MEDIUM", "HIGH");
    public static final Set<String> AUTHORITIES = Set.of("ANIMAL_HEALTH", "ENVIRONMENT", "AGRICULTURE", "WILDLIFE", "HUMAN_HEALTH", "WATER");
    public static final Set<String> FEEDBACK = Set.of("CONFIRMED", "NOT_CONFIRMED", "ACTION_TAKEN", "NO_ACTION_NEEDED");
    public static final Set<String> STATUSES = Set.of("CAPTURED", "VALIDATED", "REJECTED", "REFERRED", "LINKED", "FEEDBACK_RECEIVED");
    public static final String DEFINITION_VERSION = "one-health-report-1";

    public record Validation(String decision, String confidence, String reasonCode, String actor, Instant at) {}
    /** dispatch: latest outcome of sending the referral to the authority through its contract transport (ACCEPTED, FAILED, UNAVAILABLE), or null if never sent. */
    public record Referral(UUID referralId, String authority, String authorityRef, String actor, Instant at, String dispatch, int dispatchAttempts) {}
    public record IncidentLink(UUID incidentId, String incidentRef, String actor, Instant at) {}
    public record Feedback(UUID feedbackId, UUID referralId, String outcome, String feedbackRef, String actor, Instant at) {}
    public record SignalView(UUID signalId, String signalRef, String sector, String sourceRef, String signalType, String areaCode, String areaName, String areaLevel, Instant observedAt,
        String claimedConfidence, String evidenceRef, UUID labResultId, String status, String humanCaseAttribution, Validation validation, List<Referral> referrals, List<IncidentLink> incidents,
        List<Feedback> feedback, String capturedBy, Instant createdAt) {}
    public record Row(String sector, String status, Long signals, boolean suppressed) {}
    public record Report(String definitionVersion, Instant sourceWatermark, String freshness, List<Disclosure.Figure> figures, List<Row> bySectorAndStatus) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    private final List<OneHealthAuthorityTransport> transports;
    private final OneHealthAlertService alerts;
    public static final String AUTHORITY_CONTRACT = "one-health-referral-v1";
    public OneHealthService(JdbcTemplate db, Gate gate, AuditService audit, List<OneHealthAuthorityTransport> transports, OneHealthAlertService alerts) { this.db = db; this.gate = gate; this.audit = audit; this.transports = transports; this.alerts = alerts; }

    private static boolean same(Instant a, Instant b) { return a.truncatedTo(ChronoUnit.MICROS).equals(b.truncatedTo(ChronoUnit.MICROS)); }
    private static Instant ts(java.sql.Timestamp t) { return t == null ? null : t.toInstant(); }

    /** SQL mirror of the status derived in {@link #view}; keep the two in step. */
    static final String STATUS_SQL = "case when not exists(select 1 from oh_validation x where x.tenant_id=s.tenant_id and x.signal_id=s.signal_id) then 'CAPTURED'"
        + " when exists(select 1 from oh_validation x where x.tenant_id=s.tenant_id and x.signal_id=s.signal_id and x.decision='REJECTED') then 'REJECTED'"
        + " when exists(select 1 from oh_feedback f join oh_referral r on r.tenant_id=f.tenant_id and r.referral_id=f.referral_id where r.tenant_id=s.tenant_id and r.signal_id=s.signal_id) then 'FEEDBACK_RECEIVED'"
        + " when exists(select 1 from oh_incident_link l where l.tenant_id=s.tenant_id and l.signal_id=s.signal_id) then 'LINKED'"
        + " when exists(select 1 from oh_referral r where r.tenant_id=s.tenant_id and r.signal_id=s.signal_id) then 'REFERRED' else 'VALIDATED' end";

    private SignalView view(UUID t, UUID id) {
        var r = db.query("select s.signal_ref,s.sector,s.source_ref,s.signal_type,s.area_code,u.name,s.area_level,s.observed_at,s.confidence,s.evidence_ref,s.lab_result_id,s.captured_by,s.created_at"
            + " from oh_signal s join geography_unit u on u.tenant_id=s.tenant_id and u.version_id=s.geography_version_id and u.code=s.area_code where s.tenant_id=? and s.signal_id=?", (rs, n) -> new Object[] {
                rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7), ts(rs.getTimestamp(8)), rs.getString(9), rs.getString(10),
                rs.getObject(11, UUID.class), rs.getString(12), ts(rs.getTimestamp(13)) }, t, id);
        if (r.isEmpty()) throw new FoundationExceptions.Missing();
        Object[] o = r.getFirst();
        var val = db.query("select decision,confidence,reason_code,actor,occurred_at from oh_validation where tenant_id=? and signal_id=?",
            (rs, n) -> new Validation(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), ts(rs.getTimestamp(5))), t, id);
        var refs = db.query("select r.referral_id,r.authority,r.authority_ref,r.actor,r.occurred_at,"
            + "(select d.outcome from oh_referral_dispatch d where d.tenant_id=r.tenant_id and d.referral_id=r.referral_id order by d.seq desc limit 1),"
            + "(select count(*) from oh_referral_dispatch d where d.tenant_id=r.tenant_id and d.referral_id=r.referral_id) from oh_referral r where r.tenant_id=? and r.signal_id=? order by r.seq",
            (rs, n) -> new Referral(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), ts(rs.getTimestamp(5)), rs.getString(6), rs.getInt(7)), t, id);
        var links = db.query("select l.incident_id,i.incident_ref,l.actor,l.occurred_at from oh_incident_link l join ob_incident i on i.tenant_id=l.tenant_id and i.incident_id=l.incident_id where l.tenant_id=? and l.signal_id=? order by l.seq",
            (rs, n) -> new IncidentLink(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), ts(rs.getTimestamp(4))), t, id);
        var fb = db.query("select f.feedback_id,f.referral_id,f.outcome,f.feedback_ref,f.actor,f.occurred_at from oh_feedback f join oh_referral r on r.tenant_id=f.tenant_id and r.referral_id=f.referral_id where f.tenant_id=? and r.signal_id=? order by f.seq",
            (rs, n) -> new Feedback(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getString(5), ts(rs.getTimestamp(6))), t, id);
        Validation v = val.isEmpty() ? null : val.getFirst();
        String status = v == null ? "CAPTURED" : v.decision().equals("REJECTED") ? "REJECTED" : !fb.isEmpty() ? "FEEDBACK_RECEIVED" : !links.isEmpty() ? "LINKED" : !refs.isEmpty() ? "REFERRED" : "VALIDATED";
        return new SignalView(id, (String) o[0], (String) o[1], (String) o[2], (String) o[3], (String) o[4], (String) o[5], (String) o[6], (Instant) o[7], (String) o[8], (String) o[9], (UUID) o[10],
            status, "NONE", v, refs, links, fb, (String) o[11], (Instant) o[12]);
    }

    private RuntimeException reject(Principal p, String action, UUID id, String reason) { return gate.reject(p, action, "oh_signal", id.toString(), PURPOSE_NAME, reason); }

    /**
     * Captures an approved human, animal, plant or environmental signal. The area must be a DISTRICT or HEALTH_AREA unit of a published geography version valid on the observation date; a lab
     * result, when given, must exist in this tenant. Nothing links the signal to a person or human case.
     */
    @Transactional
    public SignalView capture(Principal p, UUID signalId, String signalRef, String sector, String sourceRef, String signalType, String areaCode, Instant observedAt, String confidence, String evidenceRef, UUID labResultId) {
        String[] scope = areas(p, gate.requireScoped(p, "ONE_HEALTH_CAPTURE", CAPTURE));
        Check.required(signalId, "signalId"); Check.match(signalRef, Check.CODE, "signalRef"); Check.in(sector, SECTORS, "sector"); Check.match(sourceRef, Check.REF, "sourceRef");
        Check.match(signalType, Check.CODE, "signalType"); Check.match(areaCode, Check.CODE, "areaCode"); Check.required(observedAt, "observedAt"); Check.in(confidence, CONFIDENCE, "confidence");
        Check.match(evidenceRef, Check.REF, "evidenceRef");
        UUID t = p.scope().tenantId();
        var prior = db.query("select signal_ref,sector,source_ref,signal_type,area_code,observed_at,confidence,evidence_ref,lab_result_id from oh_signal where tenant_id=? and signal_id=?",
            (rs, n) -> new Object[] { rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getTimestamp(6).toInstant(), rs.getString(7), rs.getString(8), rs.getObject(9, UUID.class) }, t, signalId);
        if (!prior.isEmpty()) {
            // A replay must not reveal a signal outside the caller's current areas (a scope may have been narrowed since the first capture).
            if (scope != null && !Boolean.TRUE.equals(db.queryForObject("select exists(select 1 from oh_signal s where s.tenant_id=? and s.signal_id=? and " + IN_AREAS + ")", Boolean.class, t, signalId, scope, scope, scope, scope)))
                throw gate.outOfScope(p, "ONE_HEALTH_CAPTURE", "oh_signal", signalId.toString(), PURPOSE_NAME);
            Object[] o = prior.getFirst();
            if (o[0].equals(signalRef) && o[1].equals(sector) && o[2].equals(sourceRef) && o[3].equals(signalType) && o[4].equals(areaCode) && same((Instant) o[5], observedAt) && o[6].equals(confidence)
                && o[7].equals(evidenceRef) && Objects.equals(o[8], labResultId)) return view(t, signalId);
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        if (!db.queryForList("select 1 from oh_signal where tenant_id=? and signal_ref=?", Integer.class, t, signalRef).isEmpty()) throw new FoundationExceptions.Conflict("ONE_HEALTH_SIGNAL_REF_EXISTS");
        if (observedAt.isAfter(Instant.now().plusSeconds(300))) throw reject(p, "ONE_HEALTH_CAPTURE", signalId, "ONE_HEALTH_OBSERVED_IN_FUTURE");
        LocalDate day = observedAt.atZone(java.time.ZoneId.systemDefault()).toLocalDate();
        // Resolve the published version in force on the observation date first (same ordering as GeographyService.unitsAsOf), then look the unit up in it:
        // a code retired from the current version must not fall back to an older one.
        var version = db.query("select v.version_id from geography_version v where v.tenant_id=? and v.effective_from<=?"
            + " and exists(select 1 from geography_event e where e.tenant_id=v.tenant_id and e.version_id=v.version_id and e.state='PUBLISHED') order by v.effective_from desc, v.imported_at desc limit 1",
            (rs, n) -> rs.getObject(1, UUID.class), t, day);
        var area = version.isEmpty() ? List.<Object[]>of() : db.query("select u.version_id,u.level from geography_unit u where u.tenant_id=? and u.version_id=? and u.code=? and u.valid_from<=? and (u.valid_to is null or u.valid_to>?)",
            (rs, n) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2) }, t, version.getFirst(), areaCode, day, day);
        if (area.isEmpty()) throw reject(p, "ONE_HEALTH_CAPTURE", signalId, "ONE_HEALTH_AREA_NOT_PUBLISHED");
        String level = (String) area.getFirst()[1];
        if (!level.equals("DISTRICT") && !level.equals("HEALTH_AREA")) throw reject(p, "ONE_HEALTH_CAPTURE", signalId, "ONE_HEALTH_AREA_TOO_COARSE");
        if (scope != null && !Boolean.TRUE.equals(db.queryForObject("select exists(select 1 from geography_unit u where u.tenant_id=? and u.version_id=? and u.code=? and (u.code = any(?::text[]) or u.parent_code = any(?::text[])))",
            Boolean.class, t, area.getFirst()[0], areaCode, scope, scope))) throw reject(p, "ONE_HEALTH_CAPTURE", signalId, "AREA_OUT_OF_SCOPE");
        if (labResultId != null && db.queryForList("select 1 from lab_result where tenant_id=? and result_id=?", Integer.class, t, labResultId).isEmpty()) throw new FoundationExceptions.Missing();
        db.update("insert into oh_signal(tenant_id,signal_id,signal_ref,sector,source_ref,signal_type,geography_version_id,area_code,area_level,observed_at,confidence,evidence_ref,lab_result_id,captured_by) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
            t, signalId, signalRef, sector, sourceRef, signalType, area.getFirst()[0], areaCode, level, Timestamp.from(observedAt.truncatedTo(ChronoUnit.MICROS)), confidence, evidenceRef, labResultId, p.actor());
        audit.record(p, "ONE_HEALTH_CAPTURE", "oh_signal", signalId.toString(), PURPOSE_NAME, "CAPTURED");
        return view(t, signalId);
    }

    /** Validates or rejects the source and confidence, once, by someone other than the capturer. HIGH confidence needs a linked laboratory result. */
    @Transactional
    public SignalView validate(Principal p, UUID id, String decision, String confidence, String reasonCode) {
        gate.require(p, "ONE_HEALTH_VALIDATE", VALIDATE);
        Check.in(decision, Set.of("VALIDATED", "REJECTED"), "decision"); Check.match(reasonCode, Check.CODE, "reasonCode");
        if (decision.equals("VALIDATED")) Check.in(confidence, CONFIDENCE, "confidence"); else if (confidence != null) throw new IllegalArgumentException("Invalid confidence");
        UUID t = p.scope().tenantId();
        SignalView v = view(t, id);
        if (v.validation() != null) {
            Validation x = v.validation();
            if (x.decision().equals(decision) && Objects.equals(x.confidence(), confidence) && x.reasonCode().equals(reasonCode)) return v;
            throw new FoundationExceptions.Conflict("ONE_HEALTH_ALREADY_VALIDATED");
        }
        if (p.actor().equals(v.capturedBy())) throw reject(p, "ONE_HEALTH_VALIDATE", id, "ONE_HEALTH_VALIDATOR_IS_CAPTURER");
        if ("HIGH".equals(confidence) && v.labResultId() == null) throw reject(p, "ONE_HEALTH_VALIDATE", id, "ONE_HEALTH_HIGH_CONFIDENCE_NEEDS_LAB");
        db.update("insert into oh_validation(tenant_id,signal_id,decision,confidence,reason_code,actor) values (?,?,?,?,?,?)", t, id, decision, confidence, reasonCode, p.actor());
        audit.record(p, "ONE_HEALTH_VALIDATE", "oh_signal", id.toString(), PURPOSE_NAME, decision);
        if (decision.equals("VALIDATED")) alerts.onSignalValidated(p, id);
        return view(t, id);
    }

    private void requireValidated(Principal p, String action, SignalView v) {
        if (v.validation() == null || !v.validation().decision().equals("VALIDATED")) throw reject(p, action, v.signalId(), "ONE_HEALTH_VALIDATION_REQUIRED");
    }

    /** Refers a validated signal to a cross-sector authority (one referral per authority). */
    @Transactional
    public SignalView refer(Principal p, UUID id, UUID referralId, String authority, String authorityRef) {
        gate.require(p, "ONE_HEALTH_REFER", REFER);
        Check.required(referralId, "referralId"); Check.in(authority, AUTHORITIES, "authority"); Check.match(authorityRef, Check.REF, "authorityRef");
        UUID t = p.scope().tenantId();
        SignalView v = view(t, id);
        var prior = db.query("select signal_id,authority,authority_ref from oh_referral where tenant_id=? and referral_id=?", (rs, n) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3) }, t, referralId);
        if (!prior.isEmpty()) { Object[] o = prior.getFirst(); if (o[0].equals(id) && o[1].equals(authority) && o[2].equals(authorityRef)) return v; throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        requireValidated(p, "ONE_HEALTH_REFER", v);
        if (v.referrals().stream().anyMatch(r -> r.authority().equals(authority))) throw new FoundationExceptions.Conflict("ONE_HEALTH_ALREADY_REFERRED");
        db.update("insert into oh_referral(tenant_id,referral_id,signal_id,authority,authority_ref,actor) values (?,?,?,?,?,?)", t, referralId, id, authority, authorityRef, p.actor());
        audit.record(p, "ONE_HEALTH_REFER", "oh_signal", id.toString(), PURPOSE_NAME, "REFERRED");
        return view(t, id);
    }

    /**
     * Sends one referral to its authority through the secured contract transport for the authority reference. Each attempt is recorded (idempotent per attempt id);
     * an accepted referral is not sent again, and a failed or unavailable one may be retried. Only the referral, signal type, sector, area and evidence reference
     * leave the system. An authority without a configured contract route is refused, never silently dropped.
     */
    @Transactional
    public SignalView dispatch(Principal p, UUID id, UUID referralId, UUID attemptId) {
        String[] scope = areas(p, gate.requireScoped(p, "ONE_HEALTH_REFERRAL_DISPATCH", REFER));
        Check.required(referralId, "referralId"); Check.required(attemptId, "attemptId");
        UUID t = p.scope().tenantId();
        if (scope != null && !Boolean.TRUE.equals(db.queryForObject("select exists(select 1 from oh_signal s where s.tenant_id=? and s.signal_id=? and " + IN_AREAS + ")", Boolean.class, t, id, scope, scope, scope, scope)))
            throw new FoundationExceptions.Missing();
        // Serialise dispatches of one referral: the prior-attempt and accepted checks below are made while holding this lock, so two concurrent
        // attempts can never both reach the authority (a partial unique index also refuses a second ACCEPTED row).
        db.queryForList("select pg_advisory_xact_lock(hashtextextended(?, 0))", Object.class, "oh_referral_dispatch|" + t + "|" + referralId);
        SignalView v = view(t, id);
        Referral r = v.referrals().stream().filter(x -> x.referralId().equals(referralId)).findFirst().orElseThrow(FoundationExceptions.Missing::new);
        var prior = db.query("select referral_id from oh_referral_dispatch where tenant_id=? and attempt_id=?", (rs, n) -> rs.getObject(1, UUID.class), t, attemptId);
        if (!prior.isEmpty()) { if (prior.getFirst().equals(referralId)) return v; throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        if ("ACCEPTED".equals(r.dispatch())) throw new FoundationExceptions.Conflict("ONE_HEALTH_REFERRAL_ALREADY_SENT");
        OneHealthAuthorityTransport route = transports.stream().filter(x -> x.supports(r.authorityRef())).findFirst()
            .orElseThrow(() -> reject(p, "ONE_HEALTH_REFERRAL_DISPATCH", id, "ONE_HEALTH_AUTHORITY_ROUTE_NOT_CONFIGURED"));
        Integer status;
        try {
            status = route.send(r.authorityRef(), AUTHORITY_CONTRACT, r.authority(), referralId.toString(), v.signalType(), v.sector(), v.areaCode(),
                v.observedAt().atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString(), v.evidenceRef());
        } catch (RuntimeException e) { status = null; }
        String outcome = status == null || status == 503 ? "UNAVAILABLE" : status >= 200 && status < 300 ? "ACCEPTED" : "FAILED";
        db.update("insert into oh_referral_dispatch(tenant_id,attempt_id,referral_id,contract_version,http_status,outcome,actor) values (?,?,?,?,?,?,?)", t, attemptId, referralId, AUTHORITY_CONTRACT, status, outcome, p.actor());
        audit.record(p, "ONE_HEALTH_REFERRAL_DISPATCH", "oh_referral", referralId.toString(), PURPOSE_NAME, outcome);
        return view(t, id);
    }

    /** Links a validated signal to an outbreak incident. This is an incident link, never an attribution to a human case. */
    @Transactional
    public SignalView linkIncident(Principal p, UUID id, UUID incidentId) {
        gate.require(p, "ONE_HEALTH_LINK_INCIDENT", LINK);
        Check.required(incidentId, "incidentId");
        UUID t = p.scope().tenantId();
        SignalView v = view(t, id);
        if (v.incidents().stream().anyMatch(l -> l.incidentId().equals(incidentId))) return v;
        requireValidated(p, "ONE_HEALTH_LINK_INCIDENT", v);
        if (db.queryForList("select 1 from ob_incident where tenant_id=? and incident_id=?", Integer.class, t, incidentId).isEmpty()) throw new FoundationExceptions.Missing();
        db.update("insert into oh_incident_link(tenant_id,signal_id,incident_id,actor) values (?,?,?,?)", t, id, incidentId, p.actor());
        audit.record(p, "ONE_HEALTH_LINK_INCIDENT", "oh_signal", id.toString(), PURPOSE_NAME, "LINKED");
        return view(t, id);
    }

    /** Records the authority's feedback against one of this signal's referrals. */
    @Transactional
    public SignalView feedback(Principal p, UUID id, UUID feedbackId, UUID referralId, String outcome, String feedbackRef) {
        gate.require(p, "ONE_HEALTH_FEEDBACK", REFER);
        Check.required(feedbackId, "feedbackId"); Check.required(referralId, "referralId"); Check.in(outcome, FEEDBACK, "outcome"); Check.match(feedbackRef, Check.REF, "feedbackRef");
        UUID t = p.scope().tenantId();
        SignalView v = view(t, id);
        var prior = db.query("select referral_id,outcome,feedback_ref from oh_feedback where tenant_id=? and feedback_id=?", (rs, n) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3) }, t, feedbackId);
        if (!prior.isEmpty()) { Object[] o = prior.getFirst(); if (o[0].equals(referralId) && o[1].equals(outcome) && o[2].equals(feedbackRef)) return v; throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        if (v.referrals().stream().noneMatch(r -> r.referralId().equals(referralId))) throw reject(p, "ONE_HEALTH_FEEDBACK", id, "ONE_HEALTH_REFERRAL_REQUIRED");
        db.update("insert into oh_feedback(tenant_id,feedback_id,referral_id,outcome,feedback_ref,actor) values (?,?,?,?,?,?)", t, feedbackId, referralId, outcome, feedbackRef, p.actor());
        audit.record(p, "ONE_HEALTH_FEEDBACK", "oh_signal", id.toString(), PURPOSE_NAME, "FEEDBACK_RECEIVED");
        return view(t, id);
    }

    @Transactional
    public SignalView detail(Principal p, UUID id) {
        String[] scope = areas(p, gate.requireScoped(p, "ONE_HEALTH_VIEW", READ));
        if (scope != null && !Boolean.TRUE.equals(db.queryForObject("select exists(select 1 from oh_signal s where s.tenant_id=? and s.signal_id=? and " + IN_AREAS + ")", Boolean.class, p.scope().tenantId(), id, scope, scope, scope, scope)))
        {   // not found when it does not exist in this tenant; a scope violation (audited) only when it exists outside the caller's facility areas
            if (db.queryForList("select 1 from oh_signal where tenant_id=? and signal_id=?", Integer.class, p.scope().tenantId(), id).isEmpty()) throw new FoundationExceptions.Missing();
            throw gate.outOfScope(p, "ONE_HEALTH_VIEW", "oh_signal", id.toString(), PURPOSE_NAME);
        }
        SignalView v = view(p.scope().tenantId(), id);
        audit.record(p, "ONE_HEALTH_VIEW", "oh_signal", id.toString(), PURPOSE_NAME, "VIEWED");
        return v;
    }

    /** Signals in the tenant, newest first, optionally filtered by status, area and observation period. */
    @Transactional
    public List<SignalView> signals(Principal p, String status, String areaCode, Instant from, Instant to) { return Keyset.all((c, n) -> signalsPage(p, status, areaCode, from, to, c, n)); }

    @Transactional
    public Keyset.Page<SignalView> signalsPage(Principal p, String status, String areaCode, Instant from, Instant to, String cursor, Integer limit) {
        String[] scope = areas(p, gate.requireScoped(p, "ONE_HEALTH_LIST", READ));
        if (status != null) Check.in(status, STATUSES, "status");
        if (areaCode != null) Check.match(areaCode, Check.CODE, "areaCode");
        UUID t = p.scope().tenantId();
        // The status and area-scope predicates run in SQL before the page cut, so a filtered page is never emptied by newer signals of another status or area.
        var out = Keyset.ofIds(db, "oh_signal s", "s.signal_id", "s.created_at", " and " + IN_AREAS + " and (?::varchar is null or (" + STATUS_SQL + ")=?) and (?::varchar is null or s.area_code=?)"
            + " and (?::timestamptz is null or s.observed_at>=?) and (?::timestamptz is null or s.observed_at<?)", t,
            new Object[] { scope, scope, scope, scope, status, status, areaCode, areaCode, from == null ? null : Timestamp.from(from), from == null ? null : Timestamp.from(from), to == null ? null : Timestamp.from(to), to == null ? null : Timestamp.from(to) },
            cursor, limit, i -> view(t, i));
        audit.record(p, "ONE_HEALTH_LIST", "oh_signal", "*", PURPOSE_NAME, "LISTED");
        return out;
    }

    /** Cross-sector signals and investigations. Small counts are suppressed; with no signal at all the source is NO_DATA, never "no events". */
    @Transactional
    public Report report(Principal p, Instant from, Instant to) {
        String[] scope = areas(p, gate.requireScoped(p, "ONE_HEALTH_REPORT", REPORT));
        UUID t = p.scope().tenantId();
        // Counted by the database: the register can hold far more signals than may be read one by one. The stage is derived as in view().
        var have = db.queryForObject("select count(*),max(s.created_at) from oh_signal s where s.tenant_id=? and " + IN_AREAS, (rs, n) -> new Object[] { rs.getLong(1), rs.getTimestamp(2) }, t, scope, scope, scope, scope);
        Instant watermark = have[1] == null ? null : ts((java.sql.Timestamp) have[1]);
        boolean none = (Long) have[0] == 0;
        java.sql.Timestamp since = from == null ? null : java.sql.Timestamp.from(from), until = to == null ? null : java.sql.Timestamp.from(to);
        Map<String, Long> grid = new TreeMap<>();
        long[] n = new long[4]; // referrals, referrals with feedback, incident links, validated
        db.query("select sector,stage,count(*),sum(refs),sum(answered),sum(links),count(*) filter (where validated) from (select s.sector,"
            + "case when v.signal_id is null then 'CAPTURED' when v.decision='REJECTED' then 'REJECTED' when exists(select 1 from oh_feedback f join oh_referral r on r.tenant_id=f.tenant_id and r.referral_id=f.referral_id where r.tenant_id=s.tenant_id and r.signal_id=s.signal_id) then 'FEEDBACK_RECEIVED'"
            + " when exists(select 1 from oh_incident_link l where l.tenant_id=s.tenant_id and l.signal_id=s.signal_id) then 'LINKED' when exists(select 1 from oh_referral r where r.tenant_id=s.tenant_id and r.signal_id=s.signal_id) then 'REFERRED' else 'VALIDATED' end as stage,"
            + "v.decision='VALIDATED' as validated,(select count(*) from oh_referral r where r.tenant_id=s.tenant_id and r.signal_id=s.signal_id) as refs,"
            + "(select count(*) from oh_referral r where r.tenant_id=s.tenant_id and r.signal_id=s.signal_id and exists(select 1 from oh_feedback f where f.tenant_id=r.tenant_id and f.referral_id=r.referral_id)) as answered,"
            + "(select count(*) from oh_incident_link l where l.tenant_id=s.tenant_id and l.signal_id=s.signal_id) as links"
            + " from oh_signal s left join oh_validation v on v.tenant_id=s.tenant_id and v.signal_id=s.signal_id where s.tenant_id=? and (?::timestamptz is null or s.observed_at>=?::timestamptz) and (?::timestamptz is null or s.observed_at<?::timestamptz) and " + IN_AREAS + ") x group by 1,2",
            rs -> { grid.put(rs.getString(1) + "|" + rs.getString(2), rs.getLong(3)); for (int k = 0; k < 4; k++) n[k] += rs.getLong(4 + k); }, t, since, since, until, until, scope, scope, scope, scope);
        java.util.function.Function<String, Long> stage = x -> grid.entrySet().stream().filter(e -> x == null || e.getKey().endsWith("|" + x)).mapToLong(Map.Entry::getValue).sum();
        Map<String, Long> raw = new LinkedHashMap<>();
        raw.put("ONE_HEALTH_SIGNALS", none ? null : stage.apply(null));
        raw.put("ONE_HEALTH_SIGNALS_VALIDATED", none ? null : n[3]);
        raw.put("ONE_HEALTH_SIGNALS_REJECTED", none ? null : stage.apply("REJECTED"));
        raw.put("ONE_HEALTH_SIGNALS_AWAITING_VALIDATION", none ? null : stage.apply("CAPTURED"));
        raw.put("ONE_HEALTH_REFERRALS", none ? null : n[0]);
        raw.put("ONE_HEALTH_REFERRALS_WITH_FEEDBACK", none ? null : n[1]);
        raw.put("ONE_HEALTH_INCIDENT_LINKS", none ? null : n[2]);
        int threshold = Settings.smallCountThreshold(db, t);
        List<Disclosure.Figure> figures = Disclosure.apply(raw, threshold);
        Set<String> hidden = complementarySuppression(grid, figures, threshold);
        if (hidden.contains(ALL_FIGURES)) figures = figures.stream().map(f -> SIGNAL_GROUP.contains(f.key()) && "OK".equals(f.status()) ? new Disclosure.Figure(f.key(), null, "SUPPRESSED") : f).toList();
        List<Row> rows = new ArrayList<>();
        grid.forEach((k, c) -> { boolean small = hidden.contains(k); String[] x = k.split("\\|"); rows.add(new Row(x[0], x[1], small ? null : c, small)); });
        return new Report(DEFINITION_VERSION, watermark, Disclosure.freshness(watermark, Instant.now(), Settings.feedStaleAfter(db, t)), figures, rows);
    }

    /**
     * Facility-scope predicate on oh_signal s (4 parameters: the area array, repeated). A facility-scoped reader sees signals in the area of their
     * facilities' registered geography code, or in an area directly below it (a district facility sees its health areas). Null array: the whole tenant.
     */
    private static final String IN_AREAS = "(?::text[] is null or s.area_code = any(?::text[]) or exists(select 1 from geography_unit u where u.tenant_id=s.tenant_id and u.version_id=s.geography_version_id"
        + " and u.code=s.area_code and u.parent_code = any(?::text[]) and ?::text[] is not null))";
    /** The geography codes of the caller's facilities (latest registry revision); null for a tenant-wide grant. */
    private String[] areas(Principal p, Set<UUID> facilities) {
        if (facilities == null) return null;
        List<String> codes = new ArrayList<>();
        for (UUID f : facilities) codes.addAll(db.queryForList("select geography_code from facility_submission where tenant_id=? and facility_ref=? order by revision desc limit 1", String.class, p.scope().tenantId(), f));
        return codes.toArray(String[]::new);
    }

    private static final String ALL_FIGURES = "*FIGURES*";
    private static final Set<String> SIGNAL_GROUP = Set.of("ONE_HEALTH_SIGNALS", "ONE_HEALTH_SIGNALS_VALIDATED", "ONE_HEALTH_SIGNALS_REJECTED", "ONE_HEALTH_SIGNALS_AWAITING_VALIDATION");
    /** Which status columns each published summary figure totals. */
    private static final Map<String, Set<String>> FIGURE_COLUMNS = Map.of(
        "ONE_HEALTH_SIGNALS", STATUSES,
        "ONE_HEALTH_SIGNALS_VALIDATED", Set.of("VALIDATED", "REFERRED", "LINKED", "FEEDBACK_RECEIVED"),
        "ONE_HEALTH_SIGNALS_REJECTED", Set.of("REJECTED"),
        "ONE_HEALTH_SIGNALS_AWAITING_VALIDATION", Set.of("CAPTURED"));

    /**
     * Complementary suppression of the sector/status grid against its published totals. Small cells are suppressed; then, for every published total (a line of cells),
     * a line holding exactly one suppressed cell would let it be recovered by subtraction, so the smallest other non-zero cell of that line is suppressed too. If no such
     * cell exists the totals themselves are withheld (returned as {@link #ALL_FIGURES}). Repeats until stable. Returns the suppressed cell keys.
     */
    static Set<String> complementarySuppression(Map<String, Long> grid, List<Disclosure.Figure> figures) { return complementarySuppression(grid, figures, Disclosure.DEFAULT_THRESHOLD); }

    static Set<String> complementarySuppression(Map<String, Long> grid, List<Disclosure.Figure> figures, int threshold) {
        Set<String> hidden = new HashSet<>();
        grid.forEach((k, n) -> { if (n > 0 && n < threshold) hidden.add(k); });
        Set<String> published = new HashSet<>();
        for (Disclosure.Figure f : figures) if ("OK".equals(f.status()) && FIGURE_COLUMNS.containsKey(f.key())) published.add(f.key());
        boolean changed = true;
        while (changed && !hidden.contains(ALL_FIGURES)) {
            changed = false;
            for (String fig : published) {
                Set<String> cols = FIGURE_COLUMNS.get(fig);
                List<String> line = grid.keySet().stream().filter(k -> cols.contains(k.split("\\|")[1])).toList();
                if (line.stream().filter(hidden::contains).count() != 1) continue;
                var next = line.stream().filter(k -> !hidden.contains(k) && grid.get(k) > 0).min(Comparator.comparing(grid::get));
                if (next.isPresent()) hidden.add(next.get()); else hidden.add(ALL_FIGURES);
                changed = true;
                break;
            }
        }
        return hidden;
    }
}

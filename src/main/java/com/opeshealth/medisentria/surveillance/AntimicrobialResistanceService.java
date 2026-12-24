package com.opeshealth.medisentria.surveillance;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import com.opeshealth.medisentria.foundation.terminology.CodeSystems;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.*;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * MS-22 antimicrobial resistance. Reuses the MS-09 laboratory result as the only source: an observation can be received only from a result that is verified and effective,
 * and is validated only while that result is still effective. Organism codes are checked as SNOMED CT and antimicrobial codes as ATC (CORE-09 CodeSystems) and are flagged
 * against the active terminology release. Invariants: a missing method or breakpoint version quarantines the observation (never validated, never counted); the validator
 * is not the receiver; duplicates (first isolate per isolate reference, organism and antimicrobial in a month) are excluded from counts; a resistance rate exists only in an
 * aggregate approved by a second AMR officer with step-up, and is null (never zero) when nothing was tested; nothing here recommends treatment. All tables are append-only.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class AntimicrobialResistanceService {
    static final String PURPOSE_NAME = "antimicrobial_resistance";
    static final Set<String> PURPOSE = Set.of(PURPOSE_NAME);
    public static final Gate.Requirement RECEIVE = Gate.Requirement.of(Set.of("lab_verifier"), PURPOSE, false);
    public static final Gate.Requirement VALIDATE = Gate.Requirement.of(Set.of("amr_officer"), PURPOSE, false);
    public static final Gate.Requirement SUBMIT = Gate.Requirement.of(Set.of("amr_officer"), PURPOSE, false);
    public static final Gate.Requirement APPROVE = Gate.Requirement.of(Set.of("amr_officer"), PURPOSE, true);
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("lab_verifier", "amr_officer", "government_reviewer"), PURPOSE, false);
    /** Approved surveillance definitions. A new definition is a code change reviewed like any other. */
    public static final Set<String> DEFINITIONS = Set.of("FIRST_ISOLATE_MONTHLY_V1");
    static final Set<String> METHODS = Set.of("DISK_DIFFUSION", "BROTH_MICRODILUTION", "GRADIENT_STRIP", "AUTOMATED");
    private static final Pattern PERIOD = Pattern.compile("[0-9]{4}-(0[1-9]|1[0-2])");
    static final String NOTE = "SURVEILLANCE_ONLY_NOT_TREATMENT_GUIDANCE";

    public record ReceiveCommand(UUID observationId, UUID labResultId, String isolateRef, String organismCode, String antimicrobialCode, String method, String breakpointVersion, String interpretation, LocalDate collectedOn, UUID facilityRef) {
        public ReceiveCommand(UUID observationId, UUID labResultId, String isolateRef, String organismCode, String antimicrobialCode, String method, String breakpointVersion, String interpretation, LocalDate collectedOn) {
            this(observationId, labResultId, isolateRef, organismCode, antimicrobialCode, method, breakpointVersion, interpretation, collectedOn, null);
        }
    }
    /** Structured aggregate scope: the whole tenant, or one activated facility. */
    static final String NATIONAL = "scope:national";
    private static final Pattern FACILITY_SCOPE = Pattern.compile("facility:([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})");
    public record ObservationView(UUID observationId, UUID labResultId, String isolateRef, String organismCode, String antimicrobialCode, String method, String breakpointVersion, String interpretation,
                                  LocalDate collectedOn, String period, String state, String quarantineReason, String reasonCode, boolean duplicate, boolean counted, Boolean labResultEffective,
                                  String organismCodeSet, String antimicrobialCodeSet, String receivedBy, String validatedBy, Instant receivedAt, Instant validatedAt, String note) {}
    public record RateRow(String organismCode, String antimicrobialCode, int tested, int resistant, int intermediate, int susceptible, BigDecimal resistancePercent, String rateNote) {}
    public record AggregateView(UUID aggregateId, String period, String scopeRef, String definitionVersion, Instant sourceWatermark, int observations, String state, String submittedBy, String decidedBy,
                                String approvalRef, Instant createdAt, List<RateRow> rows, String note) {}
    public record Completeness(long received, long quarantined, long pendingValidation, long validated, long rejected, long duplicates, long counted, BigDecimal completenessPercent) {}
    public record Report(String period, Completeness completeness, List<AggregateView> approved, long awaitingApproval, String note) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    private final LaboratoryService laboratory;
    public AntimicrobialResistanceService(JdbcTemplate db, Gate gate, AuditService audit, LaboratoryService laboratory) { this.db = db; this.gate = gate; this.audit = audit; this.laboratory = laboratory; }

    /** The observation's laboratory source is still the effective result (not superseded by a later verified amendment). */
    private static String labEffective(String alias) {
        return "exists(select 1 from lab_result r where r.tenant_id=" + alias + ".tenant_id and r.result_id=" + alias + ".lab_result_id and " + LaboratoryService.EFFECTIVE + ")";
    }
    private static final String DUP = "exists(select 1 from amr_observation o2 join amr_observation_event e2 on e2.tenant_id=o2.tenant_id and e2.observation_id=o2.observation_id and e2.state='VALIDATED'"
        + " where " + labEffective("o2") + " and o2.tenant_id=o.tenant_id and o2.isolate_ref=o.isolate_ref and o2.organism_code=o.organism_code and o2.antimicrobial_code=o.antimicrobial_code and o2.period=o.period"
        + " and (o2.collected_on,o2.received_at,o2.observation_id) < (o.collected_on,o.received_at,o.observation_id))";
    private static final String SELECT = "select o.observation_id,o.lab_result_id,o.isolate_ref,o.organism_code,o.antimicrobial_code,o.method,o.breakpoint_version,o.interpretation,o.collected_on,o.period,"
        + "o.quarantine_reason,o.received_by,o.received_at,e.state as st,e.reason_code as rc,e.actor as va,e.occurred_at as vt," + DUP + " as dup," + labEffective("o") + " as leff"
        + " from amr_observation o left join amr_observation_event e on e.tenant_id=o.tenant_id and e.observation_id=o.observation_id ";

    private record Row(UUID id, UUID lab, String isolate, String organism, String drug, String method, String breakpoint, String interp, LocalDate collected, String period, String quarantine,
                       String receivedBy, Instant receivedAt, String st, String rc, String va, Instant vt, boolean dup, boolean labEffective) {}
    private static final org.springframework.jdbc.core.RowMapper<Row> MAP = (rs, i) -> new Row(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getString(5),
        rs.getString(6), rs.getString(7), rs.getString(8), rs.getDate(9).toLocalDate(), rs.getString(10).trim(), rs.getString(11), rs.getString(12), rs.getTimestamp(13).toInstant(), rs.getString(14), rs.getString(15),
        rs.getString(16), rs.getTimestamp(17) == null ? null : rs.getTimestamp(17).toInstant(), rs.getBoolean(18), rs.getBoolean(19));

    private String codeSet(Principal p, String systemUri, String code) {
        var rel = db.query("select release_id from terminology_active where tenant_id=? and system_uri=? order by seq desc limit 1", (rs, i) -> rs.getObject(1, UUID.class), p.scope().tenantId(), systemUri);
        if (rel.isEmpty()) return "NO_ACTIVE_RELEASE";
        return db.queryForList("select 1 from terminology_code where tenant_id=? and release_id=? and code=? limit 1", Integer.class, p.scope().tenantId(), rel.getFirst(), code).isEmpty() ? "NOT_IN_ACTIVE_RELEASE" : "IN_ACTIVE_RELEASE";
    }

    /** Same rule as FacilityService.eligibleForOfficialReports: the latest registry state is ACTIVATED and the latest revision's licence has not expired. */
    private boolean activeFacility(UUID t, UUID facilityRef) {
        return Boolean.TRUE.equals(db.queryForObject("select coalesce((select e.state='ACTIVATED' from facility_event e where e.tenant_id=? and e.facility_ref=? order by e.revision desc, e.seq desc limit 1),false)"
            + " and coalesce((select s.licence_expiry>=current_date from facility_submission s where s.tenant_id=? and s.facility_ref=? order by s.revision desc limit 1),false)", Boolean.class, t, facilityRef, t, facilityRef));
    }

    private ObservationView view(Principal p, Row r, boolean withLab) {
        String state = r.st() != null ? r.st() : r.quarantine() != null ? "QUARANTINED" : "RECEIVED";
        Boolean eff = null;
        if (withLab) eff = laboratory.resultForSurveillance(p, r.lab()).effective();
        boolean counted = state.equals("VALIDATED") && r.labEffective() && !r.dup();
        return new ObservationView(r.id(), r.lab(), r.isolate(), r.organism(), r.drug(), r.method(), r.breakpoint(), r.interp(), r.collected(), r.period(), state, r.quarantine(), r.rc(),
            state.equals("VALIDATED") && r.labEffective() && r.dup(), counted, eff, codeSet(p, CodeSystems.SNOMED, r.organism()), codeSet(p, CodeSystems.ATC, r.drug()), r.receivedBy(), r.va(), r.receivedAt(), r.vt(), NOTE);
    }

    private Row row(Principal p, UUID id) {
        var r = db.query(SELECT + "where o.tenant_id=? and o.observation_id=?", MAP, p.scope().tenantId(), id);
        if (r.isEmpty()) throw new FoundationExceptions.Missing();
        return r.getFirst();
    }

    /** A lab verifier records one susceptibility interpretation from a verified, effective laboratory result. Missing method or breakpoint version: stored as QUARANTINED. */
    @Transactional
    public ObservationView receive(Principal p, ReceiveCommand c) {
        gate.require(p, "AMR_OBSERVATION_RECEIVE", RECEIVE);
        Check.required(c, "command"); Check.required(c.observationId(), "observationId"); Check.required(c.labResultId(), "labResultId");
        Check.match(c.isolateRef(), Check.REF, "isolateRef");
        if (CodeSystems.problem(CodeSystems.SNOMED, "STANDARD", c.organismCode()) != null) throw new IllegalArgumentException("Invalid organismCode");
        if (CodeSystems.problem(CodeSystems.ATC, "STANDARD", c.antimicrobialCode()) != null) throw new IllegalArgumentException("Invalid antimicrobialCode");
        String method = c.method() == null || c.method().isBlank() ? null : Check.in(c.method(), METHODS, "method");
        String breakpoint = c.breakpointVersion() == null || c.breakpointVersion().isBlank() ? null : Check.match(c.breakpointVersion(), Check.REF, "breakpointVersion");
        Check.in(c.interpretation(), Set.of("S", "I", "R"), "interpretation"); Check.required(c.collectedOn(), "collectedOn");
        if (c.collectedOn().isAfter(LocalDate.now())) throw new IllegalArgumentException("Invalid collectedOn");
        UUID t = p.scope().tenantId();
        var prior = db.query(SELECT + "where o.tenant_id=? and o.observation_id=?", MAP, t, c.observationId());
        if (!prior.isEmpty()) {
            Row o = prior.getFirst();
            UUID priorFacility = db.queryForObject("select facility_ref from amr_observation where tenant_id=? and observation_id=?", UUID.class, t, c.observationId());
            if (o.lab().equals(c.labResultId()) && o.isolate().equals(c.isolateRef()) && o.organism().equals(c.organismCode()) && o.drug().equals(c.antimicrobialCode()) && Objects.equals(o.method(), method)
                && Objects.equals(o.breakpoint(), breakpoint) && o.interp().equals(c.interpretation()) && o.collected().equals(c.collectedOn()) && Objects.equals(priorFacility, c.facilityRef())) return view(p, o, true);
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        var lab = laboratory.resultForSurveillance(p, c.labResultId()); // another tenant's or unknown result: not found
        if (lab.state().equals("SUPERSEDED")) throw gate.reject(p, "AMR_OBSERVATION_RECEIVE", "lab_result", c.labResultId().toString(), PURPOSE_NAME, "LAB_RESULT_SUPERSEDED");
        if (!lab.state().equals("VERIFIED")) throw gate.reject(p, "AMR_OBSERVATION_RECEIVE", "lab_result", c.labResultId().toString(), PURPOSE_NAME, "LAB_RESULT_NOT_VERIFIED");
        if (!db.queryForList("select 1 from amr_observation where tenant_id=? and lab_result_id=? and antimicrobial_code=?", Integer.class, t, c.labResultId(), c.antimicrobialCode()).isEmpty())
            throw new FoundationExceptions.Conflict("OBSERVATION_EXISTS");
        if (c.facilityRef() != null && !activeFacility(t, c.facilityRef())) throw gate.reject(p, "AMR_OBSERVATION_RECEIVE", "facility", c.facilityRef().toString(), PURPOSE_NAME, "FACILITY_NOT_ACTIVE");
        String quarantine = method == null && breakpoint == null ? "MISSING_METHOD_AND_BREAKPOINT" : method == null ? "MISSING_METHOD" : breakpoint == null ? "MISSING_BREAKPOINT_VERSION" : null;
        String period = YearMonth.from(c.collectedOn()).toString();
        db.update("insert into amr_observation(tenant_id,observation_id,lab_result_id,isolate_ref,organism_code,antimicrobial_code,method,breakpoint_version,interpretation,collected_on,period,quarantine_reason,received_by,facility_ref)"
            + " values (?,?,?,?,?,?,?,?,?,?,?,?,?,?)", t, c.observationId(), c.labResultId(), c.isolateRef(), c.organismCode(), c.antimicrobialCode(), method, breakpoint, c.interpretation(),
            java.sql.Date.valueOf(c.collectedOn()), period, quarantine, p.actor(), c.facilityRef());
        audit.record(p, "AMR_OBSERVATION_RECEIVE", "amr_observation", c.observationId().toString(), PURPOSE_NAME, quarantine == null ? "RECEIVED" : "QUARANTINED");
        return view(p, row(p, c.observationId()), true);
    }

    /** An AMR officer other than the receiver validates or rejects. A quarantined observation can only be rejected; validation needs the lab result to still be effective. */
    @Transactional
    public ObservationView validate(Principal p, UUID id, String decision, String reasonCode) {
        gate.require(p, "AMR_OBSERVATION_VALIDATE", VALIDATE);
        Check.required(id, "observationId"); Check.in(decision, Set.of("VALIDATE", "REJECT"), "decision");
        if (decision.equals("REJECT")) Check.match(reasonCode, Check.CODE, "reasonCode");
        ObservationView o = view(p, row(p, id), true);
        String target = decision.equals("VALIDATE") ? "VALIDATED" : "REJECTED";
        if (o.state().equals(target)) return o;
        if (!o.state().equals("RECEIVED") && !o.state().equals("QUARANTINED")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + o.state());
        if (p.actor().equals(o.receivedBy())) throw gate.reject(p, "AMR_OBSERVATION_VALIDATE", "amr_observation", id.toString(), PURPOSE_NAME, "SELF_VALIDATION");
        if (target.equals("VALIDATED") && o.quarantineReason() != null) throw gate.reject(p, "AMR_OBSERVATION_VALIDATE", "amr_observation", id.toString(), PURPOSE_NAME, o.quarantineReason());
        // Code sets are enforced, not just flagged: an observation is counted only if both codes are in the tenant's active released code sets.
        if (target.equals("VALIDATED") && !"IN_ACTIVE_RELEASE".equals(o.organismCodeSet())) throw gate.reject(p, "AMR_OBSERVATION_VALIDATE", "amr_observation", id.toString(), PURPOSE_NAME, "ORGANISM_CODE_" + o.organismCodeSet());
        if (target.equals("VALIDATED") && !"IN_ACTIVE_RELEASE".equals(o.antimicrobialCodeSet())) throw gate.reject(p, "AMR_OBSERVATION_VALIDATE", "amr_observation", id.toString(), PURPOSE_NAME, "ANTIMICROBIAL_CODE_" + o.antimicrobialCodeSet());
        if (target.equals("VALIDATED") && !Boolean.TRUE.equals(o.labResultEffective())) throw gate.reject(p, "AMR_OBSERVATION_VALIDATE", "amr_observation", id.toString(), PURPOSE_NAME, "LAB_RESULT_SUPERSEDED");
        db.update("insert into amr_observation_event(tenant_id,observation_id,state,reason_code,actor) values (?,?,?,?,?)", p.scope().tenantId(), id, target, target.equals("REJECTED") ? reasonCode : null, p.actor());
        audit.record(p, "AMR_OBSERVATION_VALIDATE", "amr_observation", id.toString(), PURPOSE_NAME, target);
        return view(p, row(p, id), true);
    }

    @Transactional
    public ObservationView detail(Principal p, UUID id) { gate.require(p, "AMR_OBSERVATION_READ", READ); return view(p, row(p, id), true); }

    @Transactional
    public List<ObservationView> observations(Principal p, String period, String state) { return Keyset.all((c, n) -> observationsPage(p, period, state, c, n)); }

    @Transactional
    public Keyset.Page<ObservationView> observationsPage(Principal p, String period, String state, String cursor, Integer limit) {
        gate.require(p, "AMR_OBSERVATION_LIST", READ);
        String per = period == null || period.isBlank() ? null : Check.match(period, PERIOD, "period");
        String st = state == null || state.isBlank() ? null : Check.in(state, Set.of("RECEIVED", "QUARANTINED", "VALIDATED", "REJECTED"), "state");
        // The state filter runs in SQL before the page cut, so an older matching observation is never hidden behind newer non-matching ones.
        String sql = SELECT + "where o.tenant_id=?" + (per == null ? "" : " and o.period=?")
            + (st == null ? "" : " and coalesce(e.state, case when o.quarantine_reason is not null then 'QUARANTINED' else 'RECEIVED' end)=?") + " and " + Keyset.seek("o.received_at", "o.observation_id") + Keyset.order("o.received_at", "o.observation_id") + "limit ?";
        List<Object> lead = new ArrayList<>(List.of(p.scope().tenantId()));
        if (per != null) lead.add(per);
        if (st != null) lead.add(st);
        var after = Keyset.after(cursor);
        int size = Keyset.size(limit);
        var rows = db.query(sql, Keyset.keyed(MAP, "received_at", "observation_id"), Keyset.binds(after, size, lead.toArray()));
        var pg = Keyset.page(rows, size);
        return new Keyset.Page<>(pg.items().stream().map(r -> view(p, r, false)).toList(), pg.nextCursor());
    }

    private AggregateView aggregate(Principal p, UUID id, boolean rates) {
        UUID t = p.scope().tenantId();
        var a = db.query("select a.period,a.scope_ref,a.definition_version,a.source_watermark,a.observations,a.submitted_by,a.created_at,e.state,e.actor,e.approval_ref from amr_aggregate a"
            + " left join amr_aggregate_event e on e.tenant_id=a.tenant_id and e.aggregate_id=a.aggregate_id where a.tenant_id=? and a.aggregate_id=?", (rs, i) -> {
                String state = rs.getString(8) == null ? "SUBMITTED" : rs.getString(8);
                Timestamp w = rs.getTimestamp(4);
                return new AggregateView(id, rs.getString(1).trim(), rs.getString(2), rs.getString(3), w == null ? null : w.toInstant(), rs.getInt(5), state, rs.getString(6), rs.getString(9), rs.getString(10),
                    rs.getTimestamp(7).toInstant(), List.of(), NOTE);
            }, t, id);
        if (a.isEmpty()) throw new FoundationExceptions.Missing();
        AggregateView v = a.getFirst();
        boolean approved = v.state().equals("APPROVED");
        List<RateRow> rows = db.query("select organism_code,antimicrobial_code,tested,resistant,intermediate,susceptible from amr_aggregate_row where tenant_id=? and aggregate_id=? order by organism_code,antimicrobial_code", (rs, i) -> {
            int tested = rs.getInt(3), r = rs.getInt(4);
            BigDecimal pct = null; String note;
            if (!approved || !rates) note = "AGGREGATE_NOT_APPROVED";
            else if (tested == 0) note = "NO_ISOLATES_TESTED";
            else { pct = BigDecimal.valueOf(100L * r).divide(BigDecimal.valueOf(tested), 1, RoundingMode.HALF_UP); note = "APPROVED_AGGREGATE"; }
            return new RateRow(rs.getString(1), rs.getString(2), tested, r, rs.getInt(5), rs.getInt(6), pct, note);
        }, t, id);
        return new AggregateView(v.aggregateId(), v.period(), v.scopeRef(), v.definitionVersion(), v.sourceWatermark(), v.observations(), v.state(), v.submittedBy(), v.decidedBy(), v.approvalRef(), v.createdAt(), rows, NOTE);
    }

    /** Snapshot of counted (validated, deduplicated) observations for a month and scope under an approved definition. It shows no rate until a second officer approves it. */
    @Transactional
    public AggregateView submitAggregate(Principal p, UUID id, String period, String scopeRef, String definitionVersion) {
        gate.require(p, "AMR_AGGREGATE_SUBMIT", SUBMIT);
        Check.required(id, "aggregateId"); Check.match(period, PERIOD, "period"); Check.match(scopeRef, Check.REF, "scopeRef"); Check.match(definitionVersion, Check.CODE, "definitionVersion");
        UUID t = p.scope().tenantId();
        var prior = db.query("select period,scope_ref,definition_version from amr_aggregate where tenant_id=? and aggregate_id=?", (rs, i) -> List.of(rs.getString(1).trim(), rs.getString(2), rs.getString(3)), t, id);
        if (!prior.isEmpty()) { if (prior.getFirst().equals(List.of(period, scopeRef, definitionVersion))) return aggregate(p, id, true); throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        if (!DEFINITIONS.contains(definitionVersion)) throw gate.reject(p, "AMR_AGGREGATE_SUBMIT", "amr_aggregate", id.toString(), PURPOSE_NAME, "DEFINITION_NOT_APPROVED");
        UUID facility = null;
        if (!scopeRef.equals(NATIONAL)) {
            var m = FACILITY_SCOPE.matcher(scopeRef);
            if (!m.matches()) throw gate.reject(p, "AMR_AGGREGATE_SUBMIT", "amr_aggregate", id.toString(), PURPOSE_NAME, "SCOPE_NOT_RECOGNISED");
            facility = UUID.fromString(m.group(1));
            if (!activeFacility(t, facility)) throw gate.reject(p, "AMR_AGGREGATE_SUBMIT", "amr_aggregate", id.toString(), PURPOSE_NAME, "FACILITY_NOT_ACTIVE");
        }
        // Deduplication stays tenant-wide (first isolate per isolate/organism/drug/period); the facility predicate only selects which first isolates are counted.
        String counted = SELECT + "where o.tenant_id=? and o.period=? and e.state='VALIDATED' and " + labEffective("o") + " and not " + DUP + (facility == null ? "" : " and o.facility_ref=?");
        List<Row> rows = facility == null ? db.query(counted, MAP, t, period) : db.query(counted, MAP, t, period, facility);
        if (rows.isEmpty()) throw gate.reject(p, "AMR_AGGREGATE_SUBMIT", "amr_aggregate", id.toString(), PURPOSE_NAME, "NO_VALIDATED_OBSERVATIONS");
        Map<List<String>, int[]> by = new TreeMap<>(Comparator.comparing((List<String> k) -> k.get(0)).thenComparing(k -> k.get(1)));
        Instant watermark = null;
        for (Row r : rows) {
            int[] c = by.computeIfAbsent(List.of(r.organism(), r.drug()), k -> new int[3]);
            c[switch (r.interp()) { case "R" -> 0; case "I" -> 1; default -> 2; }]++;
            if (watermark == null || r.vt().isAfter(watermark)) watermark = r.vt();
        }
        db.update("insert into amr_aggregate(tenant_id,aggregate_id,period,scope_ref,definition_version,source_watermark,observations,submitted_by) values (?,?,?,?,?,?,?,?)",
            t, id, period, scopeRef, definitionVersion, Timestamp.from(watermark), rows.size(), p.actor());
        by.forEach((k, c) -> db.update("insert into amr_aggregate_row(tenant_id,aggregate_id,organism_code,antimicrobial_code,tested,resistant,intermediate,susceptible) values (?,?,?,?,?,?,?,?)",
            t, id, k.get(0), k.get(1), c[0] + c[1] + c[2], c[0], c[1], c[2]));
        audit.record(p, "AMR_AGGREGATE_SUBMIT", "amr_aggregate", id.toString(), PURPOSE_NAME, "SUBMITTED");
        return aggregate(p, id, true);
    }

    /** A second AMR officer (step-up) approves or returns a submitted aggregate. */
    @Transactional
    public AggregateView decideAggregate(Principal p, UUID id, String decision, String approvalRef) {
        gate.require(p, "AMR_AGGREGATE_DECIDE", APPROVE);
        Check.required(id, "aggregateId"); Check.in(decision, Set.of("APPROVE", "RETURN"), "decision"); Check.match(approvalRef, Check.REF, "approvalRef");
        AggregateView a = aggregate(p, id, true);
        String target = decision.equals("APPROVE") ? "APPROVED" : "RETURNED";
        if (a.state().equals(target)) return a;
        if (!a.state().equals("SUBMITTED")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + a.state());
        if (p.actor().equals(a.submittedBy())) throw gate.reject(p, "AMR_AGGREGATE_DECIDE", "amr_aggregate", id.toString(), PURPOSE_NAME, "SELF_APPROVAL");
        db.update("insert into amr_aggregate_event(tenant_id,aggregate_id,state,approval_ref,actor) values (?,?,?,?,?)", p.scope().tenantId(), id, target, approvalRef, p.actor());
        audit.record(p, "AMR_AGGREGATE_DECIDE", "amr_aggregate", id.toString(), PURPOSE_NAME, target);
        return aggregate(p, id, true);
    }

    @Transactional
    public AggregateView aggregateDetail(Principal p, UUID id) { gate.require(p, "AMR_AGGREGATE_READ", READ); return aggregate(p, id, true); }

    /** Every row, read page by page (reports and in-process callers); the web reads aggregatesPage. */
    @Transactional
    public List<AggregateView> aggregates(Principal p) { return Keyset.all((c, n) -> aggregatesPage(p, c, n)); }

    @Transactional
    public Keyset.Page<AggregateView> aggregatesPage(Principal p, String cursor, Integer limit) {
        gate.require(p, "AMR_AGGREGATE_LIST", READ);
        return Keyset.ofIds(db, "amr_aggregate", "aggregate_id", "created_at", "", p.scope().tenantId(), new Object[0], cursor, limit, i -> aggregate(p, i, true));
    }

    /** Approved resistance rates and testing completeness for a month (default: the current month). Completeness is null, never zero, when nothing was received. */
    @Transactional
    public Report report(Principal p, String period) {
        gate.require(p, "AMR_REPORT", READ);
        return com.opeshealth.medisentria.foundation.KeptFigures.read(p, "resistance" + "|" + period, () -> count(p, period));
    }
    private Report count(Principal p, String period) {
        String per = period == null || period.isBlank() ? YearMonth.now().toString() : Check.match(period, PERIOD, "period");
        UUID t = p.scope().tenantId();
        // Counted by the database in one statement: a month can hold far more results than may be read one by one. The states are the ones view() derives.
        long[] n = db.queryForObject("select count(*),count(*) filter (where st is null and q is not null),count(*) filter (where st is null and q is null),count(*) filter (where st='VALIDATED'),count(*) filter (where st='REJECTED'),"
            + "count(*) filter (where st='VALIDATED' and eff and dup),count(*) filter (where st='VALIDATED' and eff and not dup) from (select e.state as st,o.quarantine_reason as q,case when e.state='VALIDATED' then " + labEffective("o") + " end as eff,"
            + "case when e.state='VALIDATED' then " + DUP + " end as dup from amr_observation o left join amr_observation_event e on e.tenant_id=o.tenant_id and e.observation_id=o.observation_id where o.tenant_id=? and o.period=?) x",
            (rs, i) -> new long[] { rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4), rs.getLong(5), rs.getLong(6), rs.getLong(7) }, t, per);
        long q = n[1], pend = n[2], val = n[3], rej = n[4], dup = n[5], counted = n[6], den = n[0] - rej;
        BigDecimal pct = den == 0 ? null : BigDecimal.valueOf(100L * val).divide(BigDecimal.valueOf(den), 1, RoundingMode.HALF_UP);
        List<AggregateView> approved = new ArrayList<>(); long awaiting = 0;
        for (UUID id : db.queryForList("select aggregate_id from amr_aggregate where tenant_id=? and period=? order by created_at desc", UUID.class, t, per)) {
            AggregateView a = aggregate(p, id, true);
            if (a.state().equals("APPROVED")) approved.add(a); else if (a.state().equals("SUBMITTED")) awaiting++;
        }
        return new Report(per, new Completeness(n[0], q, pend, val, rej, dup, counted, pct), approved, awaiting, NOTE);
    }
}

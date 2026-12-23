package com.opeshealth.medisentria.reporting;

import com.opeshealth.medisentria.DatabaseScope;
import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import com.opeshealth.medisentria.foundation.settings.*;
import com.opeshealth.medisentria.reporting.GovernmentReportingAdapter.*;
import java.time.Instant;
import java.time.YearMonth;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * MS-34 government reporting. Invariants: official elements come only from an approved mapping; incomplete totals are refused at validation
 * (a figure whose source has nothing configured is missing, not zero); a report is approved by someone other than its preparer, and only after named
 * decisions on small totals, true zeros and facilities that did not report; there is one route per recipient, period and organisation unit, without
 * overlaps (a change is a new version); and a 2xx response is only "sent": acceptance needs the receiver's import summary, or what the receiver holds
 * when it can be asked, to match what was sent. A send without a clear answer is OUTCOME_UNKNOWN until reconciled. Everything is append-only.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class GovernmentReportingService {
    static final Set<String> PURPOSE = Set.of("government_reporting");
    public static final Gate.Requirement MAP_PROPOSE = Gate.Requirement.of(Set.of("integration_admin"), PURPOSE, false);
    public static final Gate.Requirement MAP_DECIDE = Gate.Requirement.of(Set.of("report_reviewer"), PURPOSE, true);
    public static final Gate.Requirement PREPARE = Gate.Requirement.of(Set.of("reporting_officer"), PURPOSE, false);
    public static final Gate.Requirement REVIEW = Gate.Requirement.of(Set.of("report_reviewer"), PURPOSE, false);
    public static final Gate.Requirement SEND = Gate.Requirement.of(Set.of("reporting_officer"), PURPOSE, true);
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("reporting_officer", "report_reviewer", "integration_admin"), PURPOSE, false);

    public record Element(String indicatorKey, String elementRef) {}
    public record MappingCommand(UUID mappingId, String versionLabel, String recipientRef, List<Element> elements) {}
    public record MappingView(UUID mappingId, String versionLabel, String recipientRef, String state, String proposedBy, List<Element> elements) {}
    public record ValueView(String indicatorKey, String elementRef, Long value) {}
    public record AttemptView(UUID attemptId, int httpStatus, String receiptRef, Integer imported, Integer updated, Integer ignored, Integer conflicts, String outcome, List<String> notes, Instant occurredAt) {}
    public record ReportView(UUID reportId, UUID mappingId, String recipientRef, String period, String orgUnitRef, Instant dueAt, int version, UUID supersedes, String state, String detail,
                             String preparedBy, List<ValueView> values, List<AttemptView> attempts,
                             String externalOrgUnit, boolean partial, List<String> withheld, ReviewView review, UUID malariaReportId) {}
    /** What a reviewer must see before approving. missing: official codes of facilities without a complete report for the month. leftOut: facilities without an approved recipient code, whose figures are not in the report. */
    public record RosterView(int expected, int complete, int notRegistered, List<String> missing, int leftOutCount, List<String> leftOut) {}
    public record DecisionView(UUID decisionId, String kind, String decision, String basisRef, List<String> indicatorKeys, String actor, Instant occurredAt) {}
    public record ReviewView(int smallCountThreshold, List<String> smallCounts, List<String> zeros, RosterView roster, List<DecisionView> decisions, List<String> outstanding) {}
    public record RouteView(String recipientRef, boolean test, boolean requiresOrgUnitMap) {}
    public record OrgUnitCommand(UUID mapId, String recipientRef, String sourceRef, String facilityCode, String externalOrgUnit, String basisRef) {}
    public record OrgUnitView(UUID mapId, String recipientRef, String sourceRef, String facilityCode, String externalOrgUnit, int version, String state, boolean inForce, String basisRef, String proposedBy, UUID batchId) {}
    public record Summary(long drafts, long validated, long validationFailed, long approved, long sendFailed, long awaitingReconciliation, long accepted, long acceptedOnTime, long reconciliationErrors, long outcomeUnknown) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    private final OfficialFigures figures;
    private final List<GovernmentReportingAdapter> adapters;
    private final TransactionTemplate tx;
    GovernmentReportingService(JdbcTemplate db, Gate gate, AuditService audit, OfficialFigures figures, List<GovernmentReportingAdapter> adapters, PlatformTransactionManager txm) {
        this.db = db; this.gate = gate; this.audit = audit; this.figures = figures; this.adapters = adapters; this.tx = new TransactionTemplate(txm);
    }
    static final java.util.regex.Pattern EXTERNAL = java.util.regex.Pattern.compile("[A-Za-z0-9_.-]{1,100}");
    boolean unmappedBlocks(Principal p) { return Settings.value(db, p.scope().tenantId(), Setting.UNMAPPED_FACILITIES_BLOCK) == 1; }
    /** A route that needs approved codes by itself always does; an organisation can only ask for them on the other routes too. */
    boolean needsMap(Principal p, GovernmentReportingAdapter a) { return a.requiresOrgUnitMap() || Settings.value(db, p.scope().tenantId(), Setting.ORG_UNIT_CODES_REQUIRED) == 1; }
    Optional<GovernmentReportingAdapter> route(Principal p, String recipientRef) { return adapters.stream().filter(a -> a.availableTo(p.scope().tenantId(), recipientRef)).findFirst(); }

    /** The recipients this organisation can report to; a real connection appears only when the operator configured one for it. */
    @Transactional(readOnly = true)
    public List<RouteView> routes(Principal p) {
        gate.require(p, "REPORTING_ROUTES", READ);
        return adapters.stream().sorted(Comparator.comparing(GovernmentReportingAdapter::test)).flatMap(a -> a.recipients(p.scope().tenantId()).stream().map(x -> new RouteView(x, a.test(), needsMap(p, a)))).toList();
    }

    // ------------------------------------------------------------------ mappings
    private static final String MAP_STATE = "coalesce((select e.state from gr_mapping_event e where e.tenant_id=m.tenant_id and e.mapping_id=m.mapping_id order by e.seq desc limit 1),'PROPOSED')";
    private MappingView mapping(Principal p, UUID id) {
        var rows = db.query("select m.version_label,m.recipient_ref,m.proposed_by," + MAP_STATE + " as state from gr_mapping m where m.tenant_id=? and m.mapping_id=?",
            (rs, i) -> new String[] { rs.getString(1), rs.getString(2), rs.getString(3), rs.getString("state") }, p.scope().tenantId(), id);
        if (rows.isEmpty()) throw new FoundationExceptions.Missing();
        var els = db.query("select indicator_key,element_ref from gr_mapping_element where tenant_id=? and mapping_id=? order by indicator_key", (rs, i) -> new Element(rs.getString(1), rs.getString(2)), p.scope().tenantId(), id);
        String[] r = rows.getFirst();
        return new MappingView(id, r[0], r[1], r[3], r[2], els);
    }

    @Transactional
    public MappingView proposeMapping(Principal p, MappingCommand c) {
        gate.require(p, "REPORTING_MAPPING_PROPOSE", MAP_PROPOSE);
        Check.required(c, "command"); Check.required(c.mappingId(), "mappingId"); Check.text(c.versionLabel(), 80, "versionLabel"); Check.match(c.recipientRef(), Check.REF, "recipientRef");
        if (c.elements() == null || c.elements().isEmpty() || c.elements().size() > Indicators.KEYS.size()) throw new IllegalArgumentException("Invalid elements");
        Set<String> seen = new HashSet<>();
        for (Element e : c.elements()) { Check.required(e, "element"); Check.in(e.indicatorKey(), new HashSet<>(Indicators.KEYS), "indicatorKey"); Check.match(e.elementRef(), Check.REF, "elementRef"); if (!seen.add(e.indicatorKey()) || !seen.add("ref:" + e.elementRef())) throw new IllegalArgumentException("Invalid elements"); } // two figures on one element would overwrite each other
        var existing = db.queryForList("select 1 from gr_mapping where tenant_id=? and mapping_id=?", Integer.class, p.scope().tenantId(), c.mappingId());
        if (!existing.isEmpty()) {
            MappingView o = mapping(p, c.mappingId());
            if (o.versionLabel().equals(c.versionLabel()) && o.recipientRef().equals(c.recipientRef()) && new HashSet<>(o.elements()).equals(new HashSet<>(c.elements()))) return o;
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        var adapter = route(p, c.recipientRef()).orElseThrow(() -> gate.reject(p, "REPORTING_MAPPING_PROPOSE", "gr_mapping", c.mappingId().toString(), "government_reporting", "UNKNOWN_RECIPIENT"));
        if (!c.elements().stream().allMatch(e -> adapter.validElement(e.elementRef()))) throw gate.reject(p, "REPORTING_MAPPING_PROPOSE", "gr_mapping", c.mappingId().toString(), "government_reporting", "INVALID_RECEIVER_CODE");
        if (!db.queryForList("select 1 from gr_mapping where tenant_id=? and version_label=?", Integer.class, p.scope().tenantId(), c.versionLabel()).isEmpty()) throw new FoundationExceptions.Conflict("VERSION_LABEL_EXISTS");
        db.update("insert into gr_mapping(tenant_id,mapping_id,version_label,recipient_ref,proposed_by) values (?,?,?,?,?)", p.scope().tenantId(), c.mappingId(), c.versionLabel(), c.recipientRef(), p.actor());
        for (Element e : c.elements()) db.update("insert into gr_mapping_element(tenant_id,mapping_id,indicator_key,element_ref) values (?,?,?,?)", p.scope().tenantId(), c.mappingId(), e.indicatorKey(), e.elementRef());
        audit.record(p, "REPORTING_MAPPING_PROPOSE", "gr_mapping", c.mappingId().toString(), "government_reporting", "PROPOSED");
        return mapping(p, c.mappingId());
    }

    @Transactional
    public MappingView decideMapping(Principal p, UUID id, String decision, String approvalRef) {
        Check.required(id, "mappingId"); Check.in(decision, Set.of("APPROVE", "REJECT"), "decision"); Check.match(approvalRef, Check.REF, "approvalRef");
        gate.require(p, "REPORTING_MAPPING_" + decision, MAP_DECIDE);
        MappingView v = mapping(p, id);
        String target = decision.equals("APPROVE") ? "APPROVED" : "REJECTED";
        if (v.state().equals(target)) return v;
        if (!v.state().equals("PROPOSED")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + v.state());
        if (v.proposedBy().equals(p.actor())) throw gate.reject(p, "REPORTING_MAPPING_" + decision, "gr_mapping", id.toString(), "government_reporting", "SELF_APPROVAL");
        db.update("insert into gr_mapping_event(tenant_id,mapping_id,state,actor,approval_ref) values (?,?,?,?,?)", p.scope().tenantId(), id, target, p.actor(), approvalRef);
        audit.record(p, "REPORTING_MAPPING_" + decision, "gr_mapping", id.toString(), "government_reporting", target);
        return mapping(p, id);
    }

    /** Every row, read page by page (reports and in-process callers); the web reads mappingsPage. */
    @Transactional(readOnly = true)
    public List<MappingView> mappings(Principal p) { return Keyset.all((c, n) -> mappingsPage(p, c, n)); }

    @Transactional(readOnly = true)
    public Keyset.Page<MappingView> mappingsPage(Principal p, String cursor, Integer limit) {
        gate.require(p, "REPORTING_MAPPING_LIST", READ);
        return Keyset.ofIds(db, "gr_mapping", "mapping_id", "created_at", "", p.scope().tenantId(), new Object[0], cursor, limit, id -> mapping(p, id));
    }

    // ------------------------------------------------------------------ organisation units
    static final String CODE = "(select s.official_code from facility_submission s where s.tenant_id=m.tenant_id and 'facility:'||s.facility_ref=m.source_ref order by s.revision desc limit 1)";
    static final String APPROVED = "exists(select 1 from gr_org_unit_map_event e where e.tenant_id=m.tenant_id and e.map_id=m.map_id and e.state='APPROVED')";
    static final String IN_FORCE = APPROVED + " and not exists(select 1 from gr_org_unit_map n join gr_org_unit_map_event e on e.tenant_id=n.tenant_id and e.map_id=n.map_id and e.state='APPROVED'"
        + " where n.tenant_id=m.tenant_id and n.recipient_ref=m.recipient_ref and n.source_ref=m.source_ref and n.version>m.version)";
    static final String ORG_SELECT = "select m.map_id,m.recipient_ref,m.source_ref," + CODE + ",m.external_org_unit,m.version,coalesce((select e.state from gr_org_unit_map_event e where e.tenant_id=m.tenant_id and e.map_id=m.map_id),'PROPOSED'),"
        + IN_FORCE + ",m.basis_ref,m.proposed_by,m.batch_id from gr_org_unit_map m where m.tenant_id=?";
    static final org.springframework.jdbc.core.RowMapper<OrgUnitView> ORG = (rs, i) -> new OrgUnitView(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getInt(6), rs.getString(7), rs.getBoolean(8), rs.getString(9), rs.getString(10), rs.getObject(11, UUID.class));
    private OrgUnitView orgUnit(Principal p, UUID id) { return db.query(ORG_SELECT + " and m.map_id=?", ORG, p.scope().tenantId(), id).stream().findFirst().orElseThrow(FoundationExceptions.Missing::new); }
    private Optional<OrgUnitView> orgUnitInForce(Principal p, String recipient, String source) {
        return db.query(ORG_SELECT + " and m.recipient_ref=? and m.source_ref=? and " + IN_FORCE, ORG, p.scope().tenantId(), recipient, source).stream().findFirst();
    }
    void lock(Principal p, String what) { db.queryForObject("select pg_advisory_xact_lock(hashtextextended(?,0))::text", String.class, "gr:" + what + ":" + p.scope().tenantId()); }

    /** Names the receiver's organisation unit for a facility (by official code), an area or the whole organisation. A change is a new version; the approved one stays in force until the new one is approved. */
    @Transactional
    public OrgUnitView proposeOrgUnit(Principal p, OrgUnitCommand c) {
        gate.require(p, "REPORTING_ORG_UNIT_PROPOSE", MAP_PROPOSE);
        Check.required(c, "command"); Check.required(c.mapId(), "mapId"); Check.match(c.recipientRef(), Check.REF, "recipientRef"); Check.match(c.externalOrgUnit(), EXTERNAL, "externalOrgUnit"); Check.match(c.basisRef(), Check.REF, "basisRef");
        boolean byCode = c.facilityCode() != null && !c.facilityCode().isBlank();
        if (byCode == (c.sourceRef() != null && !c.sourceRef().isBlank())) throw new IllegalArgumentException("Invalid sourceRef");
        String source = byCode ? null : normal(Check.match(c.sourceRef(), ORG_UNIT, "sourceRef"));
        if (byCode) {
            var found = db.queryForList("select 'facility:'||s.facility_ref from facility_submission s where s.tenant_id=? and s.official_code=? and s.revision=(select max(x.revision) from facility_submission x where x.tenant_id=s.tenant_id and x.facility_ref=s.facility_ref)",
                String.class, p.scope().tenantId(), Check.match(c.facilityCode().trim(), Check.REF, "facilityCode"));
            if (found.size() != 1) throw gate.reject(p, "REPORTING_ORG_UNIT_PROPOSE", "gr_org_unit_map", c.mapId().toString(), "government_reporting", "FACILITY_NOT_ELIGIBLE");
            source = found.getFirst();
        }
        var prior = db.query(ORG_SELECT + " and m.map_id=?", ORG, p.scope().tenantId(), c.mapId());
        if (!prior.isEmpty()) {
            OrgUnitView o = prior.getFirst();
            if (o.recipientRef().equals(c.recipientRef()) && o.sourceRef().equals(source) && o.externalOrgUnit().equals(c.externalOrgUnit()) && o.basisRef().equals(c.basisRef()) && o.proposedBy().equals(p.actor())) return o;
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        var adapter = route(p, c.recipientRef()).orElseThrow(() -> gate.reject(p, "REPORTING_ORG_UNIT_PROPOSE", "gr_org_unit_map", c.mapId().toString(), "government_reporting", "UNKNOWN_RECIPIENT"));
        if (!adapter.validOrgUnit(c.externalOrgUnit())) throw gate.reject(p, "REPORTING_ORG_UNIT_PROPOSE", "gr_org_unit_map", c.mapId().toString(), "government_reporting", "INVALID_RECEIVER_CODE");
        if (source.startsWith("area:") && !figures.areaExists(p, source.substring(5))) throw gate.reject(p, "REPORTING_ORG_UNIT_PROPOSE", "gr_org_unit_map", c.mapId().toString(), "government_reporting", "UNKNOWN_AREA");
        requireEligibleFacility(p, "REPORTING_ORG_UNIT_PROPOSE", c.mapId(), source);
        lock(p, "org-units");
        db.update("insert into gr_org_unit_map(tenant_id,map_id,recipient_ref,source_ref,external_org_unit,version,basis_ref,proposed_by) select ?,?,?,?,?,coalesce(max(version),0)+1,?,? from gr_org_unit_map where tenant_id=? and recipient_ref=? and source_ref=?",
            p.scope().tenantId(), c.mapId(), c.recipientRef(), source, c.externalOrgUnit(), c.basisRef(), p.actor(), p.scope().tenantId(), c.recipientRef(), source);
        audit.record(p, "REPORTING_ORG_UNIT_PROPOSE", "gr_org_unit_map", c.mapId().toString(), "government_reporting", "PROPOSED");
        return orgUnit(p, c.mapId());
    }

    @Transactional
    public OrgUnitView decideOrgUnit(Principal p, UUID id, String decision, String approvalRef) {
        Check.required(id, "mapId"); Check.in(decision, Set.of("APPROVE", "REJECT"), "decision"); Check.match(approvalRef, Check.REF, "approvalRef");
        gate.require(p, "REPORTING_ORG_UNIT_DECIDE", MAP_DECIDE);
        lock(p, "org-units");
        OrgUnitView v = orgUnit(p, id);
        String target = decision.equals("APPROVE") ? "APPROVED" : "REJECTED";
        if (v.state().equals(target)) return v;
        if (!v.state().equals("PROPOSED")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + v.state());
        if (v.batchId() != null) throw gate.reject(p, "REPORTING_ORG_UNIT_DECIDE", "gr_org_unit_map", id.toString(), "government_reporting", "ORG_UNIT_PART_OF_FILE");
        if (v.proposedBy().equals(p.actor())) throw gate.reject(p, "REPORTING_ORG_UNIT_DECIDE", "gr_org_unit_map", id.toString(), "government_reporting", "SELF_APPROVAL");
        // Two sources writing to one unit at the receiver would overwrite each other's figures.
        if (target.equals("APPROVED") && !db.queryForList("select 1 from gr_org_unit_map m where m.tenant_id=? and m.recipient_ref=? and m.external_org_unit=? and m.source_ref<>? and " + IN_FORCE, Integer.class, p.scope().tenantId(), v.recipientRef(), v.externalOrgUnit(), v.sourceRef()).isEmpty())
            throw gate.reject(p, "REPORTING_ORG_UNIT_DECIDE", "gr_org_unit_map", id.toString(), "government_reporting", "ORG_UNIT_ALREADY_MAPPED");
        db.update("insert into gr_org_unit_map_event(tenant_id,map_id,state,actor,approval_ref) values (?,?,?,?,?)", p.scope().tenantId(), id, target, p.actor(), approvalRef);
        audit.record(p, "REPORTING_ORG_UNIT_DECIDE", "gr_org_unit_map", id.toString(), "government_reporting", target);
        return orgUnit(p, id);
    }

    /** usable narrows to the versions in force, for choosing one on a report. */
    @Transactional(readOnly = true)
    public Keyset.Page<OrgUnitView> orgUnitsPage(Principal p, String recipientRef, boolean usable, String cursor, Integer limit) {
        gate.require(p, "REPORTING_ORG_UNIT_LIST", READ);
        if (recipientRef != null) Check.match(recipientRef, Check.REF, "recipientRef");
        return Keyset.ofIds(db, "gr_org_unit_map m", "m.map_id", "m.created_at", " and (?::varchar is null or m.recipient_ref=?)" + (usable ? " and " + IN_FORCE : ""), p.scope().tenantId(), new Object[] { recipientRef, recipientRef }, cursor, limit, id -> orgUnit(p, id));
    }
    private static String normal(String ref) { return ref.startsWith("facility:") ? ref.toLowerCase(Locale.ROOT) : ref; }

    // ------------------------------------------------------------------ reports
    private void event(Principal p, UUID report, String state, String detail) {
        db.update("insert into gr_report_event(tenant_id,report_id,state,actor,detail) values (?,?,?,?,?)", p.scope().tenantId(), report, state, p.actor(), detail != null && detail.length() > 400 ? detail.substring(0, 400) : detail);
    }

    @Transactional
    public ReportView prepare(Principal p, UUID reportId, UUID mappingId, String period, String orgUnitRef, Instant dueAt) { return prepare(p, reportId, mappingId, period, orgUnitRef, dueAt, null); }

    /** A government report from a reviewed monthly facility malaria report. Every malaria figure the recipient gets must be one the reviewer approved, and still be what the records say. */
    @Transactional
    public ReportView prepareFromMalariaReport(Principal p, UUID reportId, UUID mappingId, UUID malariaReportId, Instant dueAt) {
        gate.require(p, "REPORTING_PREPARE", PREPARE);
        Check.required(reportId, "reportId"); Check.required(mappingId, "mappingId"); Check.required(malariaReportId, "malariaReportId");
        var found = db.query("select r.facility_ref,r.period_type,r.period,exists(select 1 from malaria_facility_report_event e where e.tenant_id=r.tenant_id and e.report_id=r.report_id and e.state='APPROVED')"
            + " and not exists(select 1 from malaria_facility_report n where n.tenant_id=r.tenant_id and n.facility_ref=r.facility_ref and n.period=r.period and n.version>r.version) from malaria_facility_report r where r.tenant_id=? and r.report_id=?",
            (rs, i) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getBoolean(4) }, p.scope().tenantId(), malariaReportId);
        if (found.isEmpty()) throw new FoundationExceptions.Missing();
        Object[] r = found.getFirst();
        String why = null, org = "facility:" + r[0];
        if (!db.queryForList("select 1 from gr_report where tenant_id=? and report_id=?", Integer.class, p.scope().tenantId(), reportId).isEmpty()) return prepare(p, reportId, mappingId, (String) r[2], org, dueAt, malariaReportId); // a replay, or refused as reused
        if (!(Boolean) r[3]) why = "MALARIA_REPORT_NOT_REVIEWED";
        else if (!r[1].equals("MONTH")) why = "MALARIA_REPORT_NOT_MONTHLY";
        else {
            Map<String, Long> reviewed = new HashMap<>();
            db.query("select indicator,value from malaria_facility_report_value where tenant_id=? and report_id=? and status='OK'", rs -> { reviewed.put(rs.getString(1), rs.getLong(2)); }, p.scope().tenantId(), malariaReportId);
            List<String> asked = mapping(p, mappingId).elements().stream().map(Element::indicatorKey).filter(MALARIA::containsKey).toList();
            if (asked.isEmpty() || !asked.stream().allMatch(k -> reviewed.containsKey(MALARIA.get(k)))) why = "MALARIA_REPORT_LACKS_FIGURE";
            else {
                var now = figures.read(p, org, YearMonth.parse((String) r[2]), Set.of()).values();
                if (!asked.stream().allMatch(k -> reviewed.get(MALARIA.get(k)).equals(now.get(k)))) why = "MALARIA_REPORT_OUTDATED";
            }
        }
        if (why != null) throw gate.reject(p, "REPORTING_PREPARE", "malaria_facility_report", malariaReportId.toString(), "government_reporting", why);
        return prepare(p, reportId, mappingId, (String) r[2], org, dueAt, malariaReportId);
    }
    /** Our name for a malaria figure in a government report, and in the facility malaria report. */
    private static final Map<String, String> MALARIA = Map.of("MALARIA_CONFIRMED_CASES", "CONFIRMED_CASES", "MALARIA_TESTED", "TESTED", "MALARIA_TESTED_POSITIVE", "TESTED_POSITIVE", "MALARIA_DEATHS", "DEATHS");

    public record MalariaSource(UUID reportId, String facilityCode, String period, int version) {}
    /** Reviewed monthly facility malaria reports that can become a government report: newest first, without their figures. */
    @Transactional(readOnly = true)
    public List<MalariaSource> malariaSources(Principal p) {
        gate.require(p, "REPORTING_MALARIA_SOURCES", PREPARE);
        return db.query("select r.report_id,(select s.official_code from facility_submission s where s.tenant_id=r.tenant_id and s.facility_ref=r.facility_ref order by s.revision desc limit 1),r.period,r.version from malaria_facility_report r"
            + " join malaria_facility_report_event e on e.tenant_id=r.tenant_id and e.report_id=r.report_id and e.state='APPROVED' where r.tenant_id=? and r.period_type='MONTH'"
            + " and not exists(select 1 from malaria_facility_report n where n.tenant_id=r.tenant_id and n.facility_ref=r.facility_ref and n.period=r.period and n.version>r.version) order by r.period desc,e.seq desc limit 200",
            (rs, i) -> new MalariaSource(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getInt(4)), p.scope().tenantId());
    }

    private ReportView prepare(Principal p, UUID reportId, UUID mappingId, String period, String orgUnitRef, Instant dueAt, UUID malariaReportId) {
        gate.require(p, "REPORTING_PREPARE", PREPARE);
        Check.required(reportId, "reportId"); Check.required(mappingId, "mappingId"); Check.match(period, java.util.regex.Pattern.compile("[0-9]{4}-(0[1-9]|1[0-2])"), "period"); Check.match(orgUnitRef, Check.REF, "orgUnitRef"); Check.match(orgUnitRef, ORG_UNIT, "orgUnitRef"); Check.required(dueAt, "dueAt");
        orgUnitRef = normal(orgUnitRef);
        // PostgreSQL keeps microseconds and rounds anything finer; store and compare exactly that, so an identical replay is never seen as different.
        dueAt = dueAt.truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        var prior = db.query("select mapping_id,period,org_unit_ref,due_at,malaria_report_id from gr_report where tenant_id=? and report_id=?", (rs, i) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getTimestamp(4).toInstant(), rs.getObject(5, UUID.class) }, p.scope().tenantId(), reportId);
        if (!prior.isEmpty()) {
            Object[] o = prior.getFirst();
            if (o[0].equals(mappingId) && o[1].equals(period) && o[2].equals(orgUnitRef) && ((Instant) o[3]).equals(dueAt) && Objects.equals(o[4], malariaReportId)) return report(p, reportId);
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        MappingView m = mapping(p, mappingId);
        if (!m.state().equals("APPROVED")) throw gate.reject(p, "REPORTING_PREPARE", "gr_mapping", mappingId.toString(), "government_reporting", "MAPPING_NOT_APPROVED");
        // One route per recipient, period and organisation unit: a second draft is a revision of the first, and no facility is counted in two reports.
        lock(p, "routes");
        for (String other : db.queryForList("select distinct org_unit_ref from gr_report where tenant_id=? and recipient_ref=? and period=?", String.class, p.scope().tenantId(), m.recipientRef(), period))
            if (figures.overlap(p, other, orgUnitRef)) throw new FoundationExceptions.Conflict("ROUTE_ALREADY_IN_USE");
        return create(p, reportId, m, period, orgUnitRef, dueAt, 1, null, malariaReportId);
    }

    /** A revision is a new version after the earlier one has a final outcome; the earlier version stays untouched. */
    @Transactional
    public ReportView revise(Principal p, UUID newReportId, UUID earlierId) { return revise(p, newReportId, earlierId, null); }

    /** A newer approved mapping for the same recipient may be named, so a report the receiver refused for its codes can be corrected. */
    @Transactional
    public ReportView revise(Principal p, UUID newReportId, UUID earlierId, UUID mappingId) {
        gate.require(p, "REPORTING_REVISE", PREPARE);
        Check.required(newReportId, "reportId"); Check.required(earlierId, "supersedes");
        var prior = db.query("select supersedes,mapping_id from gr_report where tenant_id=? and report_id=?", (rs, i) -> new UUID[] { rs.getObject(1, UUID.class), rs.getObject(2, UUID.class) }, p.scope().tenantId(), newReportId);
        if (!prior.isEmpty()) { if (earlierId.equals(prior.getFirst()[0]) && (mappingId == null || mappingId.equals(prior.getFirst()[1]))) return report(p, newReportId); throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        lock(p, "report:" + earlierId);
        ReportView old = report(p, earlierId);
        if (superseded(p, earlierId)) throw new FoundationExceptions.Conflict("ALREADY_REVISED");
        if (!Set.of("ACCEPTED", "RECONCILIATION_ERROR", "VALIDATION_FAILED", "VALIDATED", "SEND_FAILED").contains(old.state())) throw gate.reject(p, "REPORTING_REVISE", "gr_report", earlierId.toString(), "government_reporting", "NOT_FINAL");
        MappingView m = mapping(p, mappingId == null ? old.mappingId() : mappingId);
        if (!m.state().equals("APPROVED") || !m.recipientRef().equals(old.recipientRef())) throw gate.reject(p, "REPORTING_REVISE", "gr_mapping", m.mappingId().toString(), "government_reporting", "MAPPING_NOT_APPROVED");
        return create(p, newReportId, m, old.period(), old.orgUnitRef(), old.dueAt(), old.version() + 1, earlierId, null);
    }

    private boolean superseded(Principal p, UUID id) { return !db.queryForList("select 1 from gr_report where tenant_id=? and supersedes=?", Integer.class, p.scope().tenantId(), id).isEmpty(); }

    /** The whole organisation, an area of the published geography, or a facility named by its registry reference. A facility must be activated and licensed (CORE-03: an unverified facility cannot send official reports). */
    static final java.util.regex.Pattern ORG_UNIT = java.util.regex.Pattern.compile("(orgunit|area):[A-Za-z0-9_./#\\-]{1,180}|facility:[0-9a-fA-F]{8}-([0-9a-fA-F]{4}-){3}[0-9a-fA-F]{12}");
    private void requireEligibleFacility(Principal p, String action, UUID report, String orgUnitRef) {
        if (!orgUnitRef.startsWith("facility:")) return;
        if (!com.opeshealth.medisentria.foundation.facility.FacilityEligibility.eligible(db, p.scope().tenantId(), UUID.fromString(orgUnitRef.substring("facility:".length()))))
            throw gate.reject(p, action, "gr_report", report.toString(), "government_reporting", "FACILITY_NOT_ELIGIBLE");
    }

    private ReportView create(Principal p, UUID id, MappingView m, String period, String org, Instant due, int version, UUID supersedes, UUID malariaReportId) {
        requireEligibleFacility(p, "REPORTING_PREPARE", id, org);
        YearMonth month = YearMonth.parse(period);
        if (!month.isBefore(YearMonth.now())) throw gate.reject(p, "REPORTING_PREPARE", "gr_report", id.toString(), "government_reporting", "MONTH_NOT_FINISHED");
        if (org.startsWith("area:") && !figures.areaExists(p, org.substring(5))) throw gate.reject(p, "REPORTING_PREPARE", "gr_report", id.toString(), "government_reporting", "UNKNOWN_AREA");
        // Once a map exists for the recipient, free text is over: the unit must be one an approver confirmed.
        var unit = orgUnitInForce(p, m.recipientRef(), org);
        boolean mapped = needsMap(p, route(p, m.recipientRef()).orElseThrow(() -> gate.reject(p, "REPORTING_PREPARE", "gr_report", id.toString(), "government_reporting", "UNKNOWN_RECIPIENT")))
            || !db.queryForList("select 1 from gr_org_unit_map m where m.tenant_id=? and m.recipient_ref=? and " + APPROVED + " limit 1", Integer.class, p.scope().tenantId(), m.recipientRef()).isEmpty();
        if (mapped && unit.isEmpty()) throw gate.reject(p, "REPORTING_PREPARE", "gr_report", id.toString(), "government_reporting", "ORG_UNIT_NOT_MAPPED");
        // The recipient cannot place a facility it has no code for: either the report waits, or those facilities stay out of its figures and are named.
        Set<UUID> leftOut = new HashSet<>();
        if (mapped && !org.startsWith("facility:")) {
            Set<UUID> members = figures.members(p, org);
            leftOut.addAll(members);
            for (String ref : db.queryForList("select m.source_ref from gr_org_unit_map m where m.tenant_id=? and m.recipient_ref=? and m.source_ref like 'facility:%' and " + IN_FORCE, String.class, p.scope().tenantId(), m.recipientRef())) leftOut.remove(UUID.fromString(ref.substring(9)));
            if (!leftOut.isEmpty() && (leftOut.size() == members.size() || unmappedBlocks(p)))
                throw gate.reject(p, "REPORTING_PREPARE", "gr_report", id.toString(), "government_reporting", leftOut.size() == members.size() ? "NO_FACILITY_MAPPED" : "FACILITIES_NOT_MAPPED");
        }
        db.update("insert into gr_report(tenant_id,report_id,mapping_id,recipient_ref,period,org_unit_ref,due_at,version,supersedes,prepared_by,external_org_unit,org_unit_map_id,malaria_report_id) values (?,?,?,?,?,?,?,?,?,?,?,?,?)",
            p.scope().tenantId(), id, m.mappingId(), m.recipientRef(), period, org, java.sql.Timestamp.from(due), version, supersedes, p.actor(), unit.map(OrgUnitView::externalOrgUnit).orElse(null), unit.map(OrgUnitView::mapId).orElse(null), malariaReportId);
        var read = figures.read(p, org, month, leftOut);
        for (Element e : m.elements()) db.update("insert into gr_report_value(tenant_id,report_id,indicator_key,element_ref,value) values (?,?,?,?,?)", p.scope().tenantId(), id, e.indicatorKey(), e.elementRef(), read.values().get(e.indicatorKey()));
        // The roster belongs to the moment the figures were read: a facility that reports later is not in them.
        db.update("insert into gr_report_roster(tenant_id,report_id,expected,complete,not_registered,missing_codes,left_out,left_out_codes) values (?,?,?,?,?,?::varchar[],?,?::varchar[])",
            p.scope().tenantId(), id, read.roster().expected(), read.roster().complete(), read.roster().notRegistered(), read.roster().missing().toArray(String[]::new), leftOut.size(), read.roster().leftOut().toArray(String[]::new));
        event(p, id, "DRAFT", null);
        audit.record(p, "REPORTING_PREPARE", "gr_report", id.toString(), "government_reporting", "DRAFT_V" + version);
        return report(p, id);
    }

    @Transactional
    public ReportView validate(Principal p, UUID id) {
        gate.require(p, "REPORTING_VALIDATE", PREPARE);
        ReportView v = report(p, id);
        if (!v.state().equals("DRAFT")) { if (Set.of("VALIDATED", "VALIDATION_FAILED").contains(v.state())) return v; throw new FoundationExceptions.Conflict("INVALID_STATE_" + v.state()); }
        List<String> missing = v.values().stream().filter(x -> x.value() == null).map(ValueView::indicatorKey).toList();
        if (missing.isEmpty()) { event(p, id, "VALIDATED", null); audit.record(p, "REPORTING_VALIDATE", "gr_report", id.toString(), "government_reporting", "VALIDATED"); }
        else { event(p, id, "VALIDATION_FAILED", "INCOMPLETE_TOTALS: " + String.join(", ", missing)); audit.record(p, "REPORTING_VALIDATE", "gr_report", id.toString(), "government_reporting", "INCOMPLETE_TOTALS"); }
        return report(p, id);
    }

    private static final Map<String, Set<String>> DECISIONS = Map.of("SMALL_COUNTS", Set.of("WITHHOLD", "SEND_WITH_BASIS"), "ZERO_ATTESTATION", Set.of("ATTESTED"), "ROSTER", Set.of("SEND_PARTIAL"));

    /**
     * One named decision that approval depends on. The preparer attests that zeros are true zeros; a reviewer other than the preparer decides what happens to small totals and whether a report
     * without all expected facilities may go out as a partial one. The basis names the legal ground or the evidence.
     */
    @Transactional
    public ReportView decide(Principal p, UUID id, UUID decisionId, String kind, String decision, String basisRef) {
        Check.required(id, "reportId"); Check.required(decisionId, "decisionId"); Check.in(kind, DECISIONS.keySet(), "kind"); Check.in(decision, DECISIONS.get(kind), "decision"); Check.match(basisRef, Check.REF, "basisRef");
        String action = kind.equals("ZERO_ATTESTATION") ? "REPORTING_ZERO_ATTEST" : kind.equals("SMALL_COUNTS") ? "REPORTING_SMALL_COUNTS_DECIDE" : "REPORTING_ROSTER_DECIDE";
        gate.require(p, action, kind.equals("ZERO_ATTESTATION") ? PREPARE : REVIEW);
        lock(p, "report:" + id);
        ReportView v = report(p, id);
        var prior = db.query("select report_id,kind,decision,basis_ref,actor from gr_report_decision where tenant_id=? and decision_id=?", (rs, i) -> List.of(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5)), p.scope().tenantId(), decisionId);
        if (!prior.isEmpty()) { if (prior.getFirst().equals(List.of(id.toString(), kind, decision, basisRef, p.actor()))) return v; throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        if (!v.state().equals("VALIDATED")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + v.state());
        if (!kind.equals("ZERO_ATTESTATION") && v.preparedBy().equals(p.actor())) throw gate.reject(p, action, "gr_report", id.toString(), "government_reporting", "SELF_REVIEW_REPORT");
        List<String> keys = switch (kind) { case "SMALL_COUNTS" -> v.review().smallCounts(); case "ZERO_ATTESTATION" -> v.review().zeros(); default -> List.of(); };
        if (kind.equals("ROSTER") ? full(v.review().roster()) : keys.isEmpty()) throw gate.reject(p, action, "gr_report", id.toString(), "government_reporting", "NOTHING_TO_DECIDE");
        if (decision.equals("WITHHOLD") && keys.size() == v.values().size()) throw gate.reject(p, action, "gr_report", id.toString(), "government_reporting", "ALL_FIGURES_WITHHELD");
        db.update("insert into gr_report_decision(tenant_id,decision_id,report_id,kind,decision,basis_ref,indicator_keys,actor) values (?,?,?,?,?,?,?::varchar[],?)", p.scope().tenantId(), decisionId, id, kind, decision, basisRef, keys.toArray(String[]::new), p.actor());
        audit.record(p, action, "gr_report", id.toString(), "government_reporting", decision);
        return report(p, id);
    }
    private static boolean full(RosterView r) { return r != null && r.expected() > 0 && r.complete() == r.expected(); }

    @Transactional
    public ReportView approve(Principal p, UUID id) {
        gate.require(p, "REPORTING_APPROVE", REVIEW);
        lock(p, "report:" + id);
        ReportView v = report(p, id);
        if (v.state().equals("APPROVED")) return v;
        if (!v.state().equals("VALIDATED")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + v.state());
        if (v.preparedBy().equals(p.actor())) throw gate.reject(p, "REPORTING_APPROVE", "gr_report", id.toString(), "government_reporting", "SELF_REVIEW_REPORT");
        if (superseded(p, id)) throw new FoundationExceptions.Conflict("ALREADY_REVISED");
        if (!v.review().outstanding().isEmpty()) throw gate.reject(p, "REPORTING_APPROVE", "gr_report", id.toString(), "government_reporting", v.review().outstanding().getFirst());
        event(p, id, "APPROVED", null);
        audit.record(p, "REPORTING_APPROVE", "gr_report", id.toString(), "government_reporting", "APPROVED");
        return report(p, id);
    }

    /** How long a send may still be running; longer than an adapter can wait for its answers. */
    private static final String SEND_GRACE = "interval '10 minutes'";

    private Submission submission(ReportView v) {
        Map<String, Long> payload = new TreeMap<>();
        for (ValueView x : v.values()) if (!v.withheld().contains(x.indicatorKey())) payload.put(x.elementRef(), x.value());
        List<String> en = new ArrayList<>(), fr = new ArrayList<>();
        RosterView r = v.review().roster();
        if (!full(r)) { en.add(r == null ? "expected facilities not known" : r.complete() + " of " + r.expected() + " expected facilities"); fr.add(r == null ? "formations attendues inconnues" : r.complete() + " formations sur " + r.expected() + " attendues"); }
        if (r != null && r.leftOutCount() > 0) { en.add(r.leftOutCount() + " facilities without a recipient code left out"); fr.add(r.leftOutCount() + " formations sans code du destinataire non comprises"); }
        if (!v.withheld().isEmpty()) { en.add(v.withheld().size() + " small totals withheld"); fr.add(v.withheld().size() + " petits totaux non transmis"); }
        String label = en.isEmpty() ? null : "Partial report: " + String.join(", ", en) + " / Rapport partiel : " + String.join(", ", fr);
        return new Submission(v.recipientRef(), v.period(), v.orgUnitRef(), v.externalOrgUnit(), v.version(), payload, "report:" + v.reportId(), label);
    }
    private GovernmentReportingAdapter adapter(Principal p, ReportView v) { return route(p, v.recipientRef()).orElseThrow(() -> new FoundationExceptions.Conflict("UNKNOWN_RECIPIENT")); }

    /**
     * Three steps, so that no database transaction waits for a network: the attempt is claimed and committed as "outcome unknown", the receiver is contacted, the answer is recorded.
     * A crash in between leaves the report at "outcome unknown", which only reconciliation can resolve; it is never sent again on a guess.
     */
    public ReportView send(Principal p, UUID id, UUID attemptId) {
        Check.required(id, "reportId"); Check.required(attemptId, "attemptId");
        ReportView before = tx.execute(st -> {
            gate.require(p, "REPORTING_SEND", SEND);
            lock(p, "report:" + id);
            var prior = db.queryForList("select report_id from gr_attempt_claim where tenant_id=? and attempt_id=? union select report_id from gr_attempt where tenant_id=? and attempt_id=?", UUID.class, p.scope().tenantId(), attemptId, p.scope().tenantId(), attemptId);
            if (!prior.isEmpty()) { if (prior.getFirst().equals(id)) return null; throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
            ReportView v = report(p, id);
            if (!Set.of("APPROVED", "SEND_FAILED").contains(v.state())) throw gate.reject(p, "REPORTING_SEND", "gr_report", id.toString(), "government_reporting", "NOT_APPROVED_FOR_SENDING");
            if (superseded(p, id)) throw new FoundationExceptions.Conflict("ALREADY_REVISED");
            requireEligibleFacility(p, "REPORTING_SEND", id, v.orgUnitRef()); // the licence may have lapsed since the draft
            adapter(p, v);
            db.update("insert into gr_attempt_claim(tenant_id,attempt_id,report_id,sent_by) values (?,?,?,?)", p.scope().tenantId(), attemptId, id, p.actor());
            event(p, id, "OUTCOME_UNKNOWN", "Sending started; no answer recorded yet");
            audit.record(p, "REPORTING_SEND", "gr_report", id.toString(), "government_reporting", "STARTED");
            return v;
        });
        if (before == null) return tx.execute(st -> { gate.require(p, "REPORTING_READ", READ); return report(p, id); });
        Response r;
        try { r = adapter(p, before).submit(submission(before)); }
        catch (RuntimeException e) { r = new Response(0, null, null, null, null, null, Outcome.UNKNOWN, List.of()); }
        Response a = r;
        return tx.execute(st -> {
            DatabaseScope.bind(db, p.scope()); // recording what already happened must not depend on a permission that may have ended meanwhile
            lock(p, "report:" + id);
            db.update("insert into gr_attempt(tenant_id,attempt_id,report_id,http_status,receipt_ref,imported,updated,ignored,conflicts,outcome,notes,sent_by) values (?,?,?,?,?,?,?,?,?,?,?::varchar[],?)",
                p.scope().tenantId(), attemptId, id, a.httpStatus(), a.receiptRef(), a.imported(), a.updated(), a.ignored(), a.conflicts(), a.outcome().name(), a.notes().toArray(String[]::new), p.actor());
            String state = switch (a.outcome()) { case SENT -> "SENT"; case REFUSED -> "SEND_FAILED"; case UNKNOWN -> "OUTCOME_UNKNOWN"; };
            event(p, id, state, a.outcome() == Outcome.SENT ? "HTTP " + a.httpStatus() + " received; not yet reconciled" : a.httpStatus() == 0 ? (a.outcome() == Outcome.UNKNOWN ? "No clear answer; reconcile before anything else" : "Not sent") : "HTTP " + a.httpStatus());
            audit.record(p, "REPORTING_SEND", "gr_report", id.toString(), "government_reporting", state);
            return report(p, id);
        });
    }

    /**
     * Settles a sent report. Where the receiver can be asked what it holds, that is compared with what was sent; otherwise its import summary must be complete and receipted.
     * After a send without a clear answer, a receiver that holds nothing means it can be sent again.
     */
    public ReportView reconcile(Principal p, UUID id) {
        ReportView before = tx.execute(st -> {
            gate.require(p, "REPORTING_RECONCILE", SEND);
            ReportView v = report(p, id);
            if (Set.of("ACCEPTED", "RECONCILIATION_ERROR").contains(v.state())) return v;
            if (!Set.of("SENT", "OUTCOME_UNKNOWN").contains(v.state())) throw gate.reject(p, "REPORTING_RECONCILE", "gr_report", id.toString(), "government_reporting", "NOTHING_TO_RECONCILE");
            if (!db.queryForList("select 1 from gr_attempt_claim c where c.tenant_id=? and c.report_id=? and c.occurred_at>clock_timestamp()-" + SEND_GRACE + " and not exists(select 1 from gr_attempt a where a.tenant_id=c.tenant_id and a.attempt_id=c.attempt_id)", Integer.class, p.scope().tenantId(), id).isEmpty())
                throw new FoundationExceptions.Conflict("SEND_IN_PROGRESS");
            adapter(p, v);
            return v;
        });
        if (Set.of("ACCEPTED", "RECONCILIATION_ERROR").contains(before.state())) return before;
        Submission sent = submission(before);
        ReadBack held;
        try { held = adapter(p, before).readBack(sent); } catch (RuntimeException e) { held = new ReadBack(Match.UNAVAILABLE, List.of()); }
        ReadBack rb = held;
        ReportView after = tx.execute(st -> {
            gate.require(p, "REPORTING_RECONCILE", SEND);
            lock(p, "report:" + id);
            ReportView v = report(p, id);
            if (!v.state().equals(before.state()) || v.attempts().size() != before.attempts().size()) return v; // someone else settled it meanwhile
            if (rb != null && rb.match() == Match.UNAVAILABLE) { audit.record(p, "REPORTING_RECONCILE", "gr_report", id.toString(), "government_reporting", "RECEIVER_UNAVAILABLE"); return null; }
            boolean unknown = v.state().equals("OUTCOME_UNKNOWN");
            AttemptView a = v.attempts().isEmpty() || unknown && !"UNKNOWN".equals(v.attempts().getLast().outcome()) ? null : v.attempts().getLast();
            String state;
            if (rb != null && unknown && rb.match() == Match.NONE) { state = "SEND_FAILED"; event(p, id, state, "The receiver holds none of these figures; the report can be sent again"); }
            else {
                List<String> problems = rb == null ? summaryProblems(a, sent.valuesByElement().size()) : new ArrayList<>(rb.match() == Match.SAME ? List.of() : rb.notes());
                if (rb != null && rb.match() != Match.SAME && problems.isEmpty()) problems.add("the receiver holds different figures");
                if (rb != null && a != null && a.conflicts() != null && a.conflicts() > 0) problems.add(a.conflicts() + " conflicts");
                state = problems.isEmpty() ? "ACCEPTED" : "RECONCILIATION_ERROR";
                event(p, id, state, !problems.isEmpty() ? String.join("; ", problems) : rb != null ? "The receiver holds exactly the figures that were sent" : "receipt " + a.receiptRef());
            }
            audit.record(p, "REPORTING_RECONCILE", "gr_report", id.toString(), "government_reporting", state);
            return report(p, id);
        });
        if (after == null) throw new FoundationExceptions.Unavailable("RECEIVER_UNAVAILABLE");
        return after;
    }
    private static List<String> summaryProblems(AttemptView a, int expected) {
        List<String> problems = new ArrayList<>();
        if (a == null) { problems.add("no answer was recorded"); return problems; }
        if (a.receiptRef() == null || a.receiptRef().isBlank()) problems.add("no receipt");
        if (a.imported() == null || a.imported() != expected) problems.add("imported " + a.imported() + " of " + expected);
        if (a.ignored() != null && a.ignored() > 0) problems.add(a.ignored() + " ignored");
        if (a.conflicts() != null && a.conflicts() > 0) problems.add(a.conflicts() + " conflicts");
        return problems;
    }

    @Transactional(readOnly = true)
    public ReportView detail(Principal p, UUID id) { gate.require(p, "REPORTING_READ", READ); return report(p, id); }

    /** Every row, read page by page (reports and in-process callers); the web reads listPage. */
    @Transactional(readOnly = true)
    public List<ReportView> list(Principal p) { return Keyset.all((c, n) -> listPage(p, c, n)); }

    @Transactional(readOnly = true)
    public Keyset.Page<ReportView> listPage(Principal p, String cursor, Integer limit) { return listPage(p, ListFilter.NONE, cursor, limit); }

    /** The list narrowed by period, status and search; the filter only narrows what the caller may already read. */
    @Transactional(readOnly = true)
    public Keyset.Page<ReportView> listPage(Principal p, ListFilter filter, String cursor, Integer limit) {
        gate.require(p, "REPORTING_LIST", READ);
        return Keyset.filteredIds(db, "gr_report", "report_id", "created_at", "created_at", p.scope().tenantId(), filter, cursor, limit, id -> report(p, id), v -> filter.keep(v.state(), v.recipientRef(), v.period(), v.orgUnitRef()));
    }

    @Transactional(readOnly = true)
    public Summary summary(Principal p) { return summary(p, null, null); }
    /** first and last: the months the reports are about (2026-01), both included; either may be left out. */
    @Transactional(readOnly = true)
    public Summary summary(Principal p, String first, String last) {
        gate.require(p, "REPORTING_SUMMARY", READ);
        String a = Months.optional(first, "periodStart"), b = Months.optional(last, "periodEnd");
        if (a != null && b != null) Months.between(a, b);
        Map<String, Long> n = new HashMap<>();
        long[] onTime = new long[1];
        // A report is on time when its last attempt was; one accepted without any attempt is counted as accepted only.
        db.query("select st,count(*),count(*) filter (where st='ACCEPTED' and last<=due_at) from (select r.due_at,(select e.state from gr_report_event e where e.tenant_id=r.tenant_id and e.report_id=r.report_id order by e.seq desc limit 1) as st,"
            + "(select a.occurred_at from gr_attempt a where a.tenant_id=r.tenant_id and a.report_id=r.report_id order by a.seq desc limit 1) as last from gr_report r where r.tenant_id=? and (?::varchar is null or r.period>=?) and (?::varchar is null or r.period<=?)) x group by 1",
            rs -> { n.put(rs.getString(1), rs.getLong(2)); onTime[0] += rs.getLong(3); }, p.scope().tenantId(), a, a, b, b);
        java.util.function.ToLongFunction<String> of = s -> n.getOrDefault(s, 0L);
        return new Summary(of.applyAsLong("DRAFT"), of.applyAsLong("VALIDATED"), of.applyAsLong("VALIDATION_FAILED"), of.applyAsLong("APPROVED"), of.applyAsLong("SEND_FAILED"), of.applyAsLong("SENT"),
            of.applyAsLong("ACCEPTED"), onTime[0], of.applyAsLong("RECONCILIATION_ERROR"), of.applyAsLong("OUTCOME_UNKNOWN"));
    }

    private ReportView report(Principal p, UUID id) {
        var head = db.query("select mapping_id,recipient_ref,period,org_unit_ref,due_at,version,supersedes,prepared_by,external_org_unit,malaria_report_id from gr_report where tenant_id=? and report_id=?",
            (rs, i) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getTimestamp(5).toInstant(), rs.getInt(6), rs.getObject(7, UUID.class), rs.getString(8), rs.getString(9), rs.getObject(10, UUID.class) }, p.scope().tenantId(), id);
        if (head.isEmpty()) throw new FoundationExceptions.Missing();
        Object[] h = head.getFirst();
        var ev = db.query("select state,detail from gr_report_event where tenant_id=? and report_id=? order by seq desc limit 1", (rs, i) -> new String[] { rs.getString(1), rs.getString(2) }, p.scope().tenantId(), id).getFirst();
        var vals = db.query("select indicator_key,element_ref,value from gr_report_value where tenant_id=? and report_id=? order by indicator_key", (rs, i) -> new ValueView(rs.getString(1), rs.getString(2), (Long) rs.getObject(3)), p.scope().tenantId(), id);
        var att = db.query("select attempt_id,http_status,receipt_ref,imported,updated,ignored,conflicts,outcome,notes,occurred_at from gr_attempt where tenant_id=? and report_id=? order by seq",
            (rs, i) -> new AttemptView(rs.getObject(1, UUID.class), rs.getInt(2), rs.getString(3), (Integer) rs.getObject(4), (Integer) rs.getObject(5), (Integer) rs.getObject(6), (Integer) rs.getObject(7), rs.getString(8), texts(rs.getArray(9)), rs.getTimestamp(10).toInstant()), p.scope().tenantId(), id);
        ReviewView review = review(p, id, vals);
        return new ReportView(id, (UUID) h[0], (String) h[1], (String) h[2], (String) h[3], (Instant) h[4], (Integer) h[5], (UUID) h[6], ev[0], ev[1], (String) h[7], vals, att, (String) h[8],
            review.decisions().stream().anyMatch(d -> d.decision().equals("SEND_PARTIAL")) || !withheld(review).isEmpty(), withheld(review), review, (UUID) h[9]);
    }
    private static List<String> texts(java.sql.Array a) throws java.sql.SQLException { return a == null ? List.of() : List.of((String[]) a.getArray()); }
    private static Optional<DecisionView> last(List<DecisionView> all, String kind) { return all.stream().filter(d -> d.kind().equals(kind)).reduce((x, y) -> y); }
    private static List<String> withheld(ReviewView r) { return last(r.decisions(), "SMALL_COUNTS").filter(d -> d.decision().equals("WITHHOLD")).map(DecisionView::indicatorKeys).orElse(List.of()); }

    private ReviewView review(Principal p, UUID id, List<ValueView> values) {
        UUID t = p.scope().tenantId();
        int threshold = Settings.smallCountThreshold(db, t);
        Map<String, Long> raw = new LinkedHashMap<>();
        values.forEach(v -> raw.put(v.indicatorKey(), v.value()));
        // Together with a small total goes every total it could be worked out from.
        List<String> small = Disclosure.apply(raw, threshold).stream().filter(f -> f.status().equals("SUPPRESSED")).map(Disclosure.Figure::key).toList();
        List<String> zeros = values.stream().filter(v -> v.value() != null && v.value() == 0).map(ValueView::indicatorKey).toList();
        RosterView roster = db.query("select expected,complete,not_registered,missing_codes,left_out,left_out_codes from gr_report_roster where tenant_id=? and report_id=?", (rs, i) -> new RosterView(rs.getInt(1), rs.getInt(2), rs.getInt(3), texts(rs.getArray(4)), rs.getInt(5), texts(rs.getArray(6))), t, id).stream().findFirst().orElse(null);
        List<DecisionView> decisions = db.query("select decision_id,kind,decision,basis_ref,indicator_keys,actor,occurred_at from gr_report_decision where tenant_id=? and report_id=? order by seq",
            (rs, i) -> new DecisionView(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), texts(rs.getArray(5)), rs.getString(6), rs.getTimestamp(7).toInstant()), t, id);
        List<String> open = new ArrayList<>();
        if (!last(decisions, "ZERO_ATTESTATION").map(DecisionView::indicatorKeys).orElse(List.of()).containsAll(zeros)) open.add("ZEROS_NOT_ATTESTED");
        if (!last(decisions, "SMALL_COUNTS").map(DecisionView::indicatorKeys).orElse(List.of()).containsAll(small)) open.add("SMALL_COUNTS_UNDECIDED"); // also when the threshold was raised since
        if (!full(roster) && last(decisions, "ROSTER").isEmpty()) open.add("ROSTER_UNDECIDED");
        return new ReviewView(threshold, small, zeros, roster, decisions, open);
    }
}

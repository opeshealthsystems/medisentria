package com.opeshealth.medisentria.reporting;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import com.opeshealth.medisentria.reporting.GovernmentReportingAdapter.Response;
import com.opeshealth.medisentria.reporting.GovernmentReportingAdapter.Submission;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * MS-34 government reporting. Invariants: official elements come only from an approved mapping; incomplete totals are refused at validation
 * (a figure whose source has nothing configured is missing, not zero); a report is approved by someone other than its preparer; there is one
 * route per recipient and period (a change is a new version); and a 2xx response is only "sent": acceptance needs the receiver's import
 * summary to match what was sent. Everything is append-only.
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
    public record AttemptView(UUID attemptId, int httpStatus, String receiptRef, Integer imported, Integer ignored, Integer conflicts, Instant occurredAt) {}
    public record ReportView(UUID reportId, UUID mappingId, String recipientRef, String period, String orgUnitRef, Instant dueAt, int version, UUID supersedes, String state, String detail,
                             String preparedBy, List<ValueView> values, List<AttemptView> attempts) {}
    public record Summary(long drafts, long validated, long validationFailed, long approved, long sendFailed, long awaitingReconciliation, long accepted, long acceptedOnTime, long reconciliationErrors) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    private final Indicators indicators;
    private final List<GovernmentReportingAdapter> adapters;
    public GovernmentReportingService(JdbcTemplate db, Gate gate, AuditService audit, Indicators indicators, List<GovernmentReportingAdapter> adapters) {
        this.db = db; this.gate = gate; this.audit = audit; this.indicators = indicators; this.adapters = adapters;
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
        for (Element e : c.elements()) { Check.required(e, "element"); Check.in(e.indicatorKey(), new HashSet<>(Indicators.KEYS), "indicatorKey"); Check.match(e.elementRef(), Check.REF, "elementRef"); if (!seen.add(e.indicatorKey())) throw new IllegalArgumentException("Invalid elements"); }
        var existing = db.queryForList("select 1 from gr_mapping where tenant_id=? and mapping_id=?", Integer.class, p.scope().tenantId(), c.mappingId());
        if (!existing.isEmpty()) {
            MappingView o = mapping(p, c.mappingId());
            if (o.versionLabel().equals(c.versionLabel()) && o.recipientRef().equals(c.recipientRef()) && new HashSet<>(o.elements()).equals(new HashSet<>(c.elements()))) return o;
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        if (adapters.stream().noneMatch(a -> a.supports(c.recipientRef()))) throw gate.reject(p, "REPORTING_MAPPING_PROPOSE", "gr_mapping", c.mappingId().toString(), "government_reporting", "UNKNOWN_RECIPIENT");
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

    // ------------------------------------------------------------------ reports
    private void event(Principal p, UUID report, String state, String detail) {
        db.update("insert into gr_report_event(tenant_id,report_id,state,actor,detail) values (?,?,?,?,?)", p.scope().tenantId(), report, state, p.actor(), detail);
    }

    @Transactional
    public ReportView prepare(Principal p, UUID reportId, UUID mappingId, String period, String orgUnitRef, Instant dueAt) {
        gate.require(p, "REPORTING_PREPARE", PREPARE);
        Check.required(reportId, "reportId"); Check.required(mappingId, "mappingId"); Check.match(period, java.util.regex.Pattern.compile("[0-9]{4}-(0[1-9]|1[0-2])"), "period"); Check.match(orgUnitRef, Check.REF, "orgUnitRef"); Check.match(orgUnitRef, ORG_UNIT, "orgUnitRef"); Check.required(dueAt, "dueAt");
        // PostgreSQL keeps microseconds and rounds anything finer; store and compare exactly that, so an identical replay is never seen as different.
        dueAt = dueAt.truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        var prior = db.query("select mapping_id,period,org_unit_ref,due_at from gr_report where tenant_id=? and report_id=?", (rs, i) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getTimestamp(4).toInstant() }, p.scope().tenantId(), reportId);
        if (!prior.isEmpty()) {
            Object[] o = prior.getFirst();
            if (o[0].equals(mappingId) && o[1].equals(period) && o[2].equals(orgUnitRef) && ((Instant) o[3]).equals(dueAt)) return report(p, reportId);
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        MappingView m = mapping(p, mappingId);
        if (!m.state().equals("APPROVED")) throw gate.reject(p, "REPORTING_PREPARE", "gr_mapping", mappingId.toString(), "government_reporting", "MAPPING_NOT_APPROVED");
        // One route per recipient and period: a second draft is a revision of the first, never a parallel report.
        if (!db.queryForList("select 1 from gr_report where tenant_id=? and recipient_ref=? and period=?", Integer.class, p.scope().tenantId(), m.recipientRef(), period).isEmpty()) throw new FoundationExceptions.Conflict("ROUTE_ALREADY_IN_USE");
        return create(p, reportId, m, period, orgUnitRef, dueAt, 1, null);
    }

    /** A revision is a new version after the earlier one has a final outcome; the earlier version stays untouched. */
    @Transactional
    public ReportView revise(Principal p, UUID newReportId, UUID earlierId) {
        gate.require(p, "REPORTING_REVISE", PREPARE);
        Check.required(newReportId, "reportId"); Check.required(earlierId, "supersedes");
        var prior = db.query("select supersedes from gr_report where tenant_id=? and report_id=?", (rs, i) -> rs.getObject(1, UUID.class), p.scope().tenantId(), newReportId);
        if (!prior.isEmpty()) { if (earlierId.equals(prior.getFirst())) return report(p, newReportId); throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        ReportView old = report(p, earlierId);
        if (!db.queryForList("select 1 from gr_report where tenant_id=? and supersedes=?", Integer.class, p.scope().tenantId(), earlierId).isEmpty()) throw new FoundationExceptions.Conflict("ALREADY_REVISED");
        if (!Set.of("ACCEPTED", "RECONCILIATION_ERROR", "VALIDATION_FAILED").contains(old.state())) throw gate.reject(p, "REPORTING_REVISE", "gr_report", earlierId.toString(), "government_reporting", "NOT_FINAL");
        return create(p, newReportId, mapping(p, old.mappingId()), old.period(), old.orgUnitRef(), old.dueAt(), old.version() + 1, earlierId);
    }

    /** A national or district label, or a facility named by its registry reference. A facility must be activated and licensed (CORE-03: an unverified facility cannot send official reports). */
    private static final java.util.regex.Pattern ORG_UNIT = java.util.regex.Pattern.compile("(orgunit|area):[A-Za-z0-9_./#\\-]{1,180}|facility:[0-9a-fA-F]{8}-([0-9a-fA-F]{4}-){3}[0-9a-fA-F]{12}");
    private void requireEligibleFacility(Principal p, String action, UUID report, String orgUnitRef) {
        if (!orgUnitRef.startsWith("facility:")) return;
        if (!com.opeshealth.medisentria.foundation.facility.FacilityEligibility.eligible(db, p.scope().tenantId(), UUID.fromString(orgUnitRef.substring("facility:".length()))))
            throw gate.reject(p, action, "gr_report", report.toString(), "government_reporting", "FACILITY_NOT_ELIGIBLE");
    }

    private ReportView create(Principal p, UUID id, MappingView m, String period, String org, Instant due, int version, UUID supersedes) {
        requireEligibleFacility(p, "REPORTING_PREPARE", id, org);
        db.update("insert into gr_report(tenant_id,report_id,mapping_id,recipient_ref,period,org_unit_ref,due_at,version,supersedes,prepared_by) values (?,?,?,?,?,?,?,?,?,?)",
            p.scope().tenantId(), id, m.mappingId(), m.recipientRef(), period, org, java.sql.Timestamp.from(due), version, supersedes, p.actor());
        Map<String, Long> now = indicators.current(p);
        for (Element e : m.elements()) db.update("insert into gr_report_value(tenant_id,report_id,indicator_key,element_ref,value) values (?,?,?,?,?)", p.scope().tenantId(), id, e.indicatorKey(), e.elementRef(), now.get(e.indicatorKey()));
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

    @Transactional
    public ReportView approve(Principal p, UUID id) {
        gate.require(p, "REPORTING_APPROVE", REVIEW);
        ReportView v = report(p, id);
        if (v.state().equals("APPROVED")) return v;
        if (!v.state().equals("VALIDATED")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + v.state());
        if (v.preparedBy().equals(p.actor())) throw gate.reject(p, "REPORTING_APPROVE", "gr_report", id.toString(), "government_reporting", "SELF_REVIEW_REPORT");
        event(p, id, "APPROVED", null);
        audit.record(p, "REPORTING_APPROVE", "gr_report", id.toString(), "government_reporting", "APPROVED");
        return report(p, id);
    }

    @Transactional
    public ReportView send(Principal p, UUID id, UUID attemptId) {
        gate.require(p, "REPORTING_SEND", SEND);
        Check.required(id, "reportId"); Check.required(attemptId, "attemptId");
        var prior = db.queryForList("select report_id from gr_attempt where tenant_id=? and attempt_id=?", UUID.class, p.scope().tenantId(), attemptId);
        if (!prior.isEmpty()) { if (prior.getFirst().equals(id)) return report(p, id); throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        ReportView v = report(p, id);
        if (!Set.of("APPROVED", "SEND_FAILED").contains(v.state())) throw gate.reject(p, "REPORTING_SEND", "gr_report", id.toString(), "government_reporting", "NOT_APPROVED_FOR_SENDING");
        requireEligibleFacility(p, "REPORTING_SEND", id, v.orgUnitRef()); // the licence may have lapsed since the draft
        GovernmentReportingAdapter adapter = adapters.stream().filter(a -> a.supports(v.recipientRef())).findFirst().orElseThrow(() -> new FoundationExceptions.Conflict("UNKNOWN_RECIPIENT"));
        Map<String, Long> payload = new TreeMap<>();
        for (ValueView x : v.values()) payload.put(x.elementRef(), x.value());
        Response r;
        try { r = adapter.submit(new Submission(v.recipientRef(), v.period(), v.orgUnitRef(), v.version(), payload)); }
        catch (RuntimeException e) { r = new Response(0, null, null, null, null); }
        db.update("insert into gr_attempt(tenant_id,attempt_id,report_id,http_status,receipt_ref,imported,ignored,conflicts,sent_by) values (?,?,?,?,?,?,?,?,?)",
            p.scope().tenantId(), attemptId, id, r.httpStatus(), r.receiptRef(), r.imported(), r.ignored(), r.conflicts(), p.actor());
        boolean ok = r.httpStatus() >= 200 && r.httpStatus() < 300;
        event(p, id, ok ? "SENT" : "SEND_FAILED", ok ? "HTTP " + r.httpStatus() + " received; not yet reconciled" : "HTTP " + r.httpStatus());
        audit.record(p, "REPORTING_SEND", "gr_report", id.toString(), "government_reporting", ok ? "SENT" : "SEND_FAILED");
        return report(p, id);
    }

    /** Compares the receiver's import summary with what was sent. Only a complete, receipted import is acceptance. */
    @Transactional
    public ReportView reconcile(Principal p, UUID id) {
        gate.require(p, "REPORTING_RECONCILE", SEND);
        ReportView v = report(p, id);
        if (Set.of("ACCEPTED", "RECONCILIATION_ERROR").contains(v.state())) return v;
        if (!v.state().equals("SENT")) throw gate.reject(p, "REPORTING_RECONCILE", "gr_report", id.toString(), "government_reporting", "NOTHING_TO_RECONCILE");
        AttemptView a = v.attempts().getLast();
        int expected = v.values().size();
        List<String> problems = new ArrayList<>();
        if (a.receiptRef() == null || a.receiptRef().isBlank()) problems.add("no receipt");
        if (a.imported() == null || a.imported() != expected) problems.add("imported " + a.imported() + " of " + expected);
        if (a.ignored() != null && a.ignored() > 0) problems.add(a.ignored() + " ignored");
        if (a.conflicts() != null && a.conflicts() > 0) problems.add(a.conflicts() + " conflicts");
        if (problems.isEmpty()) event(p, id, "ACCEPTED", "receipt " + a.receiptRef());
        else event(p, id, "RECONCILIATION_ERROR", String.join("; ", problems));
        audit.record(p, "REPORTING_RECONCILE", "gr_report", id.toString(), "government_reporting", problems.isEmpty() ? "ACCEPTED" : "RECONCILIATION_ERROR");
        return report(p, id);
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
    public Summary summary(Principal p) {
        gate.require(p, "REPORTING_SUMMARY", READ);
        Map<String, Long> n = new HashMap<>();
        long[] onTime = new long[1];
        // A report is on time when its last attempt was; one accepted without any attempt is counted as accepted only.
        db.query("select st,count(*),count(*) filter (where st='ACCEPTED' and last<=due_at) from (select r.due_at,(select e.state from gr_report_event e where e.tenant_id=r.tenant_id and e.report_id=r.report_id order by e.seq desc limit 1) as st,"
            + "(select a.occurred_at from gr_attempt a where a.tenant_id=r.tenant_id and a.report_id=r.report_id order by a.seq desc limit 1) as last from gr_report r where r.tenant_id=?) x group by 1",
            rs -> { n.put(rs.getString(1), rs.getLong(2)); onTime[0] += rs.getLong(3); }, p.scope().tenantId());
        java.util.function.ToLongFunction<String> of = s -> n.getOrDefault(s, 0L);
        return new Summary(of.applyAsLong("DRAFT"), of.applyAsLong("VALIDATED"), of.applyAsLong("VALIDATION_FAILED"), of.applyAsLong("APPROVED"), of.applyAsLong("SEND_FAILED"), of.applyAsLong("SENT"),
            of.applyAsLong("ACCEPTED"), onTime[0], of.applyAsLong("RECONCILIATION_ERROR"));
    }

    private ReportView report(Principal p, UUID id) {
        var head = db.query("select mapping_id,recipient_ref,period,org_unit_ref,due_at,version,supersedes,prepared_by from gr_report where tenant_id=? and report_id=?",
            (rs, i) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getTimestamp(5).toInstant(), rs.getInt(6), rs.getObject(7, UUID.class), rs.getString(8) }, p.scope().tenantId(), id);
        if (head.isEmpty()) throw new FoundationExceptions.Missing();
        Object[] h = head.getFirst();
        var ev = db.query("select state,detail from gr_report_event where tenant_id=? and report_id=? order by seq desc limit 1", (rs, i) -> new String[] { rs.getString(1), rs.getString(2) }, p.scope().tenantId(), id).getFirst();
        var vals = db.query("select indicator_key,element_ref,value from gr_report_value where tenant_id=? and report_id=? order by indicator_key", (rs, i) -> new ValueView(rs.getString(1), rs.getString(2), (Long) rs.getObject(3)), p.scope().tenantId(), id);
        var att = db.query("select attempt_id,http_status,receipt_ref,imported,ignored,conflicts,occurred_at from gr_attempt where tenant_id=? and report_id=? order by seq",
            (rs, i) -> new AttemptView(rs.getObject(1, UUID.class), rs.getInt(2), rs.getString(3), (Integer) rs.getObject(4), (Integer) rs.getObject(5), (Integer) rs.getObject(6), rs.getTimestamp(7).toInstant()), p.scope().tenantId(), id);
        return new ReportView(id, (UUID) h[0], (String) h[1], (String) h[2], (String) h[3], (Instant) h[4], (Integer) h[5], (UUID) h[6], ev[0], ev[1], (String) h[7], vals, att);
    }
}

package com.opeshealth.medisentria.reporting;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import com.opeshealth.medisentria.foundation.settings.Setting;
import com.opeshealth.medisentria.foundation.settings.Settings;
import java.time.Instant;
import java.time.YearMonth;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * MS-36 facility surveillance performance. Invariants: only eligible reporters (facilities active in the registry) can owe reports and are
 * compared; a facility that sent nothing is "no report received" and is never counted as zero cases; a corrective task is closed only when a
 * different person verifies the remediation; every record is append-only.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class PerformanceService {
    static final Set<String> PURPOSE = Set.of("facility_performance");
    static final Set<String> QUALITY = Set.of("COMPLETE", "INCOMPLETE");
    public static final Gate.Requirement REGISTER = Gate.Requirement.of(Set.of("district_officer"), PURPOSE, false);
    public static final Gate.Requirement RECEIVE = Gate.Requirement.of(Set.of("facility_admin", "district_officer"), PURPOSE, false);
    public static final Gate.Requirement TASK = Gate.Requirement.of(Set.of("district_officer"), PURPOSE, false);
    public static final Gate.Requirement COMPLETE = Gate.Requirement.of(Set.of("facility_admin"), PURPOSE, false);
    public static final Gate.Requirement VERIFY = Gate.Requirement.of(Set.of("district_officer"), PURPOSE, false);
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("facility_admin", "district_officer", "analyst"), PURPOSE, false);

    public record Facility(UUID facilityRef, String officialCode, String facilityName) {
        Facility(UUID facilityRef, String officialCode) { this(facilityRef, officialCode, null); }
    }
    public record Receipt(UUID receiptId, String reportRef, int reportedCases, String quality, Instant receivedAt, boolean onTime, Boolean zeroConfirmed, Integer statedRecords, Integer receivedRecords, int revisions) {
        /** Fewer records arrived than the sender says the report holds. */
        public boolean isShortened() { return statedRecords != null && receivedRecords != null && receivedRecords < statedRecords; }
    }
    /** What a report says. The two record counts are optional and go together: what the sender states, and what arrived. */
    public record ReceiptCommand(String reportRef, int reportedCases, String quality, boolean zeroConfirmed, Integer statedRecords, Integer receivedRecords) {}
    public record TaskView(UUID taskId, UUID obligationId, String reasonCode, String assignedTo, String state, String createdBy, String explanation) {}
    public record ObligationView(UUID obligationId, UUID facilityRef, String officialCode, String period, int expected, Instant dueAt, boolean eligible, List<Receipt> receipts, String status, List<TaskView> tasks, boolean unusual, Long usualCases, String facilityName) {}
    public record Row(UUID facilityRef, String officialCode, int expected, int received, String completenessPercent, int onTime, String timelinessPercent, Long casesReported, String status, long openTasks, boolean unusual, String month) {
        /** A row of a report on one month needs no month of its own. */
        public Row(UUID facilityRef, String officialCode, int expected, int received, String completenessPercent, int onTime, String timelinessPercent, Long casesReported, String status, long openTasks, boolean unusual) {
            this(facilityRef, officialCode, expected, received, completenessPercent, onTime, timelinessPercent, casesReported, status, openTasks, unusual, null);
        }
    }
    public record Report(String period, List<Row> rows, long facilitiesNoReport, long excludedIneligible, String overallCompletenessPercent) {}

    /** The name a facility is published under for citizens, else its official code; null for an unknown facility. */
    public static String facilityName(String tenant, String ref) {
        return "coalesce((select nm.name from mh_centre nm where nm.tenant_id=" + tenant + " and nm.facility_id=" + ref + " order by nm.seq desc limit 1),(select fs.official_code from facility_submission fs where fs.tenant_id=" + tenant + " and fs.facility_ref=" + ref + " order by fs.revision desc limit 1))";
    }

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    public PerformanceService(JdbcTemplate db, Gate gate, AuditService audit) { this.db = db; this.gate = gate; this.audit = audit; }

    /** Whether facility s is active now. */
    public static final String FAC_ACTIVE = "(select e.state from facility_event e where e.tenant_id=s.tenant_id and e.facility_ref=s.facility_ref order by e.seq desc limit 1)='ACTIVATED'";

    @Transactional(readOnly = true)
    public List<Facility> eligibleFacilities(Principal p) {
        gate.require(p, "PERFORMANCE_FACILITIES", REGISTER);
        return db.query("select s.facility_ref,s.official_code," + facilityName("s.tenant_id", "s.facility_ref") + " from facility_submission s where s.tenant_id=? and s.revision=(select max(x.revision) from facility_submission x where x.tenant_id=s.tenant_id and x.facility_ref=s.facility_ref) and " + FAC_ACTIVE + " order by s.official_code",
            (rs, i) -> new Facility(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)), p.scope().tenantId());
    }
    private boolean eligible(UUID tenant, UUID facility, String period) {
        return db.queryForObject("select count(*) from facility_submission s where s.tenant_id=? and s.facility_ref=? and s.revision=(select max(x.revision) from facility_submission x where x.tenant_id=s.tenant_id and x.facility_ref=s.facility_ref) and " + OWES, Long.class, tenant, facility, endOf(period)) > 0;
    }

    /**
     * Whether the facility owes a report for this month. A facility closed (suspended) by the end of the month owes nothing for it; one that was still open then goes on owing it after it closes.
     * The latest opening or closing before the end of the month decides. A facility first activated later is judged by its state now, so an officer can still open an earlier month for it.
     * Binds: the end of the month.
     */
    private static final String OWES = "coalesce((select e.state from facility_event e where e.tenant_id=s.tenant_id and e.facility_ref=s.facility_ref and e.state in ('ACTIVATED','SUSPENDED') and e.occurred_at<? order by e.seq desc limit 1)='ACTIVATED'," + FAC_ACTIVE + ")";
    /** The same rule for a perf_obligation o, without binds. */
    public static final String OBLIGATION_OWED = OWES.replace("s.", "o.").replace("?", "((o.period||'-01')::date + interval '1 month') at time zone current_setting('TimeZone')");
    private static java.sql.Timestamp endOf(String period) {
        return java.sql.Timestamp.from(java.time.YearMonth.parse(period).plusMonths(1).atDay(1).atStartOfDay(java.time.ZoneId.of(com.opeshealth.medisentria.foundation.settings.CountryProfile.current().timezone())).toInstant());
    }
    /** The facilities that owe a report for one month, for the reporting calendar, which has authorised the caller. */
    List<Facility> owing(Principal p, String period) {
        return db.query("select s.facility_ref,s.official_code from facility_submission s where s.tenant_id=? and s.revision=(select max(x.revision) from facility_submission x where x.tenant_id=s.tenant_id and x.facility_ref=s.facility_ref) and " + OWES + " order by s.official_code",
            (rs, i) -> new Facility(rs.getObject(1, UUID.class), rs.getString(2)), p.scope().tenantId(), endOf(period));
    }

    @Transactional
    public ObligationView register(Principal p, UUID obligationId, UUID facilityRef, String period, int expected, Instant dueAt) {
        gate.require(p, "PERFORMANCE_REGISTER", REGISTER);
        Check.required(obligationId, "obligationId"); Check.required(facilityRef, "facilityRef"); Check.match(period, java.util.regex.Pattern.compile("[0-9]{4}-(0[1-9]|1[0-2])"), "period"); Check.required(dueAt, "dueAt");
        // PostgreSQL keeps microseconds and rounds anything finer; store and compare exactly that, so an identical replay is never seen as different.
        dueAt = dueAt.truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        if (expected < 1 || expected > 1000) throw new IllegalArgumentException("Invalid expected");
        var prior = db.query("select facility_ref,period,expected_count,due_at from perf_obligation where tenant_id=? and obligation_id=?", (rs, i) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2), rs.getInt(3), rs.getTimestamp(4).toInstant() }, p.scope().tenantId(), obligationId);
        if (!prior.isEmpty()) {
            Object[] o = prior.getFirst();
            if (o[0].equals(facilityRef) && o[1].equals(period) && o[2].equals(expected) && ((Instant) o[3]).equals(dueAt)) return view(p, obligationId);
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        if (!eligible(p.scope().tenantId(), facilityRef, period)) throw gate.reject(p, "PERFORMANCE_REGISTER", "facility", facilityRef.toString(), "facility_performance", "FACILITY_NOT_ACTIVE");
        if (!db.queryForList("select 1 from perf_obligation where tenant_id=? and facility_ref=? and period=?", Integer.class, p.scope().tenantId(), facilityRef, period).isEmpty()) throw new FoundationExceptions.Conflict("OBLIGATION_EXISTS");
        db.update("insert into perf_obligation(tenant_id,obligation_id,facility_ref,period,expected_count,due_at,registered_by) values (?,?,?,?,?,?,?)", p.scope().tenantId(), obligationId, facilityRef, period, expected, java.sql.Timestamp.from(dueAt), p.actor());
        audit.record(p, "PERFORMANCE_REGISTER", "perf_obligation", obligationId.toString(), "facility_performance", "REGISTERED");
        return view(p, obligationId);
    }

    @Transactional
    public ObligationView receive(Principal p, UUID receiptId, UUID obligationId, String reportRef, int reportedCases, String quality) { return receive(p, receiptId, obligationId, reportRef, reportedCases, quality, false); }

    @Transactional
    public ObligationView receive(Principal p, UUID receiptId, UUID obligationId, String reportRef, int reportedCases, String quality, boolean zeroConfirmed) {
        return receive(p, receiptId, obligationId, new ReceiptCommand(reportRef, reportedCases, quality, zeroConfirmed, null, null));
    }
    /** A report of zero cases must be stated as such (zeroConfirmed): an empty or forgotten box must never be recorded as no cases. */
    private void check(Principal p, String action, UUID obligationId, ReceiptCommand c) {
        Check.required(c, "command"); Check.match(c.reportRef(), Check.REF, "reportRef"); Check.in(c.quality(), QUALITY, "quality");
        if (c.reportedCases() < 0 || c.reportedCases() > 10_000_000) throw new IllegalArgumentException("Invalid reportedCases");
        if ((c.statedRecords() == null) != (c.receivedRecords() == null)) throw new IllegalArgumentException("Invalid receivedRecords");
        if (c.statedRecords() != null && (c.statedRecords() < 0 || c.receivedRecords() < 0)) throw new IllegalArgumentException("Invalid statedRecords");
        if (c.reportedCases() == 0 && !c.zeroConfirmed()) throw gate.reject(p, action, "perf_obligation", obligationId.toString(), "facility_performance", "ZERO_NOT_CONFIRMED");
    }
    private void lock(Principal p, UUID obligation) { db.queryForObject("select pg_advisory_xact_lock(hashtextextended(?,0))::text", String.class, "perf_obligation:" + p.scope().tenantId() + ":" + obligation); }
    private static ReceiptCommand command(java.sql.ResultSet rs) throws java.sql.SQLException {
        int cases = rs.getInt("reported_cases");
        return new ReceiptCommand(rs.getString("report_ref"), cases, rs.getString("quality"), cases == 0, (Integer) rs.getObject("stated_records"), (Integer) rs.getObject("received_records"));
    }
    private static boolean same(ReceiptCommand a, ReceiptCommand b) {
        return a.reportRef().equals(b.reportRef()) && a.reportedCases() == b.reportedCases() && a.quality().equals(b.quality()) && Objects.equals(a.statedRecords(), b.statedRecords()) && Objects.equals(a.receivedRecords(), b.receivedRecords());
    }

    @Transactional
    public ObligationView receive(Principal p, UUID receiptId, UUID obligationId, ReceiptCommand c) {
        gate.require(p, "PERFORMANCE_RECEIVE", RECEIVE);
        Check.required(receiptId, "receiptId"); Check.required(obligationId, "obligationId");
        lock(p, obligationId);
        ObligationView o = view(p, obligationId);
        record Prior(UUID obligation, ReceiptCommand content) {}
        var prior = db.query("select obligation_id,report_ref,reported_cases,quality,stated_records,received_records from perf_receipt where tenant_id=? and receipt_id=?", (rs, i) -> new Prior(rs.getObject(1, UUID.class), command(rs)), p.scope().tenantId(), receiptId);
        if (!prior.isEmpty()) {
            if (c != null && prior.getFirst().obligation().equals(obligationId) && same(prior.getFirst().content(), c)) return o;
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        check(p, "PERFORMANCE_RECEIVE", obligationId, c);
        if (!o.eligible()) throw gate.reject(p, "PERFORMANCE_RECEIVE", "perf_obligation", obligationId.toString(), "facility_performance", "FACILITY_NOT_ACTIVE");
        if (o.receipts().stream().anyMatch(r -> r.reportRef().equals(c.reportRef()))) throw new FoundationExceptions.Conflict("DUPLICATE_REPORT"); // one report is never counted twice
        if (o.receipts().size() >= o.expected()) throw gate.reject(p, "PERFORMANCE_RECEIVE", "perf_obligation", obligationId.toString(), "facility_performance", "EXPECTED_COUNT_REACHED");
        db.update("insert into perf_receipt(tenant_id,receipt_id,obligation_id,report_ref,reported_cases,quality,recorded_by,zero_confirmed,stated_records,received_records) values (?,?,?,?,?,?,?,?,?,?)", p.scope().tenantId(), receiptId, obligationId, c.reportRef(), c.reportedCases(), c.quality(), p.actor(),
            c.reportedCases() == 0 ? Boolean.TRUE : null, c.statedRecords(), c.receivedRecords());
        audit.record(p, "PERFORMANCE_RECEIVE", "perf_obligation", obligationId.toString(), "facility_performance", c.quality());
        return view(p, obligationId);
    }

    /** A corrected version of a report already received. It replaces the content in every figure; the earlier version is kept, and it stays one report. */
    @Transactional
    public ObligationView revise(Principal p, UUID receiptId, UUID revisionId, ReceiptCommand c, String reasonCode) {
        gate.require(p, "PERFORMANCE_REVISE", RECEIVE);
        Check.required(receiptId, "receiptId"); Check.required(revisionId, "revisionId"); Check.match(reasonCode, Check.CODE, "reasonCode");
        var of = db.queryForList("select obligation_id from perf_receipt where tenant_id=? and receipt_id=?", UUID.class, p.scope().tenantId(), receiptId);
        if (of.isEmpty()) throw new FoundationExceptions.Missing();
        UUID obligation = of.getFirst();
        lock(p, obligation);
        record Prior(UUID receipt, String reason, ReceiptCommand content) {}
        var prior = db.query("select receipt_id,reason_code,report_ref,reported_cases,quality,stated_records,received_records from perf_receipt_revision where tenant_id=? and revision_id=?", (rs, i) -> new Prior(rs.getObject(1, UUID.class), rs.getString(2), command(rs)), p.scope().tenantId(), revisionId);
        if (!prior.isEmpty()) {
            if (c != null && prior.getFirst().receipt().equals(receiptId) && prior.getFirst().reason().equals(reasonCode) && same(prior.getFirst().content(), c)) return view(p, obligation);
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        check(p, "PERFORMANCE_REVISE", obligation, c);
        List<Receipt> now = view(p, obligation).receipts();
        if (now.stream().anyMatch(r -> !r.receiptId().equals(receiptId) && r.reportRef().equals(c.reportRef()))) throw new FoundationExceptions.Conflict("DUPLICATE_REPORT");
        Receipt old = now.stream().filter(r -> r.receiptId().equals(receiptId)).findFirst().orElseThrow();
        if (same(new ReceiptCommand(old.reportRef(), old.reportedCases(), old.quality(), true, old.statedRecords(), old.receivedRecords()), c)) throw gate.reject(p, "PERFORMANCE_REVISE", "perf_obligation", obligation.toString(), "facility_performance", "NOTHING_CHANGED");
        db.update("insert into perf_receipt_revision(tenant_id,revision_id,receipt_id,report_ref,reported_cases,quality,zero_confirmed,stated_records,received_records,reason_code,recorded_by) values (?,?,?,?,?,?,?,?,?,?,?)", p.scope().tenantId(), revisionId, receiptId, c.reportRef(), c.reportedCases(), c.quality(),
            c.reportedCases() == 0 ? Boolean.TRUE : null, c.statedRecords(), c.receivedRecords(), reasonCode, p.actor());
        audit.record(p, "PERFORMANCE_REVISE", "perf_obligation", obligation.toString(), "facility_performance", reasonCode);
        return view(p, obligation);
    }

    /** Feedback may only be sent about an obligation that is actually behind (incomplete, late or incomplete in quality), or whose figures are unusual or shortened. */
    @Transactional
    public ObligationView assignTask(Principal p, UUID taskId, UUID obligationId, String reasonCode, String assignedTo) {
        gate.require(p, "PERFORMANCE_TASK", TASK);
        Check.required(taskId, "taskId"); Check.required(obligationId, "obligationId"); Check.match(reasonCode, Check.CODE, "reasonCode"); Check.match(assignedTo, Check.OPAQUE, "assignedTo");
        ObligationView o = view(p, obligationId);
        var prior = db.query("select obligation_id,reason_code,assigned_to from perf_task where tenant_id=? and task_id=?", (rs, i) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3) }, p.scope().tenantId(), taskId);
        if (!prior.isEmpty()) { Object[] t = prior.getFirst(); if (t[0].equals(obligationId) && t[1].equals(reasonCode) && t[2].equals(assignedTo)) return o; throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        if (Set.of("ON_TRACK", "NOT_YET_DUE").contains(o.status()) && !o.unusual() && o.receipts().stream().noneMatch(Receipt::isShortened)) throw gate.reject(p, "PERFORMANCE_TASK", "perf_obligation", obligationId.toString(), "facility_performance", "NOT_BEHIND");
        db.update("insert into perf_task(tenant_id,task_id,obligation_id,reason_code,assigned_to,created_by) values (?,?,?,?,?,?)", p.scope().tenantId(), taskId, obligationId, reasonCode, assignedTo, p.actor());
        audit.record(p, "PERFORMANCE_TASK", "perf_obligation", obligationId.toString(), "facility_performance", "ASSIGNED");
        return view(p, obligationId);
    }

    private record TaskRow(UUID obligation, String assignee, String state, String doneBy, String explanation) {}
    private TaskRow task(Principal p, UUID id) {
        var r = db.query("select t.obligation_id,t.assigned_to,coalesce((select e.state from perf_task_event e where e.tenant_id=t.tenant_id and e.task_id=t.task_id order by e.seq desc limit 1),'OPEN') as st,"
            + "(select e.actor from perf_task_event e where e.tenant_id=t.tenant_id and e.task_id=t.task_id and e.state='DONE' order by e.seq desc limit 1) as by,"
            + "(select e.explanation from perf_task_event e where e.tenant_id=t.tenant_id and e.task_id=t.task_id and e.state='DONE' order by e.seq desc limit 1) as why from perf_task t where t.tenant_id=? and t.task_id=?",
            (rs, i) -> new TaskRow(rs.getObject(1, UUID.class), rs.getString(2), rs.getString("st"), rs.getString("by"), rs.getString("why")), p.scope().tenantId(), id);
        if (r.isEmpty()) throw new FoundationExceptions.Missing();
        return r.getFirst();
    }

    @Transactional
    public ObligationView completeTask(Principal p, UUID taskId, String evidenceRef) { return completeTask(p, taskId, evidenceRef, null); }
    /** The facility answers the feedback: corrected at its source, or (with a reason) explained and left as it is. Nothing here changes the facility's own records. */
    @Transactional
    public ObligationView completeTask(Principal p, UUID taskId, String evidenceRef, String explanation) {
        gate.require(p, "PERFORMANCE_COMPLETE", COMPLETE);
        Check.required(taskId, "taskId"); Check.match(evidenceRef, Check.REF, "evidenceRef"); if (explanation != null) Check.match(explanation, Check.CODE, "explanation");
        TaskRow t = task(p, taskId);
        if (t.state().equals("DONE") || t.state().equals("VERIFIED")) return view(p, t.obligation());
        if (!t.assignee().equals(p.actor())) throw gate.reject(p, "PERFORMANCE_COMPLETE", "perf_task", taskId.toString(), "facility_performance", "NOT_ASSIGNED_TO_YOU");
        db.update("insert into perf_task_event(tenant_id,task_id,state,evidence_ref,actor,explanation) values (?,?,'DONE',?,?,?)", p.scope().tenantId(), taskId, evidenceRef, p.actor(), explanation);
        audit.record(p, "PERFORMANCE_COMPLETE", "perf_task", taskId.toString(), "facility_performance", explanation == null ? "DONE" : "EXPLAINED");
        return view(p, t.obligation());
    }

    /** Verified by someone other than the person who answered. A correction needs the obligation to be no longer behind; an explanation may be accepted, and the report still counts as missing. */
    @Transactional
    public ObligationView verifyTask(Principal p, UUID taskId, boolean accept) {
        gate.require(p, "PERFORMANCE_VERIFY", VERIFY);
        Check.required(taskId, "taskId");
        TaskRow t = task(p, taskId);
        String target = accept ? "VERIFIED" : "REOPENED";
        if (t.state().equals(target)) return view(p, t.obligation());
        if (!t.state().equals("DONE")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + t.state());
        if (p.actor().equals(t.doneBy())) throw gate.reject(p, "PERFORMANCE_VERIFY", "perf_task", taskId.toString(), "facility_performance", "SELF_VERIFY");
        if (accept && t.explanation() == null && Set.of("INCOMPLETE", "NO_REPORT_RECEIVED").contains(view(p, t.obligation()).status())) throw gate.reject(p, "PERFORMANCE_VERIFY", "perf_task", taskId.toString(), "facility_performance", "STILL_BEHIND");
        db.update("insert into perf_task_event(tenant_id,task_id,state,actor) values (?,?,?,?)", p.scope().tenantId(), taskId, target, p.actor());
        audit.record(p, "PERFORMANCE_VERIFY", "perf_task", taskId.toString(), "facility_performance", target);
        return view(p, t.obligation());
    }

    @Transactional(readOnly = true)
    public ObligationView detail(Principal p, UUID id) { gate.require(p, "PERFORMANCE_READ", READ); return view(p, id); }

    /** Every row, read page by page (reports and in-process callers); the web reads listPage. */
    @Transactional(readOnly = true)
    public List<ObligationView> list(Principal p) { return Keyset.all((c, n) -> listPage(p, c, n)); }

    @Transactional(readOnly = true)
    public Keyset.Page<ObligationView> listPage(Principal p, String cursor, Integer limit) { return listPage(p, ListFilter.NONE, cursor, limit); }

    /** The list narrowed by period, status and search; the filter only narrows what the caller may already read. */
    @Transactional(readOnly = true)
    public Keyset.Page<ObligationView> listPage(Principal p, ListFilter filter, String cursor, Integer limit) {
        gate.require(p, "PERFORMANCE_LIST", READ);
        // The status is decided here exactly as assemble() decides it, so a page costs one page however many obligations there are.
        String got = "(select count(*) from perf_receipt g where g.tenant_id=perf_obligation.tenant_id and g.obligation_id=perf_obligation.obligation_id)";
        String poor = "exists(select 1 from perf_receipt_now g where g.tenant_id=perf_obligation.tenant_id and g.obligation_id=perf_obligation.obligation_id and (g.quality='INCOMPLETE' or g.received_at>perf_obligation.due_at))";
        Keyset.Where w = Keyset.Where.start();
        if (filter.status() != null) w = w.and(switch (filter.status()) {
            case "NO_REPORT_RECEIVED" -> got + "=0 and perf_obligation.due_at<=clock_timestamp()";
            case "NOT_YET_DUE" -> got + "=0 and perf_obligation.due_at>clock_timestamp()";
            case "INCOMPLETE" -> got + ">0 and " + got + "<perf_obligation.expected_count";
            case "COMPLETE_BUT_LATE_OR_POOR" -> got + ">=perf_obligation.expected_count and " + poor;
            case "ON_TRACK" -> got + ">=perf_obligation.expected_count and not " + poor;
            default -> "false";
        });
        if (filter.search() != null) w = w.and("(position(? in perf_obligation.period)>0 or perf_obligation.facility_ref in (select fs.facility_ref from facility_submission fs where fs.tenant_id=? and position(? in lower(" + facilityName("fs.tenant_id", "fs.facility_ref") + "||' '||fs.official_code))>0))",
            filter.search(), p.scope().tenantId(), filter.search());
        return Keyset.filteredIds(db, "perf_obligation", "obligation_id", "created_at", "perf_obligation.due_at", p.scope().tenantId(), filter, w, cursor, limit, id -> view(p, id));
    }

    /** One month of all facilities together; facilities: how many owed reports, noReport: how many sent nothing although the day has passed. */
    public record MonthFigures(String month, long facilities, long expected, long received, long onTime, long noReport) {}
    public record PlaceMonth(String month, long expected, long received, boolean due) {}
    /** One facility over the period. */
    public record Place(UUID facilityRef, String officialCode, String facilityName, String completenessPercent, long noReport, List<PlaceMonth> months) {}
    /** Counted in the database: a few hundred figures however many facilities and reports there are. The places are those furthest behind; placesTotal says how many there are in all. */
    public record Overview(String from, String to, String completenessPercent, String timelinessPercent, long expected, long received, long noReport, long openTasks, List<MonthFigures> months, List<Place> places, long placesTotal) {}
    static final int PLACES = 15;

    /** The dashboard of the reporting work: the same rules and figures as report(), for the last twelve months unless a period is given. */
    @Transactional(readOnly = true)
    public Overview overview(Principal p, String first, String last) {
        gate.require(p, "PERFORMANCE_REPORT", READ);
        String to = Months.optional(last, "periodEnd"), from = Months.optional(first, "period");
        if (to == null) to = from != null ? from : YearMonth.now(java.time.ZoneId.of(com.opeshealth.medisentria.foundation.settings.CountryProfile.current().timezone())).toString();
        if (from == null) from = YearMonth.parse(to).minusMonths(11).toString();
        Months.range(from, to);
        UUID t = p.scope().tenantId();
        String owed = "with o as (select o.obligation_id,o.facility_ref,o.period,o.expected_count,o.due_at from perf_obligation o where o.tenant_id=? and o.period>=? and o.period<=? and " + OBLIGATION_OWED + "),"
            + " g as (select r.obligation_id,count(*) as got,count(*) filter (where r.received_at<=o.due_at) as in_time from o join perf_receipt r on r.tenant_id=? and r.obligation_id=o.obligation_id group by 1),"
            + " x as (select o.*,coalesce(g.got,0) as got,coalesce(g.in_time,0) as in_time,o.due_at<=clock_timestamp() as due from o left join g on g.obligation_id=o.obligation_id) ";
        List<MonthFigures> months = db.query(owed + "select period,count(distinct facility_ref),sum(expected_count),sum(got),sum(in_time),count(*) filter (where got=0 and due) from x group by period order by period",
            (rs, i) -> new MonthFigures(rs.getString(1), rs.getLong(2), rs.getLong(3), rs.getLong(4), rs.getLong(5), rs.getLong(6)), t, from, to, t);
        Map<UUID, List<PlaceMonth>> cells = new LinkedHashMap<>();
        Map<UUID, String[]> named = new HashMap<>(); long[] total = new long[1];
        db.query(owed + ", w as (select facility_ref,sum(got) filter (where due)::numeric/nullif(sum(expected_count) filter (where due),0) as share,count(*) over () as places from x group by facility_ref order by share nulls last,facility_ref limit " + PLACES + ")"
            + " select x.facility_ref,x.period,sum(x.expected_count),sum(x.got),bool_and(x.due),w.places,(select fs.official_code from facility_submission fs where fs.tenant_id=? and fs.facility_ref=x.facility_ref order by fs.revision desc limit 1),(select nm.name from mh_centre nm where nm.tenant_id=? and nm.facility_id=x.facility_ref order by nm.seq desc limit 1)"
            + " from x join w on w.facility_ref=x.facility_ref group by x.facility_ref,x.period,w.share,w.places order by w.share nulls last,x.facility_ref,x.period", rs -> {
                UUID f = rs.getObject(1, UUID.class); total[0] = rs.getLong(6);
                named.putIfAbsent(f, new String[] { rs.getString(7), rs.getString(8) == null ? rs.getString(7) : rs.getString(8) });
                cells.computeIfAbsent(f, k -> new ArrayList<>()).add(new PlaceMonth(rs.getString(2), rs.getLong(3), rs.getLong(4), rs.getBoolean(5)));
            }, t, from, to, t, t, t);
        List<Place> places = cells.entrySet().stream().map(e -> {
            long due = e.getValue().stream().filter(PlaceMonth::due).mapToLong(PlaceMonth::expected).sum(), got = e.getValue().stream().filter(PlaceMonth::due).mapToLong(PlaceMonth::received).sum();
            return new Place(e.getKey(), named.get(e.getKey())[0], named.get(e.getKey())[1], due == 0 ? null : pct(got, due), e.getValue().stream().filter(m -> m.due() && m.received() == 0).count(), e.getValue());
        }).toList();
        long expected = months.stream().mapToLong(MonthFigures::expected).sum(), received = months.stream().mapToLong(MonthFigures::received).sum(), inTime = months.stream().mapToLong(MonthFigures::onTime).sum();
        long tasks = db.queryForObject("select count(*) from perf_task k join perf_obligation o on o.tenant_id=k.tenant_id and o.obligation_id=k.obligation_id where k.tenant_id=? and o.period>=? and o.period<=? and " + OBLIGATION_OWED
            + " and coalesce((select e.state from perf_task_event e where e.tenant_id=k.tenant_id and e.task_id=k.task_id order by e.seq desc limit 1),'OPEN')<>'VERIFIED'", Long.class, t, from, to);
        return new Overview(from, to, expected == 0 ? null : pct(received, expected), received == 0 ? null : pct(inTime, received), expected, received, months.stream().mapToLong(MonthFigures::noReport).sum(), tasks, months, places, total[0]);
    }

    private ObligationView view(Principal p, UUID id) {
        var h = db.query("select facility_ref,period,expected_count,due_at from perf_obligation where tenant_id=? and obligation_id=?", (rs, i) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2), rs.getInt(3), rs.getTimestamp(4).toInstant() }, p.scope().tenantId(), id);
        if (h.isEmpty()) throw new FoundationExceptions.Missing();
        UUID fac = (UUID) h.getFirst()[0]; Instant due = (Instant) h.getFirst()[3]; int expected = (Integer) h.getFirst()[2];
        List<Receipt> rec = db.query("select receipt_id,report_ref,reported_cases,quality,received_at,zero_confirmed,stated_records,received_records,revisions from perf_receipt_now where tenant_id=? and obligation_id=? order by seq",
            (rs, i) -> { Instant at = rs.getTimestamp(5).toInstant(); return new Receipt(rs.getObject(1, UUID.class), rs.getString(2), rs.getInt(3), rs.getString(4), at, !at.isAfter(due), (Boolean) rs.getObject(6), (Integer) rs.getObject(7), (Integer) rs.getObject(8), rs.getInt(9)); }, p.scope().tenantId(), id);
        var code = db.queryForList("select official_code from facility_submission where tenant_id=? and facility_ref=? order by revision desc limit 1", String.class, p.scope().tenantId(), fac);
        List<TaskView> tasks = db.queryForList("select task_id from perf_task where tenant_id=? and obligation_id=? order by created_at", UUID.class, p.scope().tenantId(), id).stream().map(t -> {
            TaskRow r = task(p, t);
            var tv = db.query("select reason_code,created_by from perf_task where tenant_id=? and task_id=?", (rs, i) -> new String[] { rs.getString(1), rs.getString(2) }, p.scope().tenantId(), t).getFirst();
            return new TaskView(t, id, tv[0], r.assignee(), r.state(), tv[1], r.explanation());
        }).toList();
        return assemble(new Facts(id, fac, code.isEmpty() ? null : code.getFirst(), (String) h.getFirst()[1], expected, due, eligible(p.scope().tenantId(), fac, (String) h.getFirst()[1]), rec, tasks, usualCases(p.scope().tenantId(), fac, (String) h.getFirst()[1]), db.queryForObject("select " + facilityName("?::uuid", "?::uuid"), String.class, p.scope().tenantId(), fac, p.scope().tenantId(), fac)),
            Settings.value(db, p.scope().tenantId(), Setting.UNUSUAL_REPORT_FACTOR), Settings.value(db, p.scope().tenantId(), Setting.UNUSUAL_REPORT_MIN_CASES));
    }

    private record Facts(UUID id, UUID facility, String code, String period, int expected, Instant due, boolean eligible, List<Receipt> receipts, List<TaskView> tasks, Long usual, String name) {}
    /** The one place where a status and the "unusual" question are decided, for a single record and for a whole month alike. */
    private static ObligationView assemble(Facts f, int factor, int minCases) {
        List<Receipt> rec = f.receipts();
        String status;
        boolean late = rec.stream().anyMatch(r -> !r.onTime()) || (rec.size() < f.expected() && Instant.now().isAfter(f.due()));
        if (rec.isEmpty()) status = "NO_REPORT_RECEIVED";
        else if (rec.size() < f.expected()) status = "INCOMPLETE";
        else status = late || rec.stream().anyMatch(r -> r.quality().equals("INCOMPLETE")) ? "COMPLETE_BUT_LATE_OR_POOR" : "ON_TRACK";
        if (rec.isEmpty() && Instant.now().isBefore(f.due())) status = "NOT_YET_DUE";
        boolean unusual = f.usual() != null && rec.size() >= f.expected() && unusual(rec.stream().mapToLong(Receipt::reportedCases).sum(), f.usual(), factor, minCases);
        return new ObligationView(f.id(), f.facility(), f.code(), f.period(), f.expected(), f.due(), f.eligible(), rec, status, f.tasks(), unusual, f.usual(), f.name());
    }

    /** Every obligation of one month, in a fixed number of statements however many facilities there are. */
    private List<ObligationView> month(Principal p, String period) {
        UUID t = p.scope().tenantId();
        String of = " in (select o.obligation_id from perf_obligation o where o.tenant_id=? and o.period=?) ";
        record Head(UUID id, UUID facility, int expected, Instant due, String code, boolean eligible) {}
        List<Head> heads = db.query("select o.obligation_id,o.facility_ref,o.expected_count,o.due_at,s.official_code,coalesce(" + OWES + ",false) from perf_obligation o"
            + " left join lateral (select x.tenant_id,x.facility_ref,x.official_code from facility_submission x where x.tenant_id=o.tenant_id and x.facility_ref=o.facility_ref order by x.revision desc limit 1) s on true where o.tenant_id=? and o.period=? order by s.official_code,o.obligation_id",
            (rs, i) -> new Head(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getInt(3), rs.getTimestamp(4).toInstant(), rs.getString(5), rs.getBoolean(6)), endOf(period), t, period);
        Map<UUID, Instant> due = new HashMap<>(); heads.forEach(h -> due.put(h.id(), h.due()));
        Map<UUID, List<Receipt>> receipts = new HashMap<>();
        db.query("select obligation_id,receipt_id,report_ref,reported_cases,quality,received_at,zero_confirmed,stated_records,received_records,revisions from perf_receipt_now where tenant_id=? and obligation_id" + of + "order by seq", rs -> {
            UUID id = rs.getObject(1, UUID.class); Instant at = rs.getTimestamp(6).toInstant();
            receipts.computeIfAbsent(id, k -> new ArrayList<>()).add(new Receipt(rs.getObject(2, UUID.class), rs.getString(3), rs.getInt(4), rs.getString(5), at, !at.isAfter(due.get(id)), (Boolean) rs.getObject(7), (Integer) rs.getObject(8), (Integer) rs.getObject(9), rs.getInt(10)));
        }, t, t, period);
        Map<UUID, List<TaskView>> tasks = new HashMap<>();
        db.query("select k.obligation_id,k.task_id,k.reason_code,k.assigned_to,coalesce((select e.state from perf_task_event e where e.tenant_id=k.tenant_id and e.task_id=k.task_id order by e.seq desc limit 1),'OPEN'),k.created_by,(select e.explanation from perf_task_event e where e.tenant_id=k.tenant_id and e.task_id=k.task_id and e.state='DONE' order by e.seq desc limit 1) from perf_task k where k.tenant_id=? and k.obligation_id" + of + "order by k.created_at", rs -> {
            UUID id = rs.getObject(1, UUID.class);
            tasks.computeIfAbsent(id, x -> new ArrayList<>()).add(new TaskView(rs.getObject(2, UUID.class), id, rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7)));
        }, t, t, period);
        Map<UUID, List<Long>> past = new HashMap<>();
        db.query("select facility_ref,total from (select o.facility_ref,sum(r.reported_cases)::bigint as total,row_number() over (partition by o.facility_ref order by o.period desc) as n from perf_obligation o join perf_receipt_now r on r.tenant_id=o.tenant_id and r.obligation_id=o.obligation_id"
            + " where o.tenant_id=? and o.period<? group by o.facility_ref,o.period,o.expected_count having count(*)>=o.expected_count) x where n<=" + HISTORY, rs -> { past.computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>()).add(rs.getLong(2)); }, t, period);
        int factor = Settings.value(db, t, Setting.UNUSUAL_REPORT_FACTOR), min = Settings.value(db, t, Setting.UNUSUAL_REPORT_MIN_CASES);
        return heads.stream().map(h -> assemble(new Facts(h.id(), h.facility(), h.code(), period, h.expected(), h.due(), h.eligible(), receipts.getOrDefault(h.id(), List.of()), tasks.getOrDefault(h.id(), List.of()), median(past.getOrDefault(h.facility(), List.of())), h.code()), factor, min)).toList();
    }

    /** Reports that fell due for these months and facilities (null: all) and how many of them arrived, counting active facilities only; for reports of other modules that enforce their own authorisation. Nothing expected is unknown, not complete. */
    public record Completeness(long expected, long received) {}
    @Transactional(readOnly = true)
    public Completeness completeness(Principal p, YearMonth from, YearMonth to, Set<UUID> facilities) {
        com.opeshealth.medisentria.DatabaseScope.bind(db, p.scope());
        UUID[] f = facilities == null ? null : facilities.toArray(UUID[]::new);
        return db.queryForObject("select coalesce(sum(o.expected_count),0),coalesce(sum(least(o.expected_count,(select count(*) from perf_receipt r where r.tenant_id=o.tenant_id and r.obligation_id=o.obligation_id))),0) from perf_obligation o"
            + " where o.tenant_id=? and o.period>=? and o.period<=? and o.due_at<clock_timestamp() and (?::uuid[] is null or o.facility_ref=any(?::uuid[]))"
            + " and " + OBLIGATION_OWED,
            (rs, i) -> new Completeness(rs.getLong(1), rs.getLong(2)), p.scope().tenantId(), from.toString(), to.toString(), f, f);
    }

    /** Fewer earlier months than this say nothing about what is usual. */
    static final int MIN_HISTORY = 3, HISTORY = 12;
    /** The median monthly cases of the facility's last 12 fully reported months before this one; null when there are too few to judge. */
    private Long usualCases(UUID tenant, UUID facility, String period) {
        List<Long> past = db.queryForList("select sum(r.reported_cases)::bigint from perf_obligation o join perf_receipt_now r on r.tenant_id=o.tenant_id and r.obligation_id=o.obligation_id where o.tenant_id=? and o.facility_ref=? and o.period<?"
            + " group by o.period,o.expected_count having count(*)>=o.expected_count order by o.period desc limit " + HISTORY, Long.class, tenant, facility, period);
        return median(past);
    }
    private static Long median(List<Long> totals) {
        List<Long> past = totals.stream().sorted().toList();
        if (past.size() < MIN_HISTORY) return null;
        int mid = past.size() / 2;
        return past.size() % 2 == 1 ? past.get(mid) : Math.round((past.get(mid - 1) + past.get(mid)) / 2.0);
    }
    /** A question for a person, never a correction: the report is kept and counted as sent. */
    static boolean unusual(long cases, long usual, int factor, int minDifference) {
        if (Math.abs(cases - usual) < minDifference) return false;
        return cases >= usual * factor || cases * factor <= usual;
    }

    @Transactional(readOnly = true)
    public Report report(Principal p, String period) { return report(p, period, null); }
    /** One month, or every month up to and including last (at most twelve): one row for each facility and month, and one overall figure. */
    @Transactional(readOnly = true)
    public Report report(Principal p, String period, String last) {
        gate.require(p, "PERFORMANCE_REPORT", READ);
        List<String> months = Months.range(period, Months.optional(last, "periodEnd") == null ? period : last);
        boolean one = months.size() == 1;
        List<Row> rows = new ArrayList<>();
        long noReport = 0, excluded = 0, expectedAll = 0, receivedAll = 0;
        for (String m : months) for (ObligationView o : month(p, m)) {
            if (!o.eligible()) { excluded++; continue; } // only eligible reporters are compared
            int got = o.receipts().size(), onTime = (int) o.receipts().stream().filter(Receipt::onTime).count();
            boolean none = got == 0;
            if (none && !o.status().equals("NOT_YET_DUE")) noReport++;
            expectedAll += o.expected(); receivedAll += got;
            rows.add(new Row(o.facilityRef(), o.officialCode(), o.expected(), got, pct(got, o.expected()), onTime, got == 0 ? null : pct(onTime, got), none ? null : o.receipts().stream().mapToLong(Receipt::reportedCases).sum(), o.status(), o.tasks().stream().filter(t -> !t.state().equals("VERIFIED")).count(), o.unusual(), one ? null : m));
        }
        return new Report(one ? period : period + " to " + last, rows, noReport, excluded, expectedAll == 0 ? null : pct(receivedAll, expectedAll));
    }
    /** Reporting obligations and follow-up tasks over exactly these facilities, for dashboards that enforce their own authorisation. Nothing registered is NO_DATA to the caller (watermark null), never zero. */
    public record AreaFigures(long obligations, long reportsDue, long reportsOverdue, long followUpsOpen, long followUpsAssignedToCaller, Instant watermark) {}

    @Transactional(readOnly = true)
    public AreaFigures figuresForFacilities(Principal p, Set<UUID> facilities) {
        UUID t = p.scope().tenantId();
        UUID[] fac = (facilities == null ? Set.<UUID>of() : facilities).toArray(UUID[]::new);
        long[] c = db.queryForObject("select count(*), count(*) filter (where got<expected_count and due_at>=clock_timestamp()), count(*) filter (where got<expected_count and due_at<clock_timestamp()) from ("
            + "select o.expected_count,o.due_at,(select count(*) from perf_receipt r where r.tenant_id=o.tenant_id and r.obligation_id=o.obligation_id) as got from perf_obligation o where o.tenant_id=? and o.facility_ref = any(?::uuid[])) x",
            (rs, i) -> new long[] { rs.getLong(1), rs.getLong(2), rs.getLong(3) }, t, fac);
        String open = "select count(*) from perf_task k join perf_obligation o on o.tenant_id=k.tenant_id and o.obligation_id=k.obligation_id where k.tenant_id=? and o.facility_ref = any(?::uuid[])"
            + " and coalesce((select e.state from perf_task_event e where e.tenant_id=k.tenant_id and e.task_id=k.task_id order by e.seq desc limit 1),'OPEN') <> 'VERIFIED'";
        long tasks = db.queryForObject(open, Long.class, t, fac);
        long mine = db.queryForObject(open + " and k.assigned_to=?", Long.class, t, fac, p.actor());
        java.sql.Timestamp w = db.queryForObject("select greatest((select max(o.created_at) from perf_obligation o where o.tenant_id=? and o.facility_ref = any(?::uuid[])),"
            + "(select max(r.received_at) from perf_receipt r join perf_obligation o on o.tenant_id=r.tenant_id and o.obligation_id=r.obligation_id where r.tenant_id=? and o.facility_ref = any(?::uuid[])))", java.sql.Timestamp.class, t, fac, t, fac);
        return new AreaFigures(c[0], c[1], c[2], tasks, mine, w == null ? null : w.toInstant());
    }

    private static String pct(long a, long b) { return String.format(Locale.ROOT, "%.1f", 100.0 * a / b); }
}

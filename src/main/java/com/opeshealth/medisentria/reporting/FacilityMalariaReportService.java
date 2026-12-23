package com.opeshealth.medisentria.reporting;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import com.opeshealth.medisentria.foundation.facility.FacilityService;
import com.opeshealth.medisentria.foundation.settings.*;
import com.opeshealth.medisentria.imports.ImportCsv;
import com.opeshealth.medisentria.programmes.MalariaService;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * MS-10 malaria report of one facility for one finished month or ISO week. The figures are those the malaria records hold, frozen when the report is prepared; a figure this product does not collect
 * is listed as such, never as zero. Another person reviews it; a correction is a new version. Staff of the facility see the exact counts; anyone else sees them rounded, small ones withheld, as in the
 * national malaria report. Which figures appear, and their order, is an approved list.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class FacilityMalariaReportService {
    private static final Set<String> PURPOSE = MalariaService.READ.purposes();
    private static final String P = "malaria_programme", TABLE = "malaria_facility_report", LIST = "malaria_report_list";
    public static final Gate.Requirement READ = MalariaService.READ, PREPARE = MalariaService.LINK, LIST_PROPOSE = MalariaService.DEFINE, LIST_DECIDE = MalariaService.DECIDE;
    public static final Gate.Requirement REVIEW = Gate.Requirement.of(Set.of("malaria_officer", "clinical_reviewer", "government_reviewer"), PURPOSE, false);

    /** Commonly asked for, but not held: malaria records start with a confirmed case, so suspected cases and people tested and found negative never reach them. */
    static final List<String> NOT_COLLECTED = List.of("SUSPECTED_CASES", "PEOPLE_TESTED", "SEVERE_CASES", "CASES_IN_PREGNANCY");
    static final List<String> KNOWN = Stream.concat(NOT_COLLECTED.stream(), MalariaService.SLICE_KEYS.stream()).toList();
    static final List<String> STANDARD = List.of("SUSPECTED_CASES", "PEOPLE_TESTED", "CONFIRMED_CASES", "TESTED", "TESTED_POSITIVE", "TREATMENT_RECORDED", "DEATHS", "DEATHS_REVIEWED_MALARIA", "DEATHS_NOT_REVIEWED", "WITHOUT_OUTCOME");
    private static final Pattern MONTH = Pattern.compile("20[0-9]{2}-(0[1-9]|1[0-2])"), WEEK = Pattern.compile("20[0-9]{2}-W[0-5][0-9]");

    /** status: OK, SUPPRESSED (small, withheld from this reader), NOT_COLLECTED, NOT_CONFIGURED (no approved malaria definition) or NO_DATA (the facility never sent any). value is null unless OK. */
    public record Figure(String indicator, Long value, String status) {}
    public record ReportView(UUID reportId, String facilityCode, String periodType, String period, LocalDate from, LocalDate to, int version, boolean latest, String state, String reason, List<Figure> figures, boolean exact,
                             int smallCountThreshold, Instant newestRecordAt, String note, String preparedBy, Instant preparedAt, String reviewedBy, Instant reviewedAt) {}
    public record PrepareCommand(UUID reportId, String facilityCode, String period, String note) {}
    /** facilities: the caller's own; empty with everyFacility for someone who may report for any. */
    public record Options(String periodType, boolean everyFacility, List<String> facilities, List<String> indicators, boolean standardList, List<String> known, List<String> notCollected) {}
    public record ListCommand(UUID listId, List<String> indicators, String basisRef) {}
    public record ListView(UUID listId, List<String> indicators, String basisRef, String state, boolean inForce, String proposedBy, Instant proposedAt) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    private final MalariaService malaria;
    private final Indicators indicators;
    private final FacilityService facilities;
    FacilityMalariaReportService(JdbcTemplate db, Gate gate, AuditService audit, MalariaService malaria, Indicators indicators, FacilityService facilities) {
        this.db = db; this.gate = gate; this.audit = audit; this.malaria = malaria; this.indicators = indicators; this.facilities = facilities;
    }

    // ------------------------------------------------------------------ which figures, in which order
    private static final String LIST_APPROVED = "select e.list_id from malaria_report_list_event e where e.tenant_id=? and e.state='APPROVED' order by e.seq desc limit 1";
    private UUID listInForce(Principal p) { return db.queryForList(LIST_APPROVED, UUID.class, p.scope().tenantId()).stream().findFirst().orElse(null); }
    private List<String> names(Principal p, UUID list) { return list == null ? STANDARD : list(p, list).indicators(); }
    private ListView list(Principal p, UUID id) {
        return db.query("select l.list_id,l.indicators,l.basis_ref,coalesce((select e.state from malaria_report_list_event e where e.tenant_id=l.tenant_id and e.list_id=l.list_id),'PROPOSED'),l.list_id=(" + LIST_APPROVED + "),l.proposed_by,l.created_at from malaria_report_list l where l.tenant_id=? and l.list_id=?",
            (rs, i) -> new ListView(rs.getObject(1, UUID.class), List.of((String[]) rs.getArray(2).getArray()), rs.getString(3), rs.getString(4), rs.getBoolean(5), rs.getString(6), rs.getTimestamp(7).toInstant()), p.scope().tenantId(), p.scope().tenantId(), id)
            .stream().findFirst().orElseThrow(FoundationExceptions.Missing::new);
    }

    @Transactional
    public ListView proposeList(Principal p, ListCommand c) {
        gate.require(p, "MALARIA_FACILITY_REPORT_LIST_PROPOSE", LIST_PROPOSE);
        Check.required(c, "command"); Check.required(c.listId(), "listId"); Check.match(c.basisRef(), Check.REF, "basisRef");
        List<String> wanted = c.indicators() == null ? List.of() : c.indicators();
        if (wanted.isEmpty() || wanted.stream().anyMatch(Objects::isNull) || !KNOWN.containsAll(wanted) || new HashSet<>(wanted).size() != wanted.size()) throw new IllegalArgumentException("Invalid indicators");
        if (!db.queryForList("select 1 from malaria_report_list where tenant_id=? and list_id=?", Integer.class, p.scope().tenantId(), c.listId()).isEmpty()) {
            ListView o = list(p, c.listId());
            if (o.indicators().equals(wanted) && o.basisRef().equals(c.basisRef()) && o.proposedBy().equals(p.actor())) return o;
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        if (NOT_COLLECTED.containsAll(wanted)) throw gate.reject(p, "MALARIA_FACILITY_REPORT_LIST_PROPOSE", LIST, c.listId().toString(), P, "NO_COLLECTED_FIGURE");
        db.update("insert into malaria_report_list(tenant_id,list_id,indicators,basis_ref,proposed_by) values (?,?,?::varchar[],?,?)", p.scope().tenantId(), c.listId(), wanted.toArray(String[]::new), c.basisRef(), p.actor());
        audit.record(p, "MALARIA_FACILITY_REPORT_LIST_PROPOSE", LIST, c.listId().toString(), P, "PROPOSED");
        return list(p, c.listId());
    }

    @Transactional
    public ListView decideList(Principal p, UUID id, String decision, String approvalRef) {
        Check.required(id, "listId"); Check.in(decision, Set.of("APPROVE", "REJECT"), "decision"); Check.match(approvalRef, Check.REF, "approvalRef");
        gate.require(p, "MALARIA_FACILITY_REPORT_LIST_DECIDE", LIST_DECIDE);
        lock(p, "list");
        ListView v = list(p, id);
        String target = decision.equals("APPROVE") ? "APPROVED" : "REJECTED";
        if (v.state().equals(target)) return v;
        if (!v.state().equals("PROPOSED")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + v.state());
        if (v.proposedBy().equals(p.actor())) throw gate.reject(p, "MALARIA_FACILITY_REPORT_LIST_DECIDE", LIST, id.toString(), P, "SELF_APPROVAL");
        db.update("insert into malaria_report_list_event(tenant_id,list_id,state,actor,approval_ref) values (?,?,?,?,?)", p.scope().tenantId(), id, target, p.actor(), approvalRef);
        audit.record(p, "MALARIA_FACILITY_REPORT_LIST_DECIDE", LIST, id.toString(), P, target);
        return list(p, id);
    }

    @Transactional(readOnly = true)
    public Keyset.Page<ListView> lists(Principal p, String cursor, Integer limit) {
        gate.requireScoped(p, "MALARIA_FACILITY_REPORT_LIST_READ", READ); // names of figures only
        return Keyset.ofIds(db, LIST, "list_id", "created_at", "", p.scope().tenantId(), new Object[0], cursor, limit, id -> list(p, id));
    }

    // ------------------------------------------------------------------ reports
    private void lock(Principal p, String what) { db.queryForObject("select pg_advisory_xact_lock(hashtextextended(?,0))::text", String.class, "malaria-report:" + what + ":" + p.scope().tenantId()); }

    @Transactional(readOnly = true)
    public Options options(Principal p) {
        Set<UUID> mine = gate.requireScoped(p, "MALARIA_FACILITY_REPORT_OPTIONS", READ);
        UUID list = listInForce(p);
        List<String> codes = mine == null ? List.of() : facilities.activeFacilityAreas(p.scope()).stream().filter(f -> mine.contains(f.facilityRef())).map(FacilityService.AreaFacility::officialCode).toList();
        return new Options(weekly(p) ? "WEEK" : "MONTH", mine == null, codes, names(p, list), list == null, KNOWN, NOT_COLLECTED);
    }
    private boolean weekly(Principal p) { return Settings.value(db, p.scope().tenantId(), Setting.FACILITY_MALARIA_WEEKLY) == 1; }

    private static LocalDate first(String type, String period) {
        try { return type.equals("WEEK") ? LocalDate.parse(period + "-1", DateTimeFormatter.ISO_WEEK_DATE) : YearMonth.parse(period).atDay(1); }
        catch (DateTimeParseException e) { throw new IllegalArgumentException("Invalid period"); } // the 53rd week of a year with 52
    }
    private static LocalDate last(String type, LocalDate first) { return type.equals("WEEK") ? first.plusDays(6) : first.plusMonths(1).minusDays(1); }

    @Transactional
    public ReportView prepare(Principal p, PrepareCommand c) {
        Set<UUID> mine = gate.requireScoped(p, "MALARIA_FACILITY_REPORT_PREPARE", PREPARE);
        Check.required(c, "command"); Check.required(c.reportId(), "reportId"); Check.match(c.facilityCode(), Check.REF, "facilityCode");
        String type = c.period() != null && WEEK.matcher(c.period()).matches() ? "WEEK" : "MONTH", note = c.note() == null || c.note().isBlank() ? null : Check.text(c.note(), 500, "note");
        if (type.equals("MONTH")) Check.match(c.period(), MONTH, "period");
        LocalDate from = first(type, c.period()), to = last(type, from);
        UUID t = p.scope().tenantId();
        var found = facilities.activeFacilityAreas(p.scope()).stream().filter(f -> f.officialCode().equals(c.facilityCode())).toList();
        // Someone limited to their own facility is told the same about a facility of others and one that does not exist.
        if (mine != null && (found.size() != 1 || !mine.contains(found.getFirst().facilityRef()))) throw gate.outOfScope(p, "MALARIA_FACILITY_REPORT_PREPARE", "facility", c.facilityCode(), P);
        if (found.size() != 1) throw gate.reject(p, "MALARIA_FACILITY_REPORT_PREPARE", TABLE, c.reportId().toString(), P, "FACILITY_NOT_ELIGIBLE");
        UUID facility = found.getFirst().facilityRef();
        lock(p, facility + ":" + c.period());
        var prior = db.query("select facility_ref,period,note,prepared_by from malaria_facility_report where tenant_id=? and report_id=?", (rs, i) -> Arrays.asList(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4)), t, c.reportId());
        if (!prior.isEmpty()) { if (prior.getFirst().equals(Arrays.asList(facility, c.period(), note, p.actor()))) return report(p, c.reportId()); throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        if (weekly(p) != type.equals("WEEK")) throw gate.reject(p, "MALARIA_FACILITY_REPORT_PREPARE", TABLE, c.reportId().toString(), P, "PERIOD_TYPE_NOT_IN_USE");
        if (!to.isBefore(LocalDate.now())) throw gate.reject(p, "MALARIA_FACILITY_REPORT_PREPARE", TABLE, c.reportId().toString(), P, "PERIOD_NOT_FINISHED");
        var latest = db.query("select r.version,(select e.state from malaria_facility_report_event e where e.tenant_id=r.tenant_id and e.report_id=r.report_id) from malaria_facility_report r where r.tenant_id=? and r.facility_ref=? and r.period=? order by r.version desc limit 1",
            (rs, i) -> Map.entry(rs.getInt(1), Optional.ofNullable(rs.getString(2))), t, facility, c.period());
        if (!latest.isEmpty() && latest.getFirst().getValue().isEmpty()) throw new FoundationExceptions.Conflict("REPORT_AWAITS_REVIEW");

        var held = malaria.facilityCounts(p, facility, from, to, Settings.value(db, t, Setting.MALARIA_FOLLOW_UP_DAYS));
        boolean configured = indicators.configured(p).contains("MALARIA");
        // A facility that declared its month complete and sent no malaria case has true zeros; one that never sent anything has no figures.
        boolean known = held.counts() != null || type.equals("MONTH") && !db.queryForList("select 1 from perf_obligation o where o.tenant_id=? and o.facility_ref=? and o.period=? and (select count(*) from perf_receipt_now r where r.tenant_id=o.tenant_id and r.obligation_id=o.obligation_id and r.quality='COMPLETE')>=o.expected_count",
            Integer.class, t, facility, c.period()).isEmpty();
        UUID list = listInForce(p);
        db.update("insert into malaria_facility_report(tenant_id,report_id,facility_ref,period_type,period,version,list_id,newest_record_at,note,prepared_by) values (?,?,?,?,?,?,?,?,?,?)",
            t, c.reportId(), facility, type, c.period(), latest.isEmpty() ? 1 : latest.getFirst().getKey() + 1, list, held.newestRecord() == null ? null : java.sql.Timestamp.from(held.newestRecord()), note, p.actor());
        int position = 0;
        for (String name : names(p, list)) {
            int at = MalariaService.SLICE_KEYS.indexOf(name);
            String status = at < 0 ? "NOT_COLLECTED" : !configured ? "NOT_CONFIGURED" : !known ? "NO_DATA" : "OK";
            db.update("insert into malaria_facility_report_value(tenant_id,report_id,position,indicator,value,status) values (?,?,?,?,?,?)", t, c.reportId(), position++, name, !status.equals("OK") ? null : held.counts() == null ? 0L : held.counts()[at], status);
        }
        audit.record(p, "MALARIA_FACILITY_REPORT_PREPARE", TABLE, c.reportId().toString(), P, "PREPARED");
        return report(p, c.reportId());
    }

    /** RETURN needs a reason in words; the preparer then prepares a new version. */
    @Transactional
    public ReportView decide(Principal p, UUID id, String decision, String reason) {
        Set<UUID> mine = gate.requireScoped(p, "MALARIA_FACILITY_REPORT_REVIEW", REVIEW);
        Check.required(id, "reportId"); Check.in(decision, Set.of("APPROVE", "RETURN"), "decision");
        String why = decision.equals("RETURN") ? Check.text(reason, 500, "reason") : null;
        visible(p, "MALARIA_FACILITY_REPORT_REVIEW", id, mine);
        lock(p, "review:" + id);
        ReportView v = report(p, id);
        String target = decision.equals("APPROVE") ? "APPROVED" : "RETURNED";
        if (v.state().equals(target)) return v;
        if (!v.state().equals("PREPARED")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + v.state());
        if (v.preparedBy().equals(p.actor())) throw gate.reject(p, "MALARIA_FACILITY_REPORT_REVIEW", TABLE, id.toString(), P, "SELF_REVIEW_REPORT");
        db.update("insert into malaria_facility_report_event(tenant_id,report_id,state,actor,reason) values (?,?,?,?,?)", p.scope().tenantId(), id, target, p.actor(), why);
        audit.record(p, "MALARIA_FACILITY_REPORT_REVIEW", TABLE, id.toString(), P, target);
        return report(p, id);
    }

    private UUID visible(Principal p, String action, UUID id, Set<UUID> mine) {
        UUID f = db.queryForList("select facility_ref from malaria_facility_report where tenant_id=? and report_id=?", UUID.class, p.scope().tenantId(), id).stream().findFirst().orElseThrow(FoundationExceptions.Missing::new);
        if (mine != null && !mine.contains(f)) throw gate.outOfScope(p, action, TABLE, id.toString(), P);
        return f;
    }

    @Transactional(readOnly = true)
    public ReportView detail(Principal p, UUID id) {
        visible(p, "MALARIA_FACILITY_REPORT_READ", id, gate.requireScoped(p, "MALARIA_FACILITY_REPORT_READ", READ));
        return report(p, id);
    }

    @Transactional(readOnly = true)
    public Keyset.Page<ReportView> page(Principal p, String facilityCode, String cursor, Integer limit) {
        Set<UUID> mine = gate.requireScoped(p, "MALARIA_FACILITY_REPORT_LIST", READ);
        String code = facilityCode == null || facilityCode.isBlank() ? null : Check.match(facilityCode.trim(), Check.REF, "facilityCode");
        UUID[] in = mine == null ? null : mine.toArray(UUID[]::new);
        return Keyset.ofIds(db, TABLE + " r", "r.report_id", "r.created_at", " and (?::uuid[] is null or r.facility_ref=any(?::uuid[])) and (?::varchar is null or r.facility_ref in (select s.facility_ref from facility_submission s where s.tenant_id=r.tenant_id and s.official_code=?))",
            p.scope().tenantId(), new Object[] { in, in, code, code }, cursor, limit, id -> report(p, id));
    }

    /** The reviewed report as its reader sees it, one line per figure. */
    @Transactional
    public String exportCsv(Principal p, UUID id) {
        visible(p, "MALARIA_FACILITY_REPORT_EXPORT", id, gate.requireScoped(p, "MALARIA_FACILITY_REPORT_EXPORT", READ));
        ReportView v = report(p, id);
        if (!v.state().equals("APPROVED")) throw gate.reject(p, "MALARIA_FACILITY_REPORT_EXPORT", TABLE, id.toString(), P, "MALARIA_REPORT_NOT_REVIEWED");
        StringBuilder out = new StringBuilder();
        line(out, "section", "name", "value");
        line(out, "report", "facility", v.facilityCode()); line(out, "report", "period", v.period()); line(out, "report", "from", v.from().toString()); line(out, "report", "to", v.to().toString());
        line(out, "report", "version", String.valueOf(v.version())); line(out, "report", "newerVersionExists", String.valueOf(!v.latest())); line(out, "report", "reviewedAt", v.reviewedAt().toString());
        line(out, "report", "newestRecordAt", v.newestRecordAt() == null ? "NO_DATA" : v.newestRecordAt().toString());
        line(out, "report", "counts", v.exact() ? "EXACT" : "ROUNDED_TO_NEAREST_" + v.smallCountThreshold());
        for (Figure f : v.figures()) line(out, "figure", f.indicator(), f.value() == null ? f.status() : f.value().toString());
        audit.record(p, "MALARIA_FACILITY_REPORT_EXPORT", TABLE, id.toString(), P, "EXPORTED");
        return out.toString();
    }
    private static void line(StringBuilder out, String... cells) { out.append(ImportCsv.line(List.of(cells))).append("\r\n"); }

    private ReportView report(Principal p, UUID id) {
        UUID t = p.scope().tenantId();
        int threshold = Settings.smallCountThreshold(db, t);
        return db.query("select r.facility_ref,(select s.official_code from facility_submission s where s.tenant_id=r.tenant_id and s.facility_ref=r.facility_ref order by s.revision desc limit 1),r.period_type,r.period,r.version,"
            + "not exists(select 1 from malaria_facility_report n where n.tenant_id=r.tenant_id and n.facility_ref=r.facility_ref and n.period=r.period and n.version>r.version),coalesce(e.state,'PREPARED'),e.reason,r.newest_record_at,r.note,r.prepared_by,r.created_at,e.actor,e.occurred_at"
            + " from malaria_facility_report r left join malaria_facility_report_event e on e.tenant_id=r.tenant_id and e.report_id=r.report_id where r.tenant_id=? and r.report_id=?", (rs, i) -> {
                // Inside the facility means a grant for exactly this facility; an organisation-wide one is a view from outside.
                boolean exact = gate.can(p, new Gate.Requirement(READ.roles(), "facility:" + rs.getString(1), PURPOSE, false));
                LocalDate from = first(rs.getString(3), rs.getString(4));
                List<Figure> figures = db.query("select indicator,value,status from malaria_facility_report_value where tenant_id=? and report_id=? order by position", (v, j) -> {
                    Long n = (Long) v.getObject(2);
                    if (n == null || exact) return new Figure(v.getString(1), n, v.getString(3));
                    var cell = AreaDisclosure.rounded(n, threshold);
                    return new Figure(v.getString(1), cell.value(), cell.status());
                }, t, id);
                return new ReportView(id, rs.getString(2), rs.getString(3), rs.getString(4), from, last(rs.getString(3), from), rs.getInt(5), rs.getBoolean(6), rs.getString(7), rs.getString(8), figures, exact, threshold,
                    instant(rs.getTimestamp(9)), rs.getString(10), rs.getString(11), instant(rs.getTimestamp(12)), rs.getString(13), instant(rs.getTimestamp(14)));
            }, t, id).stream().findFirst().orElseThrow(FoundationExceptions.Missing::new);
    }
    private static Instant instant(java.sql.Timestamp at) { return at == null ? null : at.toInstant(); }
}

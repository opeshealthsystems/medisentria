package com.opeshealth.medisentria.reporting;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CORE-20 data quality. Two governed checks over existing source records: a report that is overdue (timeliness/completeness) and an active facility
 * whose licence has expired (validity). Detection is idempotent (same observation, same issue). Nothing here changes a source record: the owner fixes
 * the source through its own workflow, and an issue is resolved only after a different person triggers a recalculation that passes.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class DataQualityService {
    static final Set<String> PURPOSE = Set.of("data_quality");
    public static final Gate.Requirement STEWARD = Gate.Requirement.of(Set.of("data_steward"), PURPOSE, false);
    public static final Gate.Requirement CORRECT = Gate.Requirement.of(Set.of("facility_data_officer"), PURPOSE, false);
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("data_steward", "facility_data_officer"), PURPOSE, false);

    public record IssueView(UUID issueId, String ruleCode, String sourceRef, String severity, String observed, String state, String owner, String correctionRef, String corrector, Instant createdAt, UUID facilityRef, String facilityName, String period) {}
    public record DetectionResult(int newIssues, int alreadyKnown) {}
    public record Report(Map<String, Long> unresolvedByRule, Map<String, Long> unresolvedBySeverity, long resolved, Map<String, Long> detectedByMonth) {}

    private static final String ELIGIBLE = "coalesce((select e.state from facility_event e where e.tenant_id=%1$s.tenant_id and e.facility_ref=%1$s.facility_ref order by e.revision desc, e.seq desc limit 1),'')='ACTIVATED'";
    private static final String STATE = "coalesce((select e.state from dq_issue_event e where e.tenant_id=i.tenant_id and e.issue_id=i.issue_id order by e.seq desc limit 1),'OPEN')";

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    public DataQualityService(JdbcTemplate db, Gate gate, AuditService audit) { this.db = db; this.gate = gate; this.audit = audit; }

    private static UUID id(UUID tenant, String rule, String source, String observed) { return UUID.nameUUIDFromBytes((tenant + "|" + rule + "|" + source + "|" + observed).getBytes(java.nio.charset.StandardCharsets.UTF_8)); }

    private record Found(String rule, String source, String severity, String observed) {}

    /** The check itself, shared by detection and by verification so a fix is proven by recalculation, not by assertion. */
    private List<Found> evaluate(UUID t) {
        List<Found> out = new ArrayList<>();
        db.query("select o.obligation_id,o.expected_count,(select count(*) from perf_receipt r where r.tenant_id=o.tenant_id and r.obligation_id=o.obligation_id) as got from perf_obligation o where o.tenant_id=? and o.due_at < now() and "
            + String.format(ELIGIBLE, "o") + " and (select count(*) from perf_receipt r where r.tenant_id=o.tenant_id and r.obligation_id=o.obligation_id) < o.expected_count",
            (rs, i) -> new Found("TIMELINESS_REPORT_OVERDUE", rs.getString(1), rs.getInt("got") == 0 ? "HIGH" : "MEDIUM", rs.getInt("got") + "/" + rs.getInt("expected_count")), t).forEach(out::add);
        db.query("select s.facility_ref,s.licence_expiry from facility_submission s where s.tenant_id=? and s.revision=(select max(x.revision) from facility_submission x where x.tenant_id=s.tenant_id and x.facility_ref=s.facility_ref) and s.licence_expiry < current_date and "
            + String.format(ELIGIBLE, "s"), (rs, i) -> new Found("VALIDITY_LICENCE_EXPIRED", rs.getString(1), "HIGH", rs.getString(2)), t).forEach(out::add);
        // The sender states how many records the report holds, and fewer arrived.
        db.query("select r.obligation_id,r.received_records,r.stated_records from perf_receipt_now r where r.tenant_id=? and r.received_records<r.stated_records order by r.seq",
            (rs, i) -> new Found("COMPLETENESS_REPORT_SHORTENED", rs.getString(1), "HIGH", rs.getInt(2) + "/" + rs.getInt(3)), t).forEach(out::add);
        // A case still waiting for a decision under a case definition that a newer approved version has replaced.
        db.query("select s.signal_id,c.definition_version as was,max(x.definition_version) as now from case_signal s join case_policy c on c.tenant_id=s.tenant_id and c.policy_id=s.policy_id"
            + " join case_policy x on x.tenant_id=c.tenant_id and x.code_system=c.code_system and x.code_version=c.code_version and x.disease_code=c.disease_code and x.proposed_at>c.proposed_at"
            + " where s.tenant_id=? and (select e.state from case_signal_event e where e.tenant_id=s.tenant_id and e.signal_id=s.signal_id order by e.seq desc limit 1)='CANDIDATE'"
            + " and exists(select 1 from case_policy_event e where e.tenant_id=x.tenant_id and e.policy_id=x.policy_id and e.state='APPROVED') and not exists(select 1 from case_policy_event e where e.tenant_id=x.tenant_id and e.policy_id=x.policy_id and e.state='REJECTED')"
            + " group by s.signal_id,c.definition_version order by s.signal_id", (rs, i) -> new Found("VALIDITY_OUTDATED_DEFINITION", rs.getString(1), "MEDIUM", rs.getString(2) + "<" + rs.getString(3)), t).forEach(out::add);
        return out;
    }

    @Transactional
    public DetectionResult detect(Principal p) {
        gate.require(p, "DQ_DETECT", STEWARD);
        UUID t = p.scope().tenantId();
        int created = 0, known = 0;
        for (Found f : evaluate(t)) {
            UUID issue = id(t, f.rule(), f.source(), f.observed());
            if (!db.queryForList("select 1 from dq_issue where tenant_id=? and issue_id=?", Integer.class, t, issue).isEmpty()) { known++; continue; }
            db.update("insert into dq_issue(tenant_id,issue_id,rule_code,source_ref,severity,observed,detected_by) values (?,?,?,?,?,?,?)", t, issue, f.rule(), f.source(), f.severity(), f.observed(), p.actor());
            created++;
        }
        audit.record(p, "DQ_DETECT", "dq_issue", "scan", "data_quality", "new=" + created + ",known=" + known);
        return new DetectionResult(created, known);
    }

    private IssueView issue(Principal p, UUID id) {
        // Which facility and month the finding is about: a report obligation, a licence or a case names its facility; an unknown reference names none.
        String about = " left join perf_obligation o on o.tenant_id=i.tenant_id and i.rule_code in ('TIMELINESS_REPORT_OVERDUE','COMPLETENESS_REPORT_SHORTENED') and o.obligation_id=case when i.source_ref ~ '^[0-9a-f-]{36}$' then i.source_ref::uuid end"
            + " left join case_signal c on c.tenant_id=i.tenant_id and i.rule_code='VALIDITY_OUTDATED_DEFINITION' and c.signal_id=case when i.source_ref ~ '^[0-9a-f-]{36}$' then i.source_ref::uuid end"
            + " left join lateral (select coalesce(o.facility_ref,c.facility_id,case when i.rule_code='VALIDITY_LICENCE_EXPIRED' and i.source_ref ~ '^[0-9a-f-]{36}$' then i.source_ref::uuid end) as ref) f on true";
        var r = db.query("select i.rule_code,i.source_ref,i.severity,i.observed,i.created_at," + STATE + " as st,"
            + "(select e.owner_subject from dq_issue_event e where e.tenant_id=i.tenant_id and e.issue_id=i.issue_id and e.state='ASSIGNED' order by e.seq desc limit 1) as own,"
            + "(select e.correction_ref from dq_issue_event e where e.tenant_id=i.tenant_id and e.issue_id=i.issue_id and e.state='CORRECTED' order by e.seq desc limit 1) as cor,"
            + "(select e.actor from dq_issue_event e where e.tenant_id=i.tenant_id and e.issue_id=i.issue_id and e.state='CORRECTED' order by e.seq desc limit 1) as corrector,f.ref,o.period," + PerformanceService.facilityName("i.tenant_id", "f.ref") + " as facility from dq_issue i" + about + " where i.tenant_id=? and i.issue_id=?",
            (rs, n) -> new IssueView(id, rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString("st"), rs.getString("own"), rs.getString("cor"), rs.getString("corrector"), rs.getTimestamp(5).toInstant(), rs.getObject("ref", UUID.class), rs.getString("facility"), rs.getString("period")), p.scope().tenantId(), id);
        if (r.isEmpty()) throw new FoundationExceptions.Missing();
        return r.getFirst();
    }

    @Transactional(readOnly = true)
    public IssueView detail(Principal p, UUID id) { gate.require(p, "DQ_READ", READ); return issue(p, id); }

    /** Every row, read page by page (reports and in-process callers); the web reads listPage. */
    @Transactional(readOnly = true)
    public List<IssueView> list(Principal p) { return Keyset.all((c, n) -> listPage(p, c, n)); }

    @Transactional(readOnly = true)
    public Keyset.Page<IssueView> listPage(Principal p, String cursor, Integer limit) { return listPage(p, ListFilter.NONE, null, cursor, limit); }

    /** The list narrowed by the day the issue was found, its state, its rule and the observed text; everything runs in SQL. */
    @Transactional(readOnly = true)
    public Keyset.Page<IssueView> listPage(Principal p, ListFilter filter, String rule, String cursor, Integer limit) {
        gate.require(p, "DQ_LIST", READ);
        Keyset.Where w = Keyset.Where.start();
        if (filter.status() != null) w = w.and(STATE.replace("i.", "dq_issue.") + "=?", filter.status());
        if (rule != null && !rule.isBlank()) w = w.and("dq_issue.rule_code=?", Check.match(rule, Check.CODE, "rule"));
        if (filter.search() != null) w = w.and("(position(? in lower(dq_issue.observed))>0 or position(? in lower(dq_issue.source_ref))>0)", filter.search(), filter.search());
        return Keyset.filteredIds(db, "dq_issue", "issue_id", "created_at", "dq_issue.created_at", p.scope().tenantId(), filter, w, cursor, limit, i -> issue(p, i));
    }

    @Transactional
    public IssueView assign(Principal p, UUID id, String owner) {
        gate.require(p, "DQ_ASSIGN", STEWARD);
        Check.match(owner, Check.OPAQUE, "owner");
        IssueView v = issue(p, id);
        if (v.state().equals("ASSIGNED") && owner.equals(v.owner())) return v;
        if (!Set.of("OPEN", "ASSIGNED", "REOPENED").contains(v.state())) throw new FoundationExceptions.Conflict("INVALID_STATE_" + v.state());
        db.update("insert into dq_issue_event(tenant_id,issue_id,state,owner_subject,actor) values (?,?,'ASSIGNED',?,?)", p.scope().tenantId(), id, owner, p.actor());
        audit.record(p, "DQ_ASSIGN", "dq_issue", id.toString(), "data_quality", "ASSIGNED");
        return issue(p, id);
    }

    /** The owner says the source has been corrected at source, with a reference to that correction. Nothing is overwritten here. */
    @Transactional
    public IssueView reportCorrection(Principal p, UUID id, String correctionRef) {
        gate.require(p, "DQ_CORRECT", CORRECT);
        Check.match(correctionRef, Check.REF, "correctionRef");
        IssueView v = issue(p, id);
        if (v.state().equals("CORRECTED") && correctionRef.equals(v.correctionRef())) return v;
        if (!v.state().equals("ASSIGNED")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + v.state());
        if (!p.actor().equals(v.owner())) throw gate.reject(p, "DQ_CORRECT", "dq_issue", id.toString(), "data_quality", "NOT_ISSUE_OWNER");
        db.update("insert into dq_issue_event(tenant_id,issue_id,state,correction_ref,actor) values (?,?,'CORRECTED',?,?)", p.scope().tenantId(), id, correctionRef, p.actor());
        audit.record(p, "DQ_CORRECT", "dq_issue", id.toString(), "data_quality", "CORRECTED");
        return issue(p, id);
    }

    /** Resolution needs the check recalculated against the source and a person other than the one who corrected it. */
    @Transactional
    public IssueView verify(Principal p, UUID id, boolean accept) {
        gate.require(p, "DQ_VERIFY", STEWARD);
        IssueView v = issue(p, id);
        String target = accept ? "RESOLVED" : "REOPENED";
        if (v.state().equals(target)) return v;
        if (!v.state().equals("CORRECTED")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + v.state());
        if (p.actor().equals(v.corrector())) throw gate.reject(p, "DQ_VERIFY", "dq_issue", id.toString(), "data_quality", "SELF_VERIFY");
        if (accept) {
            boolean stillFailing = evaluate(p.scope().tenantId()).stream().anyMatch(f -> f.rule().equals(v.ruleCode()) && f.source().equals(v.sourceRef()));
            if (stillFailing) throw gate.reject(p, "DQ_VERIFY", "dq_issue", id.toString(), "data_quality", "STILL_FAILING");
        }
        db.update("insert into dq_issue_event(tenant_id,issue_id,state,actor) values (?,?,?,?)", p.scope().tenantId(), id, target, p.actor());
        audit.record(p, "DQ_VERIFY", "dq_issue", id.toString(), "data_quality", target);
        return issue(p, id);
    }

    /** Unresolved issues about exactly these facilities (their licence, or a report obligation of theirs) and when the checks last ran, for dashboards that enforce their own authorisation. No run yet: lastCheck is null (no data, not zero). */
    public record AreaFigures(long unresolved, Instant lastCheck) {}

    @Transactional(readOnly = true)
    public AreaFigures figuresForFacilities(Principal p, Set<UUID> facilities) {
        com.opeshealth.medisentria.DatabaseScope.bind(db, p.scope());
        UUID t = p.scope().tenantId();
        UUID[] fac = (facilities == null ? Set.<UUID>of() : facilities).toArray(UUID[]::new);
        long open = db.queryForObject("select count(*) from dq_issue i where i.tenant_id=? and " + STATE + " <> 'RESOLVED' and ((i.rule_code='VALIDITY_LICENCE_EXPIRED' and i.source_ref = any(?::text[]))"
            + " or (i.rule_code in ('TIMELINESS_REPORT_OVERDUE','COMPLETENESS_REPORT_SHORTENED') and i.source_ref in (select o.obligation_id::text from perf_obligation o where o.tenant_id=i.tenant_id and o.facility_ref = any(?::uuid[])))"
            + " or (i.rule_code='VALIDITY_OUTDATED_DEFINITION' and i.source_ref in (select s.signal_id::text from case_signal s where s.tenant_id=i.tenant_id and s.facility_id = any(?::uuid[]))))",
            Long.class, t, java.util.Arrays.stream(fac).map(UUID::toString).toArray(String[]::new), fac, fac);
        java.sql.Timestamp last = db.queryForObject("select max(occurred_at) from audit_event where tenant_id=? and action='DQ_DETECT' and decision='ALLOW'", java.sql.Timestamp.class, t);
        return new AreaFigures(open, last == null ? null : last.toInstant());
    }

    @Transactional(readOnly = true)
    public Report report(Principal p) {
        gate.require(p, "DQ_REPORT", READ);
        Map<String, Long> byRule = new TreeMap<>(), bySev = new TreeMap<>(), trend = new TreeMap<>();
        long[] resolved = new long[1];
        // Counted in the database, never row by row: one row per rule, severity, month and state. Months are cut in UTC, as the time stamps are shown.
        db.query("select i.rule_code,i.severity,to_char(i.created_at at time zone 'UTC','YYYY-MM'),coalesce(e.state,'OPEN')='RESOLVED',count(*) from dq_issue i"
            + " left join (select distinct on (issue_id) issue_id,state from dq_issue_event where tenant_id=? order by issue_id,seq desc) e on e.issue_id=i.issue_id where i.tenant_id=? group by 1,2,3,4", rs -> {
                long n = rs.getLong(5);
                if (rs.getBoolean(4)) resolved[0] += n; else { byRule.merge(rs.getString(1), n, Long::sum); bySev.merge(rs.getString(2), n, Long::sum); }
                trend.merge(rs.getString(3), n, Long::sum);
            }, p.scope().tenantId(), p.scope().tenantId());
        return new Report(byRule, bySev, resolved[0], trend);
    }
}

package com.opeshealth.medisentria.reporting;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import com.opeshealth.medisentria.foundation.settings.CountryProfile;
import java.time.*;
import java.util.*;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * MS-36 reporting calendar: one approved rule for the reports every active facility owes, instead of adding facilities month by month. The person who proposes a rule cannot approve it.
 * Opening a month registers what is missing and never changes what is already there, so it can be repeated when a facility is activated later. A facility that was closed by the end of the month owes nothing for it.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class ReportingCalendarService {
    static final Pattern PERIOD = Pattern.compile("[0-9]{4}-(0[1-9]|1[0-2])");
    public static final Gate.Requirement PROPOSE = PerformanceService.REGISTER;
    public static final Gate.Requirement DECIDE = Gate.Requirement.of(Set.of("district_officer"), PerformanceService.PURPOSE, true);
    /** How far ahead a month may be opened. */
    static final int MONTHS_AHEAD = 2;

    public record RuleCommand(UUID ruleId, String firstPeriod, int expectedCount, int dueDays, String basisRef) {}
    public record RuleView(UUID ruleId, String firstPeriod, int expectedCount, int dueDays, String basisRef, String proposedBy, String state, String decidedBy) {}
    public record Opening(String period, UUID ruleId, int created, int alreadyThere, Instant dueAt) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    private final PerformanceService performance;
    public ReportingCalendarService(JdbcTemplate db, Gate gate, AuditService audit, PerformanceService performance) { this.db = db; this.gate = gate; this.audit = audit; this.performance = performance; }

    private static final String SELECT = "select r.rule_id,r.first_period,r.expected_count,r.due_days,r.basis_ref,r.proposed_by,coalesce(e.state,'PROPOSED') as st,e.actor from perf_calendar_rule r left join perf_calendar_event e on e.tenant_id=r.tenant_id and e.rule_id=r.rule_id ";
    private static final org.springframework.jdbc.core.RowMapper<RuleView> MAP = (rs, i) -> new RuleView(rs.getObject(1, UUID.class), rs.getString(2), rs.getInt(3), rs.getInt(4), rs.getString(5), rs.getString(6), rs.getString("st"), rs.getString(8));
    private RuleView rule(Principal p, UUID id) { return db.query(SELECT + "where r.tenant_id=? and r.rule_id=?", MAP, p.scope().tenantId(), id).stream().findFirst().orElseThrow(FoundationExceptions.Missing::new); }

    @Transactional(readOnly = true)
    public List<RuleView> rules(Principal p) {
        gate.require(p, "REPORTING_CALENDAR_LIST", PerformanceService.READ);
        return db.query(SELECT + "where r.tenant_id=? order by (e.state is null) desc, r.created_at desc limit 200", MAP, p.scope().tenantId());
    }

    @Transactional
    public RuleView propose(Principal p, RuleCommand c) {
        gate.require(p, "REPORTING_CALENDAR_PROPOSE", PROPOSE);
        Check.required(c, "command"); Check.required(c.ruleId(), "ruleId"); Check.match(c.firstPeriod(), PERIOD, "firstPeriod"); Check.match(c.basisRef(), Check.REF, "basisRef");
        if (c.expectedCount() < 1 || c.expectedCount() > 31) throw new IllegalArgumentException("Invalid expectedCount");
        if (c.dueDays() < 1 || c.dueDays() > 60) throw new IllegalArgumentException("Invalid dueDays");
        var prior = db.query(SELECT + "where r.tenant_id=? and r.rule_id=?", MAP, p.scope().tenantId(), c.ruleId());
        if (!prior.isEmpty()) {
            RuleView v = prior.getFirst();
            if (v.firstPeriod().equals(c.firstPeriod()) && v.expectedCount() == c.expectedCount() && v.dueDays() == c.dueDays() && v.basisRef().equals(c.basisRef()) && v.proposedBy().equals(p.actor())) return v;
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        db.update("insert into perf_calendar_rule(tenant_id,rule_id,first_period,expected_count,due_days,basis_ref,proposed_by) values (?,?,?,?,?,?,?)", p.scope().tenantId(), c.ruleId(), c.firstPeriod(), c.expectedCount(), c.dueDays(), c.basisRef(), p.actor());
        audit.record(p, "REPORTING_CALENDAR_PROPOSE", "perf_calendar_rule", c.ruleId().toString(), "facility_performance", "PROPOSED");
        return rule(p, c.ruleId());
    }

    @Transactional
    public RuleView decide(Principal p, UUID ruleId, String decision, String approvalRef) {
        gate.require(p, "REPORTING_CALENDAR_DECIDE", DECIDE);
        Check.in(decision, Set.of("APPROVE", "REJECT"), "decision"); Check.match(approvalRef, Check.REF, "approvalRef");
        RuleView v = rule(p, ruleId);
        String target = decision.equals("APPROVE") ? "APPROVED" : "REJECTED";
        if (v.state().equals(target)) return v;
        if (!v.state().equals("PROPOSED")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + v.state());
        if (v.proposedBy().equals(p.actor())) throw gate.reject(p, "REPORTING_CALENDAR_DECIDE", "perf_calendar_rule", ruleId.toString(), "facility_performance", "SELF_APPROVAL");
        db.update("insert into perf_calendar_event(tenant_id,rule_id,state,approval_ref,actor) values (?,?,?,?,?)", p.scope().tenantId(), ruleId, target, approvalRef, p.actor());
        audit.record(p, "REPORTING_CALENDAR_DECIDE", "perf_calendar_rule", ruleId.toString(), "facility_performance", target);
        return rule(p, ruleId);
    }

    /** The end of the due day in the country's own time zone. */
    static Instant dueAt(YearMonth month, int dueDays, ZoneId zone) { return month.atEndOfMonth().plusDays(dueDays + 1L).atStartOfDay(zone).toInstant().minusSeconds(1); }

    /** Registers the month's expected reports for every facility that owes one (open at the end of the month, see PerformanceService.OWES) and has none yet. */
    @Transactional
    public Opening open(Principal p, String period) {
        gate.require(p, "REPORTING_CALENDAR_OPEN", PROPOSE);
        Check.match(period, PERIOD, "period");
        ZoneId zone = ZoneId.of(CountryProfile.current().timezone());
        YearMonth month = YearMonth.parse(period);
        if (month.isAfter(YearMonth.now(zone).plusMonths(MONTHS_AHEAD))) throw new IllegalArgumentException("Invalid period");
        UUID t = p.scope().tenantId();
        db.queryForObject("select pg_advisory_xact_lock(hashtextextended(?,0))::text", String.class, "reporting_calendar:" + t);
        var inForce = db.query(SELECT + "where r.tenant_id=? and e.state='APPROVED' and r.first_period<=? order by r.first_period desc, e.seq desc limit 1", MAP, t, period);
        if (inForce.isEmpty()) throw gate.reject(p, "REPORTING_CALENDAR_OPEN", "perf_calendar_rule", period, "facility_performance", "NO_APPROVED_CALENDAR");
        RuleView rule = inForce.getFirst();
        Instant due = dueAt(month, rule.dueDays(), zone);
        int created = 0, there = 0;
        for (PerformanceService.Facility f : performance.owing(p, period)) {
            int n = db.update("insert into perf_obligation(tenant_id,obligation_id,facility_ref,period,expected_count,due_at,registered_by) values (?,?,?,?,?,?,?) on conflict (tenant_id,facility_ref,period) do nothing",
                t, UUID.randomUUID(), f.facilityRef(), period, rule.expectedCount(), java.sql.Timestamp.from(due), p.actor());
            if (n == 1) created++; else there++;
        }
        if (created > 0) db.update("insert into perf_calendar_opening(tenant_id,period,rule_id,created_count,actor) values (?,?,?,?,?)", t, period, rule.ruleId(), created, p.actor());
        audit.record(p, "REPORTING_CALENDAR_OPEN", "perf_calendar_rule", rule.ruleId().toString(), "facility_performance", "OPENED");
        return new Opening(period, rule.ruleId(), created, there, due);
    }
}

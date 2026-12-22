package com.opeshealth.medisentria.surveillance;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * MS-06 outbreak detection. Invariants: thresholds are approved data; the count uses only effective PROBABLE or CONFIRMED episodes (never raw signals); the evaluation records
 * reporting completeness, and low or unknown completeness yields INCONCLUSIVE, never "no outbreak"; a threshold signal is for human review and is never a confirmed outbreak;
 * one evaluation per threshold and day (a repeat returns the stored result), so signals are not duplicated; dismissal needs a reason. Cases are dated by symptom onset: the earliest onset of the episode's currently linked, non-retracted signals; when no onset is known the episode report
 * (open) date is used for threshold windows, and the epidemic curve counts such cases separately instead of placing them on a guessed day.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class OutbreakService {
    static final Set<String> PURPOSE = Set.of("outbreak_detection");
    public static final Gate.Requirement PROPOSE = Gate.Requirement.of(Set.of("epidemiologist"), PURPOSE, false);
    public static final Gate.Requirement DECIDE = Gate.Requirement.of(Set.of("government_reviewer"), PURPOSE, true);
    public static final Gate.Requirement EVALUATE = Gate.Requirement.of(Set.of("epidemiologist"), PURPOSE, false);
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("epidemiologist", "district_officer", "government_reviewer"), PURPOSE, false);

    public record ThresholdView(UUID thresholdId, String conditionCode, int windowDays, int minCases, int minCompletenessPercent, String versionLabel, String state, String proposedBy) {}
    public record EvaluationView(UUID evaluationId, UUID thresholdId, String conditionCode, LocalDate asOf, LocalDate windowStart, int caseCount, BigDecimal completenessPercent, String outcome, String review, String reviewReason, String note, Instant createdAt) {}
    public record CurveDay(LocalDate onsetDate, long cases) {}
    /** Effective PROBABLE or CONFIRMED episodes by onset date; {@code casesWithoutOnset} were reported in the range but have no known onset. */
    public record EpiCurve(String conditionCode, LocalDate from, LocalDate to, List<CurveDay> days, long casesWithoutOnset) {}
    public record Report(long evaluations, long signals, long inconclusive, long reviewed, long investigated, long dismissed, double meanHoursToReview, double falseSignalPercent) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    private final EpisodeService episodes;
    public OutbreakService(JdbcTemplate db, Gate gate, AuditService audit, EpisodeService episodes) { this.db = db; this.gate = gate; this.audit = audit; this.episodes = episodes; }

    private static final String T_STATE = "coalesce((select e.state from od_threshold_event e where e.tenant_id=t.tenant_id and e.threshold_id=t.threshold_id order by e.seq desc limit 1),'PROPOSED')";

    private ThresholdView threshold(Principal p, UUID id) {
        var r = db.query("select t.condition_code,t.window_days,t.min_cases,t.min_completeness_percent,t.version_label,t.proposed_by," + T_STATE + " as st from od_threshold t where t.tenant_id=? and t.threshold_id=?",
            (rs, i) -> new ThresholdView(id, rs.getString(1), rs.getInt(2), rs.getInt(3), rs.getInt(4), rs.getString(5), rs.getString("st"), rs.getString(6)), p.scope().tenantId(), id);
        if (r.isEmpty()) throw new FoundationExceptions.Missing();
        return r.getFirst();
    }

    @Transactional
    public ThresholdView propose(Principal p, UUID id, String conditionCode, int windowDays, int minCases, int minCompleteness, String versionLabel) {
        gate.require(p, "OUTBREAK_THRESHOLD_PROPOSE", PROPOSE);
        Check.required(id, "thresholdId"); Check.match(conditionCode, Check.CODE, "conditionCode"); Check.match(versionLabel, Check.CODE, "versionLabel");
        if (windowDays < 1 || windowDays > 90 || minCases < 1 || minCases > 100000 || minCompleteness < 1 || minCompleteness > 100) throw new IllegalArgumentException("Invalid threshold");
        var prior = db.query("select condition_code,window_days,min_cases,min_completeness_percent,version_label from od_threshold where tenant_id=? and threshold_id=?", (rs, i) -> new Object[] { rs.getString(1), rs.getInt(2), rs.getInt(3), rs.getInt(4), rs.getString(5) }, p.scope().tenantId(), id);
        if (!prior.isEmpty()) { Object[] o = prior.getFirst(); if (o[0].equals(conditionCode) && o[1].equals(windowDays) && o[2].equals(minCases) && o[3].equals(minCompleteness) && o[4].equals(versionLabel)) return threshold(p, id); throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED"); }
        if (!db.queryForList("select 1 from od_threshold where tenant_id=? and condition_code=? and version_label=?", Integer.class, p.scope().tenantId(), conditionCode, versionLabel).isEmpty()) throw new FoundationExceptions.Conflict("THRESHOLD_VERSION_EXISTS");
        db.update("insert into od_threshold(tenant_id,threshold_id,condition_code,window_days,min_cases,min_completeness_percent,version_label,proposed_by) values (?,?,?,?,?,?,?,?)", p.scope().tenantId(), id, conditionCode, windowDays, minCases, minCompleteness, versionLabel, p.actor());
        audit.record(p, "OUTBREAK_THRESHOLD_PROPOSE", "od_threshold", id.toString(), "outbreak_detection", "PROPOSED");
        return threshold(p, id);
    }

    @Transactional
    public ThresholdView decide(Principal p, UUID id, String decision, String approvalRef) {
        gate.require(p, "OUTBREAK_THRESHOLD_DECIDE", DECIDE);
        Check.in(decision, Set.of("APPROVE", "REJECT"), "decision"); Check.match(approvalRef, Check.REF, "approvalRef");
        ThresholdView t = threshold(p, id);
        String target = decision.equals("APPROVE") ? "APPROVED" : "REJECTED";
        if (t.state().equals(target)) return t;
        if (!t.state().equals("PROPOSED")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + t.state());
        if (p.actor().equals(t.proposedBy())) throw gate.reject(p, "OUTBREAK_THRESHOLD_DECIDE", "od_threshold", id.toString(), "outbreak_detection", "SELF_REVIEW_THRESHOLD");
        db.update("insert into od_threshold_event(tenant_id,threshold_id,state,approval_ref,actor) values (?,?,?,?,?)", p.scope().tenantId(), id, target, approvalRef, p.actor());
        audit.record(p, "OUTBREAK_THRESHOLD_DECIDE", "od_threshold", id.toString(), "outbreak_detection", target);
        return threshold(p, id);
    }

    private static final String E_REVIEW = "(select r.decision from od_review r where r.tenant_id=e.tenant_id and r.evaluation_id=e.evaluation_id)";

    private EvaluationView evaluation(Principal p, UUID id) {
        var r = db.query("select e.threshold_id,t.condition_code,e.as_of,e.window_start,e.case_count,e.completeness_percent,e.outcome,e.created_at," + E_REVIEW + " as rv,"
            + "(select r.reason_code from od_review r where r.tenant_id=e.tenant_id and r.evaluation_id=e.evaluation_id) as rr from od_evaluation e join od_threshold t on t.tenant_id=e.tenant_id and t.threshold_id=e.threshold_id where e.tenant_id=? and e.evaluation_id=?",
            (rs, i) -> { String o = rs.getString(7); return new EvaluationView(id, rs.getObject(1, UUID.class), rs.getString(2), rs.getDate(3).toLocalDate(), rs.getDate(4).toLocalDate(), rs.getInt(5), rs.getBigDecimal(6), o, rs.getString("rv"), rs.getString("rr"),
                o.equals("THRESHOLD_EXCEEDED") ? "SIGNAL_FOR_REVIEW_NOT_A_CONFIRMED_OUTBREAK" : o.equals("INCONCLUSIVE_LOW_COMPLETENESS") ? "REPORTING_TOO_INCOMPLETE_TO_CONCLUDE" : "BELOW_THRESHOLD_WITH_ADEQUATE_REPORTING", rs.getTimestamp(8).toInstant()); }, p.scope().tenantId(), id);
        if (r.isEmpty()) throw new FoundationExceptions.Missing();
        return r.getFirst();
    }

    /** Reporting completeness for the window: receipts over expected reports for active facilities whose reports fell due in the window. Null when nothing was expected. */
    private BigDecimal completeness(UUID t, LocalDate from, LocalDate to) {
        var row = db.queryForMap("select coalesce(sum(o.expected_count),0) as expected, coalesce(sum(least(o.expected_count,(select count(*) from perf_receipt r where r.tenant_id=o.tenant_id and r.obligation_id=o.obligation_id))),0) as got from perf_obligation o"
            + " where o.tenant_id=? and o.due_at >= ? and o.due_at < ? and coalesce((select e.state from facility_event e where e.tenant_id=o.tenant_id and e.facility_ref=o.facility_ref order by e.revision desc, e.seq desc limit 1),'')='ACTIVATED'",
            t, Timestamp.valueOf(from.atStartOfDay()), Timestamp.valueOf(to.plusDays(1).atStartOfDay()));
        long expected = ((Number) row.get("expected")).longValue(), got = ((Number) row.get("got")).longValue();
        return expected == 0 ? null : BigDecimal.valueOf(1000L * got / expected, 1);
    }

    /** Evaluates an approved threshold as of a date. Idempotent per threshold and day. */
    @Transactional
    public EvaluationView evaluate(Principal p, UUID evaluationId, UUID thresholdId, LocalDate asOf) {
        gate.require(p, "OUTBREAK_EVALUATE", EVALUATE);
        Check.required(evaluationId, "evaluationId"); Check.required(thresholdId, "thresholdId"); Check.required(asOf, "asOf");
        UUID t = p.scope().tenantId();
        var same = db.queryForList("select evaluation_id from od_evaluation where tenant_id=? and threshold_id=? and as_of=?", UUID.class, t, thresholdId, java.sql.Date.valueOf(asOf));
        if (!same.isEmpty()) return evaluation(p, same.getFirst());
        var byId = db.queryForList("select 1 from od_evaluation where tenant_id=? and evaluation_id=?", Integer.class, t, evaluationId);
        if (!byId.isEmpty()) throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        if (asOf.isAfter(LocalDate.now())) throw new IllegalArgumentException("Invalid asOf");
        ThresholdView th = threshold(p, thresholdId);
        if (!th.state().equals("APPROVED")) throw gate.reject(p, "OUTBREAK_EVALUATE", "od_threshold", thresholdId.toString(), "outbreak_detection", "THRESHOLD_NOT_APPROVED");
        LocalDate from = asOf.minusDays(th.windowDays() - 1L);
        int count = 0;
        for (UUID e : db.queryForList("select d.episode_id from disease_episode d where d.tenant_id=? and d.condition_code=? and coalesce(" + ONSET + ",(d.opened_at at time zone current_setting('TimeZone'))::date) between ? and ?",
                UUID.class, t, th.conditionCode(), java.sql.Date.valueOf(from), java.sql.Date.valueOf(asOf))) {
            String eff = episodes.episodeFor(p, e).effectiveClassification();
            if ("PROBABLE".equals(eff) || "CONFIRMED".equals(eff)) count++;
        }
        BigDecimal comp = completeness(t, from, asOf);
        boolean adequate = comp != null && comp.compareTo(BigDecimal.valueOf(th.minCompletenessPercent())) >= 0;
        String outcome = count >= th.minCases() ? "THRESHOLD_EXCEEDED" : adequate ? "BELOW_THRESHOLD" : "INCONCLUSIVE_LOW_COMPLETENESS";
        db.update("insert into od_evaluation(tenant_id,evaluation_id,threshold_id,as_of,window_start,case_count,completeness_percent,outcome,evaluated_by) values (?,?,?,?,?,?,?,?,?)", t, evaluationId, thresholdId, java.sql.Date.valueOf(asOf), java.sql.Date.valueOf(from), count, comp, outcome, p.actor());
        audit.record(p, "OUTBREAK_EVALUATE", "od_evaluation", evaluationId.toString(), "outbreak_detection", outcome);
        return evaluation(p, evaluationId);
    }

    /** Earliest symptom onset among the episode's currently linked signals that are not retracted (alias d = disease_episode). */
    static final String ONSET = "(select min(s.onset_date) from episode_signal_link l join case_signal s on s.tenant_id=l.tenant_id and s.signal_id=l.signal_id"
        + " where l.tenant_id=d.tenant_id and l.episode_id=d.episode_id and l.action='LINKED' and not exists(select 1 from episode_signal_link u where u.tenant_id=l.tenant_id and u.signal_id=l.signal_id and u.seq>l.seq)"
        + " and coalesce((select e.state from case_signal_event e where e.tenant_id=s.tenant_id and e.signal_id=s.signal_id order by e.seq desc limit 1),'')<>'RETRACTED')";

    /** Epidemic curve by symptom onset for one condition over at most 366 days. Every day in the range is listed, zero days included. */
    @Transactional(readOnly = true)
    public EpiCurve epiCurve(Principal p, String conditionCode, LocalDate from, LocalDate to) {
        gate.require(p, "OUTBREAK_EPI_CURVE", READ);
        Check.match(conditionCode, Check.CODE, "conditionCode"); Check.required(from, "from"); Check.required(to, "to");
        if (to.isBefore(from) || from.plusDays(365).isBefore(to)) throw new IllegalArgumentException("Invalid range");
        UUID t = p.scope().tenantId();
        Map<LocalDate, Long> byDay = new TreeMap<>();
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) byDay.put(d, 0L);
        long unknown = 0;
        var rows = db.query("select d.episode_id," + ONSET + " as onset,(d.opened_at at time zone current_setting('TimeZone'))::date as reported from disease_episode d where d.tenant_id=? and d.condition_code=?"
            + " and coalesce(" + ONSET + ",(d.opened_at at time zone current_setting('TimeZone'))::date) between ? and ?",
            (rs, i) -> new Object[] { rs.getObject(1, UUID.class), rs.getObject(2, LocalDate.class) }, t, conditionCode, java.sql.Date.valueOf(from), java.sql.Date.valueOf(to));
        for (Object[] r : rows) {
            String eff = episodes.episodeFor(p, (UUID) r[0]).effectiveClassification();
            if (!"PROBABLE".equals(eff) && !"CONFIRMED".equals(eff)) continue;
            if (r[1] == null) unknown++; else byDay.merge((LocalDate) r[1], 1L, Long::sum);
        }
        return new EpiCurve(conditionCode, from, to, byDay.entrySet().stream().map(e -> new CurveDay(e.getKey(), e.getValue())).toList(), unknown);
    }

    /** A person reviews a threshold signal: open an investigation, or dismiss it with a reason. Neither confirms an outbreak. */
    @Transactional
    public EvaluationView review(Principal p, UUID evaluationId, String decision, String reasonCode) {
        gate.require(p, "OUTBREAK_REVIEW", EVALUATE);
        Check.in(decision, Set.of("INVESTIGATE", "DISMISS"), "decision");
        if (decision.equals("DISMISS")) Check.match(reasonCode, Check.CODE, "reasonCode");
        EvaluationView e = evaluation(p, evaluationId);
        if (e.review() != null) { if (e.review().equals(decision)) return e; throw new FoundationExceptions.Conflict("INVALID_STATE_" + e.review()); }
        if (e.outcome().equals("BELOW_THRESHOLD")) throw gate.reject(p, "OUTBREAK_REVIEW", "od_evaluation", evaluationId.toString(), "outbreak_detection", "NO_SIGNAL_TO_REVIEW");
        db.update("insert into od_review(tenant_id,evaluation_id,decision,reason_code,actor) values (?,?,?,?,?)", p.scope().tenantId(), evaluationId, decision, decision.equals("DISMISS") ? reasonCode : null, p.actor());
        audit.record(p, "OUTBREAK_REVIEW", "od_evaluation", evaluationId.toString(), "outbreak_detection", decision);
        return evaluation(p, evaluationId);
    }

    @Transactional(readOnly = true)
    public EvaluationView detail(Principal p, UUID id) { gate.require(p, "OUTBREAK_READ", READ); return evaluation(p, id); }

    @Transactional(readOnly = true)
    public List<EvaluationView> evaluations(Principal p) { return evaluationsPage(p, null, null).items(); }

    @Transactional(readOnly = true)
    public Keyset.Page<EvaluationView> evaluationsPage(Principal p, String cursor, Integer limit) {
        gate.require(p, "OUTBREAK_LIST", READ);
        return Keyset.ofIds(db, "od_evaluation", "evaluation_id", "created_at", "", p.scope().tenantId(), new Object[0], cursor, limit, i -> evaluation(p, i));
    }

    @Transactional(readOnly = true)
    public List<ThresholdView> thresholds(Principal p) { return thresholdsPage(p, null, null).items(); }

    @Transactional(readOnly = true)
    public Keyset.Page<ThresholdView> thresholdsPage(Principal p, String cursor, Integer limit) {
        gate.require(p, "OUTBREAK_THRESHOLD_LIST", READ);
        return Keyset.ofIds(db, "od_threshold", "threshold_id", "created_at", "", p.scope().tenantId(), new Object[0], cursor, limit, i -> threshold(p, i));
    }

    @Transactional(readOnly = true)
    public Report report(Principal p) {
        gate.require(p, "OUTBREAK_REPORT", READ);
        long signals = 0, inc = 0, reviewed = 0, inv = 0, dis = 0; var all = Keyset.all((c, n) -> Keyset.ofIds(db, "od_evaluation", "evaluation_id", "", p.scope().tenantId(), new Object[0], c, n, i -> evaluation(p, i)));
        for (EvaluationView e : all) {
            if (e.outcome().equals("THRESHOLD_EXCEEDED")) signals++; if (e.outcome().equals("INCONCLUSIVE_LOW_COMPLETENESS")) inc++;
            if (e.review() != null) { reviewed++; if (e.review().equals("INVESTIGATE")) inv++; else dis++; }
        }
        Double hours = db.queryForObject("select avg(extract(epoch from (r.occurred_at - e.created_at))/3600.0) from od_review r join od_evaluation e on e.tenant_id=r.tenant_id and e.evaluation_id=r.evaluation_id where r.tenant_id=?", Double.class, p.scope().tenantId());
        return new Report(all.size(), signals, inc, reviewed, inv, dis, hours == null ? 0 : Math.round(hours * 100) / 100.0, reviewed == 0 ? 0 : Math.round(10000.0 * dis / reviewed) / 100.0);
    }
}

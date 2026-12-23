package com.opeshealth.medisentria.surveillance;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import com.opeshealth.medisentria.foundation.settings.Setting;
import com.opeshealth.medisentria.foundation.settings.Settings;
import com.opeshealth.medisentria.reporting.AreaDisclosure;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * MS-26 automatic early-warning alerts. SIGNALS: a checked human and a checked animal warning signal in the same district within the organisation's window. CASES: an approved rule links a type of
 * animal, plant or environmental signal to a human condition, and enough people with that condition were reported in the same district within the rule's window. Raised in the transaction that
 * completes the pair, whichever side comes last. An alert says "same place, same time, look into it"; it never says that one caused the other, and it changes no case.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class OneHealthAlertService {
    /** Both sides look at an alert: One Health staff, and the people who follow human cases. Facility-scoped readers see their own district only. */
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("one_health_officer", "incident_commander", "surveillance_officer", "district_officer"), Set.of("one_health_surveillance", "disease_surveillance"), false);
    public static final Gate.Requirement DECIDE = Gate.Requirement.of(Set.of("one_health_officer", "incident_commander", "district_officer"), Set.of("one_health_surveillance", "disease_surveillance"), false);
    static final Set<String> STATES = Set.of("OPEN", "INVESTIGATING", "CLOSED");
    private static final String PURPOSE = OneHealthService.PURPOSE_NAME;

    public record RuleCommand(UUID ruleId, String sector, String signalType, String codeSystem, String codeVersion, String conditionCode, Integer windowDays, Integer minCases, String basisRef) {}
    public record RuleView(UUID ruleId, String sector, String signalType, String codeSystem, String codeVersion, String conditionCode, int windowDays, int minCases, String basisRef, String proposedBy, String state) {}
    /** humanCases is rounded, or withheld when small. signalRef and humanSignalRef name the warning signals behind the alert. */
    public record AlertView(UUID alertId, String kind, String districtCode, String districtName, UUID signalId, String signalRef, String sector, String signalType, Instant observedAt, UUID humanSignalId, String humanSignalRef,
                            String conditionCode, AreaDisclosure.Cell humanCases, int windowDays, Instant createdAt, String state, String reasonCode, String decidedBy, Instant decidedAt) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    public OneHealthAlertService(JdbcTemplate db, Gate gate, AuditService audit) { this.db = db; this.gate = gate; this.audit = audit; }

    // ---------- raising ----------
    /** The district of a signal: its own area, or the one above its health area, in the geography it was recorded with. */
    private static String district(String s) { return "(select case d.level when 'DISTRICT' then d.code when 'HEALTH_AREA' then d.parent_code end from geography_unit d where d.tenant_id=" + s + ".tenant_id and d.version_id=" + s + ".geography_version_id and d.code=" + s + ".area_code)"; }
    private static String checked(String s) { return "exists(select 1 from oh_validation v where v.tenant_id=" + s + ".tenant_id and v.signal_id=" + s + ".signal_id and v.decision='VALIDATED')"; }
    private static final String DISTRICT_NAME = "coalesce((select u.name from geography_unit u where u.tenant_id=x.tenant_id and u.version_id=x.geography_version_id and u.code=x.district),x.district)";
    private static final String IN_FORCE = "exists(select 1 from oh_alert_rule_event e where e.tenant_id=r.tenant_id and e.rule_id=r.rule_id and e.state='APPROVED') and not exists(select 1 from oh_alert_rule_event e where e.tenant_id=r.tenant_id and e.rule_id=r.rule_id and e.state='ENDED')";

    /** One at a time per organisation, until commit: two people completing a pair at the same moment can then never both miss it. */
    private void lock(UUID t) { db.queryForList("select pg_advisory_xact_lock(hashtextextended(?, 0))", Object.class, "oh_alert|" + t); }

    /** Called in the transaction that validates a signal. */
    @Transactional(propagation = Propagation.MANDATORY)
    void onSignalValidated(Principal p, UUID signalId) {
        UUID t = p.scope().tenantId();
        lock(t);
        int days = Settings.value(db, t, Setting.ONE_HEALTH_ALERT_DAYS);
        raised(p, db.queryForList("insert into oh_alert(tenant_id,alert_id,kind,signal_id,human_signal_id,district_code,district_name,window_days)"
            + " select x.tenant_id,gen_random_uuid(),'SIGNALS',x.signal_id,x.human,x.district," + DISTRICT_NAME + ",? from (select a.tenant_id,a.signal_id,a.geography_version_id,h.signal_id as human," + district("a") + " as district from oh_signal a join oh_signal h on h.tenant_id=a.tenant_id"
            + " and h.sector='HUMAN' and abs(extract(epoch from (h.observed_at-a.observed_at)))<=?*86400 where a.tenant_id=? and a.sector='ANIMAL' and (a.signal_id=? or h.signal_id=?) and " + checked("a") + " and " + checked("h") + " and " + district("a") + "=" + district("h") + ") x"
            + " on conflict do nothing returning alert_id", UUID.class, days, days, t, signalId, signalId));
        cases(p, "a.signal_id=?", signalId);
    }

    /** Called in the transaction that reports or classifies a human case; costs one short query when no rule watches the condition. */
    @Transactional(propagation = Propagation.MANDATORY)
    void onHumanCase(Principal p, String codeSystem, String codeVersion, String conditionCode) {
        UUID t = p.scope().tenantId();
        if (db.queryForList("select 1 from oh_alert_rule r where r.tenant_id=? and r.code_system=? and r.code_version=? and r.condition_code=? and " + IN_FORCE + " limit 1", Integer.class, t, codeSystem, codeVersion, conditionCode).isEmpty()) return;
        lock(t);
        cases(p, "r.code_system=? and r.code_version=? and r.condition_code=?", codeSystem, codeVersion, conditionCode);
    }

    /** Different people with the condition, reported (not withdrawn, not set aside) by facilities of the signal's district, within the rule's days on either side of the signal. */
    private void cases(Principal p, String which, Object... binds) {
        List<Object> b = new ArrayList<>(List.of(p.scope().tenantId())); b.addAll(Arrays.asList(binds));
        raised(p, db.queryForList("insert into oh_alert(tenant_id,alert_id,kind,signal_id,rule_id,human_cases,district_code,district_name,window_days)"
            + " select x.tenant_id,gen_random_uuid(),'CASES',x.signal_id,x.rule_id,x.n,x.district," + DISTRICT_NAME + ",x.window_days from (select y.*,(select count(distinct c.patient_link) from case_signal c where c.tenant_id=y.tenant_id and c.code_system=y.code_system"
            + " and c.code_version=y.code_version and c.condition_code=y.condition_code and c.event_time between y.observed_at-make_interval(days => y.window_days) and y.observed_at+make_interval(days => y.window_days)"
            + " and (select e.state from case_signal_event e where e.tenant_id=c.tenant_id and e.signal_id=c.signal_id order by e.seq desc limit 1) in ('CANDIDATE','CLASSIFIED')"
            + " and (select case d.level when 'DISTRICT' then d.code when 'HEALTH_AREA' then d.parent_code end from geography_unit d where d.tenant_id=y.tenant_id and d.version_id=y.geography_version_id"
            + " and d.code=(select f.geography_code from facility_submission f where f.tenant_id=c.tenant_id and f.facility_ref=c.facility_id order by f.revision desc limit 1))=y.district) as n"
            + " from (select a.tenant_id,a.signal_id,a.geography_version_id,a.observed_at,r.rule_id,r.window_days,r.min_cases,r.code_system,r.code_version,r.condition_code," + district("a") + " as district from oh_alert_rule r join oh_signal a on a.tenant_id=r.tenant_id"
            + " and a.sector=r.sector and a.signal_type=r.signal_type where r.tenant_id=? and " + which + " and " + IN_FORCE + " and " + checked("a")
            + " and a.observed_at>clock_timestamp()-make_interval(days => 2*r.window_days) and not exists(select 1 from oh_alert o where o.tenant_id=a.tenant_id and o.signal_id=a.signal_id and o.rule_id=r.rule_id)) y) x where x.n>=x.min_cases"
            + " on conflict do nothing returning alert_id", UUID.class, b.toArray()));
    }
    private void raised(Principal p, List<UUID> ids) { for (UUID id : ids) audit.record(p, "ONE_HEALTH_ALERT_RAISE", "oh_alert", id.toString(), PURPOSE, "OPEN"); }

    // ---------- rules ----------
    private static final String RULE_STATE = "coalesce((select e.state from oh_alert_rule_event e where e.tenant_id=r.tenant_id and e.rule_id=r.rule_id order by e.seq desc limit 1),'PROPOSED')";
    private static final RowMapper<RuleView> RULE = (rs, i) -> new RuleView(rs.getObject("rule_id", UUID.class), rs.getString("sector"), rs.getString("signal_type"), rs.getString("code_system"), rs.getString("code_version"), rs.getString("condition_code"),
        rs.getInt("window_days"), rs.getInt("min_cases"), rs.getString("basis_ref"), rs.getString("proposed_by"), rs.getString("state"));
    private Optional<RuleView> rule(UUID t, UUID id) { return db.query("select r.*," + RULE_STATE + " as state from oh_alert_rule r where r.tenant_id=? and r.rule_id=?", RULE, t, id).stream().findFirst(); }

    @Transactional
    public RuleView proposeRule(Principal p, RuleCommand c) {
        gate.require(p, "ONE_HEALTH_RULE_PROPOSE", SurveillanceService.POLICY_PROPOSE);
        Check.required(c, "command"); Check.required(c.ruleId(), "ruleId"); Check.in(c.sector(), Set.of("ANIMAL", "PLANT", "ENVIRONMENT"), "sector"); Check.match(c.signalType(), Check.CODE, "signalType");
        Check.text(c.codeSystem(), 160, "codeSystem"); Check.text(c.codeVersion(), 80, "codeVersion"); Check.text(c.conditionCode(), 80, "conditionCode"); Check.match(c.basisRef(), Check.REF, "basisRef");
        if (c.windowDays() == null || c.windowDays() < 1 || c.windowDays() > 60) throw new IllegalArgumentException("Invalid windowDays");
        if (c.minCases() == null || c.minCases() < 1 || c.minCases() > 1000) throw new IllegalArgumentException("Invalid minCases");
        UUID t = p.scope().tenantId();
        var prior = rule(t, c.ruleId());
        if (prior.isPresent()) {
            RuleView o = prior.get();
            if (new RuleCommand(o.ruleId(), o.sector(), o.signalType(), o.codeSystem(), o.codeVersion(), o.conditionCode(), o.windowDays(), o.minCases(), o.basisRef()).equals(c)) return o;
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        db.update("insert into oh_alert_rule(tenant_id,rule_id,sector,signal_type,code_system,code_version,condition_code,window_days,min_cases,basis_ref,proposed_by) values (?,?,?,?,?,?,?,?,?,?,?)",
            t, c.ruleId(), c.sector(), c.signalType(), c.codeSystem(), c.codeVersion(), c.conditionCode(), c.windowDays(), c.minCases(), c.basisRef(), p.actor());
        audit.record(p, "ONE_HEALTH_RULE_PROPOSE", "oh_alert_rule", c.ruleId().toString(), PURPOSE, "PROPOSED");
        return rule(t, c.ruleId()).orElseThrow();
    }

    /** APPROVE or REJECT a proposal, or END a rule in force; never by the person who proposed it. An approved rule looks at once at what was already reported. */
    @Transactional
    public RuleView decideRule(Principal p, UUID id, String decision, String approvalRef) {
        gate.require(p, "ONE_HEALTH_RULE_DECIDE", SurveillanceService.POLICY_DECIDE);
        Check.required(id, "ruleId"); Check.in(decision, Set.of("APPROVE", "REJECT", "END"), "decision"); Check.match(approvalRef, Check.REF, "approvalRef");
        UUID t = p.scope().tenantId();
        lock(t);
        RuleView v = rule(t, id).orElseThrow(FoundationExceptions.Missing::new);
        String target = switch (decision) { case "APPROVE" -> "APPROVED"; case "REJECT" -> "REJECTED"; default -> "ENDED"; };
        if (v.state().equals(target)) return v;
        if (!v.state().equals(decision.equals("END") ? "APPROVED" : "PROPOSED")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + v.state());
        if (v.proposedBy().equals(p.actor())) throw gate.reject(p, "ONE_HEALTH_RULE_DECIDE", "oh_alert_rule", id.toString(), PURPOSE, "SELF_APPROVAL");
        db.update("insert into oh_alert_rule_event(tenant_id,rule_id,state,approval_ref,actor) values (?,?,?,?,?)", t, id, target, approvalRef, p.actor());
        audit.record(p, "ONE_HEALTH_RULE_DECIDE", "oh_alert_rule", id.toString(), PURPOSE, target);
        if (target.equals("APPROVED")) cases(p, "r.rule_id=?", id);
        return rule(t, id).orElseThrow();
    }

    @Transactional(readOnly = true)
    public Keyset.Page<RuleView> rulesPage(Principal p, String cursor, Integer limit) {
        gate.requireScoped(p, "ONE_HEALTH_RULE_LIST", SurveillanceService.READ); // holds no facility or person data
        UUID t = p.scope().tenantId();
        return Keyset.ofIds(db, "oh_alert_rule", "rule_id", "created_at", "", t, new Object[0], cursor, limit, id -> rule(t, id).orElseThrow());
    }

    // ---------- alerts ----------
    private static final String SELECT = "select o.*,s.signal_ref,s.sector,s.signal_type,s.observed_at,h.signal_ref as human_ref,r.condition_code,e.state as st,e.reason_code,e.actor,e.occurred_at from oh_alert o join oh_signal s on s.tenant_id=o.tenant_id and s.signal_id=o.signal_id"
        + " left join oh_signal h on h.tenant_id=o.tenant_id and h.signal_id=o.human_signal_id left join oh_alert_rule r on r.tenant_id=o.tenant_id and r.rule_id=o.rule_id"
        + " left join lateral (select * from oh_alert_event x where x.tenant_id=o.tenant_id and x.alert_id=o.alert_id order by x.seq desc limit 1) e on true where o.tenant_id=? and (?::text[] is null or o.district_code=any(?::text[])) ";
    private static RowMapper<AlertView> map(int threshold) {
        return (rs, i) -> {
            Object n = rs.getObject("human_cases"); Timestamp at = rs.getTimestamp("occurred_at");
            return new AlertView(rs.getObject("alert_id", UUID.class), rs.getString("kind"), rs.getString("district_code"), rs.getString("district_name"), rs.getObject("signal_id", UUID.class), rs.getString("signal_ref"), rs.getString("sector"),
                rs.getString("signal_type"), rs.getTimestamp("observed_at").toInstant(), rs.getObject("human_signal_id", UUID.class), rs.getString("human_ref"), rs.getString("condition_code"),
                n == null ? null : AreaDisclosure.rounded(((Number) n).longValue(), threshold), rs.getInt("window_days"), rs.getTimestamp("created_at").toInstant(), rs.getString("st") == null ? "OPEN" : rs.getString("st"),
                rs.getString("reason_code"), rs.getString("actor"), at == null ? null : at.toInstant());
        };
    }
    /** The districts of the caller's facilities; null for an organisation-wide grant. */
    private String[] districts(Principal p, Set<UUID> facilities) {
        if (facilities == null) return null;
        return db.queryForList("select distinct case u.level when 'DISTRICT' then u.code when 'HEALTH_AREA' then u.parent_code end from facility_submission f join geography_unit u on u.tenant_id=f.tenant_id and u.code=f.geography_code"
            + " where f.tenant_id=? and f.facility_ref=any(?::uuid[]) and f.revision=(select max(x.revision) from facility_submission x where x.tenant_id=f.tenant_id and x.facility_ref=f.facility_ref) and u.level<>'REGION'",
            String.class, p.scope().tenantId(), facilities.toArray(UUID[]::new)).toArray(String[]::new);
    }

    @Transactional(readOnly = true)
    public Keyset.Page<AlertView> alertsPage(Principal p, String state, String cursor, Integer limit) {
        String[] in = districts(p, gate.requireScoped(p, "ONE_HEALTH_ALERT_LIST", READ));
        String wanted = state == null || state.isBlank() ? null : Check.in(state, STATES, "state");
        UUID t = p.scope().tenantId();
        int size = Keyset.size(limit);
        return Keyset.page(db.query("select * from (" + SELECT + ") z where (?::text is null or coalesce(z.st,'OPEN')=?) and " + Keyset.seek("z.created_at", "z.alert_id") + Keyset.order("z.created_at", "z.alert_id") + "limit ?",
            Keyset.keyed(map(Settings.smallCountThreshold(db, t)), "created_at", "alert_id"), Keyset.binds(Keyset.after(cursor), size, t, in, in, wanted, wanted)), size);
    }

    /** A person takes the alert up (INVESTIGATE) or closes it (CLOSE), with a reason. Closing is final; a new checked signal raises a new alert. */
    @Transactional
    public AlertView decide(Principal p, UUID id, String decision, String reasonCode) {
        String[] in = districts(p, gate.requireScoped(p, "ONE_HEALTH_ALERT_DECIDE", DECIDE));
        Check.required(id, "alertId"); Check.in(decision, Set.of("INVESTIGATE", "CLOSE"), "decision"); Check.match(reasonCode, Check.CODE, "reasonCode");
        UUID t = p.scope().tenantId();
        lock(t);
        var mapper = map(Settings.smallCountThreshold(db, t));
        var row = db.query(SELECT + "and o.alert_id=?", mapper, t, in, in, id);
        if (row.isEmpty()) {
            if (in != null && !db.queryForList("select 1 from oh_alert where tenant_id=? and alert_id=?", Integer.class, t, id).isEmpty()) throw gate.outOfScope(p, "ONE_HEALTH_ALERT_DECIDE", "oh_alert", id.toString(), PURPOSE);
            throw new FoundationExceptions.Missing();
        }
        AlertView v = row.getFirst();
        String target = decision.equals("CLOSE") ? "CLOSED" : "INVESTIGATING";
        if (v.state().equals(target)) { if (reasonCode.equals(v.reasonCode())) return v; throw new FoundationExceptions.Conflict("INVALID_STATE_" + v.state()); }
        if (v.state().equals("CLOSED")) throw new FoundationExceptions.Conflict("INVALID_STATE_CLOSED");
        db.update("insert into oh_alert_event(tenant_id,alert_id,state,reason_code,actor) values (?,?,?,?,?)", t, id, target, reasonCode, p.actor());
        audit.record(p, "ONE_HEALTH_ALERT_DECIDE", "oh_alert", id.toString(), PURPOSE, target);
        return db.query(SELECT + "and o.alert_id=?", mapper, t, in, in, id).getFirst();
    }
}

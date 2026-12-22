package com.opeshealth.medisentria.foundation.settings;

import com.opeshealth.medisentria.DatabaseScope;
import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Propose, then approve or reject by a different person with fresh two-step sign-in. History is the two append-only tables. */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class SettingsService {
    private static final String PURPOSE_NAME = "foundation_administration";
    static final Set<String> PURPOSE = Set.of(PURPOSE_NAME);
    public static final Gate.Requirement READ = Gate.Requirement.of(Set.of("security_admin", "tenant_admin", "privacy_officer"), PURPOSE, false);
    public static final Gate.Requirement PROPOSE = Gate.Requirement.of(Set.of("security_admin", "tenant_admin"), PURPOSE, false);
    public static final Gate.Requirement DECIDE = Gate.Requirement.of(Set.of("security_admin", "privacy_officer"), PURPOSE, true);

    public record Change(UUID proposalId, String key, String value, int previousValue, String reason, String proposedBy, Instant proposedAt,
                         String state, String decidedBy, String decisionReason, Instant decidedAt) {}
    public record SettingView(String key, String group, String unit, int value, String source, int defaultValue, int floor, int ceiling, boolean raiseOnly,
                              String nameEn, String nameFr, String descriptionEn, String descriptionFr, List<Change> pending) {}
    public record Fixed(int stepUpSeconds, int supportAccessMinutes) {}
    public record Catalogue(List<SettingView> settings, Fixed deployment) {}
    public record Visible(int smallCountThreshold) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    private final DeploymentLimits limits;
    public SettingsService(JdbcTemplate db, Gate gate, AuditService audit, DeploymentLimits limits) { this.db = db; this.gate = gate; this.audit = audit; this.limits = limits; }

    private static final String SELECT = "select p.proposal_id,p.setting_key,p.value,p.previous_value,p.reason,p.proposed_by,p.created_at,coalesce(e.state,'PENDING') as state,e.actor,e.reason as decision_reason,e.occurred_at"
        + " from policy_setting_proposal p left join policy_setting_event e on e.tenant_id=p.tenant_id and e.proposal_id=p.proposal_id where p.tenant_id=?";
    private static final org.springframework.jdbc.core.RowMapper<Change> MAP = (rs, i) -> {
        OffsetDateTime decided = rs.getObject("occurred_at", OffsetDateTime.class);
        return new Change(rs.getObject("proposal_id", UUID.class), rs.getString("setting_key"), rs.getString("value"), rs.getInt("previous_value"), rs.getString("reason"), rs.getString("proposed_by"),
            rs.getObject("created_at", OffsetDateTime.class).toInstant(), rs.getString("state"), rs.getString("actor"), rs.getString("decision_reason"), decided == null ? null : decided.toInstant());
    };

    @Transactional
    public Catalogue catalogue(Principal p) {
        gate.require(p, "SETTING_READ", READ);
        UUID t = p.scope().tenantId();
        List<Change> pending = db.query(SELECT + " and e.proposal_id is null order by p.created_at,p.proposal_id", MAP, t);
        Set<String> approved = new HashSet<>(db.queryForList("select distinct p.setting_key from policy_setting_event e join policy_setting_proposal p on p.tenant_id=e.tenant_id and p.proposal_id=e.proposal_id"
            + " where e.tenant_id=? and e.state='APPROVED'", String.class, t));
        List<SettingView> views = new ArrayList<>();
        for (Setting s : Setting.values()) {
            views.add(new SettingView(s.key, s.group, s.unit, Settings.value(db, t, s), approved.contains(s.key) ? "APPROVED" : "DEFAULT", s.defaultValue, s.floor, s.ceiling, s.raiseOnly,
                s.nameEn, s.nameFr, s.descriptionEn, s.descriptionFr, pending.stream().filter(c -> c.key().equals(s.key)).toList()));
        }
        return new Catalogue(views, new Fixed(limits.stepUpSeconds(), limits.supportAccessMinutes()));
    }

    /** Proposals and decisions for one setting, newest first (the latest 200). */
    @Transactional
    public List<Change> history(Principal p, String key) {
        gate.require(p, "SETTING_HISTORY", READ);
        Setting s = Setting.of(key);
        return db.query(SELECT + " and p.setting_key=? order by p.created_at desc,p.proposal_id limit 200", MAP, p.scope().tenantId(), s.key);
    }

    /** The values screens need in order to explain a report. No step-up, no role: it discloses nothing about any person. */
    @Transactional
    public Visible visible(Principal p) {
        gate.requireAuthenticated(p, "SETTING_VISIBLE");
        return new Visible(Settings.smallCountThreshold(db, p.scope().tenantId()));
    }

    @Transactional
    public Change propose(Principal p, UUID proposalId, String key, Long value, String reason) {
        gate.require(p, "SETTING_PROPOSE", PROPOSE);
        Check.required(proposalId, "proposalId"); Check.required(value, "value"); Check.text(reason, 1000, "reason");
        Setting s = Setting.of(key);
        UUID t = p.scope().tenantId();
        lock(t, s);
        var prior = db.query(SELECT + " and p.proposal_id=?", MAP, t, proposalId);
        if (!prior.isEmpty()) {
            Change c = prior.getFirst();
            if (c.key().equals(s.key) && c.value().equals(String.valueOf(value)) && c.reason().equals(reason) && c.proposedBy().equals(p.actor())) return c;
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        int current = Settings.value(db, t, s);
        String problem = problem(s, value, current);
        if (problem != null) throw gate.reject(p, "SETTING_PROPOSE", "policy_setting", s.key, PURPOSE_NAME, problem);
        db.update("insert into policy_setting_proposal(tenant_id,proposal_id,setting_key,value,previous_value,reason,proposed_by) values (?,?,?,?,?,?,?)",
            t, proposalId, s.key, String.valueOf(value), current, reason, p.actor());
        audit.record(p, "SETTING_PROPOSE", "policy_setting", s.key, PURPOSE_NAME, "PROPOSED:" + current + "-" + value);
        return change(t, proposalId);
    }

    @Transactional
    public Change decide(Principal p, UUID proposalId, String decision, String reason) {
        Check.required(proposalId, "proposalId"); Check.in(decision, Set.of("APPROVE", "REJECT"), "decision"); Check.text(reason, 1000, "reason");
        gate.require(p, "SETTING_" + decision, DECIDE);
        UUID t = p.scope().tenantId();
        Setting s = Setting.of(change(t, proposalId).key());
        lock(t, s);
        Change c = change(t, proposalId);
        String target = decision.equals("APPROVE") ? "APPROVED" : "REJECTED";
        if (c.proposedBy().equals(p.actor())) throw gate.reject(p, "SETTING_" + decision, "policy_setting", s.key, PURPOSE_NAME, "SELF_APPROVAL");
        if (c.state().equals(target) && p.actor().equals(c.decidedBy())) return c;
        if (!c.state().equals("PENDING")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + c.state());
        if (target.equals("APPROVED")) {
            int current = Settings.value(db, t, s);
            long value;
            try { value = Long.parseLong(c.value()); } catch (NumberFormatException ex) { value = Long.MIN_VALUE; }
            // The approver agrees to "from previousValue to value": if another change was approved meanwhile, that is no longer what would happen.
            String problem = current != c.previousValue() ? "SETTING_PROPOSAL_OUT_OF_DATE" : problem(s, value, current);
            if (problem != null) throw gate.reject(p, "SETTING_APPROVE", "policy_setting", s.key, PURPOSE_NAME, problem);
        }
        db.update("insert into policy_setting_event(tenant_id,proposal_id,state,reason,actor) values (?,?,?,?,?)", t, proposalId, target, reason, p.actor());
        audit.record(p, "SETTING_" + decision, "policy_setting", s.key, PURPOSE_NAME, target + ":" + c.previousValue() + "-" + c.value());
        return change(t, proposalId);
    }

    private static String problem(Setting s, long value, int current) {
        if (!s.allows(value)) return "SETTING_OUT_OF_RANGE";
        if (value == current) return "SETTING_UNCHANGED";
        if (s.raiseOnly && value < current) return "SETTING_MAY_ONLY_BE_RAISED";
        return null;
    }

    private void lock(UUID tenant, Setting s) { db.queryForObject("select pg_advisory_xact_lock(hashtextextended(?,0))::text", String.class, "setting:" + tenant + ":" + s.key); }

    private Change change(UUID tenant, UUID proposalId) {
        var rows = db.query(SELECT + " and p.proposal_id=?", MAP, tenant, proposalId);
        if (rows.isEmpty()) throw new FoundationExceptions.Missing();
        return rows.getFirst();
    }
}

package com.opeshealth.medisentria.surveillance;

import com.opeshealth.medisentria.Scope;
import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import com.opeshealth.medisentria.foundation.facility.FacilityEligibility;
import com.opeshealth.medisentria.foundation.settings.CountryProfile;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * MS-04: which notifications the system prepares by itself, and to whom corrections go out by themselves. Both are approved data: proposed by one person, approved by another with a fresh
 * two-step sign-in, and off until then. The system acts under its own name inside the transaction of the person who classified the case, behind a savepoint: when it fails, the
 * classification stands and staff see that a notification still has to be prepared.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class NotificationAutomationService {
    static final String ACTOR = "system:notification-preparer";
    private static final String PURPOSE = "disease_surveillance", TYPE = "notification_setting";
    private static final Set<String> RULE_MODES = Set.of("OFF", "PREPARE", "PREPARE_AND_SEND"), RECIPIENT_MODES = Set.of("BY_HAND", "AUTOMATIC");

    /** kind RULE: the case code, a mode (OFF, PREPARE, PREPARE_AND_SEND) and the recipient. kind RECIPIENT: the recipient and how corrections reach it (BY_HAND, AUTOMATIC). */
    public record SettingCommand(UUID settingId, String kind, String codeSystem, String codeVersion, String diseaseCode, String mode, String recipientRef) {}
    /** inForce: the latest approved setting of its case code or recipient, and not ended. */
    public record SettingView(UUID settingId, String kind, String codeSystem, String codeVersion, String diseaseCode, String mode, String recipientRef, String proposedBy, String state, String decidedBy, boolean inForce) {}
    record Draft(UUID signalId, String recipientRef, String legalBasis, Instant deadline) {}
    private record InForce(UUID settingId, String mode, String recipientRef) {}
    private static final class Failed extends RuntimeException { Failed(String reason) { super(reason, null, false, false); } }

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    private final NotificationDeliveryService delivery;
    private final TransactionTemplate savepoint;
    public NotificationAutomationService(JdbcTemplate db, Gate gate, AuditService audit, NotificationDeliveryService delivery, PlatformTransactionManager transactions) {
        this.db = db; this.gate = gate; this.audit = audit; this.delivery = delivery;
        this.savepoint = new TransactionTemplate(transactions); this.savepoint.setPropagationBehavior(TransactionDefinition.PROPAGATION_NESTED);
    }

    /** The system acting in this person's transaction: the same organisation and facility, never the person's name. */
    static Principal system(Principal p) { return new Principal(new Scope(p.scope().tenantId(), p.scope().facilityId(), ACTOR), null, Instant.now(), null, Set.of(), null); }

    // ---------- settings ----------
    private static final String STATE = "coalesce((select e.state from notification_setting_event e where e.tenant_id=c.tenant_id and e.setting_id=c.setting_id order by e.seq desc limit 1),'PROPOSED')";
    /** The latest approved setting x for the same thing as c. */
    private static final String LATEST = "(select x.setting_id from notification_setting x join notification_setting_event e on e.tenant_id=x.tenant_id and e.setting_id=x.setting_id and e.state='APPROVED' where x.tenant_id=c.tenant_id and x.kind=c.kind"
        + " and (case when c.kind='RULE' then x.code_system=c.code_system and x.code_version=c.code_version and x.disease_code=c.disease_code else x.recipient_ref=c.recipient_ref end) order by e.seq desc limit 1)";
    private static final String SELECT = "select c.*," + STATE + " as state,(select e.actor from notification_setting_event e where e.tenant_id=c.tenant_id and e.setting_id=c.setting_id order by e.seq desc limit 1) as decided_by,"
        + "(" + STATE + "='APPROVED' and " + LATEST + "=c.setting_id) as in_force from notification_setting c where c.tenant_id=? ";
    private static final RowMapper<SettingView> MAP = (rs, i) -> new SettingView(rs.getObject("setting_id", UUID.class), rs.getString("kind"), rs.getString("code_system"), rs.getString("code_version"), rs.getString("disease_code"),
        rs.getString("mode"), rs.getString("recipient_ref"), rs.getString("proposed_by"), rs.getString("state"), rs.getString("decided_by"), rs.getBoolean("in_force"));

    private Optional<InForce> inForce(UUID t, String where, Object... binds) {
        List<Object> b = new ArrayList<>(List.of(t)); b.addAll(Arrays.asList(binds));
        return db.query("select c.setting_id,c.mode,c.recipient_ref from notification_setting c where c.tenant_id=? and " + where + " and " + STATE + "='APPROVED' and " + LATEST + "=c.setting_id limit 1",
            (rs, i) -> new InForce(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)), b.toArray()).stream().findFirst();
    }
    private Optional<InForce> rule(UUID t, String system, String version, String code) { return inForce(t, "c.kind='RULE' and c.code_system=? and c.code_version=? and c.disease_code=?", system, version, code); }
    private Optional<InForce> recipient(UUID t, String ref) { return inForce(t, "c.kind='RECIPIENT' and c.recipient_ref=?", ref); }
    boolean correctionsAutomatic(UUID t, String recipientRef) { return recipient(t, recipientRef).map(r -> r.mode().equals("AUTOMATIC")).orElse(false); }

    private void lock(UUID t) { db.queryForList("select pg_advisory_xact_lock(hashtextextended(?, 0))", Object.class, "notification_setting|" + t); }
    private Optional<SettingView> setting(UUID t, UUID id) { return db.query(SELECT + "and c.setting_id=?", MAP, t, id).stream().findFirst(); }

    /** What a rule names must itself be approved: checked when it is proposed, when it is approved, and each time a draft is prepared. */
    private String problem(UUID t, String kind, String system, String version, String code, String mode, String recipient) {
        if (!kind.equals("RULE")) return null;
        if (!Boolean.TRUE.equals(db.queryForObject("select exists(select 1 from case_policy c join case_policy_event e on e.tenant_id=c.tenant_id and e.policy_id=c.policy_id and e.state='APPROVED' where c.tenant_id=? and c.code_system=? and c.code_version=? and c.disease_code=?)",
            Boolean.class, t, system, version, code))) return "NO_APPROVED_POLICY";
        return mode.equals("OFF") || recipient(t, recipient).isPresent() ? null : "RECIPIENT_NOT_APPROVED";
    }

    @Transactional
    public SettingView propose(Principal p, SettingCommand c) {
        gate.require(p, "NOTIFICATION_SETTING_PROPOSE", SurveillanceService.POLICY_PROPOSE);
        Check.required(c, "command"); Check.required(c.settingId(), "settingId"); Check.in(c.kind(), Set.of("RULE", "RECIPIENT"), "kind");
        boolean rule = c.kind().equals("RULE");
        Check.in(c.mode(), rule ? RULE_MODES : RECIPIENT_MODES, "mode");
        String system = rule ? Check.text(c.codeSystem(), 160, "codeSystem") : null, version = rule ? Check.text(c.codeVersion(), 80, "codeVersion") : null, code = rule ? Check.text(c.diseaseCode(), 80, "diseaseCode") : null;
        String recipient = c.mode().equals("OFF") ? null : Check.match(c.recipientRef(), Check.REF, "recipientRef");
        UUID t = p.scope().tenantId();
        lock(t);
        var prior = setting(t, c.settingId());
        if (prior.isPresent()) {
            SettingView o = prior.get();
            if (o.kind().equals(c.kind()) && o.mode().equals(c.mode()) && Objects.equals(o.recipientRef(), recipient) && Objects.equals(o.codeSystem(), system) && Objects.equals(o.codeVersion(), version) && Objects.equals(o.diseaseCode(), code) && o.proposedBy().equals(p.actor())) return o;
            throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        }
        String problem = problem(t, c.kind(), system, version, code, c.mode(), recipient);
        if (problem != null) throw gate.reject(p, "NOTIFICATION_SETTING_PROPOSE", TYPE, c.settingId().toString(), PURPOSE, problem);
        db.update("insert into notification_setting(tenant_id,setting_id,kind,code_system,code_version,disease_code,recipient_ref,mode,proposed_by) values (?,?,?,?,?,?,?,?,?)", t, c.settingId(), c.kind(), system, version, code, recipient, c.mode(), p.actor());
        audit.record(p, "NOTIFICATION_SETTING_PROPOSE", TYPE, c.settingId().toString(), PURPOSE, "PROPOSED", c.mode());
        return setting(t, c.settingId()).orElseThrow();
    }

    /** APPROVE or REJECT a proposal, or END one in force; never by the person who proposed it, always with a fresh two-step sign-in. */
    @Transactional
    public SettingView decide(Principal p, UUID id, String decision, String approvalRef) {
        gate.require(p, "NOTIFICATION_SETTING_DECIDE", SurveillanceService.POLICY_DECIDE);
        Check.required(id, "settingId"); Check.in(decision, Set.of("APPROVE", "REJECT", "END"), "decision"); Check.match(approvalRef, Check.REF, "approvalRef");
        UUID t = p.scope().tenantId();
        lock(t);
        SettingView v = setting(t, id).orElseThrow(FoundationExceptions.Missing::new);
        String target = switch (decision) { case "APPROVE" -> "APPROVED"; case "REJECT" -> "REJECTED"; default -> "ENDED"; };
        if (v.state().equals(target)) return v;
        if (!v.state().equals(decision.equals("END") ? "APPROVED" : "PROPOSED")) throw new FoundationExceptions.Conflict("INVALID_STATE_" + v.state());
        if (v.proposedBy().equals(p.actor())) throw gate.reject(p, "NOTIFICATION_SETTING_DECIDE", TYPE, id.toString(), PURPOSE, "SELF_APPROVAL");
        String problem = target.equals("APPROVED") ? problem(t, v.kind(), v.codeSystem(), v.codeVersion(), v.diseaseCode(), v.mode(), v.recipientRef()) : null;
        if (problem != null) throw gate.reject(p, "NOTIFICATION_SETTING_DECIDE", TYPE, id.toString(), PURPOSE, problem);
        db.update("insert into notification_setting_event(tenant_id,setting_id,state,approval_ref,actor) values (?,?,?,?,?)", t, id, target, approvalRef, p.actor());
        audit.record(p, "NOTIFICATION_SETTING_DECIDE", TYPE, id.toString(), PURPOSE, target, v.mode());
        return setting(t, id).orElseThrow();
    }

    /** Newest first. Holds no facility or person data. */
    @Transactional(readOnly = true)
    public Keyset.Page<SettingView> page(Principal p, String cursor, Integer limit) {
        gate.requireScoped(p, "NOTIFICATION_SETTING_LIST", SurveillanceService.READ);
        int size = Keyset.size(limit);
        return Keyset.page(db.query(SELECT + "and " + Keyset.seek("c.created_at", "c.setting_id") + Keyset.order("c.created_at", "c.setting_id") + "limit ?", Keyset.keyed(MAP, "created_at", "setting_id"),
            Keyset.binds(Keyset.after(cursor), size, p.scope().tenantId())), size);
    }

    // ---------- preparing ----------
    /** Why a case still has no notification although the system should have prepared one; null when there is nothing to do. For a query over case_signal s. */
    static final String PROBLEM = "(select x.reason from (select y.outcome,y.reason from notification_preparation y where y.tenant_id=s.tenant_id and y.signal_id=s.signal_id order by y.seq desc limit 1) x where x.outcome='FAILED'"
        + " and (select e.state from case_signal_event e where e.tenant_id=s.tenant_id and e.signal_id=s.signal_id order by e.seq desc limit 1)='CLASSIFIED' and not exists(select 1 from notification m where m.tenant_id=s.tenant_id and m.signal_id=s.signal_id"
        + " and (select e.state from notification_event e where e.tenant_id=m.tenant_id and e.notification_id=m.notification_id order by e.seq desc limit 1)<>'WITHDRAWN'))";

    /** Writes a draft, or false when the case already has a notification. The caller holds the lock of the case; the database allows one at a time whatever happens. */
    boolean draft(Principal actor, UUID id, Draft d) {
        UUID t = actor.scope().tenantId();
        if (Boolean.TRUE.equals(db.queryForObject("select exists(select 1 from notification n where n.tenant_id=? and n.signal_id=? and (select e.state from notification_event e where e.tenant_id=n.tenant_id and e.notification_id=n.notification_id order by e.seq desc limit 1)<>'WITHDRAWN')",
            Boolean.class, t, d.signalId()))) return false;
        int version = db.queryForObject("select coalesce(max(notification_version),0)+1 from notification where tenant_id=? and signal_id=?", Integer.class, t, d.signalId());
        db.update("insert into notification(tenant_id,notification_id,signal_id,recipient_ref,legal_basis,deadline,notification_version,created_by) values (?,?,?,?,?,?,?,?)", t, id, d.signalId(), d.recipientRef(), d.legalBasis(), Timestamp.from(d.deadline()), version, actor.actor());
        db.update("insert into notification_event(tenant_id,notification_id,state,actor) values (?,?,'DRAFT',?)", t, id, actor.actor());
        audit.record(actor, "NOTIFICATION_PREPARE", "notification", id.toString(), PURPOSE, "DRAFT", String.valueOf(version));
        return true;
    }

    /**
     * Prepares the notification of a case that was just classified, when an approved setting says so. {@code again}: an earlier draft was withdrawn because the classification changed, so
     * somebody must be told even when the setting has ended meanwhile. Never throws: a failure is recorded for staff.
     */
    void prepare(Principal person, SurveillanceService.SignalView s, SurveillanceService.PolicyView policy, boolean again) {
        Principal self = system(person);
        UUID t = person.scope().tenantId(), id = UUID.randomUUID();
        UUID[] used = new UUID[1];
        String problem;
        try {
            problem = savepoint.execute(x -> {
                InForce r = rule(t, s.codeSystem(), s.codeVersion(), s.conditionCode()).filter(v -> !v.mode().equals("OFF")).orElse(null);
                if (r == null) { if (again) throw new Failed("AUTOMATIC_PREPARATION_OFF"); return null; }
                used[0] = r.settingId();
                if (recipient(t, r.recipientRef()).isEmpty()) throw new Failed("RECIPIENT_NOT_APPROVED");
                if (!draft(self, id, new Draft(s.signalId(), r.recipientRef(), policy.legalBasis(), s.eventTime().plusSeconds(3600L * policy.notifyWithinHours())))) return null;
                if (r.mode().equals("PREPARE")) { outcome(self, s.signalId(), id, "PREPARED", null, r.settingId()); return null; }
                String held = send(self, s.signalId(), id);
                outcome(self, s.signalId(), id, held == null ? "QUEUED" : "HELD_BACK", held, r.settingId());
                return null;
            });
        } catch (Failed ex) { problem = ex.getMessage();
        } catch (RuntimeException ex) { log("prepare a notification", s.signalId(), ex); problem = "PREPARATION_ERROR"; }
        if (problem == null) return;
        String reason = problem;
        try {
            savepoint.executeWithoutResult(x -> {
                outcome(self, s.signalId(), null, "FAILED", reason, used[0]);
                audit.record(self, "NOTIFICATION_PREPARE_FAILED", "case_signal", s.signalId().toString(), PURPOSE, reason);
            });
        } catch (RuntimeException ex) { log("record that no notification was prepared", s.signalId(), ex); }
    }
    private static void log(String what, UUID signal, RuntimeException ex) { LoggerFactory.getLogger(NotificationAutomationService.class).error("Could not {} for case {}", what, signal, ex); }
    private void outcome(Principal self, UUID signal, UUID notification, String outcome, String reason, UUID setting) {
        db.update("insert into notification_preparation(tenant_id,signal_id,notification_id,outcome,reason,setting_id,actor) values (?,?,?,?,?,?,?)", self.scope().tenantId(), signal, notification, outcome, reason, setting, self.actor());
    }

    /** Queues the draft for the configured connection, or says why a person must send it. The same conditions as when a person sends it. */
    private String send(Principal self, UUID signal, UUID id) {
        UUID t = self.scope().tenantId();
        if (!delivery.configured(t)) return "NOTIFICATION_SENDING_NOT_CONFIGURED";
        UUID facility = db.queryForObject("select facility_id from case_signal where tenant_id=? and signal_id=?", UUID.class, t, signal);
        boolean eligible = FacilityEligibility.eligible(db, t, facility);
        if (!eligible && CountryProfile.current().unverifiedFacilityNotifications() == CountryProfile.UnverifiedFacility.BLOCK) return "FACILITY_NOT_ELIGIBLE";
        if (db.queryForList("select 1 from facility_submission where tenant_id=? and facility_ref=? and official_code is not null limit 1", Integer.class, t, facility).isEmpty()) return "FACILITY_CODE_MISSING";
        try {
            savepoint.executeWithoutResult(x -> {
                delivery.queue(self, id);
                if (!eligible) audit.record(self, "NOTIFICATION_SEND", "notification", id.toString(), PURPOSE, "FACILITY_NOT_VERIFIED");
            });
            return null;
        } catch (RuntimeException ex) { log("queue the notification", signal, ex); return "PREPARATION_ERROR"; }
    }
}

package com.opeshealth.medisentria.surveillance;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.foundation.audit.AuditService;
import com.opeshealth.medisentria.surveillance.SurveillanceService.SignalView;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * MS-05 disease episodes. An episode is one person link and one exact condition identity (system, version, code), spanning signals
 * that fall within the approved policy's episode window. It is not "patient-week". Several possible episodes are never guessed at:
 * the reviewer must choose. A correction is a new event; signals and earlier classifications are never overwritten.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class EpisodeService {
    private static final Map<String, Integer> RANK = Map.of("SUSPECTED", 1, "PROBABLE", 2, "CONFIRMED", 3);

    public record AttachCommand(UUID episodeId, UUID signalId, UUID targetEpisodeId) {}
    public record EpisodeView(UUID episodeId, String patientLink, String codeSystem, String codeVersion, String conditionCode, List<UUID> signalIds,
                              String derivedClassification, String correctedClassification, String correctionReason, String effectiveClassification, String openedBy,
                              java.time.LocalDate episodeStart, List<Integer> ruleVersions) {}
    public record EpisodeReport(Map<String, Long> episodesByEffectiveClassification, long episodesWithoutActiveSignals, long corrected) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    private final SurveillanceService signals;
    public EpisodeService(JdbcTemplate db, Gate gate, AuditService audit, SurveillanceService signals) { this.db = db; this.gate = gate; this.audit = audit; this.signals = signals; }

    private static final String CURRENT_LINKS = "select l.episode_id, l.signal_id from episode_signal_link l where l.tenant_id=? and l.action='LINKED'"
        + " and not exists (select 1 from episode_signal_link u where u.tenant_id=l.tenant_id and u.signal_id=l.signal_id and u.seq>l.seq)";

    /** Episodes the signal could belong to: same person link, same exact condition identity, and a linked signal within the policy window. */
    private List<UUID> candidates(Principal p, SignalView s) {
        int window = s.policyId() == null ? 0 : signals.policy(p, s.policyId()).episodeWindowDays();
        return db.query("select distinct e.episode_id from disease_episode e join (" + CURRENT_LINKS + ") cl on cl.episode_id=e.episode_id"
            + " join case_signal x on x.tenant_id=e.tenant_id and x.signal_id=cl.signal_id"
            + " where e.tenant_id=? and e.patient_link=? and e.code_system=? and e.code_version=? and e.condition_code=?"
            + " and abs(extract(epoch from (x.event_time - ?::timestamptz))) <= ? * 86400",
            (rs, i) -> rs.getObject(1, UUID.class), p.scope().tenantId(), p.scope().tenantId(), s.patientLink(), s.codeSystem(), s.codeVersion(), s.conditionCode(),
            java.sql.Timestamp.from(s.eventTime()), window);
    }

    @Transactional(readOnly = true)
    public List<UUID> candidateEpisodes(Principal p, UUID signalId) {
        gate.require(p, "EPISODE_CANDIDATES", SurveillanceService.READ);
        return candidates(p, signals.signal(p, signalId));
    }

    @Transactional
    public EpisodeView attach(Principal p, AttachCommand c) {
        gate.require(p, "EPISODE_ATTACH", SurveillanceService.REVIEW);
        Check.required(c, "command"); Check.required(c.episodeId(), "episodeId"); Check.required(c.signalId(), "signalId");
        SignalView s = signals.signal(p, c.signalId());
        if (s.episodeId() != null) {
            if (c.targetEpisodeId() == null || c.targetEpisodeId().equals(s.episodeId())) return episode(p, s.episodeId()); // idempotent replay
            throw new FoundationExceptions.Conflict("ALREADY_LINKED");
        }
        if (!s.state().equals("CLASSIFIED")) throw gate.reject(p, "EPISODE_ATTACH", "case_signal", c.signalId().toString(), "disease_surveillance", "SIGNAL_NOT_CLASSIFIED");
        List<UUID> found = candidates(p, s);
        UUID target;
        if (c.targetEpisodeId() != null) {
            if (!found.contains(c.targetEpisodeId())) throw gate.reject(p, "EPISODE_ATTACH", "case_signal", c.signalId().toString(), "disease_surveillance", "NOT_A_CANDIDATE");
            target = c.targetEpisodeId();
        } else if (found.size() > 1) {
            throw gate.reject(p, "EPISODE_ATTACH", "case_signal", c.signalId().toString(), "disease_surveillance", "AMBIGUOUS_EPISODES");
        } else if (found.size() == 1) {
            target = found.getFirst();
        } else {
            target = open(p, c.episodeId(), s);
        }
        link(p, target, c.signalId(), "LINKED", null);
        audit.record(p, "EPISODE_ATTACH", "disease_episode", target.toString(), "disease_surveillance", found.isEmpty() ? "OPENED" : "LINKED");
        return episode(p, target);
    }

    /** Takes one signal out of its episode into a new one (for example two different illnesses were joined). The old link stays in the history. */
    @Transactional
    public EpisodeView split(Principal p, UUID signalId, UUID newEpisodeId, String reasonCode) {
        gate.require(p, "EPISODE_SPLIT", SurveillanceService.REVIEW);
        Check.required(newEpisodeId, "episodeId"); Check.match(reasonCode, Check.CODE, "reasonCode");
        SignalView s = signals.signal(p, signalId);
        if (s.episodeId() == null) throw new FoundationExceptions.Conflict("INVALID_STATE_UNLINKED");
        if (s.episodeId().equals(newEpisodeId)) return episode(p, newEpisodeId); // replay
        EpisodeView old = episode(p, s.episodeId());
        if (old.signalIds().size() < 2) throw gate.reject(p, "EPISODE_SPLIT", "case_signal", signalId.toString(), "disease_surveillance", "NOTHING_TO_SPLIT");
        link(p, s.episodeId(), signalId, "UNLINKED", reasonCode);
        UUID created = open(p, newEpisodeId, s);
        link(p, created, signalId, "LINKED", reasonCode);
        audit.record(p, "EPISODE_SPLIT", "disease_episode", created.toString(), "disease_surveillance", "SPLIT");
        return episode(p, created);
    }

    @Transactional
    public EpisodeView correct(Principal p, UUID episodeId, String classification, String reasonCode) {
        gate.require(p, "EPISODE_CORRECT", SurveillanceService.REVIEW);
        Check.in(classification, RANK.keySet(), "classification"); Check.match(reasonCode, Check.CODE, "reasonCode");
        EpisodeView v = episode(p, episodeId);
        if (classification.equals(v.correctedClassification()) && reasonCode.equals(v.correctionReason())) return v;
        db.update("insert into episode_correction(tenant_id,episode_id,classification,reason_code,actor) values (?,?,?,?,?)", p.scope().tenantId(), episodeId, classification, reasonCode, p.actor());
        audit.record(p, "EPISODE_CORRECT", "disease_episode", episodeId.toString(), "disease_surveillance", "CORRECTED_" + classification);
        return episode(p, episodeId);
    }

    @Transactional(readOnly = true)
    public EpisodeView detail(Principal p, UUID episodeId) { gate.require(p, "EPISODE_READ", SurveillanceService.READ); return episode(p, episodeId); }

    /** Every row, read page by page (reports and in-process callers); the web reads listPage. */
    @Transactional(readOnly = true)
    public List<EpisodeView> list(Principal p) { return Keyset.all((c, n) -> listPage(p, c, n)); }

    @Transactional(readOnly = true)
    public Keyset.Page<EpisodeView> listPage(Principal p, String cursor, Integer limit) { return listPage(p, ListFilter.NONE, cursor, limit); }

    /** The list narrowed by period, status and search; the filter only narrows what the caller may already read. */
    @Transactional(readOnly = true)
    public Keyset.Page<EpisodeView> listPage(Principal p, ListFilter filter, String cursor, Integer limit) {
        gate.require(p, "EPISODE_LIST", SurveillanceService.READ);
        return Keyset.filteredIds(db, "disease_episode", "episode_id", "opened_at", "opened_at", p.scope().tenantId(), filter, cursor, limit, id -> episode(p, id), v -> filter.keep(v.effectiveClassification(), v.conditionCode(), v.patientLink()));
    }

    @Transactional(readOnly = true)
    public EpisodeReport report(Principal p) {
        gate.require(p, "EPISODE_REPORT", SurveillanceService.READ);
        Map<String, Long> by = new TreeMap<>();
        long none = 0, corrected = 0;
        for (UUID id : db.queryForList("select episode_id from disease_episode where tenant_id=?", UUID.class, p.scope().tenantId())) {
            EpisodeView v = episode(p, id);
            if (v.correctedClassification() != null) corrected++;
            if (v.effectiveClassification() == null) none++; else by.merge(v.effectiveClassification(), 1L, Long::sum);
        }
        return new EpisodeReport(by, none, corrected);
    }

    private UUID open(Principal p, UUID id, SignalView s) {
        var exists = db.queryForList("select 1 from disease_episode where tenant_id=? and episode_id=?", Integer.class, p.scope().tenantId(), id);
        if (!exists.isEmpty()) throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        db.update("insert into disease_episode(tenant_id,episode_id,patient_link,code_system,code_version,condition_code,opened_by) values (?,?,?,?,?,?,?)",
            p.scope().tenantId(), id, s.patientLink(), s.codeSystem(), s.codeVersion(), s.conditionCode(), p.actor());
        return id;
    }
    private void link(Principal p, UUID episode, UUID signal, String action, String reason) {
        db.update("insert into episode_signal_link(tenant_id,episode_id,signal_id,action,reason_code,actor) values (?,?,?,?,?,?)", p.scope().tenantId(), episode, signal, action, reason, p.actor());
    }

    private static final RowMapper<String[]> HEAD = (rs, i) -> new String[] { rs.getString("patient_link"), rs.getString("code_system"), rs.getString("code_version"), rs.getString("condition_code"), rs.getString("opened_by") };

    /** For other programme modules in this service: reads the shared episode without re-checking surveillance roles (the caller enforces its own). */
    public EpisodeView episodeFor(Principal p, UUID id) { return episode(p, id); }

    private EpisodeView episode(Principal p, UUID id) {
        var head = db.query("select patient_link,code_system,code_version,condition_code,opened_by from disease_episode where tenant_id=? and episode_id=?", HEAD, p.scope().tenantId(), id);
        if (head.isEmpty()) throw new FoundationExceptions.Missing();
        List<UUID> linked = db.query("select signal_id from (" + CURRENT_LINKS + ") cl where cl.episode_id=? order by signal_id", (rs, i) -> rs.getObject(1, UUID.class), p.scope().tenantId(), id);
        String derived = null;
        // Episode start: the earliest date among the linked reports, symptom onset where one was recorded, otherwise the report date (UTC, as onset dates are).
        java.time.LocalDate start = null;
        SortedSet<Integer> rules = new TreeSet<>();
        for (UUID sid : linked) {
            SignalView s = signals.signal(p, sid);
            java.time.LocalDate day = s.onsetDate() != null ? s.onsetDate() : java.time.LocalDate.ofInstant(s.eventTime(), java.time.ZoneId.systemDefault());
            if (start == null || day.isBefore(start)) start = day;
            if (s.casePolicyVersion() != null) rules.add(s.casePolicyVersion());
            if (s.state().equals("CLASSIFIED") && s.classification() != null && (derived == null || RANK.get(s.classification()) > RANK.get(derived))) derived = s.classification();
        }
        var corr = db.query("select classification,reason_code from episode_correction where tenant_id=? and episode_id=? order by seq desc limit 1", (rs, i) -> new String[] { rs.getString(1), rs.getString(2) }, p.scope().tenantId(), id);
        String corrected = corr.isEmpty() ? null : corr.getFirst()[0];
        String[] h = head.getFirst();
        return new EpisodeView(id, h[0], h[1], h[2], h[3], linked, derived, corrected, corr.isEmpty() ? null : corr.getFirst()[1], corrected != null ? corrected : derived, h[4], start, List.copyOf(rules));
    }
}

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
    /** {@code relation}: why a case of another facility is joined, SAME_CASE (reported twice) or TRANSFER (the person moved); optional. */
    public record AttachCommand(UUID episodeId, UUID signalId, UUID targetEpisodeId, String relation) {
        public AttachCommand(UUID episodeId, UUID signalId, UUID targetEpisodeId) { this(episodeId, signalId, targetEpisodeId, null); }
    }
    public record EpisodeView(UUID episodeId, String patientLink, String codeSystem, String codeVersion, String conditionCode, List<UUID> signalIds,
                              String derivedClassification, String correctedClassification, String correctionReason, String effectiveClassification, String openedBy,
                              java.time.LocalDate episodeStart, List<Integer> ruleVersions) {}
    public record EpisodeReport(Map<String, Long> episodesByEffectiveClassification, long episodesWithoutActiveSignals, long corrected) {}

    private final JdbcTemplate db;
    private final Gate gate;
    private final AuditService audit;
    private final SurveillanceService signals;
    private final CaseMessageService messages;
    private final NotificationCorrectionService corrections;
    public EpisodeService(JdbcTemplate db, Gate gate, AuditService audit, SurveillanceService signals, CaseMessageService messages, NotificationCorrectionService corrections) { this.messages = messages; this.corrections = corrections; this.db = db; this.gate = gate; this.audit = audit; this.signals = signals; }

    private static final String CURRENT_LINKS = "select l.episode_id, l.signal_id from episode_signal_link l where l.tenant_id=? and l.action='LINKED'"
        + " and not exists (select 1 from episode_signal_link u where u.tenant_id=l.tenant_id and u.signal_id=l.signal_id and u.seq>l.seq)";

    /**
     * The one definition of what an episode currently is, as a from-item for any report, so no programme can keep its own rule. {@code episodes} is a select of (tenant_id, episode_id)
     * naming the episodes wanted; only its binds are needed. One row per episode:
     * derived = the highest classification among the currently linked signals whose latest state is CLASSIFIED (an unlinked signal does not count at all; a retracted one is still linked
     * but no longer classifies); corrected = the latest correction; effective = corrected, otherwise derived (null when there is neither); started = the earliest date among all linked
     * signals, symptom onset where recorded, otherwise the report date on the country's clock; facility_id = the facility of the earliest linked signal.
     */
    public static String states(String episodes) { return states(episodes, " left join lateral (select e.state,e.classification from case_signal_event e where e.tenant_id=s.tenant_id and e.signal_id=s.signal_id order by e.seq desc limit 1) v on true"); }
    /** The same for a whole register: the latest entry of every signal is read in one pass (the row-level rule keeps it to the organisation). */
    public static String allStates(String episodes) { return states(episodes, " left join (select distinct on (e.tenant_id,e.signal_id) e.tenant_id,e.signal_id,e.state,e.classification from case_signal_event e order by e.tenant_id,e.signal_id,e.seq desc) v on v.tenant_id=s.tenant_id and v.signal_id=s.signal_id"); }
    private static String states(String episodes, String latest) {
        return "(with pick as materialized (" + episodes + ") select p.tenant_id,p.episode_id,d.derived,c.classification as corrected,c.reason_code as correction_reason,coalesce(c.classification,d.derived) as effective,d.started,d.facility_id from pick p"
            + " left join (select l.tenant_id,l.episode_id,case max(case v.classification when 'CONFIRMED' then 3 when 'PROBABLE' then 2 when 'SUSPECTED' then 1 end) filter (where v.state='CLASSIFIED') when 3 then 'CONFIRMED' when 2 then 'PROBABLE' when 1 then 'SUSPECTED' end as derived,"
            + "min(coalesce(s.onset_date,(s.event_time at time zone current_setting('TimeZone'))::date)) as started,(array_agg(s.facility_id order by s.event_time,s.signal_id))[1] as facility_id"
            + " from pick q join episode_signal_link l on l.tenant_id=q.tenant_id and l.episode_id=q.episode_id and l.action='LINKED' join case_signal s on s.tenant_id=l.tenant_id and s.signal_id=l.signal_id"
            + latest
            + " where not exists (select 1 from episode_signal_link u where u.tenant_id=l.tenant_id and u.signal_id=l.signal_id and u.seq>l.seq) group by l.tenant_id,l.episode_id) d on d.tenant_id=p.tenant_id and d.episode_id=p.episode_id"
            + " left join (select distinct on (k.tenant_id,k.episode_id) k.tenant_id,k.episode_id,k.classification,k.reason_code from pick q join episode_correction k on k.tenant_id=q.tenant_id and k.episode_id=q.episode_id"
            + " order by k.tenant_id,k.episode_id,k.seq desc) c on c.tenant_id=p.tenant_id and c.episode_id=p.episode_id)";
    }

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
        if (c.relation() != null) Check.in(c.relation(), Set.of("SAME_CASE", "TRANSFER"), "relation");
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
        tellOtherFacilities(p, target, c.signalId(), "CASE_JOINED", c.relation() == null ? "OTHER_FACILITY" : c.relation());
        link(p, target, c.signalId(), "LINKED", c.relation());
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
        tellOtherFacilities(p, s.episodeId(), signalId, "CASE_SEPARATED", reasonCode);
        UUID created = open(p, newEpisodeId, s);
        link(p, created, signalId, "LINKED", reasonCode);
        audit.record(p, "EPISODE_SPLIT", "disease_episode", created.toString(), "disease_surveillance", "SPLIT");
        return episode(p, created);
    }

    @Transactional
    public EpisodeView correct(Principal p, UUID episodeId, String classification, String reasonCode) {
        gate.require(p, "EPISODE_CORRECT", SurveillanceService.REVIEW);
        Check.in(classification, SurveillanceService.CLASSIFICATIONS, "classification"); Check.match(reasonCode, Check.CODE, "reasonCode");
        EpisodeView v = episode(p, episodeId);
        if (classification.equals(v.correctedClassification()) && reasonCode.equals(v.correctionReason())) return v;
        db.update("insert into episode_correction(tenant_id,episode_id,classification,reason_code,actor) values (?,?,?,?,?)", p.scope().tenantId(), episodeId, classification, reasonCode, p.actor());
        if (!classification.equals(v.effectiveClassification())) v.signalIds().forEach(s -> { messages.changed(p, s, "CASE_RECLASSIFIED", reasonCode); if (!signals.signal(p, s).state().equals("RETRACTED")) corrections.owed(p, s, "RECLASSIFIED", classification, reasonCode); });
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
    public EpisodeReport report(Principal p) { return report(p, com.opeshealth.medisentria.foundation.ListFilter.NONE); }
    /** Episodes opened in the period, with their classification as it stands now. */
    @Transactional(readOnly = true)
    public EpisodeReport report(Principal p, com.opeshealth.medisentria.foundation.ListFilter period) {
        gate.require(p, "EPISODE_REPORT", SurveillanceService.READ);
        return com.opeshealth.medisentria.foundation.KeptFigures.read(p, "episodes|" + java.util.Arrays.toString(period.periodBinds()), () -> {
            Map<String, Long> by = new TreeMap<>();
            long[] n = new long[2];
            com.opeshealth.medisentria.foundation.WholeTable.read(db, () -> { db.query("select x.effective,count(*),count(x.corrected) from " + allStates("select tenant_id,episode_id from disease_episode where tenant_id=?" + com.opeshealth.medisentria.foundation.ListFilter.period("opened_at")) + " x group by 1", rs -> {
                if (rs.getString(1) == null) n[0] = rs.getLong(2); else by.put(rs.getString(1), rs.getLong(2));
                n[1] += rs.getLong(3);
            }, period.binds(p.scope().tenantId())); return null; });
            return new EpisodeReport(by, n[0], n[1]);
        });
    }

    private UUID open(Principal p, UUID id, SignalView s) {
        var exists = db.queryForList("select 1 from disease_episode where tenant_id=? and episode_id=?", Integer.class, p.scope().tenantId(), id);
        if (!exists.isEmpty()) throw new FoundationExceptions.Conflict("REQUEST_ID_REUSED");
        db.update("insert into disease_episode(tenant_id,episode_id,patient_link,code_system,code_version,condition_code,opened_by) values (?,?,?,?,?,?,?)",
            p.scope().tenantId(), id, s.patientLink(), s.codeSystem(), s.codeVersion(), s.conditionCode(), p.actor());
        return id;
    }
    /** Called while the case is not linked: when the episode holds cases of another facility, whoever reported those cases and this one is told. */
    private void tellOtherFacilities(Principal p, UUID episode, UUID signal, String kind, String reason) {
        List<UUID> others = db.queryForList("select cl.signal_id from (" + CURRENT_LINKS + " and l.episode_id=?) cl join case_signal o on o.tenant_id=? and o.signal_id=cl.signal_id join case_signal s on s.tenant_id=o.tenant_id and s.signal_id=?"
            + " where o.facility_id<>s.facility_id order by cl.signal_id", UUID.class, p.scope().tenantId(), episode, p.scope().tenantId(), signal);
        if (others.isEmpty()) return;
        others.forEach(o -> messages.changed(p, o, kind, reason));
        messages.changed(p, signal, kind, reason);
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
        List<UUID> linked = new ArrayList<>();
        SortedSet<Integer> rules = new TreeSet<>();
        db.query("select s.signal_id," + SurveillanceService.SIG_POLICY_VERSION + " from (" + CURRENT_LINKS + " and l.episode_id=?) cl join case_signal s on s.tenant_id=? and s.signal_id=cl.signal_id order by s.signal_id", rs -> {
            linked.add(rs.getObject(1, UUID.class));
            if (rs.getObject(2) != null) rules.add(rs.getInt(2));
        }, p.scope().tenantId(), id, p.scope().tenantId());
        String[] h = head.getFirst();
        return db.queryForObject("select x.derived,x.corrected,x.correction_reason,x.effective,x.started from " + states("select ?::uuid as tenant_id,?::uuid as episode_id") + " x",
            (rs, i) -> new EpisodeView(id, h[0], h[1], h[2], h[3], List.copyOf(linked), rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), h[4], rs.getObject(5, java.time.LocalDate.class), List.copyOf(rules)), p.scope().tenantId(), id);
    }
}

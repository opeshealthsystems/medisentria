package com.opeshealth.medisentria.surveillance;

import com.opeshealth.medisentria.foundation.PeriodCount;
import com.opeshealth.medisentria.foundation.Principal;
import com.opeshealth.medisentria.programmes.ImmunisationService;
import com.opeshealth.medisentria.programmes.MalariaService;
import com.opeshealth.medisentria.surveillance.SurveillanceService.*;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * The algorithms the reports used before they became single statements, kept only here as the yardstick of the equivalence tests and the benchmark: read every record, then every signal of its
 * episode, and count in Java. Call inside a transaction bound to the tenant.
 */
public final class RecordByRecord {
    private static final Map<String, Integer> RANK = Map.of("SUSPECTED", 1, "PROBABLE", 2, "CONFIRMED", 3);
    public record Episode(List<UUID> signals, String derived, String corrected, String effective, LocalDate start, UUID facility) {}

    private final JdbcTemplate db;
    private final SurveillanceService surveillance;
    public RecordByRecord(JdbcTemplate db, SurveillanceService surveillance) { this.db = db; this.surveillance = surveillance; }

    public Episode episode(Principal p, UUID id) {
        UUID t = p.scope().tenantId();
        List<UUID> linked = db.queryForList("select signal_id from (select l.episode_id, l.signal_id from episode_signal_link l where l.tenant_id=? and l.action='LINKED'"
            + " and not exists (select 1 from episode_signal_link u where u.tenant_id=l.tenant_id and u.signal_id=l.signal_id and u.seq>l.seq)) cl where cl.episode_id=? order by signal_id", UUID.class, t, id);
        String derived = null; LocalDate start = null;
        for (UUID sid : linked) {
            SignalView s = surveillance.signal(p, sid);
            LocalDate day = s.onsetDate() != null ? s.onsetDate() : LocalDate.ofInstant(s.eventTime(), ZoneId.systemDefault());
            if (start == null || day.isBefore(start)) start = day;
            if (s.state().equals("CLASSIFIED") && s.classification() != null && (derived == null || RANK.get(s.classification()) > RANK.get(derived))) derived = s.classification();
        }
        var corr = db.queryForList("select classification from episode_correction where tenant_id=? and episode_id=? order by seq desc limit 1", String.class, t, id);
        String corrected = corr.isEmpty() ? null : corr.getFirst();
        UUID facility = db.queryForList("select facility_id from case_signal where tenant_id=? and signal_id = any(?::uuid[]) order by event_time,signal_id limit 1", UUID.class, t, linked.toArray(UUID[]::new)).stream().findFirst().orElse(null);
        return new Episode(linked, derived, corrected, corrected != null ? corrected : derived, start, facility);
    }

    public EpisodeService.EpisodeReport episodes(Principal p) {
        Map<String, Long> by = new TreeMap<>(); long none = 0, corrected = 0;
        for (UUID id : db.queryForList("select episode_id from disease_episode where tenant_id=?", UUID.class, p.scope().tenantId())) {
            Episode v = episode(p, id);
            if (v.corrected() != null) corrected++;
            if (v.effective() == null) none++; else by.merge(v.effective(), 1L, Long::sum);
        }
        return new EpisodeService.EpisodeReport(by, none, corrected);
    }

    public MalariaService.Report malaria(Principal p, int limit) {
        UUID t = p.scope().tenantId();
        long confirmed = 0, notConfirmed = 0, tested = 0, positive = 0, treated = 0, deaths = 0, noOutcome = 0, prevented = 0, recurrence = 0;
        for (Object[] r : db.query("select r.record_id,r.episode_id,e.patient_link,e.condition_code from malaria_record r join disease_episode e on e.tenant_id=r.tenant_id and e.episode_id=r.episode_id where r.tenant_id=? order by r.record_id limit ?",
                (rs, i) -> new Object[] { rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4) }, t, limit)) {
            Episode ep = episode(p, (UUID) r[1]);
            var ev = db.query("select kind,result_code from malaria_evidence where tenant_id=? and record_id=? order by seq", (rs, i) -> new String[] { rs.getString(1), rs.getString(2) }, t, r[0]);
            var rec = db.queryForList("select decision from malaria_reconciliation where tenant_id=? and record_id=? order by seq", String.class, t, r[0]);
            var others = db.queryForList("select r.record_id from malaria_record r join disease_episode x on x.tenant_id=r.tenant_id and x.episode_id=r.episode_id where r.tenant_id=? and r.record_id<>? and x.patient_link=? and x.condition_code=?", UUID.class, t, r[0], r[2], r[3]);
            if (!"CONFIRMED".equals(ep.effective())) { notConfirmed++; continue; }
            confirmed++;
            boolean te = false, pos = false, tr = false, pr = false; String outcome = null;
            for (String[] e : ev) switch (e[0]) {
                case "TEST" -> { te = true; if (e[1].equals("POSITIVE")) pos = true; }
                case "TREATMENT" -> tr = true;
                case "PREVENTION" -> pr = true;
                case "OUTCOME" -> outcome = e[1];
                default -> { }
            }
            if (te) tested++; if (pos) positive++; if (tr) treated++; if (pr) prevented++;
            if ("DIED".equals(outcome)) deaths++;
            if (outcome == null) noOutcome++;
            // Death reviews are newer than this algorithm and are no answer to the recurrence question.
            if (!others.isEmpty() && rec.stream().noneMatch(d -> !d.equals("FOLLOW_UP_DONE") && !d.startsWith("DEATH_"))) recurrence++;
        }
        return new MalariaService.Report(confirmed, notConfirmed, tested, positive, treated, deaths, noOutcome, prevented, confirmed == 0 ? null : String.format(Locale.ROOT, "%.1f", 100.0 * prevented / confirmed), recurrence);
    }

    /** Key, month and facility to count; and the facilities that ever reported. */
    public MalariaService.Monthly malariaMonthly(Principal p, YearMonth from, YearMonth to, int limit) {
        UUID t = p.scope().tenantId();
        List<PeriodCount> out = new ArrayList<>(); Set<UUID> reporting = new HashSet<>();
        for (Object[] r : db.query("select record_id,episode_id from malaria_record where tenant_id=? order by record_id limit ?", (rs, i) -> new Object[] { rs.getObject(1, UUID.class), rs.getObject(2, UUID.class) }, t, limit)) {
            Episode ep = episode(p, (UUID) r[1]);
            if (ep.facility() != null) reporting.add(ep.facility());
            if (!"CONFIRMED".equals(ep.effective()) || ep.start() == null) continue;
            var m = YearMonth.from(ep.start());
            if (m.isBefore(from) || m.isAfter(to)) continue;
            out.add(new PeriodCount("MALARIA_CONFIRMED_CASES", m, ep.facility(), 1));
            boolean tested = false, positive = false; String outcome = null;
            for (String[] e : db.query("select kind,result_code from malaria_evidence where tenant_id=? and record_id=? order by seq", (rs, i) -> new String[] { rs.getString(1), rs.getString(2) }, t, r[0])) {
                if (e[0].equals("TEST")) { tested = true; positive |= e[1].equals("POSITIVE"); }
                if (e[0].equals("OUTCOME")) outcome = e[1];
            }
            if (tested) out.add(new PeriodCount("MALARIA_TESTED", m, ep.facility(), 1));
            if (positive) out.add(new PeriodCount("MALARIA_TESTED_POSITIVE", m, ep.facility(), 1));
            if ("DIED".equals(outcome)) out.add(new PeriodCount("MALARIA_DEATHS", m, ep.facility(), 1));
        }
        return new MalariaService.Monthly(out, reporting);
    }

    /** The caller needs a tenant-wide surveillance grant: records are read through the ordinary detail reads. */
    public Report surveillance(Principal p, Set<UUID> facilities) {
        UUID t = p.scope().tenantId();
        UUID[] f = facilities == null ? null : facilities.toArray(UUID[]::new);
        var signals = db.queryForList("select signal_id from case_signal where tenant_id=? and (?::uuid[] is null or facility_id=any(?::uuid[]))", UUID.class, t, f, f).stream().map(id -> surveillance.signal(p, id)).toList();
        java.util.function.ToLongFunction<String> in = st -> signals.stream().filter(s -> s.state().equals(st)).count();
        var live = signals.stream().filter(s -> !s.state().equals("RETRACTED")).toList();
        Long latency = live.isEmpty() ? null : Math.round(live.stream().mapToLong(s -> Duration.between(s.eventTime(), s.ingestedAt()).toMinutes()).average().orElse(0));
        var notes = db.queryForList("select n.notification_id from notification n join case_signal s on s.tenant_id=n.tenant_id and s.signal_id=n.signal_id where n.tenant_id=? and (?::uuid[] is null or s.facility_id=any(?::uuid[]))", UUID.class, t, f, f)
            .stream().map(id -> surveillance.notificationDetail(p, id)).toList();
        long onTime = 0;
        for (NotificationView n : notes) if (n.state().equals("ACKNOWLEDGED")) {
            Instant ack = db.queryForObject("select max(occurred_at) from notification_event where tenant_id=? and notification_id=? and state='ACKNOWLEDGED'", java.sql.Timestamp.class, t, n.notificationId()).toInstant();
            if (!ack.isAfter(n.deadline())) onTime++;
        }
        return new Report(in.applyAsLong("CANDIDATE"), in.applyAsLong("QUARANTINED"), in.applyAsLong("CLASSIFIED"), latency, onTime,
            notes.stream().filter(n -> n.state().equals("SENT") && !n.overdue()).count(), notes.stream().filter(NotificationView::overdue).count(), notes.stream().filter(n -> n.state().equals("ESCALATED")).count());
    }

    /** People, active doses, overdue people, people with unknown history and doses given by vaccine and number. */
    public record Immunisation(long people, long active, long overdue, long unknown, Map<String, Long> given) {}
    public Immunisation immunisation(ImmunisationService svc, Principal p, int limit) {
        long people = 0, active = 0, overdue = 0, unknown = 0; Map<String, Long> given = new TreeMap<>();
        for (UUID id : db.queryForList("select person_id from imm_person where tenant_id=? order by person_id limit ?", UUID.class, p.scope().tenantId(), limit)) {
            var v = svc.detail(p, id);
            people++;
            active += v.doses().stream().filter(d -> !d.voided()).count();
            if (!v.unknownHistory().isEmpty()) unknown++;
            if (v.followUp().stream().anyMatch(f -> f.status().equals("OVERDUE"))) overdue++;
            for (var d : v.doses()) if (!d.voided()) given.merge(d.vaccineCode() + "#" + d.doseNumber(), 1L, Long::sum);
        }
        return new Immunisation(people, active, overdue, unknown, given);
    }
}

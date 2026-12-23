package com.opeshealth.medisentria.surveillance;

import com.opeshealth.medisentria.foundation.*;
import com.opeshealth.medisentria.reporting.PerformanceService;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What needs attention on the surveillance overview: notifications and facility reports with their deadlines, and the active facilities
 * whose data is missing. Read only. A facility that never sent anything is named as missing; it is never shown as zero cases.
 */
@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
public class SurveillanceWorkService {
    /**
     * {@code kind}: NOTIFICATION (awaiting sending or a receipt), FACILITY_REPORT (still owed for {@code period}), CORRECTION (owed to an authority: no legal deadline, so {@code since} says when the
     * case changed) or NOTIFICATION_NOT_PREPARED (the system could not prepare it; {@code id} is the case). {@code status}: of a correction, TO_SEND, SENT or the state of its delivery.
     * {@code recordRef}: the notification a correction belongs to.
     */
    public record WorkItem(String kind, UUID id, UUID facilityRef, String officialCode, String facilityName, String recipientRef, String period, Instant deadline, boolean overdue, Instant since, String status, String reason, UUID recordRef) {}
    /** {@code lastSignalAt}: null when no case signal ever arrived. {@code reportsOverdue}: monthly reports past their deadline and not received. */
    public record Gap(UUID facilityRef, String officialCode, String facilityName, Instant lastSignalAt, long reportsOverdue) {}
    /** Totals cover every active facility in the caller's scope; {@code gaps} lists at most {@link #MAX_GAPS} of them, never-sent first. */
    public record Sources(Instant asOf, long activeFacilities, long neverSent, long withReportsOverdue, long withGaps, List<Gap> gaps) {}

    static final int MAX_ITEMS = 100, MAX_GAPS = 100;
    private final JdbcTemplate db;
    private final Gate gate;
    public SurveillanceWorkService(JdbcTemplate db, Gate gate) { this.db = db; this.gate = gate; }

    private UUID[] scope(Principal p, String action) {
        Set<UUID> f = gate.requireScoped(p, action, SurveillanceService.READ);
        return f == null ? null : f.toArray(UUID[]::new);
    }
    private static String in(String column) { return " and (?::uuid[] is null or " + column + " = any(?::uuid[])) "; }
    private static final String CODE = "(select x.official_code from facility_submission x where x.tenant_id=%1$s.tenant_id and x.facility_ref=%1$s.%2$s order by x.revision desc limit 1)";
    private static final String OWED = "(select count(*) from perf_receipt r where r.tenant_id=o.tenant_id and r.obligation_id=o.obligation_id)<o.expected_count and " + PerformanceService.OBLIGATION_OWED;

    /** The names facilities are published under for citizens; a facility without one is shown by its official code. */
    private Map<UUID, String> names(UUID tenant) {
        Map<UUID, String> out = new HashMap<>();
        db.query("select distinct on (facility_id) facility_id,name from mh_centre where tenant_id=? order by facility_id,seq desc", rs -> { out.put(rs.getObject(1, UUID.class), rs.getString(2)); }, tenant);
        return out;
    }

    /** Open work, nearest deadline first (so overdue work leads; a correction counts from the moment the case changed), one cursor page of at most 100. */
    @Transactional(readOnly = true)
    public Keyset.Page<WorkItem> workPage(Principal p, String cursor, Integer limit) {
        UUID[] fac = scope(p, "SURVEILLANCE_WORK");
        UUID t = p.scope().tenantId();
        int size = Math.min(MAX_ITEMS, Keyset.size(limit));
        String sql = "select * from (select 'NOTIFICATION' as kind,n.notification_id as id,s.facility_id as facility," + CODE.formatted("s", "facility_id") + " as code,n.recipient_ref as recipient,null::text as period,n.deadline as at,null::text as status,null::text as reason,null::uuid as record"
            + " from notification n join case_signal s on s.tenant_id=n.tenant_id and s.signal_id=n.signal_id where n.tenant_id=?" + in("s.facility_id")
            + "and (select e.state from notification_event e where e.tenant_id=n.tenant_id and e.notification_id=n.notification_id order by e.seq desc limit 1) not in ('ACKNOWLEDGED','WITHDRAWN')"
            + " union all select 'FACILITY_REPORT',o.obligation_id,o.facility_ref," + CODE.formatted("o", "facility_ref") + ",null,o.period,o.due_at,null,null,null from perf_obligation o where o.tenant_id=?" + in("o.facility_ref") + "and " + OWED
            + " union all select 'CORRECTION',c.correction_id,s.facility_id," + CODE.formatted("s", "facility_id") + ",n.recipient_ref,null,c.created_at,case when coalesce(ce.state,'TO_SEND')='SENT' then 'SENT' when d.state is null and q.correction_id is null then 'TO_SEND'"
            + " when d.state is null or d.state='REQUEUED' then 'QUEUED' when d.state='STARTED' then case when d.next_at>clock_timestamp() then 'SENDING' else 'RETRY' end when d.state='CANCELLED' then 'TO_SEND' else d.state end,d.reason,n.notification_id"
            + " from notification_correction c join notification n on n.tenant_id=c.tenant_id and n.notification_id=c.notification_id join case_signal s on s.tenant_id=n.tenant_id and s.signal_id=n.signal_id"
            + " left join lateral (select e.state from notification_correction_event e where e.tenant_id=c.tenant_id and e.correction_id=c.correction_id order by e.seq desc limit 1) ce on true"
            + " left join notification_correction_transmission q on q.tenant_id=c.tenant_id and q.correction_id=c.correction_id"
            + " left join lateral (select e.state,e.next_at,e.reason from notification_correction_transmission_event e where e.tenant_id=c.tenant_id and e.correction_id=c.correction_id order by e.seq desc limit 1) d on true"
            + " where c.tenant_id=?" + in("s.facility_id") + "and coalesce(ce.state,'TO_SEND') in ('TO_SEND','SENT')"
            + " union all select 'NOTIFICATION_NOT_PREPARED',s.signal_id,s.facility_id," + CODE.formatted("s", "facility_id") + ",null,null,s.event_time+make_interval(hours => (select cp.notify_within_hours from case_policy cp where cp.tenant_id=s.tenant_id and cp.policy_id="
            + "(select e.policy_id from case_signal_event e where e.tenant_id=s.tenant_id and e.signal_id=s.signal_id and e.policy_id is not null order by e.seq desc limit 1))),null," + NotificationAutomationService.PROBLEM + ",null"
            + " from case_signal s where s.tenant_id=? and exists(select 1 from notification_preparation np where np.tenant_id=s.tenant_id and np.signal_id=s.signal_id and np.outcome='FAILED')" + in("s.facility_id") + "and " + NotificationAutomationService.PROBLEM + " is not null"
            + ") w where (?::timestamptz is null or (w.at,w.id) > (?::timestamptz,?::uuid)) order by w.at,w.id limit ?";
        Instant now = Instant.now();
        Map<UUID, String> names = names(t);
        return Keyset.page(db.query(sql, Keyset.keyed((rs, i) -> {
            Instant at = rs.getTimestamp("at").toInstant();
            boolean correction = rs.getString("kind").equals("CORRECTION");
            return new WorkItem(rs.getString("kind"), rs.getObject("id", UUID.class), rs.getObject("facility", UUID.class), rs.getString("code"), names.get(rs.getObject("facility", UUID.class)), rs.getString("recipient"), rs.getString("period"), correction ? null : at,
                !correction && at.isBefore(now), correction ? at : null, rs.getString("status"), rs.getString("reason"), rs.getObject("record", UUID.class));
        }, "at", "id"), Keyset.binds(Keyset.after(cursor), size, t, fac, fac, t, fac, fac, t, fac, fac, t, fac, fac)), size);
    }

    /** The active facilities whose surveillance data is missing. */
    @Transactional(readOnly = true)
    public Sources sources(Principal p) {
        UUID[] fac = scope(p, "SURVEILLANCE_SOURCES");
        long[] totals = new long[4];
        List<Gap> gaps = new ArrayList<>();
        Map<UUID, String> names = names(p.scope().tenantId());
        // The window totals are computed before the row limit, so the counts stay true when the list is cut.
        db.query("select y.*,count(*) over () as active,count(*) filter (where last is null) over () as never,count(*) filter (where late>0) over () as overdue,count(*) filter (where last is null or late>0) over () as gap from ("
            + "select f.facility_ref," + CODE.formatted("f", "facility_ref") + " as code,"
            + "(select max(c.ingested_at) from case_signal c where c.tenant_id=f.tenant_id and c.facility_id=f.facility_ref) as last,"
            + "(select count(*) from perf_obligation o where o.tenant_id=f.tenant_id and o.facility_ref=f.facility_ref and o.due_at<clock_timestamp() and " + OWED + ") as late"
            + " from (select distinct s.tenant_id,s.facility_ref from facility_submission s where s.tenant_id=?" + in("s.facility_ref") + "and " + PerformanceService.FAC_ACTIVE + ") f) y"
            + " order by (last is null or late>0) desc,last is null desc,late desc,code limit " + MAX_GAPS, rs -> {
                totals[0] = rs.getLong("active"); totals[1] = rs.getLong("never"); totals[2] = rs.getLong("overdue"); totals[3] = rs.getLong("gap");
                java.sql.Timestamp last = rs.getTimestamp("last"); long late = rs.getLong("late");
                if (last == null || late > 0) gaps.add(new Gap(rs.getObject("facility_ref", UUID.class), rs.getString("code"), names.get(rs.getObject("facility_ref", UUID.class)), last == null ? null : last.toInstant(), late));
            }, p.scope().tenantId(), fac, fac);
        return new Sources(Instant.now(), totals[0], totals[1], totals[2], totals[3], gaps);
    }
}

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
    /** {@code kind}: NOTIFICATION (awaiting sending or a receipt) or FACILITY_REPORT (still owed for {@code period}). */
    public record WorkItem(String kind, UUID id, UUID facilityRef, String officialCode, String facilityName, String recipientRef, String period, Instant deadline, boolean overdue) {}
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

    /** Open work, nearest deadline first (so overdue work leads), one cursor page of at most 100. */
    @Transactional(readOnly = true)
    public Keyset.Page<WorkItem> workPage(Principal p, String cursor, Integer limit) {
        UUID[] fac = scope(p, "SURVEILLANCE_WORK");
        UUID t = p.scope().tenantId();
        int size = Math.min(MAX_ITEMS, Keyset.size(limit));
        String sql = "select * from (select 'NOTIFICATION' as kind,n.notification_id as id,s.facility_id as facility," + CODE.formatted("s", "facility_id") + " as code,n.recipient_ref as recipient,null::text as period,n.deadline as at"
            + " from notification n join case_signal s on s.tenant_id=n.tenant_id and s.signal_id=n.signal_id where n.tenant_id=?" + in("s.facility_id")
            + "and (select e.state from notification_event e where e.tenant_id=n.tenant_id and e.notification_id=n.notification_id order by e.seq desc limit 1) not in ('ACKNOWLEDGED','WITHDRAWN')"
            + " union all select 'FACILITY_REPORT',o.obligation_id,o.facility_ref," + CODE.formatted("o", "facility_ref") + ",null,o.period,o.due_at from perf_obligation o where o.tenant_id=?" + in("o.facility_ref") + "and " + OWED
            + ") w where (?::timestamptz is null or (w.at,w.id) > (?::timestamptz,?::uuid)) order by w.at,w.id limit ?";
        Instant now = Instant.now();
        Map<UUID, String> names = names(t);
        return Keyset.page(db.query(sql, Keyset.keyed((rs, i) -> {
            Instant at = rs.getTimestamp("at").toInstant();
            return new WorkItem(rs.getString("kind"), rs.getObject("id", UUID.class), rs.getObject("facility", UUID.class), rs.getString("code"), names.get(rs.getObject("facility", UUID.class)), rs.getString("recipient"), rs.getString("period"), at, at.isBefore(now));
        }, "at", "id"), Keyset.binds(Keyset.after(cursor), size, t, fac, fac, t, fac, fac)), size);
    }

    /** The active facilities whose surveillance data is missing. */
    @Transactional(readOnly = true)
    public Sources sources(Principal p) {
        UUID[] fac = scope(p, "SURVEILLANCE_SOURCES");
        return fac == null ? com.opeshealth.medisentria.foundation.KeptFigures.read(p, "sources", () -> sources(p, null)) : sources(p, fac);
    }
    private Sources sources(Principal p, UUID[] fac) {
        long[] totals = new long[4];
        List<Gap> gaps = new ArrayList<>();
        Map<UUID, String> names = names(p.scope().tenantId());
        // The window totals are computed before the row limit, so the counts stay true when the list is cut.
        db.query("select y.*,count(*) over () as active,count(*) filter (where last is null) over () as never,count(*) filter (where late>0) over () as overdue,count(*) filter (where last is null or late>0) over () as gap from ("
            + "select f.facility_ref," + CODE.formatted("f", "facility_ref") + " as code,"
            + "i.last,"
            + "(select count(*) from perf_obligation o where o.tenant_id=f.tenant_id and o.facility_ref=f.facility_ref and o.due_at<clock_timestamp() and " + OWED + ") as late"
            + " from (select distinct s.tenant_id,s.facility_ref from facility_submission s where s.tenant_id=?" + in("s.facility_ref") + "and " + PerformanceService.FAC_ACTIVE + ") f"
            + " left join (select c.facility_id,max(c.ingested_at) as last from case_signal c where c.tenant_id=? and (?::uuid[] is null or c.facility_id = any(?::uuid[])) group by c.facility_id) i on i.facility_id=f.facility_ref) y"
            + " order by (last is null or late>0) desc,last is null desc,late desc,code limit " + MAX_GAPS, rs -> {
                totals[0] = rs.getLong("active"); totals[1] = rs.getLong("never"); totals[2] = rs.getLong("overdue"); totals[3] = rs.getLong("gap");
                java.sql.Timestamp last = rs.getTimestamp("last"); long late = rs.getLong("late");
                if (last == null || late > 0) gaps.add(new Gap(rs.getObject("facility_ref", UUID.class), rs.getString("code"), names.get(rs.getObject("facility_ref", UUID.class)), last == null ? null : last.toInstant(), late));
            }, p.scope().tenantId(), fac, fac, p.scope().tenantId(), fac, fac);
        return new Sources(Instant.now(), totals[0], totals[1], totals[2], totals[3], gaps);
    }
}

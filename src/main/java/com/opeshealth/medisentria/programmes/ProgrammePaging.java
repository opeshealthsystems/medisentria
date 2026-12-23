package com.opeshealth.medisentria.programmes;

import com.opeshealth.medisentria.foundation.Gate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Paging rules for programme lists. Predicates that SQL can express go into the query before LIMIT; a predicate that only Java can evaluate
 * (an episode's effective classification, derived by the shared episode engine) is applied while reading batch after batch, so a matching row is
 * never lost behind a cap of non-matching rows.
 */
final class ProgrammePaging {
    static final int PAGE = 200;
    private ProgrammePaging() {}

    static int offset(int page) {
        if (page < 0 || page > 10_000) throw new IllegalArgumentException("Invalid page");
        return page * PAGE;
    }

    /** What a working list may be narrowed to: entries to check, follow-up late, in care, ended. */
    static final Set<String> SHOW = Set.of("CHECK", "LATE", "IN", "END");
    static final int MAX_LIMIT = PAGE;
    static int size(Integer limit) { return limit == null ? PAGE : Math.max(1, Math.min(limit, MAX_LIMIT)); }
    static int offset(int page, int size) { offset(page); return page * size; }
    /** Null when nothing is asked for; anything not in the list is refused. */
    static String show(String show) {
        if (show == null || show.isBlank()) return null;
        com.opeshealth.medisentria.foundation.Check.in(show, SHOW, "show");
        return show;
    }
    /** A part of a reference as a pattern (percent and underscore are plain characters), or null. */
    static String like(String search) {
        if (search == null || search.isBlank()) return null;
        com.opeshealth.medisentria.foundation.Check.text(search, 200, "search");
        return "%" + search.trim().toLowerCase(java.util.Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    }
    /**
     * The working-list conditions over alias r (an enrolment) as SQL applied before the limit; binds: show five times, then the search pattern twice. entries/review/id name the programme's own tables;
     * visited is the condition on alias m that makes an entry answer the follow-up f.
     */
    static String narrowed(String entries, String review, String id, String followUps, String visited) {
        String m = "select 1 from " + entries + " m left join " + review + " v on v.tenant_id=m.tenant_id and v." + id + "=m." + id + " where m.tenant_id=r.tenant_id and m.record_id=r.record_id and ";
        String ended = "exists (" + m + "m.kind='OUTCOME' and v.decision='VERIFIED')";
        return " and (?::text is null or (?='CHECK' and exists (" + m + "v.decision is null)) or (?='IN' and not " + ended + ") or (?='END' and " + ended + ")"
            + " or (?='LATE' and coalesce((select f.due_on<current_date and not exists (" + m + visited + ") from " + followUps + " f where f.tenant_id=r.tenant_id and f.record_id=r.record_id order by f.seq desc limit 1),false)))"
            + " and (?::text is null or lower(r.enrolment_ref) like ?)";
    }

    /** One confirmed episode that can still join a programme. */
    record Confirmed(UUID episodeId, String patientLink, String conditionCode) {}
    /** Episodes picked by sql (ends with "limit ? offset ?") that the shared episode engine counts as CONFIRMED, up to PAGE of them, classified one batch at a time. */
    static List<Confirmed> confirmed(JdbcTemplate db, UUID tenantId, String sql, List<Object> args) {
        List<Confirmed> out = new ArrayList<>();
        for (int off = 0, batch = PAGE; out.size() < PAGE; off += batch, batch = 5 * PAGE) {
            List<Object> a = new ArrayList<>(args); a.add(batch); a.add(off);
            List<UUID> ids = db.queryForList(sql, UUID.class, a.toArray());
            if (!ids.isEmpty()) {
                java.util.Map<UUID, Confirmed> yes = new java.util.HashMap<>();
                UUID[] picked = ids.toArray(UUID[]::new);
                db.query("select e.episode_id,e.patient_link,e.condition_code from disease_episode e join " + com.opeshealth.medisentria.surveillance.EpisodeService.states("select tenant_id,episode_id from disease_episode where tenant_id=? and episode_id=any(?::uuid[])")
                    + " x on x.tenant_id=e.tenant_id and x.episode_id=e.episode_id where e.tenant_id=? and e.episode_id=any(?::uuid[]) and x.effective='CONFIRMED'",
                    rs -> { yes.put(rs.getObject(1, UUID.class), new Confirmed(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3))); }, tenantId, picked, tenantId, picked);
                for (UUID id : ids) if (out.size() < PAGE && yes.containsKey(id)) out.add(yes.get(id));
            }
            if (ids.size() < batch) break;
        }
        return out;
    }

    /** Reads ids in batches (sql must end with "limit ? offset ?" and take args first) until {@code max} ids pass {@code keep} or the rows run out. */
    static List<UUID> collect(JdbcTemplate db, String sql, List<Object> args, Predicate<UUID> keep, int max) {
        List<UUID> out = new ArrayList<>();
        for (int off = 0; out.size() < max; off += PAGE) {
            List<Object> a = new ArrayList<>(args); a.add(PAGE); a.add(off);
            List<UUID> batch = db.queryForList(sql, UUID.class, a.toArray());
            for (UUID id : batch) if (out.size() < max && keep.test(id)) out.add(id);
            if (batch.size() < PAGE) break;
        }
        return out;
    }

    /** SQL arguments for "(? or facility = any(?))": tenant-wide callers match everything, others only their facility scopes. */
    static Object[] scopeArgs(Set<String> scopes) {
        return new Object[] { scopes.contains(Gate.TENANT), scopes.stream().filter(s -> !s.equals(Gate.TENANT)).toArray(String[]::new) };
    }

    /** The current facility of a programme record placed through programme_record_facility, as a SQL expression over alias r. */
    static String placed(String programme) {
        return "(select f.facility_ref from programme_record_facility f where f.tenant_id=r.tenant_id and f.programme='" + programme + "' and f.record_id=r.record_id order by f.seq desc limit 1)";
    }
}

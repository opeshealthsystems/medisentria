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

package com.opeshealth.medisentria.foundation;

import java.util.Map;
import java.util.function.Supplier;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Runs a report statement that reads whole registers. PostgreSQL chooses its plan from table statistics, and right after a bulk import, a restore or a first start they are missing or old: it then
 * expects one row and re-reads a register once for every record, which turned a report of seconds into one of many minutes. For these statements row-by-row joining is never the right choice, so it is
 * switched off for the statement and put back afterwards. Needs the caller's transaction; if the statement fails, the rollback puts the settings back.
 */
public final class WholeTable {
    private WholeTable() {}
    public static <T> T read(JdbcTemplate db, Supplier<T> statement) {
        Map<String, Object> before = db.queryForMap("select current_setting('enable_nestloop') as n,current_setting('jit') as j,set_config('enable_nestloop','off',true),set_config('jit','off',true) as o");
        T result = statement.get();
        db.queryForMap("select set_config('enable_nestloop',?,true),set_config('jit',?,true) as o", before.get("n"), before.get("j"));
        return result;
    }
}

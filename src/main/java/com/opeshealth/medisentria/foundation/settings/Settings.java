package com.opeshealth.medisentria.foundation.settings;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * The one reader of policy settings. The value in force is the last approved proposal for the organisation; with none, the safe default. A stored value that is unreadable or outside
 * the catalogue's range is never used: the safe default applies and a warning is logged.
 * Must be called inside a transaction already scoped to {@code tenant}: without the scope row-level security would hide the approved value, so that is refused rather than defaulted.
 */
public final class Settings {
    private Settings() {}
    private static final Logger LOG = LoggerFactory.getLogger(Settings.class);
    private static final String APPROVED = "select p.value from policy_setting_event e join policy_setting_proposal p on p.tenant_id=e.tenant_id and p.proposal_id=e.proposal_id"
        + " where e.tenant_id=? and p.setting_key=? and e.state='APPROVED'";

    public static int value(JdbcTemplate db, UUID tenant, Setting setting) {
        requireScope(db, tenant);
        return resolve(setting, db.queryForList(APPROVED + " order by e.seq desc limit 1", String.class, tenant, setting.key));
    }

    /** The value that was in force at {@code at}, so that changing a target never rewrites how past records are judged. */
    public static int valueAt(JdbcTemplate db, UUID tenant, Setting setting, Instant at) {
        requireScope(db, tenant);
        return resolve(setting, db.queryForList(APPROVED + " and e.occurred_at<=? order by e.seq desc limit 1", String.class, tenant, setting.key, Timestamp.from(at)));
    }

    static int resolve(Setting setting, List<String> stored) {
        if (stored.isEmpty()) return setting.defaultValue;
        try {
            int value = Integer.parseInt(stored.getFirst());
            if (setting.allows(value)) return value;
        } catch (NumberFormatException ignored) { /* logged below */ }
        LOG.warn("Stored value for setting {} is unreadable or outside {}..{}; using the safe default {}", setting.key, setting.floor, setting.ceiling, setting.defaultValue);
        return setting.defaultValue;
    }

    private static void requireScope(JdbcTemplate db, UUID tenant) {
        String bound = db.queryForObject("select nullif(current_setting('medisentria.tenant_id',true),'')", String.class);
        if (tenant == null || !tenant.toString().equals(bound)) throw new IllegalStateException("Settings read outside the organisation's transaction scope");
    }

    public static int smallCountThreshold(JdbcTemplate db, UUID tenant) { return value(db, tenant, Setting.SMALL_COUNT_THRESHOLD); }
    public static java.time.Duration feedStaleAfter(JdbcTemplate db, UUID tenant) { return java.time.Duration.ofDays(value(db, tenant, Setting.FEED_STALE_DAYS)); }
}

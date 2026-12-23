package com.opeshealth.medisentria.foundation;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.annotation.DependsOn;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Additive startup guard for the Increment 1 tables. The original RuntimeDatabaseGuard is unchanged and still runs first.
 * Fails closed unless every foundation table has forced row security, the runtime login can only SELECT and INSERT,
 * and nothing allows the runtime login to rewrite history.
 */
@Component
@DependsOn("runtimeDatabaseGuard")
class FoundationDatabaseGuard implements InitializingBean {
    static final String[] TABLES = {"audit_event", "identity_event", "access_grant", "access_grant_event", "geography_version",
        "geography_unit", "geography_event", "facility_submission", "facility_event", "terminology_release", "terminology_code",
        "terminology_mapping", "terminology_active", "terminology_release_signature", "audit_export", "audit_export_decision", "tenant_access_state",
        "policy_setting_proposal", "policy_setting_event", "data_export", "data_export_decision"};
    private final JdbcTemplate db;
    FoundationDatabaseGuard(JdbcTemplate db) { this.db = db; }
    @Override public void afterPropertiesSet() { verify(db); }

    static void verify(JdbcTemplate db) {
        for (String table : TABLES) {
            Boolean safe = db.queryForObject("""
                select c.relrowsecurity and c.relforcerowsecurity and c.relowner<>r.oid
                    and has_table_privilege(current_user, c.oid, 'SELECT') and has_table_privilege(current_user, c.oid, 'INSERT')
                    and not has_table_privilege(current_user, c.oid, 'UPDATE,DELETE,TRUNCATE,TRIGGER')
                    and not has_any_column_privilege(current_user, c.oid, 'UPDATE')
                from pg_class c, pg_roles r
                where c.relnamespace='public'::regnamespace and c.relname=? and c.relkind='r' and r.rolname=current_user
                """, Boolean.class, table);
            if (!Boolean.TRUE.equals(safe)) throw new IllegalStateException("Foundation table " + table + " requires forced RLS and insert-only runtime privileges");
        }
        // Without this trigger a suspension would be recorded but never enforced.
        if (!Boolean.TRUE.equals(db.queryForObject("""
                select exists(select 1 from pg_trigger t join pg_class c on c.oid=t.tgrelid where c.relnamespace='public'::regnamespace
                    and c.relname='tl_event' and t.tgname='project_access_state' and not t.tgisinternal and t.tgenabled in ('O','A'))
                """, Boolean.class))) throw new IllegalStateException("Active tenant access projection trigger required");
    }
}

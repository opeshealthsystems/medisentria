package com.opeshealth.medisentria.foundation;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** The additive startup guard accepts the restricted runtime login and rejects the privileged migration/admin login. */
class FoundationDatabaseGuardTest extends FoundationTestBase {
    @Test void restrictedRuntimeLoginPassesAndPrivilegedLoginFails() {
        assertDoesNotThrow(() -> FoundationDatabaseGuard.verify(db));
        assertEquals("medisentria_runtime", db.queryForObject("select session_user", String.class));
        JdbcTemplate privileged = new JdbcTemplate(new DriverManagerDataSource(url, adminUser, adminPassword));
        assertThrows(IllegalStateException.class, () -> FoundationDatabaseGuard.verify(privileged));
    }
    @Test void runtimeLoginCanOnlyInsertAndSelectFoundationTables() {
        for (String table : FoundationDatabaseGuard.TABLES) {
            assertEquals(Boolean.TRUE, db.queryForObject("select has_table_privilege(current_user,?,'INSERT') and not has_table_privilege(current_user,?,'UPDATE,DELETE,TRUNCATE')", Boolean.class, "public." + table, "public." + table), table);
        }
    }
}

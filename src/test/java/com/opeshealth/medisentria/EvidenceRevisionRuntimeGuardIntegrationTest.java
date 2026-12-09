package com.opeshealth.medisentria;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import static org.junit.jupiter.api.Assertions.*;

/** Test V11 trigger configuration only in the isolated synthetic CI database. */
@Isolated
@SpringBootTest
class EvidenceRevisionRuntimeGuardIntegrationTest {
    @Autowired JdbcTemplate db;
    @Value("${APP_DB_URL}") String migrationUrl;
    @Value("${TEST_MIGRATION_DB_USER}") String migrationUser;
    @Value("${TEST_MIGRATION_DB_PASSWORD}") String migrationPassword;

    @Test void evidenceRevisionTriggerMustFireForOriginSessions() {
        assertEquals("jdbc:postgresql://localhost:5432/product_ci", migrationUrl);
        assertEquals("product_ci", migrationUser);
        var admin = new JdbcTemplate(new DriverManagerDataSource(migrationUrl, migrationUser, migrationPassword));
        assertEquals("product_ci", admin.queryForObject("select current_database()", String.class));
        RuntimeDatabaseGuard.verify(db);
        for (String mode : List.of("DISABLE TRIGGER", "ENABLE REPLICA TRIGGER")) {
            try {
                admin.execute("alter table public.episode_evidence " + mode + " require_next_evidence_revision");
                assertThrows(IllegalStateException.class, () -> RuntimeDatabaseGuard.verify(db),
                    "Runtime guard accepted an inactive evidence revision trigger: " + mode);
            } finally {
                admin.execute("alter table public.episode_evidence ENABLE TRIGGER require_next_evidence_revision");
            }
            RuntimeDatabaseGuard.verify(db);
        }
    }
}

package com.opeshealth.medisentria;

import java.util.List;
import java.util.UUID;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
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
    @Autowired EvidenceService evidence;
    @Autowired PlatformTransactionManager transactions;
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

    @Test void runtimeGuardRejectsEvidenceUniqueKeyDrift() {
        assertEquals("jdbc:postgresql://localhost:5432/product_ci", migrationUrl);
        assertEquals("product_ci", migrationUser);
        var admin = new JdbcTemplate(new DriverManagerDataSource(migrationUrl, migrationUser, migrationPassword));
        assertEquals("product_ci", admin.queryForObject("select current_database()", String.class));
        RuntimeDatabaseGuard.verify(db);
        for (String kind : List.of("p", "u")) {
            String name = admin.queryForObject("select conname::text from pg_constraint "
                + "where conrelid='public.episode_evidence'::regclass and contype::text=?", String.class, kind);
            assertNotNull(name);
            assertTrue(name.matches("[a-z_][a-z0-9_]*"));
            String definition = admin.queryForObject("select pg_get_constraintdef(oid,false) from pg_constraint "
                + "where conrelid='public.episode_evidence'::regclass and conname::text=?", String.class, name);
            assertNotNull(definition);
            String alter = "alter table public.episode_evidence ";
            admin.execute(alter + "drop constraint " + name);
            try {
                assertThrows(IllegalStateException.class, () -> RuntimeDatabaseGuard.verify(db),
                    "Runtime guard accepted missing evidence key: " + kind);
                if (kind.equals("u")) {
                    admin.execute(alter + "add constraint " + name
                        + " unique (tenant_id,facility_id,event_id,episode_id)");
                    assertThrows(IllegalStateException.class, () -> RuntimeDatabaseGuard.verify(db),
                        "Runtime guard accepted incorrectly scoped event uniqueness");
                    admin.execute(alter + "drop constraint " + name);
                    admin.execute(alter + "add constraint " + name + " " + definition
                        + " deferrable initially immediate");
                    assertThrows(IllegalStateException.class, () -> RuntimeDatabaseGuard.verify(db),
                        "Runtime guard accepted deferrable event uniqueness");
                }
            } finally {
                admin.execute(alter + "drop constraint if exists " + name);
                admin.execute(alter + "add constraint " + name + " " + definition);
            }
            RuntimeDatabaseGuard.verify(db);
        }
    }

    @Test void runtimeGuardRejectsEvidenceNullabilityDrift() {
        assertEquals("jdbc:postgresql://localhost:5432/product_ci", migrationUrl);
        assertEquals("product_ci", migrationUser);
        var admin = new JdbcTemplate(new DriverManagerDataSource(migrationUrl, migrationUser, migrationPassword));
        assertEquals("product_ci", admin.queryForObject("select current_database()", String.class));
        RuntimeDatabaseGuard.verify(db);
        // The four primary-key columns are already protected by the key guard.
        for (String column : List.of("event_id", "code_system", "code_version", "disease_code",
                "recorded_classification", "evidence_ref", "retracted", "actor", "recorded_at")) {
            String alter = "alter table public.episode_evidence alter column " + column;
            try {
                admin.execute(alter + " drop not null");
                assertThrows(IllegalStateException.class, () -> RuntimeDatabaseGuard.verify(db),
                    "Runtime guard accepted nullable evidence column: " + column);
                if (column.equals("actor")) {
                    admin.execute("alter table public.episode_evidence add constraint "
                        + "run229_actor_not_null not null actor not valid");
                    assertThrows(IllegalStateException.class, () -> RuntimeDatabaseGuard.verify(db),
                        "Runtime guard accepted unvalidated evidence NOT NULL constraint");
                    admin.execute("alter table public.episode_evidence drop constraint run229_actor_not_null");
                }
            } finally {
                admin.execute("alter table public.episode_evidence drop constraint if exists run229_actor_not_null");
                admin.execute(alter + " set not null");
            }
            RuntimeDatabaseGuard.verify(db);
        }
    }

    @Test void runtimeGuardRejectsEvidenceCheckConstraintDrift() {
        assertEquals("jdbc:postgresql://localhost:5432/product_ci", migrationUrl);
        assertEquals("product_ci", migrationUser);
        var admin = new JdbcTemplate(new DriverManagerDataSource(migrationUrl, migrationUser, migrationPassword));
        assertEquals("product_ci", admin.queryForObject("select current_database()", String.class));
        RuntimeDatabaseGuard.verify(db);
        for (String column : List.of("revision", "recorded_classification")) {
            String name = admin.queryForObject("""
                select k.conname::text from pg_constraint k
                join pg_attribute a on a.attrelid=k.conrelid and k.conkey=array[a.attnum]
                where k.conrelid='public.episode_evidence'::regclass
                  and k.contype='c' and a.attname::text=?
                """, String.class, column);
            assertNotNull(name);
            assertTrue(name.matches("[a-z_][a-z0-9_]*"));
            String original = column.equals("revision") ? "check (revision > 0)"
                : "check (recorded_classification in ('SUSPECTED','PROBABLE','CONFIRMED'))";
            String weakened = column.equals("revision") ? "check (revision >= 0)"
                : "check (recorded_classification in ('SUSPECTED','PROBABLE','CONFIRMED','UNKNOWN'))";
            String alter = "alter table public.episode_evidence ";
            try {
                admin.execute(alter + "drop constraint " + name);
                assertThrows(IllegalStateException.class, () -> RuntimeDatabaseGuard.verify(db),
                    "Runtime guard accepted missing check: " + column);
                for (String replacement : List.of(weakened, original + " NOT VALID", original + " NOT ENFORCED")) {
                    admin.execute(alter + "add constraint " + name + " " + replacement);
                    assertThrows(IllegalStateException.class, () -> RuntimeDatabaseGuard.verify(db),
                        "Runtime guard accepted altered evidence check: " + replacement);
                    admin.execute(alter + "drop constraint " + name);
                }
            } finally {
                admin.execute(alter + "drop constraint if exists " + name);
                admin.execute(alter + "add constraint " + name + " " + original);
            }
            RuntimeDatabaseGuard.verify(db);
        }
    }

    @Test void runtimeGuardRejectsEvidenceParentForeignKeyDrift() {
        assertEquals("jdbc:postgresql://localhost:5432/product_ci", migrationUrl);
        assertEquals("product_ci", migrationUser);
        var admin = new JdbcTemplate(new DriverManagerDataSource(migrationUrl, migrationUser, migrationPassword));
        assertEquals("product_ci", admin.queryForObject("select current_database()", String.class));
        RuntimeDatabaseGuard.verify(db);
        String name = admin.queryForObject("select conname::text from pg_constraint "
            + "where conrelid='public.episode_evidence'::regclass and contype='f'", String.class);
        assertNotNull(name);
        assertTrue(name.matches("[a-z_][a-z0-9_]*"));
        String definition = admin.queryForObject("select pg_get_constraintdef(oid,false) from pg_constraint "
            + "where conrelid='public.episode_evidence'::regclass and conname::text=?", String.class, name);
        assertNotNull(definition);
        String alter = "alter table public.episode_evidence ";
        String replacement = "foreign key (tenant_id,facility_id,episode_id) "
            + "references public.episode(tenant_id,facility_id,episode_id)";
        try {
            admin.execute(alter + "drop constraint " + name);
            assertThrows(IllegalStateException.class, () -> RuntimeDatabaseGuard.verify(db),
                "Runtime guard accepted a missing episode parent foreign key");
            for (String suffix : List.of(" NOT VALID", " DEFERRABLE INITIALLY IMMEDIATE",
                    " ON DELETE CASCADE", " ON UPDATE CASCADE")) {
                admin.execute(alter + "add constraint " + name + " " + replacement + suffix);
                assertThrows(IllegalStateException.class, () -> RuntimeDatabaseGuard.verify(db),
                    "Runtime guard accepted altered episode parent foreign key:" + suffix);
                admin.execute(alter + "drop constraint " + name);
            }
        } finally {
            admin.execute(alter + "drop constraint if exists " + name);
            admin.execute(alter + "add constraint " + name + " " + definition);
        }
        RuntimeDatabaseGuard.verify(db);
    }

    @Test void runtimeGuardRejectsUnexpectedEpisodeColumnUpdatePrivileges() {
        assertEquals("jdbc:postgresql://localhost:5432/product_ci", migrationUrl);
        assertEquals("product_ci", migrationUser);
        var admin = new JdbcTemplate(new DriverManagerDataSource(migrationUrl, migrationUser, migrationPassword));
        assertEquals("product_ci", admin.queryForObject("select current_database()", String.class));
        RuntimeDatabaseGuard.verify(db);
        for (String column : List.of("tenant_id", "facility_id")) {
            String grant = "UPDATE (" + column + ") ON public.episode";
            assertFalse(db.queryForObject("select has_column_privilege(current_user,'public.episode',?,'UPDATE')",
                Boolean.class, column));
            try {
                admin.execute("GRANT " + grant + " TO medisentria_runtime");
                assertTrue(db.queryForObject("select has_column_privilege(current_user,'public.episode',?,'UPDATE')",
                    Boolean.class, column));
                assertFalse(db.queryForObject("select has_table_privilege(current_user,'public.episode','UPDATE')", Boolean.class));
                assertThrows(IllegalStateException.class, () -> RuntimeDatabaseGuard.verify(db));
            } finally {
                admin.execute("REVOKE " + grant + " FROM medisentria_runtime");
            }
            RuntimeDatabaseGuard.verify(db);
        }
    }

    @Test void runtimeGuardRejectsColumnWritesToFlywayHistory() {
        assertEquals("jdbc:postgresql://localhost:5432/product_ci", migrationUrl);
        assertEquals("product_ci", migrationUser);
        var admin = new JdbcTemplate(new DriverManagerDataSource(migrationUrl, migrationUser, migrationPassword));
        assertEquals("product_ci", admin.queryForObject("select current_database()", String.class));
        RuntimeDatabaseGuard.verify(db);
        for (String privilege : List.of("INSERT", "UPDATE")) {
            String grant = privilege + " (installed_rank) ON public.flyway_schema_history";
            assertFalse(db.queryForObject("select has_any_column_privilege(current_user,'public.flyway_schema_history',?)",
                Boolean.class, privilege));
            try {
                admin.execute("GRANT " + grant + " TO medisentria_runtime");
                assertTrue(db.queryForObject("select has_column_privilege(current_user,'public.flyway_schema_history','installed_rank',?)",
                    Boolean.class, privilege));
                assertFalse(db.queryForObject("select has_table_privilege(current_user,'public.flyway_schema_history',?)",
                    Boolean.class, privilege));
                assertThrows(IllegalStateException.class, () -> RuntimeDatabaseGuard.verify(db));
            } finally {
                admin.execute("REVOKE " + grant + " FROM medisentria_runtime");
            }
            RuntimeDatabaseGuard.verify(db);
        }
    }

    @Test void runtimeGuardRejectsUnexpectedEvidenceScopePolicies() {
        assertEquals("jdbc:postgresql://localhost:5432/product_ci", migrationUrl);
        assertEquals("product_ci", migrationUser);
        var admin = new JdbcTemplate(new DriverManagerDataSource(migrationUrl, migrationUser, migrationPassword));
        assertEquals("product_ci", admin.queryForObject("select current_database()", String.class));
        RuntimeDatabaseGuard.verify(db);
        for (String table : List.of("public.episode", "public.episode_evidence")) {
            try {
                admin.execute("create policy synthetic_extra_scope on " + table
                    + " for select to medisentria_runtime using (true)");
                assertThrows(IllegalStateException.class, () -> RuntimeDatabaseGuard.verify(db),
                    "Runtime guard accepted an unexpected permissive policy on " + table);
            } finally {
                admin.execute("drop policy if exists synthetic_extra_scope on " + table);
            }
            RuntimeDatabaseGuard.verify(db);
        }
    }

    @Test void runtimeGuardRejectsEvidencePolicyPredicateDrift() {
        assertEquals("jdbc:postgresql://localhost:5432/product_ci", migrationUrl);
        assertEquals("product_ci", migrationUser);
        var admin = new JdbcTemplate(new DriverManagerDataSource(migrationUrl, migrationUser, migrationPassword));
        assertEquals("product_ci", admin.queryForObject("select current_database()", String.class));
        RuntimeDatabaseGuard.verify(db);
        String tenant = "tenant_id=nullif(current_setting('medisentria.tenant_id',true),'')::uuid";
        String facility = "facility_id=nullif(current_setting('medisentria.facility_id',true),'')::uuid";
        String original = tenant + " and " + facility;
        for (var target : List.of(
                List.of("episode", "episode_scoped_select", "USING"),
                List.of("episode", "episode_scoped_insert", "WITH CHECK"),
                List.of("episode", "episode_scoped_lock", "USING"),
                List.of("episode", "episode_scoped_lock", "WITH CHECK"),
                List.of("episode_evidence", "evidence_scoped_select", "USING"),
                List.of("episode_evidence", "evidence_scoped_insert", "WITH CHECK"))) {
            String alter = "ALTER POLICY " + target.get(1) + " ON public." + target.get(0)
                + " " + target.get(2) + " (";
            for (String changed : List.of("true", tenant, facility)) {
                try {
                    admin.execute(alter + changed + ")");
                    assertThrows(IllegalStateException.class, () -> RuntimeDatabaseGuard.verify(db),
                        "Runtime guard accepted changed predicate: " + target + " " + changed);
                } finally {
                    admin.execute(alter + original + ")");
                }
                RuntimeDatabaseGuard.verify(db);
            }
        }
    }

    @Test void runtimeGuardRequiresBothAppendOnlyTriggersForOriginSessions() {
        assertEquals("jdbc:postgresql://localhost:5432/product_ci", migrationUrl);
        assertEquals("product_ci", migrationUser);
        var admin = new JdbcTemplate(new DriverManagerDataSource(migrationUrl, migrationUser, migrationPassword));
        assertEquals("product_ci", admin.queryForObject("select current_database()", String.class));
        RuntimeDatabaseGuard.verify(db);
        for (String target : List.of("public.episode immutable_episode",
                                     "public.episode_evidence immutable_evidence")) {
            String[] parts = target.split(" ");
            for (String mode : List.of("DISABLE TRIGGER", "ENABLE REPLICA TRIGGER")) {
                try {
                    admin.execute("alter table " + parts[0] + " " + mode + " " + parts[1]);
                    assertThrows(IllegalStateException.class, () -> RuntimeDatabaseGuard.verify(db),
                        "Runtime guard accepted inactive append-only trigger: " + target + " " + mode);
                } finally {
                    admin.execute("alter table " + parts[0] + " ENABLE TRIGGER " + parts[1]);
                }
                RuntimeDatabaseGuard.verify(db);
            }
        }
    }

    @Test void runtimeGuardRejectsReplacedAppendOnlyFunctionBody() {
        assertEquals("jdbc:postgresql://localhost:5432/product_ci", migrationUrl);
        assertEquals("product_ci", migrationUser);
        var admin = new JdbcTemplate(new DriverManagerDataSource(migrationUrl, migrationUser, migrationPassword));
        assertEquals("product_ci", admin.queryForObject("select current_database()", String.class));
        RuntimeDatabaseGuard.verify(db);
        String original = admin.queryForObject(
            "select pg_get_functiondef('public.deny_evidence_mutation()'::regprocedure)", String.class);
        assertNotNull(original);
        try {
            // Keep trigger bindings, function identity, language and invoker mode unchanged.
            admin.execute("create or replace function public.deny_evidence_mutation() "
                + "returns trigger language plpgsql as $$begin return old; end;$$");
            assertThrows(IllegalStateException.class, () -> RuntimeDatabaseGuard.verify(db),
                "Runtime guard accepted a replaced append-only function body");
        } finally {
            admin.execute(original);
        }
        RuntimeDatabaseGuard.verify(db);
    }

    @Test void runtimeGuardRejectsRevisionFunctionBodyAndSearchPathDrift() {
        assertEquals("jdbc:postgresql://localhost:5432/product_ci", migrationUrl);
        assertEquals("product_ci", migrationUser);
        var admin = new JdbcTemplate(new DriverManagerDataSource(migrationUrl, migrationUser, migrationPassword));
        assertEquals("product_ci", admin.queryForObject("select current_database()", String.class));
        RuntimeDatabaseGuard.verify(db);
        String original = admin.queryForObject(
            "select pg_get_functiondef('public.require_next_episode_evidence_revision()'::regprocedure)", String.class);
        assertNotNull(original);
        try {
            admin.execute("create or replace function public.require_next_episode_evidence_revision() "
                + "returns trigger language plpgsql set search_path = pg_catalog as 'begin return new; end;'");
            assertThrows(IllegalStateException.class, () -> RuntimeDatabaseGuard.verify(db),
                "Runtime guard accepted replacement of the revision function");
        } finally {
            admin.execute(original);
        }
        RuntimeDatabaseGuard.verify(db);
        try {
            admin.execute("alter function public.require_next_episode_evidence_revision() reset search_path");
            assertThrows(IllegalStateException.class, () -> RuntimeDatabaseGuard.verify(db),
                "Runtime guard accepted missing revision function search_path");
        } finally {
            admin.execute(original);
        }
        RuntimeDatabaseGuard.verify(db);
    }

    @Test void runtimeGuardRejectsEvidencePrivilegeDelegation() {
        assertEquals("jdbc:postgresql://localhost:5432/product_ci", migrationUrl);
        assertEquals("product_ci", migrationUser);
        var admin = new JdbcTemplate(new DriverManagerDataSource(migrationUrl, migrationUser, migrationPassword));
        assertEquals("product_ci", admin.queryForObject("select current_database()", String.class));
        RuntimeDatabaseGuard.verify(db);
        for (var target : List.of(
                List.of("SELECT", "public.episode", "SELECT"),
                List.of("INSERT", "public.episode", "INSERT"),
                List.of("SELECT", "public.episode_evidence", "SELECT"),
                List.of("INSERT", "public.episode_evidence", "INSERT"),
                List.of("UPDATE (episode_id)", "public.episode", "UPDATE"))) {
            String privilege = target.get(0) + " ON " + target.get(1);
            String query = "select has_any_column_privilege(current_user,?::text,?::text)";
            String grantOption = target.get(2) + " WITH GRANT OPTION";
            assertTrue(db.queryForObject(query, Boolean.class, target.get(1), target.get(2)));
            assertFalse(db.queryForObject(query, Boolean.class, target.get(1), grantOption));
            try {
                admin.execute("GRANT " + privilege + " TO medisentria_runtime WITH GRANT OPTION");
                assertTrue(db.queryForObject(query, Boolean.class, target.get(1), grantOption));
                assertThrows(IllegalStateException.class, () -> RuntimeDatabaseGuard.verify(db),
                    "Runtime guard accepted delegable evidence privilege: " + privilege);
            } finally {
                admin.execute("REVOKE GRANT OPTION FOR " + privilege + " FROM medisentria_runtime");
            }
            assertTrue(db.queryForObject(query, Boolean.class, target.get(1), target.get(2)));
            assertFalse(db.queryForObject(query, Boolean.class, target.get(1), grantOption));
            RuntimeDatabaseGuard.verify(db);
        }
    }

    @Test void runtimeGuardRejectsFoundationPolicyPredicateDrift() {
        assertEquals("jdbc:postgresql://localhost:5432/product_ci", migrationUrl);
        assertEquals("product_ci", migrationUser);
        var admin = new JdbcTemplate(new DriverManagerDataSource(migrationUrl, migrationUser, migrationPassword));
        assertEquals("product_ci", admin.queryForObject("select current_database()", String.class));
        RuntimeDatabaseGuard.verify(db);
        String original = "tenant_id=nullif(current_setting('medisentria.tenant_id',true),'')::uuid";
        String wrongScope = "tenant_id=nullif(current_setting('medisentria.facility_id',true),'')::uuid";
        for (String name : List.of("audit_event", "identity_event", "access_grant", "access_grant_event",
                "geography_version", "geography_unit", "geography_event", "facility_submission", "facility_event",
                "terminology_release", "terminology_code", "terminology_mapping", "terminology_active")) {
            for (var policy : List.of(List.of("_scoped_select", "USING"), List.of("_scoped_insert", "WITH CHECK"))) {
                String alter = "ALTER POLICY " + name + policy.get(0) + " ON public." + name
                    + " " + policy.get(1) + " (";
                for (String changed : List.of("true", "false", wrongScope)) {
                    try {
                        admin.execute(alter + changed + ")");
                        assertThrows(IllegalStateException.class, () -> RuntimeDatabaseGuard.verify(db),
                            "Runtime guard accepted changed foundation predicate: " + name + policy.get(0) + " " + changed);
                    } finally {
                        admin.execute(alter + original + ")");
                    }
                    RuntimeDatabaseGuard.verify(db);
                }
            }
        }
    }

    @Test void runtimeGuardRejectsFoundationRlsConfigurationDrift() {
        assertEquals("jdbc:postgresql://localhost:5432/product_ci", migrationUrl);
        assertEquals("product_ci", migrationUser);
        var admin = new JdbcTemplate(new DriverManagerDataSource(migrationUrl, migrationUser, migrationPassword));
        assertEquals("product_ci", admin.queryForObject("select current_database()", String.class));
        RuntimeDatabaseGuard.verify(db);
        for (String name : List.of("audit_event", "identity_event", "access_grant", "access_grant_event",
                "geography_version", "geography_unit", "geography_event", "facility_submission", "facility_event",
                "terminology_release", "terminology_code", "terminology_mapping", "terminology_active")) {
            String table = "public." + name;
            try {
                admin.execute("alter table " + table + " no force row level security");
                assertThrows(IllegalStateException.class, () -> RuntimeDatabaseGuard.verify(db),
                    "Runtime guard accepted unforced foundation RLS: " + name);
            } finally {
                admin.execute("alter table " + table + " force row level security");
            }
            RuntimeDatabaseGuard.verify(db);
            try {
                admin.execute("create policy synthetic_extra_scope on " + table
                    + " for select to medisentria_runtime using (true)");
                assertThrows(IllegalStateException.class, () -> RuntimeDatabaseGuard.verify(db),
                    "Runtime guard accepted an unexpected foundation policy: " + name);
            } finally {
                admin.execute("drop policy if exists synthetic_extra_scope on " + table);
            }
            RuntimeDatabaseGuard.verify(db);
        }
    }

    @Test void runtimeGuardRejectsFoundationPrivilegeDrift() {
        assertEquals("jdbc:postgresql://localhost:5432/product_ci", migrationUrl);
        assertEquals("product_ci", migrationUser);
        var admin = new JdbcTemplate(new DriverManagerDataSource(migrationUrl, migrationUser, migrationPassword));
        assertEquals("product_ci", admin.queryForObject("select current_database()", String.class));
        RuntimeDatabaseGuard.verify(db);
        for (String name : List.of("audit_event", "identity_event", "access_grant", "access_grant_event",
                "geography_version", "geography_unit", "geography_event", "facility_submission", "facility_event",
                "terminology_release", "terminology_code", "terminology_mapping", "terminology_active")) {
            String table = "public." + name;
            String columnPrivilege = "select has_any_column_privilege(current_user,?::text,?::text)";
            String tablePrivilege = "select has_table_privilege(current_user,?::text,?::text)";
            assertFalse(db.queryForObject(columnPrivilege, Boolean.class, table, "UPDATE"));
            try {
                admin.execute("GRANT UPDATE (tenant_id) ON " + table + " TO medisentria_runtime");
                assertTrue(db.queryForObject(columnPrivilege, Boolean.class, table, "UPDATE"));
                assertFalse(db.queryForObject(tablePrivilege, Boolean.class, table, "UPDATE"));
                assertThrows(IllegalStateException.class, () -> RuntimeDatabaseGuard.verify(db), name + " column UPDATE");
            } finally {
                admin.execute("REVOKE UPDATE (tenant_id) ON " + table + " FROM medisentria_runtime");
            }
            RuntimeDatabaseGuard.verify(db);
            assertFalse(db.queryForObject(tablePrivilege, Boolean.class, table, "TRUNCATE"));
            try {
                admin.execute("GRANT TRUNCATE ON " + table + " TO medisentria_runtime");
                assertTrue(db.queryForObject(tablePrivilege, Boolean.class, table, "TRUNCATE"));
                assertThrows(IllegalStateException.class, () -> RuntimeDatabaseGuard.verify(db), name + " TRUNCATE");
            } finally {
                admin.execute("REVOKE TRUNCATE ON " + table + " FROM medisentria_runtime");
            }
            RuntimeDatabaseGuard.verify(db);
            assertFalse(db.queryForObject(columnPrivilege, Boolean.class, table, "SELECT WITH GRANT OPTION"));
            try {
                admin.execute("GRANT SELECT ON " + table + " TO medisentria_runtime WITH GRANT OPTION");
                assertTrue(db.queryForObject(columnPrivilege, Boolean.class, table, "SELECT WITH GRANT OPTION"));
                assertThrows(IllegalStateException.class, () -> RuntimeDatabaseGuard.verify(db), name + " delegable SELECT");
            } finally {
                admin.execute("REVOKE GRANT OPTION FOR SELECT ON " + table + " FROM medisentria_runtime");
            }
            RuntimeDatabaseGuard.verify(db);
            assertTrue(db.queryForObject(tablePrivilege, Boolean.class, table, "INSERT"));
            try {
                admin.execute("REVOKE INSERT ON " + table + " FROM medisentria_runtime");
                assertFalse(db.queryForObject(tablePrivilege, Boolean.class, table, "INSERT"));
                assertThrows(IllegalStateException.class, () -> RuntimeDatabaseGuard.verify(db), name + " missing INSERT");
            } finally {
                admin.execute("GRANT INSERT ON " + table + " TO medisentria_runtime");
            }
            RuntimeDatabaseGuard.verify(db);
        }
    }

    @Test void runtimeGuardRejectsMaintenanceAndUnexpectedReferences() {
        assertEquals("jdbc:postgresql://localhost:5432/product_ci", migrationUrl);
        assertEquals("product_ci", migrationUser);
        var admin = new JdbcTemplate(new DriverManagerDataSource(migrationUrl, migrationUser, migrationPassword));
        assertEquals("product_ci", admin.queryForObject("select current_database()", String.class));
        RuntimeDatabaseGuard.verify(db);
        String tablePrivilege = "select has_table_privilege(current_user,?::text,?::text)";
        for (String name : List.of("audit_event", "identity_event", "access_grant", "access_grant_event",
                "geography_version", "geography_unit", "geography_event", "facility_submission", "facility_event",
                "terminology_release", "terminology_code", "terminology_mapping", "terminology_active",
                "episode", "episode_evidence", "flyway_schema_history")) {
            String table = "public." + name;
            assertFalse(db.queryForObject(tablePrivilege, Boolean.class, table, "MAINTAIN"));
            try {
                admin.execute("GRANT MAINTAIN ON TABLE " + table + " TO medisentria_runtime");
                assertTrue(db.queryForObject(tablePrivilege, Boolean.class, table, "MAINTAIN"));
                assertThrows(IllegalStateException.class, () -> RuntimeDatabaseGuard.verify(db), name + " MAINTAIN");
            } finally {
                admin.execute("REVOKE MAINTAIN ON TABLE " + table + " FROM medisentria_runtime");
            }
            assertFalse(db.queryForObject(tablePrivilege, Boolean.class, table, "MAINTAIN"));
            RuntimeDatabaseGuard.verify(db);
        }
        String columnPrivilege = "select has_any_column_privilege(current_user,?::text,?::text)";
        for (var target : List.of(List.of("episode", "tenant_id"), List.of("episode_evidence", "tenant_id"),
                List.of("flyway_schema_history", "installed_rank"))) {
            String table = "public." + target.get(0);
            String grant = "REFERENCES (" + target.get(1) + ") ON TABLE " + table;
            assertFalse(db.queryForObject(columnPrivilege, Boolean.class, table, "REFERENCES"));
            try {
                admin.execute("GRANT " + grant + " TO medisentria_runtime");
                assertTrue(db.queryForObject(columnPrivilege, Boolean.class, table, "REFERENCES"));
                assertFalse(db.queryForObject(tablePrivilege, Boolean.class, table, "REFERENCES"));
                assertThrows(IllegalStateException.class, () -> RuntimeDatabaseGuard.verify(db), table + " REFERENCES");
            } finally {
                admin.execute("REVOKE " + grant + " FROM medisentria_runtime");
            }
            assertFalse(db.queryForObject(columnPrivilege, Boolean.class, table, "REFERENCES"));
            RuntimeDatabaseGuard.verify(db);
        }
    }

    @Test void runtimeGuardRequiresFoundationAppendOnlyTriggers() {
        assertEquals("jdbc:postgresql://localhost:5432/product_ci", migrationUrl);
        assertEquals("product_ci", migrationUser);
        var admin = new JdbcTemplate(new DriverManagerDataSource(migrationUrl, migrationUser, migrationPassword));
        assertEquals("product_ci", admin.queryForObject("select current_database()", String.class));
        RuntimeDatabaseGuard.verify(db);
        for (String name : List.of("audit_event", "identity_event", "access_grant", "access_grant_event",
                "geography_version", "geography_unit", "geography_event", "facility_submission", "facility_event",
                "terminology_release", "terminology_code", "terminology_mapping", "terminology_active")) {
            String table = "public." + name;
            String trigger = "immutable_" + name;
            for (String mode : List.of("DISABLE TRIGGER", "ENABLE REPLICA TRIGGER")) {
                try {
                    admin.execute("alter table " + table + " " + mode + " " + trigger);
                    assertThrows(IllegalStateException.class, () -> RuntimeDatabaseGuard.verify(db),
                        "Runtime guard accepted inactive foundation trigger: " + name + " " + mode);
                } finally {
                    admin.execute("alter table " + table + " ENABLE TRIGGER " + trigger);
                }
                RuntimeDatabaseGuard.verify(db);
            }
        }
    }

    @Test void legacyMalformedChainsCannotBeReturnedOrCountedAcrossScopes() {
        assertEquals("jdbc:postgresql://localhost:5432/product_ci", migrationUrl);
        assertEquals("product_ci", migrationUser);
        var admin = new JdbcTemplate(new DriverManagerDataSource(migrationUrl, migrationUser, migrationPassword));
        assertEquals("product_ci", admin.queryForObject("select current_database()", String.class));
        RuntimeDatabaseGuard.verify(db);
        UUID tenant=UUID.randomUUID(), gapEpisode=UUID.randomUUID(), terminalEpisode=UUID.randomUUID();
        Scope gap=new Scope(tenant,UUID.randomUUID(),"synthetic-actor");
        Scope terminal=new Scope(tenant,UUID.randomUUID(),"synthetic-actor");
        Scope clean=new Scope(tenant,UUID.randomUUID(),"synthetic-actor");
        Scope foreign=new Scope(UUID.randomUUID(),gap.facilityId(),"synthetic-actor");
        UUID cleanEpisode=UUID.randomUUID(), foreignEpisode=UUID.randomUUID();
        var gapFirst=command(1,false);
        var terminalFirst=command(1,false);
        var terminalRetraction=command(2,true);
        var cleanFirst=command(1,false);
        var foreignFirst=command(1,false);
        evidence.append(gap,gapEpisode,gapFirst);
        evidence.append(terminal,terminalEpisode,terminalFirst);
        evidence.append(terminal,terminalEpisode,terminalRetraction);
        evidence.append(clean,cleanEpisode,cleanFirst);
        evidence.append(foreign,foreignEpisode,foreignFirst);
        var gapLegacy=command(3,false);
        var terminalLegacy=command(3,false);
        // Recreate pre-V11 legacy rows only in this isolated synthetic CI fixture.
        try {
            admin.execute("alter table public.episode_evidence DISABLE TRIGGER require_next_evidence_revision");
            insertLegacy(gap,gapEpisode,gapLegacy);
            insertLegacy(terminal,terminalEpisode,terminalLegacy);
        } finally {
            admin.execute("alter table public.episode_evidence ENABLE TRIGGER require_next_evidence_revision");
        }
        RuntimeDatabaseGuard.verify(db);
        assertThrows(ApiErrors.Conflict.class,()->evidence.history(gap,gapEpisode));
        assertThrows(ApiErrors.Conflict.class,()->evidence.snapshot(gap));
        assertThrows(ApiErrors.Conflict.class,()->evidence.history(terminal,terminalEpisode));
        assertThrows(ApiErrors.Conflict.class,()->evidence.snapshot(terminal));
        assertEquals(1,evidence.history(clean,cleanEpisode).size());
        assertEquals(1,evidence.snapshot(clean).counts().getFirst().recordedCases());
        assertEquals(1,evidence.history(foreign,foreignEpisode).size());
        assertEquals(1,evidence.snapshot(foreign).counts().getFirst().recordedCases());
        assertThrows(ApiErrors.Missing.class,()->evidence.history(clean,gapEpisode));
        assertThrows(ApiErrors.Missing.class,()->evidence.history(foreign,gapEpisode));
        // Both malformed chains have a non-retracted latest revision. Neither
        // advancing them nor replaying any exact stored event may succeed.
        assertThrows(ApiErrors.Conflict.class,()->evidence.append(gap,gapEpisode,command(4,false)));
        assertThrows(ApiErrors.Conflict.class,()->evidence.append(gap,gapEpisode,gapFirst));
        assertThrows(ApiErrors.Conflict.class,()->evidence.append(gap,gapEpisode,gapLegacy));
        assertThrows(ApiErrors.Conflict.class,()->evidence.append(terminal,terminalEpisode,command(4,false)));
        assertThrows(ApiErrors.Conflict.class,()->evidence.append(terminal,terminalEpisode,terminalRetraction));
        assertThrows(ApiErrors.Conflict.class,()->evidence.append(terminal,terminalEpisode,terminalLegacy));
        assertEquals(2,storedRevisionCount(gap,gapEpisode));
        assertEquals(3,storedRevisionCount(terminal,terminalEpisode));
        // The runtime SQL boundary must reject extending the malformed chains,
        // even when the caller bypasses EvidenceService.append.
        for (var bad : List.of(gap,terminal)) {
            UUID badEpisode=bad.equals(gap)?gapEpisode:terminalEpisode;
            var failure=assertThrows(org.springframework.dao.DataIntegrityViolationException.class,
                ()->insertLegacy(bad,badEpisode,command(4,false)));
            assertEquals("23514",((java.sql.SQLException)failure.getMostSpecificCause()).getSQLState());
        }
        assertEquals(2,storedRevisionCount(gap,gapEpisode));
        assertEquals(3,storedRevisionCount(terminal,terminalEpisode));
        // A clean independent scope still permits a direct next revision.
        Scope direct=new Scope(tenant,UUID.randomUUID(),"synthetic-actor");
        UUID directEpisode=UUID.randomUUID();
        evidence.append(direct,directEpisode,command(1,false));
        var directRetraction=command(2,true);
        insertLegacy(direct,directEpisode,directRetraction);
        assertEquals(2,storedRevisionCount(direct,directEpisode));
        assertEquals(directRetraction,evidence.history(direct,directEpisode).getLast().command());
        var terminalFailure=assertThrows(org.springframework.dao.DataIntegrityViolationException.class,
            ()->insertLegacy(direct,directEpisode,command(3,false)));
        assertEquals("23514",((java.sql.SQLException)terminalFailure.getMostSpecificCause()).getSQLState());
        assertEquals(2,storedRevisionCount(direct,directEpisode));
        // Identical replay and correction remain valid in independent scopes.
        assertEquals(cleanFirst,evidence.append(clean,cleanEpisode,cleanFirst).command());
        assertEquals(foreignFirst,evidence.append(foreign,foreignEpisode,foreignFirst).command());
        var cleanCorrection=command(2,true);
        assertEquals(cleanCorrection,evidence.append(clean,cleanEpisode,cleanCorrection).command());
        assertEquals(cleanCorrection,evidence.append(clean,cleanEpisode,cleanCorrection).command());
        assertEquals(2,storedRevisionCount(clean,cleanEpisode));
        assertTrue(evidence.snapshot(clean).counts().isEmpty());
        assertEquals(1,storedRevisionCount(foreign,foreignEpisode));
    }

    @Test void directEvidenceTextRejectsBlankAndOversizedUtf16() {
        assertEquals("jdbc:postgresql://localhost:5432/product_ci",migrationUrl);
        RuntimeDatabaseGuard.verify(db);
        int[] limits={160,80,80,255};
        String supplementary=Character.toString(0x1F600);
        for(int field=0;field<limits.length;field++) {
            Scope s=new Scope(UUID.randomUUID(),UUID.randomUUID(),"synthetic-actor");
            UUID episode=UUID.randomUUID();
            evidence.append(s,episode,command(1,false));
            int limit=limits[field];
            String boundary=supplementary.repeat(limit/2)+(limit%2==0?"":"A");
            for(String invalid:List.of("", " ", "\t\u2003", boundary+"A")) {
                String[] fields={"urn:synthetic:codes","1","A","synthetic-actor"};
                fields[field]=invalid;
                var failure=assertThrows(org.springframework.dao.DataIntegrityViolationException.class,
                    ()->insertRawEvidenceText(s,episode,fields));
                assertEquals("23514",((java.sql.SQLException)failure.getMostSpecificCause()).getSQLState());
                assertEquals(1,storedRevisionCount(s,episode));
            }
            String[] fields={"urn:synthetic:codes","1","A","synthetic-actor"};
            fields[field]=boundary;
            insertRawEvidenceText(s,episode,fields);
            var stored=evidence.history(s,episode).getLast();
            assertEquals(List.of(fields),List.of(stored.command().codeSystem(),
                stored.command().codeVersion(),stored.command().diseaseCode(),stored.actor()));
            assertEquals(2,storedRevisionCount(s,episode));
        }
    }

    private void insertRawEvidenceText(Scope s,UUID episode,String[] fields) {
        new TransactionTemplate(transactions).executeWithoutResult(status->{
            DatabaseScope.bind(db,s);
            assertEquals(1,db.update("insert into episode_evidence(tenant_id,facility_id,episode_id,revision,event_id,code_system,code_version,disease_code,recorded_classification,evidence_ref,retracted,actor) values (?,?,?,?,?,?,?,?,?,?,?,?)",
                s.tenantId(),s.facilityId(),episode,2,UUID.randomUUID(),fields[0],fields[1],fields[2],
                "CONFIRMED",UUID.randomUUID(),false,fields[3]));
        });
    }

    @Test void directIdentitySqlEnforcesTenantIsolationAndClearsScope() throws Exception {
        assertEquals("jdbc:postgresql://localhost:5432/product_ci", migrationUrl);
        RuntimeDatabaseGuard.verify(db);
        UUID tenantA=UUID.randomUUID(), tenantB=UUID.randomUUID();
        UUID facility=UUID.randomUUID(), otherFacility=UUID.randomUUID();
        try (var connection=db.getDataSource().getConnection()) {
            connection.setAutoCommit(false);
            try {
                try (var statement=connection.createStatement();
                     var result=statement.executeQuery("select current_database(), session_user")) {
                    assertTrue(result.next());
                    assertEquals("product_ci",result.getString(1));
                    assertEquals("medisentria_runtime",result.getString(2));
                }
                assertEquals(List.of(),visibleIdentityTenants(connection));
                bindIdentitySqlScope(connection,tenantA,facility);
                assertEquals(1,insertIdentityFixture(connection,tenantA));
                assertEquals(List.of(tenantA),visibleIdentityTenants(connection));
                connection.commit();
                assertEquals(List.of(),visibleIdentityTenants(connection));

                bindIdentitySqlScope(connection,tenantB,facility);
                assertEquals(List.of(),visibleIdentityTenants(connection));
                assertEquals(1,insertIdentityFixture(connection,tenantB));
                assertEquals(List.of(tenantB),visibleIdentityTenants(connection));
                connection.commit();
                assertEquals(List.of(),visibleIdentityTenants(connection));

                // Foundation identity records are tenant-wide, not facility-wide.
                bindIdentitySqlScope(connection,tenantA,otherFacility);
                assertEquals(List.of(tenantA),visibleIdentityTenants(connection));
                var crossTenant=assertThrows(java.sql.SQLException.class,
                    ()->insertIdentityFixture(connection,tenantB));
                assertEquals("42501",crossTenant.getSQLState());
                connection.rollback();
                assertEquals(List.of(),visibleIdentityTenants(connection));

                var unscoped=assertThrows(java.sql.SQLException.class,
                    ()->insertIdentityFixture(connection,tenantA));
                assertEquals("42501",unscoped.getSQLState());
                connection.rollback();
                assertEquals(List.of(),visibleIdentityTenants(connection));

                // Verify neither rejected write created a row in its target tenant.
                bindIdentitySqlScope(connection,tenantA,facility);
                assertEquals(List.of(tenantA),visibleIdentityTenants(connection));
                connection.rollback();
                bindIdentitySqlScope(connection,tenantB,facility);
                assertEquals(List.of(tenantB),visibleIdentityTenants(connection));
                connection.rollback();
                assertEquals(List.of(),visibleIdentityTenants(connection));
            } finally {
                connection.rollback();
                connection.setAutoCommit(true);
            }
        }
    }

    @Test void directAuditSqlEnforcesTenantIsolationAndRollback() throws Exception {
        assertEquals("jdbc:postgresql://localhost:5432/product_ci", migrationUrl);
        RuntimeDatabaseGuard.verify(db);
        UUID tenantA=UUID.randomUUID(), tenantB=UUID.randomUUID();
        UUID facility=UUID.randomUUID(), otherFacility=UUID.randomUUID();
        try (var connection=db.getDataSource().getConnection()) {
            connection.setAutoCommit(false);
            try {
                try (var statement=connection.createStatement();
                     var result=statement.executeQuery("select current_database(), session_user")) {
                    assertTrue(result.next());
                    assertEquals("product_ci",result.getString(1));
                    assertEquals("medisentria_runtime",result.getString(2));
                }
                assertEquals(List.of(),visibleAuditTenants(connection));
                // All audit fixtures stay in this transaction and are rolled back.
                bindIdentitySqlScope(connection,tenantA,facility);
                assertEquals(1,insertAuditScopeFixture(connection,tenantA,1));
                assertEquals(List.of(tenantA),visibleAuditTenants(connection));
                bindIdentitySqlScope(connection,tenantB,facility);
                assertEquals(List.of(),visibleAuditTenants(connection));
                assertEquals(1,insertAuditScopeFixture(connection,tenantB,1));
                assertEquals(List.of(tenantB),visibleAuditTenants(connection));

                bindIdentitySqlScope(connection,tenantA,otherFacility);
                assertEquals(List.of(tenantA),visibleAuditTenants(connection));
                var beforeDeniedWrite=connection.setSavepoint();
                var denied=assertThrows(java.sql.SQLException.class,
                    ()->insertAuditScopeFixture(connection,tenantB,2));
                assertEquals("42501",denied.getSQLState());
                connection.rollback(beforeDeniedWrite);
                connection.releaseSavepoint(beforeDeniedWrite);
                assertEquals(List.of(tenantA),visibleAuditTenants(connection));
                bindIdentitySqlScope(connection,tenantB,facility);
                assertEquals(List.of(tenantB),visibleAuditTenants(connection));
                connection.rollback();

                assertEquals(List.of(),visibleAuditTenants(connection));
                var unscoped=assertThrows(java.sql.SQLException.class,
                    ()->insertAuditScopeFixture(connection,tenantA,1));
                assertEquals("42501",unscoped.getSQLState());
                connection.rollback();
                bindIdentitySqlScope(connection,tenantA,facility);
                assertEquals(List.of(),visibleAuditTenants(connection));
                bindIdentitySqlScope(connection,tenantB,facility);
                assertEquals(List.of(),visibleAuditTenants(connection));
            } finally {
                connection.rollback();
                connection.setAutoCommit(true);
            }
        }
    }

    private static int insertAuditScopeFixture(java.sql.Connection connection,UUID tenant,long seq)
            throws java.sql.SQLException {
        // Placeholder hashes exercise only RLS, not audit-chain validity; never commit these rows.
        try (var statement=connection.prepareStatement(
                "insert into public.audit_event(tenant_id,seq,actor,action,resource_type,resource_ref,"
                +"purpose,decision,reason_code,correlation_id,occurred_at,prev_hash,hash) "
                +"values (?,?,'synthetic-actor','READ','synthetic','synthetic-ref',"
                +"'synthetic','ALLOW','SYNTHETIC',?,now(),?,?)")) {
            statement.setObject(1,tenant);
            statement.setLong(2,seq);
            statement.setString(3,"synthetic-"+UUID.randomUUID());
            statement.setString(4,"0".repeat(64));
            statement.setString(5,"1".repeat(64));
            return statement.executeUpdate();
        }
    }

    private static List<UUID> visibleAuditTenants(java.sql.Connection connection) throws java.sql.SQLException {
        try (var statement=connection.createStatement();
             var result=statement.executeQuery("select tenant_id from public.audit_event")) {
            var tenants=new java.util.ArrayList<UUID>();
            while (result.next()) tenants.add(result.getObject(1,UUID.class));
            return tenants;
        }
    }

    @Test void directAccessGrantSqlEnforcesTenantAndParentIsolation() throws Exception {
        assertEquals("jdbc:postgresql://localhost:5432/product_ci", migrationUrl);
        RuntimeDatabaseGuard.verify(db);
        UUID a=UUID.randomUUID(), b=UUID.randomUUID(), facility=UUID.randomUUID();
        UUID shared=UUID.randomUUID(), onlyA=UUID.randomUUID();
        try (var connection=db.getDataSource().getConnection()) {
            connection.setAutoCommit(false);
            try {
                try (var statement=connection.createStatement();
                     var result=statement.executeQuery("select current_database(), session_user")) {
                    assertTrue(result.next());
                    assertEquals("product_ci",result.getString(1));
                    assertEquals("medisentria_runtime",result.getString(2));
                }
                assertGrantVisibility(connection,0,0);
                bindIdentitySqlScope(connection,a,facility);
                assertEquals(1,insertGrantScopeFixture(connection,a,shared));
                assertEquals(1,insertGrantScopeFixture(connection,a,onlyA));
                assertEquals(1,insertGrantEventScopeFixture(connection,a,shared));
                assertGrantVisibility(connection,2,1);
                bindIdentitySqlScope(connection,b,facility);
                assertGrantVisibility(connection,0,0);
                // Equal grant IDs are legal across tenants; the composite FK must not
                // resolve a parent belonging solely to another tenant.
                assertEquals(1,insertGrantScopeFixture(connection,b,shared));
                assertEquals(1,insertGrantEventScopeFixture(connection,b,shared));
                assertGrantVisibility(connection,1,1);
                var foreignParent=connection.setSavepoint();
                assertEquals("23503",assertThrows(java.sql.SQLException.class,
                    ()->insertGrantEventScopeFixture(connection,b,onlyA)).getSQLState());
                connection.rollback(foreignParent);
                connection.releaseSavepoint(foreignParent);
                var foreignGrant=connection.setSavepoint();
                assertEquals("42501",assertThrows(java.sql.SQLException.class,
                    ()->insertGrantScopeFixture(connection,a,UUID.randomUUID())).getSQLState());
                connection.rollback(foreignGrant);
                connection.releaseSavepoint(foreignGrant);
                var foreignEvent=connection.setSavepoint();
                assertEquals("42501",assertThrows(java.sql.SQLException.class,
                    ()->insertGrantEventScopeFixture(connection,a,onlyA)).getSQLState());
                connection.rollback(foreignEvent);
                connection.releaseSavepoint(foreignEvent);
                assertGrantVisibility(connection,1,1);
                bindIdentitySqlScope(connection,a,UUID.randomUUID());
                assertGrantVisibility(connection,2,1);
                connection.rollback();
                assertGrantVisibility(connection,0,0);
                var unscopedGrant=connection.setSavepoint();
                assertEquals("42501",assertThrows(java.sql.SQLException.class,
                    ()->insertGrantScopeFixture(connection,a,shared)).getSQLState());
                connection.rollback(unscopedGrant);
                connection.releaseSavepoint(unscopedGrant);
                var unscopedEvent=connection.setSavepoint();
                assertEquals("42501",assertThrows(java.sql.SQLException.class,
                    ()->insertGrantEventScopeFixture(connection,a,shared)).getSQLState());
                connection.rollback(unscopedEvent);
                connection.releaseSavepoint(unscopedEvent);
                bindIdentitySqlScope(connection,a,facility);
                assertGrantVisibility(connection,0,0);
                bindIdentitySqlScope(connection,b,facility);
                assertGrantVisibility(connection,0,0);
            } finally {
                connection.rollback();
                connection.setAutoCommit(true);
            }
        }
    }

    private static int insertGrantScopeFixture(java.sql.Connection connection,UUID tenant,UUID grant)
            throws java.sql.SQLException {
        try (var statement=connection.prepareStatement(
                "insert into public.access_grant(tenant_id,grant_id,subject,role,resource_scope,purpose,"
                +"valid_from,valid_to,requested_by) values (?,?,'synthetic-subject','synthetic-role',"
                +"'synthetic-scope','synthetic-purpose',now(),now()+interval '1 hour','synthetic-requester')")) {
            statement.setObject(1,tenant);
            statement.setObject(2,grant);
            return statement.executeUpdate();
        }
    }

    private static int insertGrantEventScopeFixture(java.sql.Connection connection,UUID tenant,UUID grant)
            throws java.sql.SQLException {
        try (var statement=connection.prepareStatement(
                "insert into public.access_grant_event(tenant_id,grant_id,state,actor) "
                +"values (?,?,'APPROVED','synthetic-reviewer')")) {
            statement.setObject(1,tenant);
            statement.setObject(2,grant);
            return statement.executeUpdate();
        }
    }

    private static void assertGrantVisibility(java.sql.Connection connection,int grants,int events)
            throws java.sql.SQLException {
        // Deliberately no WHERE predicates: the runtime database policy must enforce scope.
        try (var statement=connection.createStatement();
             var result=statement.executeQuery(
                 "select (select count(*) from public.access_grant),"
                 +"(select count(*) from public.access_grant_event)")) {
            assertTrue(result.next());
            assertEquals(grants,result.getInt(1));
            assertEquals(events,result.getInt(2));
        }
    }

    @Test void directGeographySqlEnforcesTenantAndVersionIsolation() throws Exception {
        assertEquals("jdbc:postgresql://localhost:5432/product_ci", migrationUrl);
        RuntimeDatabaseGuard.verify(db);
        UUID a=UUID.randomUUID(), b=UUID.randomUUID(), facility=UUID.randomUUID();
        UUID shared=UUID.randomUUID(), onlyA=UUID.randomUUID();
        String versionSql="insert into public.geography_version(tenant_id,version_id,country_code,"
            +"authority_ref,effective_from,source_hash,imported_by) "
            +"values (?,?,'CM','synthetic-authority',current_date,repeat('0',64),'synthetic-importer')";
        String unitSql="insert into public.geography_unit(tenant_id,version_id,code,level,name,valid_from) "
            +"values (?,?,'SYNTHETIC','REGION','Synthetic region',current_date)";
        String eventSql="insert into public.geography_event(tenant_id,version_id,state,actor,approval_ref) "
            +"values (?,?,'PUBLISHED','synthetic-reviewer','synthetic-approval')";
        try (var connection=db.getDataSource().getConnection()) {
            connection.setAutoCommit(false);
            try {
                try (var statement=connection.createStatement();
                     var result=statement.executeQuery("select current_database(), session_user")) {
                    assertTrue(result.next());
                    assertEquals("product_ci",result.getString(1));
                    assertEquals("medisentria_runtime",result.getString(2));
                }
                assertGeographyVisibility(connection,0,0,0);
                bindIdentitySqlScope(connection,a,facility);
                for (String sql : List.of(versionSql,unitSql,eventSql)) {
                    assertEquals(1,insertGeographyScopeFixture(connection,sql,a,shared));
                    assertEquals(1,insertGeographyScopeFixture(connection,sql,a,onlyA));
                }
                assertGeographyVisibility(connection,2,2,2);
                bindIdentitySqlScope(connection,b,facility);
                assertGeographyVisibility(connection,0,0,0);
                for (String sql : List.of(versionSql,unitSql,eventSql)) {
                    assertEquals(1,insertGeographyScopeFixture(connection,sql,b,shared));
                }
                assertGeographyVisibility(connection,1,1,1);
                for (String sql : List.of(unitSql,eventSql)) {
                    assertGeographyInsertDenied(connection,sql,b,onlyA,"23503");
                }
                assertGeographyInsertDenied(connection,versionSql,a,UUID.randomUUID(),"42501");
                for (String sql : List.of(unitSql,eventSql)) {
                    assertGeographyInsertDenied(connection,sql,a,onlyA,"42501");
                }
                assertGeographyVisibility(connection,1,1,1);
                bindIdentitySqlScope(connection,a,UUID.randomUUID());
                assertGeographyVisibility(connection,2,2,2);
                connection.rollback();
                assertGeographyVisibility(connection,0,0,0);
                for (String sql : List.of(versionSql,unitSql,eventSql)) {
                    assertGeographyInsertDenied(connection,sql,a,shared,"42501");
                }
                bindIdentitySqlScope(connection,a,facility);
                assertGeographyVisibility(connection,0,0,0);
                bindIdentitySqlScope(connection,b,facility);
                assertGeographyVisibility(connection,0,0,0);
            } finally {
                connection.rollback();
                connection.setAutoCommit(true);
            }
        }
    }

    private static int insertGeographyScopeFixture(java.sql.Connection connection,String sql,
            UUID tenant,UUID version) throws java.sql.SQLException {
        try (var statement=connection.prepareStatement(sql)) {
            statement.setObject(1,tenant);
            statement.setObject(2,version);
            return statement.executeUpdate();
        }
    }

    private static void assertGeographyInsertDenied(java.sql.Connection connection,String sql,
            UUID tenant,UUID version,String expectedState) throws java.sql.SQLException {
        var savepoint=connection.setSavepoint();
        try {
            assertEquals(expectedState,assertThrows(java.sql.SQLException.class,
                ()->insertGeographyScopeFixture(connection,sql,tenant,version)).getSQLState());
        } finally {
            connection.rollback(savepoint);
            connection.releaseSavepoint(savepoint);
        }
    }

    private static void assertGeographyVisibility(java.sql.Connection connection,int versions,int units,int events)
            throws java.sql.SQLException {
        // No application tenant predicates: PostgreSQL must filter every table.
        try (var statement=connection.createStatement();
             var result=statement.executeQuery("select (select count(*) from public.geography_version),"
                 +"(select count(*) from public.geography_unit),(select count(*) from public.geography_event)")) {
            assertTrue(result.next());
            assertEquals(versions,result.getInt(1));
            assertEquals(units,result.getInt(2));
            assertEquals(events,result.getInt(3));
        }
    }

    @Test void directFacilitySqlEnforcesTenantAndRevisionIsolation() throws Exception {
        assertEquals("jdbc:postgresql://localhost:5432/product_ci", migrationUrl);
        RuntimeDatabaseGuard.verify(db);
        UUID a=UUID.randomUUID(), b=UUID.randomUUID(), facility=UUID.randomUUID();
        UUID shared=UUID.randomUUID(), onlyA=UUID.randomUUID();
        String submissionSql="insert into public.facility_submission(tenant_id,facility_ref,revision,"
            +"official_code,authority_ref,registry_basis,licence_ref,licence_expiry,geography_code,"
            +"representative_ref,submitted_by) values (?,?,?,'SYNTHETIC','synthetic-authority',"
            +"'SYNTHETIC','synthetic-licence',current_date+1,'SYNTHETIC','synthetic-rep','synthetic-actor')";
        String eventSql="insert into public.facility_event(tenant_id,facility_ref,revision,state,actor) "
            +"values (?,?,?,'SUBMITTED','synthetic-actor')";
        try (var connection=db.getDataSource().getConnection()) {
            connection.setAutoCommit(false);
            try {
                try (var statement=connection.createStatement();
                     var result=statement.executeQuery("select current_database(), session_user")) {
                    assertTrue(result.next());
                    assertEquals("product_ci",result.getString(1));
                    assertEquals("medisentria_runtime",result.getString(2));
                }
                assertFacilityVisibility(connection,0,0);
                bindIdentitySqlScope(connection,a,facility);
                for (String sql : List.of(submissionSql,eventSql)) {
                    assertEquals(1,insertFacilityScopeFixture(connection,sql,a,shared,1));
                    assertEquals(1,insertFacilityScopeFixture(connection,sql,a,shared,2));
                    assertEquals(1,insertFacilityScopeFixture(connection,sql,a,onlyA,1));
                }
                assertFacilityVisibility(connection,3,3);
                bindIdentitySqlScope(connection,b,facility);
                assertFacilityVisibility(connection,0,0);
                for (String sql : List.of(submissionSql,eventSql)) {
                    assertEquals(1,insertFacilityScopeFixture(connection,sql,b,shared,1));
                }
                assertFacilityVisibility(connection,1,1);
                // A's exclusive facility and A's second revision must not satisfy B's foreign key.
                assertFacilityInsertDenied(connection,eventSql,b,onlyA,1,"23503");
                assertFacilityInsertDenied(connection,eventSql,b,shared,2,"23503");
                assertFacilityInsertDenied(connection,eventSql,b,shared,3,"23503");
                assertFacilityInsertDenied(connection,submissionSql,a,UUID.randomUUID(),1,"42501");
                assertFacilityInsertDenied(connection,eventSql,a,onlyA,1,"42501");
                assertFacilityVisibility(connection,1,1);
                bindIdentitySqlScope(connection,a,UUID.randomUUID());
                assertFacilityVisibility(connection,3,3);
                connection.rollback();
                assertFacilityVisibility(connection,0,0);
                for (String sql : List.of(submissionSql,eventSql)) {
                    assertFacilityInsertDenied(connection,sql,a,shared,1,"42501");
                }
                bindIdentitySqlScope(connection,a,facility);
                assertFacilityVisibility(connection,0,0);
                bindIdentitySqlScope(connection,b,facility);
                assertFacilityVisibility(connection,0,0);
            } finally {
                connection.rollback();
                connection.setAutoCommit(true);
            }
        }
    }

    private static int insertFacilityScopeFixture(java.sql.Connection connection,String sql,
            UUID tenant,UUID facility,int revision) throws java.sql.SQLException {
        try (var statement=connection.prepareStatement(sql)) {
            statement.setObject(1,tenant);
            statement.setObject(2,facility);
            statement.setInt(3,revision);
            return statement.executeUpdate();
        }
    }

    private static void assertFacilityInsertDenied(java.sql.Connection connection,String sql,
            UUID tenant,UUID facility,int revision,String expectedState) throws java.sql.SQLException {
        var savepoint=connection.setSavepoint();
        try {
            assertEquals(expectedState,assertThrows(java.sql.SQLException.class,
                ()->insertFacilityScopeFixture(connection,sql,tenant,facility,revision)).getSQLState());
        } finally {
            connection.rollback(savepoint);
            connection.releaseSavepoint(savepoint);
        }
    }

    private static void assertFacilityVisibility(java.sql.Connection connection,int submissions,int events)
            throws java.sql.SQLException {
        // No application tenant predicates: PostgreSQL must filter both tables.
        try (var statement=connection.createStatement();
             var result=statement.executeQuery("select (select count(*) from public.facility_submission),"
                 +"(select count(*) from public.facility_event)")) {
            assertTrue(result.next());
            assertEquals(submissions,result.getInt(1));
            assertEquals(events,result.getInt(2));
        }
    }

    // Product-local database proof only; no shared terminology engine or code-set changes.
    @Test void directTerminologySqlEnforcesTenantAndReleaseIsolation() throws Exception {
        assertEquals("jdbc:postgresql://localhost:5432/product_ci", migrationUrl);
        RuntimeDatabaseGuard.verify(db);
        UUID a=UUID.randomUUID(), b=UUID.randomUUID(), facility=UUID.randomUUID();
        UUID shared=UUID.randomUUID(), onlyA=UUID.randomUUID();
        String releaseSql="insert into public.terminology_release(tenant_id,release_id,system_uri,version,"
            +"edition,source_licence,content_sha256,imported_by) "
            +"select t,r,'urn:synthetic:local',r::text,'synthetic','synthetic',repeat('0',64),'synthetic-importer' "
            +"from (values (?::uuid,?::uuid)) as fixture(t,r)";
        String codeSql="insert into public.terminology_code(tenant_id,release_id,code,language,display) "
            +"values (?,?,'SYNTHETIC','en','Synthetic code')";
        String mappingSql="insert into public.terminology_mapping(tenant_id,release_id,from_code,to_system,to_code,evidence_ref) "
            +"values (?,?,'SYNTHETIC','urn:synthetic:target','TARGET','synthetic-evidence')";
        String activeSql="insert into public.terminology_active(tenant_id,release_id,system_uri,action,"
            +"approval_ref,content_sha256,actor) values (?,?,'urn:synthetic:local','PUBLISH',"
            +"'synthetic-approval',repeat('0',64),'synthetic-reviewer')";
        var inserts=List.of(releaseSql,codeSql,mappingSql,activeSql);
        try (var connection=db.getDataSource().getConnection()) {
            connection.setAutoCommit(false);
            try {
                try (var statement=connection.createStatement();
                     var result=statement.executeQuery("select current_database(), session_user")) {
                    assertTrue(result.next());
                    assertEquals("product_ci",result.getString(1));
                    assertEquals("medisentria_runtime",result.getString(2));
                }
                assertTerminologyVisibility(connection,a,java.util.Set.of());
                bindIdentitySqlScope(connection,a,facility);
                for (String sql : inserts) {
                    assertEquals(1,insertTerminologyScopeFixture(connection,sql,a,shared));
                    assertEquals(1,insertTerminologyScopeFixture(connection,sql,a,onlyA));
                }
                assertTerminologyVisibility(connection,a,java.util.Set.of(shared,onlyA));
                bindIdentitySqlScope(connection,b,facility);
                assertTerminologyVisibility(connection,b,java.util.Set.of());
                for (String sql : inserts) {
                    assertEquals(1,insertTerminologyScopeFixture(connection,sql,b,shared));
                }
                assertTerminologyVisibility(connection,b,java.util.Set.of(shared));
                // A's release must not satisfy a child reference in B.
                for (String sql : List.of(codeSql,mappingSql,activeSql)) {
                    assertTerminologyInsertDenied(connection,sql,b,onlyA,"23503");
                    assertTerminologyInsertDenied(connection,sql,a,onlyA,"42501");
                }
                assertTerminologyInsertDenied(connection,releaseSql,a,UUID.randomUUID(),"42501");
                assertTerminologyVisibility(connection,b,java.util.Set.of(shared));
                bindIdentitySqlScope(connection,a,UUID.randomUUID());
                assertTerminologyVisibility(connection,a,java.util.Set.of(shared,onlyA));
                connection.rollback();
                assertTerminologyVisibility(connection,a,java.util.Set.of());
                for (String sql : inserts) {
                    assertTerminologyInsertDenied(connection,sql,a,shared,"42501");
                }
                bindIdentitySqlScope(connection,a,facility);
                assertTerminologyVisibility(connection,a,java.util.Set.of());
                bindIdentitySqlScope(connection,b,facility);
                assertTerminologyVisibility(connection,b,java.util.Set.of());
            } finally {
                connection.rollback();
                connection.setAutoCommit(true);
            }
        }
    }

    private static int insertTerminologyScopeFixture(java.sql.Connection connection,String sql,
            UUID tenant,UUID release) throws java.sql.SQLException {
        try (var statement=connection.prepareStatement(sql)) {
            statement.setObject(1,tenant);
            statement.setObject(2,release);
            return statement.executeUpdate();
        }
    }

    private static void assertTerminologyInsertDenied(java.sql.Connection connection,String sql,
            UUID tenant,UUID release,String expectedState) throws java.sql.SQLException {
        var savepoint=connection.setSavepoint();
        try {
            assertEquals(expectedState,assertThrows(java.sql.SQLException.class,
                ()->insertTerminologyScopeFixture(connection,sql,tenant,release)).getSQLState());
        } finally {
            connection.rollback(savepoint);
            connection.releaseSavepoint(savepoint);
        }
    }

    private static void assertTerminologyVisibility(java.sql.Connection connection,UUID tenant,
            java.util.Set<UUID> expected) throws java.sql.SQLException {
        // Fixed table names only. No query-level scope filter; verify actual row identities.
        for (String table : List.of("terminology_release","terminology_code","terminology_mapping","terminology_active")) {
            var visible=new java.util.HashSet<UUID>();
            try (var statement=connection.createStatement();
                 var result=statement.executeQuery("select tenant_id,release_id from public."+table)) {
                while (result.next()) {
                    assertEquals(tenant,result.getObject(1,UUID.class),table);
                    assertTrue(visible.add(result.getObject(2,UUID.class)),table);
                }
            }
            assertEquals(expected,visible,table);
        }
    }

    @Test void directEvidenceSqlEnforcesTenantAndFacilityIsolation() throws Exception {
        assertEquals("jdbc:postgresql://localhost:5432/product_ci", migrationUrl);
        RuntimeDatabaseGuard.verify(db);
        UUID tenantA=UUID.randomUUID(), tenantB=UUID.randomUUID();
        UUID facilityA=UUID.randomUUID(), facilityB=UUID.randomUUID();
        UUID sharedEpisode=UUID.randomUUID(), exclusiveEpisode=UUID.randomUUID(), sharedEvent=UUID.randomUUID();
        try (var connection=db.getDataSource().getConnection()) {
            connection.setAutoCommit(false);
            try {
                try (var statement=connection.createStatement();
                     var result=statement.executeQuery("select current_database(), session_user")) {
                    assertTrue(result.next());
                    assertEquals("product_ci",result.getString(1));
                    assertEquals("medisentria_runtime",result.getString(2));
                }
                assertEvidenceSqlVisibility(connection,java.util.Set.of(),java.util.Set.of());
                // Reuse identifiers across distinct tenant/facility pairs, and verify returned identities.
                for (var scope : List.of(List.of(tenantA,facilityA),List.of(tenantA,facilityB),List.of(tenantB,facilityA))) {
                    UUID tenant=scope.get(0), facility=scope.get(1);
                    bindIdentitySqlScope(connection,tenant,facility);
                    assertEvidenceSqlVisibility(connection,java.util.Set.of(),java.util.Set.of());
                    assertEquals(1,insertEpisodeScopeFixture(connection,tenant,facility,sharedEpisode));
                    assertEquals(1,insertEvidenceScopeFixture(connection,tenant,facility,sharedEpisode,sharedEvent));
                    assertEvidenceSqlVisibility(connection,
                        java.util.Set.of(List.of(tenant,facility,sharedEpisode)),
                        java.util.Set.of(List.of(tenant,facility,sharedEpisode,sharedEvent)));
                }
                bindIdentitySqlScope(connection,tenantA,facilityA);
                assertEquals(1,insertEpisodeScopeFixture(connection,tenantA,facilityA,exclusiveEpisode));
                assertEvidenceSqlVisibility(connection,
                    java.util.Set.of(List.of(tenantA,facilityA,sharedEpisode),List.of(tenantA,facilityA,exclusiveEpisode)),
                    java.util.Set.of(List.of(tenantA,facilityA,sharedEpisode,sharedEvent)));
                // The same tenant in another facility must not access the exclusive parent.
                bindIdentitySqlScope(connection,tenantA,facilityB);
                var before=connection.setSavepoint();
                assertEquals("23503",assertThrows(java.sql.SQLException.class,()->
                    insertEvidenceScopeFixture(connection,tenantA,facilityB,exclusiveEpisode,UUID.randomUUID())).getSQLState());
                connection.rollback(before);
                connection.releaseSavepoint(before);
                // A different tenant at the same facility cannot reference the exclusive parent either.
                bindIdentitySqlScope(connection,tenantB,facilityA);
                before=connection.setSavepoint();
                assertEquals("23503",assertThrows(java.sql.SQLException.class,()->
                    insertEvidenceScopeFixture(connection,tenantB,facilityA,exclusiveEpisode,UUID.randomUUID())).getSQLState());
                connection.rollback(before);
                connection.releaseSavepoint(before);
                for (var foreign : List.of(List.of(tenantA,facilityA),List.of(tenantB,facilityB))) {
                    before=connection.setSavepoint();
                    assertEquals("42501",assertThrows(java.sql.SQLException.class,()->
                        insertEpisodeScopeFixture(connection,foreign.get(0),foreign.get(1),UUID.randomUUID())).getSQLState());
                    connection.rollback(before);
                    connection.releaseSavepoint(before);
                    before=connection.setSavepoint();
                    // V11 checks the RLS-filtered parent before the insert policy is evaluated.
                    assertEquals("23503",assertThrows(java.sql.SQLException.class,()->
                        insertEvidenceScopeFixture(connection,foreign.get(0),foreign.get(1),sharedEpisode,UUID.randomUUID())).getSQLState());
                    connection.rollback(before);
                    connection.releaseSavepoint(before);
                }
                assertEvidenceSqlVisibility(connection,
                    java.util.Set.of(List.of(tenantB,facilityA,sharedEpisode)),
                    java.util.Set.of(List.of(tenantB,facilityA,sharedEpisode,sharedEvent)));
                // Either missing scope dimension must deny access, even with fixtures present.
                try (var statement=connection.createStatement()) {
                    statement.execute("select set_config('medisentria.facility_id','',true)");
                }
                assertEvidenceSqlVisibility(connection,java.util.Set.of(),java.util.Set.of());
                bindIdentitySqlScope(connection,tenantB,facilityA);
                try (var statement=connection.createStatement()) {
                    statement.execute("select set_config('medisentria.tenant_id','',true)");
                }
                assertEvidenceSqlVisibility(connection,java.util.Set.of(),java.util.Set.of());
                before=connection.setSavepoint();
                assertEquals("42501",assertThrows(java.sql.SQLException.class,()->
                    insertEpisodeScopeFixture(connection,tenantB,facilityA,UUID.randomUUID())).getSQLState());
                connection.rollback(before);
                connection.releaseSavepoint(before);
                connection.rollback();
                assertEvidenceSqlVisibility(connection,java.util.Set.of(),java.util.Set.of());
                for (var scope : List.of(List.of(tenantA,facilityA),List.of(tenantA,facilityB),List.of(tenantB,facilityA))) {
                    bindIdentitySqlScope(connection,scope.get(0),scope.get(1));
                    assertEvidenceSqlVisibility(connection,java.util.Set.of(),java.util.Set.of());
                }
            } finally {
                connection.rollback();
                connection.setAutoCommit(true);
            }
        }
    }

    private static int insertEpisodeScopeFixture(java.sql.Connection connection,UUID tenant,UUID facility,UUID episode)
            throws java.sql.SQLException {
        try (var statement=connection.prepareStatement(
                "insert into public.episode(tenant_id,facility_id,episode_id) values (?,?,?)")) {
            statement.setObject(1,tenant); statement.setObject(2,facility); statement.setObject(3,episode);
            return statement.executeUpdate();
        }
    }

    private static int insertEvidenceScopeFixture(java.sql.Connection connection,UUID tenant,UUID facility,UUID episode,UUID event)
            throws java.sql.SQLException {
        try (var statement=connection.prepareStatement(
                "insert into public.episode_evidence(tenant_id,facility_id,episode_id,revision,event_id,code_system,code_version,disease_code,recorded_classification,evidence_ref,retracted,actor) values (?,?,?,1,?,'urn:synthetic:codes','1','A','CONFIRMED',?,false,'synthetic-actor')")) {
            statement.setObject(1,tenant); statement.setObject(2,facility); statement.setObject(3,episode);
            statement.setObject(4,event); statement.setObject(5,UUID.randomUUID());
            return statement.executeUpdate();
        }
    }

    private static void assertEvidenceSqlVisibility(java.sql.Connection connection,
            java.util.Set<List<UUID>> episodes,java.util.Set<List<UUID>> events) throws java.sql.SQLException {
        // No WHERE clauses: both scope dimensions and row-lock visibility are enforced by PostgreSQL.
        for (String sql : List.of("select tenant_id,facility_id,episode_id from public.episode",
                "select tenant_id,facility_id,episode_id from public.episode for update")) {
            try (var statement=connection.createStatement(); var rows=statement.executeQuery(sql)) {
                var actual=new java.util.HashSet<List<UUID>>();
                while (rows.next()) assertTrue(actual.add(List.of(rows.getObject(1,UUID.class),
                    rows.getObject(2,UUID.class),rows.getObject(3,UUID.class))));
                assertEquals(episodes,actual);
            }
        }
        try (var statement=connection.createStatement();
             var rows=statement.executeQuery("select tenant_id,facility_id,episode_id,event_id from public.episode_evidence")) {
            var actual=new java.util.HashSet<List<UUID>>();
            while (rows.next()) assertTrue(actual.add(List.of(rows.getObject(1,UUID.class),
                rows.getObject(2,UUID.class),rows.getObject(3,UUID.class),rows.getObject(4,UUID.class))));
            assertEquals(events,actual);
        }
    }

    private static void bindIdentitySqlScope(java.sql.Connection connection,UUID tenant,UUID facility)
            throws java.sql.SQLException {
        try (var statement=connection.prepareStatement(
                "select set_config('medisentria.tenant_id',?,true),set_config('medisentria.facility_id',?,true)")) {
            statement.setString(1,tenant.toString());
            statement.setString(2,facility.toString());
            statement.execute();
        }
    }

    private static int insertIdentityFixture(java.sql.Connection connection,UUID tenant) throws java.sql.SQLException {
        try (var statement=connection.prepareStatement(
                "insert into public.identity_event(tenant_id,event_type,subject,actor) values (?,'INVITED',?,'synthetic-actor')")) {
            statement.setObject(1,tenant);
            statement.setString(2,"synthetic-"+UUID.randomUUID());
            return statement.executeUpdate();
        }
    }

    private static List<UUID> visibleIdentityTenants(java.sql.Connection connection) throws java.sql.SQLException {
        // Intentionally omit application WHERE predicates: PostgreSQL must filter all visible rows.
        try (var statement=connection.createStatement();
             var result=statement.executeQuery("select tenant_id from public.identity_event")) {
            var tenants=new java.util.ArrayList<UUID>();
            while (result.next()) tenants.add(result.getObject(1,UUID.class));
            return tenants;
        }
    }

    private EvidenceService.Command command(int revision,boolean retracted) {
        return new EvidenceService.Command(UUID.randomUUID(),revision,"urn:synthetic:codes","1","A","CONFIRMED",UUID.randomUUID(),retracted);
    }
    private long storedRevisionCount(Scope s,UUID episode) {
        return new TransactionTemplate(transactions).execute(status->{
            DatabaseScope.bind(db,s);
            return db.queryForObject("select count(*) from episode_evidence where tenant_id=? and facility_id=? and episode_id=?",
                Long.class,s.tenantId(),s.facilityId(),episode);
        });
    }
    private void insertLegacy(Scope s,UUID episode,EvidenceService.Command c) {
        new TransactionTemplate(transactions).executeWithoutResult(status->{
            DatabaseScope.bind(db,s);
            assertEquals(1,db.update("insert into episode_evidence(tenant_id,facility_id,episode_id,revision,event_id,code_system,code_version,disease_code,recorded_classification,evidence_ref,retracted,actor) values (?,?,?,?,?,?,?,?,?,?,?,?)",
                s.tenantId(),s.facilityId(),episode,c.revision(),c.eventId(),c.codeSystem(),c.codeVersion(),c.diseaseCode(),c.recordedClassification(),c.evidenceRef(),c.retracted(),s.actor()));
        });
    }
}

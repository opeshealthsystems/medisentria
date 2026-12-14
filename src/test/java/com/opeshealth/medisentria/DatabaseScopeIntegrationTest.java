package com.opeshealth.medisentria;

import java.sql.*;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.dao.DataAccessException;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class DatabaseScopeIntegrationTest {
    @Autowired JdbcTemplate db;
    @Autowired DataSource dataSource;
    @Autowired PlatformTransactionManager transactions;
    @Autowired EvidenceService service;
    @Value("${APP_DB_URL}") String migrationUrl;
    @Value("${TEST_MIGRATION_DB_USER}") String migrationUser;
    @Value("${TEST_MIGRATION_DB_PASSWORD}") String migrationPassword;

    private Scope scope(){ return new Scope(UUID.randomUUID(),UUID.randomUUID(),"synthetic-actor"); }
    private EvidenceService.Command command(){return new EvidenceService.Command(UUID.randomUUID(),1,"urn:synthetic:codes","1","A","SUSPECTED",UUID.randomUUID(),false);}
    private static void sql(Connection c,String statement) throws SQLException {
        try(Statement s=c.createStatement()){s.execute(statement);}
    }
    private static long count(Connection c,String table) throws SQLException {
        try(Statement s=c.createStatement();ResultSet rs=s.executeQuery("select count(*) from "+table)){rs.next();return rs.getLong(1);}
    }
    private static void bind(Connection c,Scope s) throws SQLException {
        try(PreparedStatement p=c.prepareStatement("select set_config('medisentria.tenant_id',?,true),set_config('medisentria.facility_id',?,true)")){
            p.setString(1,s.tenantId().toString());p.setString(2,s.facilityId().toString());p.execute();
        }
    }
    @Test void directSqlCannotCrossScopeAndLocalSettingsClearOnCommitAndRollback() throws Exception {
        // The real application connection is now a non-owner NOBYPASSRLS login.
        RuntimeDatabaseGuard.verify(db);
        assertEquals("medisentria_runtime",db.queryForObject("select session_user",String.class));
        {
            Scope a=scope(), b=new Scope(a.tenantId(),UUID.randomUUID(),a.actor()), c=scope();
            UUID ea=UUID.randomUUID(), eb=UUID.randomUUID(), ec=UUID.randomUUID();
            TransactionTemplate tx=new TransactionTemplate(transactions);
            // Exercise the actual service path while RLS is effective, not just a SQL fixture.
            for(var pair:java.util.Map.of(a,ea,b,eb,c,ec).entrySet()){
                tx.executeWithoutResult(status->{
                    assertEquals(pair.getValue(),service.append(pair.getKey(),pair.getValue(),command()).episodeId());
                    assertEquals(1,service.history(pair.getKey(),pair.getValue()).size());
                    assertThrows(AccessDeniedException.class,()->DatabaseScope.bind(db,scope()));
                });
            }
            try(Connection conn=dataSource.getConnection()){
                conn.setAutoCommit(false);
                try {
                    assertEquals(0,count(conn,"episode"));assertEquals(0,count(conn,"episode_evidence"));
                    bind(conn,a);
                    assertEquals(1,count(conn,"episode"));assertEquals(1,count(conn,"episode_evidence"));
                    conn.commit();
                    // Same physical connection, no scope from the preceding transaction.
                    assertEquals(0,count(conn,"episode_evidence"));
                    bind(conn,b);assertEquals(1,count(conn,"episode_evidence"));
                    try(PreparedStatement p=conn.prepareStatement("select count(*) from episode_evidence where episode_id=?")){
                        p.setObject(1,ea);try(ResultSet rs=p.executeQuery()){rs.next();assertEquals(0,rs.getLong(1));}
                    }
                    try(PreparedStatement p=conn.prepareStatement("insert into episode(tenant_id,facility_id,episode_id) values(?,?,?)")){
                        p.setObject(1,c.tenantId());p.setObject(2,c.facilityId());p.setObject(3,UUID.randomUUID());
                        SQLException ex=assertThrows(SQLException.class,p::executeUpdate);assertEquals("42501",ex.getSQLState());
                    }
                    conn.rollback();
                    assertEquals(0,count(conn,"episode"));assertEquals(0,count(conn,"episode_evidence"));
                    bind(conn,c);assertEquals(1,count(conn,"episode_evidence"));
                    conn.rollback();
                } finally {conn.rollback();conn.setAutoCommit(true);}
            }
        }
    }

    @Test void runtimeRoleCannotDisableRlsOrModifyMigrationHistory(){
        assertThrows(DataAccessException.class,()->db.execute("alter table public.episode disable row level security"));
        assertThrows(DataAccessException.class,()->db.execute("delete from public.flyway_schema_history"));
        assertThrows(DataAccessException.class,()->db.execute("truncate public.episode_evidence"));
        assertThrows(DataAccessException.class,()->db.execute("create table public.forbidden_runtime_ddl(id int)"));
    }

    // Preserve the previous privileged immutability-trigger proof separately from the
    // stronger runtime-role privilege denial. Synthetic migration connection only.
    @Test void immutableEvidenceTriggerStillRejectsMigrationOwnerMutation(){
        Scope scope=scope(); UUID episode=UUID.randomUUID();
        service.append(scope,episode,command());
        var ds=new DriverManagerDataSource(migrationUrl,migrationUser,migrationPassword);
        var admin=new JdbcTemplate(ds);
        var tx=new TransactionTemplate(new org.springframework.jdbc.datasource.DataSourceTransactionManager(ds));
        var error=assertThrows(DataAccessException.class,()->tx.executeWithoutResult(status->{
            DatabaseScope.bind(admin,scope);
            admin.update("delete from public.episode_evidence where tenant_id=? and facility_id=? and episode_id=?",
                scope.tenantId(),scope.facilityId(),episode);
        }));
        assertInstanceOf(SQLException.class,error.getMostSpecificCause());
        assertEquals("P0001",((SQLException)error.getMostSpecificCause()).getSQLState());
        assertEquals(1,service.history(scope,episode).size());
    }

    @Test void migrationOwnerConnectionIsRejectedByStartupGuard(){
        var migrationDataSource=new DriverManagerDataSource(migrationUrl,migrationUser,migrationPassword);
        assertThrows(IllegalStateException.class,()->RuntimeDatabaseGuard.verify(new JdbcTemplate(migrationDataSource)));
    }

    @Test void applicationClasspathHasNoMigrationTooling() {
        assertThrows(ClassNotFoundException.class, () -> Class.forName("org.flywaydb.core.Flyway"));
        assertThrows(ClassNotFoundException.class, () -> Class.forName("com.opeshealth.medisentria.migration.SchemaMigration"));
        RuntimeDatabaseGuard.verify(db);
    }

    @Test void malformedInternalActorCannotBindOrCreateEvidence() {
        Scope valid=scope();
        UUID episode=UUID.randomUUID();
        var command=command();
        for(String subject:java.util.Arrays.asList(null, "", " ", "A"+(char)0+"B",
                "A"+(char)0xD800+"B", "A"+(char)0xDC00+"B", "A".repeat(256))) {
            Scope invalid=new Scope(valid.tenantId(),valid.facilityId(),subject);
            new TransactionTemplate(transactions).executeWithoutResult(status->{
                assertThrows(AccessDeniedException.class,()->DatabaseScope.bind(db,invalid));
                assertNull(db.queryForObject("select nullif(current_setting('medisentria.tenant_id',true),'')",String.class));
                assertNull(db.queryForObject("select nullif(current_setting('medisentria.facility_id',true),'')",String.class));
            });
            assertThrows(AccessDeniedException.class,()->service.append(invalid,episode,command));
        }
        assertThrows(ApiErrors.Missing.class,()->service.history(valid,episode));
        assertTrue(service.snapshot(valid).counts().isEmpty());
        String subject=Character.toString(0x1F600).repeat(127)+"A";
        Scope unicode=new Scope(valid.tenantId(),valid.facilityId(),subject);
        assertEquals(subject,service.append(unicode,episode,command).actor());
        assertEquals(subject,service.history(valid,episode).getFirst().actor());
    }

    @Test void joinedTransactionCannotSwitchActorWithinSameFacility() {
        Scope original=scope();
        Scope other=new Scope(original.tenantId(),original.facilityId(),"different-synthetic-actor");
        UUID accepted=UUID.randomUUID(), denied=UUID.randomUUID();
        var tx=new TransactionTemplate(transactions);
        tx.executeWithoutResult(status->{
            DatabaseScope.bind(db,original);
            DatabaseScope.bind(db,original);
            assertThrows(AccessDeniedException.class,()->DatabaseScope.bind(db,other));
            assertEquals(original.actor(),db.queryForObject("select current_setting('medisentria.actor',true)",String.class));
            assertEquals(original.actor(),service.append(original,accepted,command()).actor());
        });
        // A failed service call must roll back without creating an episode.
        assertThrows(AccessDeniedException.class,()->tx.executeWithoutResult(status->{
            DatabaseScope.bind(db,original);
            service.append(other,denied,command());
        }));
        assertThrows(ApiErrors.Missing.class,()->service.history(original,denied));
        assertEquals(original.actor(),service.history(original,accepted).getFirst().actor());
        // A fresh transaction may use a different authorized actor in the same facility.
        assertEquals(other.actor(),service.append(other,denied,command()).actor());
        assertEquals(2L,service.snapshot(original).counts().getFirst().recordedCases());
    }

    @Test void partialTransactionScopeCannotBeCompletedByApplicationBinding() {
        Scope s=scope();
        var tx=new TransactionTemplate(transactions);
        tx.executeWithoutResult(status->{
            db.queryForObject("select set_config('medisentria.tenant_id',?,true)",String.class,s.tenantId().toString());
            db.queryForObject("select set_config('medisentria.facility_id',?,true)",String.class,s.facilityId().toString());
            assertThrows(AccessDeniedException.class,()->DatabaseScope.bind(db,s));
            assertNull(db.queryForObject("select nullif(current_setting('medisentria.actor',true),'')",String.class));
            status.setRollbackOnly();
        });
        tx.executeWithoutResult(status->{
            DatabaseScope.bind(db,s);
            assertEquals(s.actor(),db.queryForObject("select current_setting('medisentria.actor',true)",String.class));
        });
    }

    @Test void transactionOnDifferentDataSourceCannotAuthorizeScopeBinding() {
        Scope s=scope();
        var independent=new DriverManagerDataSource(migrationUrl,migrationUser,migrationPassword);
        var foreignTx=new TransactionTemplate(new org.springframework.jdbc.datasource.DataSourceTransactionManager(independent));
        foreignTx.executeWithoutResult(status->{
            assertTrue(org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive());
            assertFalse(org.springframework.transaction.support.TransactionSynchronizationManager.hasResource(dataSource));
            assertThrows(AccessDeniedException.class,()->DatabaseScope.bind(db,s));
            // JdbcTemplate may synchronize a second connection without starting a transaction on it.
            assertTrue(db.execute((org.springframework.jdbc.core.ConnectionCallback<Boolean>) Connection::getAutoCommit));
            assertTrue(org.springframework.transaction.support.TransactionSynchronizationManager.hasResource(dataSource));
            assertThrows(AccessDeniedException.class,()->DatabaseScope.bind(db,s));
            assertNull(db.queryForObject("select nullif(current_setting('medisentria.tenant_id',true),'')",String.class));
            assertNull(db.queryForObject("select nullif(current_setting('medisentria.facility_id',true),'')",String.class));
            assertNull(db.queryForObject("select nullif(current_setting('medisentria.actor',true),'')",String.class));
        });
        new TransactionTemplate(transactions).executeWithoutResult(status->{
            DatabaseScope.bind(db,s);
            assertEquals(s.actor(),db.queryForObject("select current_setting('medisentria.actor',true)",String.class));
        });
    }

    @Test void bindingWithoutTransactionFailsClosed(){
        assertThrows(AccessDeniedException.class,()->DatabaseScope.bind(db,scope()));
    }
}

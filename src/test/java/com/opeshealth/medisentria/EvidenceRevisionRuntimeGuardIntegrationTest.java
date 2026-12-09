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
        evidence.append(gap,gapEpisode,command(1,false));
        evidence.append(terminal,terminalEpisode,command(1,false));
        evidence.append(terminal,terminalEpisode,command(2,true));
        evidence.append(clean,cleanEpisode,command(1,false));
        evidence.append(foreign,foreignEpisode,command(1,false));
        // Recreate pre-V11 legacy rows only in this isolated synthetic CI fixture.
        try {
            admin.execute("alter table public.episode_evidence DISABLE TRIGGER require_next_evidence_revision");
            insertLegacy(gap,gapEpisode,3);
            insertLegacy(terminal,terminalEpisode,3);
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
    }

    private EvidenceService.Command command(int revision,boolean retracted) {
        return new EvidenceService.Command(UUID.randomUUID(),revision,"urn:synthetic:codes","1","A","CONFIRMED",UUID.randomUUID(),retracted);
    }
    private void insertLegacy(Scope s,UUID episode,int revision) {
        var c=command(revision,false);
        new TransactionTemplate(transactions).executeWithoutResult(status->{
            DatabaseScope.bind(db,s);
            assertEquals(1,db.update("insert into episode_evidence(tenant_id,facility_id,episode_id,revision,event_id,code_system,code_version,disease_code,recorded_classification,evidence_ref,retracted,actor) values (?,?,?,?,?,?,?,?,?,?,?,?)",
                s.tenantId(),s.facilityId(),episode,c.revision(),c.eventId(),c.codeSystem(),c.codeVersion(),c.diseaseCode(),c.recordedClassification(),c.evidenceRef(),c.retracted(),s.actor()));
        });
    }
}

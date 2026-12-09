package com.opeshealth.medisentria;

import java.util.UUID;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class EvidenceIntegrationTest {
    @Autowired EvidenceService service;
    @Autowired JdbcTemplate db;
    @Autowired PlatformTransactionManager transactions;
    private Scope scope(){return new Scope(UUID.randomUUID(),UUID.randomUUID(),"synthetic-actor");}
    private EvidenceService.Command cmd(int n,String code,boolean retracted){return new EvidenceService.Command(UUID.randomUUID(),n,"urn:synthetic:codes","1",code,"CONFIRMED",UUID.randomUUID(),retracted);}
    @Test void correctionRetractionReplayAndIsolation(){
        Scope s=scope(); UUID id=UUID.randomUUID(); var first=cmd(1,"A",false);
        assertEquals(service.append(s,id,first),service.append(s,id,first));
        service.append(s,id,cmd(2,"B",false));
        assertEquals(2,service.history(s,id).size());
        var count=service.snapshot(s).counts().getFirst(); assertEquals("B",count.diseaseCode());assertEquals(1,count.recordedCases());assertEquals("RECORDED_ROWS_ONLY_LAB_AND_ALERTS_UNVERIFIED",service.snapshot(s).evidenceStatus());
        assertThrows(ApiErrors.Conflict.class,()->service.append(s,id,cmd(4,"C",false)));
        assertThrows(ApiErrors.Missing.class,()->service.history(new Scope(UUID.randomUUID(),s.facilityId(),s.actor()),id));
        assertThrows(ApiErrors.Missing.class,()->service.history(new Scope(s.tenantId(),UUID.randomUUID(),s.actor()),id));
        service.append(s,id,cmd(3,"B",true)); assertTrue(service.snapshot(s).counts().isEmpty());assertEquals(3,service.history(s,id).size());
        assertThrows(ApiErrors.Conflict.class,()->service.append(s,id,cmd(4,"B",false)));
        assertThrows(DataAccessException.class,()->db.update("delete from episode_evidence where tenant_id=? and facility_id=? and episode_id=?",s.tenantId(),s.facilityId(),id));
    }
    @Test void competingRevisionsCannotBothWin() throws Exception {
        Scope s=scope(); UUID id=UUID.randomUUID(); service.append(s,id,cmd(1,"A",false));
        var gate=new CountDownLatch(1);
        try(var pool=Executors.newFixedThreadPool(2)){
            Callable<Boolean> write=()->{gate.await();try{service.append(s,id,cmd(2,"B",false));return true;}catch(ApiErrors.Conflict expected){return false;}};
            var a=pool.submit(write);var b=pool.submit(write);gate.countDown();assertNotEquals(a.get(10,TimeUnit.SECONDS),b.get(10,TimeUnit.SECONDS));
        }
        assertEquals(2,service.history(s,id).size());
    }

    @Test void concurrentCrossEpisodeEventCollisionRollsBackLosingEpisode() throws Exception {
        Scope s=scope(); UUID left=UUID.randomUUID(), right=UUID.randomUUID();
        var command=cmd(1,"A",false);
        var gate=new CountDownLatch(1);
        try(var pool=Executors.newFixedThreadPool(2)){
            var a=pool.submit(()->appendAfterGate(s,left,command,gate));
            var b=pool.submit(()->appendAfterGate(s,right,command,gate));
            gate.countDown();
            boolean leftWon=a.get(10,TimeUnit.SECONDS), rightWon=b.get(10,TimeUnit.SECONDS);
            assertNotEquals(leftWon,rightWon);
            UUID winner=leftWon?left:right, loser=leftWon?right:left;
            assertEquals(command,service.history(s,winner).getFirst().command());
            assertThrows(ApiErrors.Missing.class,()->service.history(s,loser));
            new TransactionTemplate(transactions).executeWithoutResult(status->{
                DatabaseScope.bind(db,s);
                assertEquals(1L,db.queryForObject("select count(*) from episode where tenant_id=? and facility_id=?",Long.class,s.tenantId(),s.facilityId()));
                assertEquals(1L,db.queryForObject("select count(*) from episode_evidence where tenant_id=? and facility_id=?",Long.class,s.tenantId(),s.facilityId()));
            });
            assertEquals(1,service.snapshot(s).counts().getFirst().recordedCases());
            assertThrows(ApiErrors.Conflict.class,()->service.append(s,loser,command));
            // A different facility may use the same external event identifier.
            Scope other=new Scope(s.tenantId(),UUID.randomUUID(),s.actor());
            assertEquals(command,service.append(other,loser,command).command());
            assertEquals(1,service.snapshot(other).counts().getFirst().recordedCases());
            assertThrows(ApiErrors.Missing.class,()->service.history(s,loser));
        }
    }
    @Test void concurrentIdenticalCorrectionReplayDoesNotDuplicateRevision() throws Exception {
        Scope s=scope(); UUID episode=UUID.randomUUID();
        service.append(s,episode,cmd(1,"A",false));
        var correction=cmd(2,"B",false); var gate=new CountDownLatch(1);
        try(var pool=Executors.newFixedThreadPool(2)){
            Callable<EvidenceService.Evidence> append=()->{gate.await();return service.append(s,episode,correction);};
            var a=pool.submit(append);var b=pool.submit(append);gate.countDown();
            assertEquals(a.get(10,TimeUnit.SECONDS),b.get(10,TimeUnit.SECONDS));
        }
        assertEquals(2,service.history(s,episode).size());
        var counts=service.snapshot(s).counts();
        assertEquals(1,counts.size());assertEquals("B",counts.getFirst().diseaseCode());
        assertEquals(1,counts.getFirst().recordedCases());
    }
    private boolean appendAfterGate(Scope s,UUID episode,EvidenceService.Command command,CountDownLatch gate) throws InterruptedException {
        gate.await();
        try { service.append(s,episode,command);return true; }
        catch(ApiErrors.Conflict expected) { return false; }
    }

    @Test void directScopedSqlCannotSkipInitialRevisionOrStartRetracted(){
        Scope s=scope(); UUID episode=UUID.randomUUID();
        assertRevisionViolation(s,episode,cmd(2,"A",false),true);
        assertRevisionViolation(s,episode,cmd(1,"A",true),true);
        assertThrows(ApiErrors.Missing.class,()->service.history(s,episode));
        assertTrue(service.snapshot(s).counts().isEmpty());
        service.append(s,episode,cmd(1,"A",false));
        assertEquals(1,service.history(s,episode).size());
    }

    @Test void directScopedSqlCannotSkipCorrectionOrAppendAfterRetraction(){
        Scope s=scope(); UUID episode=UUID.randomUUID();
        service.append(s,episode,cmd(1,"A",false));
        assertRevisionViolation(s,episode,cmd(3,"B",false),false);
        assertEquals("A",service.snapshot(s).counts().getFirst().diseaseCode());
        var correction=cmd(2,"B",false);
        new TransactionTemplate(transactions).executeWithoutResult(status->{
            DatabaseScope.bind(db,s);
            insertEvidence(s,episode,correction);
        });
        assertEquals(correction,service.append(s,episode,correction).command());
        assertEquals("B",service.snapshot(s).counts().getFirst().diseaseCode());
        service.append(s,episode,cmd(3,"B",true));
        assertRevisionViolation(s,episode,cmd(4,"B",false),false);
        assertEquals(3,service.history(s,episode).size());
        assertTrue(service.snapshot(s).counts().isEmpty());
    }

    private void assertRevisionViolation(Scope s,UUID episode,EvidenceService.Command command,boolean createEpisode){
        var error=assertThrows(DataAccessException.class,()->new TransactionTemplate(transactions).executeWithoutResult(status->{
            DatabaseScope.bind(db,s);
            if(createEpisode) db.update("insert into episode(tenant_id,facility_id,episode_id) values (?,?,?)",s.tenantId(),s.facilityId(),episode);
            insertEvidence(s,episode,command);
        }));
        assertInstanceOf(java.sql.SQLException.class,error.getMostSpecificCause());
        assertEquals("23514",((java.sql.SQLException)error.getMostSpecificCause()).getSQLState());
    }
    private void insertEvidence(Scope s,UUID episode,EvidenceService.Command c){
        db.update("insert into episode_evidence(tenant_id,facility_id,episode_id,revision,event_id,code_system,code_version,disease_code,recorded_classification,evidence_ref,retracted,actor) values (?,?,?,?,?,?,?,?,?,?,?,?)",
            s.tenantId(),s.facilityId(),episode,c.revision(),c.eventId(),c.codeSystem(),c.codeVersion(),c.diseaseCode(),c.recordedClassification(),c.evidenceRef(),c.retracted(),s.actor());
    }
}

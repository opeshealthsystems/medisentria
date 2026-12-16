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

@org.junit.jupiter.api.parallel.Isolated
@SpringBootTest
class EvidenceIntegrationTest {
    @Autowired EvidenceService service;
    @Autowired JdbcTemplate db;
    @Autowired PlatformTransactionManager transactions;
    @org.springframework.beans.factory.annotation.Value("${APP_DB_URL}") String migrationUrl;
    @org.springframework.beans.factory.annotation.Value("${TEST_MIGRATION_DB_USER}") String migrationUser;
    @org.springframework.beans.factory.annotation.Value("${TEST_MIGRATION_DB_PASSWORD}") String migrationPassword;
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
    @Test void correctionReplayBindsFullPayloadAndActorWithoutChangingHistory(){
        Scope original=scope();
        Scope colleague=new Scope(original.tenantId(),original.facilityId(),"synthetic-colleague");
        UUID episode=UUID.randomUUID(), otherEpisode=UUID.randomUUID();
        var first=cmd(1,"INITIAL",false);
        service.append(original,episode,first);
        var correction=cmd(2,"CORRECTED",false);
        var saved=service.append(original,episode,correction);
        var mismatches=java.util.List.of(
            new EvidenceService.Command(correction.eventId(),3,correction.codeSystem(),correction.codeVersion(),correction.diseaseCode(),correction.recordedClassification(),correction.evidenceRef(),false),
            new EvidenceService.Command(correction.eventId(),2,"urn:synthetic:other",correction.codeVersion(),correction.diseaseCode(),correction.recordedClassification(),correction.evidenceRef(),false),
            new EvidenceService.Command(correction.eventId(),2,correction.codeSystem(),"2",correction.diseaseCode(),correction.recordedClassification(),correction.evidenceRef(),false),
            new EvidenceService.Command(correction.eventId(),2,correction.codeSystem(),correction.codeVersion(),"DIFFERENT",correction.recordedClassification(),correction.evidenceRef(),false),
            new EvidenceService.Command(correction.eventId(),2,correction.codeSystem(),correction.codeVersion(),correction.diseaseCode(),"PROBABLE",correction.evidenceRef(),false),
            new EvidenceService.Command(correction.eventId(),2,correction.codeSystem(),correction.codeVersion(),correction.diseaseCode(),correction.recordedClassification(),UUID.randomUUID(),false),
            new EvidenceService.Command(correction.eventId(),2,correction.codeSystem(),correction.codeVersion(),correction.diseaseCode(),correction.recordedClassification(),correction.evidenceRef(),true));
        for(var mismatch:mismatches){
            assertThrows(ApiErrors.Conflict.class,()->service.append(original,episode,mismatch));
            assertEquals(saved,service.history(original,episode).getLast());
        }
        assertThrows(ApiErrors.Conflict.class,()->service.append(colleague,episode,correction));
        assertThrows(ApiErrors.Conflict.class,()->service.append(original,otherEpisode,correction));
        assertThrows(ApiErrors.Missing.class,()->service.history(original,otherEpisode));
        assertEquals(saved,service.append(original,episode,correction));
        assertEquals(2,service.history(original,episode).size());
        assertEquals("CORRECTED",service.snapshot(original).counts().getFirst().diseaseCode());
        assertEquals(1,service.snapshot(original).counts().getFirst().recordedCases());
        new TransactionTemplate(transactions).executeWithoutResult(status->{
            DatabaseScope.bind(db,original);
            assertEquals(1L,db.queryForObject("select count(*) from episode where tenant_id=? and facility_id=?",Long.class,original.tenantId(),original.facilityId()).longValue());
            assertEquals(2L,db.queryForObject("select count(*) from episode_evidence where tenant_id=? and facility_id=?",Long.class,original.tenantId(),original.facilityId()).longValue());
        });
        // A different authenticated actor may submit a new revision, but cannot
        // replay the earlier actor's event or change its recorded provenance.
        var next=cmd(3,"NEXT",false);
        assertEquals(colleague.actor(),service.append(colleague,episode,next).actor());
        assertEquals(saved,service.append(original,episode,correction));
        assertThrows(ApiErrors.Conflict.class,()->service.append(colleague,episode,correction));
        var history=service.history(original,episode);
        assertEquals(java.util.List.of(first,correction,next),history.stream().map(EvidenceService.Evidence::command).toList());
        assertEquals(java.util.List.of(original.actor(),original.actor(),colleague.actor()),history.stream().map(EvidenceService.Evidence::actor).toList());
        assertEquals("NEXT",service.snapshot(original).counts().getFirst().diseaseCode());
        assertEquals(1,service.snapshot(original).counts().getFirst().recordedCases());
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
    @Test void concurrentIdenticalIdentifiersRemainIsolatedAcrossTenantAndFacility() throws Exception {
        Scope a=scope();
        Scope b=new Scope(a.tenantId(),UUID.randomUUID(),a.actor());
        Scope c=new Scope(UUID.randomUUID(),a.facilityId(),a.actor());
        UUID episode=UUID.randomUUID();
        UUID initialEvent=UUID.randomUUID(), nextEvent=UUID.randomUUID(), evidence=UUID.randomUUID();
        var scopes=java.util.List.of(a,b,c);
        var initial=java.util.List.of(
            new EvidenceService.Command(initialEvent,1,"urn:synthetic:codes","1","A","CONFIRMED",evidence,false),
            new EvidenceService.Command(initialEvent,1,"urn:synthetic:codes","1","B","CONFIRMED",evidence,false),
            new EvidenceService.Command(initialEvent,1,"urn:synthetic:codes","1","C","CONFIRMED",evidence,false));
        var next=java.util.List.of(
            new EvidenceService.Command(nextEvent,2,"urn:synthetic:codes","1","A","CONFIRMED",evidence,true),
            new EvidenceService.Command(nextEvent,2,"urn:synthetic:codes","1","D","CONFIRMED",evidence,false),
            new EvidenceService.Command(nextEvent,2,"urn:synthetic:codes","1","E","CONFIRMED",evidence,false));
        try(var pool=Executors.newFixedThreadPool(3)){
            for(var commands:java.util.List.of(initial,next)){
                var ready=new CountDownLatch(3);
                var gate=new CountDownLatch(1);
                var futures=new java.util.ArrayList<Future<EvidenceService.Evidence>>();
                for(int i=0;i<scopes.size();i++){
                    var s=scopes.get(i); var command=commands.get(i);
                    futures.add(pool.submit(()->{
                        ready.countDown();
                        if(!gate.await(10,TimeUnit.SECONDS)) throw new IllegalStateException("Synthetic write gate timeout");
                        return service.append(s,episode,command);
                    }));
                }
                boolean allReady=ready.await(10,TimeUnit.SECONDS);
                gate.countDown();
                assertTrue(allReady);
                for(int i=0;i<scopes.size();i++)
                    assertEquals(commands.get(i),futures.get(i).get(15,TimeUnit.SECONDS).command());
            }
        }
        for(int i=0;i<scopes.size();i++){
            var s=scopes.get(i);
            assertEquals(java.util.List.of(initial.get(i),next.get(i)),
                service.history(s,episode).stream().map(EvidenceService.Evidence::command).toList());
            assertEquals(next.get(i),service.append(s,episode,next.get(i)).command());
            var counts=service.snapshot(s).counts();
            if(i==0) assertTrue(counts.isEmpty());
            else {
                assertEquals(1,counts.size());
                assertEquals(next.get(i).diseaseCode(),counts.getFirst().diseaseCode());
                assertEquals(1,counts.getFirst().recordedCases());
            }
        }
        assertThrows(ApiErrors.Conflict.class,()->service.append(a,episode,cmd(3,"A",false)));
        assertEquals(2,service.history(a,episode).size());
    }

    @Test void independentScopesCommitWhileAnotherScopeRollsBack() {
        Scope a=scope();
        Scope b=new Scope(a.tenantId(),UUID.randomUUID(),a.actor());
        Scope c=new Scope(UUID.randomUUID(),a.facilityId(),a.actor());
        UUID episode=UUID.randomUUID(), event=UUID.randomUUID(), evidence=UUID.randomUUID();
        var first=cmd(1,"INITIAL",false);
        for(var s:java.util.List.of(a,b,c)) service.append(s,episode,first);
        var uncommitted=new EvidenceService.Command(event,2,"urn:synthetic:codes","1","A","CONFIRMED",evidence,true);
        var correctionB=new EvidenceService.Command(event,2,"urn:synthetic:codes","1","B","CONFIRMED",evidence,false);
        var correctionC=new EvidenceService.Command(event,2,"urn:synthetic:codes","1","C","CONFIRMED",evidence,false);
        try(var pool=Executors.newFixedThreadPool(2)){
            new TransactionTemplate(transactions).executeWithoutResult(status->{
                assertEquals(uncommitted,service.append(a,episode,uncommitted).command());
                int holderPid=db.queryForObject("select pg_backend_pid()",Integer.class);
                // Hold the first scope's uncommitted correction and episode lock until
                // both independent transactions have committed on other connections.
                var left=pool.submit(()->commitInIndependentScope(b,episode,correctionB,holderPid));
                var right=pool.submit(()->commitInIndependentScope(c,episode,correctionC,holderPid));
                try {
                    assertEquals(correctionB,left.get(15,TimeUnit.SECONDS));
                    assertEquals(correctionC,right.get(15,TimeUnit.SECONDS));
                    var visible=pool.submit(()->service.history(a,episode));
                    assertEquals(java.util.List.of(first),
                        visible.get(10,TimeUnit.SECONDS).stream().map(EvidenceService.Evidence::command).toList());
                    assertEquals(uncommitted,service.history(a,episode).getLast().command());
                } catch(InterruptedException interrupted){
                    Thread.currentThread().interrupt();
                    throw new AssertionError("Interrupted while verifying independent scope commits",interrupted);
                } catch(ExecutionException | TimeoutException failure){
                    throw new AssertionError("Independent scope did not complete while first scope held its lock",failure);
                } finally {
                    status.setRollbackOnly();
                }
            });
        }
        assertEquals(java.util.List.of(first),service.history(a,episode).stream().map(EvidenceService.Evidence::command).toList());
        assertEquals("INITIAL",service.snapshot(a).counts().getFirst().diseaseCode());
        for(var s:java.util.List.of(b,c)){
            var expected=s.equals(b)?correctionB:correctionC;
            assertEquals(java.util.List.of(first,expected),service.history(s,episode).stream().map(EvidenceService.Evidence::command).toList());
            assertEquals(expected,service.append(s,episode,expected).command());
            assertEquals(1,service.snapshot(s).counts().size());
            assertEquals(expected.diseaseCode(),service.snapshot(s).counts().getFirst().diseaseCode());
            assertEquals(1,service.snapshot(s).counts().getFirst().recordedCases());
        }
        // The rolled-back event remains available in its own scope only.
        assertEquals(uncommitted,service.append(a,episode,uncommitted).command());
        assertTrue(service.snapshot(a).counts().isEmpty());
        assertEquals(2,service.history(a,episode).size());
    }

    private EvidenceService.Command commitInIndependentScope(Scope s,UUID episode,EvidenceService.Command command,int holderPid){
        return new TransactionTemplate(transactions).execute(status->{
            DatabaseScope.bind(db,s);
            db.queryForObject("select set_config('statement_timeout','10s',true)",String.class);
            assertNotEquals(holderPid,db.queryForObject("select pg_backend_pid()",Integer.class));
            return service.append(s,episode,command).command();
        });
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

    @Test void directSqlCorrectionWaitsForApplicationCorrectionAndRejectsStaleRevision() throws Exception {
        Scope s=scope(); UUID episode=UUID.randomUUID();
        service.append(s,episode,cmd(1,"A",false));
        var winner=cmd(2,"B",false);
        var stale=cmd(2,"C",false);
        var contenderPid=new CompletableFuture<Integer>();
        try(var pool=Executors.newSingleThreadExecutor()){
            Future<String> pending=new TransactionTemplate(transactions).execute(status->{
                assertEquals(winner,service.append(s,episode,winner).command());
                int holderPid=db.queryForObject("select pg_backend_pid()",Integer.class);
                var contender=pool.submit(()->{
                    try {
                        new TransactionTemplate(transactions).executeWithoutResult(otherStatus->{
                            DatabaseScope.bind(db,s);
                            db.queryForObject("select set_config('statement_timeout','15s',true)",String.class);
                            contenderPid.complete(db.queryForObject("select pg_backend_pid()",Integer.class));
                            insertEvidence(s,episode,stale);
                        });
                        return "unexpected-success";
                    } catch(DataAccessException rejected) {
                        return assertInstanceOf(java.sql.SQLException.class,rejected.getMostSpecificCause()).getSQLState();
                    }
                });
                try {
                    int pid=contenderPid.get(5,TimeUnit.SECONDS);
                    assertNotEquals(holderPid,pid);
                    long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
                    boolean blocked=false;
                    do {
                        blocked=Boolean.TRUE.equals(db.queryForObject(
                            "select ? = any(pg_blocking_pids(?))",Boolean.class,holderPid,pid));
                        if(!blocked) Thread.sleep(25);
                    } while(!blocked && System.nanoTime()<deadline && !contender.isDone());
                    assertTrue(blocked,"Direct correction must wait for the application episode lock");
                    assertFalse(contender.isDone());
                } catch(InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new AssertionError("Interrupted while observing evidence contention",interrupted);
                } catch(ExecutionException | TimeoutException failure) {
                    throw new AssertionError("Direct SQL session did not start",failure);
                }
                return contender;
            });
            // The application transaction has committed before the waiting insert is resolved.
            assertEquals("23514",pending.get(20,TimeUnit.SECONDS));
        }
        var history=service.history(s,episode);
        assertEquals(2,history.size());
        assertEquals(winner,history.getLast().command());
        assertEquals(winner,service.append(s,episode,winner).command());
        assertThrows(ApiErrors.Conflict.class,()->service.append(s,episode,stale));
        var counts=service.snapshot(s).counts();
        assertEquals(1,counts.size());
        assertEquals("B",counts.getFirst().diseaseCode());
        assertEquals(1,counts.getFirst().recordedCases());
        // A valid next correction still succeeds after the rejected direct insert.
        var next=cmd(3,"D",false);
        assertEquals(next,service.append(s,episode,next).command());
        assertEquals(3,service.history(s,episode).size());
    }

    @Test void directSqlCorrectionWaitsForRollbackAndCommits() throws Exception {
        Scope s=scope(); UUID episode=UUID.randomUUID(), sharedEvent=UUID.randomUUID();
        var first=cmd(1,"A",false);
        service.append(s,episode,first);
        var rolledBack=new EvidenceService.Command(sharedEvent,2,"urn:synthetic:codes","1","A","CONFIRMED",UUID.randomUUID(),true);
        var correction=new EvidenceService.Command(sharedEvent,2,"urn:synthetic:codes","1","B","CONFIRMED",UUID.randomUUID(),false);
        var contenderPid=new CompletableFuture<Integer>();
        try(var pool=Executors.newSingleThreadExecutor()){
            Future<Boolean> pending=new TransactionTemplate(transactions).execute(status->{
                assertEquals(rolledBack,service.append(s,episode,rolledBack).command());
                assertTrue(service.snapshot(s).counts().isEmpty());
                int holderPid=db.queryForObject("select pg_backend_pid()",Integer.class);
                var contender=pool.submit(()->{
                    new TransactionTemplate(transactions).executeWithoutResult(otherStatus->{
                        DatabaseScope.bind(db,s);
                        db.queryForObject("select set_config('statement_timeout','15s',true)",String.class);
                        contenderPid.complete(db.queryForObject("select pg_backend_pid()",Integer.class));
                        insertEvidence(s,episode,correction);
                    });
                    return true;
                });
                try {
                    int pid=contenderPid.get(5,TimeUnit.SECONDS);
                    assertNotEquals(holderPid,pid);
                    long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
                    boolean blocked=false;
                    do {
                        blocked=Boolean.TRUE.equals(db.queryForObject(
                            "select ? = any(pg_blocking_pids(?))",Boolean.class,holderPid,pid));
                        if(!blocked) Thread.sleep(25);
                    } while(!blocked && System.nanoTime()<deadline && !contender.isDone());
                    assertTrue(blocked,"Direct correction must wait for the uncommitted retraction");
                    assertFalse(contender.isDone());
                } catch(InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new AssertionError("Interrupted while observing rollback contention",interrupted);
                } catch(ExecutionException | TimeoutException failure) {
                    throw new AssertionError("Direct SQL session did not start",failure);
                } finally {
                    status.setRollbackOnly();
                }
                return contender;
            });
            // After rollback, revision 2 and the scoped event ID are available again.
            assertTrue(pending.get(20,TimeUnit.SECONDS));
        }
        assertEquals(java.util.List.of(first,correction),
            service.history(s,episode).stream().map(EvidenceService.Evidence::command).toList());
        assertEquals(correction,service.append(s,episode,correction).command());
        assertThrows(ApiErrors.Conflict.class,()->service.append(s,episode,rolledBack));
        var counts=service.snapshot(s).counts();
        assertEquals(1,counts.size());
        assertEquals("B",counts.getFirst().diseaseCode());
        assertEquals(1,counts.getFirst().recordedCases());
        var next=cmd(3,"C",false);
        assertEquals(next,service.append(s,episode,next).command());
        assertEquals(3,service.history(s,episode).size());
    }

    @Test void malformedHistoricalCodeRejectsReplayCorrectionHistoryAndSnapshotWithoutCrossScopeImpact(){
        for(int field=0;field<3;field++){
            for(String blank:java.util.List.of("", " ", "\t\u2003")){
                Scope s=scope(); UUID episode=UUID.randomUUID();
                var first=cmd(1,"A",false);
                service.append(s,episode,first);
                var codes=new String[]{"urn:synthetic:codes","1","B"};
                codes[field]=blank;
                legacyFixture(()->new TransactionTemplate(transactions).executeWithoutResult(status->{
                    DatabaseScope.bind(db,s);
                    db.update("insert into episode_evidence(tenant_id,facility_id,episode_id,revision,event_id,code_system,code_version,disease_code,recorded_classification,evidence_ref,retracted,actor) values(?,?,?,?,?,?,?,?,?,?,?,?)",
                        s.tenantId(),s.facilityId(),episode,2,UUID.randomUUID(),codes[0],codes[1],codes[2],"CONFIRMED",UUID.randomUUID(),false,s.actor());
                    // A valid later correction must not hide invalid historical evidence.
                    insertEvidence(s,episode,cmd(3,"C",false));
                }));
                assertRevisionViolation(s,episode,cmd(4,"D",false),false);
                assertThrows(ApiErrors.Conflict.class,()->service.history(s,episode));
                assertThrows(ApiErrors.Conflict.class,()->service.snapshot(s));
                assertThrows(ApiErrors.Conflict.class,()->service.append(s,episode,first));
                assertThrows(ApiErrors.Conflict.class,()->service.append(s,episode,cmd(4,"D",false)));
                new TransactionTemplate(transactions).executeWithoutResult(status->{
                    DatabaseScope.bind(db,s);
                    assertEquals(3L,db.queryForObject("select count(*) from episode_evidence where tenant_id=? and facility_id=? and episode_id=?",
                        Long.class,s.tenantId(),s.facilityId(),episode).longValue());
                });
                for(Scope other:java.util.List.of(new Scope(s.tenantId(),UUID.randomUUID(),s.actor()),
                        new Scope(UUID.randomUUID(),s.facilityId(),s.actor()))){
                    var valid=cmd(1,"C",false);
                    assertEquals(valid,service.append(other,episode,valid).command());
                    assertEquals(1,service.history(other,episode).size());
                    assertEquals(1,service.snapshot(other).counts().getFirst().recordedCases());
                }
            }
        }
    }

    @Test void historicalSupplementaryCodeLengthUsesTheSameLimitAsCommandValidation(){
        String supplementary=Character.toString(0x1F600);
        for(int field=0;field<3;field++){
            Scope s=scope(); UUID episode=UUID.randomUUID();
            int limit=field==0?160:80;
            var codes=new String[]{"urn:synthetic:codes","1","B"};
            codes[field]=supplementary.repeat(limit/2);
            var first=new EvidenceService.Command(UUID.randomUUID(),1,codes[0],codes[1],codes[2],
                "CONFIRMED",UUID.randomUUID(),false);
            assertEquals(first,service.append(s,episode,first).command());
            assertEquals(first,service.history(s,episode).getFirst().command());
            assertEquals(1,service.snapshot(s).counts().getFirst().recordedCases());
            codes[field]+="A"; // One UTF-16 unit too long, but still fits PostgreSQL varchar.
            assertThrows(IllegalArgumentException.class,()->new EvidenceService.Command(
                UUID.randomUUID(),2,codes[0],codes[1],codes[2],"CONFIRMED",UUID.randomUUID(),false));
            legacyFixture(()->new TransactionTemplate(transactions).executeWithoutResult(status->{
                DatabaseScope.bind(db,s);
                db.update("insert into episode_evidence(tenant_id,facility_id,episode_id,revision,event_id,code_system,code_version,disease_code,recorded_classification,evidence_ref,retracted,actor) values(?,?,?,?,?,?,?,?,?,?,?,?)",
                    s.tenantId(),s.facilityId(),episode,2,UUID.randomUUID(),codes[0],codes[1],codes[2],
                    "CONFIRMED",UUID.randomUUID(),false,s.actor());
                insertEvidence(s,episode,cmd(3,"C",false));
            }));
            assertRevisionViolation(s,episode,cmd(4,"D",false),false);
            assertThrows(ApiErrors.Conflict.class,()->service.history(s,episode));
            assertThrows(ApiErrors.Conflict.class,()->service.snapshot(s));
            assertThrows(ApiErrors.Conflict.class,()->service.append(s,episode,first));
            assertThrows(ApiErrors.Conflict.class,()->service.append(s,episode,cmd(4,"D",false)));
            new TransactionTemplate(transactions).executeWithoutResult(status->{
                DatabaseScope.bind(db,s);
                assertEquals(3L,db.queryForObject("select count(*) from episode_evidence where tenant_id=? and facility_id=? and episode_id=?",
                    Long.class,s.tenantId(),s.facilityId(),episode).longValue());
            });
            for(Scope other:java.util.List.of(new Scope(s.tenantId(),UUID.randomUUID(),s.actor()),
                    new Scope(UUID.randomUUID(),s.facilityId(),s.actor()))){
                var valid=cmd(1,"C",false);
                assertEquals(valid,service.append(other,episode,valid).command());
                assertEquals(1,service.snapshot(other).counts().getFirst().recordedCases());
            }
        }
    }

    @Test void malformedTextCannotEnterEvidenceCommandsAndValidUnicodeRoundTrips(){
        String supplementary=Character.toString(0x1F600);
        for(int field=0;field<3;field++){
            Scope s=scope(); UUID episode=UUID.randomUUID();
            var codes=new String[]{"urn:synthetic:codes","1","B"};
            for(String malformed:java.util.List.of("A"+(char)0+"B","A"+(char)0xD800+"B",
                    "A"+(char)0xDC00+"B","A"+(char)0xDC00+(char)0xD800)){
                codes[field]=malformed;
                assertThrows(IllegalArgumentException.class,()->new EvidenceService.Command(
                    UUID.randomUUID(),1,codes[0],codes[1],codes[2],"CONFIRMED",UUID.randomUUID(),false));
            }
            assertTrue(service.snapshot(s).counts().isEmpty());
            codes[field]=supplementary.repeat(field==0?80:40);
            var valid=new EvidenceService.Command(UUID.randomUUID(),1,codes[0],codes[1],codes[2],
                "CONFIRMED",UUID.randomUUID(),false);
            assertEquals(valid,service.append(s,episode,valid).command());
            assertEquals(valid,service.history(s,episode).getFirst().command());
            assertEquals(valid,service.append(s,episode,valid).command());
            var count=service.snapshot(s).counts().getFirst();
            assertEquals(codes[0],count.codeSystem());
            assertEquals(codes[1],count.codeVersion());
            assertEquals(codes[2],count.diseaseCode());
            assertEquals(1,count.recordedCases());
        }
    }


    @Test void malformedHistoricalActorCannotBeHiddenByLaterValidCorrection(){
        String supplementary=Character.toString(0x1F600);
        String boundary=supplementary.repeat(127)+"A";
        for(String malformed:java.util.List.of("", " ", "\t\u2003", supplementary.repeat(128))){
            Scope scope=scope();
            Scope valid=new Scope(scope.tenantId(),scope.facilityId(),boundary);
            UUID episode=UUID.randomUUID();
            var first=cmd(1,"A",false);
            assertEquals(boundary,service.append(valid,episode,first).actor());
            assertEquals(boundary,service.history(valid,episode).getFirst().actor());
            assertEquals(1,service.snapshot(valid).counts().getFirst().recordedCases());
            legacyFixture(()->new TransactionTemplate(transactions).executeWithoutResult(status->{
                DatabaseScope.bind(db,valid);
                db.update("insert into episode_evidence(tenant_id,facility_id,episode_id,revision,event_id,code_system,code_version,disease_code,recorded_classification,evidence_ref,retracted,actor) values(?,?,?,?,?,?,?,?,?,?,?,?)",
                    valid.tenantId(),valid.facilityId(),episode,2,UUID.randomUUID(),"urn:synthetic:codes","1","B","CONFIRMED",UUID.randomUUID(),false,malformed);
                insertEvidence(valid,episode,cmd(3,"C",false));
            }));
            assertRevisionViolation(valid,episode,cmd(4,"D",false),false);
            assertThrows(ApiErrors.Conflict.class,()->service.history(valid,episode));
            assertThrows(ApiErrors.Conflict.class,()->service.snapshot(valid));
            assertThrows(ApiErrors.Conflict.class,()->service.append(valid,episode,first));
            assertThrows(ApiErrors.Conflict.class,()->service.append(valid,episode,cmd(4,"D",false)));
            new TransactionTemplate(transactions).executeWithoutResult(status->{
                DatabaseScope.bind(db,valid);
                assertEquals(3L,db.queryForObject("select count(*) from episode_evidence where tenant_id=? and facility_id=? and episode_id=?",
                    Long.class,valid.tenantId(),valid.facilityId(),episode).longValue());
            });
            for(Scope other:java.util.List.of(new Scope(valid.tenantId(),UUID.randomUUID(),valid.actor()),
                    new Scope(UUID.randomUUID(),valid.facilityId(),valid.actor()))){
                var command=cmd(1,"C",false);
                assertEquals(command,service.append(other,episode,command).command());
                assertEquals(1,service.history(other,episode).size());
                assertEquals(1,service.snapshot(other).counts().getFirst().recordedCases());
            }
        }
    }

    // Recreate pre-V13 rows only in the disposable isolated CI database.
    // Preserve all read/replay/correction assertions and restore the trigger
    // before executing them. Never use this fixture against deployed databases.
    private void legacyFixture(Runnable seed) {
        assertEquals("jdbc:postgresql://localhost:5432/product_ci",migrationUrl);
        assertEquals("product_ci",migrationUser);
        var admin=new JdbcTemplate(new org.springframework.jdbc.datasource.DriverManagerDataSource(
            migrationUrl,migrationUser,migrationPassword));
        assertEquals("product_ci",admin.queryForObject("select current_database()",String.class));
        RuntimeDatabaseGuard.verify(db);
        try {
            admin.execute("alter table public.episode_evidence DISABLE TRIGGER require_next_evidence_revision");
            seed.run();
        } finally {
            admin.execute("alter table public.episode_evidence ENABLE TRIGGER require_next_evidence_revision");
        }
        RuntimeDatabaseGuard.verify(db);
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

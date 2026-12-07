package com.opeshealth.medisentria;

import java.util.UUID;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class EvidenceIntegrationTest {
    @Autowired EvidenceService service;
    @Autowired JdbcTemplate db;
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
}

package com.opeshealth.medisentria;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@org.springframework.context.annotation.DependsOn("runtimeDatabaseGuard")
class EvidenceService {
    record Command(UUID eventId,int revision,String codeSystem,String codeVersion,String diseaseCode,String recordedClassification,UUID evidenceRef,boolean retracted) {
        Command {
            if(eventId==null || evidenceRef==null || revision<1 || !bounded(codeSystem,160)||!bounded(codeVersion,80)||!bounded(diseaseCode,80)||recordedClassification==null||!Set.of("SUSPECTED","PROBABLE","CONFIRMED").contains(recordedClassification)) throw new IllegalArgumentException("Invalid recorded evidence");
        }
        private static boolean bounded(String value,int max) {
            // PostgreSQL text cannot retain NUL or malformed UTF-16; reject before encoding.
            return value!=null&&!value.isBlank()&&value.length()<=max
                &&value.codePoints().noneMatch(c->c==0 || (c>=Character.MIN_SURROGATE && c<=Character.MAX_SURROGATE));
        }
    }
    record Evidence(UUID episodeId,Command command,String actor) {}
    record Count(String codeSystem,String codeVersion,String diseaseCode,long recordedCases,long recordedConfirmedClassifications) {}
    record Snapshot(List<Count> counts,String evidenceStatus) {}
    private final JdbcTemplate db;
    EvidenceService(JdbcTemplate db){this.db=db;}
    private static final String COLUMNS="episode_id,event_id,revision,code_system,code_version,disease_code,recorded_classification,evidence_ref,retracted,actor";
    // Use exactly the runtime's Java whitespace set for PostgreSQL btrim, rather
    // than a locale-dependent regex or SQL's default space-only trimming.
    private static final String BLANK_CHARS=javaWhitespace();
    // PostgreSQL varchar bounds count code points; Java String.length counts UTF-16 units.
    private static final String SUPPLEMENTARY="["+Character.toString(0x10000)+"-"+Character.toString(0x10FFFF)+"]";
    private static String javaWhitespace() {
        var chars=new StringBuilder();
        for(int c=0;c<=Character.MAX_CODE_POINT;c++)
            if(Character.isWhitespace(c)) chars.appendCodePoint(c);
        return chars.toString();
    }
    private static final org.springframework.jdbc.core.RowMapper<Evidence> MAP=(rs,i)->{
        try {
            String actor=rs.getString("actor");
            if(!Scope.validActor(actor)) throw new ApiErrors.Conflict();
            return new Evidence(rs.getObject("episode_id",UUID.class),new Command(rs.getObject("event_id",UUID.class),rs.getInt("revision"),rs.getString("code_system"),rs.getString("code_version"),rs.getString("disease_code"),rs.getString("recorded_classification"),rs.getObject("evidence_ref",UUID.class),rs.getBoolean("retracted")),actor);
        } catch(IllegalArgumentException invalidStoredEvidence) {
            throw new ApiErrors.Conflict();
        }
    };
    @Transactional
    public Evidence append(Scope scope,UUID episode,Command command){
        DatabaseScope.bind(db,scope);
        db.update("insert into episode(tenant_id,facility_id,episode_id) values (?,?,?) on conflict do nothing",scope.tenantId(),scope.facilityId(),episode);
        db.queryForObject("select episode_id from episode where tenant_id=? and facility_id=? and episode_id=? for update",UUID.class,scope.tenantId(),scope.facilityId(),episode);
        // Legacy chains may predate V11. Validate the entire scoped chain under the
        // same episode lock before accepting either a replay or a new correction.
        // Positive unique revision numbers are guaranteed by the existing primary key/check.
        boolean invalid=Boolean.TRUE.equals(db.queryForObject("""
            select count(*)<>coalesce(max(revision),0)
                or count(*) filter (where retracted)>1
                or coalesce(min(revision) filter (where retracted)=1,false)
                or coalesce(max(revision) filter (where retracted)<>max(revision),false)
                or count(*) filter (where btrim(code_system,?)='' or btrim(code_version,?)=''
                    or btrim(disease_code,?)=''
                    or length(code_system)+regexp_count(code_system collate "C",?)>160
                    or length(code_version)+regexp_count(code_version collate "C",?)>80
                    or length(disease_code)+regexp_count(disease_code collate "C",?)>80
                    or btrim(actor,?)='' or length(actor)+regexp_count(actor collate "C",?)>255)>0
            from episode_evidence where tenant_id=? and facility_id=? and episode_id=?
            """,Boolean.class,BLANK_CHARS,BLANK_CHARS,BLANK_CHARS,SUPPLEMENTARY,SUPPLEMENTARY,SUPPLEMENTARY,BLANK_CHARS,SUPPLEMENTARY,scope.tenantId(),scope.facilityId(),episode));
        if(invalid) throw new ApiErrors.Conflict();
        var replay=db.query("select "+COLUMNS+" from episode_evidence where tenant_id=? and facility_id=? and event_id=?",MAP,scope.tenantId(),scope.facilityId(),command.eventId());
        Evidence next=new Evidence(episode,command,scope.actor());
        if(!replay.isEmpty()) { if(replay.getFirst().equals(next)) return next; throw new ApiErrors.Conflict(); }
        var previous=db.query("select "+COLUMNS+" from episode_evidence where tenant_id=? and facility_id=? and episode_id=? order by revision desc limit 1",MAP,scope.tenantId(),scope.facilityId(),episode);
        if(previous.isEmpty()) { if(command.revision()!=1 || command.retracted()) throw new ApiErrors.Conflict(); }
        else { Command last=previous.getFirst().command(); if(last.retracted() || command.revision()!=Math.addExact(last.revision(),1)) throw new ApiErrors.Conflict(); }
        // Different episodes hold different row locks; the scoped event constraint arbitrates
        // a simultaneous reuse of the same event ID. Never swallow other constraint failures.
        int inserted=db.update("insert into episode_evidence(tenant_id,facility_id,episode_id,revision,event_id,code_system,code_version,disease_code,recorded_classification,evidence_ref,retracted,actor) values (?,?,?,?,?,?,?,?,?,?,?,?) on conflict (tenant_id,facility_id,event_id) do nothing",scope.tenantId(),scope.facilityId(),episode,command.revision(),command.eventId(),command.codeSystem(),command.codeVersion(),command.diseaseCode(),command.recordedClassification(),command.evidenceRef(),command.retracted(),scope.actor());
        // A conflict here is not a legitimate same-episode replay: those are resolved
        // under the episode lock above. Throwing rolls back the newly created episode too.
        if(inserted!=1) throw new ApiErrors.Conflict();
        return next;
    }
    @Transactional(readOnly=true)
    public List<Evidence> history(Scope s,UUID episode){
        DatabaseScope.bind(db,s);
        var history=db.query("select "+COLUMNS+" from episode_evidence where tenant_id=? and facility_id=? and episode_id=? order by revision",MAP,s.tenantId(),s.facilityId(),episode);
        if(history.isEmpty()) throw new ApiErrors.Missing();
        for(int i=0;i<history.size();i++){
            Command c=history.get(i).command();
            if(c.revision()!=i+1 || (c.retracted() && (i==0 || i!=history.size()-1)))
                throw new ApiErrors.Conflict();
        }
        return List.copyOf(history);
    }
    // Adapted HealthCore recorded-row counts: a recorded classification is NOT verified laboratory evidence.
    @Transactional(readOnly=true)
    public Snapshot snapshot(Scope s){
        DatabaseScope.bind(db,s);
        var rows=db.query("""
            with ranked as (
                select code_system,code_version,disease_code,recorded_classification,retracted,revision,
                    (btrim(code_system,?)='' or btrim(code_version,?)='' or btrim(disease_code,?)=''
                        or length(code_system)+regexp_count(code_system collate "C",?)>160
                        or length(code_version)+regexp_count(code_version collate "C",?)>80
                        or length(disease_code)+regexp_count(disease_code collate "C",?)>80
                        or btrim(actor,?)='' or length(actor)+regexp_count(actor collate "C",?)>255) as invalid_evidence,
                    row_number() over(partition by episode_id order by revision desc) as latest_rank,
                    count(*) over(partition by episode_id) as revision_count
                from episode_evidence where tenant_id=? and facility_id=?
            ), invalid_chain as (
                select 1 from ranked
                where revision::bigint<>revision_count-latest_rank+1
                    or (retracted and (latest_rank<>1 or revision=1))
                    or invalid_evidence
                limit 1
            )
            select code_system,code_version,disease_code,count(*) as n,
                count(*) filter (where recorded_classification='CONFIRMED') as confirmed,false as invalid
            from ranked where latest_rank=1 and not retracted
            group by code_system,code_version,disease_code
            union all
            select null,null,null,0::bigint,0::bigint,true where exists(select 1 from invalid_chain)
            order by code_system,code_version,disease_code
            """,(rs,i)->{
                if(rs.getBoolean("invalid")) throw new ApiErrors.Conflict();
                return new Count(rs.getString(1),rs.getString(2),rs.getString(3),rs.getLong(4),rs.getLong(5));
            },BLANK_CHARS,BLANK_CHARS,BLANK_CHARS,SUPPLEMENTARY,SUPPLEMENTARY,SUPPLEMENTARY,BLANK_CHARS,SUPPLEMENTARY,s.tenantId(),s.facilityId());
        return new Snapshot(List.copyOf(rows),"RECORDED_ROWS_ONLY_LAB_AND_ALERTS_UNVERIFIED");
    }
}

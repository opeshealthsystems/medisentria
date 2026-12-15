-- Preserve historical records and the existing parent-row serialization boundary.
-- Reject new malformed text and extensions of malformed historical chains.
-- Match EvidenceService/Scope Java whitespace and UTF-16 length semantics.
create or replace function public.require_next_episode_evidence_revision()
returns trigger language plpgsql set search_path = pg_catalog as $$
declare
    stored_count bigint;
    previous_revision integer;
    retracted_count bigint;
    retracted_revision integer;
    invalid_text_count bigint;
    blank_chars constant text := U&'\0009\000A\000B\000C\000D\001C\001D\001E\001F\0020\1680\2000\2001\2002\2003\2004\2005\2006\2008\2009\200A\2028\2029\205F\3000';
    supplementary constant text := U&'[\+010000-\+10FFFF]';
begin
    perform 1 from public.episode
        where tenant_id=new.tenant_id and facility_id=new.facility_id
          and episode_id=new.episode_id for update;
    if not found then
        raise exception 'Scoped episode required' using errcode='23503';
    end if;
    if btrim(new.code_system,blank_chars)='' or length(new.code_system)+regexp_count(new.code_system collate "C",supplementary)>160
            or btrim(new.code_version,blank_chars)='' or length(new.code_version)+regexp_count(new.code_version collate "C",supplementary)>80
            or btrim(new.disease_code,blank_chars)='' or length(new.disease_code)+regexp_count(new.disease_code collate "C",supplementary)>80
            or btrim(new.actor,blank_chars)='' or length(new.actor)+regexp_count(new.actor collate "C",supplementary)>255 then
        raise exception 'Invalid evidence text' using errcode='23514';
    end if;
    select count(*),max(revision),count(*) filter (where retracted),
           min(revision) filter (where retracted),
           count(*) filter (where btrim(code_system,blank_chars)='' or length(code_system)+regexp_count(code_system collate "C",supplementary)>160
            or btrim(code_version,blank_chars)='' or length(code_version)+regexp_count(code_version collate "C",supplementary)>80
            or btrim(disease_code,blank_chars)='' or length(disease_code)+regexp_count(disease_code collate "C",supplementary)>80
            or btrim(actor,blank_chars)='' or length(actor)+regexp_count(actor collate "C",supplementary)>255)
        into stored_count,previous_revision,retracted_count,retracted_revision,invalid_text_count
        from public.episode_evidence
        where tenant_id=new.tenant_id and facility_id=new.facility_id
          and episode_id=new.episode_id;
    if stored_count=0 then
        if new.revision<>1 or new.retracted then
            raise exception 'Invalid initial evidence revision' using errcode='23514';
        end if;
    elsif invalid_text_count<>0 or stored_count<>previous_revision or retracted_count>1
        or (retracted_count=1 and (retracted_revision=1 or retracted_revision<>previous_revision)) then
        raise exception 'Invalid historical evidence chain' using errcode='23514';
    elsif retracted_count<>0 or new.revision::bigint<>previous_revision::bigint+1 then
        raise exception 'Invalid next evidence revision' using errcode='23514';
    end if;
    return new;
end;
$$;

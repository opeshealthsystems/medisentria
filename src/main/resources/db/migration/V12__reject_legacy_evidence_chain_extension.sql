-- Preserve historical records and the existing parent-row serialization boundary.
-- Reject direct inserts into a structurally malformed pre-V11 evidence chain.
create or replace function public.require_next_episode_evidence_revision()
returns trigger language plpgsql set search_path = pg_catalog as $$
declare
    stored_count bigint;
    previous_revision integer;
    retracted_count bigint;
    retracted_revision integer;
begin
    perform 1 from public.episode
        where tenant_id=new.tenant_id and facility_id=new.facility_id
          and episode_id=new.episode_id for update;
    if not found then
        raise exception 'Scoped episode required' using errcode='23503';
    end if;
    select count(*),max(revision),count(*) filter (where retracted),
           min(revision) filter (where retracted)
        into stored_count,previous_revision,retracted_count,retracted_revision
        from public.episode_evidence
        where tenant_id=new.tenant_id and facility_id=new.facility_id
          and episode_id=new.episode_id;
    if stored_count=0 then
        if new.revision<>1 or new.retracted then
            raise exception 'Invalid initial evidence revision' using errcode='23514';
        end if;
    elsif stored_count<>previous_revision or retracted_count>1
        or (retracted_count=1 and (retracted_revision=1 or retracted_revision<>previous_revision)) then
        raise exception 'Invalid historical evidence chain' using errcode='23514';
    elsif retracted_count<>0 or new.revision::bigint<>previous_revision::bigint+1 then
        raise exception 'Invalid next evidence revision' using errcode='23514';
    end if;
    return new;
end;
$$;

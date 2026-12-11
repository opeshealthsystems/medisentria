-- Ported from PR #17 (originally build branch V11); main V11 is disease_surveillance and is not edited.
-- Serialize every evidence insert, including direct scoped SQL, with the same
-- parent lock used by EvidenceService. No historical rows are rewritten.
create function public.require_next_episode_evidence_revision()
returns trigger language plpgsql set search_path = pg_catalog as $$
declare
    previous_revision integer;
    previous_retracted boolean;
begin
    perform 1 from public.episode
        where tenant_id=new.tenant_id and facility_id=new.facility_id
          and episode_id=new.episode_id for update;
    if not found then
        raise exception 'Scoped episode required' using errcode='23503';
    end if;
    select revision,retracted into previous_revision,previous_retracted
        from public.episode_evidence
        where tenant_id=new.tenant_id and facility_id=new.facility_id
          and episode_id=new.episode_id
        order by revision desc limit 1;
    if not found then
        if new.revision<>1 or new.retracted then
            raise exception 'Invalid initial evidence revision' using errcode='23514';
        end if;
    elsif previous_retracted or new.revision::bigint<>previous_revision::bigint+1 then
        raise exception 'Invalid next evidence revision' using errcode='23514';
    end if;
    return new;
end;
$$;
create trigger require_next_evidence_revision before insert on public.episode_evidence
    for each row execute function public.require_next_episode_evidence_revision();

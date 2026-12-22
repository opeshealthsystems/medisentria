-- CORE-02 suspension enforcement. The lifecycle register rows (tl_*) belong to the registrar's tenant and row security hides them from the organisation they describe.
-- This append-only projection is what the described tenant can see: one row per activation, suspension or offboarding, naming the register that recorded it.
-- Only rows from the register named in deployment configuration (app.suspension.platform-register-tenant-id) have any effect; rows from other registers are ignored
-- at request time. A tenant can only insert rows under its own register id.
create table tenant_access_state (
 tenant_id uuid not null, seq bigint generated always as identity, register_tenant_id uuid not null,
 state varchar(12) not null check(state in ('ACTIVE','SUSPENDED','OFFBOARDED')), continuity_ref varchar(200),
 occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,register_tenant_id,seq)
);

-- Backfill events recorded before this migration. The migration owner is itself subject to FORCED row security, which would silently copy nothing, so force is lifted
-- for the owner inside this transaction only and restored immediately (the runtime login is not the owner and stays under row security throughout).
alter table tl_request no force row level security;
alter table tl_event no force row level security;
insert into tenant_access_state(tenant_id,register_tenant_id,state,continuity_ref,occurred_at)
 select r.provisioned_tenant_id, e.tenant_id, e.state, case when e.state='SUSPENDED' then e.secondary_ref end, e.occurred_at
 from tl_event e join tl_request r on r.tenant_id=e.tenant_id and r.request_id=e.request_id
 where e.state in ('ACTIVE','SUSPENDED','OFFBOARDED') order by e.seq;
alter table tl_request force row level security;
alter table tl_event force row level security;

alter table tenant_access_state enable row level security;
alter table tenant_access_state force row level security;
create policy tenant_access_state_scoped_select on tenant_access_state for select using (
 tenant_id=nullif(current_setting('medisentria.tenant_id',true),'')::uuid or register_tenant_id=nullif(current_setting('medisentria.tenant_id',true),'')::uuid);
create policy tenant_access_state_scoped_insert on tenant_access_state for insert with check (register_tenant_id=nullif(current_setting('medisentria.tenant_id',true),'')::uuid);
create trigger immutable_tenant_access_state before update or delete on tenant_access_state for each row execute function deny_evidence_mutation();
grant select, insert on public.tenant_access_state to medisentria_runtime;

create function project_tenant_access_state() returns trigger language plpgsql as $$
begin
 insert into public.tenant_access_state(tenant_id,register_tenant_id,state,continuity_ref,occurred_at)
  select r.provisioned_tenant_id, new.tenant_id, new.state, case when new.state='SUSPENDED' then new.secondary_ref end, new.occurred_at
  from public.tl_request r where r.tenant_id=new.tenant_id and r.request_id=new.request_id;
 return new;
end $$;
create trigger project_access_state after insert on tl_event for each row
 when (new.state in ('ACTIVE','SUSPENDED','OFFBOARDED')) execute function project_tenant_access_state();

-- CORE-03/CORE-15: a partner system that sends for a health facility names it. Live access is given, and goes on, only while that facility is open with a valid licence. Set at registration, never changed.
create table api_client_facility (
 tenant_id uuid not null, client_id uuid not null, facility_ref uuid not null, actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,client_id), foreign key(tenant_id,client_id) references api_client(tenant_id,client_id)
);
alter table api_client_facility enable row level security;
alter table api_client_facility force row level security;
create policy api_client_facility_scoped_select on api_client_facility for select using (tenant_id=nullif(current_setting('medisentria.tenant_id',true),'')::uuid);
create policy api_client_facility_scoped_insert on api_client_facility for insert with check (tenant_id=nullif(current_setting('medisentria.tenant_id',true),'')::uuid);
create trigger immutable_api_client_facility before update or delete on api_client_facility for each row execute function deny_evidence_mutation();
grant select, insert on public.api_client_facility to medisentria_runtime;

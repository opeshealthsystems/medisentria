-- MS-02 gap: record the published geography version that validated each population estimate's areas.
create table pop_version_geography (
 tenant_id uuid not null, version_id uuid not null, geography_version_id uuid not null, recorded_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,version_id),
 foreign key(tenant_id,version_id) references pop_version(tenant_id,version_id),
 foreign key(tenant_id,geography_version_id) references geography_version(tenant_id,version_id)
);
alter table pop_version_geography enable row level security;
alter table pop_version_geography force row level security;
create policy pop_version_geography_scoped_select on pop_version_geography for select using (tenant_id=nullif(current_setting('medisentria.tenant_id',true),'')::uuid);
create policy pop_version_geography_scoped_insert on pop_version_geography for insert with check (tenant_id=nullif(current_setting('medisentria.tenant_id',true),'')::uuid);
create trigger immutable_pop_version_geography before update or delete on pop_version_geography for each row execute function deny_evidence_mutation();
grant select, insert on public.pop_version_geography to medisentria_runtime;

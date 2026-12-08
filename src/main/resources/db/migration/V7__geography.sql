-- CORE-01 national administrative geography: immutable versions and units; publication is an event.
create table geography_version (
 tenant_id uuid not null, version_id uuid not null, country_code char(2) not null check(country_code='CM'),
 authority_ref varchar(200) not null, effective_from date not null, source_hash char(64) not null,
 imported_by varchar(255) not null, imported_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,version_id)
);
alter table geography_version enable row level security;
alter table geography_version force row level security;
create policy geography_version_scoped_select on geography_version for select using (tenant_id=nullif(current_setting('medisentria.tenant_id',true),'')::uuid);
create policy geography_version_scoped_insert on geography_version for insert with check (tenant_id=nullif(current_setting('medisentria.tenant_id',true),'')::uuid);
create trigger immutable_geography_version before update or delete on geography_version for each row execute function deny_evidence_mutation();
create table geography_unit (
 tenant_id uuid not null, version_id uuid not null, code varchar(40) not null,
 level varchar(12) not null check(level in ('REGION','DISTRICT','HEALTH_AREA')),
 name varchar(200) not null, parent_code varchar(40), valid_from date not null, valid_to date,
 primary key(tenant_id,version_id,code), check(valid_to is null or valid_to>valid_from),
 foreign key(tenant_id,version_id) references geography_version(tenant_id,version_id)
);
alter table geography_unit enable row level security;
alter table geography_unit force row level security;
create policy geography_unit_scoped_select on geography_unit for select using (tenant_id=nullif(current_setting('medisentria.tenant_id',true),'')::uuid);
create policy geography_unit_scoped_insert on geography_unit for insert with check (tenant_id=nullif(current_setting('medisentria.tenant_id',true),'')::uuid);
create trigger immutable_geography_unit before update or delete on geography_unit for each row execute function deny_evidence_mutation();
create table geography_event (
 tenant_id uuid not null, seq bigint generated always as identity, version_id uuid not null,
 state varchar(10) not null check(state in ('PUBLISHED')), actor varchar(255) not null, approval_ref varchar(200) not null,
 occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,version_id,state),
 foreign key(tenant_id,version_id) references geography_version(tenant_id,version_id)
);
alter table geography_event enable row level security;
alter table geography_event force row level security;
create policy geography_event_scoped_select on geography_event for select using (tenant_id=nullif(current_setting('medisentria.tenant_id',true),'')::uuid);
create policy geography_event_scoped_insert on geography_event for insert with check (tenant_id=nullif(current_setting('medisentria.tenant_id',true),'')::uuid);
create trigger immutable_geography_event before update or delete on geography_event for each row execute function deny_evidence_mutation();

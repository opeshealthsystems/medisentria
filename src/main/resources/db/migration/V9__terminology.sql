-- CORE-09 terminology releases: immutable content per (system, version); activation pointer is append-only.
create table terminology_release (
 tenant_id uuid not null, release_id uuid not null, system_uri varchar(200) not null, version varchar(80) not null,
 edition varchar(40) not null, source_licence varchar(200) not null, content_sha256 char(64) not null,
 imported_by varchar(255) not null, imported_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,release_id), unique(tenant_id,system_uri,version)
);
alter table terminology_release enable row level security;
alter table terminology_release force row level security;
create policy terminology_release_scoped_select on terminology_release for select using (tenant_id=nullif(current_setting('medisentria.tenant_id',true),'')::uuid);
create policy terminology_release_scoped_insert on terminology_release for insert with check (tenant_id=nullif(current_setting('medisentria.tenant_id',true),'')::uuid);
create trigger immutable_terminology_release before update or delete on terminology_release for each row execute function deny_evidence_mutation();
create table terminology_code (
 tenant_id uuid not null, release_id uuid not null, code varchar(60) not null, language varchar(8) not null,
 display varchar(500) not null,
 primary key(tenant_id,release_id,code,language),
 foreign key(tenant_id,release_id) references terminology_release(tenant_id,release_id)
);
alter table terminology_code enable row level security;
alter table terminology_code force row level security;
create policy terminology_code_scoped_select on terminology_code for select using (tenant_id=nullif(current_setting('medisentria.tenant_id',true),'')::uuid);
create policy terminology_code_scoped_insert on terminology_code for insert with check (tenant_id=nullif(current_setting('medisentria.tenant_id',true),'')::uuid);
create trigger immutable_terminology_code before update or delete on terminology_code for each row execute function deny_evidence_mutation();
create table terminology_mapping (
 tenant_id uuid not null, release_id uuid not null, from_code varchar(60) not null, to_system varchar(200) not null,
 to_code varchar(60) not null, evidence_ref varchar(200) not null,
 primary key(tenant_id,release_id,from_code,to_system,to_code),
 foreign key(tenant_id,release_id) references terminology_release(tenant_id,release_id)
);
alter table terminology_mapping enable row level security;
alter table terminology_mapping force row level security;
create policy terminology_mapping_scoped_select on terminology_mapping for select using (tenant_id=nullif(current_setting('medisentria.tenant_id',true),'')::uuid);
create policy terminology_mapping_scoped_insert on terminology_mapping for insert with check (tenant_id=nullif(current_setting('medisentria.tenant_id',true),'')::uuid);
create trigger immutable_terminology_mapping before update or delete on terminology_mapping for each row execute function deny_evidence_mutation();
create table terminology_active (
 tenant_id uuid not null, system_uri varchar(200) not null, seq bigint generated always as identity,
 release_id uuid not null, action varchar(10) not null check(action in ('PUBLISH','ROLLBACK')),
 previous_release_id uuid, approval_ref varchar(200) not null, content_sha256 char(64) not null,
 actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), foreign key(tenant_id,release_id) references terminology_release(tenant_id,release_id)
);
create index terminology_active_system on terminology_active(tenant_id,system_uri,seq);
alter table terminology_active enable row level security;
alter table terminology_active force row level security;
create policy terminology_active_scoped_select on terminology_active for select using (tenant_id=nullif(current_setting('medisentria.tenant_id',true),'')::uuid);
create policy terminology_active_scoped_insert on terminology_active for insert with check (tenant_id=nullif(current_setting('medisentria.tenant_id',true),'')::uuid);
create trigger immutable_terminology_active before update or delete on terminology_active for each row execute function deny_evidence_mutation();

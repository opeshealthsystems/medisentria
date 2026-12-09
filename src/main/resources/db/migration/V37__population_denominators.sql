-- MS-02 national denominator registry. A version is a labelled set of population estimates (area x age band x sex) with source, reference year, method and uncertainty.
-- It is proposed by a data steward and decided once by a different person; only APPROVED versions are denominators. A correction is a NEW version that names the one it supersedes.
-- Nothing is updated or deleted: every table is append-only with forced row level security. A zero estimate cannot be stored, so a denominator is never zero.
create table pop_version (
 tenant_id uuid not null, version_id uuid not null, reference_year integer not null check(reference_year between 1950 and 2100),
 kind varchar(10) not null check(kind in ('ESTIMATE','PROJECTION')), source varchar(200) not null, method varchar(500) not null, projection_method varchar(500),
 confidence_level numeric(4,1) not null check(confidence_level >= 50 and confidence_level <= 99.9),
 supersedes_version_id uuid, supersession_reason varchar(300), content_hash varchar(64) not null, line_count integer not null check(line_count >= 1),
 created_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,version_id),
 foreign key(tenant_id,supersedes_version_id) references pop_version(tenant_id,version_id),
 check((kind='PROJECTION') = (projection_method is not null)),
 check((supersedes_version_id is null) = (supersession_reason is null)),
 check(supersedes_version_id is distinct from version_id)
);
create table pop_line (
 tenant_id uuid not null, version_id uuid not null, area_code varchar(40) not null, age_band varchar(10) not null, sex varchar(6) not null check(sex in ('female','male','all')),
 population bigint not null check(population >= 1), ci_lower bigint not null check(ci_lower >= 0), ci_upper bigint not null,
 primary key(tenant_id,version_id,area_code,age_band,sex), foreign key(tenant_id,version_id) references pop_version(tenant_id,version_id),
 check(ci_lower <= population and population <= ci_upper)
);
create index pop_line_cell on pop_line(tenant_id,area_code,age_band,sex);
-- One decision per version; a decided version never changes state.
create table pop_event (
 tenant_id uuid not null, seq bigint generated always as identity, version_id uuid not null, state varchar(10) not null check(state in ('APPROVED','REJECTED')), approval_ref varchar(200) not null,
 actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(), primary key(tenant_id,seq), unique(tenant_id,version_id),
 foreign key(tenant_id,version_id) references pop_version(tenant_id,version_id)
);
do $$
declare t text;
begin
 foreach t in array array['pop_version','pop_line','pop_event'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

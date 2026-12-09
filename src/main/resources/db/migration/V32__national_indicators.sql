-- MS-33 national health indicators. An indicator definition is versioned DATA: a numerator figure, a denominator figure and optional exclusion figures, each naming a governed figure key
-- (never free expressions). A changed formula is a NEW version. Fixtures are stored samples with expected results; publication is by someone other than the author and only when every fixture passes.
-- A snapshot is the stored result per (indicator version, period). A missing, zero or fully excluded denominator is UNDEFINED, never zero. All tables are append-only.
create table ni_indicator (
 tenant_id uuid not null, indicator_id uuid not null, indicator_key varchar(60) not null, version integer not null check(version >= 1), name varchar(200) not null,
 numerator_key varchar(80) not null, denominator_key varchar(80) not null, exclusion_keys varchar(600) not null default '', scale varchar(10) not null check(scale in ('PERCENT','PER_1000')),
 unit varchar(60) not null, provenance varchar(500) not null, formula_hash varchar(64) not null, created_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,indicator_id), unique(tenant_id,indicator_key,version), check(numerator_key <> denominator_key)
);
create table ni_fixture (
 tenant_id uuid not null, indicator_id uuid not null, fixture_id uuid not null, label varchar(200) not null, numerator bigint check(numerator >= 0), denominator bigint check(denominator >= 0),
 exclusions bigint not null default 0 check(exclusions >= 0), expected_status varchar(10) not null check(expected_status in ('VALUE','UNDEFINED')), expected_value numeric(14,1),
 created_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(), primary key(tenant_id,fixture_id), foreign key(tenant_id,indicator_id) references ni_indicator(tenant_id,indicator_id),
 check((expected_status='VALUE' and expected_value is not null) or (expected_status='UNDEFINED' and expected_value is null))
);
create table ni_indicator_event (
 tenant_id uuid not null, seq bigint generated always as identity, indicator_id uuid not null, state varchar(10) not null check(state in ('PUBLISHED','REJECTED','RETIRED')), approval_ref varchar(200) not null,
 actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(), primary key(tenant_id,seq), foreign key(tenant_id,indicator_id) references ni_indicator(tenant_id,indicator_id)
);
create table ni_snapshot (
 tenant_id uuid not null, snapshot_id uuid not null, indicator_id uuid not null, period varchar(7) not null, status varchar(10) not null check(status in ('VALUE','UNDEFINED','SUPPRESSED')),
 numerator bigint, denominator bigint, excluded bigint, result_value numeric(14,1), definition_hash varchar(64) not null, small_cell_threshold integer not null, generated_by varchar(255) not null,
 created_at timestamptz not null default clock_timestamp(), primary key(tenant_id,snapshot_id), unique(tenant_id,indicator_id,period), foreign key(tenant_id,indicator_id) references ni_indicator(tenant_id,indicator_id),
 check((status='VALUE') = (result_value is not null))
);
create table ni_snapshot_source (
 tenant_id uuid not null, snapshot_id uuid not null, source varchar(40) not null, last_received timestamptz, freshness varchar(10) not null, primary key(tenant_id,snapshot_id,source),
 foreign key(tenant_id,snapshot_id) references ni_snapshot(tenant_id,snapshot_id)
);
do $$
declare t text;
begin
 foreach t in array array['ni_indicator','ni_fixture','ni_indicator_event','ni_snapshot','ni_snapshot_source'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

-- MS-29 geospatial epidemiology. A map snapshot is an aggregate by approved ADMINISTRATIVE AREA only: there is no coordinate, address or point column anywhere, so no
-- residential pin can be stored. A snapshot records the exact geography version it used (boundary history is retained because geography versions are immutable and the
-- snapshot keeps its own copy of area codes and names). Denominators come only from the approved population registry; a missing denominator leaves the rate undefined (null), never zero.
-- Disclosure (small-count suppression) is applied before anything is stored. All tables are append-only; state is the latest event.
create table map_snapshot (
 tenant_id uuid not null, snapshot_id uuid not null, geography_version_id uuid not null, geography_authority_ref varchar(200) not null, geography_effective_from date not null,
 area_level varchar(12) not null check(area_level in ('REGION','DISTRICT','HEALTH_AREA')),
 indicator_ref varchar(60) not null check(indicator_ref in ('CASE_SIGNALS_CLASSIFIED')), condition_code varchar(80),
 period_start date not null, period_end date not null, check(period_end>=period_start),
 population_year integer not null, small_count_threshold integer not null, definition_hash char(64) not null,
 unmapped_signals bigint not null check(unmapped_signals>=0), source_watermark timestamptz, created_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,snapshot_id),
 foreign key(tenant_id,geography_version_id) references geography_version(tenant_id,version_id)
);
create table map_cell (
 tenant_id uuid not null, snapshot_id uuid not null, area_code varchar(40) not null, area_name varchar(200) not null,
 numerator bigint check(numerator is null or numerator>=0), denominator bigint check(denominator is null or denominator>0), denominator_ref uuid,
 rate_per_100k numeric(12,2) check(rate_per_100k is null or rate_per_100k>=0), reporting_facilities integer not null check(reporting_facilities>=0),
 status varchar(20) not null check(status in ('OK','SUPPRESSED','UNDEFINED','NOT_AVAILABLE')),
 primary key(tenant_id,snapshot_id,area_code),
 foreign key(tenant_id,snapshot_id) references map_snapshot(tenant_id,snapshot_id)
);
create table map_event (
 tenant_id uuid not null, seq bigint generated always as identity, snapshot_id uuid not null, state varchar(10) not null check(state in ('APPROVED','REJECTED','EXPORTED')),
 reference varchar(200) not null, actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,snapshot_id,state),
 foreign key(tenant_id,snapshot_id) references map_snapshot(tenant_id,snapshot_id)
);
do $$
declare t text;
begin
 foreach t in array array['map_snapshot','map_cell','map_event'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

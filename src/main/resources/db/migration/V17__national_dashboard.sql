-- MS-01 national dashboard. The dashboard itself reads live aggregates; only reviewed snapshots are stored, so an export is exactly what a second
-- person approved, with the disclosure controls and the source watermarks that applied at the time. All tables are append-only.
create table dash_snapshot (
 tenant_id uuid not null, snapshot_id uuid not null, definition_version varchar(60) not null, recipient_ref varchar(200) not null, small_cell_threshold integer not null check(small_cell_threshold between 2 and 100),
 generated_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(), primary key(tenant_id,snapshot_id)
);
create table dash_snapshot_figure (
 tenant_id uuid not null, snapshot_id uuid not null, indicator_key varchar(80) not null, figure_value bigint check(figure_value is null or figure_value >= 0),
 status varchar(20) not null check(status in ('OK','NOT_CONFIGURED','SUPPRESSED')), primary key(tenant_id,snapshot_id,indicator_key),
 check((status='OK') = (figure_value is not null)), foreign key(tenant_id,snapshot_id) references dash_snapshot(tenant_id,snapshot_id)
);
create table dash_snapshot_feed (
 tenant_id uuid not null, snapshot_id uuid not null, source varchar(30) not null, last_received timestamptz, freshness varchar(10) not null check(freshness in ('FRESH','STALE','NO_DATA')),
 primary key(tenant_id,snapshot_id,source), foreign key(tenant_id,snapshot_id) references dash_snapshot(tenant_id,snapshot_id)
);
create table dash_snapshot_event (
 tenant_id uuid not null, seq bigint generated always as identity, snapshot_id uuid not null, state varchar(10) not null check(state in ('APPROVED','REJECTED')),
 limits_acknowledged boolean not null default false, approval_ref varchar(200) not null, actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), foreign key(tenant_id,snapshot_id) references dash_snapshot(tenant_id,snapshot_id)
);
create table dash_export (
 tenant_id uuid not null, seq bigint generated always as identity, snapshot_id uuid not null, exported_by varchar(255) not null, exported_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), foreign key(tenant_id,snapshot_id) references dash_snapshot(tenant_id,snapshot_id)
);
do $$
declare t text;
begin
 foreach t in array array['dash_snapshot','dash_snapshot_figure','dash_snapshot_feed','dash_snapshot_event','dash_export'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

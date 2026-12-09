-- CORE-18 reporting and export engine. An export is a reproducible aggregate snapshot (figures, disclosure controls, source watermarks, definition hash) for one period and
-- recipient. It is approved by someone other than its creator, submitted through the single outbound route, and reconciled against the receiver's receipt. A correction is a new
-- revision that supersedes the old one. Patient-level export is not available. All tables are append-only.
create table ex_export (
 tenant_id uuid not null, export_id uuid not null, period varchar(7) not null check(period ~ '^[0-9]{4}-(0[1-9]|1[0-2])$'), recipient_ref varchar(200) not null, indicator_set varchar(60) not null,
 definition_hash char(64) not null, revision integer not null check(revision > 0), supersedes uuid, created_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,export_id), unique(tenant_id,recipient_ref,period,revision)
);
create table ex_export_figure (
 tenant_id uuid not null, export_id uuid not null, indicator_key varchar(80) not null, figure_value bigint check(figure_value is null or figure_value >= 0),
 status varchar(20) not null check(status in ('OK','NOT_CONFIGURED','SUPPRESSED')), check((status='OK') = (figure_value is not null)),
 primary key(tenant_id,export_id,indicator_key), foreign key(tenant_id,export_id) references ex_export(tenant_id,export_id)
);
create table ex_export_source (
 tenant_id uuid not null, export_id uuid not null, source varchar(30) not null, last_received timestamptz, freshness varchar(10) not null, primary key(tenant_id,export_id,source), foreign key(tenant_id,export_id) references ex_export(tenant_id,export_id)
);
create table ex_export_event (
 tenant_id uuid not null, seq bigint generated always as identity, export_id uuid not null, state varchar(12) not null check(state in ('APPROVED','REJECTED','SENT','SEND_FAILED','RECONCILED')),
 reference varchar(200), actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(), primary key(tenant_id,seq), foreign key(tenant_id,export_id) references ex_export(tenant_id,export_id)
);
create table ex_attempt (
 tenant_id uuid not null, attempt_id uuid not null, export_id uuid not null, http_status integer not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,attempt_id), foreign key(tenant_id,export_id) references ex_export(tenant_id,export_id)
);
do $$
declare t text;
begin
 foreach t in array array['ex_export','ex_export_figure','ex_export_source','ex_export_event','ex_attempt'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

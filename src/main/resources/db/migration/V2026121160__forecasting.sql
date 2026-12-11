-- MS-30 epidemiological forecasting. A model is proposed with its documentation and held-out validation (recorded by a person), approved by a different person with step-up,
-- monitored against what happened, and can be suspended. A forecast run stores the model version, the input series with its source watermark and completeness, the horizon, the
-- prediction intervals and a fixed disclaimer. Nothing is updated or deleted: every table is append-only with forced row level security. A missing value is stored as an empty
-- field, never as zero, and a run cannot exist without a complete series.
create table fc_series (
 tenant_id uuid not null, series_id uuid not null, indicator_key varchar(60) not null, source varchar(20) not null, unit varchar(10) not null check(unit in ('WEEK','MONTH')),
 season_length integer not null check(season_length between 1 and 60), first_period date not null, description varchar(300) not null,
 value_text text not null, point_count integer not null check(point_count between 1 and 1000), missing_count integer not null check(missing_count between 0 and point_count),
 completeness_percent numeric(5,1) not null check(completeness_percent between 0 and 100), source_watermark timestamptz,
 content_hash varchar(64) not null, created_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,series_id)
);
create table fc_model (
 tenant_id uuid not null, model_id uuid not null, model_key varchar(60) not null, model_version varchar(30) not null, indicator_key varchar(60) not null,
 season_length integer not null check(season_length between 1 and 60), max_horizon integer not null check(max_horizon between 1 and 120),
 purpose varchar(500) not null, inputs varchar(500) not null, assumptions varchar(1000) not null, known_limits varchar(1000) not null,
 holdout_start date not null, holdout_end date not null, validation_mae numeric(16,4) not null check(validation_mae >= 0), validation_coverage numeric(5,1) not null check(validation_coverage between 0 and 100),
 validation_note varchar(500) not null, tolerance_mae numeric(16,4) not null check(tolerance_mae > 0),
 content_hash varchar(64) not null, created_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,model_id), check(holdout_end >= holdout_start)
);
-- The state of a model is derived from its events: APPROVED or REJECTED once, then SUSPENDED once (only after APPROVED, which the service enforces). A suspension names a reason.
create table fc_model_event (
 tenant_id uuid not null, seq bigint generated always as identity, model_id uuid not null, state varchar(10) not null check(state in ('APPROVED','REJECTED','SUSPENDED')),
 approval_ref varchar(200) not null, reason varchar(300), actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,model_id,state), foreign key(tenant_id,model_id) references fc_model(tenant_id,model_id),
 check(state <> 'SUSPENDED' or reason is not null)
);
create table fc_run (
 tenant_id uuid not null, run_id uuid not null, model_id uuid not null, series_id uuid not null, model_key varchar(60) not null, model_version varchar(30) not null,
 horizon integer not null check(horizon between 1 and 120), level_percent numeric(4,1) not null, point_text text not null, lower_text text not null, upper_text text not null,
 input_points integer not null check(input_points >= 1), completeness_percent numeric(5,1) not null check(completeness_percent = 100), source_watermark timestamptz,
 series_hash varchar(64) not null, disclaimer_code varchar(40) not null check(disclaimer_code = 'NOT_GUIDANCE'),
 content_hash varchar(64) not null, created_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,run_id), foreign key(tenant_id,model_id) references fc_model(tenant_id,model_id), foreign key(tenant_id,series_id) references fc_series(tenant_id,series_id)
);
-- What happened, compared with a past run. One comparison per run.
create table fc_monitoring (
 tenant_id uuid not null, monitoring_id uuid not null, run_id uuid not null, model_id uuid not null, actual_text text not null,
 mae numeric(16,4) not null check(mae >= 0), interval_coverage numeric(5,1) not null check(interval_coverage between 0 and 100), tolerance_mae numeric(16,4) not null, exceeds_tolerance boolean not null,
 content_hash varchar(64) not null, recorded_by varchar(255) not null, recorded_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,monitoring_id), unique(tenant_id,run_id), foreign key(tenant_id,run_id) references fc_run(tenant_id,run_id), foreign key(tenant_id,model_id) references fc_model(tenant_id,model_id)
);
create unique index fc_model_one_decision on fc_model_event(tenant_id,model_id) where state in ('APPROVED','REJECTED');
create index fc_run_model on fc_run(tenant_id,model_id,created_at desc);
create index fc_monitoring_model on fc_monitoring(tenant_id,model_id,recorded_at desc);
do $$
declare t text;
begin
 foreach t in array array['fc_series','fc_model','fc_model_event','fc_run','fc_monitoring'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

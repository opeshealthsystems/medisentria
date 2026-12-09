-- MS-06 outbreak detection. A threshold is governed data (approved by someone other than its author). An evaluation counts effective cases in a window against the
-- threshold and records how complete reporting was; a threshold signal is a signal for human review, never a confirmed outbreak, and low completeness never means
-- "no outbreak". One evaluation per threshold and day: a repeat returns the stored result. All tables are append-only.
create table od_threshold (
 tenant_id uuid not null, threshold_id uuid not null, condition_code varchar(80) not null, window_days integer not null check(window_days between 1 and 90), min_cases integer not null check(min_cases between 1 and 100000),
 min_completeness_percent integer not null check(min_completeness_percent between 1 and 100), version_label varchar(60) not null, proposed_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,threshold_id), unique(tenant_id,condition_code,version_label)
);
create table od_threshold_event (
 tenant_id uuid not null, seq bigint generated always as identity, threshold_id uuid not null, state varchar(10) not null check(state in ('APPROVED','REJECTED')), approval_ref varchar(200) not null, actor varchar(255) not null,
 occurred_at timestamptz not null default clock_timestamp(), primary key(tenant_id,seq), foreign key(tenant_id,threshold_id) references od_threshold(tenant_id,threshold_id)
);
create table od_evaluation (
 tenant_id uuid not null, evaluation_id uuid not null, threshold_id uuid not null, as_of date not null, window_start date not null, case_count integer not null, completeness_percent numeric(5,1),
 outcome varchar(30) not null check(outcome in ('THRESHOLD_EXCEEDED','BELOW_THRESHOLD','INCONCLUSIVE_LOW_COMPLETENESS')), evaluated_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,evaluation_id), unique(tenant_id,threshold_id,as_of), foreign key(tenant_id,threshold_id) references od_threshold(tenant_id,threshold_id)
);
create table od_review (
 tenant_id uuid not null, seq bigint generated always as identity, evaluation_id uuid not null, decision varchar(12) not null check(decision in ('INVESTIGATE','DISMISS')), reason_code varchar(100), actor varchar(255) not null,
 occurred_at timestamptz not null default clock_timestamp(), primary key(tenant_id,seq), unique(tenant_id,evaluation_id), foreign key(tenant_id,evaluation_id) references od_evaluation(tenant_id,evaluation_id),
 check(decision<>'DISMISS' or reason_code is not null)
);
do $$
declare t text;
begin
 foreach t in array array['od_threshold','od_threshold_event','od_evaluation','od_review'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

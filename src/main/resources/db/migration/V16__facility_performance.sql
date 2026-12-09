-- MS-36 facility surveillance performance. Obligations exist only for facilities that are active in the registry (eligible reporters).
-- "No report received" is a state of its own and is never turned into zero cases. All tables are append-only.
create table perf_obligation (
 tenant_id uuid not null, obligation_id uuid not null, facility_ref uuid not null, period varchar(7) not null check(period ~ '^[0-9]{4}-(0[1-9]|1[0-2])$'),
 expected_count integer not null check(expected_count between 1 and 1000), due_at timestamptz not null, registered_by varchar(255) not null,
 created_at timestamptz not null default clock_timestamp(), primary key(tenant_id,obligation_id), unique(tenant_id,facility_ref,period)
);
create table perf_receipt (
 tenant_id uuid not null, seq bigint generated always as identity, receipt_id uuid not null, obligation_id uuid not null, report_ref varchar(200) not null,
 reported_cases integer not null check(reported_cases >= 0), quality varchar(12) not null check(quality in ('COMPLETE','INCOMPLETE')),
 received_at timestamptz not null default clock_timestamp(), recorded_by varchar(255) not null,
 primary key(tenant_id,seq), unique(tenant_id,receipt_id), unique(tenant_id,obligation_id,report_ref), foreign key(tenant_id,obligation_id) references perf_obligation(tenant_id,obligation_id)
);
create table perf_task (
 tenant_id uuid not null, task_id uuid not null, obligation_id uuid not null, reason_code varchar(100) not null, assigned_to varchar(255) not null, created_by varchar(255) not null,
 created_at timestamptz not null default clock_timestamp(), primary key(tenant_id,task_id), foreign key(tenant_id,obligation_id) references perf_obligation(tenant_id,obligation_id)
);
create table perf_task_event (
 tenant_id uuid not null, seq bigint generated always as identity, task_id uuid not null, state varchar(10) not null check(state in ('DONE','VERIFIED','REOPENED')),
 evidence_ref varchar(200), actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), foreign key(tenant_id,task_id) references perf_task(tenant_id,task_id)
);
do $$
declare t text;
begin
 foreach t in array array['perf_obligation','perf_receipt','perf_task','perf_task_event'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

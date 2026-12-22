-- MS-36 reporting calendar. A rule says how many reports every active facility owes for a month and how many days after the month they are due. A second person approves it;
-- the newest approved rule whose first month has been reached is in force. Opening a month creates the ordinary perf_obligation rows. Append-only.
create table perf_calendar_rule (
 tenant_id uuid not null, rule_id uuid not null, first_period varchar(7) not null check(first_period ~ '^[0-9]{4}-(0[1-9]|1[0-2])$'),
 expected_count integer not null check(expected_count between 1 and 31), due_days integer not null check(due_days between 1 and 60), basis_ref varchar(200) not null,
 proposed_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(), primary key(tenant_id,rule_id)
);
create table perf_calendar_event (
 tenant_id uuid not null, seq bigint generated always as identity, rule_id uuid not null, state varchar(10) not null check(state in ('APPROVED','REJECTED')),
 approval_ref varchar(200) not null, actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,rule_id), foreign key(tenant_id,rule_id) references perf_calendar_rule(tenant_id,rule_id)
);
create table perf_calendar_opening (
 tenant_id uuid not null, seq bigint generated always as identity, period varchar(7) not null, rule_id uuid not null, created_count integer not null, actor varchar(255) not null,
 occurred_at timestamptz not null default clock_timestamp(), primary key(tenant_id,seq), foreign key(tenant_id,rule_id) references perf_calendar_rule(tenant_id,rule_id)
);
do $$
declare t text;
begin
 foreach t in array array['perf_calendar_rule','perf_calendar_event','perf_calendar_opening'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;
create index perf_obligation_facility_period on perf_obligation(tenant_id,facility_ref,period);

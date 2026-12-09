-- CORE-20 data quality. Issues are detected by governed checks over source records and are never fixed by overwriting the source: the owner corrects
-- the source through its own workflow, and an issue is resolved only when a different person has had the check recalculated and it passes.
-- All tables are append-only; an issue's state is derived from its latest event.
create table dq_issue (
 tenant_id uuid not null, issue_id uuid not null, rule_code varchar(40) not null check(rule_code in ('TIMELINESS_REPORT_OVERDUE','VALIDITY_LICENCE_EXPIRED')),
 source_ref varchar(200) not null, severity varchar(10) not null check(severity in ('HIGH','MEDIUM')), observed varchar(120) not null, detected_by varchar(255) not null,
 created_at timestamptz not null default clock_timestamp(), primary key(tenant_id,issue_id), unique(tenant_id,rule_code,source_ref,observed)
);
create table dq_issue_event (
 tenant_id uuid not null, seq bigint generated always as identity, issue_id uuid not null, state varchar(12) not null check(state in ('ASSIGNED','CORRECTED','RESOLVED','REOPENED')),
 owner_subject varchar(255), correction_ref varchar(200), actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), foreign key(tenant_id,issue_id) references dq_issue(tenant_id,issue_id)
);
do $$
declare t text;
begin
 foreach t in array array['dq_issue','dq_issue_event'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

-- MS-09 laboratory surveillance. A result version is received as FINAL or AMENDED and is only evidence once a different person verifies it. The effective result for a specimen and test is the
-- latest VERIFIED version; an unverified result never confirms a case and never counts in positivity. Positivity needs an approved denominator (approved by someone other than its author).
-- All tables are append-only.
create table lab_result (
 tenant_id uuid not null, result_id uuid not null, specimen_ref varchar(200) not null, test_code varchar(80) not null, system_uri varchar(200) not null, method_code varchar(80) not null,
 result_value varchar(200) not null, interpretation varchar(14) not null check(interpretation in ('POSITIVE','NEGATIVE','INDETERMINATE')), result_kind varchar(8) not null check(result_kind in ('FINAL','AMENDED')),
 source_version integer not null check(source_version >= 1), received_by varchar(255) not null, received_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,result_id), unique(tenant_id,specimen_ref,test_code,source_version)
);
create table lab_result_event (
 tenant_id uuid not null, seq bigint generated always as identity, result_id uuid not null, state varchar(10) not null check(state in ('VERIFIED','REJECTED')), reason_code varchar(100), actor varchar(255) not null,
 occurred_at timestamptz not null default clock_timestamp(), primary key(tenant_id,seq), unique(tenant_id,result_id), foreign key(tenant_id,result_id) references lab_result(tenant_id,result_id),
 check(state<>'REJECTED' or reason_code is not null)
);
create table lab_episode_link (
 tenant_id uuid not null, seq bigint generated always as identity, result_id uuid not null, episode_id uuid not null, actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,result_id), foreign key(tenant_id,result_id) references lab_result(tenant_id,result_id), foreign key(tenant_id,episode_id) references disease_episode(tenant_id,episode_id)
);
create table lab_denominator (
 tenant_id uuid not null, denominator_id uuid not null, test_code varchar(80) not null, period char(7) not null check(period ~ '^[0-9]{4}-(0[1-9]|1[0-2])$'), tests_performed integer not null check(tests_performed between 1 and 100000000),
 basis_ref varchar(200) not null, proposed_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(), primary key(tenant_id,denominator_id), unique(tenant_id,test_code,period)
);
create table lab_denominator_event (
 tenant_id uuid not null, seq bigint generated always as identity, denominator_id uuid not null, state varchar(10) not null check(state in ('APPROVED','REJECTED')), approval_ref varchar(200) not null, actor varchar(255) not null,
 occurred_at timestamptz not null default clock_timestamp(), primary key(tenant_id,seq), unique(tenant_id,denominator_id), foreign key(tenant_id,denominator_id) references lab_denominator(tenant_id,denominator_id)
);
do $$
declare t text;
begin
 foreach t in array array['lab_result','lab_result_event','lab_episode_link','lab_denominator','lab_denominator_event'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

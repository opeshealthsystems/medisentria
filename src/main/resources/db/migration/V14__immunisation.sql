-- MS-11 immunisation. The schedule is data approved by a second person; nothing is invented in code. People are registered through the
-- adapted HealthCore Fellegi-Sunter matcher so one person never becomes two records. Every table is append-only; a dose is withdrawn by a
-- void event, never edited, and only active (not voided) doses are ever counted.
create table imm_schedule (
 tenant_id uuid not null, schedule_id uuid not null, name varchar(200) not null, version_label varchar(80) not null, proposed_by varchar(255) not null,
 created_at timestamptz not null default clock_timestamp(), primary key(tenant_id,schedule_id), unique(tenant_id,version_label)
);
create table imm_schedule_dose (
 tenant_id uuid not null, schedule_id uuid not null, vaccine_code varchar(60) not null, dose_number integer not null check(dose_number between 1 and 20),
 min_age_days integer not null check(min_age_days between 0 and 36500), min_interval_days integer check(min_interval_days between 0 and 3650),
 due_days integer not null check(due_days between 0 and 36500), overdue_grace_days integer not null check(overdue_grace_days between 0 and 3650),
 primary key(tenant_id,schedule_id,vaccine_code,dose_number), foreign key(tenant_id,schedule_id) references imm_schedule(tenant_id,schedule_id)
);
create table imm_schedule_event (
 tenant_id uuid not null, seq bigint generated always as identity, schedule_id uuid not null, state varchar(10) not null check(state in ('APPROVED','REJECTED')),
 actor varchar(255) not null, approval_ref varchar(200), occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), foreign key(tenant_id,schedule_id) references imm_schedule(tenant_id,schedule_id)
);
create table imm_person (
 tenant_id uuid not null, person_id uuid not null, family_name varchar(120) not null, given_name varchar(120) not null, birth_date date not null,
 gender varchar(20) not null, phone varchar(40), family_key varchar(20) not null, created_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,person_id)
);
create index imm_person_block on imm_person(tenant_id,family_key);
create index imm_person_birth on imm_person(tenant_id,birth_date);
create table imm_registration (
 tenant_id uuid not null, seq bigint generated always as identity, request_id uuid not null, fingerprint varchar(64) not null,
 outcome varchar(8) not null check(outcome in ('CREATED','MATCHED')), person_id uuid not null, score numeric(5,3),
 decision varchar(10) not null check(decision in ('NONE','SAME','DIFFERENT')), reason_code varchar(100), actor varchar(255) not null,
 occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,request_id), foreign key(tenant_id,person_id) references imm_person(tenant_id,person_id)
);
create table imm_dose (
 tenant_id uuid not null, dose_id uuid not null, person_id uuid not null, schedule_id uuid not null, vaccine_code varchar(60) not null, dose_number integer not null,
 administered_at timestamptz not null, batch_ref varchar(120), facility_ref varchar(120) not null,
 source varchar(16) not null check(source in ('ADMINISTERED','SOURCE_EVIDENCE')), evidence_ref varchar(200) not null, recorded_by varchar(255) not null,
 created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,dose_id), foreign key(tenant_id,person_id) references imm_person(tenant_id,person_id), foreign key(tenant_id,schedule_id) references imm_schedule(tenant_id,schedule_id)
);
create index imm_dose_person on imm_dose(tenant_id,person_id,vaccine_code,dose_number);
create table imm_dose_void (
 tenant_id uuid not null, seq bigint generated always as identity, dose_id uuid not null, reason_code varchar(100) not null, actor varchar(255) not null,
 occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,dose_id), foreign key(tenant_id,dose_id) references imm_dose(tenant_id,dose_id)
);
create table imm_unknown_history (
 tenant_id uuid not null, seq bigint generated always as identity, event_id uuid not null, person_id uuid not null, vaccine_code varchar(60) not null,
 reason_code varchar(100) not null, actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,event_id), foreign key(tenant_id,person_id) references imm_person(tenant_id,person_id)
);
do $$
declare t text;
begin
 foreach t in array array['imm_schedule','imm_schedule_dose','imm_schedule_event','imm_person','imm_registration','imm_dose','imm_dose_void','imm_unknown_history'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

-- MS-13 vaccine safety and adverse events (AEFI). A report records a patient link, an exposure and an onset time. The exposure is either a vaccination dose (imm_dose, by id) or explicitly
-- unknown; it is never guessed. Association (temporal) and causality are separate: causality exists only in aefi_assessment, written by an assessor who is neither the submitter nor the
-- triager, using a recognised category. Status is derived from append-only events; an official outcome update is a new event, never an overwrite. All tables are append-only.
create table aefi_report (
 tenant_id uuid not null, report_id uuid not null, report_ref varchar(60) not null, patient_link varchar(255) not null,
 exposure varchar(12) not null check(exposure in ('LINKED_DOSE','UNKNOWN')), dose_id uuid, vaccine_code varchar(60),
 onset_time timestamptz not null, event_code varchar(60) not null, seriousness varchar(11) not null check(seriousness in ('SERIOUS','NON_SERIOUS')),
 association varchar(14) not null check(association in ('TEMPORAL_ONLY','UNKNOWN_EXPOSURE')),
 submitted_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,report_id), unique(tenant_id,report_ref),
 foreign key(tenant_id,dose_id) references imm_dose(tenant_id,dose_id),
 check((exposure='LINKED_DOSE' and dose_id is not null and vaccine_code is not null and association='TEMPORAL_ONLY') or (exposure='UNKNOWN' and dose_id is null and association='UNKNOWN_EXPOSURE'))
);
create table aefi_triage (
 tenant_id uuid not null, seq bigint generated always as identity, report_id uuid not null, urgency varchar(7) not null check(urgency in ('URGENT','ROUTINE')), reason_code varchar(100) not null,
 actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,report_id), foreign key(tenant_id,report_id) references aefi_report(tenant_id,report_id)
);
create table aefi_assignment (
 tenant_id uuid not null, seq bigint generated always as identity, report_id uuid not null, assessor varchar(255) not null, actor varchar(255) not null,
 occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,report_id), foreign key(tenant_id,report_id) references aefi_report(tenant_id,report_id)
);
create table aefi_assessment (
 tenant_id uuid not null, seq bigint generated always as identity, report_id uuid not null,
 causality varchar(20) not null check(causality in ('CONSISTENT_WITH_VACCINE','INDETERMINATE','COINCIDENTAL','UNCLASSIFIABLE')),
 review_ref varchar(200) not null, actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,report_id), foreign key(tenant_id,report_id) references aefi_report(tenant_id,report_id)
);
create table aefi_outcome (
 tenant_id uuid not null, outcome_id uuid not null, seq bigint generated always as identity, report_id uuid not null,
 outcome varchar(12) not null check(outcome in ('RECOVERED','RECOVERING','NOT_RECOVERED','SEQUELAE','DIED','UNKNOWN')),
 review_ref varchar(200) not null, actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,outcome_id), unique(tenant_id,seq), foreign key(tenant_id,report_id) references aefi_report(tenant_id,report_id)
);
do $$
declare t text;
begin
 foreach t in array array['aefi_report','aefi_triage','aefi_assignment','aefi_assessment','aefi_outcome'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

-- MS-20 Child health and nutrition. Append-only; state is derived from the latest event.
-- No nutritional classification is ever entered by hand: a classification is only produced from a VERIFIED measurement against an APPROVED
-- age-specific criteria set (governed configuration anchored to the MS-35 pack active for programme 'child-health'). Units and method are required.
create table ch_criteria_set (
 tenant_id uuid not null, criteria_id uuid not null, version_label varchar(60) not null, content_hash varchar(64) not null,
 proposed_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,criteria_id), unique(tenant_id,version_label)
);
create table ch_criteria_rule (
 tenant_id uuid not null, criteria_id uuid not null, line_no int not null,
 measurement_code varchar(60) not null, unit varchar(16) not null, measurement_method varchar(60) not null,
 min_age_months int not null check(min_age_months>=0), max_age_months int not null check(max_age_months<=216),
 lower_bound numeric(10,3), upper_bound numeric(10,3), classification varchar(60) not null,
 primary key(tenant_id,criteria_id,line_no), check(min_age_months<=max_age_months), check(lower_bound is not null or upper_bound is not null),
 foreign key(tenant_id,criteria_id) references ch_criteria_set(tenant_id,criteria_id)
);
create table ch_criteria_decision (
 tenant_id uuid not null, seq bigint generated always as identity, criteria_id uuid not null,
 decision varchar(16) not null check(decision in ('APPROVED','REJECTED')), pack_id uuid, approval_ref varchar(200) not null,
 actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,criteria_id),
 foreign key(tenant_id,criteria_id) references ch_criteria_set(tenant_id,criteria_id),
 foreign key(tenant_id,pack_id) references pk_pack(tenant_id,pack_id)
);
create table ch_child (
 tenant_id uuid not null, child_id uuid not null, family_name varchar(120) not null, given_name varchar(120) not null,
 birth_date date not null, gender varchar(16) not null, family_key varchar(64) not null, area_code varchar(60) not null,
 immunisation_person_id uuid, created_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,child_id),
 foreign key(tenant_id,immunisation_person_id) references imm_person(tenant_id,person_id)
);
create index ch_child_key on ch_child(tenant_id,family_key);
create table ch_registration (
 tenant_id uuid not null, request_id uuid not null, fingerprint varchar(64) not null, outcome varchar(16) not null check(outcome in ('CREATED','MATCHED')),
 child_id uuid not null, score double precision not null, actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,request_id), foreign key(tenant_id,child_id) references ch_child(tenant_id,child_id)
);
create table ch_measurement (
 tenant_id uuid not null, seq bigint generated always as identity, measurement_id uuid not null, child_id uuid not null,
 measurement_code varchar(60) not null, measurement numeric(10,3) not null, unit varchar(16) not null, measurement_method varchar(60) not null,
 source_evidence varchar(200) not null, measured_on date not null, age_at_event_months int not null check(age_at_event_months>=0),
 actor varchar(255) not null, recorded_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,measurement_id),
 foreign key(tenant_id,child_id) references ch_child(tenant_id,child_id)
);
create table ch_measurement_verification (
 tenant_id uuid not null, seq bigint generated always as identity, measurement_id uuid not null,
 decision varchar(16) not null check(decision in ('VERIFIED','REJECTED')), reason_code varchar(60) not null,
 actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,measurement_id),
 foreign key(tenant_id,measurement_id) references ch_measurement(tenant_id,measurement_id)
);
create table ch_evaluation (
 tenant_id uuid not null, seq bigint generated always as identity, evaluation_id uuid not null, measurement_id uuid not null, criteria_id uuid not null,
 line_no int, classification varchar(60) not null, actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,evaluation_id), unique(tenant_id,measurement_id,criteria_id),
 foreign key(tenant_id,measurement_id) references ch_measurement(tenant_id,measurement_id),
 foreign key(tenant_id,criteria_id) references ch_criteria_set(tenant_id,criteria_id)
);
create table ch_referral (
 tenant_id uuid not null, seq bigint generated always as identity, referral_id uuid not null, evaluation_id uuid not null,
 referral_ref varchar(200) not null, assignee varchar(255) not null, due_on date not null, actor varchar(255) not null,
 occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,referral_id), unique(tenant_id,evaluation_id), unique(tenant_id,referral_ref),
 foreign key(tenant_id,evaluation_id) references ch_evaluation(tenant_id,evaluation_id)
);
create table ch_referral_outcome (
 tenant_id uuid not null, seq bigint generated always as identity, referral_id uuid not null,
 outcome varchar(20) not null check(outcome in ('COMPLETED','NOT_COMPLETED','DECLINED')), reason_code varchar(60) not null,
 actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,referral_id),
 foreign key(tenant_id,referral_id) references ch_referral(tenant_id,referral_id)
);
do $$
declare t text;
begin
 foreach t in array array['ch_criteria_set','ch_criteria_rule','ch_criteria_decision','ch_child','ch_registration','ch_measurement','ch_measurement_verification','ch_evaluation','ch_referral','ch_referral_outcome'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

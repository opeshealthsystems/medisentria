-- MS-18 Noncommunicable diseases programme. No diagnosis is held or inferred here: an enrolment is made by an assigned clinician, links a
-- care plan reference and points at an episode the shared episode engine already counts as CONFIRMED (a screening or suspected result alone
-- is refused), under the programme pack (MS-35) active for programme 'ncd'. Longitudinal detail is restricted to the programme officer and the
-- clinicians assigned to the record. Everything is append-only; state is derived from the latest event.
create table ncd_enrolment (
 tenant_id uuid not null, record_id uuid not null, episode_id uuid not null, pack_id uuid not null,
 enrolment_ref varchar(200) not null, care_plan_ref varchar(200) not null, created_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,record_id), unique(tenant_id,episode_id), unique(tenant_id,enrolment_ref),
 foreign key(tenant_id,episode_id) references disease_episode(tenant_id,episode_id),
 foreign key(tenant_id,pack_id) references pk_pack(tenant_id,pack_id)
);
create table ncd_monitoring (
 tenant_id uuid not null, seq bigint generated always as identity, monitoring_id uuid not null, record_id uuid not null,
 kind varchar(32) not null check(kind in ('MONITORING_VISIT','BLOOD_PRESSURE_CONTROL','GLYCAEMIC_CONTROL','OUTCOME')),
 source_evidence varchar(200) not null, result_code varchar(60) not null, occurred_on timestamptz not null,
 actor varchar(255) not null, recorded_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,monitoring_id),
 foreign key(tenant_id,record_id) references ncd_enrolment(tenant_id,record_id)
);
create table ncd_monitoring_review (
 tenant_id uuid not null, seq bigint generated always as identity, monitoring_id uuid not null,
 decision varchar(16) not null check(decision in ('VERIFIED','REJECTED')), reason_code varchar(60) not null,
 actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,monitoring_id),
 foreign key(tenant_id,monitoring_id) references ncd_monitoring(tenant_id,monitoring_id)
);
create table ncd_follow_up (
 tenant_id uuid not null, seq bigint generated always as identity, assignment_id uuid not null, record_id uuid not null,
 assignee varchar(255) not null, due_on date not null, reason_code varchar(60) not null,
 actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,assignment_id),
 foreign key(tenant_id,record_id) references ncd_enrolment(tenant_id,record_id)
);
do $$
declare t text;
begin
 foreach t in array array['ncd_enrolment','ncd_monitoring','ncd_monitoring_review','ncd_follow_up'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

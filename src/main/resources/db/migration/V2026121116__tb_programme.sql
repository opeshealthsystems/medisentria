-- MS-16 tuberculosis programme. No diagnosis and no treatment regimen is held here: an enrolment points at an episode the shared episode
-- engine already counts as CONFIRMED (a human decision), under the programme pack (MS-35) active for programme 'tuberculosis'.
-- A record is held by exactly one facility at a time; a transfer moves it only when a different person acknowledges it, so it is never
-- counted at two facilities. Everything is append-only; state is derived from the latest event.
create table tb_enrolment (
 tenant_id uuid not null, record_id uuid not null, episode_id uuid not null, pack_id uuid not null,
 enrolment_ref varchar(200) not null, facility_ref varchar(200) not null, created_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,record_id), unique(tenant_id,episode_id), unique(tenant_id,enrolment_ref),
 foreign key(tenant_id,episode_id) references disease_episode(tenant_id,episode_id),
 foreign key(tenant_id,pack_id) references pk_pack(tenant_id,pack_id)
);
create table tb_milestone (
 tenant_id uuid not null, seq bigint generated always as identity, milestone_id uuid not null, record_id uuid not null,
 kind varchar(32) not null check(kind in ('DIAGNOSTIC_TEST','TREATMENT_START','FOLLOW_UP_VISIT','OUTCOME')),
 source_evidence varchar(200) not null, result_code varchar(60) not null, occurred_on timestamptz not null,
 actor varchar(255) not null, recorded_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,milestone_id),
 foreign key(tenant_id,record_id) references tb_enrolment(tenant_id,record_id)
);
create table tb_milestone_verification (
 tenant_id uuid not null, seq bigint generated always as identity, milestone_id uuid not null,
 decision varchar(16) not null check(decision in ('VERIFIED','REJECTED')), reason_code varchar(60) not null,
 actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,milestone_id),
 foreign key(tenant_id,milestone_id) references tb_milestone(tenant_id,milestone_id)
);
create table tb_transfer (
 tenant_id uuid not null, seq bigint generated always as identity, transfer_id uuid not null, record_id uuid not null,
 transfer_ref varchar(200) not null, from_facility varchar(200) not null, to_facility varchar(200) not null,
 actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,transfer_id), unique(tenant_id,transfer_ref), check(from_facility<>to_facility),
 foreign key(tenant_id,record_id) references tb_enrolment(tenant_id,record_id)
);
create table tb_transfer_acknowledgement (
 tenant_id uuid not null, seq bigint generated always as identity, transfer_id uuid not null,
 decision varchar(16) not null check(decision in ('ACCEPTED','DECLINED')), reason_code varchar(60) not null,
 actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,transfer_id),
 foreign key(tenant_id,transfer_id) references tb_transfer(tenant_id,transfer_id)
);
create table tb_follow_up (
 tenant_id uuid not null, seq bigint generated always as identity, assignment_id uuid not null, record_id uuid not null,
 assignee varchar(255) not null, due_on date not null, reason_code varchar(60) not null,
 actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,assignment_id),
 foreign key(tenant_id,record_id) references tb_enrolment(tenant_id,record_id)
);
do $$
declare t text;
begin
 foreach t in array array['tb_enrolment','tb_milestone','tb_milestone_verification','tb_transfer','tb_transfer_acknowledgement','tb_follow_up'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

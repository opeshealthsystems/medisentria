-- MS-19 Maternal and neonatal health. Sensitive: only the maternal_health purpose reads these tables through the service.
-- No mother-child identity and no pregnancy date is assumed: people are registered through the HealthCore matcher, a newborn link is proposed
-- with a source evidence reference and counts only after a different person verifies it, and an expected delivery date is stored only with its
-- stated basis (never derived). Everything is append-only; state is derived from the latest event.
create table mn_person (
 tenant_id uuid not null, person_id uuid not null, family_name varchar(120) not null, given_name varchar(120) not null, birth_date date not null,
 gender varchar(10) not null, phone varchar(20), family_key varchar(40) not null, created_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,person_id)
);
create index mn_person_key on mn_person(tenant_id,family_key);
create table mn_registration (
 tenant_id uuid not null, request_id uuid not null, fingerprint varchar(64) not null, outcome varchar(16) not null check(outcome in ('CREATED','MATCHED')),
 person_id uuid not null, score double precision not null, decision varchar(16) not null, reason_code varchar(60), actor varchar(255) not null,
 occurred_at timestamptz not null default clock_timestamp(), primary key(tenant_id,request_id),
 foreign key(tenant_id,person_id) references mn_person(tenant_id,person_id)
);
create table mn_episode (
 tenant_id uuid not null, episode_id uuid not null, mother_id uuid not null, pack_id uuid not null, episode_ref varchar(200) not null,
 expected_delivery date, expected_delivery_basis varchar(20) check(expected_delivery_basis in ('ULTRASOUND','LMP_REPORTED','CLINICAL_ESTIMATE')),
 proposed_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 check((expected_delivery is null) = (expected_delivery_basis is null)),
 primary key(tenant_id,episode_id), unique(tenant_id,episode_ref),
 foreign key(tenant_id,mother_id) references mn_person(tenant_id,person_id),
 foreign key(tenant_id,pack_id) references pk_pack(tenant_id,pack_id)
);
create table mn_episode_event (
 tenant_id uuid not null, seq bigint generated always as identity, episode_id uuid not null,
 state varchar(16) not null check(state in ('APPROVED','REJECTED','CLOSED')), reason_code varchar(60) not null,
 actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(), primary key(tenant_id,seq),
 foreign key(tenant_id,episode_id) references mn_episode(tenant_id,episode_id)
);
create table mn_newborn_link (
 tenant_id uuid not null, link_id uuid not null, episode_id uuid not null, newborn_id uuid not null, evidence_ref varchar(200) not null,
 proposed_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,link_id),
 foreign key(tenant_id,episode_id) references mn_episode(tenant_id,episode_id),
 foreign key(tenant_id,newborn_id) references mn_person(tenant_id,person_id)
);
-- Not unique: a rejected link stays as append-only evidence and a replacement proposal for the same episode and newborn is allowed.
-- One live (unreviewed or verified) link per newborn is enforced in MaternalService under a per-newborn advisory lock.
create index mn_newborn_link_newborn_idx on mn_newborn_link(tenant_id,newborn_id);
create table mn_newborn_link_review (
 tenant_id uuid not null, seq bigint generated always as identity, link_id uuid not null,
 decision varchar(16) not null check(decision in ('VERIFIED','REJECTED')), reason_code varchar(60) not null,
 actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(), primary key(tenant_id,seq), unique(tenant_id,link_id),
 foreign key(tenant_id,link_id) references mn_newborn_link(tenant_id,link_id)
);
create table mn_service_event (
 tenant_id uuid not null, seq bigint generated always as identity, event_id uuid not null, episode_id uuid not null,
 service_code varchar(32) not null check(service_code in ('ANC_VISIT','DELIVERY','POSTNATAL_MOTHER','POSTNATAL_NEWBORN')),
 visit_ref varchar(200) not null, newborn_id uuid, outcome varchar(32) not null, event_time timestamptz not null,
 actor varchar(255) not null, recorded_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,event_id),
 foreign key(tenant_id,episode_id) references mn_episode(tenant_id,episode_id),
 foreign key(tenant_id,newborn_id) references mn_person(tenant_id,person_id)
);
create table mn_service_verification (
 tenant_id uuid not null, seq bigint generated always as identity, event_id uuid not null,
 decision varchar(16) not null check(decision in ('VERIFIED','REJECTED')), reason_code varchar(60) not null,
 actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(), primary key(tenant_id,seq), unique(tenant_id,event_id),
 foreign key(tenant_id,event_id) references mn_service_event(tenant_id,event_id)
);
create table mn_referral (
 tenant_id uuid not null, seq bigint generated always as identity, referral_id uuid not null, episode_id uuid not null,
 reason_code varchar(60) not null, destination_ref varchar(200) not null, actor varchar(255) not null,
 occurred_at timestamptz not null default clock_timestamp(), primary key(tenant_id,seq), unique(tenant_id,referral_id),
 foreign key(tenant_id,episode_id) references mn_episode(tenant_id,episode_id)
);
do $$
declare t text;
begin
 foreach t in array array['mn_person','mn_registration','mn_episode','mn_episode_event','mn_newborn_link','mn_newborn_link_review','mn_service_event','mn_service_verification','mn_referral'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

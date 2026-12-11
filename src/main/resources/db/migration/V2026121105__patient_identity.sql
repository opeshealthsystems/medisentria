-- CORE-05 patient identity and MPI (local adapter). Source patient records are registered per source namespace; possible duplicates are scored by the
-- already-integrated HealthCore Fellegi-Sunter matcher (third_party/healthcore, also used by MS-11) and stored as candidates for human review. Nothing is
-- ever merged automatically, whatever the score. A PatientLink groups source records; membership is derived from the latest append-only membership event.
-- A merge or an unmerge (split repair) is proposed by one identity steward against the link versions it saw, and approved or rejected by a different steward
-- with step-up; approval checks the versions are unchanged and records downstream correction notices (recorded, not sent). A pseudonymous national link is
-- attached only where a privacy officer has recorded a permit for every source namespace in the link. The national MPI itself stays with OHN (adapter only).
-- All tables are append-only with forced row-level security.
create table mpi_record (
 tenant_id uuid not null, record_id uuid not null, source_namespace varchar(80) not null, source_patient_ref varchar(120) not null,
 identifier_issuer varchar(80) not null, identifier_value varchar(120) not null, family_name varchar(120) not null, given_name varchar(120) not null,
 birth_date date not null, gender varchar(7) not null check(gender in ('female','male','other','unknown')), phone varchar(20), family_key varchar(8) not null,
 fingerprint varchar(64) not null, registered_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,record_id), unique(tenant_id,source_namespace,source_patient_ref)
);
create index mpi_record_identifier on mpi_record(tenant_id,identifier_issuer,identifier_value);
create index mpi_record_blocking on mpi_record(tenant_id,family_key);
create index mpi_record_birth on mpi_record(tenant_id,birth_date);
create table mpi_candidate (
 tenant_id uuid not null, candidate_id uuid not null, record_a uuid not null, record_b uuid not null, score numeric(4,3) not null check(score between 0 and 1),
 classification varchar(15) not null check(classification in ('AUTO_MATCH','PROBABLE_REVIEW','IDENTIFIER_ONLY')), match_evidence varchar(400) not null,
 matcher_ref varchar(80) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,candidate_id), unique(tenant_id,record_a,record_b), check(record_a<>record_b),
 foreign key(tenant_id,record_a) references mpi_record(tenant_id,record_id), foreign key(tenant_id,record_b) references mpi_record(tenant_id,record_id)
);
create table mpi_candidate_review (
 tenant_id uuid not null, seq bigint generated always as identity, candidate_id uuid not null, decision varchar(13) not null check(decision='NOT_DUPLICATE'),
 reason_code varchar(60) not null, actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,candidate_id), foreign key(tenant_id,candidate_id) references mpi_candidate(tenant_id,candidate_id)
);
create table mpi_change (
 tenant_id uuid not null, change_id uuid not null, kind varchar(7) not null check(kind in ('MERGE','UNMERGE')), candidate_id uuid, target_link uuid not null,
 other_link uuid not null, record_id uuid, target_version integer not null check(target_version>=1), other_version integer, reason_code varchar(60) not null,
 evidence_ref varchar(200) not null, proposed_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,change_id), check(target_link<>other_link),
 check((kind='MERGE' and candidate_id is not null and record_id is null and other_version is not null) or (kind='UNMERGE' and candidate_id is null and record_id is not null and other_version is null)),
 foreign key(tenant_id,candidate_id) references mpi_candidate(tenant_id,candidate_id), foreign key(tenant_id,record_id) references mpi_record(tenant_id,record_id)
);
create table mpi_change_decision (
 tenant_id uuid not null, seq bigint generated always as identity, change_id uuid not null, decision varchar(8) not null check(decision in ('APPROVED','REJECTED')),
 reason_code varchar(60) not null, actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,change_id), foreign key(tenant_id,change_id) references mpi_change(tenant_id,change_id)
);
create table mpi_membership (
 tenant_id uuid not null, seq bigint generated always as identity, record_id uuid not null, link_id uuid not null, change_id uuid, actor varchar(255) not null,
 occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), foreign key(tenant_id,record_id) references mpi_record(tenant_id,record_id), foreign key(tenant_id,change_id) references mpi_change(tenant_id,change_id)
);
create index mpi_membership_record on mpi_membership(tenant_id,record_id,seq);
create index mpi_membership_link on mpi_membership(tenant_id,link_id);
create table mpi_correction (
 tenant_id uuid not null, correction_id uuid not null, change_id uuid not null, record_id uuid not null, from_link uuid not null, to_link uuid not null,
 state varchar(17) not null check(state='RECORDED_NOT_SENT'), created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,correction_id), foreign key(tenant_id,change_id) references mpi_change(tenant_id,change_id), foreign key(tenant_id,record_id) references mpi_record(tenant_id,record_id)
);
create table mpi_national_permit (
 tenant_id uuid not null, permit_id uuid not null, source_namespace varchar(80) not null, permit_ref varchar(200) not null, actor varchar(255) not null,
 created_at timestamptz not null default clock_timestamp(), primary key(tenant_id,permit_id), unique(tenant_id,source_namespace)
);
create table mpi_national_link (
 tenant_id uuid not null, link_id uuid not null, national_pseudonym varchar(120) not null, actor varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,link_id), unique(tenant_id,national_pseudonym)
);
do $$
declare t text;
begin
 foreach t in array array['mpi_record','mpi_candidate','mpi_candidate_review','mpi_change','mpi_change_decision','mpi_membership','mpi_correction','mpi_national_permit','mpi_national_link'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

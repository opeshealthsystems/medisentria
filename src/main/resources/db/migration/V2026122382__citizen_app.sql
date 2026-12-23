-- Citizen app: a person's own record on their phone. A health centre links the account with a one-time code; nothing here is ever changed, only added.
create table mh_code (
 tenant_id uuid not null, code_id uuid not null, person_id uuid not null, code_hash char(64) not null, expires_at timestamptz not null, issued_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,code_id), unique(tenant_id,code_hash), foreign key(tenant_id,person_id) references imm_person(tenant_id,person_id)
);
create table mh_account (
 tenant_id uuid not null, account_id uuid not null, seq bigint generated always as identity, subject varchar(255) not null, person_id uuid not null, code_id uuid not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,account_id), unique(tenant_id,code_id), foreign key(tenant_id,person_id) references imm_person(tenant_id,person_id), foreign key(tenant_id,code_id) references mh_code(tenant_id,code_id)
);
create index mh_account_subject on mh_account(tenant_id,subject,seq);
create index mh_account_person on mh_account(tenant_id,person_id,seq);
create table mh_family (
 tenant_id uuid not null, seq bigint generated always as identity, guardian_id uuid not null, child_id uuid not null, state varchar(8) not null check(state in ('LINKED','ENDED')), evidence_ref varchar(200) not null, actor varchar(255) not null,
 occurred_at timestamptz not null default clock_timestamp(), primary key(tenant_id,seq), check(guardian_id<>child_id),
 foreign key(tenant_id,guardian_id) references imm_person(tenant_id,person_id), foreign key(tenant_id,child_id) references imm_person(tenant_id,person_id)
);
create index mh_family_guardian on mh_family(tenant_id,guardian_id,child_id,seq);
create table mh_preference (
 tenant_id uuid not null, seq bigint generated always as identity, account_id uuid not null, region_code varchar(40), due boolean not null, notices boolean not null, answers boolean not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), foreign key(tenant_id,account_id) references mh_account(tenant_id,account_id)
);
create index mh_preference_account on mh_preference(tenant_id,account_id,seq);
create table mh_centre (
 tenant_id uuid not null, seq bigint generated always as identity, facility_id uuid not null, name varchar(120) not null, place varchar(120) not null, days varchar(30) not null check(days ~ '^(MON|TUE|WED|THU|FRI|SAT|SUN)(,(MON|TUE|WED|THU|FRI|SAT|SUN))*$'),
 opens time not null, closes time not null, vaccines varchar(300) not null, listed boolean not null, actor varchar(255) not null, created_at timestamptz not null default clock_timestamp(), primary key(tenant_id,seq), check(closes>opens)
);
create index mh_centre_facility on mh_centre(tenant_id,facility_id,seq);
create table mh_notice (
 tenant_id uuid not null, notice_id uuid not null, seq bigint generated always as identity, title_en varchar(120) not null, title_fr varchar(120) not null, body_en varchar(2000) not null, body_fr varchar(2000) not null, region_code varchar(40),
 valid_until date not null, proposed_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(), primary key(tenant_id,notice_id)
);
create table mh_notice_event (
 tenant_id uuid not null, seq bigint generated always as identity, notice_id uuid not null, state varchar(10) not null check(state in ('APPROVED','REJECTED','WITHDRAWN')), actor varchar(255) not null, approval_ref varchar(200) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,notice_id,state), foreign key(tenant_id,notice_id) references mh_notice(tenant_id,notice_id)
);
-- account_id is empty when the person chose to send without their name.
create table mh_concern (
 tenant_id uuid not null, concern_id uuid not null, account_id uuid, kind varchar(20) not null check(kind in ('PEOPLE_SICK','ANIMALS','BIRDS','CROPS','WATER','OTHER')), region_code varchar(40) not null, place varchar(200) not null, since date not null,
 how_many varchar(10) not null check(how_many in ('1_TO_4','5_TO_10','OVER_10','UNKNOWN')), details varchar(1000), created_at timestamptz not null default clock_timestamp(), primary key(tenant_id,concern_id), foreign key(tenant_id,account_id) references mh_account(tenant_id,account_id)
);
create table mh_concern_event (
 tenant_id uuid not null, seq bigint generated always as identity, concern_id uuid not null, state varchar(10) not null check(state in ('READ','REFERRED','CLOSED')), reference varchar(200), actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,concern_id,state), foreign key(tenant_id,concern_id) references mh_concern(tenant_id,concern_id)
);
create table mh_correction (
 tenant_id uuid not null, correction_id uuid not null, account_id uuid not null, person_id uuid not null, field varchar(12) not null check(field in ('NAME','BIRTH_DATE','SEX','DOSE','ACCESS','OTHER')), wanted varchar(500) not null, proof varchar(200) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,correction_id), foreign key(tenant_id,account_id) references mh_account(tenant_id,account_id), foreign key(tenant_id,person_id) references imm_person(tenant_id,person_id)
);
create table mh_correction_event (
 tenant_id uuid not null, seq bigint generated always as identity, correction_id uuid not null, state varchar(8) not null check(state in ('DONE','REFUSED')), actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,correction_id), foreign key(tenant_id,correction_id) references mh_correction(tenant_id,correction_id)
);
-- about: a question to a centre, or the conversation that belongs to a concern or a correction (same id).
create table mh_thread (
 tenant_id uuid not null, thread_id uuid not null, account_id uuid not null, about varchar(10) not null check(about in ('CENTRE','CONCERN','CORRECTION')), facility_id uuid, topic varchar(120) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,thread_id), foreign key(tenant_id,account_id) references mh_account(tenant_id,account_id), check((about='CENTRE')=(facility_id is not null))
);
create index mh_thread_account on mh_thread(tenant_id,account_id,created_at);
create table mh_message (
 tenant_id uuid not null, message_id uuid not null, seq bigint generated always as identity, thread_id uuid not null, from_staff boolean not null, author varchar(255) not null, body varchar(1000) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,message_id), foreign key(tenant_id,thread_id) references mh_thread(tenant_id,thread_id)
);
create index mh_message_thread on mh_message(tenant_id,thread_id,seq);
create table mh_seen (
 tenant_id uuid not null, seq bigint generated always as identity, thread_id uuid not null, message_seq bigint not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,thread_id,message_seq), foreign key(tenant_id,thread_id) references mh_thread(tenant_id,thread_id)
);
do $$
declare t text;
begin
 foreach t in array array['mh_code','mh_account','mh_family','mh_preference','mh_centre','mh_notice','mh_notice_event','mh_concern','mh_concern_event','mh_correction','mh_correction_event','mh_thread','mh_message','mh_seen'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;
-- "Who looked at my record" and the limit on wrong codes read the audit trail by record and by person.
create index audit_event_resource on audit_event(tenant_id,resource_ref,seq);
create index audit_event_actor on audit_event(tenant_id,actor,action,occurred_at);

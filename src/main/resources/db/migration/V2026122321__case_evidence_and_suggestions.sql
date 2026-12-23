-- MS-03/MS-05/MS-09: case evidence checked against laboratory results held here, and suggested case signals. Append-only.
-- The facility a result was received at (null for results received before this migration: a facility-scoped reader is then told that nothing matches).
alter table lab_result add column facility_id uuid;
create index lab_result_specimen on lab_result(tenant_id,specimen_ref);
-- A verified result the laboratory takes back. No older version becomes effective again: a new amendment must be received and verified.
create table lab_result_withdrawal (
 tenant_id uuid not null, seq bigint generated always as identity, result_id uuid not null, reason_code varchar(100) not null, actor varchar(255) not null,
 occurred_at timestamptz not null default clock_timestamp(), primary key(tenant_id,seq), unique(tenant_id,result_id), foreign key(tenant_id,result_id) references lab_result(tenant_id,result_id)
);
-- Which laboratory code and result suggests which condition. Proposed by one person, approved by another; the newest approved version of a link governs, and an ended one suggests nothing.
create table lab_condition_link (
 tenant_id uuid not null, link_id uuid not null, system_uri varchar(200) not null, test_code varchar(80) not null, interpretation varchar(14) not null check(interpretation in ('POSITIVE','INDETERMINATE')),
 code_system varchar(160) not null, code_version varchar(80) not null, condition_code varchar(80) not null, basis_ref varchar(200) not null, link_version integer not null check(link_version>=1),
 proposed_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(), primary key(tenant_id,link_id), unique(tenant_id,system_uri,test_code,interpretation,link_version)
);
create table lab_condition_link_event (
 tenant_id uuid not null, seq bigint generated always as identity, link_id uuid not null, state varchar(10) not null check(state in ('APPROVED','REJECTED','ENDED')), approval_ref varchar(200) not null, actor varchar(255) not null,
 occurred_at timestamptz not null default clock_timestamp(), primary key(tenant_id,seq), unique(tenant_id,link_id,state), foreign key(tenant_id,link_id) references lab_condition_link(tenant_id,link_id)
);
create table case_suggestion (
 tenant_id uuid not null, suggestion_id uuid not null, result_id uuid not null, link_id uuid not null, facility_id uuid, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,suggestion_id), unique(tenant_id,result_id), foreign key(tenant_id,result_id) references lab_result(tenant_id,result_id), foreign key(tenant_id,link_id) references lab_condition_link(tenant_id,link_id)
);
create table case_suggestion_event (
 tenant_id uuid not null, seq bigint generated always as identity, suggestion_id uuid not null, state varchar(10) not null check(state in ('ACCEPTED','DISMISSED')), signal_id uuid, reason_code varchar(100), actor varchar(255) not null,
 occurred_at timestamptz not null default clock_timestamp(), primary key(tenant_id,seq), unique(tenant_id,suggestion_id), check((state='ACCEPTED')=(signal_id is not null)), check((state='DISMISSED')=(reason_code is not null)),
 foreign key(tenant_id,suggestion_id) references case_suggestion(tenant_id,suggestion_id), foreign key(tenant_id,signal_id) references case_signal(tenant_id,signal_id)
);
-- What a person decided after looking at changed or conflicting evidence. basis identifies exactly the evidence they saw: when it changes again, a new review is asked for.
create table case_evidence_review (
 tenant_id uuid not null, review_id uuid not null, signal_id uuid not null, basis varchar(64) not null, decision varchar(20) not null check(decision in ('CASE_STANDS','CASE_TO_CHANGE')), reason_code varchar(100) not null,
 actor varchar(255) not null, created_at timestamptz not null default clock_timestamp(), primary key(tenant_id,review_id), foreign key(tenant_id,signal_id) references case_signal(tenant_id,signal_id)
);
create index case_evidence_review_signal on case_evidence_review(tenant_id,signal_id,created_at);
do $$
declare t text;
begin
 foreach t in array array['lab_result_withdrawal','lab_condition_link','lab_condition_link_event','case_suggestion','case_suggestion_event','case_evidence_review'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

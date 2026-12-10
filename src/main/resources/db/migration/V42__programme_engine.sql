-- Shared governed programme engine (first used by MS-15 HIV/AIDS and MS-16 tuberculosis; later programmes are added as configuration, not as copies).
-- A programme is a registry entry. Its content (milestone codes, outcome codes, indicator definitions) is a DEFINITION VERSION proposed by one person and decided once by a different person;
-- it points at an ACTIVE programme pack (MS-35) or an APPROVED case policy and never copies it. Enrolment, assignment, events, follow-ups, transfers and reconciliations are append-only:
-- state is derived from the latest events and nothing is updated or deleted. No table stores a name, a dose or a regimen. All tables have forced row level security.
create table pe_programme (
 tenant_id uuid not null, programme_ref varchar(40) not null check(programme_ref ~ '^[a-z][a-z0-9-]{1,38}$'),
 created_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,programme_ref)
);
create table pe_definition (
 tenant_id uuid not null, definition_id uuid not null, programme_ref varchar(40) not null, version_label varchar(60) not null,
 name_en varchar(120) not null, name_fr varchar(120) not null,
 source_kind varchar(6) not null check(source_kind in ('PACK','POLICY')), pack_id uuid, policy_id uuid,
 requires_episode boolean not null, synthetic boolean not null,
 proposed_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,definition_id), unique(tenant_id,programme_ref,version_label),
 foreign key(tenant_id,programme_ref) references pe_programme(tenant_id,programme_ref),
 foreign key(tenant_id,pack_id) references pk_pack(tenant_id,pack_id),
 foreign key(tenant_id,policy_id) references case_policy(tenant_id,policy_id),
 check((source_kind='PACK' and pack_id is not null and policy_id is null) or (source_kind='POLICY' and policy_id is not null and pack_id is null))
);
create table pe_definition_event (
 tenant_id uuid not null, seq bigint generated always as identity, definition_id uuid not null, state varchar(10) not null check(state in ('APPROVED','REJECTED')),
 approval_ref varchar(200) not null, actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,definition_id), foreign key(tenant_id,definition_id) references pe_definition(tenant_id,definition_id)
);
-- Typed code lists of a definition. Labels are configuration data in both languages. The list a code belongs to decides where it may be recorded.
create table pe_code (
 tenant_id uuid not null, definition_id uuid not null, list_kind varchar(9) not null check(list_kind in ('MILESTONE','OUTCOME')), code varchar(60) not null check(code ~ '^[A-Z][A-Z0-9_]{1,59}$'),
 label_en varchar(160) not null, label_fr varchar(160) not null, requires_evidence boolean not null, ordinal integer not null check(ordinal >= 0),
 primary key(tenant_id,definition_id,list_kind,code), foreign key(tenant_id,definition_id) references pe_definition(tenant_id,definition_id)
);
-- An indicator is a ratio over recorded events with an explicit numerator, denominator and exclusions (comma separated terms: ENROLLED, M:code, O:code, O:*, S:status).
create table pe_indicator (
 tenant_id uuid not null, definition_id uuid not null, indicator_key varchar(60) not null check(indicator_key ~ '^[a-z][a-z0-9_]{1,59}$'),
 label_en varchar(200) not null, label_fr varchar(200) not null, numerator varchar(400) not null, denominator varchar(400) not null, exclusions varchar(400) not null, ordinal integer not null check(ordinal >= 0),
 primary key(tenant_id,definition_id,indicator_key), foreign key(tenant_id,definition_id) references pe_definition(tenant_id,definition_id)
);
create table pe_enrolment (
 tenant_id uuid not null, seq bigint generated always as identity, enrolment_id uuid not null, programme_ref varchar(40) not null, definition_id uuid not null, policy_version varchar(160) not null,
 patient_link varchar(255) not null, episode_id uuid, facility_ref varchar(200) not null, enrolled_on date not null, source_evidence varchar(200) not null,
 transferred_from_enrolment_id uuid, created_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,enrolment_id), unique(tenant_id,seq),
 foreign key(tenant_id,programme_ref) references pe_programme(tenant_id,programme_ref), foreign key(tenant_id,definition_id) references pe_definition(tenant_id,definition_id),
 foreign key(tenant_id,episode_id) references disease_episode(tenant_id,episode_id), foreign key(tenant_id,transferred_from_enrolment_id) references pe_enrolment(tenant_id,enrolment_id),
 check(transferred_from_enrolment_id is distinct from enrolment_id)
);
-- One episode is enrolled once; a transfer-in re-uses the episode but names the enrolment it continues.
create unique index pe_enrolment_episode_once on pe_enrolment(tenant_id,programme_ref,episode_id) where episode_id is not null and transferred_from_enrolment_id is null;
create index pe_enrolment_patient on pe_enrolment(tenant_id,programme_ref,patient_link);
create table pe_assignment (
 tenant_id uuid not null, seq bigint generated always as identity, assignment_id uuid not null, enrolment_id uuid not null, clinician varchar(255) not null, actor varchar(255) not null,
 occurred_at timestamptz not null default clock_timestamp(), primary key(tenant_id,seq), unique(tenant_id,assignment_id), foreign key(tenant_id,enrolment_id) references pe_enrolment(tenant_id,enrolment_id)
);
-- Milestones, outcomes and explicit loss to follow-up. The code is checked against the definition's lists by the service; evidence is a reference, never content.
create table pe_event (
 tenant_id uuid not null, seq bigint generated always as identity, event_id uuid not null, enrolment_id uuid not null,
 kind varchar(18) not null check(kind in ('MILESTONE','OUTCOME','LOST_TO_FOLLOW_UP')), code varchar(60) not null, evidence_ref varchar(200), occurred_on date not null, reason_code varchar(60),
 actor varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,event_id), foreign key(tenant_id,enrolment_id) references pe_enrolment(tenant_id,enrolment_id),
 check(kind<>'LOST_TO_FOLLOW_UP' or evidence_ref is not null)
);
create index pe_event_enrolment on pe_event(tenant_id,enrolment_id,seq);
create table pe_followup (
 tenant_id uuid not null, followup_id uuid not null, enrolment_id uuid not null, assigned_to varchar(255) not null, due_on date not null, reason_code varchar(60) not null,
 created_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,followup_id), foreign key(tenant_id,enrolment_id) references pe_enrolment(tenant_id,enrolment_id)
);
create table pe_followup_done (
 tenant_id uuid not null, seq bigint generated always as identity, followup_id uuid not null, outcome_ref varchar(200) not null, actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,followup_id), foreign key(tenant_id,followup_id) references pe_followup(tenant_id,followup_id)
);
-- A transfer changes nothing until the named receiver acknowledges it; the acknowledgement creates the receiving enrolment, so a person is never counted twice.
create table pe_transfer (
 tenant_id uuid not null, transfer_id uuid not null, enrolment_id uuid not null, to_actor varchar(255) not null, to_facility_ref varchar(200) not null, reason_code varchar(60) not null,
 actor varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,transfer_id), foreign key(tenant_id,enrolment_id) references pe_enrolment(tenant_id,enrolment_id), check(actor<>to_actor)
);
create table pe_transfer_ack (
 tenant_id uuid not null, seq bigint generated always as identity, transfer_id uuid not null, new_enrolment_id uuid not null, actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,transfer_id), unique(tenant_id,new_enrolment_id),
 foreign key(tenant_id,transfer_id) references pe_transfer(tenant_id,transfer_id), foreign key(tenant_id,new_enrolment_id) references pe_enrolment(tenant_id,enrolment_id)
);
-- Review of a recorded outcome by someone other than the person who recorded it. One decision per outcome event; a corrected outcome is a new event and is reviewed again.
create table pe_reconciliation (
 tenant_id uuid not null, seq bigint generated always as identity, reconciliation_id uuid not null, enrolment_id uuid not null, event_id uuid not null,
 decision varchar(9) not null check(decision in ('CONFIRMED','DISPUTED')), reason_code varchar(60) not null, actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,reconciliation_id), unique(tenant_id,event_id),
 foreign key(tenant_id,enrolment_id) references pe_enrolment(tenant_id,enrolment_id), foreign key(tenant_id,event_id) references pe_event(tenant_id,event_id)
);
do $$
declare t text;
begin
 foreach t in array array['pe_programme','pe_definition','pe_definition_event','pe_code','pe_indicator','pe_enrolment','pe_assignment','pe_event','pe_followup','pe_followup_done','pe_transfer','pe_transfer_ack','pe_reconciliation'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

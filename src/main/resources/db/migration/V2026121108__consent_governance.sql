-- CORE-08 consent and information governance. MEDISENTRIA keeps a ProcessingPolicy register (lawful purpose, controller, legal basis, scope, recipient,
-- retention, version) and a LOCAL CACHE of consent or legal-mandate evidence whose authority is OHN (binding reuse decision: EXCLUDE; adapter and cache only).
-- Invariants: consent is never a substitute for a statutory basis and is never blanket; activation is reviewed by someone other than the author with step-up;
-- a withdrawal creates one propagation notice per recipient that stays pending until the recipient acknowledges; an erasure request never deletes lawful
-- evidence (it can only be restricted or refused). All tables are append-only; state is derived from the latest event.
create table ig_policy (
 tenant_id uuid not null, policy_id uuid not null, policy_ref varchar(60) not null, version int not null check(version>=1), purpose_code varchar(60) not null,
 controller_ref varchar(200) not null, legal_basis varchar(20) not null check(legal_basis in ('STATUTE','LEGAL_MANDATE','PUBLIC_TASK','CONSENT')),
 statutory_ref varchar(200), statutory_required boolean not null, scope_ref varchar(200) not null, recipient_ref varchar(200) not null, retention_policy varchar(60) not null,
 created_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,policy_id), unique(tenant_id,policy_ref,version),
 check(legal_basis not in ('STATUTE','LEGAL_MANDATE') or statutory_ref is not null), check(not statutory_required or legal_basis in ('STATUTE','LEGAL_MANDATE'))
);
create table ig_policy_state (
 tenant_id uuid not null, seq bigint generated always as identity, policy_id uuid not null, state varchar(10) not null check(state in ('ACTIVE','SUSPENDED','RETIRED')),
 approval_ref varchar(200) not null, actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), foreign key(tenant_id,policy_id) references ig_policy(tenant_id,policy_id)
);
create table ig_consent (
 tenant_id uuid not null, consent_id uuid not null, policy_id uuid not null, subject_ref varchar(200) not null, evidence_kind varchar(14) not null check(evidence_kind in ('CONSENT','LEGAL_MANDATE')),
 source_system varchar(10) not null check(source_system in ('OHN')), source_ref varchar(200) not null, recorded_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,consent_id), unique(tenant_id,source_system,source_ref), foreign key(tenant_id,policy_id) references ig_policy(tenant_id,policy_id)
);
create table ig_withdrawal (
 tenant_id uuid not null, seq bigint generated always as identity, consent_id uuid not null, source_ref varchar(200) not null, actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,consent_id), foreign key(tenant_id,consent_id) references ig_consent(tenant_id,consent_id)
);
create table ig_notice (
 tenant_id uuid not null, notice_id uuid not null, consent_id uuid not null, recipient_ref varchar(200) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,notice_id), unique(tenant_id,consent_id,recipient_ref), foreign key(tenant_id,consent_id) references ig_consent(tenant_id,consent_id)
);
create table ig_notice_ack (
 tenant_id uuid not null, seq bigint generated always as identity, notice_id uuid not null, receipt_ref varchar(200) not null, actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,notice_id), foreign key(tenant_id,notice_id) references ig_notice(tenant_id,notice_id)
);
create table ig_rights_case (
 tenant_id uuid not null, case_id uuid not null, policy_id uuid not null, subject_ref varchar(200) not null, case_type varchar(12) not null check(case_type in ('ACCESS','ERASURE','RESTRICTION','OBJECTION')),
 opened_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,case_id), foreign key(tenant_id,policy_id) references ig_policy(tenant_id,policy_id)
);
create table ig_rights_decision (
 tenant_id uuid not null, seq bigint generated always as identity, case_id uuid not null, outcome varchar(26) not null check(outcome in ('FULFILLED','RESTRICTED','REFUSED_LAWFUL_EVIDENCE')),
 decision_ref varchar(200) not null, actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,case_id), foreign key(tenant_id,case_id) references ig_rights_case(tenant_id,case_id)
);
do $$
declare t text;
begin
 foreach t in array array['ig_policy','ig_policy_state','ig_consent','ig_withdrawal','ig_notice','ig_notice_ack','ig_rights_case','ig_rights_decision'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

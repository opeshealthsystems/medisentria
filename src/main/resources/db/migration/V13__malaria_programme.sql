-- MS-10 malaria programme. A programme definition only points at an APPROVED surveillance case policy (exact code system, version and code):
-- no case definition is invented here. A malaria record links one episode that is currently CONFIRMED by the shared episode engine.
-- All tables are append-only; current state is derived from the latest event. No treatment dose field exists by design.
create table malaria_definition (
 tenant_id uuid not null, definition_id uuid not null, policy_id uuid not null, proposed_by varchar(255) not null,
 created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,definition_id), unique(tenant_id,policy_id),
 foreign key(tenant_id,policy_id) references case_policy(tenant_id,policy_id)
);
create table malaria_definition_event (
 tenant_id uuid not null, seq bigint generated always as identity, definition_id uuid not null,
 state varchar(10) not null check(state in ('APPROVED','REJECTED')), actor varchar(255) not null, approval_ref varchar(200),
 occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), foreign key(tenant_id,definition_id) references malaria_definition(tenant_id,definition_id)
);
create table malaria_record (
 tenant_id uuid not null, record_id uuid not null, episode_id uuid not null, definition_id uuid not null, created_by varchar(255) not null,
 created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,record_id), unique(tenant_id,episode_id),
 foreign key(tenant_id,episode_id) references disease_episode(tenant_id,episode_id),
 foreign key(tenant_id,definition_id) references malaria_definition(tenant_id,definition_id)
);
create table malaria_evidence (
 tenant_id uuid not null, seq bigint generated always as identity, evidence_id uuid not null, record_id uuid not null,
 kind varchar(12) not null check(kind in ('TEST','TREATMENT','PREVENTION','OUTCOME','FOLLOW_UP')),
 evidence_ref varchar(200) not null, result_code varchar(60) not null, occurred_on timestamptz not null, actor varchar(255) not null,
 recorded_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,evidence_id),
 foreign key(tenant_id,record_id) references malaria_record(tenant_id,record_id)
);
create index malaria_evidence_record on malaria_evidence(tenant_id,record_id,seq);
create table malaria_reconciliation (
 tenant_id uuid not null, seq bigint generated always as identity, reconciliation_id uuid not null, record_id uuid not null,
 decision varchar(16) not null check(decision in ('RECURRENCE','NEW_ILLNESS','FOLLOW_UP_DONE')), related_record_id uuid,
 reason_code varchar(100) not null, actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,reconciliation_id),
 foreign key(tenant_id,record_id) references malaria_record(tenant_id,record_id),
 foreign key(tenant_id,related_record_id) references malaria_record(tenant_id,record_id)
);
do $$
declare t text;
begin
 foreach t in array array['malaria_definition','malaria_definition_event','malaria_record','malaria_evidence','malaria_reconciliation'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

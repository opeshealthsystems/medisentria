-- CORE-10 workflow engine. A definition is a finite state machine of named states and role-guarded transitions: no executable expressions.
-- It is approved by someone other than its author; every running instance is pinned to the exact definition it started on.
-- All tables are append-only; an instance's current state is its latest event.
create table wf_definition (
 tenant_id uuid not null, def_id uuid not null, workflow_key varchar(60) not null, version integer not null check(version > 0), proposed_by varchar(255) not null,
 created_at timestamptz not null default clock_timestamp(), primary key(tenant_id,def_id), unique(tenant_id,workflow_key,version)
);
create table wf_state (
 tenant_id uuid not null, def_id uuid not null, state_key varchar(40) not null, kind varchar(10) not null check(kind in ('INITIAL','NORMAL','TERMINAL')), timeout_hours integer check(timeout_hours is null or timeout_hours between 1 and 8760),
 primary key(tenant_id,def_id,state_key), foreign key(tenant_id,def_id) references wf_definition(tenant_id,def_id)
);
create table wf_transition (
 tenant_id uuid not null, def_id uuid not null, from_state varchar(40) not null, to_state varchar(40) not null, required_role varchar(60) not null,
 primary key(tenant_id,def_id,from_state,to_state), foreign key(tenant_id,def_id,from_state) references wf_state(tenant_id,def_id,state_key), foreign key(tenant_id,def_id,to_state) references wf_state(tenant_id,def_id,state_key)
);
create table wf_definition_event (
 tenant_id uuid not null, seq bigint generated always as identity, def_id uuid not null, state varchar(10) not null check(state in ('APPROVED','REJECTED')), approval_ref varchar(200) not null, actor varchar(255) not null,
 occurred_at timestamptz not null default clock_timestamp(), primary key(tenant_id,seq), foreign key(tenant_id,def_id) references wf_definition(tenant_id,def_id)
);
create table wf_instance (
 tenant_id uuid not null, instance_id uuid not null, def_id uuid not null, subject_ref varchar(200) not null, started_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,instance_id), foreign key(tenant_id,def_id) references wf_definition(tenant_id,def_id)
);
create table wf_instance_event (
 tenant_id uuid not null, seq bigint generated always as identity, instance_id uuid not null, from_state varchar(40), to_state varchar(40) not null, actor varchar(255) not null, note_ref varchar(200),
 occurred_at timestamptz not null default clock_timestamp(), primary key(tenant_id,seq), foreign key(tenant_id,instance_id) references wf_instance(tenant_id,instance_id)
);
do $$
declare t text;
begin
 foreach t in array array['wf_definition','wf_state','wf_transition','wf_definition_event','wf_instance','wf_instance_event'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

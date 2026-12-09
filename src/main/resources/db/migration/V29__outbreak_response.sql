-- MS-07 outbreak investigation and response. An incident is opened only from a threshold signal (an MS-06 evaluation) that a person sent to investigation. State, commander
-- and task status are derived from append-only events. Confirming an outbreak needs a government reviewer other than the commander (with step-up); a change of commander
-- takes effect only when the receiving commander acknowledges; closing needs every task complete and a review by someone other than the commander. All tables are append-only.
create table ob_incident (
 tenant_id uuid not null, incident_id uuid not null, incident_ref varchar(60) not null, evaluation_id uuid not null, condition_code varchar(80) not null, commander varchar(255) not null,
 opened_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,incident_id), unique(tenant_id,incident_ref), unique(tenant_id,evaluation_id),
 foreign key(tenant_id,evaluation_id) references od_evaluation(tenant_id,evaluation_id)
);
create table ob_state (
 tenant_id uuid not null, seq bigint generated always as identity, incident_id uuid not null, state varchar(14) not null check(state in ('INVESTIGATING','CONFIRMED','RULED_OUT','CLOSED')),
 protocol_ref varchar(200), review_ref varchar(200), actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,incident_id,state), foreign key(tenant_id,incident_id) references ob_incident(tenant_id,incident_id),
 check(state not in ('CONFIRMED','RULED_OUT') or protocol_ref is not null), check(state<>'CLOSED' or review_ref is not null)
);
create table ob_link (
 tenant_id uuid not null, seq bigint generated always as identity, incident_id uuid not null, link_kind varchar(8) not null check(link_kind in ('CASE','SAMPLE')), link_ref varchar(200) not null, actor varchar(255) not null,
 occurred_at timestamptz not null default clock_timestamp(), primary key(tenant_id,seq), unique(tenant_id,incident_id,link_kind,link_ref), foreign key(tenant_id,incident_id) references ob_incident(tenant_id,incident_id)
);
create table ob_transfer (
 tenant_id uuid not null, transfer_id uuid not null, incident_id uuid not null, from_commander varchar(255) not null, to_commander varchar(255) not null, reason_code varchar(100) not null, actor varchar(255) not null,
 created_at timestamptz not null default clock_timestamp(), primary key(tenant_id,transfer_id), foreign key(tenant_id,incident_id) references ob_incident(tenant_id,incident_id), check(from_commander<>to_commander)
);
create table ob_transfer_ack (
 tenant_id uuid not null, seq bigint generated always as identity, transfer_id uuid not null, actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,transfer_id), foreign key(tenant_id,transfer_id) references ob_transfer(tenant_id,transfer_id)
);
create table ob_task (
 tenant_id uuid not null, task_id uuid not null, incident_id uuid not null, title varchar(200) not null, action_owner varchar(255) not null, due_at timestamptz not null, created_by varchar(255) not null,
 created_at timestamptz not null default clock_timestamp(), primary key(tenant_id,task_id), foreign key(tenant_id,incident_id) references ob_incident(tenant_id,incident_id)
);
create table ob_task_done (
 tenant_id uuid not null, seq bigint generated always as identity, task_id uuid not null, outcome_ref varchar(200) not null, actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,task_id), foreign key(tenant_id,task_id) references ob_task(tenant_id,task_id)
);
do $$
declare t text;
begin
 foreach t in array array['ob_incident','ob_state','ob_link','ob_transfer','ob_transfer_ack','ob_task','ob_task_done'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

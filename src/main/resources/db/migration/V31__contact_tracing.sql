-- MS-08 contact tracing. Contacts belong to one outbreak incident (MS-07) and are opaque person references: no names. A contact set carries a retention date; after it passes (or
-- once closure is recorded) the contacts are restricted to the privacy officer. A symptomatic outcome forces an escalation event to the incident commander. No query may list
-- contacts across incidents. All tables are append-only.
create table ct_set (
 tenant_id uuid not null, incident_id uuid not null, retention_until date not null, created_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,incident_id), foreign key(tenant_id,incident_id) references ob_incident(tenant_id,incident_id)
);
create table ct_contact (
 tenant_id uuid not null, contact_id uuid not null, incident_id uuid not null, person_link varchar(255) not null, exposure_date date not null,
 exposure_kind varchar(20) not null check(exposure_kind in ('HOUSEHOLD','HEALTHCARE','COMMUNITY','TRAVEL','OCCUPATIONAL','OTHER')), purpose_ref varchar(200) not null,
 created_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,contact_id), unique(tenant_id,incident_id,person_link), foreign key(tenant_id,incident_id) references ct_set(tenant_id,incident_id)
);
create table ct_assignment (
 tenant_id uuid not null, seq bigint generated always as identity, assignment_id uuid not null, contact_id uuid not null, assignee varchar(255) not null, actor varchar(255) not null,
 occurred_at timestamptz not null default clock_timestamp(), primary key(tenant_id,seq), unique(tenant_id,assignment_id), foreign key(tenant_id,contact_id) references ct_contact(tenant_id,contact_id)
);
create table ct_outcome (
 tenant_id uuid not null, seq bigint generated always as identity, outcome_id uuid not null, contact_id uuid not null, outcome varchar(12) not null check(outcome in ('REACHED','UNREACHABLE','SYMPTOMATIC','CLEARED')),
 note_ref varchar(200), actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,outcome_id), foreign key(tenant_id,contact_id) references ct_contact(tenant_id,contact_id)
);
create table ct_escalation (
 tenant_id uuid not null, seq bigint generated always as identity, contact_id uuid not null, outcome_id uuid not null, escalated_to varchar(40) not null check(escalated_to='incident_commander'),
 actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,contact_id), foreign key(tenant_id,outcome_id) references ct_outcome(tenant_id,outcome_id)
);
create table ct_escalation_ack (
 tenant_id uuid not null, seq bigint generated always as identity, contact_id uuid not null, actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,contact_id), foreign key(tenant_id,contact_id) references ct_escalation(tenant_id,contact_id)
);
create table ct_closure (
 tenant_id uuid not null, seq bigint generated always as identity, incident_id uuid not null, reason_code varchar(100) not null, actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,incident_id), foreign key(tenant_id,incident_id) references ct_set(tenant_id,incident_id)
);
do $$
declare t text;
begin
 foreach t in array array['ct_set','ct_contact','ct_assignment','ct_outcome','ct_escalation','ct_escalation_ack','ct_closure'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

-- MS-03 case signals, MS-04 notifications, minimal governed case policy (MS-35 subset).
-- Immutable records plus append-only events; current state is the latest event. Forced row-level security on every table.
create table case_policy (
 tenant_id uuid not null, policy_id uuid not null,
 code_system varchar(160) not null, code_version varchar(80) not null, disease_code varchar(80) not null,
 notify_within_hours integer not null check(notify_within_hours between 1 and 720),
 legal_basis varchar(200) not null, proposed_by varchar(255) not null,
 proposed_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,policy_id)
);
create table case_policy_event (
 tenant_id uuid not null, seq bigint generated always as identity, policy_id uuid not null,
 state varchar(10) not null check(state in ('APPROVED','REJECTED')), actor varchar(255) not null, approval_ref varchar(200) not null,
 occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), foreign key(tenant_id,policy_id) references case_policy(tenant_id,policy_id)
);
create table case_signal (
 tenant_id uuid not null, signal_id uuid not null, facility_id uuid not null,
 evidence_ref varchar(200) not null, source_version varchar(80) not null, patient_link varchar(200) not null,
 code_system varchar(160) not null, code_version varchar(80) not null, condition_code varchar(80) not null,
 event_time timestamptz not null, policy_id uuid, ingested_by varchar(255) not null,
 ingested_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,signal_id), unique(tenant_id,evidence_ref,source_version),
 foreign key(tenant_id,policy_id) references case_policy(tenant_id,policy_id)
);
create table case_signal_event (
 tenant_id uuid not null, seq bigint generated always as identity, signal_id uuid not null,
 state varchar(12) not null check(state in ('CANDIDATE','QUARANTINED','CLASSIFIED','RETRACTED')),
 classification varchar(10) check(classification in ('SUSPECTED','PROBABLE','CONFIRMED')),
 reason_code varchar(100), policy_id uuid, actor varchar(255) not null,
 occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), foreign key(tenant_id,signal_id) references case_signal(tenant_id,signal_id)
);
create index case_signal_event_ref on case_signal_event(tenant_id,signal_id,seq);
create table notification (
 tenant_id uuid not null, notification_id uuid not null, signal_id uuid not null,
 recipient_ref varchar(200) not null, legal_basis varchar(200) not null, deadline timestamptz not null,
 notification_version integer not null default 1, created_by varchar(255) not null,
 created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,notification_id), unique(tenant_id,signal_id),
 foreign key(tenant_id,signal_id) references case_signal(tenant_id,signal_id)
);
create table notification_event (
 tenant_id uuid not null, seq bigint generated always as identity, notification_id uuid not null,
 state varchar(14) not null check(state in ('DRAFT','SENT','ACKNOWLEDGED','ESCALATED','WITHDRAWN')),
 route varchar(10) check(route in ('FACILITY','OHN')), receipt_ref varchar(200), reason_code varchar(100), actor varchar(255) not null,
 occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), foreign key(tenant_id,notification_id) references notification(tenant_id,notification_id)
);
create index notification_event_ref on notification_event(tenant_id,notification_id,seq);
do $$
declare t text;
begin
 foreach t in array array['case_policy','case_policy_event','case_signal','case_signal_event','notification','notification_event'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

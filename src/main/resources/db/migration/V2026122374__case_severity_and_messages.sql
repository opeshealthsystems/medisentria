-- MS-05: how severe a case is, and messages between the people who review a case and those who reported it (correct the source; the case was changed). All tables are append-only.
create table case_severity (
 tenant_id uuid not null, seq bigint generated always as identity, signal_id uuid not null, severity varchar(8) not null check(severity in ('MILD','MODERATE','SEVERE','UNKNOWN')),
 actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), foreign key(tenant_id,signal_id) references case_signal(tenant_id,signal_id)
);
create index case_severity_signal on case_severity(tenant_id,signal_id,seq);
create table case_message (
 tenant_id uuid not null, message_id uuid not null, signal_id uuid not null, kind varchar(18) not null check(kind in ('CORRECTION_REQUEST','CASE_WITHDRAWN','CASE_RECLASSIFIED')),
 reason_code varchar(100) not null, sent_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,message_id), foreign key(tenant_id,signal_id) references case_signal(tenant_id,signal_id)
);
create index case_message_signal on case_message(tenant_id,signal_id,created_at);
create index case_message_created on case_message(tenant_id,created_at,message_id);
create table case_message_answer (
 tenant_id uuid not null, message_id uuid not null, outcome varchar(9) not null check(outcome in ('CORRECTED','UNCHANGED','SEEN')), reason_code varchar(100), evidence_ref varchar(200),
 actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,message_id), foreign key(tenant_id,message_id) references case_message(tenant_id,message_id),
 check((outcome='CORRECTED')=(evidence_ref is not null)), check(outcome<>'UNCHANGED' or reason_code is not null)
);
do $$
declare t text;
begin
 foreach t in array array['case_severity','case_message','case_message_answer'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

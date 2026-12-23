-- CORE-17: requests about records found in the audit trail (an incident, a disclosure, keeping or no longer keeping a record, a legal hold and its release, a correction), decided by a second person.
-- The decision says what was done about copies held elsewhere and in backups. Nothing here deletes a record. Append-only.
create table governance_request (
 tenant_id uuid not null, request_id uuid not null, kind varchar(12) not null check(kind in ('INCIDENT','DISCLOSURE','RETENTION','LEGAL_HOLD','HOLD_RELEASE','CORRECTION')),
 resource_type varchar(100) not null, resource_ref varchar(200) not null, audit_seq bigint, reason_code varchar(100) not null, opened_by varchar(255) not null,
 created_at timestamptz not null default clock_timestamp(), primary key(tenant_id,request_id)
);
create index governance_request_created on governance_request(tenant_id,created_at,request_id);
create index governance_request_resource on governance_request(tenant_id,resource_type,resource_ref);
create table governance_decision (
 tenant_id uuid not null, seq bigint generated always as identity, request_id uuid not null, outcome varchar(8) not null check(outcome in ('APPLIED','REFUSED')), decision_ref varchar(200) not null,
 copies_handling varchar(16) check(copies_handling in ('CLEARED','RESTRICTED','NOT_HELD')), backup_handling varchar(16) check(backup_handling in ('EXPIRES','RESTRICTED','NOT_HELD')),
 actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,request_id), foreign key(tenant_id,request_id) references governance_request(tenant_id,request_id),
 check((outcome='APPLIED')=(copies_handling is not null)), check((outcome='APPLIED')=(backup_handling is not null))
);
do $$
declare t text;
begin
 foreach t in array array['governance_request','governance_decision'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

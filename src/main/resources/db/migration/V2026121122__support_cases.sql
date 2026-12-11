-- CORE-22 support and incident management. A tenant keeps an append-only register of support cases (SupportCase) and their events. Case status (OPENED, CLASSIFIED, RESOLVED)
-- and support access status (NONE, REQUESTED, GRANTED, EXPIRED, REVOKED) are derived from the latest events. Invariants enforced by the service and, where possible, by
-- constraints: no unrestricted impersonation (access to one named scope for 1..480 minutes, approved by a privacy officer other than the requester); attachments carry a
-- redaction reference; security incidents carry a response plan reference; nothing is updated or deleted. Version is timestamp-style to avoid collisions.
create table sc_case (
 tenant_id uuid not null, case_id uuid not null, ticket_ref varchar(200) not null,
 category varchar(20) not null check(category in ('GENERAL','ACCESS','DATA_QUALITY','PERFORMANCE','INTEGRATION','SECURITY')),
 severity varchar(10) not null check(severity in ('LOW','MEDIUM','HIGH','CRITICAL')),
 summary varchar(2000) not null, attachment_ref varchar(200), redaction_ref varchar(200), opened_by varchar(255) not null,
 created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,case_id), unique(tenant_id,ticket_ref),
 check(attachment_ref is null or redaction_ref is not null)
);
create table sc_event (
 tenant_id uuid not null, seq bigint generated always as identity, case_id uuid not null,
 event_type varchar(20) not null check(event_type in ('CLASSIFIED','ACCESS_REQUESTED','ACCESS_GRANTED','ACCESS_REVOKED','RESOLVED')),
 category varchar(20), severity varchar(10), evidence_ref varchar(200), scope_ref varchar(200), minutes integer, actor varchar(255) not null,
 occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), foreign key(tenant_id,case_id) references sc_case(tenant_id,case_id),
 check(event_type<>'CLASSIFIED' or (category is not null and severity is not null and scope_ref is not null)),
 check(event_type<>'CLASSIFIED' or category<>'SECURITY' or evidence_ref is not null),
 check(event_type not in ('ACCESS_REQUESTED','ACCESS_GRANTED') or (scope_ref is not null and scope_ref not like '%*%' and minutes between 1 and 480 and evidence_ref is not null)),
 check(event_type<>'RESOLVED' or evidence_ref is not null)
);
do $$
declare t text;
begin
 foreach t in array array['sc_case','sc_event'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

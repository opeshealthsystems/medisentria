-- MS-08 purpose register and retention. A purpose is a numbered version of a purpose reference with a description, a legal basis and the longest retention it allows.
-- A privacy officer other than the proposer approves it. An exposure linkage may be recorded only under the newest approved version of its purpose, and the contact set's
-- retention date may not exceed what that purpose allows. Retention is enforced by restriction, never deletion: once the date passes the privacy officer's retention run
-- records a closure (RETENTION_EXPIRED) and contacts are visible to the privacy officer only. Contact, outcome, audit and evidence rows are never deleted.
create table ct_purpose (
 tenant_id uuid not null, purpose_id uuid not null, purpose_ref varchar(200) not null, version integer not null check(version >= 1),
 description varchar(2000) not null, legal_basis varchar(200) not null, max_retention_days integer not null check(max_retention_days between 1 and 3650),
 proposed_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,purpose_id), unique(tenant_id,purpose_ref,version)
);
create table ct_purpose_event (
 tenant_id uuid not null, seq bigint generated always as identity, purpose_id uuid not null,
 state varchar(10) not null check(state in ('APPROVED','REJECTED')), approval_ref varchar(200) not null, actor varchar(255) not null,
 occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,purpose_id), foreign key(tenant_id,purpose_id) references ct_purpose(tenant_id,purpose_id)
);
alter table ct_contact add column purpose_id uuid;
do $$
declare t text;
begin
 foreach t in array array['ct_purpose','ct_purpose_event'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

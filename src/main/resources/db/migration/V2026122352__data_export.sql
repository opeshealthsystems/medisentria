-- Row-level exports of the account, access, area and code registers. The file is frozen when it is requested, a second person approves or refuses it for the named recipient,
-- and only the approved file can be downloaded. Same shape as audit_export. Append-only with forced row level security.
create table data_export (
 tenant_id uuid not null, export_id uuid not null, kind varchar(40) not null check(kind in ('ACCOUNT_SECURITY','TEAM_ACCESS','ADMINISTRATIVE_AREAS','CODE_SETS')),
 selection varchar(300) not null, recipient_ref varchar(200) not null, row_count integer not null check(row_count>=0),
 content_hash char(64) not null, content text not null, requested_by varchar(255) not null,
 created_at timestamptz not null default clock_timestamp(), primary key(tenant_id,export_id)
);
create table data_export_decision (
 tenant_id uuid not null, seq bigint generated always as identity, export_id uuid not null,
 decision varchar(8) not null check(decision in ('APPROVED','REJECTED')), approval_ref varchar(200) not null, actor varchar(255) not null,
 occurred_at timestamptz not null default clock_timestamp(), primary key(tenant_id,seq), unique(tenant_id,export_id),
 foreign key(tenant_id,export_id) references data_export(tenant_id,export_id)
);
do $$
declare t text;
begin
 foreach t in array array['data_export','data_export_decision'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;
create index data_export_kind on data_export(tenant_id,kind,created_at);

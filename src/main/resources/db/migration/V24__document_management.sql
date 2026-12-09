-- CORE-14 document management. A document is uploaded into quarantine, scanned, and only then readable. Content is never reachable by a public or signed URL:
-- it is read only through the authenticated API. Retention and legal holds are enforced; disposal is recorded as an event (physical purge is a privileged
-- retention job outside this module). All tables are append-only.
create table doc_document (
 tenant_id uuid not null, doc_id uuid not null, owner_ref varchar(255) not null, subject_ref varchar(200) not null, classification varchar(12) not null check(classification in ('INTERNAL','RESTRICTED','CONFIDENTIAL')),
 content_type varchar(60) not null, retention_until date not null, created_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(), primary key(tenant_id,doc_id)
);
create table doc_version (
 tenant_id uuid not null, doc_id uuid not null, version integer not null check(version > 0), content bytea not null, sha256 char(64) not null, size_bytes integer not null check(size_bytes between 1 and 1048576),
 uploaded_by varchar(255) not null, uploaded_at timestamptz not null default clock_timestamp(), primary key(tenant_id,doc_id,version), foreign key(tenant_id,doc_id) references doc_document(tenant_id,doc_id)
);
create table doc_event (
 tenant_id uuid not null, seq bigint generated always as identity, doc_id uuid not null, version integer, state varchar(14) not null check(state in ('CLEAN','INFECTED','HOLD_PLACED','HOLD_RELEASED','DISPOSED')),
 reference varchar(200), actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(), primary key(tenant_id,seq), foreign key(tenant_id,doc_id) references doc_document(tenant_id,doc_id)
);
create table doc_access (
 tenant_id uuid not null, seq bigint generated always as identity, doc_id uuid not null, version integer not null, actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), foreign key(tenant_id,doc_id) references doc_document(tenant_id,doc_id)
);
do $$
declare t text;
begin
 foreach t in array array['doc_document','doc_version','doc_event','doc_access'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

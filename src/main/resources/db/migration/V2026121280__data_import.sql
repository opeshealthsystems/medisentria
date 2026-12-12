-- Governed bulk import centre. An uploaded file is staged as a batch (never written to live tables), validated row by row on the server,
-- reviewed by a different person and committed atomically through the owning module's existing service. Batches, staged rows and lifecycle events
-- are append-only with forced row security (select and insert only for the runtime login). A batch is committed at most once. Synthetic data only.
create table import_batch (
 tenant_id uuid not null, batch_id uuid not null, seq bigint generated always as identity, dataset varchar(40) not null, file_name varchar(200) not null,
 file_hash char(64) not null, row_count integer not null check(row_count between 0 and 5000), error_count integer not null check(error_count>=0),
 uploaded_by varchar(255) not null, uploaded_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,batch_id), unique(tenant_id,seq)
);
create index import_batch_hash on import_batch(tenant_id,dataset,file_hash);
create table import_row (
 tenant_id uuid not null, batch_id uuid not null, row_no integer not null check(row_no>=1), line text not null, problems varchar(2000),
 primary key(tenant_id,batch_id,row_no), foreign key(tenant_id,batch_id) references import_batch(tenant_id,batch_id)
);
create table import_event (
 tenant_id uuid not null, batch_id uuid not null, seq bigint generated always as identity,
 state varchar(20) not null check(state in ('VALIDATED','INVALID','COMMITTED','REJECTED','COMMIT_FAILED')),
 reason_code varchar(120), actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), foreign key(tenant_id,batch_id) references import_batch(tenant_id,batch_id)
);
-- A batch reaches exactly one terminal decision (committed, rejected or failed); the first validation outcome is recorded once.
create unique index import_event_terminal on import_event(tenant_id,batch_id) where state in ('COMMITTED','REJECTED','COMMIT_FAILED');
create unique index import_event_validation on import_event(tenant_id,batch_id) where state in ('VALIDATED','INVALID');

do $$
declare t text;
begin
 foreach t in array array['import_batch','import_row','import_event'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

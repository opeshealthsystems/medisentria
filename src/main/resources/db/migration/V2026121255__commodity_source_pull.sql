-- MS-27: one pull of authoritative stock data from a source system through a secured contract connector. Append-only run record with counts;
-- the snapshots themselves go through the normal ingest rules (newer source version only, unapproved units stored but not counted).
create table cm_source_pull (
 tenant_id uuid not null, run_id uuid not null, seq bigint generated always as identity, source_ref varchar(200) not null, contract_version varchar(40) not null,
 outcome varchar(12) not null check(outcome in ('COMPLETED','UNAVAILABLE')), received integer not null, unchanged integer not null, stale integer not null, refused integer not null,
 actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,run_id), unique(tenant_id,seq)
);
alter table cm_source_pull enable row level security;
alter table cm_source_pull force row level security;
create policy cm_source_pull_scoped_select on cm_source_pull for select using (tenant_id=nullif(current_setting('medisentria.tenant_id',true),'')::uuid);
create policy cm_source_pull_scoped_insert on cm_source_pull for insert with check (tenant_id=nullif(current_setting('medisentria.tenant_id',true),'')::uuid);
create trigger immutable_cm_source_pull before update or delete on cm_source_pull for each row execute function deny_evidence_mutation();
grant select, insert on public.cm_source_pull to medisentria_runtime;

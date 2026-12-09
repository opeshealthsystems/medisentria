-- CORE-15 developer portal. A partner registers a client with minimal scopes. A sandbox client (synthetic data only) can have credentials at once; a live client needs a
-- passed conformance run, a certificate fingerprint and approval by someone other than the requester. Only a hash of each secret is stored; the secret is shown once.
-- All tables are append-only.
create table api_client (
 tenant_id uuid not null, client_id uuid not null, client_name varchar(120) not null, environment varchar(8) not null check(environment in ('SANDBOX','LIVE')), contract_version varchar(20) not null,
 cert_fingerprint char(64), rate_limit_per_minute integer not null check(rate_limit_per_minute between 1 and 6000), requested_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,client_id), check(environment='SANDBOX' or cert_fingerprint is not null)
);
create table api_client_scope (
 tenant_id uuid not null, client_id uuid not null, scope varchar(60) not null, primary key(tenant_id,client_id,scope), foreign key(tenant_id,client_id) references api_client(tenant_id,client_id)
);
create table api_client_event (
 tenant_id uuid not null, seq bigint generated always as identity, client_id uuid not null, state varchar(20) not null check(state in ('CONFORMANCE_PASSED','CONFORMANCE_FAILED','APPROVED','REJECTED','REVOKED')),
 reference varchar(200) not null, actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(), primary key(tenant_id,seq), foreign key(tenant_id,client_id) references api_client(tenant_id,client_id)
);
create table api_credential (
 tenant_id uuid not null, credential_id uuid not null, client_id uuid not null, secret_hash char(64) not null, issued_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,credential_id), unique(tenant_id,secret_hash), foreign key(tenant_id,client_id) references api_client(tenant_id,client_id)
);
create table api_credential_event (
 tenant_id uuid not null, seq bigint generated always as identity, credential_id uuid not null, state varchar(10) not null check(state in ('REVOKED')), reference varchar(200) not null, actor varchar(255) not null,
 occurred_at timestamptz not null default clock_timestamp(), primary key(tenant_id,seq), unique(tenant_id,credential_id), foreign key(tenant_id,credential_id) references api_credential(tenant_id,credential_id)
);
create table api_usage (
 tenant_id uuid not null, seq bigint generated always as identity, client_id uuid not null, outcome varchar(20) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), foreign key(tenant_id,client_id) references api_client(tenant_id,client_id)
);
do $$
declare t text;
begin
 foreach t in array array['api_client','api_client_scope','api_client_event','api_credential','api_credential_event','api_usage'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

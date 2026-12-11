-- CORE-02 organisation and tenant lifecycle. The operating tenant (tenant_id, the registry owner) keeps an append-only register of organisation tenancy requests and their
-- lifecycle events. State (REQUESTED, VERIFIED, ACTIVE, SUSPENDED, OFFBOARDED, REJECTED) is derived from the latest event. Invariants enforced by the service and, where possible,
-- by constraints: no self-verification or self-approval; one tenancy per organisation and one organisation per provisioned tenant inside a register (no cross-tenant membership);
-- approved product scopes are a subset of those requested; offboarding needs an export and a revocation reference; nothing is ever updated or deleted (retention preserved).
-- AMENDED events change approved product scopes without changing state (allowed while SUSPENDED only on the approved continuity path).
-- Version is timestamp-style (2026121102) to avoid collisions with parallel module branches.
create table tl_request (
 tenant_id uuid not null, request_id uuid not null, organisation_ref varchar(200) not null, registration_ref varchar(200) not null, provisioned_tenant_id uuid not null,
 controller_ref varchar(200) not null, product_entitlements text[] not null, requested_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,request_id), unique(tenant_id,organisation_ref), unique(tenant_id,provisioned_tenant_id), check(cardinality(product_entitlements) between 1 and 20)
);
create table tl_event (
 tenant_id uuid not null, seq bigint generated always as identity, request_id uuid not null,
 state varchar(12) not null check(state in ('VERIFIED','ACTIVE','SUSPENDED','OFFBOARDED','REJECTED','AMENDED')),
 evidence_ref varchar(200), secondary_ref varchar(200), reason_code varchar(100), approved_entitlements text[], actor varchar(255) not null,
 occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), foreign key(tenant_id,request_id) references tl_request(tenant_id,request_id),
 check(state<>'VERIFIED' or (evidence_ref is not null and secondary_ref is not null)),
 check(state<>'ACTIVE' or evidence_ref is not null),
 check(state<>'SUSPENDED' or reason_code is not null),
 check(state<>'OFFBOARDED' or (evidence_ref is not null and secondary_ref is not null)),
 check(state<>'REJECTED' or reason_code is not null),
 check(state<>'AMENDED' or approved_entitlements is not null)
);
do $$
declare t text;
begin
 foreach t in array array['tl_request','tl_event'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

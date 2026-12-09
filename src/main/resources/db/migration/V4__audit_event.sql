-- CORE-17 audit and provenance: append-only, per-tenant SHA-256 hash chain, forced RLS.
-- Hash-chain design adapted from HealthCore ClinicalAuditService (see docs/engineering/healthcore-reuse-inventory.md).
create table audit_event (
 tenant_id uuid not null, seq bigint not null check(seq>0),
 event_id uuid not null default gen_random_uuid(),
 actor varchar(255) not null, action varchar(100) not null,
 resource_type varchar(100) not null, resource_ref varchar(200) not null,
 purpose varchar(100) not null, decision varchar(5) not null check(decision in ('ALLOW','DENY')),
 reason_code varchar(100) not null, correlation_id varchar(100) not null,
 occurred_at timestamptz not null,
 prev_hash char(64) not null, hash char(64) not null,
 primary key(tenant_id,seq), unique(tenant_id,event_id)
);
alter table audit_event enable row level security;
alter table audit_event force row level security;
create policy audit_event_scoped_select on audit_event for select using (tenant_id=nullif(current_setting('medisentria.tenant_id',true),'')::uuid);
create policy audit_event_scoped_insert on audit_event for insert with check (tenant_id=nullif(current_setting('medisentria.tenant_id',true),'')::uuid);
create trigger immutable_audit_event before update or delete on audit_event for each row execute function deny_evidence_mutation();

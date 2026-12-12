-- CORE-17 gap closure: governed audit evidence export.
-- An auditor or privacy officer freezes the audit events of a bounded period (with the chain head hash as an integrity manifest) for one recipient.
-- A different reviewer must approve it with step-up before it is released; a broken chain is never exported. Append-only with forced row level security.
create table audit_export (
 tenant_id uuid not null, export_id uuid not null, recipient_ref varchar(200) not null,
 period_start timestamptz not null, period_end timestamptz not null check(period_end>period_start),
 first_seq bigint not null, last_seq bigint not null, chain_head_seq bigint not null, chain_head_hash char(64) not null,
 content_hash char(64) not null, content text not null, requested_by varchar(255) not null,
 created_at timestamptz not null default clock_timestamp(), primary key(tenant_id,export_id)
);
create table audit_export_decision (
 tenant_id uuid not null, seq bigint generated always as identity, export_id uuid not null,
 decision varchar(8) not null check(decision in ('APPROVED','REJECTED')), approval_ref varchar(200) not null, actor varchar(255) not null,
 occurred_at timestamptz not null default clock_timestamp(), primary key(tenant_id,seq), unique(tenant_id,export_id),
 foreign key(tenant_id,export_id) references audit_export(tenant_id,export_id)
);
do $$
declare t text;
begin
 foreach t in array array['audit_export','audit_export_decision'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

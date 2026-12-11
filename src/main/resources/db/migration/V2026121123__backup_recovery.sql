-- CORE-23 backup and disaster recovery. Append-only register of encrypted backups (br_backup) and their recovery exercise events (br_event). State
-- (SCHEDULED, VALIDATED, QUARANTINED, RESTORED, PASSED, FAILED) is derived from the latest event. Invariants enforced by the service and, where possible, by constraints:
-- every backup is encrypted (key reference required) and stored in a Cameroon-approved storage region; a restore targets an isolated environment, never the production
-- service; an exercise records ledger/event replay consistency and a mismatch is a FAILED exercise, never a silent pass; nothing is updated or deleted.
create table br_backup (
 tenant_id uuid not null, backup_id uuid not null, backup_ref varchar(200) not null, service_ref varchar(200) not null, storage_region varchar(60) not null,
 encryption_key_ref varchar(200) not null, watermark timestamptz not null, expected_checksum varchar(200) not null, inventory_count bigint not null check(inventory_count >= 0),
 scheduled_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,backup_id), unique(tenant_id,backup_ref)
);
create table br_event (
 tenant_id uuid not null, seq bigint generated always as identity, backup_id uuid not null,
 state varchar(12) not null check(state in ('VALIDATED','QUARANTINED','RESTORED','PASSED','FAILED')),
 evidence_ref varchar(200) not null, detail_ref varchar(200), reason_code varchar(100), n1 bigint, n2 bigint, started_at timestamptz, completed_at timestamptz,
 actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), foreign key(tenant_id,backup_id) references br_backup(tenant_id,backup_id),
 check(state<>'QUARANTINED' or reason_code is not null),
 check(state<>'FAILED' or reason_code is not null),
 check(state<>'RESTORED' or (detail_ref is not null and started_at is not null and completed_at is not null and completed_at >= started_at))
);
do $$
declare t text;
begin
 foreach t in array array['br_backup','br_event'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

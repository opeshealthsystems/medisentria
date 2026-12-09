-- CORE-19 offline operations. A device is enrolled with its own public key; every queued transaction is signed by that key and keeps its source
-- timestamp and hybrid logical clock stamp. The server stores only a digest of the (device-encrypted) content and never accepts a final decision
-- offline. Concurrent edits are quarantined as conflicts for a person to resolve; a clock stamp orders events but never decides a conflict.
-- All tables are append-only; state is derived from the latest event.
create table offline_device (
 tenant_id uuid not null, device_ref uuid not null, label varchar(120) not null, operator_subject varchar(255) not null, public_key text not null, key_id varchar(32) not null,
 expires_at timestamptz not null, enrolled_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,device_ref), unique(tenant_id,key_id)
);
create table offline_device_event (
 tenant_id uuid not null, seq bigint generated always as identity, device_ref uuid not null, state varchar(20) not null check(state in ('REVOKED','WIPE_CONFIRMED')),
 reference varchar(200) not null, actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), foreign key(tenant_id,device_ref) references offline_device(tenant_id,device_ref)
);
create table offline_tx (
 tenant_id uuid not null, device_ref uuid not null, local_seq bigint not null check(local_seq > 0), subject_ref varchar(200) not null, base_version integer not null check(base_version >= 0),
 finality varchar(10) not null, content_digest char(64) not null, captured_at timestamptz not null, device_hlc varchar(100) not null, server_hlc varchar(100) not null,
 outcome varchar(10) not null check(outcome in ('APPLIED','CONFLICT','REJECTED')), reason varchar(60), applied_version integer,
 received_at timestamptz not null default clock_timestamp(), primary key(tenant_id,device_ref,local_seq), foreign key(tenant_id,device_ref) references offline_device(tenant_id,device_ref),
 check((outcome='APPLIED') = (applied_version is not null)), check(outcome<>'REJECTED' or reason is not null)
);
create table offline_subject_version (
 tenant_id uuid not null, subject_ref varchar(200) not null, version integer not null check(version > 0), content_digest char(64) not null, device_ref uuid not null, local_seq bigint not null,
 via varchar(10) not null check(via in ('SYNC','RESOLUTION')), applied_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,subject_ref,version), foreign key(tenant_id,device_ref,local_seq) references offline_tx(tenant_id,device_ref,local_seq)
);
create table offline_conflict_event (
 tenant_id uuid not null, seq bigint generated always as identity, device_ref uuid not null, local_seq bigint not null, decision varchar(15) not null check(decision in ('ACCEPT_DEVICE','KEEP_SERVER')),
 rationale_ref varchar(200) not null, actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,device_ref,local_seq), foreign key(tenant_id,device_ref,local_seq) references offline_tx(tenant_id,device_ref,local_seq)
);
do $$
declare t text;
begin
 foreach t in array array['offline_device','offline_device_event','offline_tx','offline_subject_version','offline_conflict_event'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

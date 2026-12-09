-- CORE-16 integration and synchronisation. Inbound messages are validated (contract version, content hash), de-duplicated by source event id, applied in source-version
-- order exactly once, and quarantined when a version is missing. Outbound messages are committed with the business transaction and delivered with retries and a dead letter.
-- An acknowledgement is a transport receipt only. All tables are append-only; state is derived from events.
create table ix_inbox (
 tenant_id uuid not null, seq bigint generated always as identity, source_namespace varchar(60) not null, event_id varchar(100) not null, source_ref varchar(200) not null, source_version integer not null check(source_version > 0),
 contract_version varchar(20) not null, payload varchar(4000) not null, payload_hash char(64) not null, outcome varchar(12) not null check(outcome in ('APPLIED','QUARANTINED','REJECTED')), reason varchar(60),
 received_at timestamptz not null default clock_timestamp(), primary key(tenant_id,seq), unique(tenant_id,source_namespace,event_id)
);
create table ix_inbox_event (
 tenant_id uuid not null, seq bigint generated always as identity, inbox_seq bigint not null, state varchar(10) not null check(state in ('APPLIED')), actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,inbox_seq), foreign key(tenant_id,inbox_seq) references ix_inbox(tenant_id,seq)
);
create table ix_applied (
 tenant_id uuid not null, source_namespace varchar(60) not null, source_ref varchar(200) not null, version integer not null, inbox_seq bigint not null, applied_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,source_namespace,source_ref,version), foreign key(tenant_id,inbox_seq) references ix_inbox(tenant_id,seq)
);
create table ix_outbox (
 tenant_id uuid not null, event_id uuid not null, destination varchar(100) not null, purpose varchar(60) not null, contract_version varchar(20) not null, payload varchar(4000) not null, payload_hash char(64) not null,
 created_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(), primary key(tenant_id,event_id)
);
create table ix_outbox_event (
 tenant_id uuid not null, seq bigint generated always as identity, event_id uuid not null, state varchar(14) not null check(state in ('SENT','FAILED','DEAD_LETTERED','ACKNOWLEDGED','REQUEUED')), detail varchar(200), actor varchar(255) not null,
 occurred_at timestamptz not null default clock_timestamp(), primary key(tenant_id,seq), foreign key(tenant_id,event_id) references ix_outbox(tenant_id,event_id)
);
create table ix_outbox_attempt (
 tenant_id uuid not null, attempt_id uuid not null, event_id uuid not null, status integer not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,attempt_id), foreign key(tenant_id,event_id) references ix_outbox(tenant_id,event_id)
);
do $$
declare t text;
begin
 foreach t in array array['ix_inbox','ix_inbox_event','ix_applied','ix_outbox','ix_outbox_event','ix_outbox_attempt'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

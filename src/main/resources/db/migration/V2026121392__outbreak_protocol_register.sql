-- MS-07 protocol register. A response/investigation protocol is a numbered version of a protocol reference for one condition. A different person approves it
-- (government reviewer with step-up). Confirming or ruling out an outbreak must name a protocol whose newest approved version covers the incident's condition;
-- the decision records that exact version. All tables are append-only with forced row-level security.
create table ob_protocol (
 tenant_id uuid not null, protocol_id uuid not null, protocol_ref varchar(200) not null, version integer not null check(version >= 1),
 condition_code varchar(80) not null, title varchar(200) not null, steps varchar(4000) not null, proposed_by varchar(255) not null,
 created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,protocol_id), unique(tenant_id,protocol_ref,version)
);
create table ob_protocol_event (
 tenant_id uuid not null, seq bigint generated always as identity, protocol_id uuid not null,
 state varchar(10) not null check(state in ('APPROVED','REJECTED')), approval_ref varchar(200) not null, actor varchar(255) not null,
 occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,protocol_id), foreign key(tenant_id,protocol_id) references ob_protocol(tenant_id,protocol_id)
);
alter table ob_state add column protocol_id uuid;
do $$
declare t text;
begin
 foreach t in array array['ob_protocol','ob_protocol_event'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

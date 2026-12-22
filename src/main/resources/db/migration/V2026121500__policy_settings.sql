-- In-app policy settings. A value is proposed with a reason by one person and approved or rejected by another with fresh two-step sign-in; only then does it take effect.
-- The catalogue of settable keys, their ranges and safe defaults lives in code (foundation/settings/Setting.java). Both tables are append-only and are the history.
-- The value is stored as text on purpose: the reader validates it against the catalogue at use time and falls back to the safe default when it is unreadable or out of range.
create table policy_setting_proposal (
 tenant_id uuid not null, proposal_id uuid not null, setting_key varchar(80) not null, value varchar(40) not null, previous_value integer not null,
 reason varchar(1000) not null check(length(btrim(reason)) > 0), proposed_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,proposal_id)
);
create table policy_setting_event (
 tenant_id uuid not null, seq bigint generated always as identity, proposal_id uuid not null,
 state varchar(10) not null check(state in ('APPROVED','REJECTED')), reason varchar(1000) not null check(length(btrim(reason)) > 0), actor varchar(255) not null,
 occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,proposal_id), foreign key(tenant_id,proposal_id) references policy_setting_proposal(tenant_id,proposal_id)
);
do $$
declare t text;
begin
 foreach t in array array['policy_setting_proposal','policy_setting_event'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

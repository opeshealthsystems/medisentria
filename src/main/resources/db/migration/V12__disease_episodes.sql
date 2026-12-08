-- MS-05 disease episodes. An episode groups classified case signals for one person link and one exact condition identity.
-- Linking is append-only (LINKED / UNLINKED events); a correction is a new event and never overwrites evidence.
alter table case_policy add column episode_window_days integer not null default 21 check(episode_window_days between 1 and 365);
create table disease_episode (
 tenant_id uuid not null, episode_id uuid not null, patient_link varchar(200) not null,
 code_system varchar(160) not null, code_version varchar(80) not null, condition_code varchar(80) not null,
 opened_by varchar(255) not null, opened_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,episode_id)
);
create index disease_episode_match on disease_episode(tenant_id,patient_link,condition_code);
create table episode_signal_link (
 tenant_id uuid not null, seq bigint generated always as identity, episode_id uuid not null, signal_id uuid not null,
 action varchar(8) not null check(action in ('LINKED','UNLINKED')), reason_code varchar(100), actor varchar(255) not null,
 occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq),
 foreign key(tenant_id,episode_id) references disease_episode(tenant_id,episode_id),
 foreign key(tenant_id,signal_id) references case_signal(tenant_id,signal_id)
);
create index episode_signal_link_signal on episode_signal_link(tenant_id,signal_id,seq);
create table episode_correction (
 tenant_id uuid not null, seq bigint generated always as identity, episode_id uuid not null,
 classification varchar(10) not null check(classification in ('SUSPECTED','PROBABLE','CONFIRMED')),
 reason_code varchar(100) not null, actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), foreign key(tenant_id,episode_id) references disease_episode(tenant_id,episode_id)
);
do $$
declare t text;
begin
 foreach t in array array['disease_episode','episode_signal_link','episode_correction'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

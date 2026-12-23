-- MS-26: automatic early-warning alerts when human and animal (or plant, or environmental) signals appear in the same district around the same time (owner decision 2026-12-23).
-- An alert asks people to look; it is never an attribution. Rules that watch reported human cases are proposed by one person and approved by another. All tables are append-only.
create table oh_alert_rule (
 tenant_id uuid not null, rule_id uuid not null, sector varchar(11) not null check(sector in ('ANIMAL','PLANT','ENVIRONMENT')), signal_type varchar(60) not null,
 code_system varchar(160) not null, code_version varchar(80) not null, condition_code varchar(80) not null, window_days integer not null check(window_days between 1 and 60),
 min_cases integer not null check(min_cases between 1 and 1000), basis_ref varchar(200) not null, proposed_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,rule_id)
);
create table oh_alert_rule_event (
 tenant_id uuid not null, seq bigint generated always as identity, rule_id uuid not null, state varchar(10) not null check(state in ('APPROVED','REJECTED','ENDED')), approval_ref varchar(200) not null,
 actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,rule_id,state), foreign key(tenant_id,rule_id) references oh_alert_rule(tenant_id,rule_id)
);
-- kind SIGNALS: a checked human and a checked animal signal. kind CASES: a checked signal and reported human cases, by an approved rule. The case count is that of the moment it was raised.
create table oh_alert (
 tenant_id uuid not null, alert_id uuid not null, kind varchar(7) not null check(kind in ('SIGNALS','CASES')), signal_id uuid not null, human_signal_id uuid, rule_id uuid, human_cases integer,
 district_code varchar(40) not null, district_name varchar(200) not null, window_days integer not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,alert_id), check((kind='SIGNALS')=(human_signal_id is not null)), check((kind='CASES')=(rule_id is not null and human_cases is not null)),
 foreign key(tenant_id,signal_id) references oh_signal(tenant_id,signal_id), foreign key(tenant_id,human_signal_id) references oh_signal(tenant_id,signal_id),
 foreign key(tenant_id,rule_id) references oh_alert_rule(tenant_id,rule_id)
);
create unique index oh_alert_once on oh_alert(tenant_id,signal_id,coalesce(human_signal_id,rule_id));
create index oh_alert_created on oh_alert(tenant_id,created_at,alert_id);
create table oh_alert_event (
 tenant_id uuid not null, seq bigint generated always as identity, alert_id uuid not null, state varchar(13) not null check(state in ('INVESTIGATING','CLOSED')), reason_code varchar(100) not null,
 actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,alert_id,state), foreign key(tenant_id,alert_id) references oh_alert(tenant_id,alert_id)
);
do $$
declare t text;
begin
 foreach t in array array['oh_alert_rule','oh_alert_rule_event','oh_alert','oh_alert_event'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

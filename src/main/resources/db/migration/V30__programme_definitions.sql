-- MS-35 programme configuration and case definitions. A programme pack is a versioned bundle that REFERENCES governed pieces by id (an approved case policy, an approved
-- workflow definition, optionally an approved form and a published code set release); it never copies them. A pack moves DRAFT -> FIXTURES_PASSED -> CLINICALLY_SIGNED ->
-- AUTHORITY_APPROVED -> ACTIVE -> RETIRED through append-only events, signed off by different people. A SYNTHETIC pack can never be activated in a tenant marked production.
-- Cases keep the pack version they were classified under: activation and retirement record effective dates, and the pack active on a date is answered from those events.
-- All tables are append-only. The tenant deployment mode is written by privileged provisioning only: the runtime login can read it but has no insert grant.
create table pk_pack (
 tenant_id uuid not null, pack_id uuid not null, programme_ref varchar(80) not null, version_label varchar(60) not null, environment varchar(10) not null check(environment in ('SYNTHETIC','PRODUCTION')),
 case_policy_id uuid not null, workflow_def_id uuid not null, form_id uuid, value_set_release_id uuid, report_policy_ref varchar(200) not null, authored_by varchar(255) not null,
 created_at timestamptz not null default clock_timestamp(), primary key(tenant_id,pack_id), unique(tenant_id,programme_ref,version_label),
 foreign key(tenant_id,case_policy_id) references case_policy(tenant_id,policy_id), foreign key(tenant_id,workflow_def_id) references wf_definition(tenant_id,def_id),
 foreign key(tenant_id,form_id) references fm_form(tenant_id,form_id), foreign key(tenant_id,value_set_release_id) references terminology_release(tenant_id,release_id)
);
create table pk_fixture (
 tenant_id uuid not null, pack_id uuid not null, fixture_id varchar(40) not null, label varchar(120) not null, code_system varchar(160) not null, code_version varchar(80) not null, condition_code varchar(80) not null,
 hours_to_notify integer check(hours_to_notify is null or hours_to_notify between 0 and 100000), expect_match boolean not null, expect_on_time boolean,
 primary key(tenant_id,pack_id,fixture_id), foreign key(tenant_id,pack_id) references pk_pack(tenant_id,pack_id)
);
create table pk_fixture_run (
 tenant_id uuid not null, run_id uuid not null, pack_id uuid not null, total integer not null, failed integer not null, passed boolean not null, run_by varchar(255) not null,
 created_at timestamptz not null default clock_timestamp(), primary key(tenant_id,run_id), foreign key(tenant_id,pack_id) references pk_pack(tenant_id,pack_id)
);
create table pk_fixture_result (
 tenant_id uuid not null, run_id uuid not null, fixture_id varchar(40) not null, passed boolean not null, actual_match boolean not null, actual_on_time boolean,
 primary key(tenant_id,run_id,fixture_id), foreign key(tenant_id,run_id) references pk_fixture_run(tenant_id,run_id)
);
create table pk_pack_event (
 tenant_id uuid not null, seq bigint generated always as identity, pack_id uuid not null,
 state varchar(20) not null check(state in ('FIXTURES_PASSED','CLINICALLY_SIGNED','AUTHORITY_APPROVED','ACTIVE','RETIRED')), approval_ref varchar(200), actor varchar(255) not null,
 effective_from date, effective_to date, superseded_by uuid, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), foreign key(tenant_id,pack_id) references pk_pack(tenant_id,pack_id),
 check(state='FIXTURES_PASSED' or approval_ref is not null), check(state<>'ACTIVE' or effective_from is not null), check(state<>'RETIRED' or effective_to is not null)
);
create index pk_pack_event_pack on pk_pack_event(tenant_id,pack_id,seq);
create table pk_tenant_setting (
 tenant_id uuid not null, seq bigint generated always as identity, deployment_mode varchar(14) not null check(deployment_mode in ('PRODUCTION','NON_PRODUCTION')), set_by varchar(255) not null,
 occurred_at timestamptz not null default clock_timestamp(), primary key(tenant_id,seq)
);
do $$
declare t text;
begin
 foreach t in array array['pk_pack','pk_fixture','pk_fixture_run','pk_fixture_result','pk_pack_event','pk_tenant_setting'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  if t <> 'pk_tenant_setting' then execute format('grant select, insert on public.%I to medisentria_runtime', t);
  else execute format('grant select on public.%I to medisentria_runtime', t); end if;
 end loop;
end $$;

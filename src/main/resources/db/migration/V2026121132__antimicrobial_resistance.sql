-- MS-22 antimicrobial resistance. An observation is one organism x antimicrobial susceptibility interpretation taken from a laboratory result (MS-09 lab_result) that was
-- verified and effective when received. A missing method or breakpoint version quarantines the observation: it is stored for follow-up but can never be validated or counted.
-- An AMR officer other than the receiver validates or rejects. Deduplication (first isolate per isolate reference, organism and antimicrobial in a month) is derived at read time.
-- An aggregate is a snapshot of counts for a month and scope under a named definition version; a different AMR officer approves it with step-up before any rate is shown.
-- No treatment recommendation is produced. All tables are append-only.
create table amr_observation (
 tenant_id uuid not null, observation_id uuid not null, lab_result_id uuid not null, isolate_ref varchar(200) not null, organism_code varchar(60) not null,
 antimicrobial_code varchar(60) not null, method varchar(30) check(method in ('DISK_DIFFUSION','BROTH_MICRODILUTION','GRADIENT_STRIP','AUTOMATED')), breakpoint_version varchar(200),
 interpretation char(1) not null check(interpretation in ('S','I','R')), collected_on date not null, period char(7) not null,
 quarantine_reason varchar(40) check(quarantine_reason in ('MISSING_METHOD','MISSING_BREAKPOINT_VERSION','MISSING_METHOD_AND_BREAKPOINT')),
 received_by varchar(255) not null, received_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,observation_id), unique(tenant_id,lab_result_id,antimicrobial_code),
 foreign key(tenant_id,lab_result_id) references lab_result(tenant_id,result_id),
 check((method is not null and breakpoint_version is not null) = (quarantine_reason is null))
);
create table amr_observation_event (
 tenant_id uuid not null, seq bigint generated always as identity, observation_id uuid not null, state varchar(10) not null check(state in ('VALIDATED','REJECTED')),
 reason_code varchar(100), actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,observation_id), foreign key(tenant_id,observation_id) references amr_observation(tenant_id,observation_id),
 check(state<>'REJECTED' or reason_code is not null)
);
create table amr_aggregate (
 tenant_id uuid not null, aggregate_id uuid not null, period char(7) not null, scope_ref varchar(200) not null, definition_version varchar(60) not null,
 source_watermark timestamptz, observations integer not null, submitted_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,aggregate_id)
);
create table amr_aggregate_row (
 tenant_id uuid not null, aggregate_id uuid not null, organism_code varchar(60) not null, antimicrobial_code varchar(60) not null,
 tested integer not null, resistant integer not null, intermediate integer not null, susceptible integer not null,
 primary key(tenant_id,aggregate_id,organism_code,antimicrobial_code), foreign key(tenant_id,aggregate_id) references amr_aggregate(tenant_id,aggregate_id),
 check(tested = resistant + intermediate + susceptible)
);
create table amr_aggregate_event (
 tenant_id uuid not null, seq bigint generated always as identity, aggregate_id uuid not null, state varchar(10) not null check(state in ('APPROVED','RETURNED')),
 approval_ref varchar(200) not null, actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,aggregate_id), foreign key(tenant_id,aggregate_id) references amr_aggregate(tenant_id,aggregate_id)
);
do $$
declare t text;
begin
 foreach t in array array['amr_observation','amr_observation_event','amr_aggregate','amr_aggregate_row','amr_aggregate_event'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

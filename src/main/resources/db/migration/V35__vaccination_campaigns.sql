-- MS-12 vaccination campaigns. Plan a target population and round, assign sites, stock and teams, record AGGREGATE administration evidence by site, team and day, then reconcile lots
-- and close. Campaign totals never become individual vaccination records: nothing here references imm_dose or imm_person; individual records are made only by the separate per-person
-- step in MS-11. The vaccine identity is checked against the approved MS-11 schedule when the campaign is planned (schedule_version records which one). A target population
-- (the coverage denominator) counts only after a second person with step-up approved it. All tables are append-only with forced row level security.
create table cp_campaign (
 tenant_id uuid not null, campaign_id uuid not null, campaign_ref varchar(60) not null, name varchar(200) not null, vaccine_code varchar(60) not null, schedule_version varchar(80) not null,
 round_label varchar(60) not null, starts_on date not null, ends_on date not null, planner varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,campaign_id), unique(tenant_id,campaign_ref), check(ends_on>=starts_on)
);
create table cp_target (
 tenant_id uuid not null, target_id uuid not null, campaign_id uuid not null, area_ref varchar(200) not null, target_size integer not null check(target_size between 1 and 1000000000),
 source_ref varchar(200) not null, proposed_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,target_id), foreign key(tenant_id,campaign_id) references cp_campaign(tenant_id,campaign_id)
);
create table cp_target_decision (
 tenant_id uuid not null, seq bigint generated always as identity, target_id uuid not null, decision varchar(8) not null check(decision in ('APPROVED','REJECTED')), approval_ref varchar(200) not null,
 actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(), primary key(tenant_id,seq), unique(tenant_id,target_id), foreign key(tenant_id,target_id) references cp_target(tenant_id,target_id)
);
create table cp_assignment (
 tenant_id uuid not null, assignment_id uuid not null, campaign_id uuid not null, site_ref varchar(200) not null, team_ref varchar(200) not null, site_lead varchar(255) not null, lot_ref varchar(120) not null,
 doses_issued integer not null check(doses_issued between 1 and 100000000), assigned_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,assignment_id), unique(tenant_id,campaign_id,site_ref,team_ref,lot_ref), foreign key(tenant_id,campaign_id) references cp_campaign(tenant_id,campaign_id)
);
create table cp_evidence (
 tenant_id uuid not null, evidence_id uuid not null, assignment_id uuid not null, day date not null, administered integer not null check(administered>=0), wasted integer not null check(wasted>=0),
 returned integer not null check(returned>=0), evidence_ref varchar(200) not null, recorded_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,evidence_id), foreign key(tenant_id,assignment_id) references cp_assignment(tenant_id,assignment_id), check(administered+wasted+returned>0)
);
create table cp_evidence_void (
 tenant_id uuid not null, seq bigint generated always as identity, evidence_id uuid not null, reason_code varchar(100) not null, actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,evidence_id), foreign key(tenant_id,evidence_id) references cp_evidence(tenant_id,evidence_id)
);
-- One reconciliation per assignment: doses still unaccounted for are written off as wastage with a reason. Evidence is refused afterwards.
create table cp_reconciliation (
 tenant_id uuid not null, seq bigint generated always as identity, assignment_id uuid not null, written_off integer not null check(written_off>=0), reason_code varchar(100),
 actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(), primary key(tenant_id,seq), unique(tenant_id,assignment_id), foreign key(tenant_id,assignment_id) references cp_assignment(tenant_id,assignment_id),
 check(written_off=0 or reason_code is not null)
);
create table cp_closure (
 tenant_id uuid not null, seq bigint generated always as identity, campaign_id uuid not null, review_ref varchar(200) not null, actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,campaign_id), foreign key(tenant_id,campaign_id) references cp_campaign(tenant_id,campaign_id)
);
do $$
declare t text;
begin
 foreach t in array array['cp_campaign','cp_target','cp_target_decision','cp_assignment','cp_evidence','cp_evidence_void','cp_reconciliation','cp_closure'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

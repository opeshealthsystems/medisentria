-- MS-28 disease prevention campaigns (InterventionDelivery). A campaign names an intervention, a round and a target cohort (area, age band, sex, population year). Approval by a second
-- campaign manager with step-up snapshots the APPROVED MS-02 population denominator for that cohort (pop_version id and size); without one the campaign cannot be approved and coverage
-- stays unknown, never zero. Resources (lot quantities) are allocated per site to a CHW supervisor, who records delivery evidence either as an AGGREGATE tally or as an INDIVIDUAL
-- delivery for an opaque cohort member reference; a delivery reference and an individual member are never counted twice in one campaign. Each allocation is reconciled
-- (allocated = delivered + unused returned + written off with a reason) before the close. All tables are append-only with forced row level security.
create table pc_campaign (
 tenant_id uuid not null, campaign_id uuid not null, campaign_ref varchar(60) not null, name varchar(200) not null, intervention_code varchar(60) not null, round_ref varchar(60) not null,
 area_code varchar(60) not null, age_band varchar(20) not null, sex varchar(10) not null, population_year integer not null check(population_year between 1900 and 2200),
 starts_on date not null, ends_on date not null, planned_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,campaign_id), unique(tenant_id,campaign_ref), check(ends_on>=starts_on)
);
create table pc_approval (
 tenant_id uuid not null, seq bigint generated always as identity, campaign_id uuid not null, decision varchar(8) not null check(decision in ('APPROVED','REJECTED')),
 denominator_version_id uuid, denominator bigint, approval_ref varchar(200) not null, actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,campaign_id), foreign key(tenant_id,campaign_id) references pc_campaign(tenant_id,campaign_id),
 check(decision='REJECTED' or (denominator is not null and denominator>0 and denominator_version_id is not null))
);
create table pc_allocation (
 tenant_id uuid not null, allocation_id uuid not null, campaign_id uuid not null, site_ref varchar(200) not null, lot_ref varchar(120) not null, supervisor varchar(255) not null,
 quantity integer not null check(quantity between 1 and 100000000), allocated_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,allocation_id), unique(tenant_id,campaign_id,site_ref,lot_ref), foreign key(tenant_id,campaign_id) references pc_campaign(tenant_id,campaign_id)
);
create table pc_delivery (
 tenant_id uuid not null, delivery_id uuid not null, campaign_id uuid not null, allocation_id uuid not null, delivery_ref varchar(200) not null,
 evidence_kind varchar(10) not null check(evidence_kind in ('AGGREGATE','INDIVIDUAL')), cohort_ref varchar(255), persons_reached integer not null check(persons_reached>=1),
 quantity integer not null check(quantity>=1), day date not null, recorded_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,delivery_id), unique(tenant_id,campaign_id,delivery_ref), foreign key(tenant_id,allocation_id) references pc_allocation(tenant_id,allocation_id),
 foreign key(tenant_id,campaign_id) references pc_campaign(tenant_id,campaign_id),
 check((evidence_kind='AGGREGATE' and cohort_ref is null) or (evidence_kind='INDIVIDUAL' and cohort_ref is not null and persons_reached=1))
);
create unique index pc_delivery_individual_once on pc_delivery(tenant_id,campaign_id,cohort_ref) where evidence_kind='INDIVIDUAL';
create table pc_reconciliation (
 tenant_id uuid not null, seq bigint generated always as identity, allocation_id uuid not null, unused_returned integer not null check(unused_returned>=0), written_off integer not null check(written_off>=0),
 reason_code varchar(100), actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(), primary key(tenant_id,seq), unique(tenant_id,allocation_id),
 foreign key(tenant_id,allocation_id) references pc_allocation(tenant_id,allocation_id), check(written_off=0 or reason_code is not null)
);
create table pc_closure (
 tenant_id uuid not null, seq bigint generated always as identity, campaign_id uuid not null, review_ref varchar(200) not null, actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,campaign_id), foreign key(tenant_id,campaign_id) references pc_campaign(tenant_id,campaign_id)
);
do $$
declare t text;
begin
 foreach t in array array['pc_campaign','pc_approval','pc_allocation','pc_delivery','pc_reconciliation','pc_closure'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

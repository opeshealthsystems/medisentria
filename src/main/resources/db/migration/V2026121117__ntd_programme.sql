-- MS-17 neglected tropical diseases. Reuses the shared governed programme engine: a programme only activates a condition package (pk_pack, MS-35) that is
-- ACTIVE there; it never defines its own case rules. Confirmed cases come from the shared episode engine; intervention coverage uses only APPROVED population
-- denominators (MS-37) and only VERIFIED programme events, so programme coverage is always kept apart from the confirmed disease count.
-- All tables are append-only; current state is derived from the latest event. Aggregate counts only: no individual treatment dose exists by design.
create table ntd_programme (
 tenant_id uuid not null, programme_id uuid not null, pack_id uuid not null, indicator_version varchar(60) not null, activated_by varchar(255) not null,
 created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,programme_id), unique(tenant_id,pack_id),
 foreign key(tenant_id,pack_id) references pk_pack(tenant_id,pack_id)
);
create table ntd_cohort (
 tenant_id uuid not null, cohort_id uuid not null, programme_id uuid not null, kind varchar(12) not null check(kind in ('CASE','INTERVENTION')),
 cohort_ref varchar(200) not null, area_code varchar(60), age_band varchar(20), sex varchar(10), reference_year int, registered_by varchar(255) not null,
 created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,cohort_id), unique(tenant_id,programme_id,cohort_ref),
 foreign key(tenant_id,programme_id) references ntd_programme(tenant_id,programme_id),
 check (kind='CASE' or (area_code is not null and age_band is not null and sex is not null and reference_year is not null))
);
create table ntd_case (
 tenant_id uuid not null, case_id uuid not null, cohort_id uuid not null, episode_id uuid not null, linked_by varchar(255) not null,
 created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,case_id), unique(tenant_id,cohort_id,episode_id),
 foreign key(tenant_id,cohort_id) references ntd_cohort(tenant_id,cohort_id),
 foreign key(tenant_id,episode_id) references disease_episode(tenant_id,episode_id)
);
create table ntd_event (
 tenant_id uuid not null, seq bigint generated always as identity, event_id uuid not null, cohort_id uuid not null,
 kind varchar(16) not null check(kind in ('SCREENED','TREATED','REFUSED','ABSENT','FOLLOW_UP','DISABILITY_CARE')),
 people_count int not null check(people_count >= 0), event_ref varchar(200) not null, occurred_on date not null, recorded_by varchar(255) not null,
 recorded_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,event_id),
 foreign key(tenant_id,cohort_id) references ntd_cohort(tenant_id,cohort_id)
);
create index ntd_event_cohort on ntd_event(tenant_id,cohort_id,seq);
create table ntd_event_review (
 tenant_id uuid not null, seq bigint generated always as identity, review_id uuid not null, event_id uuid not null,
 decision varchar(10) not null check(decision in ('VERIFIED','REJECTED')), reason_code varchar(100) not null, reviewer varchar(255) not null,
 occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,review_id), unique(tenant_id,event_id),
 foreign key(tenant_id,event_id) references ntd_event(tenant_id,event_id)
);
do $$
declare t text;
begin
 foreach t in array array['ntd_programme','ntd_cohort','ntd_case','ntd_event','ntd_event_review'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

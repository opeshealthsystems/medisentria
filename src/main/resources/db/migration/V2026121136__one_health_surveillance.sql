-- MS-26 environmental and One Health surveillance. A signal from the human, animal or environmental sector names an approved (published) geography unit at district or health-area
-- precision (never region or country), its source, type, observation time, claimed confidence and evidence. A person other than the capturer validates it (confidence HIGH needs a
-- laboratory result from MS-09). A validated signal may be referred to a cross-sector authority, linked to an outbreak incident (MS-07) and receive authority feedback. A signal is never
-- attributed to a human case automatically: there is no case link at all. State is derived from append-only events. All tables are append-only.
create table oh_signal (
 tenant_id uuid not null, signal_id uuid not null, signal_ref varchar(60) not null, sector varchar(11) not null check(sector in ('HUMAN','ANIMAL','ENVIRONMENT')),
 source_ref varchar(200) not null, signal_type varchar(60) not null, geography_version_id uuid not null, area_code varchar(40) not null, area_level varchar(12) not null check(area_level in ('DISTRICT','HEALTH_AREA')),
 observed_at timestamptz not null, confidence varchar(6) not null check(confidence in ('LOW','MEDIUM','HIGH')), evidence_ref varchar(200) not null, lab_result_id uuid,
 captured_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,signal_id), unique(tenant_id,signal_ref),
 foreign key(tenant_id,geography_version_id,area_code) references geography_unit(tenant_id,version_id,code),
 foreign key(tenant_id,lab_result_id) references lab_result(tenant_id,result_id)
);
create table oh_validation (
 tenant_id uuid not null, seq bigint generated always as identity, signal_id uuid not null, decision varchar(9) not null check(decision in ('VALIDATED','REJECTED')),
 confidence varchar(6) check(confidence in ('LOW','MEDIUM','HIGH')), reason_code varchar(100) not null, actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,signal_id), foreign key(tenant_id,signal_id) references oh_signal(tenant_id,signal_id),
 check((decision='VALIDATED') = (confidence is not null))
);
create table oh_referral (
 tenant_id uuid not null, referral_id uuid not null, seq bigint generated always as identity, signal_id uuid not null,
 authority varchar(14) not null check(authority in ('ANIMAL_HEALTH','ENVIRONMENT','AGRICULTURE','WILDLIFE','HUMAN_HEALTH','WATER')), authority_ref varchar(200) not null,
 actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,referral_id), unique(tenant_id,seq), unique(tenant_id,signal_id,authority), foreign key(tenant_id,signal_id) references oh_signal(tenant_id,signal_id)
);
create table oh_incident_link (
 tenant_id uuid not null, seq bigint generated always as identity, signal_id uuid not null, incident_id uuid not null, actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,signal_id,incident_id), foreign key(tenant_id,signal_id) references oh_signal(tenant_id,signal_id),
 foreign key(tenant_id,incident_id) references ob_incident(tenant_id,incident_id)
);
create table oh_feedback (
 tenant_id uuid not null, feedback_id uuid not null, seq bigint generated always as identity, referral_id uuid not null,
 outcome varchar(16) not null check(outcome in ('CONFIRMED','NOT_CONFIRMED','ACTION_TAKEN','NO_ACTION_NEEDED')), feedback_ref varchar(200) not null, actor varchar(255) not null,
 occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,feedback_id), unique(tenant_id,seq), foreign key(tenant_id,referral_id) references oh_referral(tenant_id,referral_id)
);
create index oh_signal_created on oh_signal(tenant_id,created_at);

do $$
declare t text;
begin
 foreach t in array array['oh_signal','oh_validation','oh_referral','oh_incident_link','oh_feedback'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

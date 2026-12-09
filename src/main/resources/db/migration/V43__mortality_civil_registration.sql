-- MS-24 mortality and morbidity surveillance and MS-25 civil registration integration. All tables are append-only with forced row security (select and insert only for the runtime login).
-- A death record is a sensitive identifiable record. MS-24: one record per disease episode; outcome, certificate and coding are separate append-only event streams, so a correction is a new row
-- that names what it supersedes and why, never an overwrite. The certified cause (entered by a certifier) and the code (assigned by a different person from a published terminology release) are
-- separate rows. MS-25: a notice is a notification to the designated civil registry, never an official registration; the only source of a registration reference is an inbound receipt.
create table mort_record (
 tenant_id uuid not null, record_id uuid not null, record_ref varchar(60) not null, episode_id uuid not null, patient_link varchar(200) not null,
 recorded_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,record_id), unique(tenant_id,record_ref), unique(tenant_id,episode_id),
 foreign key(tenant_id,episode_id) references disease_episode(tenant_id,episode_id)
);
create table mort_outcome (
 tenant_id uuid not null, outcome_id uuid not null, seq bigint generated always as identity, record_id uuid not null,
 outcome varchar(18) not null check(outcome in ('DISCHARGED_ALIVE','TRANSFERRED','DIED','LOST_TO_FOLLOW_UP')),
 event_time timestamptz not null,
 evidence_kind varchar(30) not null check(evidence_kind in ('FACILITY_DISCHARGE_RECORD','FACILITY_DEATH_RECORD','MEDICAL_CERTIFICATE','CIVIL_REGISTRATION_RECEIPT','FOLLOW_UP_ATTEMPT_LOG')),
 evidence_ref varchar(200) not null, source_version integer not null check(source_version>=1),
 supersedes_outcome_id uuid, reason_code varchar(100), actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,outcome_id), unique(tenant_id,seq), unique(tenant_id,record_id,source_version),
 foreign key(tenant_id,record_id) references mort_record(tenant_id,record_id),
 foreign key(tenant_id,supersedes_outcome_id) references mort_outcome(tenant_id,outcome_id),
 check((supersedes_outcome_id is null)=(reason_code is null))
);
create index mort_outcome_record on mort_outcome(tenant_id,record_id,seq);
create table mort_certificate (
 tenant_id uuid not null, certificate_id uuid not null, seq bigint generated always as identity, record_id uuid not null,
 certifier varchar(255) not null, certifier_ref varchar(120) not null,
 manner varchar(30) not null check(manner in ('DISEASE','ACCIDENT','INTENTIONAL_SELF_HARM','ASSAULT','LEGAL_INTERVENTION','WAR','PENDING_INVESTIGATION','COULD_NOT_BE_DETERMINED')),
 pregnancy varchar(30) not null check(pregnancy in ('NOT_APPLICABLE','NOT_PREGNANT','PREGNANT_AT_DEATH','WITHIN_42_DAYS','DAYS_43_TO_1_YEAR','UNKNOWN')),
 autopsy varchar(24) not null check(autopsy in ('NOT_DONE','DONE_FINDINGS_USED','DONE_FINDINGS_PENDING','UNKNOWN')),
 supersedes_certificate_id uuid, reason_code varchar(100), certified_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,certificate_id), unique(tenant_id,seq),
 foreign key(tenant_id,record_id) references mort_record(tenant_id,record_id),
 foreign key(tenant_id,supersedes_certificate_id) references mort_certificate(tenant_id,certificate_id),
 check((supersedes_certificate_id is null)=(reason_code is null))
);
create index mort_certificate_record on mort_certificate(tenant_id,record_id,seq);
create table mort_certificate_line (
 tenant_id uuid not null, certificate_id uuid not null, section varchar(5) not null check(section in ('PART1','PART2')), line_no smallint not null check(line_no between 1 and 4),
 condition_text varchar(300) not null, interval_value integer check(interval_value>=0),
 interval_unit varchar(7) check(interval_unit in ('MINUTES','HOURS','DAYS','WEEKS','MONTHS','YEARS')),
 primary key(tenant_id,certificate_id,section,line_no), foreign key(tenant_id,certificate_id) references mort_certificate(tenant_id,certificate_id),
 check((interval_value is null)=(interval_unit is null))
);
create table mort_coding (
 tenant_id uuid not null, coding_id uuid not null, seq bigint generated always as identity, record_id uuid not null, certificate_id uuid not null, release_id uuid not null,
 system_uri varchar(200) not null, code_version varchar(80) not null, edition varchar(40) not null, underlying_cause_code varchar(80) not null,
 coder varchar(255) not null, supersedes_coding_id uuid, reason_code varchar(100), coded_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,coding_id), unique(tenant_id,seq),
 foreign key(tenant_id,record_id) references mort_record(tenant_id,record_id),
 foreign key(tenant_id,certificate_id) references mort_certificate(tenant_id,certificate_id),
 foreign key(tenant_id,release_id) references terminology_release(tenant_id,release_id),
 foreign key(tenant_id,supersedes_coding_id) references mort_coding(tenant_id,coding_id),
 check((supersedes_coding_id is null)=(reason_code is null))
);
create index mort_coding_record on mort_coding(tenant_id,record_id,seq);
create table mort_coding_contributing (
 tenant_id uuid not null, coding_id uuid not null, code varchar(80) not null,
 primary key(tenant_id,coding_id,code), foreign key(tenant_id,coding_id) references mort_coding(tenant_id,coding_id)
);
create table mort_review (
 tenant_id uuid not null, review_id uuid not null, seq bigint generated always as identity, record_id uuid not null,
 finding varchar(22) not null check(finding in ('NO_DISCREPANCY','DISCREPANCY_RESOLVED','DISCREPANCY_REFERRED')),
 review_ref varchar(200) not null, actor varchar(255) not null, reviewed_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,review_id), unique(tenant_id,seq), foreign key(tenant_id,record_id) references mort_record(tenant_id,record_id)
);
create index mort_review_record on mort_review(tenant_id,record_id,seq);

create table civil_notice (
 tenant_id uuid not null, notice_id uuid not null, notice_ref varchar(60) not null, event_type varchar(5) not null check(event_type in ('BIRTH','DEATH')),
 event_date date not null, person_link varchar(255) not null, mortality_record_id uuid, evidence_ref varchar(200) not null, recipient_ref varchar(200) not null,
 corrects_notice_id uuid, prepared_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,notice_id), unique(tenant_id,notice_ref),
 foreign key(tenant_id,mortality_record_id) references mort_record(tenant_id,record_id),
 foreign key(tenant_id,corrects_notice_id) references civil_notice(tenant_id,notice_id),
 check((event_type='DEATH')=(mortality_record_id is not null))
);
create table civil_notice_event (
 tenant_id uuid not null, seq bigint generated always as identity, notice_id uuid not null,
 state varchar(11) not null check(state in ('VALIDATED','SENT','SEND_FAILED','REGISTERED','REJECTED')),
 ref varchar(200), receipt_id uuid, actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), foreign key(tenant_id,notice_id) references civil_notice(tenant_id,notice_id)
);
create index civil_notice_event_notice on civil_notice_event(tenant_id,notice_id,seq);
create table civil_notice_attempt (
 tenant_id uuid not null, attempt_id uuid not null, notice_id uuid not null, status integer not null, actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,attempt_id), foreign key(tenant_id,notice_id) references civil_notice(tenant_id,notice_id)
);
create table civil_receipt (
 tenant_id uuid not null, receipt_id uuid not null, seq bigint generated always as identity, notice_ref varchar(60) not null,
 outcome varchar(10) not null check(outcome in ('REGISTERED','REJECTED')), registration_reference varchar(120), reason_code varchar(100),
 event_type varchar(5) not null check(event_type in ('BIRTH','DEATH')), event_date date not null, registry_person_link varchar(255), payload_hash varchar(64) not null,
 match_status varchar(9) not null check(match_status in ('MATCHED','UNMATCHED','CONFLICT')), match_reason varchar(100), notice_id uuid,
 actor varchar(255) not null, received_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,receipt_id), unique(tenant_id,seq), foreign key(tenant_id,notice_id) references civil_notice(tenant_id,notice_id),
 check((outcome='REGISTERED')=(registration_reference is not null)), check((outcome='REJECTED')=(reason_code is not null))
);
create index civil_receipt_notice on civil_receipt(tenant_id,notice_ref);

do $$
declare t text;
begin
 foreach t in array array['mort_record','mort_outcome','mort_certificate','mort_certificate_line','mort_coding','mort_coding_contributing','mort_review','civil_notice','civil_notice_event','civil_notice_attempt','civil_receipt'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

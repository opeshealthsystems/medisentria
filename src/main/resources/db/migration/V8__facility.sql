-- CORE-03 facility registration and verification: immutable submissions plus append-only lifecycle events.
-- official_code is always supplied by the authority registry check; the product never mints national identifiers.
create table facility_submission (
 tenant_id uuid not null, facility_ref uuid not null, revision integer not null check(revision>0),
 official_code varchar(50) not null, authority_ref varchar(200) not null, registry_basis varchar(30) not null,
 licence_ref varchar(100) not null, licence_expiry date not null, geography_code varchar(40) not null,
 representative_ref varchar(100) not null, submitted_by varchar(255) not null,
 submitted_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,facility_ref,revision)
);
create index facility_submission_code on facility_submission(tenant_id,official_code);
alter table facility_submission enable row level security;
alter table facility_submission force row level security;
create policy facility_submission_scoped_select on facility_submission for select using (tenant_id=nullif(current_setting('medisentria.tenant_id',true),'')::uuid);
create policy facility_submission_scoped_insert on facility_submission for insert with check (tenant_id=nullif(current_setting('medisentria.tenant_id',true),'')::uuid);
create trigger immutable_facility_submission before update or delete on facility_submission for each row execute function deny_evidence_mutation();
create table facility_event (
 tenant_id uuid not null, seq bigint generated always as identity, facility_ref uuid not null, revision integer not null,
 state varchar(20) not null check(state in ('SUBMITTED','DUPLICATE_FLAGGED','REJECTED','APPROVED','ACTIVATED','SUSPENDED')),
 related_ref uuid, reason_code varchar(100), actor varchar(255) not null,
 occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), foreign key(tenant_id,facility_ref,revision) references facility_submission(tenant_id,facility_ref,revision)
);
create index facility_event_ref on facility_event(tenant_id,facility_ref,seq);
alter table facility_event enable row level security;
alter table facility_event force row level security;
create policy facility_event_scoped_select on facility_event for select using (tenant_id=nullif(current_setting('medisentria.tenant_id',true),'')::uuid);
create policy facility_event_scoped_insert on facility_event for insert with check (tenant_id=nullif(current_setting('medisentria.tenant_id',true),'')::uuid);
create trigger immutable_facility_event before update or delete on facility_event for each row execute function deny_evidence_mutation();

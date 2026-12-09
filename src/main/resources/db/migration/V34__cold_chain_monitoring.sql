-- MS-14 cold chain monitoring. Sensors and calibrations are registered; temperature limits are never universal: a limit exists only per product, proposed by one person and approved by a different
-- one (step-up). A reading is always stored. From a reading of an unknown or uncalibrated sensor, or of a product with no approved limit, NO excursion is concluded: the first two raise an alert, the
-- last is recorded as not assessed. An excursion leads to a quarantine REQUEST addressed to the lot's source owner, who confirms or declines it; a disposition (RELEASE, DISCARD, RETEST) is a human
-- decision by someone other than the person who requested the quarantine; the source owner then reconciles it. Nothing here releases or discards stock by itself. All tables are append-only.
create table cc_sensor (
 tenant_id uuid not null, sensor_ref varchar(255) not null, location_ref varchar(255) not null, registered_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,sensor_ref)
);
create table cc_calibration (
 tenant_id uuid not null, calibration_id uuid not null, seq bigint generated always as identity, sensor_ref varchar(255) not null, calibration_ref varchar(200) not null, valid_from date not null, valid_until date not null,
 recorded_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(), primary key(tenant_id,calibration_id), check(valid_until>=valid_from),
 foreign key(tenant_id,sensor_ref) references cc_sensor(tenant_id,sensor_ref)
);
create table cc_lot (
 tenant_id uuid not null, lot_id uuid not null, lot_ref varchar(255) not null, product_ref varchar(255) not null, location_ref varchar(255) not null, source_owner varchar(255) not null,
 created_at timestamptz not null default clock_timestamp(), primary key(tenant_id,lot_id), unique(tenant_id,lot_ref)
);
create table cc_policy (
 tenant_id uuid not null, policy_id uuid not null, product_ref varchar(255) not null, version_label varchar(60) not null, min_c numeric(5,2), max_c numeric(5,2), max_minutes_outside integer not null check(max_minutes_outside between 0 and 10080),
 proposed_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(), primary key(tenant_id,policy_id), unique(tenant_id,product_ref,version_label),
 check(min_c is not null or max_c is not null), check(min_c is null or max_c is null or min_c<max_c), check(coalesce(min_c,0) between -100 and 100 and coalesce(max_c,0) between -100 and 100)
);
create table cc_policy_decision (
 tenant_id uuid not null, seq bigint generated always as identity, policy_id uuid not null, decision varchar(8) not null check(decision in ('APPROVED','REJECTED')), approval_ref varchar(200) not null, actor varchar(255) not null,
 occurred_at timestamptz not null default clock_timestamp(), primary key(tenant_id,seq), unique(tenant_id,policy_id), foreign key(tenant_id,policy_id) references cc_policy(tenant_id,policy_id)
);
create table cc_excursion (
 tenant_id uuid not null, excursion_id uuid not null, lot_id uuid not null, sensor_ref varchar(255) not null, policy_id uuid not null, first_reading_id uuid not null, detected_at timestamptz not null default clock_timestamp(),
 detected_by varchar(255) not null, primary key(tenant_id,excursion_id), foreign key(tenant_id,lot_id) references cc_lot(tenant_id,lot_id), foreign key(tenant_id,policy_id) references cc_policy(tenant_id,policy_id)
);
create table cc_reading (
 tenant_id uuid not null, reading_id uuid not null, sensor_ref varchar(255) not null, lot_ref varchar(255) not null, reading numeric(6,2) not null check(reading between -100 and 100), unit varchar(3) not null check(unit='CEL'),
 observed_at timestamptz not null, received_at timestamptz not null default clock_timestamp(), sensor_state varchar(12) not null check(sensor_state in ('UNKNOWN','UNCALIBRATED','CALIBRATED')), calibration_ref varchar(200),
 policy_id uuid, policy_version varchar(60), assessment varchar(40) not null check(assessment in ('ALERT_UNKNOWN_SENSOR','ALERT_UNCALIBRATED_SENSOR','NO_APPROVED_POLICY','WITHIN_LIMITS','OUT_OF_LIMITS_WITHIN_TOLERANCE','EXCURSION')),
 excursion_id uuid, recorded_by varchar(255) not null, primary key(tenant_id,reading_id), foreign key(tenant_id,policy_id) references cc_policy(tenant_id,policy_id),
 foreign key(tenant_id,excursion_id) references cc_excursion(tenant_id,excursion_id) deferrable initially deferred
);
create index cc_reading_sensor on cc_reading(tenant_id,sensor_ref,observed_at desc);
create table cc_quarantine_request (
 tenant_id uuid not null, request_id uuid not null, seq bigint generated always as identity, excursion_id uuid not null, reason_code varchar(100) not null, requested_by varchar(255) not null,
 addressed_to varchar(255) not null, created_at timestamptz not null default clock_timestamp(), primary key(tenant_id,request_id), foreign key(tenant_id,excursion_id) references cc_excursion(tenant_id,excursion_id)
);
create table cc_quarantine_response (
 tenant_id uuid not null, seq bigint generated always as identity, request_id uuid not null, state varchar(9) not null check(state in ('CONFIRMED','DECLINED')), ref varchar(200), reason_code varchar(100), actor varchar(255) not null,
 occurred_at timestamptz not null default clock_timestamp(), primary key(tenant_id,seq), unique(tenant_id,request_id), foreign key(tenant_id,request_id) references cc_quarantine_request(tenant_id,request_id),
 check((state='CONFIRMED' and ref is not null) or (state='DECLINED' and reason_code is not null))
);
create table cc_disposition (
 tenant_id uuid not null, seq bigint generated always as identity, excursion_id uuid not null, decision varchar(7) not null check(decision in ('RELEASE','DISCARD','RETEST')), basis_ref varchar(200) not null, actor varchar(255) not null,
 occurred_at timestamptz not null default clock_timestamp(), primary key(tenant_id,seq), foreign key(tenant_id,excursion_id) references cc_excursion(tenant_id,excursion_id)
);
create table cc_reconciliation (
 tenant_id uuid not null, seq bigint generated always as identity, excursion_id uuid not null, execution_ref varchar(200) not null, actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,excursion_id), foreign key(tenant_id,excursion_id) references cc_excursion(tenant_id,excursion_id)
);
do $$
declare t text;
begin
 foreach t in array array['cc_sensor','cc_calibration','cc_lot','cc_policy','cc_policy_decision','cc_excursion','cc_reading','cc_quarantine_request','cc_quarantine_response','cc_disposition','cc_reconciliation'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

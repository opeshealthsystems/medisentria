-- MS-27 medical commodity monitoring. StockSnapshot is the authority: each row is a stock and lot observation received from the source system (source_version increases per product/lot/location).
-- No shadow stock ledger: balances are never computed from movements here; the latest received snapshot is shown. Unit conversions are used only once approved by a person other than the proposer.
-- A snapshot in a unit with no approved conversion is stored but not counted. Missing is never zero. Redistribution is a request answered by another person, reconciled against the source receipt.
-- All tables are append-only with forced row security (select and insert only for the runtime login). Synthetic data only.
create table cm_conversion (
 tenant_id uuid not null, conversion_id uuid not null, seq bigint generated always as identity, product_code varchar(60) not null, from_unit varchar(30) not null,
 base_unit varchar(30) not null, factor numeric(18,6) not null check(factor>0), proposed_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,conversion_id), unique(tenant_id,seq), unique(tenant_id,product_code,from_unit,base_unit,factor)
);
create table cm_conversion_decision (
 tenant_id uuid not null, conversion_id uuid not null, seq bigint generated always as identity, decision varchar(10) not null check(decision in ('APPROVED','REJECTED')),
 approval_ref varchar(200) not null, actor varchar(255) not null, decided_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,conversion_id), unique(tenant_id,seq), foreign key(tenant_id,conversion_id) references cm_conversion(tenant_id,conversion_id)
);
create table cm_snapshot (
 tenant_id uuid not null, snapshot_id uuid not null, seq bigint generated always as identity, product_code varchar(60) not null, lot_ref varchar(255) not null, location_ref varchar(255) not null,
 quantity numeric(18,4) not null check(quantity>=0), unit varchar(30) not null, observed_at timestamptz not null, source_version bigint not null check(source_version>=1),
 expiry_date date, avg_daily_use numeric(18,4) check(avg_daily_use is null or avg_daily_use>=0),
 conversion_id uuid, base_quantity numeric(24,6), base_unit varchar(30),
 normalization varchar(20) not null check(normalization in ('NORMALIZED','UNIT_NOT_APPROVED')),
 received_by varchar(255) not null, received_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,snapshot_id), unique(tenant_id,seq), unique(tenant_id,product_code,lot_ref,location_ref,source_version),
 foreign key(tenant_id,conversion_id) references cm_conversion(tenant_id,conversion_id),
 check((normalization='NORMALIZED')=(base_quantity is not null and base_unit is not null))
);
create index cm_snapshot_key on cm_snapshot(tenant_id,product_code,location_ref,lot_ref,source_version desc);
create table cm_redistribution (
 tenant_id uuid not null, request_id uuid not null, seq bigint generated always as identity, snapshot_id uuid not null, to_location_ref varchar(255) not null,
 base_quantity numeric(24,6) not null check(base_quantity>0), reason_code varchar(60) not null, requested_by varchar(255) not null, requested_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,request_id), unique(tenant_id,seq), foreign key(tenant_id,snapshot_id) references cm_snapshot(tenant_id,snapshot_id)
);
create table cm_redistribution_response (
 tenant_id uuid not null, request_id uuid not null, seq bigint generated always as identity, decision varchar(10) not null check(decision in ('ACCEPTED','DECLINED')),
 ref varchar(200) not null, actor varchar(255) not null, responded_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,request_id), unique(tenant_id,seq), foreign key(tenant_id,request_id) references cm_redistribution(tenant_id,request_id)
);
create table cm_receipt (
 tenant_id uuid not null, request_id uuid not null, seq bigint generated always as identity, receipt_ref varchar(200) not null, received_base_quantity numeric(24,6) not null check(received_base_quantity>=0),
 outcome varchar(20) not null check(outcome in ('RECONCILED','DISCREPANCY')), actor varchar(255) not null, recorded_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,request_id), unique(tenant_id,seq), foreign key(tenant_id,request_id) references cm_redistribution(tenant_id,request_id)
);

do $$
declare t text;
begin
 foreach t in array array['cm_conversion','cm_conversion_decision','cm_snapshot','cm_redistribution','cm_redistribution_response','cm_receipt'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

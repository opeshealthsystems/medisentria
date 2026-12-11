-- MS-15/MS-17/MS-18 facility scoping. Append-only facility placement for programme records that had none (HIV and NCD enrolments, NTD cohorts).
-- The latest row for a record is its current facility. TB already carries facility_ref and acknowledged transfers, so it does not use this table.
-- A caller holding only facility-scoped grants ("facility:<uuid>") sees and acts on records placed at those facilities; unplaced records stay
-- tenant-scope only.
create table programme_record_facility (
 tenant_id uuid not null, seq bigint generated always as identity, programme varchar(16) not null check(programme in ('hiv','ncd','ntd')),
 record_id uuid not null, facility_ref varchar(60) not null check(facility_ref ~ '^facility:[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$'),
 actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq)
);
create index programme_record_facility_record on programme_record_facility(tenant_id,programme,record_id,seq);
alter table programme_record_facility enable row level security;
alter table programme_record_facility force row level security;
create policy programme_record_facility_scoped_select on programme_record_facility for select using (tenant_id=nullif(current_setting('medisentria.tenant_id',true),'')::uuid);
create policy programme_record_facility_scoped_insert on programme_record_facility for insert with check (tenant_id=nullif(current_setting('medisentria.tenant_id',true),'')::uuid);
create trigger immutable_programme_record_facility before update or delete on programme_record_facility for each row execute function deny_evidence_mutation();
grant select, insert on public.programme_record_facility to medisentria_runtime;

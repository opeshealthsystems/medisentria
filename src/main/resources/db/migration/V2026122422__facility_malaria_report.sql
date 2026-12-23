-- MS-10 facility malaria report. Which figures it shows, and in which order, is approved data; a report freezes that choice with its figures. A figure this product does not hold has no value and says why.
create table malaria_report_list (
 tenant_id uuid not null, list_id uuid not null, indicators varchar(60)[] not null check(cardinality(indicators)>0), basis_ref varchar(200) not null,
 proposed_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(), primary key(tenant_id,list_id)
);
create table malaria_report_list_event (
 tenant_id uuid not null, seq bigint generated always as identity, list_id uuid not null, state varchar(10) not null check(state in ('APPROVED','REJECTED')),
 actor varchar(255) not null, approval_ref varchar(200) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,list_id), foreign key(tenant_id,list_id) references malaria_report_list(tenant_id,list_id)
);
create table malaria_facility_report (
 tenant_id uuid not null, report_id uuid not null, facility_ref uuid not null, period_type varchar(5) not null check(period_type in ('MONTH','WEEK')), period varchar(8) not null,
 version integer not null check(version>0), list_id uuid, newest_record_at timestamptz, note varchar(500), prepared_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 check((period_type='MONTH' and period ~ '^[0-9]{4}-[0-9]{2}$') or (period_type='WEEK' and period ~ '^[0-9]{4}-W[0-9]{2}$')),
 primary key(tenant_id,report_id), unique(tenant_id,facility_ref,period,version), foreign key(tenant_id,list_id) references malaria_report_list(tenant_id,list_id)
);
create table malaria_facility_report_value (
 tenant_id uuid not null, report_id uuid not null, position integer not null, indicator varchar(60) not null, value bigint check(value>=0),
 status varchar(16) not null check(status in ('OK','NOT_COLLECTED','NOT_CONFIGURED','NO_DATA')), check((value is not null)=(status='OK')),
 primary key(tenant_id,report_id,position), unique(tenant_id,report_id,indicator), foreign key(tenant_id,report_id) references malaria_facility_report(tenant_id,report_id)
);
create table malaria_facility_report_event (
 tenant_id uuid not null, seq bigint generated always as identity, report_id uuid not null, state varchar(10) not null check(state in ('APPROVED','RETURNED')),
 actor varchar(255) not null, reason varchar(500), occurred_at timestamptz not null default clock_timestamp(), check(state='APPROVED' or reason is not null),
 primary key(tenant_id,seq), unique(tenant_id,report_id), foreign key(tenant_id,report_id) references malaria_facility_report(tenant_id,report_id)
);
-- The reviewed facility report a government report was made from.
alter table gr_report add column malaria_report_id uuid, add constraint gr_report_malaria_report foreign key(tenant_id,malaria_report_id) references malaria_facility_report(tenant_id,report_id);
do $$
declare t text;
begin
 foreach t in array array['malaria_report_list','malaria_report_list_event','malaria_facility_report','malaria_facility_report_value','malaria_facility_report_event'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

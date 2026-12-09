-- MS-34 government reporting. Official data elements are mapped by an approved, versioned mapping. A report is a stored snapshot of figures that
-- is validated, independently approved, sent through ONE adapter route and then reconciled against the receiver's import summary.
-- A successful HTTP status alone is never acceptance. All tables are append-only.
create table gr_mapping (
 tenant_id uuid not null, mapping_id uuid not null, version_label varchar(80) not null, recipient_ref varchar(200) not null, proposed_by varchar(255) not null,
 created_at timestamptz not null default clock_timestamp(), primary key(tenant_id,mapping_id), unique(tenant_id,version_label)
);
create table gr_mapping_element (
 tenant_id uuid not null, mapping_id uuid not null, indicator_key varchar(80) not null, element_ref varchar(200) not null,
 primary key(tenant_id,mapping_id,indicator_key), foreign key(tenant_id,mapping_id) references gr_mapping(tenant_id,mapping_id)
);
create table gr_mapping_event (
 tenant_id uuid not null, seq bigint generated always as identity, mapping_id uuid not null, state varchar(10) not null check(state in ('APPROVED','REJECTED')),
 actor varchar(255) not null, approval_ref varchar(200), occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), foreign key(tenant_id,mapping_id) references gr_mapping(tenant_id,mapping_id)
);
create table gr_report (
 tenant_id uuid not null, report_id uuid not null, mapping_id uuid not null, recipient_ref varchar(200) not null, period varchar(7) not null check(period ~ '^[0-9]{4}-(0[1-9]|1[0-2])$'),
 org_unit_ref varchar(200) not null, due_at timestamptz not null, version integer not null check(version>0), supersedes uuid, prepared_by varchar(255) not null,
 created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,report_id), unique(tenant_id,recipient_ref,period,version),
 foreign key(tenant_id,mapping_id) references gr_mapping(tenant_id,mapping_id)
);
create table gr_report_value (
 tenant_id uuid not null, report_id uuid not null, indicator_key varchar(80) not null, element_ref varchar(200) not null, value bigint,
 primary key(tenant_id,report_id,indicator_key), foreign key(tenant_id,report_id) references gr_report(tenant_id,report_id)
);
create table gr_report_event (
 tenant_id uuid not null, seq bigint generated always as identity, report_id uuid not null,
 state varchar(20) not null check(state in ('DRAFT','VALIDATED','VALIDATION_FAILED','APPROVED','SEND_FAILED','SENT','ACCEPTED','RECONCILIATION_ERROR')),
 actor varchar(255) not null, detail varchar(400), occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), foreign key(tenant_id,report_id) references gr_report(tenant_id,report_id)
);
create index gr_report_event_report on gr_report_event(tenant_id,report_id,seq);
create table gr_attempt (
 tenant_id uuid not null, seq bigint generated always as identity, attempt_id uuid not null, report_id uuid not null, http_status integer not null,
 receipt_ref varchar(200), imported integer, ignored integer, conflicts integer, sent_by varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,attempt_id), foreign key(tenant_id,report_id) references gr_report(tenant_id,report_id)
);
do $$
declare t text;
begin
 foreach t in array array['gr_mapping','gr_mapping_element','gr_mapping_event','gr_report','gr_report_value','gr_report_event','gr_attempt'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

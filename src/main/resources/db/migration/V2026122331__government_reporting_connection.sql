-- MS-34 government reporting over a real connection: a governed map from this product's facilities (or areas, or the whole organisation) to the receiver's organisation units, the
-- expected-reporter roster frozen with each report, named decisions before approval (small totals, true zeros, partial reports), and an outcome of its own for a send that got no clear answer.
create table gr_org_unit_map (
 tenant_id uuid not null, map_id uuid not null, recipient_ref varchar(200) not null, source_ref varchar(200) not null, external_org_unit varchar(100) not null,
 version integer not null check(version>0), basis_ref varchar(200) not null, proposed_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,map_id), unique(tenant_id,recipient_ref,source_ref,version)
);
create table gr_org_unit_map_event (
 tenant_id uuid not null, seq bigint generated always as identity, map_id uuid not null, state varchar(10) not null check(state in ('APPROVED','REJECTED')),
 actor varchar(255) not null, approval_ref varchar(200) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,map_id), foreign key(tenant_id,map_id) references gr_org_unit_map(tenant_id,map_id)
);
create table gr_report_roster (
 tenant_id uuid not null, report_id uuid not null, expected integer not null check(expected>=0), complete integer not null check(complete between 0 and expected),
 not_registered integer not null check(not_registered between 0 and expected), missing_codes varchar(100)[] not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,report_id), foreign key(tenant_id,report_id) references gr_report(tenant_id,report_id)
);
create table gr_report_decision (
 tenant_id uuid not null, seq bigint generated always as identity, decision_id uuid not null, report_id uuid not null,
 kind varchar(20) not null check(kind in ('SMALL_COUNTS','ZERO_ATTESTATION','ROSTER')),
 decision varchar(20) not null check((kind,decision) in (('SMALL_COUNTS','WITHHOLD'),('SMALL_COUNTS','SEND_WITH_BASIS'),('ZERO_ATTESTATION','ATTESTED'),('ROSTER','SEND_PARTIAL'))),
 basis_ref varchar(200) not null, indicator_keys varchar(80)[] not null, actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,decision_id), foreign key(tenant_id,report_id) references gr_report(tenant_id,report_id)
);
create index gr_report_decision_report on gr_report_decision(tenant_id,report_id,seq);
-- Written and committed before anything leaves, so a crash in the middle of a send is never mistaken for "not sent".
create table gr_attempt_claim (
 tenant_id uuid not null, attempt_id uuid not null, report_id uuid not null, sent_by varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,attempt_id), foreign key(tenant_id,report_id) references gr_report(tenant_id,report_id)
);
create index gr_attempt_claim_report on gr_attempt_claim(tenant_id,report_id);
alter table gr_attempt add column updated integer, add column outcome varchar(10) check(outcome in ('SENT','REFUSED','UNKNOWN')), add column notes varchar(300)[];
alter table gr_report add column external_org_unit varchar(100), add column org_unit_map_id uuid;
-- One route per recipient, month and organisation unit (facilities each report); overlapping units are refused by the service.
alter table gr_report drop constraint gr_report_tenant_id_recipient_ref_period_version_key;
alter table gr_report add constraint gr_report_route unique(tenant_id,recipient_ref,period,org_unit_ref,version);
alter table gr_report_event drop constraint gr_report_event_state_check;
alter table gr_report_event add constraint gr_report_event_state_check check(state in ('DRAFT','VALIDATED','VALIDATION_FAILED','APPROVED','SEND_FAILED','SENT','OUTCOME_UNKNOWN','ACCEPTED','RECONCILIATION_ERROR'));
do $$
declare t text;
begin
 foreach t in array array['gr_org_unit_map','gr_org_unit_map_event','gr_report_roster','gr_report_decision','gr_attempt_claim'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

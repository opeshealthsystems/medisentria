-- MS-21 community health workers (CommunityTask). A CHW supervisor assigns a household visit in a catchment to an ACTIVE worker of the health worker
-- registry (CORE-04 hw_worker). The assigned worker captures minimum visit data on an enrolled, unrevoked offline device (CORE-19 offline_device);
-- the household is an opaque link only (no household member details are stored). An urgent referral is never delayed: it may be raised at any
-- state through the app or a fallback channel (SMS, phone) and is acknowledged separately. A supervisor other than the capturer reviews the synced
-- visit. All tables are append-only; state is derived from the latest event. Sync lag is received_at minus the device captured_at.
create table chw_task (
 tenant_id uuid not null, task_id uuid not null, worker_id uuid not null, catchment_ref varchar(200) not null, household_link varchar(200) not null,
 due_date date not null, assigned_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,task_id), foreign key(tenant_id,worker_id) references hw_worker(tenant_id,worker_id)
);
create table chw_event (
 tenant_id uuid not null, seq bigint generated always as identity, task_id uuid not null,
 kind varchar(24) not null check(kind in ('VISIT_CAPTURED','REFERRAL_RAISED','REFERRAL_ACKNOWLEDGED','REVIEWED')),
 visit_time timestamptz, captured_at timestamptz, device_ref uuid, outcome_code varchar(60), referral_ref varchar(200), channel varchar(20), decision varchar(20),
 actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), foreign key(tenant_id,task_id) references chw_task(tenant_id,task_id),
 check(kind<>'VISIT_CAPTURED' or (visit_time is not null and captured_at is not null and device_ref is not null and outcome_code is not null)),
 check(kind<>'REFERRAL_RAISED' or (referral_ref is not null and channel in ('APP','SMS_FALLBACK','PHONE_FALLBACK'))),
 check(kind<>'REFERRAL_ACKNOWLEDGED' or referral_ref is not null),
 check(kind<>'REVIEWED' or decision in ('ACCEPTED','RETURNED'))
);
create index chw_event_task on chw_event(tenant_id,task_id,seq);
do $$
declare t text;
begin
 foreach t in array array['chw_task','chw_event'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

-- MS-04/MS-05: when a case changes after its notification went out, the authority is owed a correction. A newer correction replaces one that was not sent yet. Append-only.
create table notification_correction (
 tenant_id uuid not null, correction_id uuid not null, notification_id uuid not null, kind varchar(12) not null check(kind in ('WITHDRAWN','RECLASSIFIED')),
 classification varchar(12) check(classification in ('SUSPECTED','PROBABLE','CONFIRMED')), reason_code varchar(100) not null, created_by varchar(255) not null,
 created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,correction_id), foreign key(tenant_id,notification_id) references notification(tenant_id,notification_id), check((kind='RECLASSIFIED')=(classification is not null))
);
create index notification_correction_ref on notification_correction(tenant_id,notification_id,created_at);
create index notification_correction_created on notification_correction(tenant_id,created_at,correction_id);
create table notification_correction_event (
 tenant_id uuid not null, seq bigint generated always as identity, correction_id uuid not null, state varchar(12) not null check(state in ('SENT','ACKNOWLEDGED','REPLACED')),
 route varchar(10) check(route in ('FACILITY','OHN')), receipt_ref varchar(200), actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,correction_id,state), foreign key(tenant_id,correction_id) references notification_correction(tenant_id,correction_id),
 check((state='SENT')=(route is not null)), check((state='ACKNOWLEDGED')=(receipt_ref is not null))
);
do $$
declare t text;
begin
 foreach t in array array['notification_correction','notification_correction_event'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

-- A case joined with, or separated from, a case of another facility: whoever reported them is told.
alter table case_message drop constraint case_message_kind_check;
alter table case_message add constraint case_message_kind_check check(kind in ('CORRECTION_REQUEST','CASE_WITHDRAWN','CASE_RECLASSIFIED','CASE_JOINED','CASE_SEPARATED'));

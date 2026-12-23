-- MS-04: the queue for corrections sent through the same connection as the notification, with every attempt recorded. The original's receipt is required: a correction can never be queued before
-- the authority confirmed the notification it corrects.
alter table notification_correction_event drop constraint notification_correction_event_route_check;
alter table notification_correction_event add constraint notification_correction_event_route_check check(route in ('FACILITY','OHN','DIRECT'));
create table notification_correction_transmission (
 tenant_id uuid not null, correction_id uuid not null, idempotency_key uuid not null, contract_version varchar(20) not null, original_receipt_ref varchar(200) not null, payload varchar(4000) not null,
 payload_hash char(64) not null, queued_by varchar(255) not null, queued_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,correction_id), unique(tenant_id,idempotency_key), foreign key(tenant_id,correction_id) references notification_correction(tenant_id,correction_id)
);
create table notification_correction_transmission_event (
 tenant_id uuid not null, seq bigint generated always as identity, correction_id uuid not null, attempt_id uuid,
 state varchar(10) not null check(state in ('STARTED','HELD','DELIVERED','RETRY','FAILED','REFUSED','CANCELLED','REQUEUED')),
 http_status integer, reason varchar(60), authority_reason varchar(60), receipt_ref varchar(200), next_at timestamptz, actor varchar(255) not null,
 occurred_at timestamptz not null default clock_timestamp(),
 check((state in ('STARTED','HELD','RETRY'))=(next_at is not null)), check(state<>'DELIVERED' or receipt_ref is not null),
 primary key(tenant_id,seq), foreign key(tenant_id,correction_id) references notification_correction_transmission(tenant_id,correction_id)
);
create index notification_correction_transmission_event_ref on notification_correction_transmission_event(tenant_id,correction_id,seq);
create unique index notification_correction_transmission_one_delivery on notification_correction_transmission_event(tenant_id,correction_id) where state='DELIVERED';
do $$
declare t text;
begin
 foreach t in array array['notification_correction_transmission','notification_correction_transmission_event'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

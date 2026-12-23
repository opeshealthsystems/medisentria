-- MS-04: durable queue for disease notifications sent to the health authority, every attempt recorded, and the national intake for the same contract.
-- Append-only: the latest event is the state. next_at is when a waiting message is due, or (STARTED) when an unanswered attempt is treated as unknown and tried again
-- with the same idempotency key.
alter table notification_event drop constraint notification_event_route_check;
alter table notification_event add constraint notification_event_route_check check(route in ('FACILITY','OHN','DIRECT'));
create table notification_transmission (
 tenant_id uuid not null, notification_id uuid not null, idempotency_key uuid not null, contract_version varchar(20) not null, payload varchar(4000) not null, payload_hash char(64) not null,
 queued_by varchar(255) not null, queued_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,notification_id), unique(tenant_id,idempotency_key), foreign key(tenant_id,notification_id) references notification(tenant_id,notification_id)
);
create table notification_transmission_event (
 tenant_id uuid not null, seq bigint generated always as identity, notification_id uuid not null, attempt_id uuid,
 state varchar(10) not null check(state in ('STARTED','HELD','DELIVERED','RETRY','FAILED','REFUSED','CANCELLED','REQUEUED')),
 http_status integer, reason varchar(60), authority_reason varchar(60), receipt_ref varchar(200), next_at timestamptz, actor varchar(255) not null,
 occurred_at timestamptz not null default clock_timestamp(),
 check((state in ('STARTED','HELD','RETRY'))=(next_at is not null)), check(state<>'DELIVERED' or receipt_ref is not null),
 primary key(tenant_id,seq), foreign key(tenant_id,notification_id) references notification_transmission(tenant_id,notification_id)
);
create index notification_transmission_event_ref on notification_transmission_event(tenant_id,notification_id,seq);
create unique index notification_transmission_one_delivery on notification_transmission_event(tenant_id,notification_id) where state='DELIVERED';
-- Only values that passed validation are kept; a field that did not is null and named in problems, so stray text (a name, for instance) is never stored.
create table notification_intake (
 tenant_id uuid not null, intake_id uuid not null, sender varchar(255) not null, idempotency_key varchar(100) not null, contract_version varchar(20) not null, content_hash char(64) not null,
 notification_reference varchar(200), code_system varchar(160), code_version varchar(80), condition_code varchar(80), facility_official_code varchar(50),
 event_time timestamptz, classification varchar(10) check(classification in ('SUSPECTED','PROBABLE','CONFIRMED')), deadline timestamptz, legal_basis varchar(200),
 facility_verified boolean not null, problems varchar(400), received_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,intake_id), unique(tenant_id,sender,idempotency_key)
);
create index notification_intake_received on notification_intake(tenant_id,received_at desc,intake_id desc);
create index notification_intake_reference on notification_intake(tenant_id,sender,notification_reference);
create table notification_intake_decision (
 tenant_id uuid not null, intake_id uuid not null, decision varchar(10) not null check(decision in ('ACCEPT','REJECT')), reason_code varchar(60) not null,
 facility_official_code varchar(50), condition_code varchar(80), actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,intake_id), foreign key(tenant_id,intake_id) references notification_intake(tenant_id,intake_id)
);
do $$
declare t text;
begin
 foreach t in array array['notification_transmission','notification_transmission_event','notification_intake','notification_intake_decision'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

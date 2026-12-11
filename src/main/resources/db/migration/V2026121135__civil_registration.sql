-- MS-25 civil registration integration (split from former V43). A notice is a notification to the designated civil registry, never an official registration; the only source of a registration reference is an inbound receipt. Append-only with forced row security.
create table civil_notice (
 tenant_id uuid not null, notice_id uuid not null, notice_ref varchar(60) not null, event_type varchar(5) not null check(event_type in ('BIRTH','DEATH')),
 event_date date not null, person_link varchar(255) not null, mortality_record_id uuid, evidence_ref varchar(200) not null, recipient_ref varchar(200) not null,
 corrects_notice_id uuid, prepared_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,notice_id), unique(tenant_id,notice_ref),
 foreign key(tenant_id,mortality_record_id) references mort_record(tenant_id,record_id),
 foreign key(tenant_id,corrects_notice_id) references civil_notice(tenant_id,notice_id),
 check((event_type='DEATH')=(mortality_record_id is not null))
);
create table civil_notice_event (
 tenant_id uuid not null, seq bigint generated always as identity, notice_id uuid not null,
 state varchar(11) not null check(state in ('VALIDATED','SENT','SEND_FAILED','REGISTERED','REJECTED')),
 ref varchar(200), receipt_id uuid, actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), foreign key(tenant_id,notice_id) references civil_notice(tenant_id,notice_id)
);
create index civil_notice_event_notice on civil_notice_event(tenant_id,notice_id,seq);
create table civil_notice_attempt (
 tenant_id uuid not null, attempt_id uuid not null, notice_id uuid not null, status integer not null, actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,attempt_id), foreign key(tenant_id,notice_id) references civil_notice(tenant_id,notice_id)
);
create table civil_receipt (
 tenant_id uuid not null, receipt_id uuid not null, seq bigint generated always as identity, notice_ref varchar(60) not null,
 outcome varchar(10) not null check(outcome in ('REGISTERED','REJECTED')), registration_reference varchar(120), reason_code varchar(100),
 event_type varchar(5) not null check(event_type in ('BIRTH','DEATH')), event_date date not null, registry_person_link varchar(255), payload_hash varchar(64) not null,
 match_status varchar(9) not null check(match_status in ('MATCHED','UNMATCHED','CONFLICT')), match_reason varchar(100), notice_id uuid,
 actor varchar(255) not null, received_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,receipt_id), unique(tenant_id,seq), foreign key(tenant_id,notice_id) references civil_notice(tenant_id,notice_id),
 check((outcome='REGISTERED')=(registration_reference is not null)), check((outcome='REJECTED')=(reason_code is not null))
);
create index civil_receipt_notice on civil_receipt(tenant_id,notice_ref);

do $$
declare t text;
begin
 foreach t in array array['civil_notice','civil_notice_event','civil_notice_attempt','civil_receipt'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

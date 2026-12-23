-- Text messages to citizens. A number is used only after the person asked for it in the app and typed the code sent to it; the newest event decides. Nothing is ever changed, only added.
create table mh_phone_request (
 tenant_id uuid not null, request_id uuid not null, seq bigint generated always as identity, account_id uuid not null, phone varchar(16) not null check(phone ~ '^\+[1-9][0-9]{7,14}$'), language char(2) not null check(language in ('en','fr')),
 code_hash char(64) not null, expires_at timestamptz not null, created_at timestamptz not null default clock_timestamp(), primary key(tenant_id,request_id), foreign key(tenant_id,account_id) references mh_account(tenant_id,account_id)
);
create index mh_phone_request_account on mh_phone_request(tenant_id,account_id,seq);
create index mh_phone_request_phone on mh_phone_request(tenant_id,phone,created_at);
create table mh_phone_event (
 tenant_id uuid not null, seq bigint generated always as identity, account_id uuid not null, request_id uuid not null, state varchar(9) not null check(state in ('CONFIRMED','STOPPED')), occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,request_id,state), foreign key(tenant_id,account_id) references mh_account(tenant_id,account_id), foreign key(tenant_id,request_id) references mh_phone_request(tenant_id,request_id)
);
create index mh_phone_event_account on mh_phone_event(tenant_id,account_id,seq);
-- One neutral message may stand for several doses. recipient_id is the person who receives it.
create table mh_text (
 tenant_id uuid not null, text_id uuid not null, seq bigint generated always as identity, recipient_id uuid not null, request_id uuid not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,text_id), unique(tenant_id,text_id,recipient_id), foreign key(tenant_id,recipient_id) references imm_person(tenant_id,person_id), foreign key(tenant_id,request_id) references mh_phone_request(tenant_id,request_id)
);
create index mh_text_recipient on mh_text(tenant_id,recipient_id,created_at);
create table mh_text_dose (
 tenant_id uuid not null, recipient_id uuid not null, person_id uuid not null, vaccine_code varchar(60) not null, dose_number integer not null, due_on date not null, text_id uuid not null,
 primary key(tenant_id,recipient_id,person_id,vaccine_code,dose_number,due_on), foreign key(tenant_id,text_id,recipient_id) references mh_text(tenant_id,text_id,recipient_id), foreign key(tenant_id,person_id) references imm_person(tenant_id,person_id)
);
-- The latest event is the state; without one the message waits. next_at: when it is due again, or (STARTED) when an unanswered attempt is given up.
create table mh_text_event (
 tenant_id uuid not null, seq bigint generated always as identity, text_id uuid not null, attempt_id uuid, state varchar(9) not null check(state in ('STARTED','SENT','RETRY','FAILED','CANCELLED','REQUEUED')),
 http_status integer, reason varchar(60), provider_ref varchar(200), next_at timestamptz, actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 check((state in ('STARTED','RETRY'))=(next_at is not null)), primary key(tenant_id,seq), foreign key(tenant_id,text_id) references mh_text(tenant_id,text_id)
);
create index mh_text_event_text on mh_text_event(tenant_id,text_id,seq);
create unique index mh_text_sent_once on mh_text_event(tenant_id,text_id) where state='SENT';
do $$
declare t text;
begin
 foreach t in array array['mh_phone_request','mh_phone_event','mh_text','mh_text_dose','mh_text_event'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

-- MS-04: notifications prepared by the system and corrections sent by the system. Both are off until one person proposes and another approves a setting. Append-only.
-- RULE: what happens when a case with exactly this code is classified. RECIPIENT: an authority that may be named in a RULE, and how corrections reach it.
create table notification_setting (
 tenant_id uuid not null, setting_id uuid not null, kind varchar(9) not null check(kind in ('RULE','RECIPIENT')), code_system varchar(160), code_version varchar(80), disease_code varchar(80),
 recipient_ref varchar(200), mode varchar(16) not null, proposed_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,setting_id), check((kind='RULE')=(code_system is not null and code_version is not null and disease_code is not null)), check(kind='RULE' or (code_system is null and code_version is null and disease_code is null)),
 check((kind='RULE' and mode in ('OFF','PREPARE','PREPARE_AND_SEND')) or (kind='RECIPIENT' and mode in ('BY_HAND','AUTOMATIC'))), check(mode='OFF' or recipient_ref is not null)
);
create index notification_setting_rule on notification_setting(tenant_id,code_system,code_version,disease_code) where kind='RULE';
create index notification_setting_recipient on notification_setting(tenant_id,recipient_ref) where kind='RECIPIENT';
create table notification_setting_event (
 tenant_id uuid not null, seq bigint generated always as identity, setting_id uuid not null, state varchar(8) not null check(state in ('APPROVED','REJECTED','ENDED')), approval_ref varchar(200) not null,
 actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,setting_id,state), foreign key(tenant_id,setting_id) references notification_setting(tenant_id,setting_id)
);
-- What the system did when a case was classified or reclassified. HELD_BACK: the draft exists, but it could not be sent by itself. FAILED: there is no draft, so a person must prepare it.
create table notification_preparation (
 tenant_id uuid not null, seq bigint generated always as identity, signal_id uuid not null, notification_id uuid, outcome varchar(9) not null check(outcome in ('PREPARED','QUEUED','HELD_BACK','FAILED')), reason varchar(60),
 setting_id uuid, actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), foreign key(tenant_id,signal_id) references case_signal(tenant_id,signal_id), foreign key(tenant_id,notification_id) references notification(tenant_id,notification_id),
 foreign key(tenant_id,setting_id) references notification_setting(tenant_id,setting_id), check((outcome='FAILED')=(notification_id is null)), check((outcome in ('HELD_BACK','FAILED'))=(reason is not null))
);
create index notification_preparation_ref on notification_preparation(tenant_id,signal_id,seq);

-- A case has one notification at a time. A new version may exist only when the one before it was withdrawn before it went out (the case was reclassified).
alter table notification drop constraint notification_tenant_id_signal_id_key;
alter table notification add constraint notification_one_per_version unique(tenant_id,signal_id,notification_version);
create function notification_one_at_a_time() returns trigger language plpgsql as $$
begin
 if new.notification_version<>coalesce((select max(n.notification_version) from notification n where n.tenant_id=new.tenant_id and n.signal_id=new.signal_id),0)+1
  or exists(select 1 from notification n where n.tenant_id=new.tenant_id and n.signal_id=new.signal_id
   and (select e.state from notification_event e where e.tenant_id=n.tenant_id and e.notification_id=n.notification_id order by e.seq desc limit 1) is distinct from 'WITHDRAWN') then
  raise exception 'a case has one notification at a time' using errcode='unique_violation';
 end if;
 return new;
end $$;
create trigger notification_one_at_a_time before insert on notification for each row execute function notification_one_at_a_time();
do $$
declare t text;
begin
 foreach t in array array['notification_setting','notification_setting_event','notification_preparation'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

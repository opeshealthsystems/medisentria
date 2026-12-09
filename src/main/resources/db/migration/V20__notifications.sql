-- CORE-12 notifications. Only approved templates are sent; public channels carry only public-safe wording; a person's channel consent is checked when a
-- message is queued and again when it is sent; "sent" and "delivered" are not "acknowledged". All tables are append-only.
create table nt_template (
 tenant_id uuid not null, template_id uuid not null, template_key varchar(60) not null, version integer not null check(version > 0), channel_class varchar(10) not null check(channel_class in ('PUBLIC','SECURE')),
 body_en varchar(480) not null, body_fr varchar(480) not null, proposed_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,template_id), unique(tenant_id,template_key,version)
);
create table nt_template_event (
 tenant_id uuid not null, seq bigint generated always as identity, template_id uuid not null, state varchar(10) not null check(state in ('APPROVED','REJECTED')), approval_ref varchar(200) not null, actor varchar(255) not null,
 occurred_at timestamptz not null default clock_timestamp(), primary key(tenant_id,seq), foreign key(tenant_id,template_id) references nt_template(tenant_id,template_id)
);
create table nt_consent_event (
 tenant_id uuid not null, seq bigint generated always as identity, recipient_ref varchar(255) not null, channel varchar(10) not null check(channel in ('SMS','EMAIL','IN_APP')),
 state varchar(10) not null check(state in ('GRANTED','WITHDRAWN')), evidence_ref varchar(200) not null, actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(), primary key(tenant_id,seq)
);
create table nt_message (
 tenant_id uuid not null, message_id uuid not null, template_id uuid not null, recipient_ref varchar(255) not null, address varchar(200) not null, channel varchar(10) not null check(channel in ('SMS','EMAIL','IN_APP')),
 expires_at timestamptz not null, ack_by timestamptz, created_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,message_id), foreign key(tenant_id,template_id) references nt_template(tenant_id,template_id)
);
create table nt_message_param (
 tenant_id uuid not null, message_id uuid not null, name varchar(30) not null, value varchar(60) not null, primary key(tenant_id,message_id,name), foreign key(tenant_id,message_id) references nt_message(tenant_id,message_id)
);
create table nt_event (
 tenant_id uuid not null, seq bigint generated always as identity, message_id uuid not null, state varchar(14) not null check(state in ('SENT','DELIVERED','FAILED','FAILED_FINAL','ACKNOWLEDGED','ESCALATED','EXPIRED')),
 detail varchar(255), actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(), primary key(tenant_id,seq), foreign key(tenant_id,message_id) references nt_message(tenant_id,message_id)
);
create table nt_attempt (
 tenant_id uuid not null, attempt_id uuid not null, message_id uuid not null, http_status integer not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,attempt_id), foreign key(tenant_id,message_id) references nt_message(tenant_id,message_id)
);
do $$
declare t text;
begin
 foreach t in array array['nt_template','nt_template_event','nt_consent_event','nt_message','nt_message_param','nt_event','nt_attempt'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

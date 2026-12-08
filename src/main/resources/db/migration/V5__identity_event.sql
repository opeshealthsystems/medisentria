-- CORE-06 identity and session policy events (append-only). Invitations, MFA enrolment, session registration,
-- suspension and revocation. Authentication itself stays with the external issuer.
create table identity_event (
 tenant_id uuid not null, seq bigint generated always as identity,
 event_type varchar(30) not null check(event_type in ('INVITED','MFA_ENROLLED','SESSION_ISSUED','SUSPENDED','REACTIVATED','SESSION_REVOKED','DEVICE_REVOKED','SUBJECT_REVOKED')),
 subject varchar(255), session_ref varchar(200), device_ref varchar(100), purpose varchar(100),
 detail_ref varchar(200), actor varchar(255) not null,
 expires_at timestamptz, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq)
);
create index identity_event_subject on identity_event(tenant_id,subject,event_type);
create index identity_event_session on identity_event(tenant_id,session_ref);
create index identity_event_device on identity_event(tenant_id,device_ref);
alter table identity_event enable row level security;
alter table identity_event force row level security;
create policy identity_event_scoped_select on identity_event for select using (tenant_id=nullif(current_setting('medisentria.tenant_id',true),'')::uuid);
create policy identity_event_scoped_insert on identity_event for insert with check (tenant_id=nullif(current_setting('medisentria.tenant_id',true),'')::uuid);
create trigger immutable_identity_event before update or delete on identity_event for each row execute function deny_evidence_mutation();

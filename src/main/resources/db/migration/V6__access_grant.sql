-- CORE-07 access grants: immutable request plus append-only decision events. Deny by default.
create table access_grant (
 tenant_id uuid not null, grant_id uuid not null,
 subject varchar(255) not null, role varchar(60) not null, resource_scope varchar(100) not null,
 purpose varchar(100) not null, valid_from timestamptz not null, valid_to timestamptz not null,
 requested_by varchar(255) not null, requested_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,grant_id), check(valid_to>valid_from)
);
create index access_grant_subject on access_grant(tenant_id,subject,role);
alter table access_grant enable row level security;
alter table access_grant force row level security;
create policy access_grant_scoped_select on access_grant for select using (tenant_id=nullif(current_setting('medisentria.tenant_id',true),'')::uuid);
create policy access_grant_scoped_insert on access_grant for insert with check (tenant_id=nullif(current_setting('medisentria.tenant_id',true),'')::uuid);
create trigger immutable_access_grant before update or delete on access_grant for each row execute function deny_evidence_mutation();
create table access_grant_event (
 tenant_id uuid not null, seq bigint generated always as identity,
 grant_id uuid not null, state varchar(10) not null check(state in ('APPROVED','REJECTED','REVOKED')),
 actor varchar(255) not null, approval_ref varchar(200), occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,grant_id,state),
 foreign key(tenant_id,grant_id) references access_grant(tenant_id,grant_id)
);
alter table access_grant_event enable row level security;
alter table access_grant_event force row level security;
create policy access_grant_event_scoped_select on access_grant_event for select using (tenant_id=nullif(current_setting('medisentria.tenant_id',true),'')::uuid);
create policy access_grant_event_scoped_insert on access_grant_event for insert with check (tenant_id=nullif(current_setting('medisentria.tenant_id',true),'')::uuid);
create trigger immutable_access_grant_event before update or delete on access_grant_event for each row execute function deny_evidence_mutation();

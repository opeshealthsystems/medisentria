-- CORE-04 health worker registry (PractitionerLink). A facility administrator invites a worker (a practitioner reference at a facility; no personal identifiers beyond need).
-- An invitation is never professional verification: a registry steward other than the inviter verifies the licence and the facility appointment, with step-up. Scoped
-- permissions are granted only to a verified worker with a valid licence, for a bounded assignment period. Licence revocation and departure are recorded as events.
-- An expired or revoked licence blocks restricted signatures but never essential emergency escalation. All tables are append-only; state is derived from the latest event.
create table hw_worker (
 tenant_id uuid not null, worker_id uuid not null, practitioner_ref varchar(255) not null, facility_ref varchar(200) not null, cadre_code varchar(60) not null,
 invited_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,worker_id), unique(tenant_id,practitioner_ref,facility_ref)
);
create table hw_event (
 tenant_id uuid not null, seq bigint generated always as identity, worker_id uuid not null,
 kind varchar(20) not null check(kind in ('VERIFIED','SCOPE_GRANTED','LICENCE_REVOKED','REVOKED')),
 licence_ref varchar(200), licence_expiry date, appointment_ref varchar(200), scope_ref varchar(200), assignment_start date, assignment_end date, reason_code varchar(60),
 actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), foreign key(tenant_id,worker_id) references hw_worker(tenant_id,worker_id),
 check(kind<>'VERIFIED' or (licence_ref is not null and licence_expiry is not null and appointment_ref is not null)),
 check(kind<>'SCOPE_GRANTED' or (scope_ref is not null and assignment_start is not null and assignment_end is not null and assignment_end>=assignment_start)),
 check(kind not in ('LICENCE_REVOKED','REVOKED') or reason_code is not null)
);
create index hw_event_worker on hw_event(tenant_id,worker_id,seq);
do $$
declare t text;
begin
 foreach t in array array['hw_worker','hw_event'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

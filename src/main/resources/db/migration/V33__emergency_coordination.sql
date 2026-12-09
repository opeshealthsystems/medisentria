-- MS-31 public health emergency coordination. An emergency is opened by a coordinator (optionally from a confirmed outbreak incident). A response level is only ever DECLARED
-- by a person holding the emergency authority role (with step-up) who is not the person who requested it; nothing in the system declares automatically. Action owners, resource
-- requests (fulfilled by someone other than the requester) and communications (draft -> approved by someone other than the author -> issued) are append-only events. Closing needs
-- every action done or waived with a reason, and a review by someone other than the coordinator. All tables are append-only.
create table ec_emergency (
 tenant_id uuid not null, emergency_id uuid not null, emergency_ref varchar(60) not null, title varchar(200) not null, incident_id uuid, coordinator varchar(255) not null,
 created_at timestamptz not null default clock_timestamp(), primary key(tenant_id,emergency_id), unique(tenant_id,emergency_ref), unique(tenant_id,incident_id),
 foreign key(tenant_id,incident_id) references ob_incident(tenant_id,incident_id)
);
create table ec_level_request (
 tenant_id uuid not null, request_id uuid not null, emergency_id uuid not null, response_level varchar(7) not null check(response_level in ('LEVEL_1','LEVEL_2','LEVEL_3')), reason_code varchar(100) not null,
 requested_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(), primary key(tenant_id,request_id), foreign key(tenant_id,emergency_id) references ec_emergency(tenant_id,emergency_id)
);
create table ec_level_decision (
 tenant_id uuid not null, seq bigint generated always as identity, request_id uuid not null, decision varchar(8) not null check(decision in ('DECLARED','REJECTED')), authority_ref varchar(200) not null,
 actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(), primary key(tenant_id,seq), unique(tenant_id,request_id), foreign key(tenant_id,request_id) references ec_level_request(tenant_id,request_id)
);
create table ec_action (
 tenant_id uuid not null, action_id uuid not null, emergency_id uuid not null, title varchar(200) not null, action_owner varchar(255) not null, due_at timestamptz not null, created_by varchar(255) not null,
 created_at timestamptz not null default clock_timestamp(), primary key(tenant_id,action_id), foreign key(tenant_id,emergency_id) references ec_emergency(tenant_id,emergency_id)
);
create table ec_action_event (
 tenant_id uuid not null, seq bigint generated always as identity, action_id uuid not null, state varchar(6) not null check(state in ('DONE','WAIVED')), outcome_ref varchar(200), reason_code varchar(100),
 actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(), primary key(tenant_id,seq), unique(tenant_id,action_id), foreign key(tenant_id,action_id) references ec_action(tenant_id,action_id),
 check((state='DONE' and outcome_ref is not null) or (state='WAIVED' and reason_code is not null))
);
create table ec_resource (
 tenant_id uuid not null, resource_id uuid not null, emergency_id uuid not null, kind varchar(60) not null, quantity integer not null check(quantity between 1 and 1000000), requested_by varchar(255) not null,
 created_at timestamptz not null default clock_timestamp(), primary key(tenant_id,resource_id), foreign key(tenant_id,emergency_id) references ec_emergency(tenant_id,emergency_id)
);
create table ec_resource_event (
 tenant_id uuid not null, seq bigint generated always as identity, resource_id uuid not null, state varchar(9) not null check(state in ('APPROVED','REJECTED','FULFILLED')), ref varchar(200), actor varchar(255) not null,
 occurred_at timestamptz not null default clock_timestamp(), primary key(tenant_id,seq), unique(tenant_id,resource_id,state), foreign key(tenant_id,resource_id) references ec_resource(tenant_id,resource_id),
 check(state<>'FULFILLED' or ref is not null)
);
create table ec_communication (
 tenant_id uuid not null, comm_id uuid not null, emergency_id uuid not null, audience varchar(60) not null, text_ref varchar(200) not null, author varchar(255) not null,
 created_at timestamptz not null default clock_timestamp(), primary key(tenant_id,comm_id), foreign key(tenant_id,emergency_id) references ec_emergency(tenant_id,emergency_id)
);
create table ec_communication_event (
 tenant_id uuid not null, seq bigint generated always as identity, comm_id uuid not null, state varchar(8) not null check(state in ('APPROVED','REJECTED','ISSUED')), actor varchar(255) not null,
 occurred_at timestamptz not null default clock_timestamp(), primary key(tenant_id,seq), unique(tenant_id,comm_id,state), foreign key(tenant_id,comm_id) references ec_communication(tenant_id,comm_id)
);
create table ec_closure (
 tenant_id uuid not null, seq bigint generated always as identity, emergency_id uuid not null, review_ref varchar(200) not null, actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,emergency_id), foreign key(tenant_id,emergency_id) references ec_emergency(tenant_id,emergency_id)
);
do $$
declare t text;
begin
 foreach t in array array['ec_emergency','ec_level_request','ec_level_decision','ec_action','ec_action_event','ec_resource','ec_resource_event','ec_communication','ec_communication_event','ec_closure'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

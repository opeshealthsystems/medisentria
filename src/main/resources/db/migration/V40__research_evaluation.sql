-- MS-32 research and programme evaluation. A research request names the protocol, ethics approval, data-use agreement, requested aggregate variables and retention. It is proposed by a researcher
-- and decided once by a different data governance reviewer (step-up); an approved request can later be revoked. Only aggregate outputs can ever be requested: an output is checked against the approved
-- variable list, the small-count rule and the identifier rules, approved by a reviewer, sent once per attempt and reconciled against the receiver's receipt. There is no patient-level table or column here.
-- A programme evaluation record is versioned and cites published indicators (MS-33); its findings need approval. Every table is append-only with forced row level security.
create table rs_request (
 tenant_id uuid not null, request_id uuid not null, title varchar(200) not null, research_question varchar(1000) not null, protocol_ref varchar(200) not null, ethics_ref varchar(200) not null,
 data_use_agreement_ref varchar(200) not null, recipient_ref varchar(200) not null, retention_days integer not null check(retention_days between 1 and 3650), expires_on date not null,
 content_hash char(64) not null, created_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(), primary key(tenant_id,request_id)
);
create table rs_request_variable (
 tenant_id uuid not null, request_id uuid not null, variable_key varchar(60) not null, primary key(tenant_id,request_id,variable_key), foreign key(tenant_id,request_id) references rs_request(tenant_id,request_id)
);
create table rs_request_event (
 tenant_id uuid not null, seq bigint generated always as identity, request_id uuid not null, state varchar(10) not null check(state in ('APPROVED','REJECTED','REVOKED')), approval_ref varchar(200) not null,
 actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(), primary key(tenant_id,seq), foreign key(tenant_id,request_id) references rs_request(tenant_id,request_id)
);
create table rs_output (
 tenant_id uuid not null, output_id uuid not null, request_id uuid not null, period varchar(7) not null check(period ~ '^[0-9]{4}-(0[1-9]|1[0-2])$'), level varchar(10) not null check(level = 'AGGREGATE'),
 definition_hash char(64) not null, content_hash char(64) not null, created_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,output_id), foreign key(tenant_id,request_id) references rs_request(tenant_id,request_id)
);
create table rs_output_figure (
 tenant_id uuid not null, output_id uuid not null, variable_key varchar(60) not null, figure_value bigint check(figure_value is null or figure_value >= 0),
 status varchar(20) not null check(status in ('OK','NOT_CONFIGURED','SUPPRESSED')), check((status='OK') = (figure_value is not null)),
 primary key(tenant_id,output_id,variable_key), foreign key(tenant_id,output_id) references rs_output(tenant_id,output_id)
);
create table rs_output_source (
 tenant_id uuid not null, output_id uuid not null, source varchar(30) not null, last_received timestamptz, freshness varchar(10) not null,
 primary key(tenant_id,output_id,source), foreign key(tenant_id,output_id) references rs_output(tenant_id,output_id)
);
create table rs_output_event (
 tenant_id uuid not null, seq bigint generated always as identity, output_id uuid not null, state varchar(12) not null check(state in ('APPROVED','REJECTED','SENT','SEND_FAILED','RECONCILED')),
 reference varchar(200), actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(), primary key(tenant_id,seq), foreign key(tenant_id,output_id) references rs_output(tenant_id,output_id)
);
create table rs_attempt (
 tenant_id uuid not null, attempt_id uuid not null, output_id uuid not null, http_status integer not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,attempt_id), foreign key(tenant_id,output_id) references rs_output(tenant_id,output_id)
);
-- A versioned programme evaluation record. A changed question, comparison or finding is a NEW version of the same key.
create table rs_evaluation (
 tenant_id uuid not null, evaluation_id uuid not null, evaluation_key varchar(60) not null, version integer not null check(version >= 1), question varchar(1000) not null,
 comparison_start varchar(7) not null check(comparison_start ~ '^[0-9]{4}-(0[1-9]|1[0-2])$'), comparison_end varchar(7) not null check(comparison_end ~ '^[0-9]{4}-(0[1-9]|1[0-2])$'),
 findings varchar(4000) not null, content_hash char(64) not null, created_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,evaluation_id), unique(tenant_id,evaluation_key,version), check(comparison_start <= comparison_end)
);
create table rs_evaluation_indicator (
 tenant_id uuid not null, evaluation_id uuid not null, indicator_id uuid not null, primary key(tenant_id,evaluation_id,indicator_id),
 foreign key(tenant_id,evaluation_id) references rs_evaluation(tenant_id,evaluation_id), foreign key(tenant_id,indicator_id) references ni_indicator(tenant_id,indicator_id)
);
create table rs_evaluation_event (
 tenant_id uuid not null, seq bigint generated always as identity, evaluation_id uuid not null, state varchar(10) not null check(state in ('APPROVED','REJECTED')), approval_ref varchar(200) not null,
 actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(), primary key(tenant_id,seq), unique(tenant_id,evaluation_id), foreign key(tenant_id,evaluation_id) references rs_evaluation(tenant_id,evaluation_id)
);
do $$
declare t text;
begin
 foreach t in array array['rs_request','rs_request_variable','rs_request_event','rs_output','rs_output_figure','rs_output_source','rs_output_event','rs_attempt','rs_evaluation','rs_evaluation_indicator','rs_evaluation_event'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

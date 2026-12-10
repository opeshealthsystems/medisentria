-- MS-23 pharmacovigilance. Reports of suspected adverse drug reactions (ADR) and of product quality complaints (QUALITY) for medicines. A medicine product reference is an opaque
-- product ref with a batch or lot; there is no link to any stock system. A report names a listed product (batch validated against the reference) or only a medicine code with the batch
-- explicitly unknown; it is never guessed. Association (temporal) and causality are separate: the finding exists only in pv_assessment, written by an assessor who is neither the
-- submitter nor the triager. Status is derived from append-only events; an outcome update is a new event. A signal is a count of patients reporting a product and reaction crossing an
-- approved threshold (proposed and approved by different people); it is a signal for human review, never a confirmed safety conclusion, and no recall decision is made here. A regulatory
-- submission is only a record of an outbound message to an external authority; nothing is transmitted. All tables are append-only.
create table pv_product (
 tenant_id uuid not null, product_id uuid not null, product_ref varchar(80) not null, medicine_code varchar(60) not null, batch_ref varchar(80) not null,
 registered_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,product_id), unique(tenant_id,product_ref)
);
create table pv_report (
 tenant_id uuid not null, report_id uuid not null, report_ref varchar(60) not null, report_type varchar(7) not null check(report_type in ('ADR','QUALITY')),
 patient_link varchar(255), exposure varchar(14) not null check(exposure in ('LISTED_PRODUCT','MEDICINE_ONLY')), product_id uuid, medicine_code varchar(60) not null, batch_ref varchar(80),
 reaction_code varchar(60), defect_code varchar(60), exposure_start timestamptz, onset_time timestamptz not null, seriousness varchar(11) not null check(seriousness in ('SERIOUS','NON_SERIOUS')),
 association varchar(14) not null check(association in ('TEMPORAL_ONLY','NOT_APPLICABLE')), submitted_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,report_id), unique(tenant_id,report_ref), foreign key(tenant_id,product_id) references pv_product(tenant_id,product_id),
 check((exposure='LISTED_PRODUCT' and product_id is not null and batch_ref is not null) or (exposure='MEDICINE_ONLY' and product_id is null and batch_ref is null)),
 check((report_type='ADR' and patient_link is not null and reaction_code is not null and defect_code is null and association='TEMPORAL_ONLY')
    or (report_type='QUALITY' and patient_link is null and reaction_code is null and defect_code is not null and association='NOT_APPLICABLE'))
);
create table pv_triage (
 tenant_id uuid not null, seq bigint generated always as identity, report_id uuid not null, urgency varchar(7) not null check(urgency in ('URGENT','ROUTINE')), reason_code varchar(100) not null,
 actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,report_id), foreign key(tenant_id,report_id) references pv_report(tenant_id,report_id)
);
create table pv_assignment (
 tenant_id uuid not null, seq bigint generated always as identity, report_id uuid not null, assessor varchar(255) not null, actor varchar(255) not null,
 occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,report_id), foreign key(tenant_id,report_id) references pv_report(tenant_id,report_id)
);
create table pv_assessment (
 tenant_id uuid not null, seq bigint generated always as identity, report_id uuid not null,
 finding varchar(30) not null check(finding in ('CONSISTENT_WITH_MEDICINE','INDETERMINATE','COINCIDENTAL','UNCLASSIFIABLE','DEFECT_CONFIRMED','DEFECT_NOT_CONFIRMED','INCONCLUSIVE')),
 review_ref varchar(200) not null, actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,report_id), foreign key(tenant_id,report_id) references pv_report(tenant_id,report_id)
);
create table pv_outcome (
 tenant_id uuid not null, outcome_id uuid not null, seq bigint generated always as identity, report_id uuid not null,
 outcome varchar(14) not null check(outcome in ('RECOVERED','RECOVERING','NOT_RECOVERED','SEQUELAE','DIED','UNKNOWN')),
 review_ref varchar(200) not null, actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,outcome_id), unique(tenant_id,seq), foreign key(tenant_id,report_id) references pv_report(tenant_id,report_id)
);
create table pv_threshold (
 tenant_id uuid not null, threshold_id uuid not null, medicine_code varchar(60) not null, reaction_code varchar(60) not null, window_days integer not null check(window_days between 1 and 730),
 min_patients integer not null check(min_patients between 2 and 100000), version_label varchar(60) not null, proposed_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,threshold_id), unique(tenant_id,medicine_code,reaction_code,version_label)
);
create table pv_threshold_event (
 tenant_id uuid not null, seq bigint generated always as identity, threshold_id uuid not null, state varchar(10) not null check(state in ('APPROVED','REJECTED')), approval_ref varchar(200) not null,
 actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(), primary key(tenant_id,seq), foreign key(tenant_id,threshold_id) references pv_threshold(tenant_id,threshold_id)
);
create table pv_evaluation (
 tenant_id uuid not null, evaluation_id uuid not null, threshold_id uuid not null, as_of date not null, window_start date not null, report_count integer not null, patient_count integer not null,
 coincidental_excluded integer not null, outcome varchar(20) not null check(outcome in ('SIGNAL_FOR_REVIEW','BELOW_THRESHOLD')), evaluated_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,evaluation_id), unique(tenant_id,threshold_id,as_of), foreign key(tenant_id,threshold_id) references pv_threshold(tenant_id,threshold_id)
);
create table pv_signal_review (
 tenant_id uuid not null, seq bigint generated always as identity, evaluation_id uuid not null, decision varchar(12) not null check(decision in ('INVESTIGATE','DISMISS')), reason_code varchar(100),
 actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(), primary key(tenant_id,seq), unique(tenant_id,evaluation_id),
 foreign key(tenant_id,evaluation_id) references pv_evaluation(tenant_id,evaluation_id), check(decision<>'DISMISS' or reason_code is not null)
);
create table pv_submission (
 tenant_id uuid not null, submission_id uuid not null, evaluation_id uuid not null, authority_ref varchar(120) not null, contract_version varchar(20) not null, payload_hash varchar(64) not null,
 approval_ref varchar(200) not null, state varchar(20) not null check(state='RECORDED_NOT_SENT'), recorded_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,submission_id), unique(tenant_id,evaluation_id,authority_ref), foreign key(tenant_id,evaluation_id) references pv_evaluation(tenant_id,evaluation_id)
);
do $$
declare t text;
begin
 foreach t in array array['pv_product','pv_report','pv_triage','pv_assignment','pv_assessment','pv_outcome','pv_threshold','pv_threshold_event','pv_evaluation','pv_signal_review','pv_submission'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

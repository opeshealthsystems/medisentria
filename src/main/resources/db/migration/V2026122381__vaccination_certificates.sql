-- MS-11: vaccination certificates, test stage. How long a vaccination counts is approved data (two people), never code. A certificate rests on one recorded dose and is signed; it is cancelled, never edited.
-- The signed text is kept so the holder can show it again. All tables are append-only.
create table cert_rule (
 tenant_id uuid not null, rule_id uuid not null, disease_code varchar(40) not null, vaccine_code varchar(60) not null, doses_required integer not null check(doses_required between 1 and 10),
 valid_after_days integer not null check(valid_after_days between 0 and 365), valid_days integer check(valid_days between 1 and 36500), international boolean not null, basis_ref varchar(200) not null,
 proposed_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(), primary key(tenant_id,rule_id)
);
create table cert_rule_product (
 tenant_id uuid not null, rule_id uuid not null, product_id varchar(120) not null, product_name varchar(160) not null, manufacturer varchar(160) not null,
 primary key(tenant_id,rule_id,product_id), foreign key(tenant_id,rule_id) references cert_rule(tenant_id,rule_id)
);
create table cert_rule_event (
 tenant_id uuid not null, seq bigint generated always as identity, rule_id uuid not null, state varchar(10) not null check(state in ('APPROVED','REJECTED')), approval_ref varchar(200) not null,
 actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(), primary key(tenant_id,seq), unique(tenant_id,rule_id), foreign key(tenant_id,rule_id) references cert_rule(tenant_id,rule_id)
);
create table cert_certificate (
 tenant_id uuid not null, certificate_id uuid not null, number varchar(12) not null, person_id uuid not null, dose_id uuid not null, rule_id uuid not null, product_id varchar(120) not null,
 holder_name varchar(250) not null, birth_date date not null, sex varchar(20) not null, nationality char(3), document_type varchar(20), document_number varchar(40), guardian_name varchar(160),
 clinician_name varchar(160) not null, institution_code varchar(50) not null, institution_name varchar(120) not null, given_on date not null, batch_ref varchar(120) not null, dose_number integer not null,
 valid_from date not null, valid_to date, signed_text varchar(4000) not null, fingerprint char(64) not null, key_id varchar(16) not null, signature_ends date not null,
 issued_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,certificate_id), unique(tenant_id,number), unique(tenant_id,fingerprint),
 foreign key(tenant_id,person_id) references imm_person(tenant_id,person_id), foreign key(tenant_id,dose_id) references imm_dose(tenant_id,dose_id), foreign key(tenant_id,rule_id) references cert_rule(tenant_id,rule_id)
);
create index cert_certificate_person on cert_certificate(tenant_id,person_id,created_at);
create index cert_certificate_dose on cert_certificate(tenant_id,dose_id);
create index cert_certificate_created on cert_certificate(tenant_id,created_at,certificate_id);
create table cert_cancellation (
 tenant_id uuid not null, seq bigint generated always as identity, certificate_id uuid not null, reason_code varchar(100) not null, actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,certificate_id), foreign key(tenant_id,certificate_id) references cert_certificate(tenant_id,certificate_id)
);
do $$
declare t text;
begin
 foreach t in array array['cert_rule','cert_rule_product','cert_rule_event','cert_certificate','cert_cancellation'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

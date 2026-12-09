-- CORE-11 forms engine. A form version is bilingual typed fields with simple branching (no expressions), reviewed by a second person before it is published.
-- Identifier fields must be declared with a justification, and every response points to the exact form version it was captured on. All tables are append-only.
create table fm_form (
 tenant_id uuid not null, form_id uuid not null, form_key varchar(60) not null, version integer not null check(version > 0), proposed_by varchar(255) not null,
 created_at timestamptz not null default clock_timestamp(), primary key(tenant_id,form_id), unique(tenant_id,form_key,version)
);
create table fm_field (
 tenant_id uuid not null, form_id uuid not null, field_id varchar(40) not null, ordinal integer not null, field_type varchar(12) not null check(field_type in ('TEXT','NUMBER','DATE','CHOICE','BOOLEAN','IDENTIFIER')),
 required boolean not null, label_en varchar(200) not null check(length(trim(label_en)) > 0), label_fr varchar(200) not null check(length(trim(label_fr)) > 0), choices varchar(500),
 min_value numeric, max_value numeric, show_if_field varchar(40), show_if_value varchar(60), justification_ref varchar(200),
 primary key(tenant_id,form_id,field_id), unique(tenant_id,form_id,ordinal), foreign key(tenant_id,form_id) references fm_form(tenant_id,form_id)
);
create table fm_form_event (
 tenant_id uuid not null, seq bigint generated always as identity, form_id uuid not null, state varchar(10) not null check(state in ('APPROVED','REJECTED','RETIRED')), approval_ref varchar(200) not null, actor varchar(255) not null,
 occurred_at timestamptz not null default clock_timestamp(), primary key(tenant_id,seq), foreign key(tenant_id,form_id) references fm_form(tenant_id,form_id)
);
create table fm_response (
 tenant_id uuid not null, response_id uuid not null, form_id uuid not null, submitted_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,response_id), foreign key(tenant_id,form_id) references fm_form(tenant_id,form_id)
);
create table fm_answer (
 tenant_id uuid not null, response_id uuid not null, field_id varchar(40) not null, answer_value varchar(500) not null, primary key(tenant_id,response_id,field_id), foreign key(tenant_id,response_id) references fm_response(tenant_id,response_id)
);
do $$
declare t text;
begin
 foreach t in array array['fm_form','fm_field','fm_form_event','fm_response','fm_answer'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

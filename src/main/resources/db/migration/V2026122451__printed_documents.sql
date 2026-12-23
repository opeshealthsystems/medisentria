-- Register of documents that people print or download. It holds the number, the kind and a fingerprint of the content, never the content and never a person's data. Append-only: a document is withdrawn, not edited.
create table printed_document (
 tenant_id uuid not null, document_id uuid not null, number varchar(13) not null check(number ~ '^DOC-[2-9A-HJ-NP-Z]{4}-[2-9A-HJ-NP-Z]{4}$'), kind varchar(60) not null, capability varchar(120) not null,
 period varchar(40), place varchar(120), language char(2) not null check(language in ('en','fr')), content_hash char(64) not null check(content_hash ~ '^[0-9a-f]{64}$'),
 issued_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,document_id), unique(number), unique(tenant_id,document_id,number)
);
create index printed_document_mine on printed_document(tenant_id,issued_by,created_at desc,document_id desc);
create table printed_document_event (
 tenant_id uuid not null, seq bigint generated always as identity, document_id uuid not null, number varchar(13) not null, event varchar(10) not null check(event in ('PRINT','PDF','CSV','FHIR','WITHDRAWN')),
 actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(), primary key(tenant_id,seq), foreign key(tenant_id,document_id,number) references printed_document(tenant_id,document_id,number)
);
create index printed_document_event_document on printed_document_event(tenant_id,document_id);
create unique index printed_document_withdrawn_once on printed_document_event(number) where event='WITHDRAWN';
do $$
declare t text;
begin
 foreach t in array array['printed_document','printed_document_event'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  -- The public check has no organisation: inside its own transaction it can see one number, the one that was asked for, and no other row.
  execute format('create policy %I on %I for select using (number=nullif(current_setting(''medisentria.document_number'',true),''''))', t||'_by_number', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

-- CORE-03/CORE-15: a partner reaches live data only under a signed agreement with an end date. A renewal is a new row; the latest one counts. A live client without one is refused.
create table api_client_agreement (
 tenant_id uuid not null, seq bigint generated always as identity, client_id uuid not null, agreement_ref varchar(200) not null, valid_to date not null, actor varchar(255) not null,
 occurred_at timestamptz not null default clock_timestamp(), primary key(tenant_id,seq), foreign key(tenant_id,client_id) references api_client(tenant_id,client_id)
);
create index api_client_agreement_client on api_client_agreement(tenant_id,client_id,seq);
alter table api_client_agreement enable row level security;
alter table api_client_agreement force row level security;
create policy api_client_agreement_scoped_select on api_client_agreement for select using (tenant_id=nullif(current_setting('medisentria.tenant_id',true),'')::uuid);
create policy api_client_agreement_scoped_insert on api_client_agreement for insert with check (tenant_id=nullif(current_setting('medisentria.tenant_id',true),'')::uuid);
create trigger immutable_api_client_agreement before update or delete on api_client_agreement for each row execute function deny_evidence_mutation();
grant select, insert on public.api_client_agreement to medisentria_runtime;

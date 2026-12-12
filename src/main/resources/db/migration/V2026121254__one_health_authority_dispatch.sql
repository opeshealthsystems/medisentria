-- MS-26: each attempt to send a referral to a cross-sector authority through a secured contract transport. Append-only; the latest attempt is the dispatch state.
-- A 2xx only means the authority endpoint accepted the referral; the authority's decision still arrives as feedback.
create table oh_referral_dispatch (
 tenant_id uuid not null, attempt_id uuid not null, seq bigint generated always as identity, referral_id uuid not null,
 contract_version varchar(40) not null, http_status integer, outcome varchar(12) not null check(outcome in ('ACCEPTED','FAILED','UNAVAILABLE')),
 actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,attempt_id), unique(tenant_id,seq), foreign key(tenant_id,referral_id) references oh_referral(tenant_id,referral_id)
);
create index oh_referral_dispatch_ref on oh_referral_dispatch(tenant_id,referral_id,seq);
alter table oh_referral_dispatch enable row level security;
alter table oh_referral_dispatch force row level security;
create policy oh_referral_dispatch_scoped_select on oh_referral_dispatch for select using (tenant_id=nullif(current_setting('medisentria.tenant_id',true),'')::uuid);
create policy oh_referral_dispatch_scoped_insert on oh_referral_dispatch for insert with check (tenant_id=nullif(current_setting('medisentria.tenant_id',true),'')::uuid);
create trigger immutable_oh_referral_dispatch before update or delete on oh_referral_dispatch for each row execute function deny_evidence_mutation();
grant select, insert on public.oh_referral_dispatch to medisentria_runtime;

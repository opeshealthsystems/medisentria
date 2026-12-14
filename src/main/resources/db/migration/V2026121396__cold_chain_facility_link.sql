-- MS-14 governed facility link. Cold-chain sensors and lots carry only a free-text location. A link ties one location to one registered facility (CORE-03), or, with a null
-- facility, withdraws the location's link. A link changes who can see a location's excursions on a facility dashboard, so it is proposed by one person and approved by a
-- different one (step-up); a rejected or undecided proposal changes nothing. The current link of a location is the latest APPROVED decision. Append-only, forced RLS.
create table cc_location_link (
 tenant_id uuid not null, link_id uuid not null, location_ref varchar(255) not null, facility_ref uuid, proposed_by varchar(255) not null,
 created_at timestamptz not null default clock_timestamp(), primary key(tenant_id,link_id)
);
create index cc_location_link_location on cc_location_link(tenant_id,location_ref);
create table cc_location_link_decision (
 tenant_id uuid not null, seq bigint generated always as identity, link_id uuid not null, decision varchar(8) not null check(decision in ('APPROVED','REJECTED')),
 approval_ref varchar(200) not null, actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,link_id), foreign key(tenant_id,link_id) references cc_location_link(tenant_id,link_id)
);
do $$
declare t text;
begin
 foreach t in array array['cc_location_link','cc_location_link_decision'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

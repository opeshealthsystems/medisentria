-- MS-34 organisation-unit codes from one file: every changed code of the file is one version, proposed by one person and decided as a whole by another. Append-only like single codes.
create table gr_org_unit_batch (
 tenant_id uuid not null, batch_id uuid not null, recipient_ref varchar(200) not null, file_name varchar(200) not null, file_hash varchar(64) not null check(file_hash ~ '^[0-9a-f]{64}$'),
 basis_ref varchar(200) not null, changes integer not null check(changes>0), unchanged integer not null check(unchanged>=0), blank integer not null check(blank>=0),
 proposed_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,batch_id)
);
alter table gr_org_unit_map add column batch_id uuid, add constraint gr_org_unit_map_batch foreign key(tenant_id,batch_id) references gr_org_unit_batch(tenant_id,batch_id);
create index gr_org_unit_map_by_batch on gr_org_unit_map(tenant_id,batch_id) where batch_id is not null;
create index gr_org_unit_map_external on gr_org_unit_map(tenant_id,recipient_ref,external_org_unit);
-- Facilities without an approved code at the recipient whose figures are not in the report; frozen with it like the rest of the roster.
alter table gr_report_roster add column left_out integer not null default 0 check(left_out>=0), add column left_out_codes varchar(100)[] not null default '{}';
do $$
declare t text;
begin
 foreach t in array array['gr_org_unit_batch'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

-- Defense in depth against missing application WHERE predicates.
-- Role owners are forced through RLS; superusers and BYPASSRLS roles still bypass it.
alter table episode enable row level security;
alter table episode force row level security;
alter table episode_evidence enable row level security;
alter table episode_evidence force row level security;

create policy episode_scoped_select on episode for select using (
 tenant_id=nullif(current_setting('medisentria.tenant_id',true),'')::uuid
 and facility_id=nullif(current_setting('medisentria.facility_id',true),'')::uuid
);
create policy episode_scoped_insert on episode for insert with check (
 tenant_id=nullif(current_setting('medisentria.tenant_id',true),'')::uuid
 and facility_id=nullif(current_setting('medisentria.facility_id',true),'')::uuid
);
-- SELECT FOR UPDATE needs UPDATE privileges and policy visibility. Actual mutation is forbidden.
create policy episode_scoped_lock on episode for update using (
 tenant_id=nullif(current_setting('medisentria.tenant_id',true),'')::uuid
 and facility_id=nullif(current_setting('medisentria.facility_id',true),'')::uuid
) with check (
 tenant_id=nullif(current_setting('medisentria.tenant_id',true),'')::uuid
 and facility_id=nullif(current_setting('medisentria.facility_id',true),'')::uuid
);
create trigger immutable_episode before update or delete on episode for each row execute function deny_evidence_mutation();

create policy evidence_scoped_select on episode_evidence for select using (
 tenant_id=nullif(current_setting('medisentria.tenant_id',true),'')::uuid
 and facility_id=nullif(current_setting('medisentria.facility_id',true),'')::uuid
);
create policy evidence_scoped_insert on episode_evidence for insert with check (
 tenant_id=nullif(current_setting('medisentria.tenant_id',true),'')::uuid
 and facility_id=nullif(current_setting('medisentria.facility_id',true),'')::uuid
);

-- MS-19 facility scoping: an episode may name the activated facility that manages it. Facility-scoped grants (resource_scope facility:<id>)
-- see and act only on episodes of their facilities; episodes without a facility stay visible to tenant-wide grants only. Nullable for earlier rows.
alter table mn_episode add column facility_ref uuid;
create index mn_episode_facility on mn_episode(tenant_id,facility_ref);

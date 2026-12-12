-- MS-25 facility scoping: a notice may name the activated facility that prepared it. Facility-scoped grants see and send only their facilities'
-- notices; notices without a facility stay visible to tenant-wide grants only. Nullable for earlier rows.
alter table civil_notice add column facility_ref uuid;
create index civil_notice_facility on civil_notice(tenant_id,facility_ref);

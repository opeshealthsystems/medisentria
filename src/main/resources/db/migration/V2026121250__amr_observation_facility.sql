-- MS-22 structured scope: an observation may carry the activated facility that produced it, so a facility-scoped aggregate counts only that facility's observations.
-- Nullable so earlier observations stay valid; they count only in the national scope.
alter table amr_observation add column facility_ref uuid;
create index amr_observation_facility on amr_observation(tenant_id,facility_ref,period);

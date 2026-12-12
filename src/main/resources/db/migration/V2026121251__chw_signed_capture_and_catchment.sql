-- MS-21: a captured visit carries the enrolled device's Ed25519 signature over the canonical visit text (verified against offline_device.public_key
-- before it is stored), and a task's catchment is a published CORE-01 geography unit, pinned to the geography version in force at assignment.
-- Nullable so rows written before this change stay valid; the service requires both for new writes.
alter table chw_event add column device_signature varchar(200);
alter table chw_task add column geography_version_id uuid;

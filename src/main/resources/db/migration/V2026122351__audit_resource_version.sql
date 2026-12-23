-- CORE-17: an audit event can also say which version of the record it acted on. Null on every event written before this column existed and wherever the service does not know a version.
-- The version is part of the hash of an event that has one; events without one keep the hash they were written with, so the existing chain verifies unchanged (AuditService.hash).
alter table audit_event add column resource_version varchar(100);

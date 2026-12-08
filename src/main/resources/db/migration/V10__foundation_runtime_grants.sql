-- Runtime login: INSERT and SELECT only on every foundation table. No UPDATE, DELETE, TRUNCATE or DDL.
grant select, insert on
 public.audit_event, public.identity_event, public.access_grant, public.access_grant_event,
 public.geography_version, public.geography_unit, public.geography_event,
 public.facility_submission, public.facility_event,
 public.terminology_release, public.terminology_code, public.terminology_mapping, public.terminology_active
to medisentria_runtime;

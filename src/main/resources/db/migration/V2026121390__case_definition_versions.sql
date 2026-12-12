-- MS-03 versioned case-definition register. A case policy is one numbered version of the definition for an exact code system, code version and condition code.
-- The version and the classification criteria are written once at proposal (case_policy stays immutable). Rows proposed before this migration have no stored
-- number: the service numbers them by proposal order, which new versions continue. A unique index refuses two proposals claiming the same number.
alter table case_policy add column definition_version integer check (definition_version is null or definition_version >= 1);
alter table case_policy add column criteria varchar(2000);
create unique index case_policy_definition_version on case_policy(tenant_id, code_system, code_version, disease_code, definition_version) where definition_version is not null;

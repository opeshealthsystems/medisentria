-- District, region and facility dashboards read the cases, deaths and notices of a few facilities out of registers of the whole country.
create index if not exists case_signal_facility on case_signal(tenant_id, facility_id, signal_id);
create index if not exists civil_notice_mortality on civil_notice(tenant_id, mortality_record_id) where mortality_record_id is not null;
create index if not exists disease_episode_opened on disease_episode(tenant_id, opened_at desc, episode_id desc);

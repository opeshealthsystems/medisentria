-- Synthetic tenant for the real-stack smoke test. Disposable database only; never run against a real environment.
-- Tenant provisioning (CORE-02) is not implemented yet, so the first grants are created here by the privileged connection,
-- exactly as the integration tests do: the runtime login cannot create the first grant by design.
\set ON_ERROR_STOP on
\set tenant '11111111-1111-4111-8111-111111111111'
do $$
declare t uuid := '11111111-1111-4111-8111-111111111111'; g uuid; r record;
begin
  for r in select * from (values
    ('admin.synthetic','security_admin','foundation_administration'),
    ('admin.synthetic','tenant_admin','foundation_administration'),
    ('registrar.synthetic','facility_registrar','registry_management'),
    ('reviewer.synthetic','government_reviewer','registry_management'),
    ('steward.synthetic','registry_steward','registry_management'),
    ('steward.synthetic','terminology_steward','terminology_management'),
    ('auditor.synthetic','auditor','audit_review'),
    ('officer.synthetic','surveillance_officer','disease_surveillance'),
    ('district.synthetic','district_officer','disease_surveillance'),
    ('policy.synthetic','government_reviewer','disease_surveillance'),
    ('reviewer.synthetic','government_reviewer','disease_surveillance'),
    ('malaria.synthetic','malaria_officer','malaria_programme'),
    ('clinician.synthetic','clinical_reviewer','malaria_programme'),
    ('policy.synthetic','government_reviewer','malaria_programme'),
    ('reviewer.synthetic','government_reviewer','malaria_programme'),
    ('vaccinator.synthetic','vaccinator','immunisation_programme'),
    ('epi.synthetic','epi_officer','immunisation_programme'),
    ('clinician.synthetic','clinical_reviewer','immunisation_programme'),
    ('policy.synthetic','government_reviewer','immunisation_programme'),
    ('reviewer.synthetic','government_reviewer','immunisation_programme'),
    ('integration.synthetic','integration_admin','government_reporting'),
    ('reporter.synthetic','reporting_officer','government_reporting'),
    ('reportreviewer.synthetic','report_reviewer','government_reporting'),
    ('district.synthetic','district_officer','facility_performance'),
    ('facadmin.synthetic','facility_admin','facility_performance'),
    ('analyst.synthetic','analyst','facility_performance'),
    ('national.synthetic','national_programme_officer','national_dashboard'),
    ('reportreviewer.synthetic','report_reviewer','national_dashboard'),
    ('devadmin.synthetic','device_admin','offline_operations'),
    ('device.synthetic','device_operator','offline_operations'),
    ('fio.synthetic','facility_integration_officer','offline_operations'),
    ('dqsteward.synthetic','data_steward','data_quality'),
    ('dqofficer.synthetic','facility_data_officer','data_quality'),
    ('ntadmin.synthetic','notification_admin','communication'),
    ('ntreviewer.synthetic','communications_reviewer','communication'),
    ('ntofficer.synthetic','assigned_officer','communication'),
    ('wfadmin.synthetic','workflow_admin','workflow_operations'),
    ('reviewer.synthetic','government_reviewer','workflow_operations'),
    ('district.synthetic','district_officer','workflow_operations'),
    ('clinician.synthetic','clinical_reviewer','workflow_operations'),
    ('formadmin.synthetic','form_admin','form_collection'),
    ('collector.synthetic','data_collector','form_collection'),
    ('clinician.synthetic','clinical_reviewer','form_collection'),
    ('exadmin.synthetic','integration_admin','data_exchange'),
    ('exclient.synthetic','exchange_client','data_exchange'),
    ('fio.synthetic','facility_integration_officer','data_exchange'),
    ('docofficer.synthetic','document_officer','document_management'),
    ('privacy.synthetic','privacy_officer','document_management'),
    ('partner.synthetic','partner_developer','api_access'),
    ('gateway.synthetic','api_gateway','api_access'),
    ('exadmin.synthetic','integration_admin','api_access'),
    ('fio.synthetic','facility_integration_officer','api_access'),
    ('analyst.synthetic','analyst','report_export'),
    ('epidemiologist.synthetic','epidemiologist','outbreak_detection'),
    ('reviewer.synthetic','government_reviewer','outbreak_detection'),
    ('officer.synthetic','surveillance_officer','laboratory_surveillance'),
    ('labverifier.synthetic','lab_verifier','laboratory_surveillance'),
    ('reviewer.synthetic','government_reviewer','laboratory_surveillance'),
    ('district.synthetic','district_officer','outbreak_detection'),
    ('district.synthetic','district_officer','outbreak_response'),
    ('reviewer.synthetic','government_reviewer','outbreak_response'),
    ('commander.synthetic','incident_commander','outbreak_response'),
    ('commander2.synthetic','incident_commander','outbreak_response'),
    ('reportreviewer.synthetic','report_reviewer','report_export')) as v(subject,role,purpose)
  loop
    g := gen_random_uuid();
    insert into access_grant(tenant_id,grant_id,subject,role,resource_scope,purpose,valid_from,valid_to,requested_by)
      values (t,g,r.subject,r.role,'tenant',r.purpose,now()-interval '1 hour',now()+interval '30 days','seed');
    insert into access_grant_event(tenant_id,grant_id,state,actor,approval_ref) values (t,g,'APPROVED','seed','seed:synthetic-approval');
  end loop;
end $$;

-- Two synthetic facilities already active in the registry, standing in for registry-verified facilities (CORE-04 flow is exercised elsewhere).
do $$
declare t uuid := '11111111-1111-4111-8111-111111111111'; f uuid; c text;
begin
  foreach c in array array['SYN-REAL-01','SYN-REAL-02'] loop
    f := gen_random_uuid();
    insert into facility_submission(tenant_id,facility_ref,revision,official_code,authority_ref,registry_basis,licence_ref,licence_expiry,geography_code,representative_ref,submitted_by)
      values (t,f,1,c,'authority:synthetic','SYNTHETIC','lic:synthetic',current_date+365,'geo:synthetic','rep:synthetic','seed');
    insert into facility_event(tenant_id,facility_ref,revision,state,actor) values (t,f,1,'ACTIVATED','seed');
  end loop;
end $$;

-- A report obligation that is already overdue with nothing received, so the data quality check has something real to find (fixture, synthetic).
insert into perf_obligation(tenant_id,obligation_id,facility_ref,period,expected_count,due_at,registered_by)
  select tenant_id, gen_random_uuid(), facility_ref, '2026-07', 1, now() - interval '3 days', 'seed' from facility_submission where tenant_id = '11111111-1111-4111-8111-111111111111' and official_code = 'SYN-REAL-02';

-- Three confirmed episodes opened yesterday (fixtures standing in for the case engine), so outbreak detection has effective cases to count. Synthetic.
insert into disease_episode(tenant_id,episode_id,patient_link,code_system,code_version,condition_code,opened_by,opened_at)
  select '11111111-1111-4111-8111-111111111111', ('33333333-3333-4333-8333-33333333333' || g)::uuid, 'link:seed-outbreak-' || g, 'ICD-10-WHO', '2019', 'B50', 'seed', now() - interval '1 day' from generate_series(1,3) g;
insert into episode_correction(tenant_id,episode_id,classification,reason_code,actor)
  select tenant_id, episode_id, 'CONFIRMED', 'SEED_FIXTURE', 'seed' from disease_episode where tenant_id = '11111111-1111-4111-8111-111111111111' and patient_link like 'link:seed-outbreak-%';

-- One unclassified episode with a fixed identifier so the laboratory flow can link a verified result to it (fixture standing in for the case engine). It uses another condition, so outbreak counts are unaffected. Synthetic.
insert into disease_episode(tenant_id,episode_id,patient_link,code_system,code_version,condition_code,opened_by)
  values ('11111111-1111-4111-8111-111111111111','44444444-4444-4444-8444-444444444444','link:seed-laboratory','ICD-10-WHO','2019','A00','seed');

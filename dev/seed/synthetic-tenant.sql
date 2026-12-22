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
    ('ncdofficer.synthetic','ncd_officer','ncd_programme'),
    ('ncdclinician.synthetic','assigned_clinician','ncd_programme'),
    ('ncdclinician2.synthetic','assigned_clinician','ncd_programme'),
    ('midwife.synthetic','midwife','maternal_health'),
    ('midwife2.synthetic','midwife','maternal_health'),
    ('maternal.synthetic','maternal_officer','maternal_health'),
    ('privacy.synthetic','privacy_officer','maternal_health'),
    ('chofficer.synthetic','child_health_officer','child_health_programme'),
    ('chw.synthetic','chw','child_health_programme'),
    ('chw2.synthetic','chw','child_health_programme'),
    ('chclinician.synthetic','assigned_clinician','child_health_programme'),
    ('chclinician2.synthetic','assigned_clinician','child_health_programme'),
    ('hivofficer.synthetic','hiv_programme_officer','hiv_programme'),
    ('hivclinician.synthetic','assigned_clinician','hiv_programme'),
    ('hivclinician2.synthetic','assigned_clinician','hiv_programme'),
    ('privacy.synthetic','privacy_officer','hiv_programme'),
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
    ('progsteward.synthetic','programme_steward','programme_definitions'),
    ('clinician.synthetic','clinical_reviewer','programme_definitions'),
    ('reviewer.synthetic','government_reviewer','programme_definitions'),
    ('policy.synthetic','government_reviewer','programme_definitions'),
    ('district.synthetic','district_officer','outbreak_response'),
    ('reviewer.synthetic','government_reviewer','outbreak_response'),
    ('commander.synthetic','incident_commander','outbreak_response'),
    ('commander2.synthetic','incident_commander','outbreak_response'),
    ('commander.synthetic','incident_commander','contact_tracing'),
    ('district.synthetic','district_officer','contact_tracing'),
    ('tracer.synthetic','contact_tracer','contact_tracing'),
    ('tracer2.synthetic','contact_tracer','contact_tracing'),
    ('privacy.synthetic','privacy_officer','contact_tracing'),
    ('indsteward.synthetic','indicator_steward','national_indicators'),
    ('analyst.synthetic','analyst','national_indicators'),
    ('reportreviewer.synthetic','report_reviewer','national_indicators'),
    ('emcoord.synthetic','emergency_coordinator','emergency_coordination'),
    ('emcoord2.synthetic','emergency_coordinator','emergency_coordination'),
    ('emauth.synthetic','emergency_authority','emergency_coordination'),
    ('ntreviewer.synthetic','communications_reviewer','emergency_coordination'),
    ('district.synthetic','district_officer','emergency_coordination'),
    ('popsteward.synthetic','population_steward','population_denominators'),
    ('analyst.synthetic','analyst','population_denominators'),
    ('reportreviewer.synthetic','report_reviewer','population_denominators'),
    ('campplanner.synthetic','campaign_planner','vaccination_campaigns'),
    ('camplead.synthetic','campaign_site_lead','vaccination_campaigns'),
    ('campepi.synthetic','epi_officer','vaccination_campaigns'),
    ('campreview.synthetic','report_reviewer','vaccination_campaigns'),
    ('ntdofficer.synthetic','ntd_officer','ntd_programme'),
    ('ntdofficer2.synthetic','ntd_officer','ntd_programme'),
    ('ntdmanager.synthetic','campaign_manager','ntd_programme'),
    ('geoanalyst.synthetic','geospatial_analyst','geospatial_analysis'),
    ('tenantregistrar.synthetic','tenant_registrar','tenant_lifecycle'),
    ('tenantadmin.synthetic','tenant_admin','tenant_lifecycle'),
    ('reviewer.synthetic','government_reviewer','tenant_lifecycle'),
    ('georeviewer.synthetic','report_reviewer','geospatial_analysis'),
    ('epidemiologist.synthetic','epidemiologist','geospatial_analysis'),
    ('coldofficer.synthetic','cold_chain_officer','cold_chain_monitoring'),
    ('coldofficer2.synthetic','cold_chain_officer','cold_chain_monitoring'),
    ('stockowner.synthetic','stock_owner','cold_chain_monitoring'),
    ('reviewer.synthetic','government_reviewer','cold_chain_monitoring'),
    ('vsreporter.synthetic','safety_reporter','vaccine_safety'),
    ('vsassessor.synthetic','safety_assessor','vaccine_safety'),
    ('vsassessor2.synthetic','safety_assessor','vaccine_safety'),
    ('reviewer.synthetic','government_reviewer','vaccine_safety'),
    ('clinician.synthetic','clinical_reviewer','vaccine_safety'),
    ('pvofficer.synthetic','pharmacovigilance_officer','pharmacovigilance'),
    ('labverifier.synthetic','lab_verifier','antimicrobial_resistance'),
    ('amrofficer.synthetic','amr_officer','antimicrobial_resistance'),
    ('amrofficer2.synthetic','amr_officer','antimicrobial_resistance'),
    ('reviewer.synthetic','government_reviewer','antimicrobial_resistance'),
    ('pvassessor.synthetic','safety_assessor','pharmacovigilance'),
    ('reviewer.synthetic','government_reviewer','pharmacovigilance'),
    ('clinician.synthetic','clinical_reviewer','pharmacovigilance'),
    ('researcher.synthetic','researcher','research_evaluation'),
    ('researcher2.synthetic','researcher','research_evaluation'),
    ('govreviewer.synthetic','data_governance_reviewer','research_evaluation'),
    ('reportreviewer.synthetic','report_reviewer','report_export'),
    ('locsteward.synthetic','localisation_steward','localisation'),
    ('reviewer.synthetic','government_reviewer','localisation'),
    ('registrar.synthetic','registration_officer','patient_identity'),
    ('idsteward.synthetic','identity_steward','patient_identity'),
    ('idsteward2.synthetic','identity_steward','patient_identity'),
    ('privacy.synthetic','privacy_officer','patient_identity'),
    ('pcmanager.synthetic','campaign_manager','prevention_campaigns'),
    ('pcmanager2.synthetic','campaign_manager','prevention_campaigns'),
    ('chwsupervisor.synthetic','chw_supervisor','prevention_campaigns'),
    ('logofficer.synthetic','logistics_officer','commodity_monitoring'),
    ('pharmacist.synthetic','pharmacist','commodity_monitoring'),
    ('pharmacist2.synthetic','pharmacist','commodity_monitoring'),
    ('facadmin.synthetic','facility_admin','workforce_registry'),
    ('steward.synthetic','registry_steward','workforce_registry'),
    ('reportreviewer.synthetic','report_reviewer','report_export'),
    ('subadmin.synthetic','subscription_admin','subscription_licensing'),
    ('subadmin2.synthetic','subscription_admin','subscription_licensing'),
    ('tenantadmin.synthetic','tenant_admin','subscription_licensing'),
    ('mortofficer.synthetic','mortality_officer','mortality_surveillance'),
    ('ohofficer.synthetic','one_health_officer','one_health_surveillance'),
    ('ohofficer2.synthetic','one_health_officer','one_health_surveillance'),
    ('commander.synthetic','incident_commander','one_health_surveillance'),
    ('certifier.synthetic','death_certifier','mortality_surveillance'),
    ('mortcoder.synthetic','mortality_coder','mortality_surveillance'),
    ('clinician.synthetic','clinical_reviewer','mortality_surveillance'),
    ('civilofficer.synthetic','civil_registry_officer','civil_registration'),
    ('civilofficer.synthetic','civil_liaison','civil_registration'),
    ('civilsteward.synthetic','registry_steward','civil_registration'),
    ('facadmin.synthetic','facility_admin','workforce_registry'),
    ('steward.synthetic','registry_steward','workforce_registry'),
    ('chw.synthetic','chw','community_health'),
    ('chwsup.synthetic','chw_supervisor','community_health'),
    ('chwsup2.synthetic','chw_supervisor','community_health'),
    ('privacy.synthetic','privacy_officer','information_governance'),
    ('reviewer.synthetic','government_reviewer','information_governance'),
    ('supportagent.synthetic','support_agent','support_operations'),
    ('supportagent2.synthetic','support_agent','support_operations'),
    ('tenantadmin.synthetic','tenant_admin','support_operations'),
    ('privacy.synthetic','privacy_officer','support_operations'),
    ('tbofficer.synthetic','tb_programme_officer','tb_programme'),
    ('tbofficer2.synthetic','tb_programme_officer','tb_programme'),
    ('tbclinician.synthetic','assigned_clinician','tb_programme'),
    ('tbclinician2.synthetic','assigned_clinician','tb_programme'),
    ('sre.synthetic','sre','system_monitoring'),
    ('sre2.synthetic','sre','system_monitoring'),
    ('admin.synthetic','security_admin','system_monitoring'),
    ('reportreviewer.synthetic','report_reviewer','report_export'),
    ('privacy.synthetic','privacy_officer','information_governance'),
    ('reviewer.synthetic','government_reviewer','information_governance'),
    ('sre.synthetic','sre','backup_recovery'),
    ('sre2.synthetic','sre','backup_recovery'),
    ('admin.synthetic','security_admin','backup_recovery'),
    ('auditor.synthetic','auditor','backup_recovery'),
    ('fcanalyst.synthetic','forecasting_analyst','forecasting'),
    ('fcepi.synthetic','epidemiologist','forecasting'),
    ('reportreviewer.synthetic','report_reviewer','forecasting'),
    ('registrar.synthetic','import_officer','data_import'),
    ('dqsteward.synthetic','import_reviewer','data_import'),
    ('clinician.synthetic','clinical_reviewer','terminology_management'),
    ('privacy.synthetic','privacy_officer','foundation_administration'),
    ('dqsteward.synthetic','facility_registrar','registry_management')) as v(subject,role,purpose)
  loop
    g := gen_random_uuid();
    insert into access_grant(tenant_id,grant_id,subject,role,resource_scope,purpose,valid_from,valid_to,requested_by)
      values (t,g,r.subject,r.role,'tenant',r.purpose,now()-interval '1 hour',now()+interval '30 days','seed');
    insert into access_grant_event(tenant_id,grant_id,state,actor,approval_ref) values (t,g,'APPROVED','seed','seed:synthetic-approval');
  end loop;
end $$;

-- A published synthetic administrative geography (fixture standing in for the CORE-01 import and publication flow), so population versions can name approved areas. Synthetic.
do $$
declare t uuid := '11111111-1111-4111-8111-111111111111'; v uuid := '44444444-4444-4444-8444-444444444441';
begin
  insert into geography_version(tenant_id,version_id,country_code,authority_ref,effective_from,source_hash,imported_by)
    values (t,v,'CM','authority:synthetic-seed','2024-01-01',repeat('a',64),'seed');
  insert into geography_unit(tenant_id,version_id,code,level,name,parent_code,valid_from) values
    (t,v,'SYN-POP-R1','REGION','Synthetic region',null,'2020-01-01'),
    (t,v,'SYN-POP-D1','DISTRICT','Synthetic district one','SYN-POP-R1','2020-01-01'),
    (t,v,'SYN-POP-D2','DISTRICT','Synthetic district two','SYN-POP-R1','2020-01-01');
  insert into geography_event(tenant_id,version_id,state,actor,approval_ref) values (t,v,'PUBLISHED','seed','seed:synthetic-approval');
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

-- Contact tracing purpose register: one approved synthetic purpose the real-stack journey records contacts under. Fixture for the register's own approval flow.
do $$
declare t uuid := '11111111-1111-4111-8111-111111111111'; p uuid := gen_random_uuid();
begin
  insert into ct_purpose(tenant_id,purpose_id,purpose_ref,version,description,legal_basis,max_retention_days,proposed_by)
    values (t,p,'purpose:real-investigation-1',1,'Trace contacts of outbreak cases to stop onward transmission (synthetic).','basis:synthetic-seed',90,'seed');
  insert into ct_purpose_event(tenant_id,purpose_id,state,approval_ref,actor) values (t,p,'APPROVED','seed:synthetic-approval','seed-approver');
end $$;

-- Outbreak response protocol register: one approved synthetic B50 protocol version that the real-stack journey confirms under. Fixture for the register's own approval flow.
do $$
declare t uuid := '11111111-1111-4111-8111-111111111111'; p uuid := gen_random_uuid();
begin
  insert into ob_protocol(tenant_id,protocol_id,protocol_ref,version,condition_code,title,steps,proposed_by)
    values (t,p,'protocol:real-b50-v1',1,'B50','Synthetic malaria outbreak investigation','1. Verify diagnosis. 2. Line list. 3. Vector survey. (synthetic)','seed');
  insert into ob_protocol_event(tenant_id,protocol_id,state,approval_ref,actor) values (t,p,'APPROVED','seed:synthetic-approval','seed-approver');
end $$;

-- Programme definitions: governed pieces a synthetic programme pack can point at (an approved case policy and an approved workflow), and the tenant marked non-production.
-- Fixtures standing in for the owning modules' own approval flows. Synthetic.
do $$
declare t uuid := '11111111-1111-4111-8111-111111111111'; p uuid := gen_random_uuid(); w uuid := gen_random_uuid();
begin
  insert into case_policy(tenant_id,policy_id,code_system,code_version,disease_code,notify_within_hours,legal_basis,proposed_by)
    values (t,p,'ICD-10-WHO','2019','A98',24,'basis:synthetic-seed','seed');
  insert into case_policy_event(tenant_id,policy_id,state,actor,approval_ref) values (t,p,'APPROVED','seed-approver','seed:synthetic-approval');
  insert into wf_definition(tenant_id,def_id,workflow_key,version,proposed_by) values (t,w,'pack-seed-flow',1,'seed');
  insert into wf_state(tenant_id,def_id,state_key,kind,timeout_hours) values (t,w,'open','INITIAL',72),(t,w,'closed','TERMINAL',null);
  insert into wf_transition(tenant_id,def_id,from_state,to_state,required_role) values (t,w,'open','closed','assigned_officer');
  insert into wf_definition_event(tenant_id,def_id,state,approval_ref,actor) values (t,w,'APPROVED','seed:synthetic-approval','seed-approver');
  insert into pk_tenant_setting(tenant_id,deployment_mode,set_by) values (t,'NON_PRODUCTION','seed');
end $$;
-- One unclassified episode with a fixed identifier so the laboratory flow can link a verified result to it (fixture standing in for the case engine). It uses another condition, so outbreak counts are unaffected. Synthetic.
insert into disease_episode(tenant_id,episode_id,patient_link,code_system,code_version,condition_code,opened_by)
  values ('11111111-1111-4111-8111-111111111111','44444444-4444-4444-8444-444444444444','link:seed-laboratory','ICD-10-WHO','2019','A00','seed');

-- An outbreak incident that is already under investigation, with fixed identifiers, so the contact tracing flow has an incident to attach contacts to (fixture standing in for the outbreak response flow). It uses
-- condition A98 with no reviewed signal of its own, so the alert and incident flows on B50 are unaffected. Synthetic.
do $$
declare t uuid := '11111111-1111-4111-8111-111111111111';
begin
  insert into od_threshold(tenant_id,threshold_id,condition_code,window_days,min_cases,min_completeness_percent,version_label,proposed_by)
    values (t,'44444444-4444-4444-8444-444444444441','A98',14,1,1,'seed-contacts-v1','seed');
  insert into od_threshold_event(tenant_id,threshold_id,state,approval_ref,actor) values (t,'44444444-4444-4444-8444-444444444441','APPROVED','seed:synthetic-approval','seed');
  insert into od_evaluation(tenant_id,evaluation_id,threshold_id,as_of,window_start,case_count,completeness_percent,outcome,evaluated_by)
    values (t,'44444444-4444-4444-8444-444444444442','44444444-4444-4444-8444-444444444441',current_date,current_date-13,3,100.0,'THRESHOLD_EXCEEDED','seed');
  insert into ob_incident(tenant_id,incident_id,incident_ref,evaluation_id,condition_code,commander,opened_by)
    values (t,'44444444-4444-4444-8444-444444444443','OB-SEED-CONTACTS','44444444-4444-4444-8444-444444444442','A98','commander.synthetic','seed');
  insert into ob_state(tenant_id,incident_id,state,actor) values (t,'44444444-4444-4444-8444-444444444443','INVESTIGATING','seed');
end $$;

-- Community health workers: chw.synthetic is an ACTIVE registered worker (health worker registry) with an enrolled offline device, so a supervisor can assign
-- household visits and the worker can record them. Fixed identifiers; synthetic references only.
do $$
declare t uuid := '11111111-1111-4111-8111-111111111111';
begin
  insert into hw_worker(tenant_id,worker_id,practitioner_ref,facility_ref,cadre_code,invited_by) values (t,'21212121-2121-4121-8121-212121212121','chw.synthetic','facility:syn-chw','CHW','facadmin.synthetic');
  insert into hw_event(tenant_id,worker_id,kind,licence_ref,licence_expiry,appointment_ref,actor) values (t,'21212121-2121-4121-8121-212121212121','VERIFIED','licence:syn-chw',current_date+365,'appointment:syn-chw','steward.synthetic');
  insert into hw_event(tenant_id,worker_id,kind,scope_ref,assignment_start,assignment_end,actor) values (t,'21212121-2121-4121-8121-212121212121','SCOPE_GRANTED','scope:catchment-syn-1',current_date,current_date+180,'facadmin.synthetic');
  insert into offline_device(tenant_id,device_ref,label,operator_subject,public_key,key_id,expires_at,enrolled_by)
    values (t,'21212121-2121-4121-8121-212121212122','Synthetic CHW phone','chw.synthetic','MCowBQYDK2VwAyEAc3ludGhldGljLWNody1waG9uZS1rZXktMDAwMDAwMDA=','syn-chw-key-1',now()+interval '90 days','seed');
  -- A second synthetic phone whose (synthetic, test-only) private key is held by the real-stack spec, so it can sign a visit exactly as the device would.
  insert into offline_device(tenant_id,device_ref,label,operator_subject,public_key,key_id,expires_at,enrolled_by)
    values (t,'21212121-2121-4121-8121-212121212123','Synthetic CHW phone (signing)','chw.synthetic','MCowBQYDK2VwAyEACGMpm2irlXYldZNkXpIjtWhvsShGZrK6GVTn0t23SmI=','syn-chw-key-2',now()+interval '90 days','seed');
end $$;

-- Mortality surveillance fixtures: synthetic disease episodes and a published synthetic ICD-10 release. Fixed ids; synthetic.
do $$
declare t uuid := '11111111-1111-4111-8111-111111111111'; rel uuid := '77777777-7777-4777-8777-777777777701';
begin
  insert into disease_episode(tenant_id,episode_id,patient_link,code_system,code_version,condition_code,opened_by) values
    (t,'77777777-7777-4777-8777-777777777711','link:syn-death-1','http://hl7.org/fhir/sid/icd-10','2019','A41.9','seed'),
    (t,'77777777-7777-4777-8777-777777777712','link:syn-death-2','http://hl7.org/fhir/sid/icd-10','2019','A41.9','seed');
  insert into terminology_release(tenant_id,release_id,system_uri,version,edition,source_licence,content_sha256,imported_by)
    values (t,rel,'http://hl7.org/fhir/sid/icd-10','2019-synthetic','WHO_ICD10','synthetic fixture, not a licensed release',repeat('0',64),'seed');
  insert into terminology_code(tenant_id,release_id,code,language,display) values (t,rel,'A41.9','en','Sepsis, unspecified'),(t,rel,'J18.9','en','Pneumonia, unspecified');
  insert into terminology_active(tenant_id,system_uri,release_id,action,approval_ref,content_sha256,actor) values (t,'http://hl7.org/fhir/sid/icd-10',rel,'PUBLISH','seed:synthetic-approval',repeat('0',64),'seed');
end $$;

-- Paging fixture: 205 outbound messages (more than one page of 200) so the real-stack run can prove Show more and cursor paging. Fixed purpose, synthetic.
do $$
declare t uuid := '11111111-1111-4111-8111-111111111111';
begin
  insert into ix_outbox(tenant_id,event_id,destination,purpose,contract_version,payload,payload_hash,created_by,created_at)
    select t, ('88888888-8888-4888-8888-' || lpad(n::text, 12, '0'))::uuid, 'mock:ok', 'paging_seed', 'v1', '{"seed":' || n || '}', repeat('0', 64), 'seed', now() - (n || ' minutes')::interval
    from generate_series(1, 205) n;
end $$;

-- Paging fixtures for lists that were cut off at a fixed size: 205 monitoring incidents, 205 cold-chain sensors and 205 health workers (more than one page of 200).
do $$
declare t uuid := '11111111-1111-4111-8111-111111111111';
begin
  insert into mon_incident(tenant_id,incident_id,service_ref,tenant_scope,severity,metric_ref,slo_target,observed_value,detected_by,created_at)
    select t, ('99999999-9999-4999-8999-' || lpad(n::text, 12, '0'))::uuid, 'service:paging-seed-' || lpad(n::text, 3, '0'), 'tenant', 'SEV4', 'metric:availability', 0.999, 0.5, 'seed', now() - ((n + 1000) || ' minutes')::interval
    from generate_series(1, 205) n;
  insert into cc_sensor(tenant_id,sensor_ref,location_ref,registered_by)
    select t, 'PAGING-SENSOR-' || lpad(n::text, 3, '0'), 'store:paging-seed', 'seed' from generate_series(1, 205) n;
  insert into hw_worker(tenant_id,worker_id,practitioner_ref,facility_ref,cadre_code,invited_by,created_at)
    select t, ('77777777-7777-4777-8777-' || lpad(n::text, 12, '0'))::uuid, 'practitioner:paging-seed-' || lpad(n::text, 3, '0'), 'facility:paging-seed', 'NURSE', 'seed', now() - ((n + 1000) || ' minutes')::interval
    from generate_series(1, 205) n;
end $$;

-- Dashboards demo (facility, district, region). Synthetic. Fixed identifiers (5555...). The published geography above gains a small area tree: region SYN-DASH-R1 with districts
-- SYN-DASH-D1 (health areas H1, H2) and SYN-DASH-D2 (H3), and region SYN-DASH-R2 with district SYN-DASH-D3 (H4). One active facility per health area, each with report obligations that
-- are overdue (one of two reports received, so the data quality checks find only "1/2" items) and one not yet due. Counts are chosen to show suppression: SYN-DASH-F1 has 3 overdue (small), F2 has 7.
do $$
declare t uuid := '11111111-1111-4111-8111-111111111111'; v uuid := '44444444-4444-4444-8444-444444444441'; f uuid; ob uuid; i int; n int; code text; area text;
begin
  insert into geography_unit(tenant_id,version_id,code,level,name,parent_code,valid_from) values
    (t,v,'SYN-DASH-R1','REGION','Dashboard demo region one',null,'2020-01-01'),
    (t,v,'SYN-DASH-R2','REGION','Dashboard demo region two',null,'2020-01-01'),
    (t,v,'SYN-DASH-D1','DISTRICT','Dashboard demo district one','SYN-DASH-R1','2020-01-01'),
    (t,v,'SYN-DASH-D2','DISTRICT','Dashboard demo district two','SYN-DASH-R1','2020-01-01'),
    (t,v,'SYN-DASH-D3','DISTRICT','Dashboard demo district three','SYN-DASH-R2','2020-01-01'),
    (t,v,'SYN-DASH-H1','HEALTH_AREA','Dashboard demo health area one','SYN-DASH-D1','2020-01-01'),
    (t,v,'SYN-DASH-H2','HEALTH_AREA','Dashboard demo health area two','SYN-DASH-D1','2020-01-01'),
    (t,v,'SYN-DASH-H3','HEALTH_AREA','Dashboard demo health area three','SYN-DASH-D2','2020-01-01'),
    (t,v,'SYN-DASH-H4','HEALTH_AREA','Dashboard demo health area four','SYN-DASH-D3','2020-01-01');
  for i in 1..4 loop
    f := ('55555555-5555-4555-8555-55555555000' || i)::uuid; code := 'SYN-DASH-F' || i; area := 'SYN-DASH-H' || i;
    insert into facility_submission(tenant_id,facility_ref,revision,official_code,authority_ref,registry_basis,licence_ref,licence_expiry,geography_code,representative_ref,submitted_by)
      values (t,f,1,code,'authority:synthetic','SYNTHETIC','lic:synthetic',current_date+365,area,'rep:synthetic','seed');
    insert into facility_event(tenant_id,facility_ref,revision,state,actor) values (t,f,1,'ACTIVATED','seed');
    n := case i when 1 then 3 when 2 then 7 when 3 then 6 else 2 end;
    for k in 1..n loop
      ob := ('55555555-5555-4555-8555-5501' || lpad(i::text, 2, '0') || lpad(k::text, 2, '0') || '0000')::uuid;
      insert into perf_obligation(tenant_id,obligation_id,facility_ref,period,expected_count,due_at,registered_by)
        values (t,ob,f,'2026-' || lpad(k::text, 2, '0'),2,now() - interval '10 days','seed');
      insert into perf_receipt(tenant_id,receipt_id,obligation_id,report_ref,reported_cases,quality,recorded_by)
        values (t,('55555555-5555-4555-8555-5601' || lpad(i::text, 2, '0') || lpad(k::text, 2, '0') || '0000')::uuid,ob,'report:syn-dash-' || i || '-' || k,1,'COMPLETE','seed');
    end loop;
  end loop;
  insert into perf_obligation(tenant_id,obligation_id,facility_ref,period,expected_count,due_at,registered_by)
    values (t,'55555555-5555-4555-8555-555555559901','55555555-5555-4555-8555-555555550001','2026-12',1,now() + interval '20 days','seed');
  insert into perf_task(tenant_id,task_id,obligation_id,reason_code,assigned_to,created_by)
    values (t,'55555555-5555-4555-8555-555555559902','55555555-5555-4555-8555-550101010000','REMINDER_SENT','facility1.synthetic','seed');
end $$;

-- Dashboard people. A facility person holds facility-scope grants only (never tenant-wide); district and regional data officers hold one published area each ("area:CODE").
do $$
declare t uuid := '11111111-1111-4111-8111-111111111111'; g uuid; r record;
begin
  for r in select * from (values
    ('facility1.synthetic','facility_admin','facility_performance','facility:55555555-5555-4555-8555-555555550001'),
    ('facility1.synthetic','surveillance_officer','disease_surveillance','facility:55555555-5555-4555-8555-555555550001'),
    ('facility1.synthetic','pharmacist','commodity_monitoring','facility:55555555-5555-4555-8555-555555550001'),
    ('facility1.synthetic','facility_data_officer','data_quality','facility:55555555-5555-4555-8555-555555550001'),
    ('facility1.synthetic','cold_chain_officer','cold_chain_monitoring','facility:55555555-5555-4555-8555-555555550001'),
    ('facility1.synthetic','mortality_officer','mortality_surveillance','facility:55555555-5555-4555-8555-555555550001'),
    ('facility1.synthetic','civil_liaison','civil_registration','facility:55555555-5555-4555-8555-555555550001'),
    ('facility1.synthetic','vaccinator','immunisation_programme','facility:55555555-5555-4555-8555-555555550001'),
    ('facility2.synthetic','facility_admin','facility_performance','facility:55555555-5555-4555-8555-555555550002'),
    ('districtdash.synthetic','district_data_officer','area_dashboard','area:SYN-DASH-D1'),
    ('districtdash2.synthetic','district_data_officer','area_dashboard','area:SYN-DASH-D2'),
    ('regiondash.synthetic','regional_data_officer','area_dashboard','area:SYN-DASH-R1')) as v(subject,role,purpose,scope)
  loop
    g := gen_random_uuid();
    insert into access_grant(tenant_id,grant_id,subject,role,resource_scope,purpose,valid_from,valid_to,requested_by)
      values (t,g,r.subject,r.role,r.scope,r.purpose,now()-interval '1 hour',now()+interval '30 days','seed');
    insert into access_grant_event(tenant_id,grant_id,state,actor,approval_ref) values (t,g,'APPROVED','seed-approver','seed:synthetic-approval');
  end loop;
end $$;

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
    ('geoanalyst.synthetic','geospatial_analyst','geospatial_analysis'),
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
    ('fcanalyst.synthetic','forecasting_analyst','forecasting'),
    ('fcepi.synthetic','epidemiologist','forecasting'),
    ('reportreviewer.synthetic','report_reviewer','forecasting'),
    ('hivofficer.synthetic','hiv_programme_officer','hiv_programme'),
    ('hivclinician.synthetic','assigned_clinician','hiv_programme'),
    ('hivprivacy.synthetic','privacy_officer','hiv_programme'),
    ('progsteward.synthetic','programme_steward','hiv_programme'),
    ('reviewer.synthetic','government_reviewer','hiv_programme'),
    ('tbofficer.synthetic','tb_programme_officer','tb_programme'),
    ('tbclinician.synthetic','assigned_clinician','tb_programme'),
    ('tbclinician2.synthetic','assigned_clinician','tb_programme'),
    ('progsteward.synthetic','programme_steward','tb_programme'),
    ('reviewer.synthetic','government_reviewer','tb_programme'),
    ('pvofficer.synthetic','pharmacovigilance_officer','pharmacovigilance'),
    ('pvassessor.synthetic','safety_assessor','pharmacovigilance'),
    ('reviewer.synthetic','government_reviewer','pharmacovigilance'),
    ('clinician.synthetic','clinical_reviewer','pharmacovigilance'),
    ('mortofficer.synthetic','mortality_officer','mortality_surveillance'),
    ('certifier.synthetic','death_certifier','mortality_surveillance'),
    ('mortcoder.synthetic','mortality_coder','mortality_surveillance'),
    ('clinician.synthetic','clinical_reviewer','mortality_surveillance'),
    ('civilofficer.synthetic','civil_registry_officer','civil_registration'),
    ('civilsteward.synthetic','registry_steward','civil_registration'),
    ('researcher.synthetic','researcher','research_evaluation'),
    ('researcher2.synthetic','researcher','research_evaluation'),
    ('govreviewer.synthetic','data_governance_reviewer','research_evaluation'),
    ('reportreviewer.synthetic','report_reviewer','report_export')) as v(subject,role,purpose)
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

-- MS-24 fixtures standing in for MS-05 (disease episodes) and CORE-09 (a published synthetic ICD-10 release). Fixed ids; synthetic.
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

-- Shared programme engine: synthetic HIV and tuberculosis programmes. Approved case policies (B24, A15), approved SYNTHETIC definitions (milestones, outcomes, indicators; labelled synthetic, not clinical guidance)
-- and three confirmed tuberculosis episodes with fixed identifiers, standing in for the owning modules' approval flows. Synthetic.
do $$
declare t uuid := '11111111-1111-4111-8111-111111111111';
  hp uuid := '55555555-5555-4555-8555-555555555511'; tp uuid := '55555555-5555-4555-8555-555555555512';
  hd uuid := '55555555-5555-4555-8555-555555555501'; td uuid := '55555555-5555-4555-8555-555555555502';
begin
  insert into case_policy(tenant_id,policy_id,code_system,code_version,disease_code,notify_within_hours,legal_basis,proposed_by) values (t,hp,'ICD-10-WHO','2019','B24',24,'basis:synthetic-seed','seed'),(t,tp,'ICD-10-WHO','2019','A15',24,'basis:synthetic-seed','seed');
  insert into case_policy_event(tenant_id,policy_id,state,actor,approval_ref) values (t,hp,'APPROVED','seed-approver','seed:synthetic-approval'),(t,tp,'APPROVED','seed-approver','seed:synthetic-approval');
  insert into pe_programme(tenant_id,programme_ref,created_by) values (t,'hiv','seed'),(t,'tuberculosis','seed');
  insert into pe_definition(tenant_id,definition_id,programme_ref,version_label,name_en,name_fr,source_kind,policy_id,requires_episode,synthetic,proposed_by) values
    (t,hd,'hiv','synthetic-v1','HIV/AIDS programme','Programme VIH/sida','POLICY',hp,false,true,'seed'),
    (t,td,'tuberculosis','synthetic-v1','Tuberculosis programme','Programme tuberculose','POLICY',tp,true,true,'seed');
  insert into pe_definition_event(tenant_id,definition_id,state,approval_ref,actor) values (t,hd,'APPROVED','seed:synthetic-approval','seed-approver'),(t,td,'APPROVED','seed:synthetic-approval','seed-approver');
  insert into pe_code(tenant_id,definition_id,list_kind,code,label_en,label_fr,requires_evidence,ordinal) values
    (t,hd,'MILESTONE','STATUS_VERIFIED','Status verified with laboratory evidence','Statut vérifié avec preuve de laboratoire',true,0),
    (t,hd,'MILESTONE','ART_STARTED','Treatment started','Traitement commencé',true,1),
    (t,hd,'MILESTONE','VIRAL_LOAD_TESTED','Viral load tested','Charge virale testée',true,2),
    (t,hd,'MILESTONE','VIRAL_LOAD_SUPPRESSED','Viral load result recorded as suppressed','Résultat de charge virale enregistré comme supprimée',true,3),
    (t,hd,'MILESTONE','FOLLOW_UP_VISIT','Follow-up visit','Visite de suivi',false,4),
    (t,hd,'OUTCOME','DIED','Died','Décédé',true,0),(t,hd,'OUTCOME','CARE_ENDED','Care ended','Fin de la prise en charge',true,1),
    (t,td,'MILESTONE','DIAGNOSTIC_EVIDENCE_RECORDED','Diagnostic evidence recorded','Preuve de diagnostic enregistrée',true,0),
    (t,td,'MILESTONE','TREATMENT_STARTED','Treatment started','Traitement commencé',true,1),
    (t,td,'MILESTONE','TREATMENT_REVIEW_DONE','Treatment review done','Revue du traitement faite',true,2),
    (t,td,'MILESTONE','FOLLOW_UP_VISIT','Follow-up visit','Visite de suivi',false,3),
    (t,td,'OUTCOME','CURED','Cured','Guéri',true,0),(t,td,'OUTCOME','TREATMENT_COMPLETED','Treatment completed','Traitement terminé',true,1),
    (t,td,'OUTCOME','TREATMENT_FAILED','Treatment failed','Échec du traitement',true,2),(t,td,'OUTCOME','DIED','Died','Décédé',true,3),(t,td,'OUTCOME','NOT_EVALUATED','Not evaluated','Non évalué',true,4);
  insert into pe_indicator(tenant_id,definition_id,indicator_key,label_en,label_fr,numerator,denominator,exclusions,ordinal) values
    (t,hd,'known_status','People who know their status (verified)','Personnes connaissant leur statut (vérifié)','M:STATUS_VERIFIED','ENROLLED','',0),
    (t,hd,'on_treatment','Of those with verified status, on treatment','Parmi les statuts vérifiés, sous traitement','M:ART_STARTED','M:STATUS_VERIFIED','',1),
    (t,hd,'suppressed','Of those tested, viral load recorded as suppressed','Parmi les testés, charge virale supprimée','M:VIRAL_LOAD_SUPPRESSED','M:VIRAL_LOAD_TESTED','',2),
    (t,td,'treatment_success','Treatment success among evaluated outcomes and lost to follow-up','Succès du traitement parmi les issues évaluées et les perdus de vue','O:CURED,O:TREATMENT_COMPLETED','O:*,S:LOST_TO_FOLLOW_UP','',0),
    (t,td,'outcome_recorded','Outcome recorded among those who started treatment','Issue enregistrée parmi ceux qui ont commencé le traitement','O:*','M:TREATMENT_STARTED','',1),
    (t,td,'follow_up_coverage','Follow-up visit among those who started treatment','Visite de suivi parmi ceux qui ont commencé le traitement','M:FOLLOW_UP_VISIT','M:TREATMENT_STARTED','',2),
    (t,td,'lost_to_follow_up','Lost to follow-up among those who started treatment','Perdus de vue parmi ceux qui ont commencé le traitement','S:LOST_TO_FOLLOW_UP','M:TREATMENT_STARTED','',3);
  insert into disease_episode(tenant_id,episode_id,patient_link,code_system,code_version,condition_code,opened_by)
    select t, ('55555555-5555-4555-8555-55555555552' || g)::uuid, 'link:seed-tb-' || g, 'ICD-10-WHO','2019','A15','seed' from generate_series(1,3) g;
  insert into episode_correction(tenant_id,episode_id,classification,reason_code,actor) select tenant_id, episode_id, 'CONFIRMED','SEED_FIXTURE','seed' from disease_episode where tenant_id=t and patient_link like 'link:seed-tb-%';
end $$;

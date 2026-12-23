-- Invented examples of every workflow state on the surveillance and emergency pages: contacts, resistance, medicine and vaccine safety, One Health, messages between systems, alerts, outbreaks and emergencies.
-- Loaded after demo-boards.sql. No real place, person or event. Nobody approves what they entered.
\set ON_ERROR_STOP on

-- Resistance: blood cultures verified by a second person, three medicines tested on each, this month and last month.
do $$
declare t uuid := '11111111-1111-4111-8111-111111111111'; i int; m int; k int; r uuid; o uuid; a uuid; at timestamptz; st text; f uuid; per text; start timestamptz; span interval; x record; tested int; res int;
  germs text[] := array['112283007','56415008','3092008']; drugs text[] := array['J01DD04','J01MA02','J01CA04','J01GB03'];
begin
  for m in 0..1 loop
    start := date_trunc('month',now()) - make_interval(months => m); span := (case when m = 0 then now() - interval '6 hours' else start + interval '27 days' end) - start; if span < interval '2 hours' then span := interval '2 hours'; end if;
    per := to_char(start,'YYYY-MM');
    for i in 1..21 loop
      r := gen_random_uuid(); at := least(start + span * (i / 22.0),now() - interval '1 hour'); f := ('55555555-5555-4555-8555-55555555000' || (1 + i % 4))::uuid;
      insert into lab_result(tenant_id,result_id,specimen_ref,test_code,system_uri,method_code,result_value,interpretation,result_kind,source_version,received_by,received_at,facility_id)
        values (t,r,'specimen:culture-' || per || '-' || i,'blood-culture','urn:demo:tests','CULTURE','growth','POSITIVE','FINAL',1,'demo',at,f);
      insert into lab_result_event(tenant_id,result_id,state,actor,occurred_at) values (t,r,'VERIFIED','labverifier.synthetic',at + interval '20 minutes');
      for k in 1..3 loop
        o := gen_random_uuid();
        st := case when m = 1 then 'VALIDATED' when i > 19 then 'QUARANTINED' when i > 15 then 'RECEIVED' when i = 15 then 'REJECTED' else 'VALIDATED' end;
        insert into amr_observation(tenant_id,observation_id,lab_result_id,isolate_ref,organism_code,antimicrobial_code,method,breakpoint_version,interpretation,collected_on,period,quarantine_reason,received_by,received_at,facility_ref)
          values (t,o,r,'isolate:' || per || '-' || lpad(i::text,2,'0'),germs[1 + i % 3],drugs[1 + (i + k) % 4],case when st = 'QUARANTINED' then null else 'DISK_DIFFUSION' end,'breakpoints:demo-2026',
            (array['R','S','S','R','I','S','R'])[1 + (i * 3 + k * 2) % 7],at::date,per,case when st = 'QUARANTINED' then 'MISSING_METHOD' end,'demo',at + interval '30 minutes',f);
        if st in ('VALIDATED','REJECTED') then insert into amr_observation_event(tenant_id,observation_id,state,reason_code,actor,occurred_at) values (t,o,st,case when st = 'REJECTED' then 'CONTAMINATED_SAMPLE' end,'demo-checker',at + interval '40 minutes'); end if;
      end loop;
    end loop;
    for i in 1..44 loop -- cultures without growth
      r := gen_random_uuid(); at := least(start + span * (i / 45.0),now() - interval '1 hour');
      insert into lab_result(tenant_id,result_id,specimen_ref,test_code,system_uri,method_code,result_value,interpretation,result_kind,source_version,received_by,received_at,facility_id)
        values (t,r,'specimen:no-growth-' || per || '-' || i,'blood-culture','urn:demo:tests','CULTURE','no growth','NEGATIVE','FINAL',1,'demo',at,('55555555-5555-4555-8555-55555555000' || (1 + i % 4))::uuid);
      if i < 42 or m = 1 then insert into lab_result_event(tenant_id,result_id,state,actor,occurred_at) values (t,r,'VERIFIED','labverifier.synthetic',at + interval '20 minutes'); end if;
    end loop;
    -- The summary of each month: a second person approved it, so its rates may be shown. A newer one for this month still waits.
    for k in 1..(2 - m) loop
      a := gen_random_uuid();
      insert into amr_aggregate(tenant_id,aggregate_id,period,scope_ref,definition_version,source_watermark,observations,submitted_by,created_at)
        select t,a,per,case when k = 1 then 'scope:national' else 'facility:55555555-5555-4555-8555-555555550004' end,'FIRST_ISOLATE_MONTHLY_V1',max(e.occurred_at),count(*),'demo',now() - make_interval(hours => 30 * m + 3 - k)
        from amr_observation b join amr_observation_event e on e.tenant_id=b.tenant_id and e.observation_id=b.observation_id and e.state='VALIDATED' where b.tenant_id=t and b.period=per and (k = 1 or b.facility_ref='55555555-5555-4555-8555-555555550004');
      insert into amr_aggregate_row(tenant_id,aggregate_id,organism_code,antimicrobial_code,tested,resistant,intermediate,susceptible)
        select t,a,b.organism_code,b.antimicrobial_code,count(*),count(*) filter (where b.interpretation='R'),count(*) filter (where b.interpretation='I'),count(*) filter (where b.interpretation='S')
        from amr_observation b join amr_observation_event e on e.tenant_id=b.tenant_id and e.observation_id=b.observation_id and e.state='VALIDATED' where b.tenant_id=t and b.period=per and (k = 1 or b.facility_ref='55555555-5555-4555-8555-555555550004') group by 3,4;
      if k = 1 then insert into amr_aggregate_event(tenant_id,aggregate_id,state,approval_ref,actor) values (t,a,'APPROVED','demo:approval','demo-checker'); end if;
    end loop;
  end loop;
  -- The monthly number of tests performed: approved for three tests, waiting for the fourth.
  for x in select * from (values ('malaria-rdt',480,true),('measles-igm',95,true),('blood-culture',130,true),('cholera-culture',60,false)) as v(code,n,ok) loop
    a := gen_random_uuid();
    insert into lab_denominator(tenant_id,denominator_id,test_code,period,tests_performed,basis_ref,proposed_by) values (t,a,x.code,to_char(now(),'YYYY-MM'),x.n,'demo:laboratory-register','demo');
    if x.ok then insert into lab_denominator_event(tenant_id,denominator_id,state,approval_ref,actor) values (t,a,'APPROVED','demo:approval','demo-checker'); end if;
  end loop;
end $$;

-- Outbreaks: protocols, checks that found nothing, one incident ruled out and one closed. Then the contacts of the open incidents.
do $$
declare t uuid := '11111111-1111-4111-8111-111111111111'; x record; i int; n int := 0; p uuid; ev uuid; inc uuid; c uuid; o uuid; pu uuid := gen_random_uuid(); pu2 uuid := gen_random_uuid(); at timestamptz; who text; res text;
begin
  for x in select * from (values ('protocol:cholera-response','A00','Cholera outbreak response','1. Confirm by culture. 2. Line list. 3. Water and sanitation. 4. Treatment point. (invented)',true),
      ('protocol:measles-response','B05','Measles outbreak response','1. Confirm by antibody test. 2. Contacts. 3. Vaccination around cases. (invented)',true),
      ('protocol:rabies-response','A82','Rabies exposure response','1. Wound care. 2. Vaccination after exposure. 3. Tell animal health. (invented)',false)) as v(ref,code,title,steps,ok) loop
    p := gen_random_uuid();
    insert into ob_protocol(tenant_id,protocol_id,protocol_ref,version,condition_code,title,steps,proposed_by) values (t,p,x.ref,1,x.code,x.title,x.steps,'marie.tchoua');
    if x.ok then insert into ob_protocol_event(tenant_id,protocol_id,state,approval_ref,actor) values (t,p,'APPROVED','demo:approval','andre.nguema'); end if;
  end loop;
  insert into od_threshold(tenant_id,threshold_id,condition_code,window_days,min_cases,min_completeness_percent,version_label,proposed_by) values (t,gen_random_uuid(),'A82',30,1,50,'demo-1','marie.tchoua');
  for x in select th.threshold_id,th.condition_code,row_number() over (order by th.condition_code) as k from od_threshold th join od_threshold_event e on e.tenant_id=th.tenant_id and e.threshold_id=th.threshold_id and e.state='APPROVED' where th.tenant_id=t and th.version_label='demo-1' loop
    for i in 1..5 loop
      ev := gen_random_uuid(); at := now() - make_interval(days => 20 + i * 14 + x.k::int, hours => 4); n := n + 1;
      res := case when i = 2 then 'INCONCLUSIVE_LOW_COMPLETENESS' when i in (3,5) then 'THRESHOLD_EXCEEDED' else 'BELOW_THRESHOLD' end;
      insert into od_evaluation(tenant_id,evaluation_id,threshold_id,as_of,window_start,case_count,completeness_percent,outcome,evaluated_by,created_at)
        values (t,ev,x.threshold_id,at::date,at::date - 13,case res when 'THRESHOLD_EXCEEDED' then 4 + i when 'BELOW_THRESHOLD' then 1 else 2 end,case when res = 'INCONCLUSIVE_LOW_COMPLETENESS' then 31 else 84 + i end,res,'marie.tchoua',at);
      if i = 5 then insert into od_review(tenant_id,evaluation_id,decision,reason_code,actor,occurred_at) values (t,ev,'DISMISS','DUPLICATE_REPORTS','aicha.bello',at + interval '5 hours'); end if;
      if i = 3 and x.k <= 2 then
        insert into od_review(tenant_id,evaluation_id,decision,actor,occurred_at) values (t,ev,'INVESTIGATE','aicha.bello',at + interval '3 hours');
        inc := gen_random_uuid();
        insert into ob_incident(tenant_id,incident_id,incident_ref,evaluation_id,condition_code,commander,opened_by,created_at) values (t,inc,'OB-2026-1' || x.k,ev,x.condition_code,'marie.tchoua','aicha.bello',at + interval '4 hours');
        insert into ob_state(tenant_id,incident_id,state,actor,occurred_at) values (t,inc,'INVESTIGATING','marie.tchoua',at + interval '5 hours');
        insert into ob_state(tenant_id,incident_id,state,protocol_ref,actor,occurred_at) values (t,inc,case when x.k = 1 then 'CONFIRMED' else 'RULED_OUT' end,'protocol:cholera-response','andre.nguema',at + interval '2 days');
        if x.k = 1 then insert into ob_state(tenant_id,incident_id,state,review_ref,actor,occurred_at) values (t,inc,'CLOSED','demo:after-action-review','andre.nguema',at + interval '16 days'); end if;
      end if;
    end loop;
  end loop;
  insert into ct_purpose(tenant_id,purpose_id,purpose_ref,version,description,legal_basis,max_retention_days,proposed_by) values
    (t,pu,'purpose:outbreak-tracing',1,'Find and follow the contacts of outbreak cases (invented)','demo:public-health-act',90,'marie.tchoua'),(t,pu2,'purpose:travel-tracing',1,'Follow travellers from an affected area (invented)','demo:public-health-act',30,'marie.tchoua');
  insert into ct_purpose_event(tenant_id,purpose_id,state,approval_ref,actor) values (t,pu,'APPROVED','demo:approval','victor.talla');
  for x in select b.incident_id,b.incident_ref,b.created_at,(right(b.incident_ref,2))::int as k from ob_incident b where b.tenant_id=t and b.incident_ref in ('OB-2026-01','OB-2026-02','OB-2026-03','OB-2026-11') loop
    insert into ct_set(tenant_id,incident_id,retention_until,created_by,created_at) values (t,x.incident_id,case when x.k = 11 then current_date - 3 else current_date + 40 + x.k * 5 end,'marie.tchoua',x.created_at + interval '1 day');
    for i in 1..(case x.k when 1 then 24 when 2 then 14 when 3 then 8 else 5 end) loop
      c := gen_random_uuid(); at := least(x.created_at + make_interval(days => 1, hours => i),now() - interval '3 hours'); who := (array['aicha.bello','marie.tchoua','tracer.synthetic'])[1 + i % 3];
      insert into ct_contact(tenant_id,contact_id,incident_id,person_link,exposure_date,exposure_kind,purpose_ref,created_by,created_at,purpose_id)
        values (t,c,x.incident_id,'link:demo-contact-' || x.k || '-' || i,(x.created_at - make_interval(days => 1 + i % 4))::date,(array['HOUSEHOLD','COMMUNITY','HEALTHCARE','OCCUPATIONAL','TRAVEL'])[1 + i % 5],'purpose:outbreak-tracing','commander.synthetic',at,pu);
      continue when i % 8 = 7; -- a few still without a tracer
      insert into ct_assignment(tenant_id,assignment_id,contact_id,assignee,actor,occurred_at) values (t,gen_random_uuid(),c,who,'commander.synthetic',at + interval '1 hour');
      continue when i % 5 = 4; -- a few not yet traced
      o := gen_random_uuid(); res := case when i in (5,11) then 'SYMPTOMATIC' when i % 7 = 3 then 'UNREACHABLE' when i % 3 = 0 then 'CLEARED' else 'REACHED' end;
      insert into ct_outcome(tenant_id,outcome_id,contact_id,outcome,actor,occurred_at) values (t,o,c,res,who,at + interval '2 hours');
      if res = 'SYMPTOMATIC' then
        insert into ct_escalation(tenant_id,contact_id,outcome_id,escalated_to,actor,occurred_at) values (t,c,o,'incident_commander',who,at + interval '2 hours');
        if i = 5 then insert into ct_escalation_ack(tenant_id,contact_id,actor,occurred_at) values (t,c,'commander.synthetic',at + interval '2 hours 35 minutes'); end if;
      end if;
    end loop;
  end loop;
end $$;

-- Vaccine safety reports move on; medicine safety gets products, reports in every stage, thresholds and signals.
do $$
declare t uuid := '11111111-1111-4111-8111-111111111111'; x record; i int; p uuid; r uuid; th uuid; e uuid; at timestamptz; k int := 0; prods uuid[] := '{}'; med text; adr boolean;
  meds text[] := array['AMOXICILLIN','PARACETAMOL','ARTESUNATE','IBUPROFEN'];
begin
  for x in select report_id,created_at from aefi_report where tenant_id=t and report_ref like 'AEFI-2026-%' order by created_at loop
    k := k + 1;
    if k <= 7 then insert into aefi_triage(tenant_id,report_id,urgency,reason_code,actor,occurred_at) values (t,x.report_id,case when k % 3 = 0 then 'URGENT' else 'ROUTINE' end,'REVIEWED_ON_ARRIVAL','andre.nguema',x.created_at + interval '4 hours'); end if;
    if k <= 6 then insert into aefi_assignment(tenant_id,report_id,assessor,actor,occurred_at) values (t,x.report_id,'fatima.oumarou','andre.nguema',x.created_at + interval '6 hours'); end if;
    if k <= 4 then insert into aefi_assessment(tenant_id,report_id,causality,review_ref,actor,occurred_at) values (t,x.report_id,(array['CONSISTENT_WITH_VACCINE','COINCIDENTAL','INDETERMINATE','UNCLASSIFIABLE'])[k],'demo:assessment','fatima.oumarou',x.created_at + interval '28 hours'); end if;
    if k <= 3 then insert into aefi_outcome(tenant_id,outcome_id,report_id,outcome,review_ref,actor,occurred_at) values (t,gen_random_uuid(),x.report_id,(array['RECOVERED','RECOVERING','RECOVERED'])[k],'demo:follow-up','fatima.oumarou',x.created_at + interval '50 hours'); end if;
  end loop;
  for i in 1..8 loop
    p := gen_random_uuid(); prods := prods || p; med := meds[1 + (i - 1) % 4];
    insert into pv_product(tenant_id,product_id,product_ref,medicine_code,batch_ref,registered_by) values (t,p,'PRODUCT-' || med || '-' || i,med,'LOT-26' || lpad(i::text,2,'0'),'paul.essomba');
  end loop;
  for i in 1..22 loop
    r := gen_random_uuid(); at := now() - make_interval(days => i * 2, hours => 3); adr := i % 5 <> 0; med := meds[1 + (i - 1) % 4];
    insert into pv_report(tenant_id,report_id,report_ref,report_type,patient_link,exposure,product_id,medicine_code,batch_ref,reaction_code,defect_code,exposure_start,onset_time,seriousness,association,submitted_by,created_at)
      values (t,r,'PV-2026-' || lpad(i::text,3,'0'),case when adr then 'ADR' else 'QUALITY' end,case when adr then 'link:demo-pv-' || i end,case when i % 3 = 0 then 'MEDICINE_ONLY' else 'LISTED_PRODUCT' end,case when i % 3 = 0 then null else prods[1 + (i - 1) % 4] end,med,
        case when i % 3 = 0 then null else 'LOT-26' || lpad((1 + (i - 1) % 4)::text,2,'0') end,case when adr then (array['RASH','NAUSEA','ANAPHYLAXIS','DIZZINESS'])[1 + (i - 1) % 4] end,case when adr then null else (array['DISCOLOURED_TABLETS','BROKEN_SEAL'])[1 + i % 2] end,
        case when adr then at - interval '3 days' end,at - interval '1 day',case when i % 4 = 3 then 'SERIOUS' else 'NON_SERIOUS' end,case when adr then 'TEMPORAL_ONLY' else 'NOT_APPLICABLE' end,'paul.essomba',at);
    continue when i <= 5;
    insert into pv_triage(tenant_id,report_id,urgency,reason_code,actor,occurred_at) values (t,r,case when i % 4 = 3 then 'URGENT' else 'ROUTINE' end,'REVIEWED_ON_ARRIVAL','andre.nguema',at + interval '5 hours');
    continue when i <= 8;
    insert into pv_assignment(tenant_id,report_id,assessor,actor,occurred_at) values (t,r,'pvassessor.synthetic','andre.nguema',at + interval '6 hours');
    continue when i <= 12;
    insert into pv_assessment(tenant_id,report_id,finding,review_ref,actor,occurred_at) values (t,r,case when adr then (array['CONSISTENT_WITH_MEDICINE','INDETERMINATE','COINCIDENTAL'])[1 + i % 3] else (array['DEFECT_CONFIRMED','DEFECT_NOT_CONFIRMED'])[1 + i % 2] end,'demo:assessment','pvassessor.synthetic',at + interval '30 hours');
    if adr and i > 15 then insert into pv_outcome(tenant_id,outcome_id,report_id,outcome,review_ref,actor,occurred_at) values (t,gen_random_uuid(),r,case when i % 2 = 0 then 'RECOVERED' else 'RECOVERING' end,'demo:follow-up','pvassessor.synthetic',at + interval '4 days'); end if;
  end loop;
  for x in select * from (values (1,'AMOXICILLIN','RASH',true),(2,'ARTESUNATE','ANAPHYLAXIS',true),(3,'PARACETAMOL','NAUSEA',true),(4,'IBUPROFEN','DIZZINESS',false)) as v(k,med,reaction,ok) loop
    th := gen_random_uuid(); insert into pv_threshold(tenant_id,threshold_id,medicine_code,reaction_code,window_days,min_patients,version_label,proposed_by) values (t,th,x.med,x.reaction,60,3,'demo-1','paul.essomba');
    continue when not x.ok;
    insert into pv_threshold_event(tenant_id,threshold_id,state,approval_ref,actor) values (t,th,'APPROVED','demo:approval','andre.nguema');
    e := gen_random_uuid(); at := now() - make_interval(days => x.k * 3);
    insert into pv_evaluation(tenant_id,evaluation_id,threshold_id,as_of,window_start,report_count,patient_count,coincidental_excluded,outcome,evaluated_by,created_at) values (t,e,th,at::date,at::date - 59,case x.k when 3 then 2 else 5 end,case x.k when 3 then 2 else 4 end,1,case x.k when 3 then 'BELOW_THRESHOLD' else 'SIGNAL_FOR_REVIEW' end,'paul.essomba',at);
    if x.k = 2 then
      insert into pv_signal_review(tenant_id,evaluation_id,decision,actor,occurred_at) values (t,e,'INVESTIGATE','andre.nguema',at + interval '4 hours');
      insert into pv_submission(tenant_id,submission_id,evaluation_id,authority_ref,contract_version,payload_hash,approval_ref,state,recorded_by,created_at) values (t,gen_random_uuid(),e,'authority:medicines-agency','v1',repeat('a',64),'demo:approval','RECORDED_NOT_SENT','andre.nguema',at + interval '7 hours');
    end if;
  end loop;
end $$;

-- One Health: signals of all four sectors in every stage, and alerts being handled.
do $$
declare t uuid := '11111111-1111-4111-8111-111111111111'; i int; s uuid; rf uuid; at timestamptz; g record; sec text; kind text; human uuid; animal uuid; al uuid; inc uuid;
begin
  select incident_id into inc from ob_incident where tenant_id=t and incident_ref='OB-2026-01';
  for i in 1..26 loop
    s := gen_random_uuid(); at := now() - make_interval(days => 1 + i * 3, hours => i % 7);
    sec := (array['ANIMAL','ENVIRONMENT','ANIMAL','PLANT','HUMAN'])[1 + i % 5]; kind := case sec when 'ANIMAL' then (array['POULTRY_DEATHS','DOG_BITES','LIVESTOCK_DIE_OFF'])[1 + i % 3] when 'ENVIRONMENT' then 'WATER_CONTAMINATION' when 'PLANT' then 'CROP_DISEASE' else 'UNUSUAL_ILLNESS' end;
    select version_id,code,level into g from geography_unit where tenant_id=t and version_id='44444444-4444-4444-8444-444444444441' and code='SYN-DASH-D' || (1 + i % 3);
    insert into oh_signal(tenant_id,signal_id,signal_ref,sector,source_ref,signal_type,geography_version_id,area_code,area_level,observed_at,confidence,evidence_ref,captured_by,created_at)
      values (t,s,'OH-2026-' || lpad(i::text,3,'0'),sec,'demo:field-post',kind,g.version_id,g.code,g.level,at,(array['LOW','MEDIUM','HIGH'])[1 + i % 3],'demo:field-report','marie.tchoua',at + interval '3 hours');
    if i = 5 then human := s; end if; if i = 2 then animal := s; end if;
    continue when i <= 6 and i not in (2,5);
    if i % 11 = 0 then insert into oh_validation(tenant_id,signal_id,decision,reason_code,actor,occurred_at) values (t,s,'REJECTED','SOURCE_NOT_CONFIRMED','demo-checker',at + interval '1 day'); continue; end if;
    insert into oh_validation(tenant_id,signal_id,decision,confidence,reason_code,actor,occurred_at) values (t,s,'VALIDATED','MEDIUM','FIELD_VERIFIED','demo-checker',at + interval '1 day');
    continue when i <= 10;
    rf := gen_random_uuid(); insert into oh_referral(tenant_id,referral_id,signal_id,authority,authority_ref,actor,occurred_at) values (t,rf,s,case sec when 'ANIMAL' then 'ANIMAL_HEALTH' when 'ENVIRONMENT' then 'WATER' when 'PLANT' then 'AGRICULTURE' else 'HUMAN_HEALTH' end,'demo:referral-letter','marie.tchoua',at + interval '2 days');
    if i between 15 and 17 and inc is not null then insert into oh_incident_link(tenant_id,signal_id,incident_id,actor,occurred_at) values (t,s,inc,'marie.tchoua',at + interval '3 days'); end if;
    if i > 17 then insert into oh_feedback(tenant_id,feedback_id,referral_id,outcome,feedback_ref,actor,occurred_at) values (t,gen_random_uuid(),rf,(array['CONFIRMED','ACTION_TAKEN','NOT_CONFIRMED'])[1 + i % 3],'demo:answer','marie.tchoua',at + interval '6 days'); end if;
  end loop;
  for i in 1..2 loop
    al := gen_random_uuid();
    insert into oh_alert(tenant_id,alert_id,kind,signal_id,human_signal_id,district_code,district_name,window_days,created_at)
      select t,al,'SIGNALS',case when i = 1 then animal else (select signal_id from oh_signal where tenant_id=t and signal_ref='DEMO-WATER-1') end,human,'SYN-DASH-D' || (1 + i),(array['Riverside district','Harbour district'])[i],14,now() - make_interval(days => 5 * i);
    insert into oh_alert_event(tenant_id,alert_id,state,reason_code,actor,occurred_at) values (t,al,'INVESTIGATING','JOINT_VISIT','demo-checker',now() - make_interval(days => 5 * i,hours => -5));
    if i = 2 then insert into oh_alert_event(tenant_id,alert_id,state,reason_code,actor,occurred_at) values (t,al,'CLOSED','NO_COMMON_CAUSE','demo-checker',now() - interval '6 days'); end if;
  end loop;
end $$;

-- Cases: how severe, questions to the reporter, results that suggest a case, and a result amended after the case was confirmed. Notifications: corrections and messages from other systems.
do $$
declare t uuid := '11111111-1111-4111-8111-111111111111'; x record; i int := 0; m uuid; l uuid := gen_random_uuid(); l2 uuid := gen_random_uuid(); r uuid; s uuid; pol uuid; c uuid; k int; at timestamptz;
begin
  for x in select s1.signal_id,s1.ingested_at,(select e.state from case_signal_event e where e.tenant_id=s1.tenant_id and e.signal_id=s1.signal_id order by e.seq desc limit 1) as state from case_signal s1 where s1.tenant_id=t and s1.patient_link like 'link:demo-new-%' order by s1.ingested_at desc loop
    i := i + 1; continue when x.state <> 'CANDIDATE' or i > 9;
    insert into case_severity(tenant_id,signal_id,severity,actor,occurred_at) values (t,x.signal_id,(array['MILD','MODERATE','SEVERE'])[1 + i % 3],'aicha.bello',x.ingested_at + interval '20 minutes');
    if i in (2,4,6,8) then m := gen_random_uuid();
      insert into case_message(tenant_id,message_id,signal_id,kind,reason_code,sent_by,created_at) values (t,m,x.signal_id,'CORRECTION_REQUEST',(array['WRONG_DATE','MISSING_ONSET_DATE'])[1 + (i / 2) % 2],'aicha.bello',x.ingested_at + interval '30 minutes');
      if i = 8 then insert into case_message_answer(tenant_id,message_id,outcome,evidence_ref,actor,occurred_at) values (t,m,'CORRECTED','demo:corrected-form','demo',x.ingested_at + interval '55 minutes'); end if;
    end if;
  end loop;
  insert into lab_condition_link(tenant_id,link_id,system_uri,test_code,interpretation,code_system,code_version,condition_code,basis_ref,link_version,proposed_by,created_at) values
    (t,l,'urn:demo:tests','measles-igm','POSITIVE','ICD-10-WHO','2019','B05','demo:case-definition',1,'marie.tchoua',now() - interval '30 days'),(t,l2,'urn:demo:tests','cholera-culture','POSITIVE','ICD-10-WHO','2019','A00','demo:case-definition',1,'marie.tchoua',now());
  insert into lab_condition_link_event(tenant_id,link_id,state,approval_ref,actor,occurred_at) values (t,l,'APPROVED','demo:approval','andre.nguema',now() - interval '29 days');
  for i in 1..6 loop
    r := gen_random_uuid(); at := now() - make_interval(hours => 5 * i);
    insert into lab_result(tenant_id,result_id,specimen_ref,test_code,system_uri,method_code,result_value,interpretation,result_kind,source_version,received_by,received_at,facility_id) values (t,r,'specimen:measles-' || i,'measles-igm','urn:demo:tests','ELISA','detected','POSITIVE','FINAL',1,'demo',at,('55555555-5555-4555-8555-55555555000' || (1 + i % 4))::uuid);
    insert into lab_result_event(tenant_id,result_id,state,actor,occurred_at) values (t,r,'VERIFIED','labverifier.synthetic',at + interval '2 hours');
    c := gen_random_uuid(); insert into case_suggestion(tenant_id,suggestion_id,result_id,link_id,facility_id,created_at) values (t,c,r,l,('55555555-5555-4555-8555-55555555000' || (1 + i % 4))::uuid,at + interval '2 hours');
    if i = 6 then insert into case_suggestion_event(tenant_id,suggestion_id,state,reason_code,actor) values (t,c,'DISMISSED','ALREADY_REPORTED','aicha.bello'); end if;
  end loop;
  select policy_id into pol from case_policy where tenant_id=t and disease_code='B05' limit 1;
  for i in 1..2 loop
    s := gen_random_uuid(); at := now() - make_interval(days => 3 + i);
    insert into case_signal(tenant_id,signal_id,facility_id,evidence_ref,source_version,patient_link,code_system,code_version,condition_code,event_time,ingested_by,ingested_at) values (t,s,'55555555-5555-4555-8555-555555550002','specimen:amended-' || i,'1','link:demo-amended-' || i,'ICD-10-WHO','2019','B05',at,'demo',at + interval '3 hours');
    insert into case_signal_event(tenant_id,signal_id,state,classification,policy_id,actor,occurred_at) values (t,s,'CLASSIFIED','CONFIRMED',pol,'aicha.bello',at + interval '5 hours');
    for k in 1..2 loop
      r := gen_random_uuid();
      insert into lab_result(tenant_id,result_id,specimen_ref,test_code,system_uri,method_code,result_value,interpretation,result_kind,source_version,received_by,received_at,facility_id) values (t,r,'specimen:amended-' || i,'measles-igm','urn:demo:tests','ELISA',case k when 1 then 'detected' else 'not detected' end,case k when 1 then 'POSITIVE' else 'NEGATIVE' end,case k when 1 then 'FINAL' else 'AMENDED' end,k,'demo',at + make_interval(hours => k * 20 - 19),'55555555-5555-4555-8555-555555550002');
      insert into lab_result_event(tenant_id,result_id,state,actor,occurred_at) values (t,r,'VERIFIED','labverifier.synthetic',at + make_interval(hours => k * 20 - 18));
    end loop;
  end loop;
  i := 0;
  for x in select n.notification_id from notification n where n.tenant_id=t and n.recipient_ref='demo:health-authority' and (select e.state from notification_event e where e.tenant_id=n.tenant_id and e.notification_id=n.notification_id order by e.seq desc limit 1)='ACKNOWLEDGED' order by n.created_at desc limit 4 loop
    i := i + 1; c := gen_random_uuid();
    insert into notification_correction(tenant_id,correction_id,notification_id,kind,classification,reason_code,created_by,created_at) values (t,c,x.notification_id,case when i = 2 then 'WITHDRAWN' else 'RECLASSIFIED' end,case when i = 2 then null else (array['CONFIRMED','SUSPECTED','PROBABLE','CONFIRMED'])[i] end,'LAB_REVIEW','aicha.bello',now() - make_interval(hours => 9 * i));
    if i >= 3 then insert into notification_correction_event(tenant_id,correction_id,state,route,actor,occurred_at) values (t,c,'SENT','FACILITY','demo',now() - make_interval(hours => 9 * i - 2)); end if;
    if i = 4 then insert into notification_correction_event(tenant_id,correction_id,state,receipt_ref,actor,occurred_at) values (t,c,'ACKNOWLEDGED','demo:receipt','demo',now() - make_interval(hours => 9 * i - 5)); end if;
  end loop;
  for x in select * from (values (1,'SYN-DASH-F1','A00','SUSPECTED',null,true),(2,'HC-OLD-17','B05','CONFIRMED','FACILITY_UNKNOWN',false),(3,'SYN-DASH-F3','XQ1','PROBABLE','CONDITION_UNKNOWN',true),(4,'SYN-DASH-F4','A39','CONFIRMED',null,true),(5,'HC-OLD-22','B50','SUSPECTED','FACILITY_UNKNOWN',false),(6,null,'A00',null,'INVALID_CLASSIFICATION',false),(7,'SYN-DASH-F2','B50','CONFIRMED',null,true)) as v(k,fac,code,cls,problem,verified) loop
    c := gen_random_uuid(); at := now() - make_interval(hours => x.k * 7);
    insert into notification_intake(tenant_id,intake_id,sender,idempotency_key,contract_version,content_hash,notification_reference,code_system,code_version,condition_code,facility_official_code,event_time,classification,deadline,legal_basis,facility_verified,problems,received_at)
      values (t,c,'partner-hospital-system','demo-intake-' || x.k,'v1',repeat(x.k::text,64),'HOSP-2026-' || lpad((410 + x.k)::text,4,'0'),'ICD-10-WHO','2019',x.code,x.fac,at - interval '5 hours',x.cls,at + interval '19 hours','demo:public-health-act',x.verified,x.problem,at);
    if x.k = 5 then insert into notification_intake_decision(tenant_id,intake_id,decision,reason_code,facility_official_code,actor,occurred_at) values (t,c,'ACCEPT','FACILITY_CONFIRMED','SYN-DASH-F1','aicha.bello',at + interval '2 hours'); end if;
    if x.k = 6 then insert into notification_intake_decision(tenant_id,intake_id,decision,reason_code,actor,occurred_at) values (t,c,'REJECT','UNUSABLE_MESSAGE','aicha.bello',at + interval '3 hours'); end if;
  end loop;
end $$;

-- Emergencies: resources and communications of the open one, one that waits for its level, one that is closed. Mortality: records reviewed by a second person.
do $$
declare t uuid := '11111111-1111-4111-8111-111111111111'; em uuid; e uuid; r uuid; q uuid; i int; x record;
begin
  select emergency_id into em from ec_emergency where tenant_id=t and emergency_ref='EM-2026-01';
  r := gen_random_uuid(); insert into ec_action(tenant_id,action_id,emergency_id,title,action_owner,due_at,created_by) values (t,r,em,'Brief the district teams (invented)','aicha.bello',now() - interval '1 day','emcoord.synthetic');
  insert into ec_action_event(tenant_id,action_id,state,outcome_ref,actor) values (t,r,'DONE','demo:meeting-note','aicha.bello');
  for x in select * from (values ('ORAL_REHYDRATION_KITS',500,2),('TREATMENT_TENTS',4,1),('NURSES',12,0),('WATER_TANKS',6,3)) as v(kind,n,stage) loop
    r := gen_random_uuid(); insert into ec_resource(tenant_id,resource_id,emergency_id,kind,quantity,requested_by) values (t,r,em,x.kind,x.n,'emcoord.synthetic');
    if x.stage in (1,2) then insert into ec_resource_event(tenant_id,resource_id,state,actor) values (t,r,'APPROVED','emauth.synthetic'); end if;
    if x.stage = 2 then insert into ec_resource_event(tenant_id,resource_id,state,ref,actor) values (t,r,'FULFILLED','demo:delivery-note','samuel.ondoa'); end if;
    if x.stage = 3 then insert into ec_resource_event(tenant_id,resource_id,state,actor) values (t,r,'REJECTED','emauth.synthetic'); end if;
  end loop;
  for i in 1..3 loop
    r := gen_random_uuid(); insert into ec_communication(tenant_id,comm_id,emergency_id,audience,text_ref,author) values (t,r,em,(array['GENERAL_PUBLIC','HEALTH_WORKERS','GENERAL_PUBLIC'])[i],(array['text:safe-water-advice','text:case-definition-note','text:weekly-update'])[i],'emcoord.synthetic');
    if i <= 2 then insert into ec_communication_event(tenant_id,comm_id,state,actor) values (t,r,'APPROVED','ntreviewer.synthetic'); end if;
    if i = 1 then insert into ec_communication_event(tenant_id,comm_id,state,actor) values (t,r,'ISSUED','emcoord.synthetic'); end if;
  end loop;
  e := gen_random_uuid(); q := gen_random_uuid();
  insert into ec_emergency(tenant_id,emergency_id,emergency_ref,title,incident_id,coordinator,created_at) values (t,e,'EM-2026-02','Measles response, Harbour district (invented)',(select incident_id from ob_incident where tenant_id=t and incident_ref='OB-2026-02'),'samuel.ondoa',now() - interval '20 hours');
  insert into ec_level_request(tenant_id,request_id,emergency_id,response_level,reason_code,requested_by,created_at) values (t,q,e,'LEVEL_1','CASES_RISING','samuel.ondoa',now() - interval '16 hours');
  insert into ec_action(tenant_id,action_id,emergency_id,title,action_owner,due_at,created_by) values (t,gen_random_uuid(),e,'Count the vaccine stock in the district (invented)','aicha.bello',now() + interval '2 days','samuel.ondoa');
  e := gen_random_uuid(); q := gen_random_uuid(); r := gen_random_uuid();
  insert into ec_emergency(tenant_id,emergency_id,emergency_ref,title,coordinator,created_at) values (t,e,'EM-2026-00','Flood in the Coastal region (invented)','samuel.ondoa',now() - interval '120 days');
  insert into ec_level_request(tenant_id,request_id,emergency_id,response_level,reason_code,requested_by,created_at) values (t,q,e,'LEVEL_3','FLOODED_FACILITIES','samuel.ondoa',now() - interval '120 days');
  insert into ec_level_decision(tenant_id,request_id,decision,authority_ref,actor,occurred_at) values (t,q,'DECLARED','demo:order','andre.nguema',now() - interval '119 days');
  insert into ec_action(tenant_id,action_id,emergency_id,title,action_owner,due_at,created_by,created_at) values (t,r,e,'Move patients to the district hospital (invented)','aicha.bello',now() - interval '115 days','samuel.ondoa',now() - interval '119 days');
  insert into ec_action_event(tenant_id,action_id,state,outcome_ref,actor,occurred_at) values (t,r,'DONE','demo:transfer-list','aicha.bello',now() - interval '116 days');
  insert into ec_closure(tenant_id,emergency_id,review_ref,actor,occurred_at) values (t,e,'demo:after-action-review','andre.nguema',now() - interval '90 days');
  insert into mort_review(tenant_id,review_id,record_id,finding,review_ref,actor)
    select t,gen_random_uuid(),m.record_id,'NO_DISCREPANCY','demo:mortality-review','andre.nguema' from mort_record m where m.tenant_id=t and exists(select 1 from mort_coding d where d.tenant_id=m.tenant_id and d.record_id=m.record_id) and right(m.record_ref,1) in ('2','4','8');
end $$;

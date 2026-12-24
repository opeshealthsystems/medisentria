-- Invented activity for the parts of the demonstration that deploy/demo/demo-data.sql does not cover, and the invented people of the sign-in page. No real place, person or event.
\set ON_ERROR_STOP on
-- Each invented person holds together what a set of test accounts holds one by one. Two-person rules still apply on every record: nobody can approve what they entered.
do $$
declare t uuid := '11111111-1111-4111-8111-111111111111'; r record; g uuid; who record;
begin
  for who in select * from (values
    ('grace.ekani','{national,officer,district,epidemiologist,analyst,reportreviewer,commander,emcoord,malaria,epi,indsteward,popsteward,geoanalyst,fcanalyst,ohofficer,mortofficer,logofficer,coldofficer,amrofficer,pvofficer}'),
    ('samuel.ondoa','{regiondash,district,officer,logofficer,reporter,campplanner,emcoord}'),
    ('aicha.bello','{districtdash,district,officer,tracer,chwsup,facadmin,dqofficer}'),
    ('daniel.fotso','{facility1}'),
    ('marie.tchoua','{epidemiologist,officer,labverifier,commander,tracer,fcepi,ohofficer,geoanalyst,amrofficer,mortcoder}'),
    ('joseph.mbarga','{malaria,pcmanager,logofficer,analyst,ntdofficer}'),
    ('fatima.oumarou','{epi,vaccinator,coldofficer,campplanner,camplead,vsassessor,vsreporter}'),
    ('esther.nkeng','{midwife,maternal,chclinician,chofficer,ncdclinician,ncdofficer,tbclinician,tbofficer,hivclinician,hivofficer,registrar}'),
    ('paul.essomba','{pharmacist,logofficer,coldofficer,stockowner,pvofficer}'),
    ('ruth.manga','{dqsteward,dqofficer,analyst,reporter,integration,exadmin,popsteward,formadmin,idsteward,civilofficer}'),
    ('andre.nguema','{reviewer,policy,clinician,reportreviewer,govreviewer,ntreviewer,emauth}'),
    ('claire.abena','{admin,sre,tenantadmin,devadmin,wfadmin,ntadmin,supportagent,locsteward,steward}'),
    ('victor.talla','{auditor,privacy,docofficer}')) as v(subject,accounts)
  loop
    for r in select distinct role,resource_scope,purpose from access_grant where tenant_id=t and subject = any(select a || '.synthetic' from unnest(who.accounts::text[]) a) loop
      g := gen_random_uuid();
      insert into access_grant(tenant_id,grant_id,subject,role,resource_scope,purpose,valid_from,valid_to,requested_by) values (t,g,who.subject,r.role,r.resource_scope,r.purpose,now()-interval '1 hour',now()+interval '365 days','demo');
      insert into access_grant_event(tenant_id,grant_id,state,actor,approval_ref) values (t,g,'APPROVED','demo-checker','demo:approval');
    end loop;
  end loop;
end $$;

-- Medical stock: eight products at four facilities, counted in the base unit.
do $$
declare t uuid := '11111111-1111-4111-8111-111111111111'; i int; k int; loc text; q int; use int; exp date;
  products text[] := array['ACT-ADULT','RDT-MALARIA','ORS-SACHET','PARACETAMOL-500','AMOXICILLIN-250','ZINC-20','OXYTOCIN-10','IV-FLUID-500'];
begin
  for i in 1..4 loop
    loc := 'facility:55555555-5555-4555-8555-55555555000' || i;
    for k in 1..8 loop
      use := 6 + (k * 7 + i * 3) % 20;
      q := case when (i * 3 + k) % 9 = 0 then 0 else use * (35 + (k * 31 + i * 17) % 110) end;
      exp := current_date + case when (i + k) % 7 = 0 then 48 else 260 + k * 40 end;
      insert into cm_snapshot(tenant_id,snapshot_id,product_code,lot_ref,location_ref,quantity,unit,observed_at,source_version,expiry_date,avg_daily_use,base_quantity,base_unit,normalization,received_by,received_at)
        values (t,gen_random_uuid(),products[k],'LOT-' || (2600 + k * 10 + i),loc,q,'UNIT',now() - make_interval(hours => 5 + i),1,exp,use,q,'UNIT','NORMALIZED','demo',now() - make_interval(hours => 4 + i));
    end loop;
  end loop;
end $$;

-- Cold chain: one fridge per facility with a calibrated sensor, readings every two hours for three days, and three warm periods.
do $$
declare t uuid := '11111111-1111-4111-8111-111111111111'; i int; h int; pol uuid := gen_random_uuid(); lot uuid; sen text; loc text; l uuid; rd uuid; ex uuid; q uuid; v numeric; warm boolean; at timestamptz;
begin
  insert into cc_policy(tenant_id,policy_id,product_ref,version_label,min_c,max_c,max_minutes_outside,proposed_by) values (t,pol,'vaccine:penta','demo-1',2,8,60,'demo');
  insert into cc_policy_decision(tenant_id,policy_id,decision,approval_ref,actor) values (t,pol,'APPROVED','demo:approval','demo-checker');
  for i in 1..4 loop
    loc := 'store:demo-fridge-' || i; sen := 'FRIDGE-' || i; lot := gen_random_uuid(); l := gen_random_uuid(); ex := null;
    insert into cc_sensor(tenant_id,sensor_ref,location_ref,registered_by) values (t,sen,loc,'demo');
    insert into cc_calibration(tenant_id,calibration_id,sensor_ref,calibration_ref,valid_from,valid_until,recorded_by) values (t,gen_random_uuid(),sen,'cal:demo-' || i,current_date - 60,current_date + 300,'demo');
    insert into cc_location_link(tenant_id,link_id,location_ref,facility_ref,proposed_by) values (t,l,loc,('55555555-5555-4555-8555-55555555000' || i)::uuid,'demo');
    insert into cc_location_link_decision(tenant_id,link_id,decision,approval_ref,actor) values (t,l,'APPROVED','demo:approval','demo-checker');
    insert into cc_lot(tenant_id,lot_id,lot_ref,product_ref,location_ref,source_owner) values (t,lot,'PENTA-26' || i,'vaccine:penta',loc,'stockowner.synthetic');
    for h in reverse 36..1 loop
      at := now() - make_interval(hours => h * 2 - 1, mins => i * 3); warm := (i = 1 and h in (6,5)) or (i = 3 and h in (20,19,3,2));
      v := case when warm then 10.4 + h % 3 else 4.2 + ((h * 7 + i) % 13) / 10.0 end; rd := gen_random_uuid();
      if warm and h in (5,19,2) then ex := gen_random_uuid(); end if;
      insert into cc_reading(tenant_id,reading_id,sensor_ref,lot_ref,reading,unit,observed_at,received_at,sensor_state,calibration_ref,policy_id,policy_version,assessment,excursion_id,recorded_by)
        values (t,rd,sen,'PENTA-26' || i,v,'CEL',at,at + interval '1 minute','CALIBRATED','cal:demo-' || i,pol,'demo-1',case when not warm then 'WITHIN_LIMITS' when h in (6,20,3) then 'OUT_OF_LIMITS_WITHIN_TOLERANCE' else 'EXCURSION' end,case when warm and h in (5,19,2) then ex end,'demo');
      if warm and h in (5,19,2) then
        insert into cc_excursion(tenant_id,excursion_id,lot_id,sensor_ref,policy_id,first_reading_id,detected_at,detected_by) values (t,ex,lot,sen,pol,rd,at + interval '1 minute','demo');
        if h <> 2 then
          q := gen_random_uuid();
          insert into cc_quarantine_request(tenant_id,request_id,excursion_id,reason_code,requested_by,addressed_to,created_at) values (t,q,ex,'TEMPERATURE_HIGH','demo','stockowner.synthetic',at + interval '20 minutes');
          insert into cc_quarantine_response(tenant_id,request_id,state,ref,actor,occurred_at) values (t,q,'CONFIRMED','quarantine:demo-' || i,'stockowner.synthetic',at + interval '40 minutes');
          if h = 19 then
            insert into cc_disposition(tenant_id,excursion_id,decision,basis_ref,actor,occurred_at) values (t,ex,'DISCARD','demo:basis','demo-checker',at + interval '3 hours');
            insert into cc_reconciliation(tenant_id,excursion_id,execution_ref,actor,occurred_at) values (t,ex,'execution:demo-1','stockowner.synthetic',at + interval '5 hours');
          end if;
        end if;
      end if;
    end loop;
  end loop;
end $$;

-- Outcomes of the malaria cases of earlier months, causes of death, and birth and death notices to the civil registry.
do $$
declare t uuid := '11111111-1111-4111-8111-111111111111'; x record; rec uuid; cert uuid; n uuid; k int := 0; i int; st text; rel uuid := '77777777-7777-4777-8777-777777777701'; f uuid;
begin
  for x in select e.episode_id,e.patient_link,e.opened_at,s.facility_id,exists(select 1 from malaria_record m join malaria_evidence v on v.tenant_id=m.tenant_id and v.record_id=m.record_id and v.kind='OUTCOME' and v.result_code='DIED' where m.tenant_id=e.tenant_id and m.episode_id=e.episode_id) as died
    from disease_episode e join episode_signal_link l on l.tenant_id=e.tenant_id and l.episode_id=e.episode_id join case_signal s on s.tenant_id=l.tenant_id and s.signal_id=l.signal_id
    where e.tenant_id=t and e.patient_link like 'link:demo-%' and e.opened_at < now() - interval '9 days' order by e.opened_at loop
    k := k + 1; continue when k % 14 = 0 and not x.died; -- a few without an outcome yet
    rec := gen_random_uuid();
    insert into mort_record(tenant_id,record_id,record_ref,episode_id,patient_link,recorded_by,created_at) values (t,rec,'MR-' || lpad(k::text,5,'0'),x.episode_id,x.patient_link,'demo',x.opened_at + interval '6 days');
    insert into mort_outcome(tenant_id,outcome_id,record_id,outcome,event_time,evidence_kind,evidence_ref,source_version,actor,occurred_at)
      values (t,gen_random_uuid(),rec,case when x.died then 'DIED' else 'DISCHARGED_ALIVE' end,x.opened_at + interval '6 days',case when x.died then 'FACILITY_DEATH_RECORD' else 'FACILITY_DISCHARGE_RECORD' end,'demo:outcome',1,'demo',x.opened_at + interval '7 days');
    if x.died then
      if k % 4 <> 0 then
        cert := gen_random_uuid();
        insert into mort_certificate(tenant_id,certificate_id,record_id,certifier,certifier_ref,manner,pregnancy,autopsy,certified_at) values (t,cert,rec,'certifier.synthetic','licence:demo','DISEASE','NOT_APPLICABLE','NOT_DONE',x.opened_at + interval '7 days');
        insert into mort_certificate_line(tenant_id,certificate_id,section,line_no,condition_text,interval_value,interval_unit) values (t,cert,'PART1',1,'Severe malaria (invented)',4,'DAYS');
        insert into mort_coding(tenant_id,coding_id,record_id,certificate_id,release_id,system_uri,code_version,edition,underlying_cause_code,coder,coded_at) values (t,gen_random_uuid(),rec,cert,rel,'http://hl7.org/fhir/sid/icd-10','2019-synthetic','WHO_ICD10','A41.9','mortcoder.synthetic',x.opened_at + interval '8 days');
      end if;
      n := gen_random_uuid(); st := case when k % 5 = 0 then 'SENT' else 'REGISTERED' end;
      insert into civil_notice(tenant_id,notice_id,notice_ref,event_type,event_date,person_link,mortality_record_id,evidence_ref,recipient_ref,prepared_by,created_at,facility_ref) values (t,n,'CN-D-' || lpad(k::text,5,'0'),'DEATH',(x.opened_at + interval '6 days')::date,x.patient_link,rec,'demo:evidence','registry:civil-office','demo',x.opened_at + interval '8 days',x.facility_id);
      insert into civil_notice_event(tenant_id,notice_id,state,actor,occurred_at) values (t,n,'VALIDATED','demo-checker',x.opened_at + interval '8 days 2 hours');
      insert into civil_notice_event(tenant_id,notice_id,state,ref,actor,occurred_at) values (t,n,'SENT','demo:message','demo',x.opened_at + interval '8 days 4 hours');
      if st = 'REGISTERED' then insert into civil_notice_event(tenant_id,notice_id,state,ref,actor,occurred_at) values (t,n,'REGISTERED','demo:registered','demo',x.opened_at + interval '8 days 9 hours'); end if;
    end if;
  end loop;
  for i in 1..140 loop
    n := gen_random_uuid(); f := ('55555555-5555-4555-8555-55555555000' || (1 + i % 4))::uuid; st := case when i <= 9 then 'VALIDATED' when i <= 20 then 'SENT' when i <= 24 then 'REJECTED' else 'REGISTERED' end;
    insert into civil_notice(tenant_id,notice_id,notice_ref,event_type,event_date,person_link,evidence_ref,recipient_ref,prepared_by,created_at,facility_ref) values (t,n,'CN-B-' || lpad(i::text,5,'0'),'BIRTH',current_date - i * 2,'link:demo-birth-' || i,'demo:evidence','registry:civil-office','demo',now() - make_interval(days => i * 2, hours => -6),f);
    insert into civil_notice_event(tenant_id,notice_id,state,actor,occurred_at) values (t,n,'VALIDATED','demo-checker',now() - make_interval(days => i * 2, hours => -8));
    if st <> 'VALIDATED' then insert into civil_notice_event(tenant_id,notice_id,state,ref,actor,occurred_at) values (t,n,'SENT','demo:message','demo',now() - make_interval(days => i * 2, hours => -10)); end if;
    if st in ('REGISTERED','REJECTED') then insert into civil_notice_event(tenant_id,notice_id,state,ref,actor,occurred_at) values (t,n,st,'demo:answer','demo',now() - make_interval(days => i * 2, hours => -20)); end if;
  end loop;
end $$;

-- Vaccination of 1,100 more invented children through the year, and the approved numbers of children they are compared with.
do $$
declare t uuid := '11111111-1111-4111-8111-111111111111'; sch uuid; v uuid := gen_random_uuid(); i int; c uuid; f text; at timestamptz; y date := date_trunc('year', now())::date; a record; lines int := 0;
  fam text[] := array['Abena','Bello','Ekani','Fotso','Manga','Mbarga','Ndongo','Ngono','Njoya','Nkeng','Oumarou','Tchoua']; giv text[] := array['Aline','Brice','Chantal','David','Emma','Franck','Hadja','Ibrahim','Julie','Kevin','Laure','Moussa','Nadia','Olivier'];
begin
  select schedule_id into sch from imm_schedule where tenant_id=t and version_label='demo-1';
  for i in 1..1100 loop
    c := gen_random_uuid(); f := 'facility:55555555-5555-4555-8555-55555555000' || (1 + (i * 7) % 4);
    at := now() - make_interval(days => 1 + (i * 37) % greatest(1, least(330, (current_date - y)))); 
    insert into imm_person(tenant_id,person_id,family_name,given_name,birth_date,gender,family_key,created_by,created_at) values (t,c,fam[1 + i % 12],giv[1 + (i * 5) % 14],(at - interval '48 days')::date,case when i % 2 = 0 then 'female' else 'male' end,'DEMO','demo',at);
    insert into imm_dose(tenant_id,dose_id,person_id,schedule_id,vaccine_code,dose_number,administered_at,facility_ref,source,evidence_ref,recorded_by,created_at) values (t,gen_random_uuid(),c,sch,'PENTA',1,at,f,'ADMINISTERED','demo:dose','demo',at);
    if i % 13 <> 0 and at + interval '29 days' < now() then
      insert into imm_dose(tenant_id,dose_id,person_id,schedule_id,vaccine_code,dose_number,administered_at,facility_ref,source,evidence_ref,recorded_by,created_at) values (t,gen_random_uuid(),c,sch,'PENTA',2,at + interval '29 days',f,'ADMINISTERED','demo:dose','demo',at + interval '29 days');
    end if;
  end loop;
  insert into pop_version(tenant_id,version_id,reference_year,kind,source,method,confidence_level,content_hash,line_count,created_by) values (t,v,extract(year from now())::int,'ESTIMATE','Invented demonstration estimate','Invented counts for the demonstration',95,repeat('d',64),24,'demo');
  for a in select * from (values ('SYN-DASH-R1',61200,1040),('SYN-DASH-R2',24600,335),('SYN-DASH-D1',38900,690),('SYN-DASH-D2',22300,350),('SYN-DASH-D3',24600,335)) as p(code,people,under5) loop
    insert into pop_line(tenant_id,version_id,area_code,age_band,sex,population,ci_lower,ci_upper) values (t,v,a.code,'all','all',a.people,a.people * 0.97,a.people * 1.03),(t,v,a.code,'0-4','all',a.under5,a.under5 * 0.95,a.under5 * 1.05);
    lines := lines + 2;
  end loop;
  insert into pop_version_geography(tenant_id,version_id,geography_version_id) values (t,v,'44444444-4444-4444-8444-444444444441');
  insert into pop_event(tenant_id,version_id,state,approval_ref,actor) values (t,v,'APPROVED','demo:approval','demo-checker');
end $$;

-- Work in progress: new case signals to classify, signals held for lack of a rule, late notifications answered, laboratory results, an outbreak and an emergency.
do $$
declare t uuid := '11111111-1111-4111-8111-111111111111'; i int; s uuid; n record; f uuid; mea uuid := gen_random_uuid(); men uuid := gen_random_uuid(); inc uuid; ev uuid; th uuid; em uuid := gen_random_uuid(); rq uuid := gen_random_uuid(); tk uuid; r uuid; at timestamptz; k int := 0; code text;
begin
  insert into case_policy(tenant_id,policy_id,code_system,code_version,disease_code,notify_within_hours,legal_basis,proposed_by,definition_version,criteria) values
    (t,mea,'ICD-10-WHO','2019','B05',24,'demo:basis','demo',1,'Invented rule for the demonstration'),(t,men,'ICD-10-WHO','2019','A39',24,'demo:basis','demo',1,'Invented rule for the demonstration');
  insert into case_policy_event(tenant_id,policy_id,state,actor,approval_ref) values (t,mea,'APPROVED','demo-checker','demo:approval'),(t,men,'APPROVED','demo-checker','demo:approval');
  -- Late notifications of earlier months were answered in the end; a few are still open.
  for n in select x.notification_id,x.created_at from notification x where x.tenant_id=t and x.recipient_ref='demo:health-authority' and x.deadline < now()
      and (select e.state from notification_event e where e.tenant_id=x.tenant_id and e.notification_id=x.notification_id order by e.seq desc limit 1)='DRAFT' order by x.created_at loop
    k := k + 1; continue when k % 6 = 0;
    insert into notification_event(tenant_id,notification_id,state,route,actor,occurred_at) values (t,n.notification_id,'SENT','FACILITY','demo',n.created_at + interval '6 hours');
    insert into notification_event(tenant_id,notification_id,state,receipt_ref,actor,occurred_at) values (t,n.notification_id,'ACKNOWLEDGED','demo:receipt-late','demo',n.created_at + case when k % 3 = 0 then interval '40 hours' else interval '14 hours' end);
  end loop;
  for i in 1..46 loop -- classified measles and meningitis across the year
    s := gen_random_uuid(); f := ('55555555-5555-4555-8555-55555555000' || (1 + i % 4))::uuid; at := now() - make_interval(days => 3 + i * 7, hours => i % 9); code := case when i % 3 = 0 then 'A39' else 'B05' end;
    insert into case_signal(tenant_id,signal_id,facility_id,evidence_ref,source_version,patient_link,code_system,code_version,condition_code,event_time,ingested_by,ingested_at) values (t,s,f,'demo:evidence-'||s,'1','link:demo-other-'||i,'ICD-10-WHO','2019',code,at,'demo',at + interval '3 hours');
    insert into case_signal_event(tenant_id,signal_id,state,classification,policy_id,actor,occurred_at) values (t,s,'CLASSIFIED',(array['SUSPECTED','PROBABLE','CONFIRMED'])[1 + i % 3],case when code='A39' then men else mea end,'demo',at + interval '4 hours');
  end loop;
  for i in 1..17 loop -- new today and yesterday: 13 to classify, 4 held because no approved rule covers them
    s := gen_random_uuid(); f := ('55555555-5555-4555-8555-55555555000' || (1 + i % 4))::uuid; at := now() - make_interval(hours => 2 + i * 2); code := case when i > 13 then 'A82' else (array['B50','A00','B05','A39'])[1 + i % 4] end;
    insert into case_signal(tenant_id,signal_id,facility_id,evidence_ref,source_version,patient_link,code_system,code_version,condition_code,event_time,ingested_by,ingested_at) values (t,s,f,'demo:evidence-'||s,'1','link:demo-new-'||i,'ICD-10-WHO','2019',code,at,'demo',at + interval '40 minutes');
    insert into case_signal_event(tenant_id,signal_id,state,reason_code,actor,occurred_at) values (t,s,case when i > 13 then 'QUARANTINED' else 'CANDIDATE' end,case when i > 13 then 'NO_APPROVED_POLICY' end,'demo',at + interval '40 minutes');
  end loop;
  for i in 1..60 loop
    r := gen_random_uuid(); at := now() - make_interval(days => i * 3, hours => 2);
    insert into lab_result(tenant_id,result_id,specimen_ref,test_code,system_uri,method_code,result_value,interpretation,result_kind,source_version,received_by,received_at,facility_id)
      values (t,r,'specimen:demo-' || i,(array['malaria-rdt','cholera-culture','measles-igm'])[1 + i % 3],'urn:demo:tests',(array['RDT','CULTURE','ELISA'])[1 + i % 3],case when i % 3 = 0 then 'detected' else 'not detected' end,case when i % 3 = 0 then 'POSITIVE' else 'NEGATIVE' end,'FINAL',1,'demo',at,('55555555-5555-4555-8555-55555555000' || (1 + i % 4))::uuid);
    if i > 5 then insert into lab_result_event(tenant_id,result_id,state,actor,occurred_at) values (t,r,'VERIFIED','labverifier.synthetic',at + interval '5 hours'); end if;
  end loop;
  for i in 1..3 loop
    th := gen_random_uuid(); ev := gen_random_uuid(); inc := gen_random_uuid(); code := (array['A00','B05','A39'])[i]; at := now() - make_interval(days => 4 * i, hours => 3);
    insert into od_threshold(tenant_id,threshold_id,condition_code,window_days,min_cases,min_completeness_percent,version_label,proposed_by) values (t,th,code,14,3,50,'demo-1','demo');
    insert into od_threshold_event(tenant_id,threshold_id,state,approval_ref,actor) values (t,th,'APPROVED','demo:approval','demo-checker');
    insert into od_evaluation(tenant_id,evaluation_id,threshold_id,as_of,window_start,case_count,completeness_percent,outcome,evaluated_by,created_at) values (t,ev,th,at::date,at::date - 13,6 + i * 2,88,'THRESHOLD_EXCEEDED','demo',at);
    insert into od_review(tenant_id,evaluation_id,decision,actor,occurred_at) values (t,ev,'INVESTIGATE','demo-checker',at + interval '2 hours');
    insert into ob_incident(tenant_id,incident_id,incident_ref,evaluation_id,condition_code,commander,opened_by,created_at) values (t,inc,'OB-2026-0' || i,ev,code,'commander.synthetic','demo',at + interval '3 hours');
    insert into ob_state(tenant_id,incident_id,state,actor,occurred_at) values (t,inc,'INVESTIGATING','demo',at + interval '3 hours');
    if i = 1 then insert into ob_state(tenant_id,incident_id,state,protocol_ref,actor,occurred_at) values (t,inc,'CONFIRMED','protocol:demo-cholera','demo',at + interval '20 hours');
      insert into ec_emergency(tenant_id,emergency_id,emergency_ref,title,incident_id,coordinator,created_at) values (t,em,'EM-2026-01','Cholera response, Baobab district (invented)',inc,'emcoord.synthetic',at + interval '22 hours');
      insert into ec_level_request(tenant_id,request_id,emergency_id,response_level,reason_code,requested_by,created_at) values (t,rq,em,'LEVEL_2','CASES_RISING','emcoord.synthetic',at + interval '23 hours');
      insert into ec_level_decision(tenant_id,request_id,decision,authority_ref,actor,occurred_at) values (t,rq,'DECLARED','demo:order','emauth.synthetic',at + interval '26 hours');
      insert into ec_action(tenant_id,action_id,emergency_id,title,action_owner,due_at,created_by) values (t,gen_random_uuid(),em,'Open a treatment point (invented)','emcoord.synthetic',now() + interval '1 day','emcoord.synthetic'),(t,gen_random_uuid(),em,'Test the water of three boreholes (invented)','emcoord.synthetic',now() - interval '5 hours','emcoord.synthetic');
    end if;
    for k in 1..4 loop
      tk := gen_random_uuid();
      insert into ob_task(tenant_id,task_id,incident_id,title,action_owner,due_at,created_by,created_at) values (t,tk,inc,(array['Verify the first cases','Complete the line list','Collect samples','Brief the community leaders'])[k],'district.synthetic',at + make_interval(days => k * 2),'commander.synthetic',at + interval '4 hours');
      if k < 3 then insert into ob_task_done(tenant_id,task_id,outcome_ref,actor,occurred_at) values (t,tk,'demo:done','district.synthetic',at + make_interval(days => k)); end if;
    end loop;
  end loop;
  for i in 1..9 loop
    insert into aefi_report(tenant_id,report_id,report_ref,patient_link,exposure,onset_time,event_code,seriousness,association,submitted_by,created_at) values (t,gen_random_uuid(),'AEFI-2026-' || lpad(i::text,3,'0'),'link:demo-aefi-' || i,'UNKNOWN',now() - make_interval(days => i * 5),(array['FEVER','RASH','SWELLING'])[1 + i % 3],case when i % 4 = 0 then 'SERIOUS' else 'NON_SERIOUS' end,'UNKNOWN_EXPOSURE','vsreporter.synthetic',now() - make_interval(days => i * 5 - 1));
  end loop;
end $$;

-- Forty invented people in each follow-up programme, with a definition in force. No name is stored: only invented links.
do $$
declare t uuid := '11111111-1111-4111-8111-111111111111'; pr text; pk uuid; pol uuid; wf uuid; i int; e uuid; r uuid; m uuid; f text; at timestamptz; c text; who text; mo uuid; ch uuid; ev uuid;
  fam text[] := array['Abena','Bello','Ekani','Fotso','Manga','Mbarga','Ndongo','Ngono','Tchoua','Nkeng']; giv text[] := array['Aline','Chantal','Emma','Hadja','Julie','Laure','Nadia','Sandrine'];
begin
  select policy_id into pol from case_policy where tenant_id=t and disease_code='A98' limit 1; select def_id into wf from wf_definition where tenant_id=t and workflow_key='pack-seed-flow' limit 1;
  foreach pr in array array['hiv','tuberculosis','ncd','maternal','child-health'] loop
    pk := gen_random_uuid();
    insert into pk_pack(tenant_id,pack_id,programme_ref,version_label,environment,case_policy_id,workflow_def_id,report_policy_ref,authored_by) values (t,pk,pr,'demo-1','SYNTHETIC',pol,wf,'report:demo','demo');
    insert into pk_pack_event(tenant_id,pack_id,state,actor) values (t,pk,'FIXTURES_PASSED','demo');
    insert into pk_pack_event(tenant_id,pack_id,state,approval_ref,actor) values (t,pk,'CLINICALLY_SIGNED','demo:approval','demo-clinician');
    insert into pk_pack_event(tenant_id,pack_id,state,approval_ref,actor) values (t,pk,'AUTHORITY_APPROVED','demo:approval','demo-checker');
    insert into pk_pack_event(tenant_id,pack_id,state,approval_ref,actor,effective_from) values (t,pk,'ACTIVE','demo:approval','demo-checker',current_date - 400);
    for i in 1..40 loop
      r := gen_random_uuid(); at := now() - make_interval(days => 20 + i * 7); f := 'facility:55555555-5555-4555-8555-55555555000' || (1 + i % 4);
      if pr in ('hiv','tuberculosis','ncd') then
        c := case pr when 'hiv' then 'B20' when 'tuberculosis' then 'A15' else (array['I10','E11'])[1 + i % 2] end; e := gen_random_uuid();
        insert into disease_episode(tenant_id,episode_id,patient_link,code_system,code_version,condition_code,opened_by,opened_at) values (t,e,'link:demo-' || pr || '-' || i,'ICD-10-WHO','2019',c,'demo',at);
        insert into episode_correction(tenant_id,episode_id,classification,reason_code,actor) values (t,e,'CONFIRMED','DEMONSTRATION','demo');
      end if;
      if pr = 'hiv' then
        insert into hiv_enrolment(tenant_id,record_id,episode_id,pack_id,enrolment_ref,created_by,created_at) values (t,r,e,pk,'HIV-' || lpad(i::text,4,'0'),'hivofficer.synthetic',at);
        insert into programme_record_facility(tenant_id,programme,record_id,facility_ref,actor) values (t,'hiv',r,f,'demo');
        m := gen_random_uuid(); insert into hiv_milestone(tenant_id,milestone_id,record_id,kind,source_evidence,result_code,occurred_on,actor,recorded_at) values (t,m,r,'TREATMENT_START','demo:evidence','STARTED',at + interval '1 day','hivofficer.synthetic',at + interval '1 day');
        insert into hiv_milestone_verification(tenant_id,milestone_id,decision,reason_code,actor) values (t,m,'VERIFIED','REVIEWED','hivclinician.synthetic');
        if i % 5 <> 0 then m := gen_random_uuid(); insert into hiv_milestone(tenant_id,milestone_id,record_id,kind,source_evidence,result_code,occurred_on,actor,recorded_at) values (t,m,r,'VIRAL_LOAD','demo:evidence',case when i % 6 = 0 then 'NOT_SUPPRESSED' else 'SUPPRESSED' end,at + interval '14 days','hivofficer.synthetic',at + interval '15 days');
          if i % 7 <> 0 then insert into hiv_milestone_verification(tenant_id,milestone_id,decision,reason_code,actor) values (t,m,'VERIFIED','REVIEWED','hivclinician.synthetic'); end if; end if;
        insert into hiv_follow_up(tenant_id,assignment_id,record_id,assignee,due_on,reason_code,actor) values (t,gen_random_uuid(),r,'hivclinician.synthetic',current_date + (i % 9) * 5 - 6,'ROUTINE','hivofficer.synthetic');
      elsif pr = 'tuberculosis' then
        insert into tb_enrolment(tenant_id,record_id,episode_id,pack_id,enrolment_ref,facility_ref,created_by,created_at) values (t,r,e,pk,'TB-' || lpad(i::text,4,'0'),f,'tbofficer.synthetic',at);
        foreach who in array array['DIAGNOSTIC_TEST','TREATMENT_START','OUTCOME'] loop
          continue when who = 'OUTCOME' and i < 18;
          m := gen_random_uuid(); insert into tb_milestone(tenant_id,milestone_id,record_id,kind,source_evidence,result_code,occurred_on,actor,recorded_at) values (t,m,r,who,'demo:evidence',case who when 'DIAGNOSTIC_TEST' then 'POSITIVE' when 'TREATMENT_START' then 'STARTED' else case when i % 8 = 0 then 'LOST_TO_FOLLOW_UP' else 'CURED' end end,at + case who when 'OUTCOME' then interval '15 days' else interval '1 day' end,'tbofficer.synthetic',at + interval '16 days');
          if i % 9 <> 0 then insert into tb_milestone_verification(tenant_id,milestone_id,decision,reason_code,actor) values (t,m,'VERIFIED','REVIEWED','tbclinician.synthetic'); end if;
        end loop;
        if i < 18 then insert into tb_follow_up(tenant_id,assignment_id,record_id,assignee,due_on,reason_code,actor) values (t,gen_random_uuid(),r,'tbclinician.synthetic',current_date + (i % 7) * 4 - 5,'ROUTINE','tbofficer.synthetic'); end if;
      elsif pr = 'ncd' then
        insert into ncd_enrolment(tenant_id,record_id,episode_id,pack_id,enrolment_ref,care_plan_ref,created_by,created_at) values (t,r,e,pk,'NCD-' || lpad(i::text,4,'0'),'plan:demo-1','ncdclinician.synthetic',at);
        insert into programme_record_facility(tenant_id,programme,record_id,facility_ref,actor) values (t,'ncd',r,f,'demo');
        foreach who in array array['MONITORING_VISIT',case when i % 2 = 0 then 'BLOOD_PRESSURE_CONTROL' else 'GLYCAEMIC_CONTROL' end] loop
          m := gen_random_uuid(); insert into ncd_monitoring(tenant_id,monitoring_id,record_id,kind,source_evidence,result_code,occurred_on,actor,recorded_at) values (t,m,r,who,'demo:evidence',case when who = 'MONITORING_VISIT' then case when i % 8 = 0 then 'MISSED' else 'ATTENDED' end when i % 3 = 0 then 'NOT_CONTROLLED' else 'CONTROLLED' end,at + interval '14 days','ncdofficer.synthetic',at + interval '15 days');
          if i % 9 <> 0 then insert into ncd_monitoring_review(tenant_id,monitoring_id,decision,reason_code,actor) values (t,m,'VERIFIED','REVIEWED','ncdclinician.synthetic'); end if;
        end loop;
        insert into ncd_follow_up(tenant_id,assignment_id,record_id,assignee,due_on,reason_code,actor) values (t,gen_random_uuid(),r,'ncdclinician.synthetic',current_date + (i % 9) * 6 - 6,'ROUTINE','ncdofficer.synthetic');
      elsif pr = 'maternal' then
        mo := gen_random_uuid(); e := gen_random_uuid();
        insert into mn_person(tenant_id,person_id,family_name,given_name,birth_date,gender,family_key,created_by,created_at) values (t,mo,fam[1 + i % 10],giv[1 + i % 8],current_date - 365 * (20 + i % 16) - i,'female','DEMO','midwife.synthetic',at);
        insert into mn_episode(tenant_id,episode_id,mother_id,pack_id,episode_ref,expected_delivery,expected_delivery_basis,proposed_by,created_at,facility_ref) values (t,e,mo,pk,'MN-' || lpad(i::text,4,'0'),(at + interval '160 days')::date,'ULTRASOUND','midwife.synthetic',at,substr(f,10)::uuid);
        if i % 8 <> 0 then insert into mn_episode_event(tenant_id,episode_id,state,reason_code,actor,occurred_at) values (t,e,'APPROVED','REVIEWED','maternal.synthetic',at + interval '1 day');
          foreach who in array array['ANC_VISIT','DELIVERY','POSTNATAL_MOTHER'] loop
            continue when who <> 'ANC_VISIT' and i < 24;
            ev := gen_random_uuid(); insert into mn_service_event(tenant_id,event_id,episode_id,service_code,visit_ref,outcome,event_time,actor,recorded_at) values (t,ev,e,who,'visit:demo-' || i || '-' || lower(who),case who when 'ANC_VISIT' then 'ATTENDED' when 'DELIVERY' then 'LIVE_BIRTH' else 'SEEN' end,at + case who when 'ANC_VISIT' then interval '8 days' when 'DELIVERY' then interval '150 days' else interval '156 days' end,'midwife.synthetic',at + interval '157 days');
            if i % 6 <> 0 then insert into mn_service_verification(tenant_id,event_id,decision,reason_code,actor) values (t,ev,'VERIFIED','REVIEWED','maternal.synthetic'); end if;
          end loop;
          if i % 10 = 0 then insert into mn_referral(tenant_id,referral_id,episode_id,reason_code,destination_ref,actor) values (t,gen_random_uuid(),e,'HIGH_BLOOD_PRESSURE','facility:55555555-5555-4555-8555-555555550003','midwife.synthetic'); end if;
        end if;
      else
        ch := gen_random_uuid();
        insert into ch_child(tenant_id,child_id,family_name,given_name,birth_date,gender,family_key,area_code,created_by,created_at) values (t,ch,fam[1 + i % 10],giv[1 + i % 8],current_date - (180 + i * 30),case when i % 2 = 0 then 'female' else 'male' end,'DEMO','SYN-DASH-D' || (1 + i % 3),'chofficer.synthetic',at);
        m := gen_random_uuid(); insert into ch_measurement(tenant_id,measurement_id,child_id,measurement_code,measurement,unit,measurement_method,source_evidence,measured_on,age_at_event_months,actor) values (t,m,ch,'WEIGHT',6 + i * 0.25,'kg','SCALE','demo:evidence',current_date - i,(180 + i * 29) / 30,'chw.synthetic');
        if i % 5 <> 0 then insert into ch_measurement_verification(tenant_id,measurement_id,decision,reason_code,actor) values (t,m,'VERIFIED','REVIEWED','chclinician.synthetic'); end if;
      end if;
    end loop;
  end loop;
end $$;

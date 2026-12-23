-- Twelve months of invented activity for the demonstration only, on top of dev/seed/synthetic-tenant.sql. No real place, person or event.
\set ON_ERROR_STOP on
do $$
declare t uuid := '11111111-1111-4111-8111-111111111111'; pol uuid := gen_random_uuid(); chol uuid := gen_random_uuid(); def uuid := gen_random_uuid(); sch uuid := gen_random_uuid(); child uuid := gen_random_uuid();
  f uuid; s uuid; e uuid; r uuid; n uuid; d uuid; at timestamptz; cases int; m int; i int; k int; season int[] := array[3,3,4,6,8,9,8,6,5,4,3,3];
begin
  insert into case_policy(tenant_id,policy_id,code_system,code_version,disease_code,notify_within_hours,legal_basis,proposed_by,definition_version,criteria) values
    (t,pol,'ICD-10-WHO','2019','B50',48,'demo:basis','demo',1,'Invented rule for the demonstration'), (t,chol,'ICD-10-WHO','2019','A00',24,'demo:basis','demo',1,'Invented rule for the demonstration');
  insert into case_policy_event(tenant_id,policy_id,state,actor,approval_ref) values (t,pol,'APPROVED','demo','demo:approval'), (t,chol,'APPROVED','demo','demo:approval');
  insert into malaria_definition(tenant_id,definition_id,policy_id,proposed_by) values (t,def,pol,'demo');
  insert into malaria_definition_event(tenant_id,definition_id,state,actor,approval_ref) values (t,def,'APPROVED','demo','demo:approval');
  insert into imm_schedule(tenant_id,schedule_id,name,version_label,proposed_by) values (t,sch,'Invented demonstration schedule','demo-1','demo');
  insert into imm_schedule_dose(tenant_id,schedule_id,vaccine_code,dose_number,min_age_days,min_interval_days,due_days,overdue_grace_days) values (t,sch,'PENTA',1,42,null,42,28),(t,sch,'PENTA',2,70,28,70,28),
    (t,sch,'YF',1,270,null,36500,365),(t,sch,'OCV',1,365,null,36500,365); -- never counted as overdue here: they only carry the certificates below
  insert into imm_schedule_event(tenant_id,schedule_id,state,actor,approval_ref) values (t,sch,'APPROVED','demo','demo:approval');
  for m in 0..11 loop
    for i in 1..4 loop
      f := ('55555555-5555-4555-8555-55555555000' || i)::uuid;
      cases := season[1 + (extract(month from now() - make_interval(months => m))::int - 1)] + (i * 3 + m) % 3 - case when i = 4 then 3 else 0 end;
      for k in 1..greatest(cases, 0) loop
        at := least(date_trunc('month', now() - make_interval(months => m)) + make_interval(days => (k * 5 + i) % 27, hours => 9), now() - interval '2 hours');
        s := gen_random_uuid(); e := gen_random_uuid(); r := gen_random_uuid();
        insert into case_signal(tenant_id,signal_id,facility_id,evidence_ref,source_version,patient_link,code_system,code_version,condition_code,event_time,ingested_by,ingested_at) values (t,s,f,'demo:evidence-'||s,'1','link:demo-'||s,'ICD-10-WHO','2019','B50',at,'demo',at + interval '1 hour');
        insert into case_signal_event(tenant_id,signal_id,state,classification,policy_id,actor,occurred_at) values (t,s,'CLASSIFIED','CONFIRMED',pol,'demo',at + interval '1 hour');
        insert into disease_episode(tenant_id,episode_id,patient_link,code_system,code_version,condition_code,opened_by,opened_at) values (t,e,'link:demo-'||s,'ICD-10-WHO','2019','B50','demo',at);
        insert into episode_signal_link(tenant_id,episode_id,signal_id,action,actor) values (t,e,s,'LINKED','demo');
        insert into malaria_record(tenant_id,record_id,episode_id,definition_id,created_by,created_at) values (t,r,e,def,'demo',at);
        insert into malaria_evidence(tenant_id,evidence_id,record_id,kind,evidence_ref,result_code,occurred_on,actor,recorded_at) values (t,gen_random_uuid(),r,'TEST','demo:test',case when k % 5 = 0 then 'NEGATIVE' else 'POSITIVE' end,at,'demo',at);
        if m > 0 then insert into malaria_evidence(tenant_id,evidence_id,record_id,kind,evidence_ref,result_code,occurred_on,actor,recorded_at) values (t,gen_random_uuid(),r,'OUTCOME','demo:outcome',case when k = 7 then 'DIED' else 'RECOVERED' end,at + interval '6 days','demo',at + interval '6 days'); end if;
      end loop;
      for k in 1..(1 + (m + i) % 4) loop -- suspected cholera, each with its notification to the authority
        at := least(date_trunc('month', now() - make_interval(months => m)) + make_interval(days => (k * 7 + i) % 27, hours => 11), now() - interval '3 hours');
        s := gen_random_uuid(); n := gen_random_uuid();
        insert into case_signal(tenant_id,signal_id,facility_id,evidence_ref,source_version,patient_link,code_system,code_version,condition_code,event_time,ingested_by,ingested_at) values (t,s,f,'demo:evidence-'||s,'1','link:demo-'||s,'ICD-10-WHO','2019','A00',at,'demo',at + interval '2 hours');
        insert into case_signal_event(tenant_id,signal_id,state,classification,policy_id,actor,occurred_at) values (t,s,'CLASSIFIED','SUSPECTED',chol,'demo',at + interval '2 hours');
        insert into notification(tenant_id,notification_id,signal_id,recipient_ref,legal_basis,deadline,created_by,created_at) values (t,n,s,'demo:health-authority','demo:basis',at + interval '24 hours','demo',at + interval '2 hours');
        insert into notification_event(tenant_id,notification_id,state,actor,occurred_at) values (t,n,'DRAFT','demo',at + interval '2 hours');
        if k <> 3 and m > 0 then
          insert into notification_event(tenant_id,notification_id,state,route,actor,occurred_at) values (t,n,'SENT','FACILITY','demo',at + interval '5 hours');
          insert into notification_event(tenant_id,notification_id,state,receipt_ref,actor,occurred_at) values (t,n,'ACKNOWLEDGED','demo:receipt-'||k,'demo',at + interval '9 hours');
        end if;
      end loop;
    end loop;
  end loop;
  for i in 1..60 loop -- invented children, two doses each
    child := gen_random_uuid(); f := ('55555555-5555-4555-8555-55555555000' || (1 + i % 4))::uuid; at := now() - make_interval(days => 20 + (i * 53) % 330);
    insert into imm_person(tenant_id,person_id,family_name,given_name,birth_date,gender,family_key,created_by,created_at) values (t,child,'Demo'||chr(65 + i % 26)||chr(65 + i / 26),'Child'||i,(at - interval '50 days')::date,'unknown','DEMO','demo',at);
    for k in 1..2 loop
      if at + make_interval(days => 30 * (k - 1)) < now() then
        insert into imm_dose(tenant_id,dose_id,person_id,schedule_id,vaccine_code,dose_number,administered_at,facility_ref,source,evidence_ref,recorded_by,created_at) values (t,gen_random_uuid(),child,sch,'PENTA',k,at + make_interval(days => 30 * (k - 1)),'facility:'||f,'ADMINISTERED','demo:dose','demo',at + make_interval(days => 30 * (k - 1)));
      end if;
    end loop;
  end loop;
  -- Vaccination certificates: two approved rules and six invented adults whose dose can have a certificate. The last one was vaccinated three days ago: not valid yet.
  insert into cert_rule(tenant_id,rule_id,disease_code,vaccine_code,doses_required,valid_after_days,valid_days,international,basis_ref,proposed_by) values
    (t,'66666666-6666-4666-8666-666666660001','YELLOW_FEVER','YF',1,10,null,true,'who:ihr-annex-7','demo'), (t,'66666666-6666-4666-8666-666666660002','CHOLERA','OCV',1,7,730,false,'demo:invented-rule','demo');
  insert into cert_rule_product(tenant_id,rule_id,product_id,product_name,manufacturer) values
    (t,'66666666-6666-4666-8666-666666660001','YellowFeverProduct223330a7c15da86b21cc363f591de002','Stabilized Yellow Fever Vaccine','Institut Pasteur de Dakar'),
    (t,'66666666-6666-4666-8666-666666660002','demo-cholera-vaccine','Demonstration cholera vaccine','Invented manufacturer');
  insert into cert_rule_event(tenant_id,rule_id,state,approval_ref,actor) values (t,'66666666-6666-4666-8666-666666660001','APPROVED','demo:approval','demo-checker'), (t,'66666666-6666-4666-8666-666666660002','APPROVED','demo:approval','demo-checker');
  for i in 1..6 loop
    child := ('66666666-6666-4666-8666-66666666100' || i)::uuid; f := ('55555555-5555-4555-8555-55555555000' || (1 + i % 4))::uuid; at := now() - case when i = 6 then interval '3 days' else make_interval(days => 20 + i * 25) end;
    insert into imm_person(tenant_id,person_id,family_name,given_name,birth_date,gender,family_key,created_by,created_at) values
      (t,child,'Exemple',(array['Amina','Paul','Grace','Jean','Esther','Samuel'])[i],date '1980-03-14' + i * 900,(array['female','male'])[2 - i % 2],'EXEMPLE','demo',at);
    insert into imm_dose(tenant_id,dose_id,person_id,schedule_id,vaccine_code,dose_number,administered_at,batch_ref,facility_ref,source,evidence_ref,recorded_by,created_at) values
      (t,('66666666-6666-4666-8666-66666666200' || i)::uuid,child,sch,case when i = 5 then 'OCV' else 'YF' end,1,at,'DEMO-LOT-' || i,'facility:' || f,'ADMINISTERED','demo:dose','demo',at);
    for k in 1..2 loop -- their childhood doses, so that no adult appears as an unvaccinated child
      insert into imm_dose(tenant_id,dose_id,person_id,schedule_id,vaccine_code,dose_number,administered_at,facility_ref,source,evidence_ref,recorded_by,created_at) values
        (t,gen_random_uuid(),child,sch,'PENTA',k,date '1980-03-14' + i * 900 + 40 + k * 30,'facility:' || f,'SOURCE_EVIDENCE','demo:childhood-card','demo',at);
    end loop;
  end loop;
  -- Citizen app: Amina is already linked, with two children; Paul (the second adult) needs a code from a health centre. Centres, one conversation, one concern and one notice.
  s := '66666666-6666-4666-8666-666666661001'; -- Amina
  insert into mh_code(tenant_id,code_id,person_id,code_hash,expires_at,issued_by) values (t,'66666666-6666-4666-8666-666666664001',s,repeat('0',64),now(),'demo');
  insert into mh_account(tenant_id,account_id,subject,person_id,code_id) values (t,'66666666-6666-4666-8666-666666664002','amina.citizen',s,'66666666-6666-4666-8666-666666664001');
  for i in 1..2 loop
    child := ('66666666-6666-4666-8666-66666666300' || i)::uuid; at := now() - case when i = 1 then interval '130 days' else interval '3 years' end;
    insert into imm_person(tenant_id,person_id,family_name,given_name,birth_date,gender,family_key,created_by,created_at) values (t,child,'Exemple',(array['Junior','Grace'])[i],at::date,(array['male','female'])[i],'EXEMPLE','demo',at);
    insert into mh_family(tenant_id,guardian_id,child_id,state,evidence_ref,actor) values (t,s,child,'LINKED','demo:birth-act','demo');
    for k in 1..i loop -- Junior still needs the second dose, Grace has both
      insert into imm_dose(tenant_id,dose_id,person_id,schedule_id,vaccine_code,dose_number,administered_at,batch_ref,facility_ref,source,evidence_ref,recorded_by,created_at) values (t,gen_random_uuid(),child,sch,'PENTA',k,least(at + make_interval(days => 12 + 30 * k),now() - interval '2 days'),'DEMO-LOT-P','facility:55555555-5555-4555-8555-555555550001','ADMINISTERED','demo:dose','demo',at);
    end loop;
  end loop;
  insert into mh_preference(tenant_id,account_id,region_code,due,notices,answers) values (t,'66666666-6666-4666-8666-666666664002','SYN-DASH-R1',true,true,true);
  for i in 1..4 loop
    insert into mh_centre(tenant_id,facility_id,name,place,days,opens,closes,vaccines,listed,actor) values (t,('55555555-5555-4555-8555-55555555000' || i)::uuid,(array['Baobab North Health Centre','Baobab South Health Centre','Riverside Health Centre','Harbour District Hospital'])[i],(array['Baobab district','Baobab district','Riverside district','Harbour district'])[i],(array['MON,THU','TUE','MON,WED,FRI','SAT'])[i],'08:00','13:00',(array['YF,PENTA','PENTA','YF,PENTA,OCV','PENTA'])[i],true,'demo');
  end loop;
  insert into mh_thread(tenant_id,thread_id,account_id,about,facility_id,topic,created_at) values (t,'66666666-6666-4666-8666-666666664003','66666666-6666-4666-8666-666666664002','CENTRE','55555555-5555-4555-8555-555555550001','VACCINE_CHILD',now() - interval '1 day');
  insert into mh_message(tenant_id,message_id,thread_id,from_staff,author,body,created_at) values (t,gen_random_uuid(),'66666666-6666-4666-8666-666666664003',false,'amina.citizen','Junior lost his vaccination card. Can he still have dose 2?',now() - interval '1 day');
  insert into mh_message(tenant_id,message_id,thread_id,from_staff,author,body,created_at) values (t,gen_random_uuid(),'66666666-6666-4666-8666-666666664003',true,'demo','Yes. His first dose is in the register. Bring him on Monday or Thursday.',now() - interval '20 hours');
  insert into mh_concern(tenant_id,concern_id,account_id,kind,region_code,place,since,how_many,details,created_at) values (t,'66666666-6666-4666-8666-666666664004','66666666-6666-4666-8666-666666664002','PEOPLE_SICK','SYN-DASH-R1','Near the well, demonstration quarter',current_date - 3,'5_TO_10','Vomiting and diarrhoea in three houses.',now() - interval '2 days');
  insert into mh_thread(tenant_id,thread_id,account_id,about,topic,created_at) values (t,'66666666-6666-4666-8666-666666664004','66666666-6666-4666-8666-666666664002','CONCERN','PEOPLE_SICK',now() - interval '2 days');
  insert into mh_notice(tenant_id,notice_id,title_en,title_fr,body_en,body_fr,region_code,valid_until,proposed_by) values (t,'66666666-6666-4666-8666-666666664005','Cholera: what to do','Choléra : que faire',E'Specimen notice for the demonstration.\n\nDrink boiled or treated water.\nWash your hands with soap.\nSevere diarrhoea: go to a hospital now.',E'Avis d’exemple pour la démonstration.\n\nBuvez de l’eau bouillie ou traitée.\nLavez-vous les mains au savon.\nDiarrhée grave : allez tout de suite à l’hôpital.',null,current_date + 300,'demo');
  insert into mh_notice_event(tenant_id,notice_id,state,actor,approval_ref) values (t,'66666666-6666-4666-8666-666666664005','APPROVED','demo-checker','demo:approval');
  -- Health advice: invented specimens, labelled as such in the app. A real installation shows nothing until its own text is approved.
  with texts(code,name_en,name_fr,tips_en,tips_fr) as (values
    ('B50','Malaria','Paludisme',E'Sleep under a treated net\nEmpty standing water around the house\nFever? Get tested the same day',E'Dormez sous une moustiquaire imprégnée\nVidez les eaux stagnantes autour de la maison\nDe la fièvre ? Faites un test le jour même'),
    ('A00','Cholera','Choléra',E'Drink boiled or treated water\nWash your hands with soap\nSevere diarrhoea: go to a hospital now',E'Buvez de l’eau bouillie ou traitée\nLavez-vous les mains au savon\nDiarrhée grave : allez tout de suite à l’hôpital'),
    ('B05','Measles','Rougeole',E'Check that your children are vaccinated\nFever with a rash: go to a health centre',E'Vérifiez que vos enfants sont vaccinés\nFièvre et boutons : allez dans un centre de santé'),
    ('A39','Meningitis','Méningite',E'Fever with a stiff neck: go to a hospital now\nAsk your health centre about the vaccine',E'Fièvre et nuque raide : allez tout de suite à l’hôpital\nDemandez le vaccin à votre centre de santé'),
    ('A98','Viral haemorrhagic fever','Fièvre hémorragique virale',E'Do not touch the body or fluids of a sick or dead person\nFever after contact with a sick person: tell a health centre at once',E'Ne touchez pas le corps ni les liquides d’une personne malade ou décédée\nFièvre après un contact avec un malade : prévenez tout de suite un centre de santé'),
    ('A95','Yellow fever','Fièvre jaune',E'One vaccine protects you for life\nProtect yourself from mosquito bites',E'Un seul vaccin protège à vie\nProtégez-vous des piqûres de moustiques')), added as (
    insert into mh_health_text(tenant_id,text_id,kind,code,name_en,name_fr,tips_en,tips_fr,specimen,proposed_by) select t,gen_random_uuid(),'DISEASE',code,name_en,name_fr,tips_en,tips_fr,true,'demo' from texts returning text_id)
  insert into mh_health_text_event(tenant_id,text_id,state,actor,approval_ref) select t,text_id,'APPROVED','demo-checker','demo:approval' from added;
  -- Early warning across people, animals and the environment: two alerts the system would have raised itself. Everything here is invented.
  s := gen_random_uuid(); n := gen_random_uuid(); d := gen_random_uuid(); r := gen_random_uuid(); at := now() - interval '4 days';
  insert into oh_signal(tenant_id,signal_id,signal_ref,sector,source_ref,signal_type,geography_version_id,area_code,area_level,observed_at,confidence,evidence_ref,captured_by,created_at)
    select t,x.id,x.ref,x.sector,'demo:field-post',x.kind,u.version_id,u.code,u.level,at + x.later,'MEDIUM','demo:field-report','demo',at + x.later from geography_unit u join (values
      (s,'DEMO-ANIMAL-1','ANIMAL','LIVESTOCK_DIE_OFF',interval '0'),(n,'DEMO-HUMAN-1','HUMAN','UNUSUAL_ILLNESS',interval '1 day'),(d,'DEMO-WATER-1','ENVIRONMENT','WATER_CONTAMINATION',interval '1 day'),
      (gen_random_uuid(),'DEMO-PLANT-1','PLANT','CROP_DISEASE',interval '2 days')) as x(id,ref,sector,kind,later) on true where u.tenant_id=t and u.code='SYN-DASH-D1';
  insert into oh_validation(tenant_id,signal_id,decision,confidence,reason_code,actor) select t,o.signal_id,'VALIDATED','MEDIUM','FIELD_VERIFIED','demo-checker' from oh_signal o where o.tenant_id=t and o.signal_ref in ('DEMO-ANIMAL-1','DEMO-HUMAN-1','DEMO-WATER-1');
  insert into oh_alert_rule(tenant_id,rule_id,sector,signal_type,code_system,code_version,condition_code,window_days,min_cases,basis_ref,proposed_by) values (t,r,'ENVIRONMENT','WATER_CONTAMINATION','ICD-10-WHO','2019','A00',30,1,'demo:invented-rule','demo');
  insert into oh_alert_rule_event(tenant_id,rule_id,state,approval_ref,actor) values (t,r,'APPROVED','demo:approval','demo-checker');
  insert into oh_alert(tenant_id,alert_id,kind,signal_id,human_signal_id,district_code,district_name,window_days) values (t,gen_random_uuid(),'SIGNALS',s,n,'SYN-DASH-D1','Dashboard demo district one',14);
  insert into oh_alert(tenant_id,alert_id,kind,signal_id,rule_id,human_cases,district_code,district_name,window_days) values (t,gen_random_uuid(),'CASES',d,r,6,'SYN-DASH-D1','Dashboard demo district one',30);
end $$;

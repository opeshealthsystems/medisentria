-- Invented examples for the health programme and community pages: one or more of every state a person can meet, so that each list, chart and next step has something to show.
-- Loaded after demo-boards.sql. Small on purpose (volume comes from elsewhere). No real place, person or event.
\set ON_ERROR_STOP on

-- Vaccination campaigns: two closed rounds, one running, one waiting for its target population.
do $$
declare t uuid := '11111111-1111-4111-8111-111111111111'; c uuid; a uuid; g uuid; i int; k int; d int; st date; issued int; given int; lost int; back int; closed boolean;
  names text[] := array['Measles and rubella, first round (invented)','Measles and rubella, second round (invented)','Oral polio, coastal districts (invented)','Yellow fever catch-up (invented)'];
  vac text[] := array['MR','MR','OPV','YF']; rounds text[] := array['MR-ROUND-1','MR-ROUND-2','POLIO-ROUND-1','YF-CATCH-UP'];
  sites text[] := array['site:market-square','site:central-school','site:harbour-gate','site:river-crossing','site:bus-station'];
begin
  for i in 1..4 loop
    c := gen_random_uuid(); st := current_date - (array[190,96,6,-12])[i]; closed := i <= 2;
    insert into cp_campaign(tenant_id,campaign_id,campaign_ref,name,vaccine_code,schedule_version,round_label,starts_on,ends_on,planner,created_at) values (t,c,'VAC-2026-0' || i,names[i],vac[i],'demo-1',rounds[i],st,st + 9,'samuel.ondoa',now() - make_interval(days => 210 - i * 40));
    for k in 1..(case when i = 4 then 1 else 2 end) loop
      g := gen_random_uuid();
      insert into cp_target(tenant_id,target_id,campaign_id,area_ref,target_size,source_ref,proposed_by) values (t,g,c,(array['area:baobab-district','area:harbour-district'])[k],(array[4800,4650,5200,2600])[i] - k * 250,'demo:population-2026','samuel.ondoa');
      if i < 4 then insert into cp_target_decision(tenant_id,target_id,decision,approval_ref,actor) values (t,g,'APPROVED','demo:approval','fatima.oumarou'); end if;
    end loop;
    continue when i = 4;
    for k in 1..5 loop
      a := gen_random_uuid(); issued := (array[1600,1500,1900])[i] + k * 40;
      insert into cp_assignment(tenant_id,assignment_id,campaign_id,site_ref,team_ref,site_lead,lot_ref,doses_issued,assigned_by) values (t,a,c,sites[k],'team:' || (array['north','south','east','west','river'])[k],'fatima.oumarou',vac[i] || '-26' || i || k,issued,'samuel.ondoa');
      for d in 1..(case when i = 3 then 3 else 5 end) loop
        given := issued * (case when i = 3 then 14 else 17 end + (k * d) % 3) / 100; lost := 4 + (k + d) % 7; back := case when closed and d = 5 then 20 else 0 end;
        insert into cp_evidence(tenant_id,evidence_id,assignment_id,day,administered,wasted,returned,evidence_ref,recorded_by) values (t,gen_random_uuid(),a,st + d,given,lost,back,'tally:' || rounds[i] || '-' || k || '-' || d,'fatima.oumarou');
      end loop;
      if closed then
        insert into cp_reconciliation(tenant_id,assignment_id,written_off,reason_code,actor)
          select t,a,greatest(0,issued - sum(administered + wasted + returned)::int),'BROKEN_VIALS','samuel.ondoa' from cp_evidence where tenant_id=t and assignment_id=a;
      end if;
    end loop;
    if closed then insert into cp_closure(tenant_id,campaign_id,review_ref,actor) values (t,c,'review:round-' || i,'andre.nguema'); end if;
  end loop;
end $$;

-- Prevention campaigns: bed nets given out and closed, spraying under way, school deworming ready to start, one plan to decide and one refused.
do $$
declare t uuid := '11111111-1111-4111-8111-111111111111'; pv uuid; c uuid; a uuid; i int; k int; d int; q int; st date; people bigint; area text;
  codes text[] := array['BED_NET','INDOOR_SPRAYING','DEWORMING','SEASONAL_TABLETS','WATER_TABLETS'];
  names text[] := array['Bed nets for every household (invented)','Indoor spraying before the rains (invented)','School deworming week (invented)','Seasonal malaria tablets (invented)','Water treatment tablets (invented)'];
begin
  select version_id into pv from pop_version where tenant_id=t and source='Invented demonstration estimate' limit 1;
  for i in 1..5 loop
    c := gen_random_uuid(); area := 'SYN-DASH-D' || (1 + i % 3); st := current_date - (array[150,12,1,-20,40])[i];
    select population into people from pop_line where tenant_id=t and version_id=pv and area_code=area and age_band='all' and sex='all';
    insert into pc_campaign(tenant_id,campaign_id,campaign_ref,name,intervention_code,round_ref,area_code,age_band,sex,population_year,starts_on,ends_on,planned_by,created_at)
      values (t,c,'PREV-2026-0' || i,names[i],codes[i],(array['NETS-2026','SPRAY-2026','SCHOOL-2026','TABLETS-2026','WATER-2026'])[i],area,'all','all',extract(year from now())::int,st,st + 14,'pcmanager.synthetic',now() - make_interval(days => 170 - i * 20));
    if i <= 3 then insert into pc_approval(tenant_id,campaign_id,decision,denominator_version_id,denominator,approval_ref,actor) values (t,c,'APPROVED',pv,people,'demo:approval','pcmanager2.synthetic');
    elsif i = 5 then insert into pc_approval(tenant_id,campaign_id,decision,approval_ref,actor) values (t,c,'REJECTED','demo:no-stock','pcmanager2.synthetic'); end if;
    continue when i > 2;
    for k in 1..4 loop
      a := gen_random_uuid(); q := (people / 5)::int + k * 60;
      insert into pc_allocation(tenant_id,allocation_id,campaign_id,site_ref,lot_ref,supervisor,quantity,allocated_by) values (t,a,c,'facility:55555555-5555-4555-8555-55555555000' || k,codes[i] || '-' || k,'joseph.mbarga',q,'pcmanager.synthetic');
      for d in 1..(case when i = 1 then 4 else 2 end) loop
        insert into pc_delivery(tenant_id,delivery_id,campaign_id,allocation_id,delivery_ref,evidence_kind,persons_reached,quantity,day,recorded_by) values (t,gen_random_uuid(),c,a,'tally:' || i || '-' || k || '-' || d,'AGGREGATE',q * (19 + (k + d) % 5) / 100,q * (19 + (k + d) % 5) / 100,st + d,'joseph.mbarga');
      end loop;
      if i = 1 then insert into pc_reconciliation(tenant_id,allocation_id,unused_returned,written_off,reason_code,actor)
        select t,a,(q - sum(quantity)::int) - 6,6,'DAMAGED','pcmanager2.synthetic' from pc_delivery where tenant_id=t and allocation_id=a; end if;
    end loop;
    if i = 1 then insert into pc_closure(tenant_id,campaign_id,review_ref,actor) values (t,c,'review:nets-2026','pcmanager2.synthetic'); end if;
  end loop;
end $$;

-- Neglected tropical diseases: three programmes in force with treatment rounds, confirmed cases and entries to check, and a fourth package waiting to be activated.
do $$
declare t uuid := '11111111-1111-4111-8111-111111111111'; codes text[] := array['B73','B65','A71','B74']; refs text[] := array['river-blindness','bilharzia','trachoma','filariasis']; i int; k int; j int; pol uuid; pk uuid; pr uuid; co uuid; e uuid; ev uuid; wf uuid; n int; yr int := extract(year from now())::int;
begin
  select def_id into wf from wf_definition where tenant_id=t and workflow_key='pack-seed-flow' limit 1;
  for i in 1..4 loop
    pol := gen_random_uuid(); pk := gen_random_uuid(); pr := gen_random_uuid();
    insert into case_policy(tenant_id,policy_id,code_system,code_version,disease_code,notify_within_hours,legal_basis,proposed_by,definition_version,criteria) values (t,pol,'ICD-10-WHO','2019',codes[i],168,'demo:basis','demo',1,'Invented rule for the demonstration');
    insert into case_policy_event(tenant_id,policy_id,state,actor,approval_ref) values (t,pol,'APPROVED','demo-checker','demo:approval');
    insert into pk_pack(tenant_id,pack_id,programme_ref,version_label,environment,case_policy_id,workflow_def_id,report_policy_ref,authored_by) values (t,pk,refs[i],'demo-1','SYNTHETIC',pol,wf,'report:demo','demo');
    insert into pk_pack_event(tenant_id,pack_id,state,actor) values (t,pk,'FIXTURES_PASSED','demo');
    insert into pk_pack_event(tenant_id,pack_id,state,approval_ref,actor) values (t,pk,'CLINICALLY_SIGNED','demo:approval','demo-clinician');
    insert into pk_pack_event(tenant_id,pack_id,state,approval_ref,actor) values (t,pk,'AUTHORITY_APPROVED','demo:approval','demo-checker');
    insert into pk_pack_event(tenant_id,pack_id,state,approval_ref,actor,effective_from) values (t,pk,'ACTIVE','demo:approval','demo-checker',current_date - 200);
    continue when i = 4;
    insert into ntd_programme(tenant_id,programme_id,pack_id,indicator_version,activated_by,created_at) values (t,pr,pk,'treatment-2026','ntdofficer.synthetic',now() - make_interval(days => 180 - i * 10));
    for k in 1..3 loop -- one treatment round for each district
      co := gen_random_uuid();
      insert into ntd_cohort(tenant_id,cohort_id,programme_id,kind,cohort_ref,area_code,age_band,sex,reference_year,registered_by) values (t,co,pr,'INTERVENTION',initcap(replace(refs[i],'-',' ')) || ' round, district ' || k,'SYN-DASH-D' || k,'all','all',yr,'ntdofficer.synthetic');
      insert into programme_record_facility(tenant_id,programme,record_id,facility_ref,actor) values (t,'ntd',co,'facility:55555555-5555-4555-8555-55555555000' || (k + (k = 3)::int),'demo');
      select population into n from pop_line l join pop_version v on v.tenant_id=l.tenant_id and v.version_id=l.version_id where l.tenant_id=t and v.source='Invented demonstration estimate' and l.area_code='SYN-DASH-D' || k and l.age_band='all' and l.sex='all';
      for j in 1..6 loop
        ev := gen_random_uuid();
        insert into ntd_event(tenant_id,event_id,cohort_id,kind,people_count,event_ref,occurred_on,recorded_by) values (t,ev,co,(array['SCREENED','TREATED','TREATED','TREATED','REFUSED','ABSENT'])[j],case when j in (2,3,4) then n * (30 - i * 5 - k * 2 + j) / 100 when j = 1 then n * 9 / 10 else n * j / 300 end,'tally:' || refs[i] || '-' || k || '-' || j,current_date - (60 - j * 8),'ntdmanager.synthetic');
        if j <> 4 or k = 1 then insert into ntd_event_review(tenant_id,review_id,event_id,decision,reason_code,reviewer) values (t,gen_random_uuid(),ev,'VERIFIED','TALLY_CHECKED','ntdofficer.synthetic'); end if;
      end loop;
    end loop;
    co := gen_random_uuid();
    insert into ntd_cohort(tenant_id,cohort_id,programme_id,kind,cohort_ref,registered_by) values (t,co,pr,'CASE',initcap(replace(refs[i],'-',' ')) || ' patients','ntdofficer.synthetic');
    for j in 1..9 loop
      e := gen_random_uuid();
      insert into disease_episode(tenant_id,episode_id,patient_link,code_system,code_version,condition_code,opened_by,opened_at) values (t,e,'link:demo-' || refs[i] || '-' || j,'ICD-10-WHO','2019',codes[i],'demo',now() - make_interval(days => j * 11));
      insert into episode_correction(tenant_id,episode_id,classification,reason_code,actor) values (t,e,case when j = 7 then 'PROBABLE' else 'CONFIRMED' end,'DEMONSTRATION','demo');
      if j < 9 then insert into ntd_case(tenant_id,case_id,cohort_id,episode_id,linked_by) values (t,gen_random_uuid(),co,e,'ntdofficer.synthetic'); end if;
    end loop;
  end loop;
end $$;

-- Child health: approved criteria, results of verified measurements, and referrals that are open, late, completed and declined; some children linked to their vaccination record.
do $$
declare t uuid := '11111111-1111-4111-8111-111111111111'; cr uuid := gen_random_uuid(); cr2 uuid := gen_random_uuid(); pk uuid; x record; m uuid; e uuid; r uuid; ch uuid; p record; i int := 0; mm int; cls text;
  fam text[] := array['Abena','Fotso','Njoya','Ngono','Tchoua','Ekani']; giv text[] := array['Aline','Brice','Emma','Moussa','Julie','Kevin','Nadia'];
begin
  select pack_id into pk from pk_pack where tenant_id=t and programme_ref='child-health' limit 1;
  insert into ch_criteria_set(tenant_id,criteria_id,version_label,content_hash,proposed_by,created_at) values (t,cr,'arm-band-2026',repeat('c',64),'chofficer.synthetic',now() - interval '120 days'),(t,cr2,'arm-band-2027',repeat('e',64),'chofficer.synthetic',now() - interval '3 days');
  insert into ch_criteria_rule(tenant_id,criteria_id,line_no,measurement_code,unit,measurement_method,min_age_months,max_age_months,lower_bound,upper_bound,classification) values
    (t,cr,1,'MUAC','mm','TAPE',6,59,null,115,'SEVERE_WASTING'),(t,cr,2,'MUAC','mm','TAPE',6,59,115,125,'MODERATE_WASTING'),(t,cr2,1,'MUAC','mm','TAPE',6,59,null,115,'SEVERE_WASTING'),(t,cr2,2,'MUAC','mm','TAPE',6,59,115,125,'MODERATE_WASTING');
  insert into ch_criteria_decision(tenant_id,criteria_id,decision,pack_id,approval_ref,actor) values (t,cr,'APPROVED',pk,'demo:approval','chclinician.synthetic');
  for p in select person_id,birth_date from imm_person where tenant_id=t and created_by='demo' and birth_date between current_date - 1700 and current_date - 200 order by person_id limit 26 loop
    i := i + 1; ch := gen_random_uuid(); m := gen_random_uuid(); mm := (array[112,121,138,142,119,150,110,146])[1 + i % 8];
    insert into ch_child(tenant_id,child_id,family_name,given_name,birth_date,gender,family_key,area_code,immunisation_person_id,created_by,created_at) values (t,ch,fam[1 + i % 6],giv[1 + i % 7],p.birth_date,case when i % 2 = 0 then 'female' else 'male' end,'DEMO','SYN-DASH-D' || (1 + i % 3),p.person_id,'chofficer.synthetic',now() - make_interval(days => 1 + i));
    continue when i % 9 = 0;
    insert into ch_measurement(tenant_id,measurement_id,child_id,measurement_code,measurement,unit,measurement_method,source_evidence,measured_on,age_at_event_months,actor) values (t,m,ch,'MUAC',mm,'mm','TAPE','demo:card-' || i,current_date - i,greatest(6,(current_date - i - p.birth_date) / 30),'chw.synthetic');
    continue when i % 5 = 0;
    insert into ch_measurement_verification(tenant_id,measurement_id,decision,reason_code,actor) values (t,m,'VERIFIED','SOURCE_CHECKED','chclinician.synthetic');
    cls := case when mm < 115 then 'SEVERE_WASTING' when mm < 125 then 'MODERATE_WASTING' else 'NO_CRITERION_MET' end; e := gen_random_uuid();
    insert into ch_evaluation(tenant_id,evaluation_id,measurement_id,criteria_id,line_no,classification,actor) values (t,e,m,cr,case cls when 'SEVERE_WASTING' then 1 when 'MODERATE_WASTING' then 2 end,cls,'chofficer.synthetic');
    if cls <> 'NO_CRITERION_MET' and i % 7 <> 0 then
      r := gen_random_uuid();
      insert into ch_referral(tenant_id,referral_id,evaluation_id,referral_ref,assignee,due_on,actor) values (t,r,e,'REF-2026-' || lpad(i::text,3,'0'),'esther.nkeng',current_date + (i % 6) * 3 - 6,'chofficer.synthetic');
      if i % 3 = 0 then insert into ch_referral_outcome(tenant_id,referral_id,outcome,reason_code,actor) values (t,r,case when i % 2 = 0 then 'COMPLETED' else 'DECLINED' end,'ATTENDED_FACILITY','esther.nkeng'); end if;
    end if;
  end loop;
end $$;

-- Maternal health: newborns registered, some links to a mother verified and some to review.
do $$
declare t uuid := '11111111-1111-4111-8111-111111111111'; x record; n uuid; l uuid; i int := 0;
begin
  for x in select e.episode_id,p.family_name from mn_episode e join mn_person p on p.tenant_id=e.tenant_id and p.person_id=e.mother_id where e.tenant_id=t and exists (select 1 from mn_service_event s where s.tenant_id=e.tenant_id and s.episode_id=e.episode_id and s.service_code='DELIVERY') order by e.episode_ref limit 9 loop
    i := i + 1; n := gen_random_uuid(); l := gen_random_uuid();
    insert into mn_person(tenant_id,person_id,family_name,given_name,birth_date,gender,family_key,created_by) values (t,n,x.family_name,(array['Grace','Junior','Hope'])[1 + i % 3],current_date - i * 9,case when i % 2 = 0 then 'female' else 'male' end,'DEMO','midwife.synthetic');
    insert into mn_newborn_link(tenant_id,link_id,episode_id,newborn_id,evidence_ref,proposed_by) values (t,l,x.episode_id,n,'birth-notice:demo-' || i,'midwife.synthetic');
    if i > 3 then insert into mn_newborn_link_review(tenant_id,link_id,decision,reason_code,actor) values (t,l,case when i = 4 then 'REJECTED' else 'VERIFIED' end,'SOURCE_CHECKED','maternal.synthetic'); end if;
  end loop;
end $$;

-- Malaria: a second illness of the same person that nobody has compared yet, and one that was.
do $$
declare t uuid := '11111111-1111-4111-8111-111111111111'; x record; e uuid; r uuid; i int := 0;
begin
  for x in select m.record_id,m.definition_id,d.* from malaria_record m join disease_episode d on d.tenant_id=m.tenant_id and d.episode_id=m.episode_id where m.tenant_id=t and d.opened_at < now() - interval '60 days' order by d.opened_at desc limit 4 loop
    i := i + 1; e := gen_random_uuid(); r := gen_random_uuid();
    insert into disease_episode(tenant_id,episode_id,patient_link,code_system,code_version,condition_code,opened_by,opened_at) values (t,e,x.patient_link,x.code_system,x.code_version,x.condition_code,'demo',now() - make_interval(hours => i * 5));
    insert into episode_correction(tenant_id,episode_id,classification,reason_code,actor) values (t,e,'CONFIRMED','DEMONSTRATION','demo');
    insert into malaria_record(tenant_id,record_id,episode_id,definition_id,created_by,created_at) values (t,r,e,x.definition_id,'malaria.synthetic',now() - make_interval(hours => i * 4));
    insert into malaria_evidence(tenant_id,evidence_id,record_id,kind,evidence_ref,result_code,occurred_on,actor) values (t,gen_random_uuid(),r,'TEST','test:demo-again-' || i,'POSITIVE',now() - make_interval(hours => i * 4),'malaria.synthetic');
    if i > 2 then insert into malaria_evidence(tenant_id,evidence_id,record_id,kind,evidence_ref,result_code,occurred_on,actor) values (t,gen_random_uuid(),r,'TREATMENT','treatment:demo-again-' || i,'RECORDED',now() - make_interval(hours => i * 3),'malaria.synthetic');
      insert into malaria_reconciliation(tenant_id,reconciliation_id,record_id,decision,related_record_id,reason_code,actor) values (t,gen_random_uuid(),r,'NEW_ILLNESS',x.record_id,'NEW_EXPOSURE','malaria.synthetic'); end if;
  end loop;
end $$;

-- Household visits by community health workers: planned, late, waiting for review, returned and reviewed, with urgent referrals answered and unanswered.
do $$
declare t uuid := '11111111-1111-4111-8111-111111111111'; w uuid := '21212121-2121-4121-8121-212121212121'; k uuid; i int; st int; at timestamptz; areas text[] := array['area:baobab-north','area:baobab-south','area:riverside','area:harbour'];
  homes text[] := array['household:blue-gate','household:mango-tree','household:old-mill','household:corner-shop','household:school-lane','household:water-tower','household:red-roof','household:church-road','household:fish-market','household:palm-court'];
begin
  for i in 1..34 loop
    k := gen_random_uuid(); st := i % 6; at := now() - make_interval(days => i, hours => 3);
    insert into chw_task(tenant_id,task_id,worker_id,catchment_ref,household_link,due_date,assigned_by,created_at) values (t,k,w,areas[1 + i % 4],homes[1 + i % 10] || case when i > 20 then '-east' when i > 10 then '-west' else '' end,case when st = 0 then current_date + i % 9 when st = 1 then current_date - 1 - i % 5 else (at + interval '1 day')::date end,'aicha.bello',at - interval '1 day');
    continue when st <= 1;
    insert into chw_event(tenant_id,task_id,kind,visit_time,captured_at,device_ref,outcome_code,actor,occurred_at) values (t,k,'VISIT_CAPTURED',at,at + interval '5 minutes','21212121-2121-4121-8121-212121212122',(array['VISIT_COMPLETED','VISIT_COMPLETED','FOLLOW_UP_NEEDED','NOT_AT_HOME'])[1 + i % 4],'chw.synthetic',at + make_interval(mins => 20 + i * 7));
    if i % 4 = 2 then insert into chw_event(tenant_id,task_id,kind,referral_ref,channel,actor,occurred_at) values (t,k,'REFERRAL_RAISED','urgent:visit-' || i,(array['APP','SMS_FALLBACK','PHONE_FALLBACK'])[1 + i % 3],'chw.synthetic',at + interval '30 minutes');
      if i > 12 then insert into chw_event(tenant_id,task_id,kind,referral_ref,actor,occurred_at) values (t,k,'REFERRAL_ACKNOWLEDGED','urgent:visit-' || i,'aicha.bello',at + interval '70 minutes'); end if; end if;
    if st >= 3 then insert into chw_event(tenant_id,task_id,kind,decision,actor,occurred_at) values (t,k,'REVIEWED',case when st = 3 then 'RETURNED' else 'ACCEPTED' end,'aicha.bello',at + interval '1 day'); end if;
  end loop;
end $$;

-- Patient identity: records of three source systems, pairs to compare, a link waiting for the second person, one approved, one refused and one pair of different people.
do $$
declare t uuid := '11111111-1111-4111-8111-111111111111'; ids uuid[] := '{}'; lnk uuid[] := '{}'; i int; r uuid; l uuid; k uuid; c uuid; o int; at timestamptz;
  fam text[] := array['Abena','Bello','Ekani','Fotso','Manga','Ndongo','Ngono','Njoya','Tchoua','Oumarou']; giv text[] := array['Aline','Brice','Chantal','David','Emma','Franck','Hadja','Ibrahim','Julie'];
begin
  for i in 1..42 loop -- records 31 to 42 repeat records 1 to 12 in another system, with small differences
    r := gen_random_uuid(); l := gen_random_uuid(); o := case when i > 30 then i - 30 else i end; at := now() - make_interval(days => 45 - i, hours => i);
    insert into mpi_record(tenant_id,record_id,source_namespace,source_patient_ref,identifier_issuer,identifier_value,family_name,given_name,birth_date,gender,family_key,fingerprint,registered_by,created_at)
      values (t,r,case when i > 30 then 'district-hospital' when i % 3 = 0 then 'mobile-clinic' else 'health-centre' end,'P-' || lpad(i::text,5,'0'),case when i % 2 = 0 then 'NATIONAL_ID' else 'CLINIC_CARD' end,'DEMO-' || lpad((case when i > 36 then 100 + i else o end)::text,6,'0'),
        fam[1 + o % 10] || case when i in (33,36) then 's' else '' end,giv[1 + o % 9],current_date - (3000 + o * 317) + case when i in (32,35) then 1 else 0 end,case when o % 2 = 0 then 'female' else 'male' end,'DEMO',md5(r::text) || md5(r::text),'ruth.manga',at);
    insert into mpi_membership(tenant_id,record_id,link_id,actor,occurred_at) values (t,r,l,'ruth.manga',at);
    ids := ids || r; lnk := lnk || l;
  end loop;
  for i in 1..12 loop
    k := gen_random_uuid();
    insert into mpi_candidate(tenant_id,candidate_id,record_a,record_b,score,classification,match_evidence,matcher_ref,created_at) values (t,k,ids[i],ids[30 + i],case when i % 4 = 0 then 0.940 when i > 9 then 0.610 else 0.760 + i * 0.01 end,case when i % 4 = 0 then 'AUTO_MATCH' when i > 9 then 'IDENTIFIER_ONLY' else 'PROBABLE_REVIEW' end,
      case when i > 9 then 'identifier: same; name: different' else 'name: close; birth date: ' || case when i in (2,5) then 'one day apart' else 'same' end || '; sex: same' end,'healthcore-mpi:FellegiSunterMatcher',now() - make_interval(days => 14 - i));
    c := gen_random_uuid();
    if i in (1,3) then insert into mpi_change(tenant_id,change_id,kind,candidate_id,target_link,other_link,target_version,other_version,reason_code,evidence_ref,proposed_by) values (t,c,'MERGE',k,lnk[i],lnk[30 + i],1,1,'SAME_PERSON','demo:card-seen-' || i,'idsteward.synthetic'); end if;
    if i = 4 then insert into mpi_change(tenant_id,change_id,kind,candidate_id,target_link,other_link,target_version,other_version,reason_code,evidence_ref,proposed_by) values (t,c,'MERGE',k,lnk[i],lnk[30 + i],1,1,'SAME_PERSON','demo:card-seen-4','idsteward.synthetic');
      insert into mpi_change_decision(tenant_id,change_id,decision,reason_code,actor) values (t,c,'APPROVED','EVIDENCE_CHECKED','ruth.manga');
      insert into mpi_membership(tenant_id,record_id,link_id,change_id,actor) values (t,ids[34],lnk[4],c,'ruth.manga');
      insert into mpi_correction(tenant_id,correction_id,change_id,record_id,from_link,to_link,state) values (t,gen_random_uuid(),c,ids[34],lnk[34],lnk[4],'RECORDED_NOT_SENT'); end if;
    if i = 7 then insert into mpi_candidate_review(tenant_id,candidate_id,decision,reason_code,actor) values (t,k,'NOT_DUPLICATE','DIFFERENT_PEOPLE','ruth.manga'); end if;
  end loop;
end $$;

-- Citizens: questions waiting and answered, corrections in every state, concerns at every step, and notices proposed, refused and withdrawn.
do $$
declare t uuid := '11111111-1111-4111-8111-111111111111'; p record; i int := 0; ac uuid; cd uuid; th uuid; at timestamptz; n uuid;
  asks text[] := array['Which day can I bring my daughter for her next dose?','I moved house. Which centre is closest to the market?','Is the yellow fever certificate valid for my trip?','My son had a fever after the vaccine. Is that normal?','The centre was closed on Monday. When does it open?','Can my mother get the cholera vaccine?'];
begin
  for p in select person_id from imm_person where tenant_id=t and birth_date < current_date - 6000 and person_id not in (select person_id from mh_account where tenant_id=t) order by created_at desc, person_id limit 6 loop
    i := i + 1; ac := gen_random_uuid(); cd := gen_random_uuid(); th := gen_random_uuid(); at := now() - make_interval(hours => 5 + i * 9);
    insert into mh_code(tenant_id,code_id,person_id,code_hash,expires_at,issued_by) values (t,cd,p.person_id,md5(cd::text) || md5(ac::text),now(),'demo');
    insert into mh_account(tenant_id,account_id,subject,person_id,code_id) values (t,ac,'demo-citizen-' || i,p.person_id,cd);
    insert into mh_thread(tenant_id,thread_id,account_id,about,facility_id,topic,created_at) values (t,th,ac,'CENTRE',('55555555-5555-4555-8555-55555555000' || (1 + i % 4))::uuid,(array['VACCINE_CHILD','OTHER','CERTIFICATE','VACCINE_CHILD','OTHER','VACCINE_ADULT'])[i],at);
    insert into mh_message(tenant_id,message_id,thread_id,from_staff,author,body,created_at) values (t,gen_random_uuid(),th,false,'demo-citizen-' || i,asks[i],at);
    if i % 3 = 0 then insert into mh_message(tenant_id,message_id,thread_id,from_staff,author,body,created_at) values (t,gen_random_uuid(),th,true,'fatima.oumarou','Yes. Bring the card with you; the centre is open from eight in the morning.',at + interval '3 hours'); end if;
    if i <= 4 then
      th := gen_random_uuid();
      insert into mh_correction(tenant_id,correction_id,account_id,person_id,field,wanted,proof,created_at) values (t,th,ac,p.person_id,(array['NAME','BIRTH_DATE','DOSE','SEX'])[i],(array['The family name has one letter wrong','Born on the 4th, not the 14th','A dose given in March is missing','The sex is wrong on the record'])[i],(array['national-card','birth-act','vaccination-card','birth-act'])[i],at);
      insert into mh_thread(tenant_id,thread_id,account_id,about,topic,created_at) values (t,th,ac,'CORRECTION',(array['NAME','BIRTH_DATE','DOSE','SEX'])[i],at);
      insert into mh_message(tenant_id,message_id,thread_id,from_staff,author,body,created_at) values (t,gen_random_uuid(),th,false,'demo-citizen-' || i,'Please correct my record.',at);
      if i > 2 then insert into mh_correction_event(tenant_id,correction_id,state,actor) values (t,th,case when i = 3 then 'DONE' else 'REFUSED' end,'fatima.oumarou');
        insert into mh_message(tenant_id,message_id,thread_id,from_staff,author,body,created_at) values (t,gen_random_uuid(),th,true,'fatima.oumarou',case when i = 3 then 'Your record is corrected.' else 'The document does not show a different sex. Please bring the original.' end,at + interval '5 hours'); end if;
    end if;
  end loop;
  for i in 1..9 loop
    th := gen_random_uuid(); at := now() - make_interval(hours => i * 17);
    insert into mh_concern(tenant_id,concern_id,kind,region_code,place,since,how_many,details,created_at) values (t,th,(array['PEOPLE_SICK','WATER','ANIMALS','BIRDS','CROPS'])[1 + i % 5],case when i % 3 = 0 then 'SYN-DASH-R2' else 'SYN-DASH-R1' end,(array['Behind the harbour market','Riverside, near the bridge','Baobab primary school','Upper farm road'])[1 + i % 4],(at - interval '2 days')::date,(array['1_TO_4','5_TO_10','OVER_10','UNKNOWN'])[1 + i % 4],'Invented report for the demonstration',at);
    if i > 3 then insert into mh_concern_event(tenant_id,concern_id,state,actor,occurred_at) values (t,th,'READ','aicha.bello',at + interval '2 hours'); end if;
    if i > 5 then insert into mh_concern_event(tenant_id,concern_id,state,reference,actor,occurred_at) values (t,th,'REFERRED','signal:demo-' || i,'aicha.bello',at + interval '4 hours'); end if;
    if i > 7 then insert into mh_concern_event(tenant_id,concern_id,state,actor,occurred_at) values (t,th,'CLOSED','aicha.bello',at + interval '9 hours'); end if;
  end loop;
  for i in 1..3 loop
    n := gen_random_uuid();
    insert into mh_notice(tenant_id,notice_id,title_en,title_fr,body_en,body_fr,region_code,valid_until,proposed_by) values (t,n,(array['Bed nets next week','Vaccination day at the school','Clinic closed for repairs'])[i],(array['Moustiquaires la semaine prochaine','Journée de vaccination à l’école','Centre fermé pour travaux'])[i],
      'Specimen notice for the demonstration.','Avis fictif pour la démonstration.',case when i = 1 then 'SYN-DASH-R1' end,current_date + 10 * i,'fatima.oumarou');
    if i = 2 then insert into mh_notice_event(tenant_id,notice_id,state,actor,approval_ref) values (t,n,'APPROVED','demo-checker','demo:approval'); end if;
    if i = 3 then insert into mh_notice_event(tenant_id,notice_id,state,actor,approval_ref) values (t,n,'REJECTED','demo-checker','demo:refused'); end if;
  end loop;
end $$;

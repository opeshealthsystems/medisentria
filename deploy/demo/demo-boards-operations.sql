-- Invented examples of every step of the logistics, exchange, administration, operations and governance work. Loaded after demo-boards.sql. No real place, person, organisation or event.
\set ON_ERROR_STOP on
-- Documents with every outcome, three workflows with cases on time and late, four forms with answers.
do $$
declare t uuid := '11111111-1111-4111-8111-111111111111'; i int; k int; d uuid; r uuid; at timestamptz; body bytea; w uuid; f uuid; fs uuid[] := '{}'; st text; steps text[];
  subj text[] := array['case:cholera-line-list','case:measles-investigation','facility:water-test-result','store:fridge-repair-report','campaign:field-report','facility:licence-copy','case:laboratory-letter','training:attendance-sheet'];
  flows text[] := array['outbreak-report-approval','facility-licence-renewal','stock-transfer-approval'];
begin
  for i in 1..24 loop
    d := gen_random_uuid(); at := now() - make_interval(days => i * 4, hours => i); body := convert_to('Invented demonstration document number ' || i || repeat(' .', 200 * (1 + i % 5)), 'UTF8');
    insert into doc_document(tenant_id,doc_id,owner_ref,subject_ref,classification,content_type,retention_until,created_by,created_at)
      values (t,d,'office:records',subj[1 + i % 8] || '-' || i,(array['INTERNAL','RESTRICTED','CONFIDENTIAL'])[1 + i % 3],(array['application/pdf','image/png','text/plain'])[1 + i % 3],case when i > 20 then current_date - i else current_date + 400 + i * 30 end,'victor.talla',at);
    insert into doc_version(tenant_id,doc_id,version,content,sha256,size_bytes,uploaded_by,uploaded_at) values (t,d,1,body,encode(sha256(body),'hex'),length(body),'victor.talla',at);
    if i > 4 then insert into doc_event(tenant_id,doc_id,version,state,actor,occurred_at) values (t,d,1,case when i = 9 then 'INFECTED' else 'CLEAN' end,'demo',at + interval '10 minutes'); end if;
    if i in (6,12,22) then insert into doc_event(tenant_id,doc_id,state,reference,actor,occurred_at) values (t,d,'HOLD_PLACED','order:records-review','andre.nguema',at + interval '2 days'); end if;
    if i = 24 then insert into doc_event(tenant_id,doc_id,state,reference,actor,occurred_at) values (t,d,'DISPOSED','approval:records-disposal','andre.nguema',now() - interval '1 day'); end if;
  end loop;
  for k in 1..3 loop
    w := gen_random_uuid();
    insert into wf_definition(tenant_id,def_id,workflow_key,version,proposed_by,created_at) values (t,w,flows[k],1,'claire.abena',now() - interval '120 days');
    insert into wf_state(tenant_id,def_id,state_key,kind,timeout_hours) values (t,w,'received','INITIAL',48),(t,w,'in-review','NORMAL',72),(t,w,'approved','TERMINAL',null),(t,w,'returned','TERMINAL',null);
    insert into wf_transition(tenant_id,def_id,from_state,to_state,required_role) values (t,w,'received','in-review','assigned_officer'),(t,w,'in-review','approved','government_reviewer'),(t,w,'in-review','returned','government_reviewer');
    insert into wf_definition_event(tenant_id,def_id,state,approval_ref,actor,occurred_at) values (t,w,'APPROVED','approval:workflow-' || k,'andre.nguema',now() - interval '118 days');
    for i in 1..12 loop
      r := gen_random_uuid(); at := now() - make_interval(days => case when i < 5 then 0 else i * 6 + k end, hours => i * 5 + k);
      insert into wf_instance(tenant_id,instance_id,def_id,subject_ref,started_by,created_at) values (t,r,w,(array['report:weekly-bulletin','facility:licence-file','store:transfer-request'])[k] || '-' || i,'aicha.bello',at);
      insert into wf_instance_event(tenant_id,instance_id,to_state,actor,occurred_at) values (t,r,'received','aicha.bello',at);
      if i > 2 then insert into wf_instance_event(tenant_id,instance_id,from_state,to_state,actor,occurred_at) values (t,r,'received','in-review','marie.tchoua',at + interval '3 hours'); end if;
      if i > 5 then insert into wf_instance_event(tenant_id,instance_id,from_state,to_state,actor,occurred_at) values (t,r,'in-review',case when i % 4 = 0 then 'returned' else 'approved' end,'andre.nguema',at + interval '30 hours'); end if;
    end loop;
  end loop;
  w := gen_random_uuid(); insert into wf_definition(tenant_id,def_id,workflow_key,version,proposed_by) values (t,w,'data-correction-approval',1,'claire.abena');
  insert into wf_state(tenant_id,def_id,state_key,kind,timeout_hours) values (t,w,'asked','INITIAL',24),(t,w,'corrected','TERMINAL',null);
  insert into wf_transition(tenant_id,def_id,from_state,to_state,required_role) values (t,w,'asked','corrected','data_steward');
  for k in 1..5 loop
    f := gen_random_uuid(); fs := fs || f;
    insert into fm_form(tenant_id,form_id,form_key,version,proposed_by,created_at) values (t,f,(array['water-point-inspection','fridge-weekly-check','community-visit-sheet','stock-count-sheet','water-point-inspection'])[k],case when k = 5 then 2 else 1 end,'ruth.manga',now() - make_interval(days => 90 - k * 10));
    insert into fm_field(tenant_id,form_id,field_id,ordinal,field_type,required,label_en,label_fr,choices,min_value,max_value,show_if_field,show_if_value) values
      (t,f,'visit_date',1,'DATE',true,'Date of the visit','Date de la visite',null,null,null,null,null),
      (t,f,'result',2,'CHOICE',true,'Result','Résultat','good|to repair|out of order',null,null,null,null),
      (t,f,'count',3,'NUMBER',false,'Number checked','Nombre vérifié',null,0,500,null,null),
      (t,f,'remark',4,'TEXT',false,'What must be repaired','Ce qu’il faut réparer',null,null,null,'result','to repair');
    if k < 5 then insert into fm_form_event(tenant_id,form_id,state,approval_ref,actor,occurred_at) values (t,f,'APPROVED','approval:form-' || k,'andre.nguema',now() - make_interval(days => 88 - k * 10)); end if;
    if k = 4 then insert into fm_form_event(tenant_id,form_id,state,approval_ref,actor) values (t,f,'RETIRED','approval:form-retired','andre.nguema'); end if;
    if k < 5 then for i in 1..(8 + k * 5) loop
      r := gen_random_uuid(); at := now() - make_interval(days => i, hours => k);
      insert into fm_response(tenant_id,response_id,form_id,submitted_by,created_at) values (t,r,f,(array['aicha.bello','esther.nkeng','daniel.fotso'])[1 + i % 3],at);
      insert into fm_answer(tenant_id,response_id,field_id,answer_value) values (t,r,'visit_date',at::date::text),(t,r,'result',(array['good','good','to repair'])[1 + i % 3]),(t,r,'count',(3 + i % 20)::text);
      if i % 3 = 2 then insert into fm_answer(tenant_id,response_id,field_id,answer_value) values (t,r,'remark','Door seal to replace (invented)'); end if;
    end loop; end if;
  end loop;
end $$;

-- Health workers with readable invented names, support cases, backups and service incidents.
do $$
declare t uuid := '11111111-1111-4111-8111-111111111111'; i int; w uuid; at timestamptz; b uuid; s text;
  giv text[] := array['aline','brice','chantal','david','emma','franck','hadja','ibrahim','julie','kevin','laure','moussa']; fam text[] := array['abena','bello','ekani','fotso','manga','mbarga','ndongo','ngono','njoya','nkeng','oumarou','tchoua'];
  what text[] := array['The weekly report page opens slowly (invented).','A new colleague cannot sign in (invented).','Two facilities show the same code (invented).','The laboratory feed stopped overnight (invented).','A user asks how to print a certificate (invented).','An unknown device tried to connect (invented).'];
  cats text[] := array['PERFORMANCE','ACCESS','DATA_QUALITY','INTEGRATION','GENERAL','SECURITY']; svc text[] := array['service:sign-in','service:reports','service:laboratory-feed','service:maps','service:text-messages'];
begin
  for i in 1..36 loop
    w := gen_random_uuid(); at := now() - make_interval(hours => i);
    insert into hw_worker(tenant_id,worker_id,practitioner_ref,facility_ref,cadre_code,invited_by,created_at) values (t,w,'practitioner:' || giv[1 + i % 12] || '-' || fam[1 + (i * 5 + i / 12) % 12],'facility:55555555-5555-4555-8555-55555555000' || (1 + i % 4),(array['NURSE','DOCTOR','MIDWIFE','CHW','PHARMACIST','LAB_TECH'])[1 + i % 6],'aicha.bello',at - interval '40 days');
    continue when i % 9 = 0;
    insert into hw_event(tenant_id,worker_id,kind,licence_ref,licence_expiry,appointment_ref,actor,occurred_at) values (t,w,'VERIFIED','licence:hw-' || (1000 + i),current_date + case when i % 11 = 0 then -12 when i % 7 = 0 then 18 else 300 + i end,'appointment:letter-' || i,'claire.abena',at - interval '35 days');
    continue when i % 8 = 0;
    insert into hw_event(tenant_id,worker_id,kind,scope_ref,assignment_start,assignment_end,actor,occurred_at) values (t,w,'SCOPE_GRANTED','scope:' || (array['outpatient-care','vaccination','maternity','community-visits'])[1 + i % 4],current_date - 30,current_date + case when i % 10 = 0 then 14 else 200 end,'aicha.bello',at - interval '30 days');
    if i in (13,26) then insert into hw_event(tenant_id,worker_id,kind,reason_code,actor,occurred_at) values (t,w,'REVOKED','LEFT_THE_FACILITY','aicha.bello',at - interval '5 days'); end if;
  end loop;
  for i in 1..22 loop
    w := gen_random_uuid(); at := now() - make_interval(days => (i - 1) * 2, hours => 3 + i % 5); s := (array['LOW','MEDIUM','HIGH','CRITICAL'])[1 + (i * 3) % 4];
    insert into sc_case(tenant_id,case_id,ticket_ref,category,severity,summary,opened_by,created_at) values (t,w,'HELP-2026-' || lpad((200 - i)::text,4,'0'),cats[1 + i % 6],s,what[1 + i % 6],(array['aicha.bello','esther.nkeng','paul.essomba','ruth.manga'])[1 + i % 4],at);
    continue when i in (1,2,7);
    insert into sc_event(tenant_id,case_id,event_type,category,severity,evidence_ref,scope_ref,actor,occurred_at) values (t,w,'CLASSIFIED',cats[1 + i % 6],s,case when cats[1 + i % 6] = 'SECURITY' then 'plan:security-response' end,'team:help-desk','claire.abena',at + make_interval(mins => case when i % 6 = 0 then 600 else 25 end));
    if i in (4,5) then insert into sc_event(tenant_id,case_id,event_type,evidence_ref,scope_ref,minutes,actor,occurred_at) values (t,w,'ACCESS_REQUESTED','note:why-access','scope:report-pages',60,'claire.abena',at + interval '2 hours'); end if;
    if i = 5 then insert into sc_event(tenant_id,case_id,event_type,evidence_ref,scope_ref,minutes,actor,occurred_at) values (t,w,'ACCESS_GRANTED','approval:support-access','scope:report-pages',60,'victor.talla',at + interval '3 hours'); end if;
    if i > 6 then insert into sc_event(tenant_id,case_id,event_type,evidence_ref,actor,occurred_at) values (t,w,'RESOLVED','note:solved-' || i,'claire.abena',at + make_interval(hours => 4 + i)); end if;
  end loop;
  for i in 1..20 loop
    b := gen_random_uuid(); at := now() - make_interval(days => i - 1, hours => 4);
    insert into br_backup(tenant_id,backup_id,backup_ref,service_ref,storage_region,encryption_key_ref,watermark,expected_checksum,inventory_count,scheduled_by,created_at)
      values (t,b,'backup-' || to_char(at,'YYYY-MM-DD'),(array['service:health-database','service:document-store'])[1 + i % 2],(array['cm-yaounde-1','cm-douala-1'])[1 + i % 2],'key:backup-2026',at - make_interval(mins => 6 + i % 9),encode(sha256(convert_to('demo' || i,'UTF8')),'hex'),42000 + i * 130,'claire.abena',at);
    continue when i < 3;
    insert into br_event(tenant_id,backup_id,state,evidence_ref,reason_code,actor,occurred_at) values (t,b,case when i = 8 then 'QUARANTINED' else 'VALIDATED' end,'evidence:check-' || i,case when i = 8 then 'CHECKSUM_MISMATCH' end,'demo-checker',at + interval '40 minutes');
    continue when i = 8 or i % 3 <> 0;
    insert into br_event(tenant_id,backup_id,state,evidence_ref,detail_ref,started_at,completed_at,actor,occurred_at) values (t,b,'RESTORED','evidence:restore-' || i,'isolated:restore-test',at + interval '2 hours',at + make_interval(hours => 2, mins => 18 + i * 2),'claire.abena',at + interval '4 hours');
    if i > 3 then insert into br_event(tenant_id,backup_id,state,evidence_ref,reason_code,n1,n2,actor,occurred_at) values (t,b,case when i = 15 then 'FAILED' else 'PASSED' end,'evidence:exercise-' || i,case when i = 15 then 'REPLAY_INCOMPLETE' end,1200,case when i = 15 then 1180 else 1200 end,'demo-checker',at + interval '6 hours'); end if;
  end loop;
  for i in 1..18 loop
    w := gen_random_uuid(); at := now() - make_interval(hours => case when i < 4 then i * 2 else 14 end, mins => i * 5); if i >= 4 then at := now() - make_interval(hours => 10, mins => i * 10); end if;
    insert into mon_incident(tenant_id,incident_id,service_ref,tenant_scope,severity,metric_ref,slo_target,observed_value,detected_by,created_at) values (t,w,svc[1 + i % 5],'tenant',(array['SEV3','SEV2','SEV4','SEV1'])[1 + i % 4],'metric:availability',0.999,0.999 - (1 + i % 6) * 0.0015,'claire.abena',at);
    continue when i = 1;
    insert into mon_event(tenant_id,incident_id,kind,blast_radius,affected_services,incident_owner,actor,occurred_at) values (t,w,'TRIAGED',(array['SINGLE_SERVICE','MULTI_TENANT'])[1 + i % 2],1 + i % 3,'claire.abena','claire.abena',at + interval '6 minutes');
    continue when i = 2;
    insert into mon_event(tenant_id,incident_id,kind,mitigation,change_ref,actor,occurred_at) values (t,w,'MITIGATED',(array['RESTART','SCALE_OUT','ROLLBACK'])[1 + i % 3],'change:' || (300 + i),'claire.abena',at + interval '15 minutes');
    continue when i = 3;
    insert into mon_event(tenant_id,incident_id,kind,recovery_ref,recovered_value,actor,occurred_at) values (t,w,'RECOVERED','check:' || (300 + i),0.9995,'demo-checker',at + make_interval(mins => 20 + (i * 7) % 60));
    if i > 7 then insert into mon_event(tenant_id,incident_id,kind,review_ref,actor,occurred_at) values (t,w,'REVIEWED','review:' || (300 + i),'demo-checker',at + interval '3 hours'); end if;
  end loop;
end $$;

-- Lawful purposes with consents and requests of people; requests about records; exchanges with partners; connected programs; offline phones.
do $$
declare t uuid := '11111111-1111-4111-8111-111111111111'; i int; k int; p uuid; c uuid; n uuid; e uuid; at timestamptz; sq bigint; h text; dv uuid;
  refs text[] := array['disease-reporting','vaccination-record','research-extract','text-message-reminders','laboratory-sharing','civil-registration']; bases text[] := array['STATUTE','LEGAL_MANDATE','CONSENT','CONSENT','PUBLIC_TASK','STATUTE'];
begin
  for k in 1..6 loop
    p := gen_random_uuid();
    insert into ig_policy(tenant_id,policy_id,policy_ref,version,purpose_code,controller_ref,legal_basis,statutory_ref,statutory_required,scope_ref,recipient_ref,retention_policy,created_by,created_at)
      values (t,p,refs[k],1,refs[k],'office:ministry-of-health',bases[k],case when bases[k] in ('STATUTE','LEGAL_MANDATE') then 'law:public-health-act' end,bases[k] = 'STATUTE','Records of ' || replace(refs[k],'-',' '),'office:national-programme','years-10','victor.talla',now() - make_interval(days => 200 - k * 20));
    if k <> 5 then insert into ig_policy_state(tenant_id,policy_id,state,approval_ref,actor,occurred_at) values (t,p,'ACTIVE','approval:purpose-' || k,'andre.nguema',now() - make_interval(days => 195 - k * 20)); end if;
    if k = 3 then insert into ig_policy_state(tenant_id,policy_id,state,approval_ref,actor) values (t,p,'SUSPENDED','approval:purpose-review','andre.nguema'); end if;
    continue when k = 5;
    for i in 1..9 loop
      c := gen_random_uuid(); at := now() - make_interval(days => i * 5 + k);
      insert into ig_consent(tenant_id,consent_id,policy_id,subject_ref,evidence_kind,source_system,source_ref,recorded_by,created_at) values (t,c,p,'link:demo-person-' || (k * 10 + i),case when bases[k] = 'CONSENT' then 'CONSENT' else 'LEGAL_MANDATE' end,'OHN','ohn:reference-' || k || '-' || i,'victor.talla',at);
      if bases[k] = 'CONSENT' and i % 4 = 0 then
        insert into ig_withdrawal(tenant_id,consent_id,source_ref,actor,occurred_at) values (t,c,'ohn:withdrawal-' || k || '-' || i,'victor.talla',at + interval '2 days'); n := gen_random_uuid();
        insert into ig_notice(tenant_id,notice_id,consent_id,recipient_ref,created_at) values (t,n,c,'office:national-programme',at + interval '2 days');
        if i = 8 then insert into ig_notice_ack(tenant_id,notice_id,receipt_ref,actor) values (t,n,'receipt:withdrawal','victor.talla'); end if;
      end if;
    end loop;
    for i in 1..3 loop
      c := gen_random_uuid(); insert into ig_rights_case(tenant_id,case_id,policy_id,subject_ref,case_type,opened_by,created_at) values (t,c,p,'link:demo-person-' || (k * 10 + i),(array['ACCESS','ERASURE','RESTRICTION','OBJECTION'])[1 + (i + k) % 4],'victor.talla',now() - make_interval(days => i * 3));
      if i > 1 then insert into ig_rights_decision(tenant_id,case_id,outcome,decision_ref,actor) values (t,c,(array['FULFILLED','RESTRICTED'])[1 + i % 2],'decision:rights-' || k || '-' || i,'andre.nguema'); end if;
    end loop;
  end loop;
  for i in 1..7 loop
    c := gen_random_uuid(); insert into governance_request(tenant_id,request_id,kind,resource_type,resource_ref,reason_code,opened_by,created_at) values (t,c,(array['INCIDENT','DISCLOSURE','RETENTION','LEGAL_HOLD','CORRECTION'])[1 + i % 5],(array['document','export','case_signal'])[1 + i % 3],'record:review-' || i,(array['WRONG_RECIPIENT','PERSON_ASKED','PERIOD_ENDED','COURT_ORDER','WRONG_VALUE'])[1 + i % 5],'victor.talla',now() - make_interval(days => i * 4));
    if i > 3 then insert into governance_decision(tenant_id,request_id,outcome,decision_ref,copies_handling,backup_handling,actor) values (t,c,case when i = 5 then 'REFUSED' else 'APPLIED' end,'decision:record-' || i,case when i <> 5 then 'CLEARED' end,case when i <> 5 then 'EXPIRES' end,'andre.nguema'); end if;
  end loop;
  for i in 1..48 loop
    at := now() - make_interval(hours => i * 3); h := encode(sha256(convert_to('demo' || i,'UTF8')),'hex');
    insert into ix_inbox(tenant_id,source_namespace,event_id,source_ref,source_version,contract_version,payload,payload_hash,outcome,reason,received_at) values (t,(array['national-laboratory','hospital-network','border-health'])[1 + i % 3],'demo-event-' || i,'result:' || (700 + i),1,'v1','{"demo":' || i || '}',h,
      case when i % 13 = 0 then 'REJECTED' when i % 11 = 0 then 'QUARANTINED' else 'APPLIED' end,case when i % 13 = 0 then (array['HASH_MISMATCH','UNSUPPORTED_CONTRACT'])[1 + i % 2] when i % 11 = 0 then 'VERSION_GAP' end,at) returning seq into sq;
    if i % 13 <> 0 and i % 11 <> 0 then insert into ix_applied(tenant_id,source_namespace,source_ref,version,inbox_seq,applied_at) values (t,(array['national-laboratory','hospital-network','border-health'])[1 + i % 3],'result:' || (700 + i),1,sq,at); end if;
  end loop;
  for i in 1..16 loop
    e := gen_random_uuid(); at := now() - make_interval(secs => i * 3);
    insert into ix_outbox(tenant_id,event_id,destination,purpose,contract_version,payload,payload_hash,created_by,created_at) values (t,e,case when i in (4,9) then 'mock:fail' else 'mock:ok' end,(array['weekly-case-summary','facility-list-update','outbreak-notice'])[1 + i % 3],'v1','{"demo":' || i || '}',encode(sha256(convert_to('out' || i,'UTF8')),'hex'),'ruth.manga',at);
    continue when i < 4;
    insert into ix_outbox_attempt(tenant_id,attempt_id,event_id,status,occurred_at) values (t,gen_random_uuid(),e,case when i in (4,9) then 500 else 202 end,at + interval '1 second');
    insert into ix_outbox_event(tenant_id,event_id,state,actor,occurred_at) values (t,e,case when i = 4 then 'FAILED' when i = 9 then 'DEAD_LETTERED' else 'SENT' end,'ruth.manga',at + interval '1 second');
    if i > 9 then insert into ix_outbox_event(tenant_id,event_id,state,detail,actor,occurred_at) values (t,e,'ACKNOWLEDGED','receipt:demo-' || i,'ruth.manga',at + interval '2 seconds'); end if;
  end loop;
  for i in 1..7 loop
    c := gen_random_uuid(); insert into api_client(tenant_id,client_id,client_name,environment,contract_version,cert_fingerprint,rate_limit_per_minute,requested_by,created_at) values (t,c,(array['National laboratory link','District hospital records','Border health desk','Statistics office tool','Text message gateway','University test bench','Old reporting tool'])[i],case when i in (4,6) then 'SANDBOX' else 'LIVE' end,'v1',case when i not in (4,6) then encode(sha256(convert_to('cert' || i,'UTF8')),'hex') end,60 * i,'ruth.manga',now() - make_interval(days => i * 12));
    insert into api_client_scope(tenant_id,client_id,scope) values (t,c,case when i in (4,6) then 'sandbox.read' else 'exchange.send' end);
    if i in (1,2,3,7) then insert into api_client_event(tenant_id,client_id,state,reference,actor) values (t,c,'CONFORMANCE_PASSED','suite:2026','demo-checker'),(t,c,'APPROVED','approval:client-' || i,'demo-checker'); insert into api_client_agreement(tenant_id,client_id,agreement_ref,valid_to,actor) values (t,c,'agreement:2026-' || i,current_date + 200,'demo-checker'); end if;
    if i = 7 then insert into api_client_event(tenant_id,client_id,state,reference,actor) values (t,c,'REVOKED','decision:replaced','demo-checker'); end if;
    insert into api_usage(tenant_id,client_id,outcome,occurred_at) select t,c,case when i = 7 then 'CLIENT_NOT_ACTIVE' when g % 17 = 0 then 'BAD_SECRET' else 'ALLOWED' end,now() - make_interval(hours => g) from generate_series(1,40 / i + 3) g;
  end loop;
  for i in 1..6 loop
    dv := gen_random_uuid(); insert into offline_device(tenant_id,device_ref,label,operator_subject,public_key,key_id,expires_at,enrolled_by,created_at) values (t,dv,'Field phone ' || i || ', ' || (array['Baobab North','Baobab South','Riverside','Harbour','Riverside','Harbour'])[i],(array['aicha.bello','esther.nkeng','daniel.fotso'])[1 + i % 3],'demo-public-key-' || i,'demo-key-' || i,now() + make_interval(days => case when i = 5 then -3 else 40 * i end),'claire.abena',now() - make_interval(days => 60 - i));
    if i = 6 then insert into offline_device_event(tenant_id,device_ref,state,reference,actor) values (t,dv,'REVOKED','note:phone-lost','claire.abena'); end if;
    for k in 1..9 loop
      at := now() - make_interval(days => k, hours => i);
      insert into offline_tx(tenant_id,device_ref,local_seq,subject_ref,base_version,finality,content_digest,captured_at,device_hlc,server_hlc,outcome,reason,applied_version,received_at) values (t,dv,k,'visit:demo-' || i || '-' || k,0,'DRAFT',encode(sha256(convert_to(i || '-' || k,'UTF8')),'hex'),at,'demo-' || i || '-' || k,'demo-s-' || i || '-' || k,
        case when k = 4 and i < 4 then 'CONFLICT' when k = 7 and i % 2 = 0 then 'REJECTED' else 'APPLIED' end,case when k = 7 and i % 2 = 0 then (array['CLOCK_SKEW','CAPTURED_AFTER_EXPIRY'])[1 + i / 2 % 2] end,case when not (k = 4 and i < 4) and not (k = 7 and i % 2 = 0) then 1 end,at + interval '5 hours');
    end loop;
  end loop;
end $$;

-- Messages, languages, plans, organisations, sign-in events, uploaded files, stock transfers, limits and settings waiting for a second person.
do $$
declare t uuid := '11111111-1111-4111-8111-111111111111'; i int; k int; m uuid; tp uuid; at timestamptz; r uuid; b uuid; s record; people text[] := array['aicha.bello','esther.nkeng','daniel.fotso','marie.tchoua','fatima.oumarou','joseph.mbarga','grace.ekani']; tps uuid[] := '{}';
begin
  for k in 1..5 loop
    tp := gen_random_uuid(); tps := tps || tp;
    insert into nt_template(tenant_id,template_id,template_key,version,channel_class,body_en,body_fr,proposed_by,created_at) values (t,tp,(array['report-reminder','stock-warning','training-invitation','fridge-alarm','outbreak-briefing'])[k],1,case when k = 5 then 'SECURE' else 'PUBLIC' end,
      (array['The weekly report is due on {day}.','Stock is low: please check the store on {day}.','You are invited to a training on {day}.','A fridge is outside its limits since {day}.','A briefing takes place on {day}.'])[k],
      (array['Le rapport hebdomadaire est attendu le {day}.','Stock bas : vérifiez le magasin le {day}.','Vous êtes invité à une formation le {day}.','Un réfrigérateur est hors limites depuis le {day}.','Une réunion a lieu le {day}.'])[k],'claire.abena',now() - make_interval(days => 70 - k));
    if k < 5 then insert into nt_template_event(tenant_id,template_id,state,approval_ref,actor) values (t,tp,'APPROVED','approval:message-' || k,'andre.nguema'); end if;
  end loop;
  for i in 1..32 loop
    m := gen_random_uuid(); at := now() - make_interval(hours => i * 6);
    insert into nt_message(tenant_id,message_id,template_id,recipient_ref,address,channel,expires_at,ack_by,created_by,created_at) values (t,m,tps[1 + i % 4],people[1 + i % 7],'mock:ok',(array['SMS','EMAIL','IN_APP'])[1 + i % 3],at + interval '14 days',case when i % 2 = 0 then at + interval '12 hours' end,'claire.abena',at);
    insert into nt_message_param(tenant_id,message_id,name,value) values (t,m,'day',to_char(at + interval '2 days','DD/MM/YYYY'));
    continue when i < 3;
    insert into nt_attempt(tenant_id,attempt_id,message_id,http_status,occurred_at) values (t,gen_random_uuid(),m,case when i % 10 = 0 then 503 else 200 end,at + interval '1 minute');
    insert into nt_event(tenant_id,message_id,state,actor,occurred_at) values (t,m,case when i % 10 = 0 then 'FAILED' else 'SENT' end,'claire.abena',at + interval '1 minute');
    continue when i % 10 = 0 or i % 5 = 1;
    insert into nt_event(tenant_id,message_id,state,actor,occurred_at) values (t,m,'DELIVERED','claire.abena',at + interval '3 minutes');
    if i % 3 <> 0 then insert into nt_event(tenant_id,message_id,state,actor,occurred_at) values (t,m,'ACKNOWLEDGED',people[1 + i % 7],at + make_interval(hours => case when i % 8 = 0 then 20 else 5 end)); end if;
  end loop;
  for k in 1..3 loop
    r := gen_random_uuid(); insert into loc_release(tenant_id,release_id,policy_ref,version,jurisdiction,timezone,currency,currency_minor_units,calendar_ref,drafted_by,created_at) values (t,r,'texts:national-words','2026.' || k,'CM','Africa/Douala','XAF',0,'calendar:public-days','claire.abena',now() - make_interval(days => 100 - k * 30));
    insert into loc_label(tenant_id,release_id,label_key,locale,label_text,actor) select t,r,x.word,'en-CM',x.en,'claire.abena' from (values ('facility','Health facility'),('district','Health district'),('case','Case'),('vaccine','Vaccine')) x(word,en);
    insert into loc_label(tenant_id,release_id,label_key,locale,label_text,actor) select t,r,x.word,'fr-CM',x.fr,'claire.abena' from (values ('facility','Formation sanitaire'),('district','District de santé'),('case','Cas'),('vaccine','Vaccin')) x(word,fr) where k < 3 or x.word <> 'vaccine';
    insert into loc_calendar_day(tenant_id,release_id,day,name_en,name_fr,actor) values (t,r,'2027-01-01','New Year''s Day','Jour de l’an','claire.abena'),(t,r,'2027-05-20','National Day','Fête nationale','claire.abena');
    if k < 3 then insert into loc_release_event(tenant_id,release_id,state,actor) values (t,r,'SUBMITTED','claire.abena'); insert into loc_release_event(tenant_id,release_id,state,approval_ref,actor) values (t,r,'APPROVED','approval:texts-' || k,'demo-checker'); insert into loc_release_event(tenant_id,release_id,state,actor) values (t,r,'ACTIVE','demo-checker'); end if;
  end loop;
  for i in 1..9 loop
    r := gen_random_uuid(); insert into sub_entitlement(tenant_id,entitlement_id,org_ref,plan_ref,plan_kind,sponsor_ref,contract_ref,seats,features,valid_from,valid_to,selected_by,created_at)
      values (t,r,(array['org:savannah-health-office','org:coastal-health-office','org:baobab-hospital','org:riverside-clinic','org:harbour-hospital','org:health-research-centre','org:border-health-service','org:community-health-association','org:training-school'])[i],(array['plan:complete','plan:standard','plan:research'])[1 + i % 3],case when i % 2 = 0 then 'CONTRACTED' else 'SPONSORED' end,case when i % 2 = 1 then 'sponsor:health-fund' end,case when i % 2 = 0 then 'contract:2026-' || i end,20 * i,'analytics_workspace,bulk_export',current_date - 200,current_date + case when i = 4 then 20 else 165 end,'claire.abena',now() - make_interval(days => 200 - i));
    continue when i in (8,9); insert into sub_event(tenant_id,entitlement_id,kind,decision_ref,actor) values (t,r,'APPROVED','decision:plan-' || i,'demo-checker');
    continue when i = 7; insert into sub_event(tenant_id,entitlement_id,kind,actor) values (t,r,'ACTIVATED','claire.abena');
    if i = 5 then insert into sub_event(tenant_id,entitlement_id,kind,reason_code,actor) values (t,r,'PAYMENT_LAPSED','INVOICE_OVERDUE','claire.abena'); end if;
    if i = 6 then insert into sub_event(tenant_id,entitlement_id,kind,reason_code,actor) values (t,r,'EXPIRED','PROJECT_ENDED','claire.abena'); end if;
  end loop;
  for i in 1..8 loop
    r := gen_random_uuid(); at := now() - make_interval(days => i * 15); insert into tl_request(tenant_id,request_id,organisation_ref,registration_ref,provisioned_tenant_id,controller_ref,product_entitlements,requested_by,created_at)
      values (t,r,(array['org:mountain-health-office','org:plateau-hospital','org:lakeside-clinic','org:forest-health-office','org:island-clinic','org:northern-laboratory','org:valley-hospital','org:private-kiosk'])[i],'registration:2026-' || (400 + i),gen_random_uuid(),'office:data-protection','{surveillance,immunisation}','grace.ekani',at);
    continue when i in (1,2); if i = 8 then insert into tl_event(tenant_id,request_id,state,reason_code,actor,occurred_at) values (t,r,'REJECTED','NOT_A_HEALTH_ORGANISATION','andre.nguema',at + interval '3 days'); continue; end if;
    insert into tl_event(tenant_id,request_id,state,evidence_ref,secondary_ref,actor,occurred_at) values (t,r,'VERIFIED','authority:register-extract','legal:entity-' || i,'andre.nguema',at + interval '2 days');
    continue when i = 3; insert into tl_event(tenant_id,request_id,state,evidence_ref,approved_entitlements,actor,occurred_at) values (t,r,'ACTIVE','approval:organisation-' || i,'{surveillance,immunisation}','demo-checker',at + interval '4 days');
    if i = 7 then insert into tl_event(tenant_id,request_id,state,reason_code,secondary_ref,actor,occurred_at) values (t,r,'SUSPENDED','AGREEMENT_ENDED','plan:read-only','demo-checker',now() - interval '6 days'); end if;
  end loop;
  for i in 1..7 loop
    insert into identity_event(tenant_id,event_type,subject,detail_ref,purpose,actor,occurred_at) values (t,'INVITED',people[i],'invitation:2026-' || i,'foundation_administration','claire.abena',now() - make_interval(days => 90 + i));
    insert into identity_event(tenant_id,event_type,subject,purpose,actor,occurred_at) values (t,'MFA_ENROLLED',people[i],'foundation_administration',people[i],now() - make_interval(days => 89 + i));
    insert into identity_event(tenant_id,event_type,subject,session_ref,device_ref,purpose,actor,expires_at,occurred_at) values (t,'SESSION_ISSUED',people[i],'demo-session-' || i,'demo-device-' || i,'foundation_administration',people[i],now() + interval '6 hours',now() - make_interval(hours => i));
  end loop;
  insert into identity_event(tenant_id,event_type,subject,session_ref,purpose,actor,occurred_at) values (t,'SESSION_REVOKED',people[6],'demo-session-6','foundation_administration','claire.abena',now() - interval '30 minutes');
  insert into identity_event(tenant_id,event_type,subject,purpose,actor,occurred_at) values (t,'INVITED','luc.essono','foundation_administration','claire.abena',now() - interval '2 days'),(t,'SUSPENDED','luc.essono','foundation_administration','claire.abena',now() - interval '1 day');
  for i in 1..9 loop
    b := gen_random_uuid(); insert into import_batch(tenant_id,batch_id,dataset,file_name,file_hash,row_count,error_count,uploaded_by,uploaded_at) values (t,b,(array['facilities','health_workers','population'])[1 + i % 3],(array['new-facilities','staff-list','population-estimate'])[1 + i % 3] || '-' || (10 - i) || '.csv',encode(sha256(convert_to('file' || i,'UTF8')),'hex'),20 + i * 7,case when i % 4 = 0 then 3 else 0 end,'ruth.manga',now() - make_interval(days => 20 - i * 2));
    insert into import_row(tenant_id,batch_id,row_no,line,problems) select t,b,g,'demo-row-' || g,case when i % 4 = 0 and g < 4 then 'licence_expiry:IMPORT_INVALID_DATE' end from generate_series(1,20 + i * 7) g;
    insert into import_event(tenant_id,batch_id,state,actor,occurred_at) values (t,b,case when i % 4 = 0 then 'INVALID' else 'VALIDATED' end,'ruth.manga',now() - make_interval(days => 20 - i * 2));
    if i in (1,2,3,5) then insert into import_event(tenant_id,batch_id,state,reason_code,actor) values (t,b,case when i = 3 then 'REJECTED' else 'COMMITTED' end,case when i = 3 then 'wrong_period' end,'andre.nguema'); end if;
  end loop;
  k := 0;
  for s in select snapshot_id,location_ref,base_quantity from cm_snapshot where tenant_id=t and base_quantity > 900 order by product_code,location_ref limit 8 loop
    k := k + 1; r := gen_random_uuid(); insert into cm_redistribution(tenant_id,request_id,snapshot_id,to_location_ref,base_quantity,reason_code,requested_by,requested_at) values (t,r,s.snapshot_id,'facility:55555555-5555-4555-8555-55555555000' || (1 + (right(s.location_ref,1)::int) % 4),200 + k * 10,'low_stock_nearby','paul.essomba',now() - make_interval(days => k));
    continue when k < 3; insert into cm_redistribution_response(tenant_id,request_id,decision,ref,actor) values (t,r,case when k = 5 then 'DECLINED' else 'ACCEPTED' end,'note:transfer-' || k,'demo-checker');
    continue when k in (3,4,5); insert into cm_receipt(tenant_id,request_id,receipt_ref,received_base_quantity,outcome,actor) values (t,r,'receipt:transfer-' || k,200 + k * 10 - case when k = 7 then 15 else 0 end,case when k = 7 then 'DISCREPANCY' else 'RECONCILED' end,'demo-checker');
  end loop;
  insert into cm_conversion(tenant_id,conversion_id,product_code,from_unit,base_unit,factor,proposed_by) values (t,gen_random_uuid(),'ZINC-20','BOX','UNIT',100,'paul.essomba');
  b := gen_random_uuid(); insert into cm_conversion(tenant_id,conversion_id,product_code,from_unit,base_unit,factor,proposed_by) values (t,b,'PARACETAMOL-500','BOX','UNIT',1000,'paul.essomba'); insert into cm_conversion_decision(tenant_id,conversion_id,decision,approval_ref,actor) values (t,b,'APPROVED','approval:units','demo-checker');
  insert into cm_source_pull(tenant_id,run_id,source_ref,contract_version,outcome,received,unchanged,stale,refused,actor,occurred_at) values (t,gen_random_uuid(),'store:central-pharmacy','commodity-stock-source-v1','COMPLETED',32,4,0,1,'paul.essomba',now() - interval '5 hours'),(t,gen_random_uuid(),'store:regional-depot','commodity-stock-source-v1','UNAVAILABLE',0,0,0,0,'paul.essomba',now() - interval '1 day');
  insert into cc_policy(tenant_id,policy_id,product_ref,version_label,min_c,max_c,max_minutes_outside,proposed_by) values (t,gen_random_uuid(),'vaccine:measles','demo-1',2,8,30,'fatima.oumarou');
  insert into policy_setting_proposal(tenant_id,proposal_id,setting_key,value,previous_value,reason,proposed_by,created_at) values (t,gen_random_uuid(),'supply.min-days-of-stock','45',30,'Deliveries take longer in the rainy season (invented).','claire.abena',now() - interval '1 day');
  b := gen_random_uuid(); insert into policy_setting_proposal(tenant_id,proposal_id,setting_key,value,previous_value,reason,proposed_by,created_at) values (t,b,'support.response-hours-low','48',72,'Answer simple questions sooner (invented).','claire.abena',now() - interval '60 days');
  insert into policy_setting_event(tenant_id,proposal_id,state,reason,actor,occurred_at) values (t,b,'APPROVED','Agreed with the help desk (invented).','victor.talla',now() - interval '59 days');
  b := gen_random_uuid(); insert into terminology_release(tenant_id,release_id,system_uri,version,edition,source_licence,content_sha256,imported_by,imported_at) values (t,b,'http://loinc.org','demo-1','STANDARD','licence:invented-example',encode(sha256(convert_to('loinc-demo','UTF8')),'hex'),'claire.abena',now() - interval '3 days');
  insert into terminology_code(tenant_id,release_id,code,language,display) values (t,b,'DEMO-1','en','Malaria rapid test (invented code)'),(t,b,'DEMO-2','en','Cholera culture (invented code)'),(t,b,'DEMO-3','en','Measles antibody (invented code)');
end $$;

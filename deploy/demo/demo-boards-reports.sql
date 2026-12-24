-- Invented reports and analyses for the demonstration, loaded beside demo-boards.sql, in any order: monthly facility reports, data-quality issues, indicators, official reports, exports, maps, forecasts,
-- studies, programme definitions and dashboard snapshots. No real place, person or event. Two-person rules still hold: what "demo" prepared, "demo-checker" decided.
\set ON_ERROR_STOP on

-- Twelve months of facility reports (four expected each month), one approved calendar and one waiting for a decision.
do $$
declare t uuid := '11111111-1111-4111-8111-111111111111'; rule uuid := gen_random_uuid(); i int; m int; k int; got int; f uuid; ob uuid; per date; due timestamptz; at timestamptz; season int[] := array[3,3,4,6,8,9,8,6,5,4,3,3];
begin
  insert into perf_calendar_rule(tenant_id,rule_id,first_period,expected_count,due_days,basis_ref,proposed_by) values (t,rule,to_char(now() - interval '14 months','YYYY-MM'),4,10,'demo:reporting-rule','demo');
  insert into perf_calendar_event(tenant_id,rule_id,state,approval_ref,actor) values (t,rule,'APPROVED','demo:approval','demo-checker');
  insert into perf_calendar_rule(tenant_id,rule_id,first_period,expected_count,due_days,basis_ref,proposed_by) values (t,gen_random_uuid(),to_char(now() + interval '1 month','YYYY-MM'),4,7,'demo:shorter-delay','demo');
  for m in 0..13 loop
    per := (date_trunc('month', now()) - make_interval(months => m))::date;
    due := per + interval '1 month 10 days 17 hours';
    for i in 1..4 loop
      f := ('55555555-5555-4555-8555-55555555000' || i)::uuid; ob := gen_random_uuid();
      insert into perf_obligation(tenant_id,obligation_id,facility_ref,period,expected_count,due_at,registered_by,created_at) values (t,ob,f,to_char(per,'YYYY-MM'),4,due,'demo',per + interval '1 day') on conflict do nothing;
      if not found then continue; end if;
      got := case when m = 0 then 2 when (m * 3 + i) % 11 = 0 then 0 when (m + i * 2) % 5 = 0 then 3 when (m * 2 + i) % 7 = 0 then 2 else 4 end;
      for k in 1..got loop
        at := least(per + make_interval(days => k * 7 + 2, hours => 10) + case when (m + k + i) % 9 = 0 and m > 0 then interval '32 days' else interval '0' end, now() - interval '1 hour');
        insert into perf_receipt(tenant_id,receipt_id,obligation_id,report_ref,reported_cases,quality,received_at,recorded_by) values
          (t,gen_random_uuid(),ob,'report:' || to_char(per,'YYYY-MM') || '-week-' || k,season[extract(month from per)::int] + (i * k + m) % 4,case when (m + i + k) % 13 = 0 then 'INCOMPLETE' else 'COMPLETE' end,at,'demo');
      end loop;
      if got < 4 and m between 1 and 4 then
        insert into perf_task(tenant_id,task_id,obligation_id,reason_code,assigned_to,created_by,created_at) values (t,gen_random_uuid(),ob,case when got = 0 then 'MISSING_REPORT' else 'INCOMPLETE_REPORT' end,'daniel.fotso','demo',due + interval '2 days');
      end if;
    end loop;
  end loop;
end $$;

-- Data-quality issues: what the check finds in the reports above, found month after month, most of them settled since. The identifier is the one the check itself gives to the same finding.
do $$
declare t uuid := '11111111-1111-4111-8111-111111111111'; r record; h text; id uuid; n int := 0; at timestamptz;
begin
  for r in
    select 'TIMELINESS_REPORT_OVERDUE' as rule,x.obligation_id::text as src,case when x.got = 0 then 'HIGH' else 'MEDIUM' end as sev,x.got || '/' || x.expected_count as obs,x.due_at + interval '1 day' as found,true as real
      from (select o.*,(select count(*) from perf_receipt p where p.tenant_id=o.tenant_id and p.obligation_id=o.obligation_id) as got from perf_obligation o where o.tenant_id=t) x where x.due_at < now() and x.got < x.expected_count
    union all -- found and put right earlier
    select (array['COMPLETENESS_REPORT_SHORTENED','VALIDITY_OUTDATED_DEFINITION','VALIDITY_LICENCE_EXPIRED'])[1 + g % 3],'demo:record-' || g,case when g % 3 = 1 then 'MEDIUM' else 'HIGH' end,
      (array[(20 + g % 9) || '/' || (30 + g % 5),'1<2',to_char(now() - make_interval(days => 30 + g * 9),'YYYY-MM-DD')])[1 + g % 3],now() - make_interval(days => 6 + g * 9),false from generate_series(1,34) g
    order by 5
  loop
    n := n + 1; at := least(r.found, now() - interval '3 hours');
    h := md5(t || '|' || r.rule || '|' || r.src || '|' || r.obs);
    id := (substr(h,1,12) || '3' || substr(h,14,3) || to_hex((('x' || substr(h,17,1))::bit(4)::int & 3) | 8) || substr(h,18))::uuid;
    insert into dq_issue(tenant_id,issue_id,rule_code,source_ref,severity,observed,detected_by,created_at) values (t,id,r.rule,r.src,r.sev,r.obs,'demo',at);
    if not r.real or n % 3 = 0 then insert into dq_issue_event(tenant_id,issue_id,state,owner_subject,actor,occurred_at) values (t,id,'ASSIGNED','daniel.fotso','demo',at + interval '1 hour'); end if;
    if not r.real and n % 6 <> 0 then
      insert into dq_issue_event(tenant_id,issue_id,state,correction_ref,actor,occurred_at) values (t,id,'CORRECTED','demo:correction-' || n,'daniel.fotso',at + interval '2 hours');
      if n % 9 <> 0 then insert into dq_issue_event(tenant_id,issue_id,state,actor,occurred_at) values (t,id,'RESOLVED','demo-checker',at + interval '3 hours'); end if;
    end if;
  end loop;
end $$;

-- Six indicators: four published with a value for each of the last twelve months, one with its values withheld, one still a draft.
do $$
declare t uuid := '11111111-1111-4111-8111-111111111111'; a record; ind uuid; s uuid; m int; num bigint; den bigint; per date; src text; g uuid;
begin
  for a in select * from (values
    (1,'malaria-test-positivity','Malaria tests that are positive','MALARIA_TESTED_POSITIVE','MALARIA_TESTED','PERCENT','% of tests','PUBLISHED',78,120),
    (2,'malaria-deaths-per-1000','Malaria deaths per 1,000 confirmed cases','MALARIA_DEATHS','MALARIA_CONFIRMED_CASES','PER_1000','per 1,000 cases','PUBLISHED',9,1000),
    (3,'notifications-on-time','Notifications sent on time','SURVEILLANCE_NOTIFICATIONS_ON_TIME','SURVEILLANCE_SIGNALS_CLASSIFIED','PERCENT','% of cases','PUBLISHED',86,140),
    (4,'doses-per-person','Doses given per 100 people followed','IMMUNISATION_ACTIVE_DOSES','IMMUNISATION_PEOPLE','PERCENT','per 100 people','PUBLISHED',150,310),
    (5,'notifications-overdue','Notifications that are overdue','SURVEILLANCE_NOTIFICATIONS_OVERDUE','SURVEILLANCE_SIGNALS_CLASSIFIED','PERCENT','% of cases','DRAFT',0,0),
    (6,'malaria-tested','Suspected malaria cases that were tested','MALARIA_TESTED','SURVEILLANCE_SIGNALS_CLASSIFIED','PERCENT','% of cases','DRAFT',0,0)) as v(n,key,name,num,den,scale,unit,state,base,size) loop
    ind := gen_random_uuid();
    insert into ni_indicator(tenant_id,indicator_id,indicator_key,version,name,numerator_key,denominator_key,scale,unit,provenance,formula_hash,created_by,created_at)
      values (t,ind,a.key,1,a.name,a.num,a.den,a.scale,a.unit,'Invented definition for the demonstration, not an official indicator',md5(a.key) || md5(a.name),'demo',now() - make_interval(months => 13,days => a.n));
    insert into ni_fixture(tenant_id,indicator_id,fixture_id,label,numerator,denominator,expected_status,expected_value,created_by) values
      (t,ind,gen_random_uuid(),'A quarter',25,100,'VALUE',case when a.scale = 'PERCENT' then 25 else 250 end,'demo'),(t,ind,gen_random_uuid(),'Nothing to divide by',5,0,'UNDEFINED',null,'demo');
    if a.state = 'DRAFT' then continue; end if;
    insert into ni_indicator_event(tenant_id,indicator_id,state,approval_ref,actor) values (t,ind,'PUBLISHED','demo:approval','demo-checker');
    src := split_part(a.num,'_',1);
    for m in 1..12 loop
      per := (date_trunc('month', now()) - make_interval(months => m))::date; s := gen_random_uuid();
      den := a.size + (m * 17 + a.n * 5) % 60; num := round(den * (a.base + (m * 7 + a.n * 3) % 11 - 5) / (case when a.scale = 'PERCENT' then 100.0 else 1000.0 end));
      if a.n = 2 and num < 5 then insert into ni_snapshot(tenant_id,snapshot_id,indicator_id,period,status,definition_hash,small_cell_threshold,generated_by) values (t,s,ind,to_char(per,'YYYY-MM'),'SUPPRESSED',repeat('a',64),5,'demo');
      else insert into ni_snapshot(tenant_id,snapshot_id,indicator_id,period,status,numerator,denominator,excluded,result_value,definition_hash,small_cell_threshold,generated_by)
        values (t,s,ind,to_char(per,'YYYY-MM'),'VALUE',num,den,0,round((case when a.scale = 'PERCENT' then 100.0 else 1000.0 end) * num / den,1),repeat('a',64),5,'demo'); end if;
      insert into ni_snapshot_source(tenant_id,snapshot_id,source,last_received,freshness) values (t,s,src,now() - interval '5 hours','FRESH');
    end loop;
  end loop;
end $$;

-- Official reports over the test route, exports of report figures, and dashboard snapshots: the last months in every stage of their work.
do $$
declare t uuid := '11111111-1111-4111-8111-111111111111'; map uuid := gen_random_uuid(); ou uuid := gen_random_uuid(); r uuid; e uuid; m int; k int; per text; at timestamptz; st text; steps text[]; s text; v bigint; prior uuid;
  keys text[] := array['SURVEILLANCE_SIGNALS_CLASSIFIED','SURVEILLANCE_NOTIFICATIONS_ON_TIME','SURVEILLANCE_NOTIFICATIONS_OVERDUE','MALARIA_CONFIRMED_CASES','MALARIA_TESTED','MALARIA_TESTED_POSITIVE','MALARIA_DEATHS','IMMUNISATION_PEOPLE','IMMUNISATION_ACTIVE_DOSES'];
  base int[] := array[34,9,3,26,31,25,0,96,171];
begin
  insert into gr_mapping(tenant_id,mapping_id,version_label,recipient_ref,proposed_by) values (t,map,'Monthly report 2026','mock:accept','demo');
  insert into gr_mapping_event(tenant_id,mapping_id,state,actor,approval_ref) values (t,map,'APPROVED','demo-checker','demo:approval');
  foreach s in array keys loop insert into gr_mapping_element(tenant_id,mapping_id,indicator_key,element_ref) values (t,map,s,'DEMO_' || s); end loop;
  r := gen_random_uuid();
  insert into gr_mapping(tenant_id,mapping_id,version_label,recipient_ref,proposed_by) values (t,r,'Monthly report 2027','mock:accept','demo');
  insert into gr_mapping_element(tenant_id,mapping_id,indicator_key,element_ref) values (t,r,'MALARIA_CONFIRMED_CASES','DEMO_MALARIA'),(t,r,'IMMUNISATION_PEOPLE','DEMO_PEOPLE');
  insert into gr_org_unit_map(tenant_id,map_id,recipient_ref,source_ref,external_org_unit,version,basis_ref,proposed_by) values (t,ou,'mock:accept','orgunit:national','DEMO-COUNTRY',1,'demo:code-list','demo');
  insert into gr_org_unit_map_event(tenant_id,map_id,state,actor,approval_ref) values (t,ou,'APPROVED','demo-checker','demo:approval');
  for k in 1..4 loop
    ou := gen_random_uuid();
    insert into gr_org_unit_map(tenant_id,map_id,recipient_ref,source_ref,external_org_unit,version,basis_ref,proposed_by) values (t,ou,'mock:accept','facility:55555555-5555-4555-8555-55555555000' || k,'DEMO-CENTRE-' || k,1,'demo:code-list','demo');
    if k < 4 then insert into gr_org_unit_map_event(tenant_id,map_id,state,actor,approval_ref) values (t,ou,'APPROVED','demo-checker','demo:approval'); end if;
  end loop;
  for m in reverse 11..1 loop
    per := to_char(now() - make_interval(months => m),'YYYY-MM'); at := date_trunc('month', now()) - make_interval(months => m - 1) + interval '4 days 9 hours'; r := gen_random_uuid();
    steps := case m when 1 then array['DRAFT','VALIDATED'] when 2 then array['DRAFT','VALIDATED','APPROVED','SENT'] when 5 then array['DRAFT','VALIDATED','APPROVED','SEND_FAILED'] when 8 then array['DRAFT','VALIDATION_FAILED'] else array['DRAFT','VALIDATED','APPROVED','SENT','ACCEPTED'] end;
    insert into gr_report(tenant_id,report_id,mapping_id,recipient_ref,period,org_unit_ref,due_at,version,prepared_by,created_at,external_org_unit) values (t,r,map,'mock:accept',per,'orgunit:national',at + interval '11 days',1,'demo',at,'DEMO-COUNTRY');
    for k in 1..9 loop insert into gr_report_value(tenant_id,report_id,indicator_key,element_ref,value) values (t,r,keys[k],'DEMO_' || keys[k],case when m = 8 and k = 5 then null else base[k] + (m * k * 3) % 11 end); end loop;
    insert into gr_report_roster(tenant_id,report_id,expected,complete,not_registered,missing_codes) values (t,r,6,case when m = 1 then 3 else 4 end,2,array['SYN-REAL-01','SYN-REAL-02']);
    for k in 1..array_length(steps,1) loop insert into gr_report_event(tenant_id,report_id,state,actor,occurred_at) values (t,r,steps[k],case when steps[k] = 'APPROVED' then 'demo-checker' else 'demo' end,least(at + make_interval(hours => k * 7),now())); end loop;
    if 'SENT' = any(steps) or 'SEND_FAILED' = any(steps) then
      insert into gr_attempt(tenant_id,attempt_id,report_id,http_status,receipt_ref,imported,ignored,conflicts,sent_by,occurred_at,updated,outcome)
        values (t,gen_random_uuid(),r,case when m = 5 then 503 else 200 end,case when m = 5 then null else 'TEST-RECEIPT-' || per end,case when m = 5 then null else 9 end,case when m = 5 then null else 0 end,case when m = 5 then null else 0 end,'demo',least(at + interval '28 hours',now()),0,case when m = 5 then 'REFUSED' else 'SENT' end);
    end if;
    -- The same month as an export of report figures.
    e := gen_random_uuid(); st := case m when 1 then 'DRAFT' when 2 then 'APPROVED' when 3 then 'SENT' when 6 then 'SEND_FAILED' when 9 then 'REJECTED' else 'RECONCILED' end;
    insert into ex_export(tenant_id,export_id,period,recipient_ref,indicator_set,definition_hash,revision,created_by,created_at) values (t,e,per,case when m = 6 then 'mock:down' else 'mock:ok' end,'governed-figures',repeat('c',64),1,'demo',at);
    for k in 1..9 loop v := base[k] + (m * k * 3) % 11; insert into ex_export_figure(tenant_id,export_id,indicator_key,figure_value,status) values (t,e,keys[k],case when v < 5 then null else v end,case when v < 5 then 'SUPPRESSED' else 'OK' end); end loop;
    insert into ex_export_source(tenant_id,export_id,source,last_received,freshness) values (t,e,'SURVEILLANCE',at - interval '3 hours','FRESH'),(t,e,'MALARIA',at - interval '5 hours','FRESH'),(t,e,'IMMUNISATION',at - interval '8 hours','FRESH');
    if st = 'REJECTED' then insert into ex_export_event(tenant_id,export_id,state,reference,actor,occurred_at) values (t,e,'REJECTED','demo:incomplete','demo-checker',at + interval '1 day');
    elsif st <> 'DRAFT' then
      insert into ex_export_event(tenant_id,export_id,state,reference,actor,occurred_at) values (t,e,'APPROVED','demo:approval','demo-checker',at + interval '1 day');
      if st <> 'APPROVED' then
        insert into ex_attempt(tenant_id,attempt_id,export_id,http_status,occurred_at) values (t,gen_random_uuid(),e,case when st = 'SEND_FAILED' then 503 else 202 end,at + interval '2 days');
        insert into ex_export_event(tenant_id,export_id,state,actor,occurred_at) values (t,e,case when st = 'SEND_FAILED' then 'SEND_FAILED' else 'SENT' end,'demo',at + interval '2 days');
      end if;
      if st = 'RECONCILED' then insert into ex_export_event(tenant_id,export_id,state,reference,actor,occurred_at) values (t,e,'RECONCILED','receipt:' || per,'demo',at + interval '3 days'); end if;
    end if;
    if m <= 6 then
      prior := gen_random_uuid();
      insert into dash_snapshot(tenant_id,snapshot_id,definition_version,recipient_ref,small_cell_threshold,generated_by,created_at,period_from,period_to) values (t,prior,'v1','demo:health-authority',5,'demo',at,per,per);
      for k in 1..9 loop v := base[k] + (m * k * 3) % 11; insert into dash_snapshot_figure(tenant_id,snapshot_id,indicator_key,figure_value,status) values (t,prior,keys[k],case when v < 5 then null else v end,case when v < 5 then 'SUPPRESSED' else 'OK' end); end loop;
      insert into dash_snapshot_feed(tenant_id,snapshot_id,source,last_received,freshness) values (t,prior,'SURVEILLANCE',at - interval '3 hours','FRESH'),(t,prior,'MALARIA',at - interval '5 hours','FRESH'),(t,prior,'IMMUNISATION',at - interval '8 hours','FRESH');
      if m > 1 then insert into dash_snapshot_event(tenant_id,snapshot_id,state,limits_acknowledged,approval_ref,actor,occurred_at) values (t,prior,case when m = 4 then 'REJECTED' else 'APPROVED' end,false,'demo:approval','demo-checker',at + interval '1 day'); end if;
      if m in (2,3,5) then insert into dash_export(tenant_id,snapshot_id,exported_by,exported_at) values (t,prior,'demo',at + interval '2 days'); end if;
    end if;
  end loop;
end $$;

-- Maps of cases by district and region, over areas only; earlier estimates and a projection of the population.
do $$
declare t uuid := '11111111-1111-4111-8111-111111111111'; geo uuid := '44444444-4444-4444-8444-444444444441'; pop uuid; s uuid; q int; from_day date; to_day date; lvl text; auth text; eff date; v uuid; y int := extract(year from now())::int; a record;
begin
  for q in 1..3 loop -- the two years before, and next year as a projection that waits for a decision
    v := gen_random_uuid();
    insert into pop_version(tenant_id,version_id,reference_year,kind,source,method,projection_method,confidence_level,content_hash,line_count,created_by,created_at) values (t,v,case when q = 3 then y + 1 else y - q end,case when q = 3 then 'PROJECTION' else 'ESTIMATE' end,
      case when q = 3 then 'Invented projection' else 'Invented estimate ' || (y - q) end,'Invented counts for the demonstration',case when q = 3 then 'Growth of 2.6 percent a year, invented' end,95,repeat('d',63) || q,10,'demo',now() - make_interval(days => 400 - q * 100));
    if q = 1 then pop := v; end if; -- last year's estimate is the population the maps divide by
    for a in select area_code,band as age_band,people as population from (values ('SYN-DASH-R1','all',61200),('SYN-DASH-R2','all',24600),('SYN-DASH-D1','all',38900),('SYN-DASH-D2','all',22300),('SYN-DASH-D3','all',24600),('SYN-DASH-R1','0-4',1040),('SYN-DASH-R2','0-4',335),('SYN-DASH-D1','0-4',690),('SYN-DASH-D2','0-4',350),('SYN-DASH-D3','0-4',335)) as p(area_code,band,people) loop
      insert into pop_line(tenant_id,version_id,area_code,age_band,sex,population,ci_lower,ci_upper) values (t,v,a.area_code,a.age_band,'all',round(a.population * power(1.026,case when q = 3 then 1 else -q end)),round(a.population * 0.9),round(a.population * 1.1));
    end loop;
    insert into pop_version_geography(tenant_id,version_id,geography_version_id) values (t,v,geo);
    if q < 3 then insert into pop_event(tenant_id,version_id,state,approval_ref,actor) values (t,v,'APPROVED','demo:approval','demo-checker'); end if;
  end loop;
  select authority_ref,effective_from into auth,eff from geography_version where tenant_id=t and version_id=geo;
  for q in 0..3 loop
    foreach lvl in array array['DISTRICT','REGION'] loop
      s := gen_random_uuid(); from_day := (date_trunc('month', now()) - make_interval(months => 3 * q + 3))::date; to_day := (from_day + interval '3 months')::date - 1;
      insert into map_snapshot(tenant_id,snapshot_id,geography_version_id,geography_authority_ref,geography_effective_from,area_level,indicator_ref,condition_code,period_start,period_end,population_year,small_count_threshold,definition_hash,unmapped_signals,source_watermark,created_by,created_at)
        values (t,s,geo,auth,eff,lvl,'CASE_SIGNALS_CLASSIFIED','B50',from_day,to_day,y - 1,5,repeat('b',64),0,least(to_day + interval '20 hours',now()),'demo',now() - make_interval(days => q * 90 + 2,hours => case when lvl = 'REGION' then 3 else 1 end));
      insert into map_cell(tenant_id,snapshot_id,area_code,area_name,numerator,denominator,denominator_ref,rate_per_100k,reporting_facilities,status)
        select t,s,z.code,z.name,case when z.n >= 5 then z.n end,z.people,case when z.people is not null then pop end,case when z.n >= 5 and z.people is not null then round(z.n * 100000.0 / z.people,2) end,z.centres,
          case when z.n is null then 'NOT_AVAILABLE' when z.n < 5 then 'SUPPRESSED' when z.people is null then 'UNDEFINED' else 'OK' end
        from (select g.code,g.name,
            (select nullif(count(distinct l.facility_ref),0) from facility_submission l join geography_unit h on h.tenant_id=l.tenant_id and h.version_id=geo and h.code=l.geography_code left join geography_unit d on d.tenant_id=h.tenant_id and d.version_id=geo and d.code=h.parent_code where l.tenant_id=t and (h.parent_code=g.code or d.parent_code=g.code)) as reach,
            (select p.population from pop_line p where p.tenant_id=t and p.version_id=pop and p.area_code=g.code and p.age_band='all' and p.sex='all') as people,
            (select count(distinct l.facility_ref) from facility_submission l join geography_unit h on h.tenant_id=l.tenant_id and h.version_id=geo and h.code=l.geography_code left join geography_unit d on d.tenant_id=h.tenant_id and d.version_id=geo and d.code=h.parent_code where l.tenant_id=t and (h.parent_code=g.code or d.parent_code=g.code))::int as centres,
            case when exists(select 1 from facility_submission l join geography_unit h on h.tenant_id=l.tenant_id and h.version_id=geo and h.code=l.geography_code left join geography_unit d on d.tenant_id=h.tenant_id and d.version_id=geo and d.code=h.parent_code where l.tenant_id=t and (h.parent_code=g.code or d.parent_code=g.code))
              then (select count(*) from case_signal c join facility_submission l on l.tenant_id=c.tenant_id and l.facility_ref=c.facility_id join geography_unit h on h.tenant_id=l.tenant_id and h.version_id=geo and h.code=l.geography_code left join geography_unit d on d.tenant_id=h.tenant_id and d.version_id=geo and d.code=h.parent_code
                where c.tenant_id=t and c.condition_code='B50' and c.event_time >= from_day and c.event_time < to_day + 1 and (h.parent_code=g.code or d.parent_code=g.code)) end as n
          from geography_unit g where g.tenant_id=t and g.version_id=geo and g.level=lvl) z;
      if q > 0 or lvl = 'REGION' then insert into map_event(tenant_id,snapshot_id,state,reference,actor) values (t,s,'APPROVED','demo:approval','demo-checker'); end if;
      if q > 1 then insert into map_event(tenant_id,snapshot_id,state,reference,actor) values (t,s,'EXPORTED','demo:health-authority','demo'); end if;
    end loop;
  end loop;
end $$;

-- Forecasts: two models in use and one waiting, five years of invented monthly history, four runs, three of them compared with what then happened.
do $$
declare t uuid := '11111111-1111-4111-8111-111111111111'; ser uuid[] := array[gen_random_uuid(),gen_random_uuid()]; model uuid[] := array[gen_random_uuid(),gen_random_uuid(),gen_random_uuid()]; r uuid; i int; k int; n int; vals text; pts text; lo text; hi text; act text; mae numeric; season int[] := array[18,17,22,34,47,55,49,36,29,24,19,17];
  first date := (date_trunc('month', now()) - interval '60 months')::date; key text; p numeric; a numeric; err numeric; inside int; tol numeric;
begin
  for i in 1..2 loop
    key := (array['MALARIA_CONFIRMED_CASES','IMMUNISATION_PEOPLE'])[i];
    select string_agg(to_char(case when i = 1 then season[extract(month from first + make_interval(months => g))::int] + (g * 7) % 5 else 82 + (g * 11) % 17 + g / 6 end,'FM9990.0'),',' order by g) into vals from generate_series(0,59) g;
    insert into fc_series(tenant_id,series_id,indicator_key,source,unit,season_length,first_period,description,value_text,point_count,missing_count,completeness_percent,source_watermark,content_hash,created_by) values
      (t,ser[i],key,(array['MALARIA','IMMUNISATION'])[i],'MONTH',12,first,(array['Confirmed malaria by month, five invented years','People vaccinated by month, five invented years'])[i],vals,60,0,100,now() - interval '1 day',md5('s' || i) || md5(key),'demo');
  end loop;
  for i in 1..3 loop
    key := (array['MALARIA_CONFIRMED_CASES','IMMUNISATION_PEOPLE','MALARIA_TESTED'])[i]; tol := (array[6,9,8])[i];
    insert into fc_model(tenant_id,model_id,model_key,model_version,indicator_key,season_length,max_horizon,purpose,inputs,assumptions,known_limits,holdout_start,holdout_end,validation_mae,validation_coverage,validation_note,tolerance_mae,content_hash,created_by,created_at)
      values (t,model[i],(array['seasonal-mean','seasonal-naive','seasonal-mean'])[i],'1.0.0',key,12,6,'Help to plan stock for the next months (demonstration)','One value for each month, five years','The season repeats from year to year','Does not see an outbreak coming. Not for decisions about one patient.',
        (now() - interval '14 months')::date,(now() - interval '3 months')::date,(array[3.4,5.1,4.2])[i],(array[83.3,75.0,83.3])[i],'Compared with twelve invented months kept aside',tol,md5('m' || i) || md5(key),'demo',now() - make_interval(days => 120 - i * 20));
    if i < 3 then insert into fc_model_event(tenant_id,model_id,state,approval_ref,actor) values (t,model[i],'APPROVED','demo:approval','demo-checker'); end if;
  end loop;
  for n in 1..5 loop
    i := case when n in (2,5) then 2 else 1 end; r := gen_random_uuid(); pts := ''; lo := ''; hi := ''; act := ''; err := 0; inside := 0; tol := (array[6,9])[i];
    for k in 1..6 loop
      p := case when i = 1 then season[extract(month from now() + make_interval(months => k - 1))::int] + 2 else 100 + k * 2 end; a := p + ((n * 5 + k * 3) % 9 - 4) * case when n = 2 then 3 else 1 end;
      pts := pts || case when k > 1 then ',' else '' end || to_char(p,'FM990.0'); lo := lo || case when k > 1 then ',' else '' end || to_char(greatest(0,p - 6 - k),'FM990.0'); hi := hi || case when k > 1 then ',' else '' end || to_char(p + 6 + k,'FM990.0'); act := act || case when k > 1 then ',' else '' end || to_char(a,'FM990.0');
      err := err + abs(a - p); if abs(a - p) <= 6 + k then inside := inside + 1; end if;
    end loop;
    insert into fc_run(tenant_id,run_id,model_id,series_id,model_key,model_version,horizon,level_percent,point_text,lower_text,upper_text,input_points,completeness_percent,source_watermark,series_hash,disclaimer_code,content_hash,created_by,created_at)
      values (t,r,model[i],ser[i],(array['seasonal-mean','seasonal-naive'])[i],'1.0.0',6,80,pts,lo,hi,60,100,now() - interval '1 day',md5('s' || i) || md5((array['MALARIA_CONFIRMED_CASES','IMMUNISATION_PEOPLE'])[i]),'NOT_GUIDANCE',md5(r::text) || md5(pts),'demo',now() - make_interval(days => 40 - n * 8,hours => 1));
    if n <= 3 then insert into fc_monitoring(tenant_id,monitoring_id,run_id,model_id,actual_text,mae,interval_coverage,tolerance_mae,exceeds_tolerance,content_hash,recorded_by) values (t,gen_random_uuid(),r,model[i],act,round(err / 6,4),round(100.0 * inside / 6,1),tol,err / 6 > tol,md5(act) || md5(r::text),'demo'); end if;
  end loop;
end $$;

-- Studies on totals only, their prepared outputs, and two evaluations.
do $$
declare t uuid := '11111111-1111-4111-8111-111111111111'; a record; q uuid; o uuid; m int; at timestamptz; per text; k text; ev uuid; st text;
begin
  for a in select * from (values
    (1,'Seasonal malaria and rainfall','Do confirmed cases of malaria rise in the same months each year?',array['MALARIA_CONFIRMED_CASES','MALARIA_TESTED'],'APPROVED',210),
    (2,'Vaccination follow-up in two regions','How many people come back for the next dose?',array['IMMUNISATION_PEOPLE','IMMUNISATION_ACTIVE_DOSES'],'APPROVED',24),
    (3,'Time from case to notification','Are cases notified within the legal time?',array['SURVEILLANCE_SIGNALS_CLASSIFIED','SURVEILLANCE_NOTIFICATIONS_ON_TIME'],'PROPOSED',300),
    (4,'Testing before treatment','What share of suspected malaria is tested first?',array['MALARIA_TESTED','MALARIA_TESTED_POSITIVE'],'PROPOSED',330),
    (5,'Deaths after late treatment','Can totals alone answer this question?',array['MALARIA_DEATHS'],'REJECTED',120)) as v(n,title,question,vars,state,days) loop
    q := gen_random_uuid(); at := now() - make_interval(days => 100 - a.n * 15);
    insert into rs_request(tenant_id,request_id,title,research_question,protocol_ref,ethics_ref,data_use_agreement_ref,recipient_ref,retention_days,expires_on,content_hash,created_by,created_at)
      values (t,q,a.title,a.question,'demo:protocol-' || a.n,'demo:ethics-' || a.n,'demo:agreement-' || a.n,'mock:ok',365,current_date + a.days,md5(a.title) || md5(a.question),'demo',at);
    foreach k in array a.vars loop insert into rs_request_variable(tenant_id,request_id,variable_key) values (t,q,k); end loop;
    if a.state = 'PROPOSED' then continue; end if;
    insert into rs_request_event(tenant_id,request_id,state,approval_ref,actor,occurred_at) values (t,q,a.state,'demo:decision','demo-checker',at + interval '3 days');
    if a.state = 'REJECTED' then continue; end if;
    for m in 1..3 loop
      o := gen_random_uuid(); per := to_char(now() - make_interval(months => m),'YYYY-MM'); st := case m when 1 then 'DRAFT' when 2 then 'SENT' else 'RECONCILED' end;
      insert into rs_output(tenant_id,output_id,request_id,period,level,definition_hash,content_hash,created_by,created_at) values (t,o,q,per,'AGGREGATE',repeat('e',64),md5(o::text) || md5(per),'demo',at + make_interval(days => 5 + (3 - m) * 6));
      foreach k in array a.vars loop insert into rs_output_figure(tenant_id,output_id,variable_key,figure_value,status) values (t,o,k,30 + (m * 7 + length(k)) % 40,'OK'); end loop;
      insert into rs_output_source(tenant_id,output_id,source,last_received,freshness) values (t,o,split_part(a.vars[1],'_',1),at + interval '4 days','FRESH');
      if st <> 'DRAFT' then
        insert into rs_output_event(tenant_id,output_id,state,reference,actor) values (t,o,'APPROVED','demo:approval','demo-checker');
        insert into rs_attempt(tenant_id,attempt_id,output_id,http_status) values (t,gen_random_uuid(),o,202);
        insert into rs_output_event(tenant_id,output_id,state,actor) values (t,o,'SENT','demo');
      end if;
      if st = 'RECONCILED' then insert into rs_output_event(tenant_id,output_id,state,reference,actor) values (t,o,'RECONCILED','receipt:' || per,'demo'); end if;
    end loop;
  end loop;
  for a in select * from (values (1,'malaria-testing','Did testing change after new test kits arrived?','malaria-test-positivity','In the invented figures, the share of positive tests stayed between 73 and 83 percent.','APPROVED'),
    (2,'notification-delay','Are more cases notified on time than last year?','notifications-on-time','In the invented figures, about 86 percent are on time. The reason is not known.','PROPOSED')) as v(n,key,question,ind,findings,state) loop
    ev := gen_random_uuid();
    insert into rs_evaluation(tenant_id,evaluation_id,evaluation_key,version,question,comparison_start,comparison_end,findings,content_hash,created_by,created_at)
      values (t,ev,a.key,1,a.question,to_char(now() - interval '12 months','YYYY-MM'),to_char(now() - interval '1 month','YYYY-MM'),a.findings,md5(a.key) || md5(a.findings),'demo',now() - make_interval(days => 30 - a.n * 5));
    insert into rs_evaluation_indicator(tenant_id,evaluation_id,indicator_id) select t,ev,indicator_id from ni_indicator where tenant_id=t and indicator_key=a.ind and version=1;
    if a.state = 'APPROVED' then insert into rs_evaluation_event(tenant_id,evaluation_id,state,approval_ref,actor) values (t,ev,'APPROVED','demo:approval','demo-checker'); end if;
  end loop;
end $$;

-- Programme definitions: malaria in force, its next version signed, cholera with a sample case that fails.
do $$
declare t uuid := '11111111-1111-4111-8111-111111111111'; a record; pk uuid; run uuid; wf uuid; pol uuid; s text; bad boolean;
begin
  select def_id into wf from wf_definition where tenant_id=t and workflow_key='pack-seed-flow' and version=1;
  for a in select * from (values
    ('malaria','2025.1','B50',array['FIXTURES_PASSED','CLINICALLY_SIGNED','AUTHORITY_APPROVED','ACTIVE','RETIRED'],false),
    ('malaria','2026.1','B50',array['FIXTURES_PASSED','CLINICALLY_SIGNED','AUTHORITY_APPROVED','ACTIVE'],false),
    ('malaria','2027.1','B50',array['FIXTURES_PASSED','CLINICALLY_SIGNED'],false),
    ('cholera','2026.1','A00',array['FIXTURES_PASSED','CLINICALLY_SIGNED','AUTHORITY_APPROVED','ACTIVE'],false),
    ('cholera','2027.1','A00',array[]::text[],true)) as v(prog,ver,code,steps,fails) loop
    select policy_id into pol from case_policy where tenant_id=t and disease_code=a.code and legal_basis='demo:basis' limit 1;
    pk := gen_random_uuid(); run := gen_random_uuid(); bad := a.fails;
    insert into pk_pack(tenant_id,pack_id,programme_ref,version_label,environment,case_policy_id,workflow_def_id,report_policy_ref,authored_by,created_at) values (t,pk,a.prog,a.ver,'SYNTHETIC',pol,wf,'demo:monthly-report','demo',now() - make_interval(days => case when a.ver = '2025.1' then 500 when a.ver = '2026.1' then 380 else 20 end));
    insert into pk_fixture(tenant_id,pack_id,fixture_id,label,code_system,code_version,condition_code,hours_to_notify,expect_match,expect_on_time) values
      (t,pk,'on-time','Case notified the same day','ICD-10-WHO','2019',a.code,6,true,true),(t,pk,'late','Case notified after a week','ICD-10-WHO','2019',a.code,168,true,false),(t,pk,'other','Another disease','ICD-10-WHO','2019','J10',6,false,null);
    insert into pk_fixture_run(tenant_id,run_id,pack_id,total,failed,passed,run_by) values (t,run,pk,3,case when bad then 1 else 0 end,not bad,'demo');
    insert into pk_fixture_result(tenant_id,run_id,fixture_id,passed,actual_match,actual_on_time) values (t,run,'on-time',true,true,true),(t,run,'late',not bad,true,bad),(t,run,'other',true,false,null);
    foreach s in array a.steps loop
      insert into pk_pack_event(tenant_id,pack_id,state,approval_ref,actor,effective_from,effective_to) values (t,pk,s,case when s <> 'FIXTURES_PASSED' then 'demo:approval' end,case s when 'FIXTURES_PASSED' then 'demo' when 'CLINICALLY_SIGNED' then 'demo-clinician' else 'demo-checker' end,
        case when s = 'ACTIVE' then case when a.ver = '2025.1' then current_date - 480 else current_date - 360 end end,case when s = 'RETIRED' then current_date - 361 end);
    end loop;
  end loop;
end $$;

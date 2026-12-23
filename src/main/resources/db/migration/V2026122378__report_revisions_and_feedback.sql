-- MS-36: a facility answers feedback by sending a corrected version of its report or by explaining; the first version stays. A sender may state how many records a report holds, so a shortened one is found.
alter table perf_receipt add column stated_records integer check(stated_records >= 0), add column received_records integer check(received_records >= 0);
create table perf_receipt_revision (
 tenant_id uuid not null, seq bigint generated always as identity, revision_id uuid not null, receipt_id uuid not null, report_ref varchar(200) not null,
 reported_cases integer not null check(reported_cases >= 0), quality varchar(12) not null check(quality in ('COMPLETE','INCOMPLETE')), zero_confirmed boolean,
 stated_records integer check(stated_records >= 0), received_records integer check(received_records >= 0), reason_code varchar(100) not null, recorded_by varchar(255) not null,
 received_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,revision_id), foreign key(tenant_id,receipt_id) references perf_receipt(tenant_id,receipt_id)
);
create index perf_receipt_revision_ref on perf_receipt_revision(tenant_id,receipt_id,seq);
alter table perf_receipt_revision enable row level security;
alter table perf_receipt_revision force row level security;
create policy perf_receipt_revision_scoped_select on perf_receipt_revision for select using (tenant_id=nullif(current_setting('medisentria.tenant_id',true),'')::uuid);
create policy perf_receipt_revision_scoped_insert on perf_receipt_revision for insert with check (tenant_id=nullif(current_setting('medisentria.tenant_id',true),'')::uuid);
create trigger immutable_perf_receipt_revision before update or delete on perf_receipt_revision for each row execute function deny_evidence_mutation();
grant select, insert on public.perf_receipt_revision to medisentria_runtime;

-- Each received report as it stands now: the latest version's content, and the day the first version arrived (which decides whether it was on time). Row security of the caller applies.
create view perf_receipt_now with (security_invoker = true) as
 select r.tenant_id,r.seq,r.receipt_id,r.obligation_id,coalesce(v.report_ref,r.report_ref) as report_ref,coalesce(v.reported_cases,r.reported_cases) as reported_cases,coalesce(v.quality,r.quality) as quality,r.received_at,
  case when v.seq is null then r.zero_confirmed else v.zero_confirmed end as zero_confirmed,case when v.seq is null then r.stated_records else v.stated_records end as stated_records,
  case when v.seq is null then r.received_records else v.received_records end as received_records,
  (select count(*) from perf_receipt_revision k where k.tenant_id=r.tenant_id and k.receipt_id=r.receipt_id)::int as revisions
 from perf_receipt r left join lateral (select x.* from perf_receipt_revision x where x.tenant_id=r.tenant_id and x.receipt_id=r.receipt_id order by x.seq desc limit 1) v on true;
grant select on public.perf_receipt_now to medisentria_runtime;

alter table perf_task_event add column explanation varchar(100);
alter table perf_task_event add constraint perf_task_event_explanation_check check(explanation is null or state='DONE');

alter table dq_issue drop constraint dq_issue_rule_code_check;
alter table dq_issue add constraint dq_issue_rule_code_check check(rule_code in ('TIMELINESS_REPORT_OVERDUE','VALIDITY_LICENCE_EXPIRED','COMPLETENESS_REPORT_SHORTENED','VALIDITY_OUTDATED_DEFINITION'));

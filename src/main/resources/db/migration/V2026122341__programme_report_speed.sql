-- Programme reports read whole episodes, facilities and months in single statements. These are the joins and "latest received" reads that had no index.
create index episode_signal_link_episode on episode_signal_link(tenant_id,episode_id,seq);
create index episode_correction_episode on episode_correction(tenant_id,episode_id,seq);
create index malaria_reconciliation_record on malaria_reconciliation(tenant_id,record_id,seq);
create index case_signal_happened on case_signal(tenant_id,event_time);
create index imm_dose_given on imm_dose(tenant_id,administered_at);
create index perf_obligation_period on perf_obligation(tenant_id,period);
create index perf_task_obligation on perf_task(tenant_id,obligation_id);
create index perf_task_event_task on perf_task_event(tenant_id,task_id,seq);
create index case_signal_event_occurred on case_signal_event(tenant_id,occurred_at);
create index malaria_evidence_recorded on malaria_evidence(tenant_id,recorded_at);
create index malaria_record_created on malaria_record(tenant_id,created_at,record_id);
create index imm_dose_created on imm_dose(tenant_id,created_at);
create index disease_episode_opened on disease_episode(tenant_id,opened_at,episode_id);

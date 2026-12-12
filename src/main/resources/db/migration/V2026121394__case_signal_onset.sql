-- MS-06 symptom onset date. Captured once with the case signal (case_signal stays immutable); validated by the service: never in the future and never after the
-- report (evidence) date. Null means the onset is unknown: outbreak windows then fall back to the episode report date and the epidemic curve counts it separately.
alter table case_signal add column onset_date date;
alter table case_signal add constraint case_signal_onset_not_after_event check (onset_date is null or onset_date <= (event_time at time zone 'UTC')::date);

-- MS-05: the first hours of a day in countries east of Greenwich are still the day before in UTC, so a case reported just after midnight with onset "today" was refused here.
-- The service applies the exact rule on the country's clock (ONSET_AFTER_REPORT). The database keeps a backstop that is right in every time zone: never more than the next UTC day.
alter table case_signal drop constraint case_signal_onset_not_after_event;
alter table case_signal add constraint case_signal_onset_not_after_event check (onset_date is null or onset_date <= (event_time at time zone 'UTC')::date + 1);

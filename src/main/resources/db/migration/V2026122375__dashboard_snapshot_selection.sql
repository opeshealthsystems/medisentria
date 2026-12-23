-- MS-01: a national dashboard snapshot can be drawn up for chosen months, one programme and one area. Older snapshots have none of these: they cover all dates and the whole country.
alter table dash_snapshot add column period_from varchar(7) check(period_from ~ '^[0-9]{4}-(0[1-9]|1[0-2])$'), add column period_to varchar(7) check(period_to ~ '^[0-9]{4}-(0[1-9]|1[0-2])$'),
 add column programme varchar(30), add column area_code varchar(40), add column area_name varchar(200), add column indicator_version varchar(60),
 add constraint dash_snapshot_period check((period_from is null)=(period_to is null) and (period_from is null or period_from<=period_to)),
 add constraint dash_snapshot_area check((area_code is null)=(area_name is null));
alter table dash_snapshot_figure drop constraint dash_snapshot_figure_status_check;
alter table dash_snapshot_figure add constraint dash_snapshot_figure_status_check check(status in ('OK','NOT_CONFIGURED','SUPPRESSED','NO_DATA'));

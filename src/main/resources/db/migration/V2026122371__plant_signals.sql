-- MS-26: plant and crop health as a fourth kind of One Health warning signal (owner decision 2026-12-23). Existing signals are unchanged.
alter table oh_signal drop constraint oh_signal_sector_check;
alter table oh_signal add constraint oh_signal_sector_check check(sector in ('HUMAN','ANIMAL','PLANT','ENVIRONMENT'));

-- A recorded death is not yet a malaria death: a clinical reviewer decides, as one more append-only review decision. Existing rows and rules are unchanged.
alter table malaria_reconciliation drop constraint malaria_reconciliation_decision_check;
alter table malaria_reconciliation add constraint malaria_reconciliation_decision_check check(decision in ('RECURRENCE','NEW_ILLNESS','FOLLOW_UP_DONE','DEATH_MALARIA','DEATH_OTHER'));

-- MS-36: a report of zero cases counts only when the person recording it states that zero is what the facility reported. Null on receipts recorded before this rule, shown as not recorded.
alter table perf_receipt add column zero_confirmed boolean;

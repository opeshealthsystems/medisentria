-- MS-26: a referral is accepted by its authority at most once, even under concurrent dispatches (the service also serialises per referral).
create unique index oh_referral_dispatch_one_accepted on oh_referral_dispatch(tenant_id,referral_id) where outcome='ACCEPTED';

-- MS-07 gap: a pending handover can be withdrawn by the sending commander before the receiver acknowledges.
create table ob_transfer_cancel (
 tenant_id uuid not null, seq bigint generated always as identity, transfer_id uuid not null, reason_code varchar(100) not null, actor varchar(255) not null,
 occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,transfer_id), foreign key(tenant_id,transfer_id) references ob_transfer(tenant_id,transfer_id)
);
alter table ob_transfer_cancel enable row level security;
alter table ob_transfer_cancel force row level security;
create policy ob_transfer_cancel_scoped_select on ob_transfer_cancel for select using (tenant_id=nullif(current_setting('medisentria.tenant_id',true),'')::uuid);
create policy ob_transfer_cancel_scoped_insert on ob_transfer_cancel for insert with check (tenant_id=nullif(current_setting('medisentria.tenant_id',true),'')::uuid);
create trigger immutable_ob_transfer_cancel before update or delete on ob_transfer_cancel for each row execute function deny_evidence_mutation();
grant select, insert on public.ob_transfer_cancel to medisentria_runtime;

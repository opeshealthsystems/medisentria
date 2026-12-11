-- CORE-13 subscription licensing and entitlements (ProductEntitlement). A subscription administrator selects a sponsored or contracted plan for an organisation;
-- a tenant administrator other than the selector approves the contract and features (step-up); the scope is activated, then renewed, changed, marked as payment
-- lapsed or expired. Only commercial product features are stored: clinical benefits and urgent/statutory channels are never licensable, and statutory channels stay
-- available whatever the commercial state (fallback STATUTORY_ONLY). No payment data or financial transaction is held here. All tables are append-only.
create table sub_entitlement (
 tenant_id uuid not null, entitlement_id uuid not null, org_ref varchar(200) not null, plan_ref varchar(200) not null,
 plan_kind varchar(12) not null check(plan_kind in ('SPONSORED','CONTRACTED')), sponsor_ref varchar(200), contract_ref varchar(200),
 seats integer not null check(seats between 1 and 1000000), features varchar(1300) not null, valid_from date not null, valid_to date not null,
 selected_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,entitlement_id), check(valid_to>=valid_from),
 check(plan_kind<>'SPONSORED' or sponsor_ref is not null), check(plan_kind<>'CONTRACTED' or contract_ref is not null)
);
create index sub_entitlement_org on sub_entitlement(tenant_id,org_ref);
create table sub_event (
 tenant_id uuid not null, seq bigint generated always as identity, entitlement_id uuid not null,
 kind varchar(20) not null check(kind in ('APPROVED','ACTIVATED','RENEWED','CHANGED','PAYMENT_LAPSED','PAYMENT_RESTORED','EXPIRED')),
 decision_ref varchar(200), contract_ref varchar(200), valid_to date, seats integer, features varchar(1300), reason_code varchar(60),
 actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), foreign key(tenant_id,entitlement_id) references sub_entitlement(tenant_id,entitlement_id),
 check(kind<>'APPROVED' or decision_ref is not null), check(kind<>'RENEWED' or valid_to is not null),
 check(kind<>'CHANGED' or (seats is not null and features is not null and decision_ref is not null)),
 check(kind not in ('PAYMENT_LAPSED','EXPIRED') or reason_code is not null)
);
create index sub_event_entitlement on sub_event(tenant_id,entitlement_id,seq);
do $$
declare t text;
begin
 foreach t in array array['sub_entitlement','sub_event'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

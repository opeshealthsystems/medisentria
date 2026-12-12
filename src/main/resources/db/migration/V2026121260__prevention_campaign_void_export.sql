-- MS-28 gap closure: delivery void, CHW supervisor scope support and governed export.
-- A wrong delivery line is voided by an append-only void record (reason required); voided lines leave the totals but stay visible. The INDIVIDUAL once-per-campaign rule moves from a
-- partial unique index to a trigger that ignores voided lines, so a member wrongly recorded can be recorded again correctly; it is still enforced in the database.
-- Export: a coverage snapshot (aggregate round rows only, never person references) is requested for a recipient, approved by a different campaign manager with step-up, and only then
-- released for download. Every table is append-only with forced row level security.
create table pc_delivery_void (
 tenant_id uuid not null, seq bigint generated always as identity, delivery_id uuid not null, reason_code varchar(100) not null, actor varchar(255) not null,
 occurred_at timestamptz not null default clock_timestamp(), primary key(tenant_id,seq), unique(tenant_id,delivery_id),
 foreign key(tenant_id,delivery_id) references pc_delivery(tenant_id,delivery_id)
);
drop index pc_delivery_individual_once;
create function pc_individual_once() returns trigger language plpgsql as $$
begin
 if new.evidence_kind='INDIVIDUAL' and exists (select 1 from pc_delivery d where d.tenant_id=new.tenant_id and d.campaign_id=new.campaign_id and d.cohort_ref=new.cohort_ref
   and d.evidence_kind='INDIVIDUAL' and not exists (select 1 from pc_delivery_void v where v.tenant_id=d.tenant_id and v.delivery_id=d.delivery_id)) then
  raise exception 'PC_DUPLICATE_DELIVERY' using errcode='23505';
 end if;
 return new;
end $$;
create trigger pc_delivery_individual_once before insert on pc_delivery for each row execute function pc_individual_once();
create table pc_export (
 tenant_id uuid not null, export_id uuid not null, recipient_ref varchar(200) not null, definition_version varchar(60) not null, content_hash char(64) not null, content text not null,
 source_watermark timestamptz, requested_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(), primary key(tenant_id,export_id)
);
create table pc_export_decision (
 tenant_id uuid not null, seq bigint generated always as identity, export_id uuid not null, decision varchar(8) not null check(decision in ('APPROVED','REJECTED')),
 approval_ref varchar(200) not null, actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(), primary key(tenant_id,seq), unique(tenant_id,export_id),
 foreign key(tenant_id,export_id) references pc_export(tenant_id,export_id)
);
do $$
declare t text;
begin
 foreach t in array array['pc_delivery_void','pc_export','pc_export_decision'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

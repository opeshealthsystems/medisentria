-- MS-04 national intake: corrections (contract version 1.1) of notifications received here. The first message is never changed; the correction with the highest number says what holds now.
create table notification_intake_correction (
 tenant_id uuid not null, correction_id uuid not null, intake_id uuid not null, sender varchar(255) not null, idempotency_key varchar(100) not null, contract_version varchar(20) not null, content_hash char(64) not null,
 correction_reference varchar(200) not null, correction_number integer not null check(correction_number between 1 and 100000), kind varchar(12) not null check(kind in ('WITHDRAWN','RECLASSIFIED')),
 classification varchar(10) check(classification in ('SUSPECTED','PROBABLE','CONFIRMED')), received_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,correction_id), unique(tenant_id,sender,idempotency_key), unique(tenant_id,sender,correction_reference), unique(tenant_id,intake_id,correction_number),
 foreign key(tenant_id,intake_id) references notification_intake(tenant_id,intake_id), check((kind='RECLASSIFIED')=(classification is not null))
);
do $$
declare t text;
begin
 foreach t in array array['notification_intake_correction'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

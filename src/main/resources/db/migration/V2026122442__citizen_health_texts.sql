-- Health advice and the names of diseases and vaccines shown to citizens: one person proposes a version, another approves it. Every version is kept.
-- specimen: invented text of a demonstration, labelled as such in the app; the application itself never sets it.
create table mh_health_text (
 tenant_id uuid not null, text_id uuid not null, seq bigint generated always as identity, kind varchar(7) not null check(kind in ('DISEASE','VACCINE')), code varchar(60) not null, name_en varchar(80) not null, name_fr varchar(80) not null,
 tips_en varchar(1000) not null default '', tips_fr varchar(1000) not null default '', specimen boolean not null default false, proposed_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,text_id), check(kind='DISEASE' or (tips_en='' and tips_fr=''))
);
create index mh_health_text_code on mh_health_text(tenant_id,kind,code,seq);
create table mh_health_text_event (
 tenant_id uuid not null, seq bigint generated always as identity, text_id uuid not null, state varchar(9) not null check(state in ('APPROVED','REJECTED','WITHDRAWN')), actor varchar(255) not null, approval_ref varchar(200) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,text_id,state), foreign key(tenant_id,text_id) references mh_health_text(tenant_id,text_id)
);
do $$
declare t text;
begin
 foreach t in array array['mh_health_text','mh_health_text_event'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

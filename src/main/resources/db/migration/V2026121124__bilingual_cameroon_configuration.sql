-- CORE-24 bilingual Cameroon configuration (NationalPolicyRelease). A release is a versioned bundle of English and French labels and national calendar days for the
-- Cameroon jurisdiction only: timezone is fixed to Africa/Douala for display (instants are stored as UTC timestamptz), currency is fixed to XAF with zero minor units
-- (integer posting), and no other jurisdiction can be selected. State is derived from append-only events: DRAFT -> SUBMITTED -> APPROVED|RETURNED -> ACTIVE (superseding
-- the previous active release of the same policy). The approver is never the drafter. All tables are append-only with forced row-level security.
create table loc_release (
 tenant_id uuid not null, release_id uuid not null, policy_ref varchar(80) not null, version varchar(40) not null,
 jurisdiction varchar(2) not null check(jurisdiction='CM'), timezone varchar(40) not null check(timezone='Africa/Douala'), currency varchar(3) not null check(currency='XAF'),
 currency_minor_units integer not null check(currency_minor_units=0), calendar_ref varchar(80) not null,
 drafted_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,release_id), unique(tenant_id,policy_ref,version)
);
create table loc_label (
 tenant_id uuid not null, seq bigint generated always as identity, release_id uuid not null, label_key varchar(100) not null, locale varchar(5) not null check(locale in ('en-CM','fr-CM')),
 label_text varchar(500) not null, actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,release_id,label_key,locale), foreign key(tenant_id,release_id) references loc_release(tenant_id,release_id)
);
create table loc_calendar_day (
 tenant_id uuid not null, seq bigint generated always as identity, release_id uuid not null, day date not null, name_en varchar(200) not null, name_fr varchar(200) not null,
 actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), unique(tenant_id,release_id,day), foreign key(tenant_id,release_id) references loc_release(tenant_id,release_id)
);
create table loc_release_event (
 tenant_id uuid not null, seq bigint generated always as identity, release_id uuid not null, state varchar(10) not null check(state in ('SUBMITTED','APPROVED','RETURNED','ACTIVE')),
 reason_code varchar(100), approval_ref varchar(200), actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), foreign key(tenant_id,release_id) references loc_release(tenant_id,release_id),
 check(state<>'APPROVED' or approval_ref is not null), check(state<>'RETURNED' or reason_code is not null)
);
do $$
declare t text;
begin
 foreach t in array array['loc_release','loc_label','loc_calendar_day','loc_release_event'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

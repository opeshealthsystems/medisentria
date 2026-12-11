-- CORE-21 system monitoring and administration (ServiceIncident). An SRE records a detected SLO breach (service, tenant scope, severity, metric reference, SLO target
-- and observed value), triages the blast radius and names an incident owner, applies a mitigation from an authorised list (step-up), a different person verifies recovery
-- against the SLO target, and a security administrator publishes the internal incident review. Telemetry carries technical references only: values that look like
-- personal data are refused before storage. All tables are append-only; state is derived from the latest event.
create table mon_incident (
 tenant_id uuid not null, incident_id uuid not null, service_ref varchar(200) not null, tenant_scope varchar(200) not null,
 severity varchar(10) not null check(severity in ('SEV1','SEV2','SEV3','SEV4')), metric_ref varchar(200) not null,
 slo_target numeric(7,6) not null check(slo_target>0 and slo_target<1), observed_value numeric(7,6) not null check(observed_value>=0 and observed_value<=1),
 detected_by varchar(255) not null, created_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,incident_id), check(observed_value<slo_target)
);
create table mon_event (
 tenant_id uuid not null, seq bigint generated always as identity, incident_id uuid not null,
 kind varchar(20) not null check(kind in ('TRIAGED','MITIGATED','RECOVERED','REVIEWED')),
 blast_radius varchar(30), affected_services int, incident_owner varchar(255), mitigation varchar(30), change_ref varchar(200),
 recovery_ref varchar(200), recovered_value numeric(7,6), review_ref varchar(200),
 actor varchar(255) not null, occurred_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,seq), foreign key(tenant_id,incident_id) references mon_incident(tenant_id,incident_id), unique(tenant_id,incident_id,kind),
 check(kind<>'TRIAGED' or (blast_radius is not null and affected_services is not null and affected_services>=1 and incident_owner is not null)),
 check(kind<>'MITIGATED' or (mitigation is not null and change_ref is not null)),
 check(kind<>'RECOVERED' or (recovery_ref is not null and recovered_value is not null)),
 check(kind<>'REVIEWED' or review_ref is not null)
);
create index mon_event_incident on mon_event(tenant_id,incident_id,seq);
do $$
declare t text;
begin
 foreach t in array array['mon_incident','mon_event'] loop
  execute format('alter table %I enable row level security', t);
  execute format('alter table %I force row level security', t);
  execute format('create policy %I on %I for select using (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_select', t);
  execute format('create policy %I on %I for insert with check (tenant_id=nullif(current_setting(''medisentria.tenant_id'',true),'''')::uuid)', t||'_scoped_insert', t);
  execute format('create trigger %I before update or delete on %I for each row execute function deny_evidence_mutation()', 'immutable_'||t, t);
  execute format('grant select, insert on public.%I to medisentria_runtime', t);
 end loop;
end $$;

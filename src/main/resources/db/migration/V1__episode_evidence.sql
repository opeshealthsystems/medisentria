create table episode (
 tenant_id uuid not null, facility_id uuid not null, episode_id uuid not null,
 primary key(tenant_id,facility_id,episode_id)
);
create table episode_evidence (
 tenant_id uuid not null, facility_id uuid not null, episode_id uuid not null,
 revision integer not null check(revision > 0), event_id uuid not null,
 code_system varchar(160) not null, code_version varchar(80) not null, disease_code varchar(80) not null,
 recorded_classification varchar(16) not null check(recorded_classification in ('SUSPECTED','PROBABLE','CONFIRMED')),
 evidence_ref uuid not null, retracted boolean not null, actor varchar(255) not null,
 recorded_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,facility_id,episode_id,revision),
 unique(tenant_id,facility_id,event_id),
 foreign key(tenant_id,facility_id,episode_id) references episode(tenant_id,facility_id,episode_id)
);
create function deny_evidence_mutation() returns trigger language plpgsql as $$
begin raise exception 'Evidence is append-only'; end; $$;
create trigger immutable_evidence before update or delete on episode_evidence for each row execute function deny_evidence_mutation();

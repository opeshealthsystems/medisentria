-- MS-11: the stage and issuer of each vaccination certificate, and one stage for each signing key. Everything issued before this change is a test.
-- cert_key_stage belongs to no organisation: a key used for tests by one must not sign live certificates for another. It holds key numbers only, nothing about a person or an organisation.
create table cert_key_stage (
 key_id varchar(16) primary key, stage varchar(4) not null check(stage in ('TEST','LIVE')), first_used_at timestamptz not null default clock_timestamp(), unique(key_id,stage)
);
-- The owner of the tables is itself held to row security, which would silently copy nothing: lifted for the owner inside this transaction only (as in V2026121397).
alter table cert_certificate no force row level security;
insert into cert_key_stage(key_id,stage,first_used_at) select key_id,'TEST',min(created_at) from cert_certificate group by key_id;
alter table cert_certificate force row level security;

alter table cert_key_stage enable row level security;
alter table cert_key_stage force row level security;
create policy cert_key_stage_select on cert_key_stage for select using (true);
create policy cert_key_stage_insert on cert_key_stage for insert with check (true);
create trigger immutable_cert_key_stage before update or delete on cert_key_stage for each row execute function deny_evidence_mutation();
grant select, insert on public.cert_key_stage to medisentria_runtime;

alter table cert_certificate add column stage varchar(4) not null default 'TEST' check(stage in ('TEST','LIVE')), add column issuer_name_en varchar(80), add column issuer_name_fr varchar(80),
 add column issuer_country char(2), add column issuer_approval_ref varchar(200),
 add constraint cert_live_names_its_issuer check(stage='TEST' or (issuer_name_en is not null and issuer_name_fr is not null and issuer_country is not null and issuer_approval_ref is not null)),
 add constraint cert_key_has_one_stage foreign key(key_id,stage) references cert_key_stage(key_id,stage);

create function register_cert_key_stage() returns trigger language plpgsql as $$
begin
 insert into public.cert_key_stage(key_id,stage) values (new.key_id,new.stage) on conflict (key_id) do nothing;
 return new;
end $$;
create trigger register_key_stage before insert on cert_certificate for each row execute function register_cert_key_stage();

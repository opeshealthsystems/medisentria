-- CORE-09: detached signatures of code-set releases (docs/release/code-set-signing.md). One signature for each key, never changed: after a change of key a release can be signed again.
-- public_key is kept so that a signature by an earlier key can still be read; only the configured key is trusted.
create table terminology_release_signature (
 tenant_id uuid not null, release_id uuid not null, key_id varchar(16) not null, custody varchar(10) not null check(custody in ('PLATFORM','EXTERNAL')),
 public_key varchar(200) not null, content_sha256 char(64) not null, signature varchar(200) not null, signed_by varchar(255) not null, signed_at timestamptz not null default clock_timestamp(),
 primary key(tenant_id,release_id,key_id), foreign key(tenant_id,release_id) references terminology_release(tenant_id,release_id)
);
alter table terminology_release_signature enable row level security;
alter table terminology_release_signature force row level security;
create policy terminology_release_signature_scoped_select on terminology_release_signature for select using (tenant_id=nullif(current_setting('medisentria.tenant_id',true),'')::uuid);
create policy terminology_release_signature_scoped_insert on terminology_release_signature for insert with check (tenant_id=nullif(current_setting('medisentria.tenant_id',true),'')::uuid);
create trigger immutable_terminology_release_signature before update or delete on terminology_release_signature for each row execute function deny_evidence_mutation();
grant select, insert on public.terminology_release_signature to medisentria_runtime;

-- A DBA must provision the dedicated login before migration. No credentials in migrations.
-- The migration account owns schema objects; the runtime login has only slice-specific rights.
grant usage on schema public to medisentria_runtime;
grant select, insert on public.episode, public.episode_evidence to medisentria_runtime;
grant update(episode_id) on public.episode to medisentria_runtime;

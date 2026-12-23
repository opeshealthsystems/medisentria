# Rollback plan

Applies only once a go-live is authorised (see `go-live-checklist.md`). Return after a failed update, return on request and restore are rehearsed automatically on a throwaway machine (`deploy/install-verify.sh`), never on real hosting: that drill is part of REL-07 and is MISSING.

**With the installation package:** `deploy/install.sh update` stops people, backs up, starts the new version and goes back by itself if it does not start. `deploy/install.sh rollback` undoes the last update, `deploy/install.sh restore <file>` returns to a backup. All three return the data together with the version, so later entries are lost from the running system (kept as database `medisentria_replaced`). The manual steps below are for installations made another way.

## Key facts from the repo
- Database migrations are forward-only Flyway files (`src/main/resources/db/migration`, run by `SchemaMigration`); there are no undo scripts. `dev/db/init/00-roles.sql` says "forward-only migrations".
- The app runs with a restricted login and cannot change the schema; the migration account is used only in the separate migration step.
- The audit trail is append-only by design (database triggers); entries cannot and must not be deleted to roll back.
- Real-stack CI shows the app restarts and reads back its data (`real-stack-smoke.yml`), nothing more.

## Application rollback (jar and web files)
1. Keep the previous release jar and previous `apps/web/dist` build, tagged by SHA, until the new release is signed off.
2. Switch traffic back to the previous web build and jar; restart; check `/actuator/health` is UP and run smoke steps 8.1 to 8.4.
3. This is only safe if the database changes in the new release were backward compatible (additive). Check each new migration file before release: if a migration drops, renames or tightens anything, the old jar may fail. Mark such a release "no app-only rollback".

## Database rollback policy
- Default is **roll forward**: fix and release a new migration.
- If data is damaged or the schema is incompatible: restore the pre-release backup into a fresh database, point the previous jar at it, and accept the loss of everything entered since the backup. This needs the business owner to accept that loss in writing.
- Never edit or delete rows to undo; never disable row-level security or triggers.
- Backup before every migration: take a verified snapshot, record time and restore-test result. Point-in-time recovery is not included; DECISION NEEDED (hosting not chosen).

## Data safeguards
- Access to production data during an incident only through audited break-glass, with two people.
- If the problem is a privacy leak: suspension can contain one organisation **only if** the release includes request-time enforcement, `APP_PLATFORM_REGISTER_TENANT_ID` is set (check the start-up log), and `APP_SUSPENSION_MODE` blocks reads (`BLOCK_ALL`, or the default `BLOCK_ALL_EXCEPT_REPORTING` with **no** continuity reference; `BLOCK_WRITES` does not contain a leak). Suspend from the platform register without a continuity reference, then confirm with a test request that the organisation gets `TENANT_SUSPENDED`. See [configuration-policy.md](configuration-policy.md). This has not been rehearsed in any deployed environment, so keep the platform fallback ready: take the service out of rotation, revoke the web client at the identity provider, or block at the network edge (mechanism and owner: DECISION NEEDED, hosting not chosen). Then follow the incident process (owner: DECISION NEEDED) and inform the privacy lead.
- Keep failed-release logs and the audit trail; do not rotate or wipe.

## Who decides, and time limits (proposed; owner to confirm)
| Situation | Decision maker | Proposed limit |
|---|---|---|
| Smoke test fails at go-live | Release engineer | Roll back within 30 minutes of failed check |
| Wrong data visible across tenants | Security lead, privacy lead | Suspend immediately, no waiting |
| Database restore needed | Product owner with SRE | Decide within 2 hours; restore time target DECISION NEEDED (no measured figure exists) |
| Declaring "hold" after 24 hours of instability | Product owner and gate owners | 24 hours |

The proposed times are suggestions, not existing policy: the repo contains no recovery-time target.

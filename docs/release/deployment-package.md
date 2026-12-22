# Installation package (`deploy/`)

One server running four containers: database, one-off schema migration, application, and web server (HTTPS). Built and boot-tested in CI by `deploy-package.yml`. **Building it deploys nothing.**

## Install on a server
1. Build: `gradle deployBundle` and, in `apps/web`, `npm ci && npm run build`.
2. Copy `deploy/env.example` to `deploy/.env`, fill it, `chmod 600`. Use long random database passwords.
3. Put `fullchain.pem` and `privkey.pem` in `CERT_DIR`, and a copy of `apps/web/public/config.js` with the sign-in provider filled in at `WEB_CONFIG`.
   Copy `deploy/country-profile.env.example` to `deploy/country-profile.env` and name your data controller (`country-profile.md`).
4. `cd deploy && docker compose up -d --build`
5. Create the first two administrators (`first-administrator.md`): `docker compose run --rm -e BOOTSTRAP_TENANT_ID=... [other BOOTSTRAP_ variables] -e APP_DB_URL=jdbc:postgresql://db:5432/medisentria -e APP_MIGRATION_DB_USER=medisentria_migrator -e APP_MIGRATION_DB_PASSWORD=... migrate java -cp '/srv/bootstrap/classes:/srv/bootstrap/lib/*' com.opeshealth.medisentria.bootstrap.FirstAdminBootstrap`

## Backups
`BACKUP_PASSPHRASE_FILE=/path/passphrase ./backup.sh /backups` daily, copied to a second site. `./restore-drill.sh <file>` monthly: it restores into a scratch database and compares every table's row count.

## Not covered
Second site and failover, continuous (point-in-time) backup, monitoring and alerting, the sign-in provider itself, certificate renewal, firewall and server hardening, load testing. The verification runs on a throwaway CI machine, not on your hosting. The first-administrator command above has not been rehearsed through containers.

## Outside copy of the audit trail

`deploy/audit-copy.sh /path/on/another/disk`, run daily after the backup, adds the new audit events of every organisation to a dated file and checks that everything copied before is still unchanged in the live system. It exits with an error and prints `ALARM` if history was altered. Keep the folder on storage the database administrator cannot write to; otherwise the check proves nothing. For the demonstration, set `DB_CONTAINER=medisentria-demo-db-1`.

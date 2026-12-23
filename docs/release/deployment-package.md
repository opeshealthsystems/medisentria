# Installation package (`deploy/`)

For developers and technicians who want to know what is inside. To install, follow [DEPLOYMENT-GUIDE.md](DEPLOYMENT-GUIDE.md). **Building it deploys nothing.**

| Part | What it does |
|---|---|
| `install.sh` | Prepares the server, refuses missing decisions, makes secrets, starts everything, creates the first administrators, schedules the daily work, updates, goes back, restores |
| `accounts.sh` | People who may sign in (packaged sign-in only) |
| `compose.yaml` | Database, one-off schema migration, application, web server. Only the web server is reachable from outside |
| `signin/` | Optional sign-in service: Keycloak, exact release pinned by digest, own database and login. Omitted with `SIGN_IN=external` |
| `certificate.sh` | Let's Encrypt certificate, obtained and renewed without stopping the site |
| `backup.sh`, `restore-drill.sh`, `audit-copy.sh` | Encrypted backup of both databases; proof that it restores; outside copy of the audit trail |
| `verify.sh`, `demo-verify.sh`, `install-verify.sh` | The automatic checks in `.github/workflows/deploy-package.yml` |

Everything specific to one installation is in `/etc/medisentria` (root only): `decisions.env`, `country-profile.env`, generated `medisentria.env`, `backup.passphrase`, certificates, results of the scheduled jobs.

## Sign-in service

- One public client with the PKCE one-time proof and one exact return address. No refresh tokens, no password-only route, no self-registration.
- Every sign-in needs a password and a time-based code from an authenticator application (TOTP). An account without a code must set one up before it gets in. Security keys and passkeys (WebAuthn) are not set up.
- Organisation and facility numbers come from the account and only an administrator on the server can change them. The access also states which methods were used and when, so the application can demand a fresh sign-in.
- Five wrong tries slow an account down for up to 15 minutes. Passwords have at least 12 characters.
- The administration and account pages are switched off in the service and closed at the web server; only the sign-in pages are reachable.
- To move to a newer Keycloak: change tag and digest in `signin/Dockerfile`, read its upgrade notes, let the check pass, then use `install.sh update`. `signin/realm.json.in` is applied only at the first installation; later changes to it need a deliberate change on the running service.

## Backups

`backup.sh` writes each database with the row counts of the same instant; `restore-drill.sh` restores into a scratch database and compares them, so it can run while people work. The health and sign-in files of one backup share a time stamp but are two snapshots taken seconds apart.

## Outside copy of the audit trail

`audit-copy.sh` adds the new audit events of every organisation to a dated file and checks that everything copied before is still unchanged in the live system. It exits with an error and prints `ALARM` if history was altered. Keep the folder on storage the database administrator cannot write to; otherwise the check proves nothing.

## Not covered

Second site and failover, continuous (point-in-time) backup, alarms sent to a person, disk encryption, firewall and server hardening, load testing, e-mail or SMS. The checks run on throwaway machines with invented data and a test certificate authority, not on your hosting. An external sign-in provider is not covered by the full check.

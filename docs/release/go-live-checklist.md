# Go-live checklist (for a human release engineer)

**Do not start while any item in section 0 is unticked. This pack does not authorise deployment; CLAUDE.md says no deployment and all eight gates are OPEN.** Values come from the repo with file paths; anything the repo does not say is marked DECISION NEEDED.

With the installation package, `deploy/install.sh` does the technical parts of sections 2, 3, 5, 6 and 7, and section 4 when the packaged sign-in service is used ([DEPLOYMENT-GUIDE.md](DEPLOYMENT-GUIDE.md)); check the results rather than repeating them by hand. The hand-made steps are for other installations.

## 0. Authorisation
- [ ] Written go/no-go from all eight gate owners (`gate-evidence.md`). 
- [ ] Owner has lifted the CLAUDE.md "No deployment" rule in writing.
- [ ] Decision on which modules are visible (README option A/B/C). DECISION NEEDED.
- [ ] Named on-call, support and incident owners. DECISION NEEDED.

## 1. Environment
- [ ] Hosting: approved in-country primary and DR site (`docs/specifications/v3.14.0/hosting-and-versions.md`: provider DECISION NEEDED).
- [ ] Build tools: JDK 25 (Temurin), Gradle wrapper 9.2.1 (pinned, `developer-environment.md`), Node 22 (`.github/workflows/web-ci.yml`), PostgreSQL 18 (`product-ci.yml`).
- [ ] Build from a tagged commit of `main` that has green `product-ci`, `web-ci`, `real-stack-smoke`. Record the SHA: ______
- [ ] The packaged jar must not contain migration tooling (CI check in `product-ci.yml`); confirm on your build.
- [ ] Do NOT copy `dev/` (compose, seed, synthetic IdP, `real-stack.sh`) to production. 

## 2. Secrets (platform secret store only; never the repo)
- [ ] `APP_DB_URL`, `APP_DB_USER`, `APP_DB_PASSWORD` (runtime login; `src/main/resources/application.properties`).
- [ ] `APP_MIGRATION_DB_USER`, `APP_MIGRATION_DB_PASSWORD` (used only by the migration step, never given to the running app; `SchemaMigration`).
- [ ] `APP_AUTH_ISSUER`, `APP_AUTH_JWKS_URI` (real national IdP).
- [ ] Optional `APP_BIND_ADDRESS` (default `127.0.0.1`; set so the reverse proxy can reach the app) and `--server.port` (default Spring 8080; CI uses 18080/8080). Public bind policy: DECISION NEEDED.
- [ ] No `synthetic-*` password from `dev/compose.yaml`, `dev/db/init/00-roles.sql` or CI files is used anywhere.

## 3. Database
- [ ] Take a verified backup/snapshot first; record restore test time: ______ (see `rollback-plan.md`).
- [ ] Create roles `medisentria_migrator` (owner of database and schema, NOSUPERUSER NOBYPASSRLS) and `medisentria_runtime` (LOGIN, NOSUPERUSER, NOBYPASSRLS, NOCREATEDB, NOCREATEROLE, NOINHERIT, no DDL). Model: `dev/db/init/00-roles.sql`. Use new strong passwords.
- [ ] Run migrations once, in a separate process, before the app starts: `./gradlew --no-daemon clean migrateSchema` with `APP_DB_URL`, `APP_MIGRATION_DB_USER`, `APP_MIGRATION_DB_PASSWORD` only. Flyway applies every file in `src/main/resources/db/migration` (86 on 2026-12-23) in version order. They are forward-only: there are no undo scripts.
- [ ] Verify Flyway history table count matches the number of files and no migration failed.
- [ ] Confirm the runtime login is not the owner and cannot bypass row-level security.

## 4. Identity provider (OIDC)
- [ ] Register a public client with PKCE (S256), authorisation-code flow. Client id: web build default is `medisentria-web`; override with `VITE_OIDC_CLIENT_ID` (`apps/web/src/oidc.ts`).
- [ ] Redirect URI: `<site origin>/sign-in` (`oidc.ts` redirectUri). Post-logout URI: the same address.
- [ ] Scopes requested: `openid foundation:read foundation:write surveillance:read surveillance:write`.
- [ ] Access tokens must carry: issuer = `APP_AUTH_ISSUER`; audience contains `medisentria`; `exp`; `sub`; `tenant_id` and `facility_id` as canonical non-nil UUID strings; scope claim. Otherwise every request is denied (`SecurityConfiguration.java`, `Scope.java`). How the national IdP produces `tenant_id`/`facility_id`: DECISION NEEDED.
- [ ] Step-up: IdP must honour `max_age=0` + `prompt=login` and emit `amr` containing `mfa` and `auth_time` within 900 seconds (`foundation/Principal.java`). Tested with the packaged service; untested with an outside provider.
- [ ] Optional claim `device_id` (Principal).
- [ ] IdP discovery at `<issuer>/.well-known/openid-configuration` must be reachable from users' browsers (CORS).

## 5. Tenant and first administrator
- [ ] Create the first two administrators with `./gradlew bootstrapFirstAdmin` under a named operator and witness or `deploy/install.sh` ([first-administrator.md](first-administrator.md)). Keep a signed record. Do not run `dev/seed`.
- [ ] After bootstrap, the first administrator signs in via the real IdP and creates other grants through the app.

## 6. Web build and serving
- [ ] Build: `cd apps/web && npm ci && npm run build`; the sign-in address goes into `config.js` on the server, not into the build.
- [ ] Confirm `VITE_ALLOW_TOKEN_SIGNIN` is NOT set (token-paste form must not exist; `oidc.ts`). Confirm the issuer is not localhost (the sign-in page shows a "test environment" notice otherwise).
- [ ] `VITE_DEMO_DATA`: no such flag exists in the repo (searched `apps`, `dev`, `docs`). Nothing to switch; the "no demo data" check is: no `VITE_*` other than `VITE_OIDC_ISSUER` / `VITE_OIDC_CLIENT_ID`.
- [ ] Serve the static `apps/web/dist` and route `/api/` to the app. The package's web server does this (`deploy/nginx.conf`). Only `GET /actuator/health` is open without a token (`SecurityConfiguration.java`); do not expose other actuator paths (only `health` is enabled).
- [ ] Synthetic identity provider (`dev/synthetic-idp.mjs`) must not run or be reachable.

## 7. DNS and TLS
- [ ] Domain name: medisentria.com. Certificate and HSTS: provided by the package. In-country termination if required by REL-04.

## 8. Smoke test (read-only first, with a test account issued by the real IdP)
- [ ] `GET /actuator/health` returns `{"status":"UP"}`.
- [ ] Unauthenticated `/api/v1/...` returns 401; a token without `medisentria` audience returns 401.
- [ ] Sign-in round trip works; wrong-tenant token sees nothing of another tenant.
- [ ] Step-up action (e.g. export approval) prompts for re-verification and succeeds.
- [ ] Overview, facilities list, audit-trail verify page load; audit entry is written for a read.
- [ ] `deploy/install.sh status` shows only `ok`. App restart keeps data (CI does this in `real-stack-smoke.yml`).
- [ ] No test account (`*.synthetic`) can sign in.

## 9. Monitoring and alerts
- [ ] Health check polling of `/actuator/health`; alert on non-UP. Logs: console via `logback-spring.xml`; log shipping destination DECISION NEEDED; confirm no patient data in logs.
- [ ] Database: disk, connections, backup success, replication to DR. Thresholds DECISION NEEDED.
- [ ] Alert on 5xx rate, sign-in failures, audit-write failure (restricted operations then fail safe by design).
- [ ] In-app monitoring area (`/operations/monitoring`) is not a substitute for external monitoring.

## 10. Go / hold
- [ ] Release decision recorded with name, time, SHA. Rollback owner and time limits read and agreed (`rollback-plan.md`).
- [ ] After go-live: record the event in `docs/engineering/audit-tracker.md` and tell all gate owners.

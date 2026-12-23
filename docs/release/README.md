# Release-readiness pack (written 2026-12-21, updated 2026-12-23)

Start here: [HANDOVER.md](HANDOVER.md) (owner) and [DEPLOYMENT-GUIDE.md](DEPLOYMENT-GUIDE.md) (technician).

**Plain answer: the software is built and tested on synthetic data, but it is not ready to go live with real patients.** Nothing in this pack deploys anything. CLAUDE.md says "No deployment" and all eight national release gates are OPEN (0 of 8). This pack lets a human release engineer prepare a safe go-live once the owners below have supplied what only they can.

## What is ready
- The web application (67 areas) and the server (over 200 Java files, 86 database migrations) are on `main`, and the automated checks on main pass: server tests against a real PostgreSQL, browser tests, and a "real stack" test that signs in through a synthetic identity provider.
- Security design is in place in code: sign-in tokens are checked (issuer, audience `medisentria`, expiry, signature), the tenant and facility come only from the token, the database user used by the app cannot change the schema, and every area checks permissions on the server (`src/main/java/com/opeshealth/medisentria/SecurityConfiguration.java`, `Scope.java`).
- A health check exists at `/actuator/health`; migrations run in a separate step with a separate account (`deploy/compose.yaml`).
- An installation package with its own sign-in service (compulsory second factor), certificate, encrypted backups, restore drill, update and return is installed from nothing in CI (`deploy/install-verify.sh`), on a throwaway machine with invented data.

## What is proven by automatic checks, and what only people can prove
| Claim | Proven by CI? | Who must still prove it |
|---|---|---|
| Code compiles, tests pass, schema migrates on PostgreSQL 18 | Yes (`product-ci`, `real-stack-smoke`, `web-ci`) | Release engineer re-runs on the production host |
| Cross-tenant data isolation (database level) | Partly (component tests) | Independent penetration test (REL-05) |
| Every requirement of every page is implemented | No. 0 of 334 traceability rows are PASSED (260 PARTIAL, 55 OPEN, 19 BLOCKED) | Product lead, QA, domain reviewers (REL-08) |
| Sign-in with password, one-time code and fresh re-check, using the packaged service | Yes (`deploy-package`, job `installation`), through its real pages | Release engineer repeats it on the production server |
| Sign-in with an outside (national) provider | No | Identity provider owner; release engineer |
| Medical content (case definitions, vaccine schedule) is correct | No: all content is synthetic | Health authority and clinical governance (REL-02) |
| Legal and data-protection fit for Cameroon | No | Cameroonian counsel and privacy lead (REL-04) |
| Restore of a backup on the same server; return after a failed update | Yes, on a CI machine | Release engineer rehearses on the real server |
| Load, second site, recovery on another server | No | Hosting provider and SRE (REL-07) |
| French wording | No | Native speaker review |

## What blocks go-live (details in `gate-evidence.md` and `known-risks.md`)
1. Eight of eight national release gates are OPEN. None can be closed by engineering alone.
2. Sign-in and first-administrator setup are proven only on test machines, not on the real server with real people.
3. No approved Cameroon hosting, backup and disaster-recovery site; the outside copy of the audit trail is only as safe as the place chosen for it.
4. All clinical rules and schedules are synthetic; real DHIS2 and national ID links are mocks.
5. No module has passed full acceptance; 46 of 60 module areas are visible but outside the agreed first scope.

## Decision for the owner: what goes live first
| Option | Business impact | Risk |
|---|---|---|
| A. Go live with only the 14 in-scope modules visible (switch the other 46 areas off in `apps/web/src/routes.ts` `AVAILABILITY`) | Smaller, reviewable surface; matches the agreed scope | Users expecting the other areas will not see them; needs a small code change by a developer |
| B. Go live with all 60 modules as built | Fullest product on day one | Largest unreviewed surface; weakest evidence; REL-08 cannot be argued |
| C. Wait until all eight gates are closed | Safest; the only path the standing rule supports | Later launch |

Recommendation: C is the only option consistent with CLAUDE.md. If a limited pilot is wanted, use A with written approval from the gate owners (CLAUDE.md rule changes need the owner's decision).

## Files in this pack
`go-live-checklist.md`, `rollback-plan.md`, `gate-evidence.md`, `requirements-audit.md`, `known-risks.md`.

Installing: [DEPLOYMENT-GUIDE.md](DEPLOYMENT-GUIDE.md) (step by step), [facility-malaria-report.md](facility-malaria-report.md) (malaria report of one facility), [demonstration.md](demonstration.md) (invented data, one command), [deployment-package.md](deployment-package.md) (what the production package contains), [country-profile.md](country-profile.md), [notification-delivery.md](notification-delivery.md) and [government-reporting-connection.md](government-reporting-connection.md) (real connections, both off by default), [first-administrator.md](first-administrator.md).

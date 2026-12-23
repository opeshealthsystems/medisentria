# Release-readiness pack (written 2026-12-21, main at 1b59af2)

**Plain answer: the software is built and tested on synthetic data, but it is not ready to go live with real patients.** Nothing in this pack deploys anything. CLAUDE.md says "No deployment" and all eight national release gates are OPEN (0 of 8). This pack lets a human release engineer prepare a safe go-live once the owners below have supplied what only they can.

## What is ready
- The web application (67 areas) and the server (195 Java files, 82 database migrations) are on `main`, and the automated checks on main pass: server tests against a real PostgreSQL, browser tests, and a "real stack" test that signs in through a synthetic identity provider.
- Security design is in place in code: sign-in tokens are checked (issuer, audience `medisentria`, expiry, signature), the tenant and facility come only from the token, the database user used by the app cannot change the schema, and every area checks permissions on the server (`src/main/java/com/opeshealth/medisentria/SecurityConfiguration.java`, `Scope.java`).
- A health check exists at `/actuator/health`; migrations run in a separate step with a separate account (`dev/real-stack.sh`, `.github/workflows/product-ci.yml`).

## What is proven by automatic checks, and what only people can prove
| Claim | Proven by CI? | Who must still prove it |
|---|---|---|
| Code compiles, tests pass, schema migrates on PostgreSQL 18 | Yes (`product-ci`, `real-stack-smoke`, `web-ci`) | Release engineer re-runs on the production host |
| Cross-tenant data isolation (database level) | Partly (component tests) | Independent penetration test (REL-05) |
| Every requirement of every page is implemented | No. 0 of 334 traceability rows are PASSED (260 PARTIAL, 55 OPEN, 19 BLOCKED) | Product lead, QA, domain reviewers (REL-08) |
| Sign-in with the real national identity provider, including second-factor re-check | No: only a labelled synthetic test provider has been used | Identity provider owner; release engineer |
| Medical content (case definitions, vaccine schedule) is correct | No: all content is synthetic | Health authority and clinical governance (REL-02) |
| Legal and data-protection fit for Cameroon | No | Cameroonian counsel and privacy lead (REL-04) |
| Load, disaster recovery, restore | No | Hosting provider and SRE (REL-07) |
| French wording | No | Native speaker review |

## What blocks go-live (details in `gate-evidence.md` and `known-risks.md`)
1. Eight of eight national release gates are OPEN. None can be closed by engineering alone.
2. No real identity provider connected, and no tested first-administrator setup path for a real tenant.
3. No approved Cameroon hosting, backup and disaster-recovery site; the audit log has no independent write-once copy.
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

Installing: [demonstration.md](demonstration.md) (invented data, one command), [deployment-package.md](deployment-package.md) (production package), [country-profile.md](country-profile.md), [notification-delivery.md](notification-delivery.md) (sending disease notifications, off by default), [first-administrator.md](first-administrator.md).

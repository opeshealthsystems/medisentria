# Full audit, 22 December 2026

## Bottom line

**Not ready to deploy.** The software runs, holds its access rules and keeps organisations' data apart on test data. It is not complete against the specification, and none of the outside sign-offs exist. All eight release gates stay OPEN.

## How it was checked

A real database, server and web app on synthetic data (JDK 21 and PostgreSQL 16 here; CI uses 25 and 18). Screens were opened by signing in as synthetic test users: 74 areas, 322 page checks. The real-system journeys (52 of 52 passed) were run first to create records.

## Results

| Area | Checked | Result |
|---|---|---|
| Screens load | 74 workspaces, 60 report pages, 40 record pages | All loaded; no script errors |
| Accessibility (automated WCAG A/AA) | Same pages | No violations found. This is not a manual review |
| French | 74 workspaces | Render; wording not reviewed by a native speaker |
| Access control | Each workspace opened by a user with no permissions | Refused everywhere (home and own account pages show no data) |
| Server read requests | 300 | All 300 refuse an unsigned caller. A signed-in user with no permissions gets data from 3 |
| Database | 329 tables | 328 enforce organisation separation (the other is the upgrade log); the running application cannot change or delete any row |
| Workflows | 52 real-system journeys | Pass. 31 of 74 areas are never opened by a journey |
| Phone layout | All pages | One overflow (surveillance overview report), from an internal code shown to users. Fixed with this audit |
| Web components with known flaws | `npm audit` | Shipped components: none. Build and test tools: 2 critical, 1 moderate (vitest and two parts) |

## What fails or is missing

| # | Finding | Business risk | Next step |
|---|---|---|---|
| 1 | No requirement is marked passed (334 rows) | Nobody can show the product does what was specified | Test requirement by requirement, starting with the 14 current-phase modules |
| 2 | 39 of 60 report pages have no download button for the test user used (the audit trail offers an approved export request instead; a few may offer one to other roles) | Officials cannot take figures out of most areas | Add downloads, current-phase modules first |
| 3 | No certificates, letters or other official documents | Missing if the authority expects them | Owner to say which documents are required |
| 4 | Required report details and date filters missing or unconfirmed (see `docs/release/requirements-audit.md`) | Figures harder to trust or cite | Add "data as of" and version to reports, then date filters |
| 5 | No automatic scan of components for known flaws in CI (`gate-evidence.md` says there is; that is wrong) | A vulnerable component could ship unnoticed. Server components have not been checked at all | Add scanning |
| 6 | The evidence snapshot read (`/api/v1/snapshot`) needs sign-in but no permission | Any staff member of an organisation can read its recorded case counts | Owner to name the roles allowed |
| 7 | Opening some episodes asks for an evidence history that answers "not found" | Harmless to users, noise in monitoring | Small fix |

## Not checked

- Penetration test, load test, backup restore drill, failover, real hosting.
- The real sign-in provider, DHIS2 and national ID (stand-ins only).
- Clinical and legal correctness.
- A person judging each screen for usability and wording.
- Each required field against each screen (the earlier text search was not redone).
- Record pages for 34 areas where the list showed no record to open, or that have none.
- Every form submitted with bad input.

Per-screen results: `full-audit-2026-12-22-screens.csv`.

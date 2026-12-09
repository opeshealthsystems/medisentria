# UI/UX contract: implementation evidence (candidate `build/claude-increment-1`)

Scope: the six foundation areas that are implemented and enabled, plus overview and personal account. Deferred modules are not routed (a test asserts `/dashboard`, `/surveillance/cases` and similar return 404). This file records what each acceptance row actually has behind it. Nothing here claims whole-application acceptance; all eight release gates remain OPEN.

## Commands
| Purpose | Command (from repo root) |
|---|---|
| Contract integrity | `python3 docs/ui-ux/check_contract.py` |
| Type check | `cd apps/web && npm run typecheck` |
| Unit tests (registry, grammar, contract cross-check, capability parity with the Java server list, EN/FR parity) | `cd apps/web && npm test` |
| Browser tests (Chromium; API stubbed, rendering/routing/workflow wiring only) | `cd apps/web && npm run e2e -- --trace off` |
| Backend integration (real PostgreSQL, restricted runtime role) | `./gradlew check bootJar` after `./gradlew clean migrateSchema` |

## Route inventory (implemented)
| Friendly route | Page | Capability needed (server-computed) |
|---|---|---|
| `/overview` | Home; plain explanation when nothing is granted | signed in |
| `/account` | Personal profile, roles, sign-in verification | signed in |
| `/administrative-areas`, `/records/:recordId`, `/reports` | Import, versions, as-of lookup; version compare and publish; version and unmapped-facility report | `administrative-areas.read/import/publish`, `.report.read` |
| `/facilities`, `/records/:recordId`, `/reports` | Register, open, list; record with duplicate, approve, activate; verified and expiring-licence report | `facilities.read/submit/review`, `.report.read` |
| `/code-sets`, `/records/:recordId`, `/reports` | Import, releases, code lookup; release impact, publish, roll back; release summary | `code-sets.read/import/publish`, `.report.read` |
| `/team-access`, `/records/:recordId`, `/reports` | Request, list; grant detail with approve, reject, withdraw; expiring and refused-attempt report | `team-access.read/request/decide`, `.report.read` |
| `/account-security`, `/records/:recordId`, `/reports` | Invite, enrol, end session, suspend; event detail; security report | `account-security.read/invite/contain`, `.report.read` |
| `/audit-trail`, `/records/:recordId`, `/reports` | Verify, recent actions; entry detail; coverage and integrity | `audit-trail.read`, `.report.read` |

Original workflows and fields from the earlier pages are all retained (same forms, same API calls); they were redistributed across workspace, detail and report pages rather than removed. No legacy coded links were observed, so no alias redirects exist; unknown or coded paths show a translated 404.

## Acceptance rows
| ID | Status | Evidence | Gap |
|---|---|---|---|
| UI-01 | PARTIAL | `check_contract.py` PASS; unit test ties every implemented area and page path and permission name to `routes.json` | Only increment-1 modules are routed, by design |
| UI-02 | PASS (frontend) | Unit tests on path grammar and labels; browser crawl of every page in EN and FR checks body text, title and URL for codes | |
| UI-03 | PASS (frontend, stubbed API) | Playwright: deep link, refresh, back and forward, reports and record routes | Hosting fallback is the Vite preview server, not production hosting |
| UI-04 | PASS (frontend) | Unit and browser tests: unknown, coded, deferred and malformed addresses, invalid record ids, external returnTo rejected | |
| UI-05 | PASS (display) | Menu matrix in Playwright (auditor, registrar, steward, multi-role, administrator without read, grantless) and in unit tests | Expired or revoked grant at display level is covered on the server by `AccessServiceIntegrationTest`, not in the browser |
| UI-06 | PASS (server) | Existing Java integration tests with signed synthetic tokens and the restricted runtime role (`FoundationHttpSecurityTest`, service tests); new `capabilitiesFollowGrantsExactlyAndNeverImplyOthers` | The capability list is derived from the same requirement objects the endpoints enforce |
| UI-07 | PASS (server) | Cross-tenant tests in each service test class | Facility, programme and record-assignment scopes are not implemented in increment 1 |
| UI-08 | PASS (server) | Self-approval, separation of duties, stale and conflicting requests, idempotent replay tests; browser shows 409 explanation | |
| UI-09 | PARTIAL | Sign-out clears state; back button after sign-out does not reveal content | Single organisation per token, so there is no scope switcher to test |
| UI-10 | PASS | Dictionary parity test and EN/FR crawl; no raw keys or role ids | |
| UI-11 | PASS (automated) | Playwright overflow assertions at 360, 390, 768, 1024, 1280 and 1440px in EN and FR on four page types; screenshots saved in CI artifact `web-screenshots` | Zoom 200% and reflow 400% not yet checked |
| UI-12 | PARTIAL | Skip link, single h1, one current item, breadcrumbs, drawer focus trap, Escape and focus return, page title focus | No screen-reader run by a person |
| UI-13 | PARTIAL | Axe scan (wcag2a, wcag2aa) on eight pages in EN and FR finds no serious or critical issues; contract pair check passes | Not a conformance claim; hover and active states not inspected |
| UI-14 | PARTIAL | Loading, empty, forbidden, not found, conflict, validation, step-up refusal, unavailable are shown | Rate limited, offline, stale, partial and reconciled states are not implemented |
| UI-15 | PARTIAL | Forms keep original required fields; server errors shown without losing input; duplicate submit blocked while busy | No unsaved-edit warning |
| UI-16 | NOT IMPLEMENTED | Reports are on-screen only; print view hides navigation and marks synthetic output | Governed export, CSV and download revocation are not built |
| UI-17 | PARTIAL | Receipts and revisions come from real server data; OHN and facility registry remain labelled mocks | |
| UI-18 | see CI | Existing backend tests unchanged; frontend typecheck, unit and browser jobs | CI links below |

Unresolved items: scope selector, governed export, state coverage above, zoom/reflow checks, manual screen-reader check, real-backend browser run (needs a local identity provider), and the real identity provider itself (development token paste remains).

## CI evidence (code commit `4f57a53`, docs commit `3b4e551`)
| Job | Run | Result |
|---|---|---|
| Backend: existing Gradle `check`, including the new capabilities test | [48087514729](https://github.com/opeshealthsystems/medisentria/actions/runs/48087514729) and [48087531182](https://github.com/opeshealthsystems/medisentria/actions/runs/48087531182) | success |
| Web: typecheck, 17 unit tests, 36 Playwright tests, screenshot artifact `web-screenshots` | [48087514959](https://github.com/opeshealthsystems/medisentria/actions/runs/48087514959) and [48087530597](https://github.com/opeshealthsystems/medisentria/actions/runs/48087530597) | success |
| Upstream HealthCore component tests | [48087530673](https://github.com/opeshealthsystems/medisentria/actions/runs/48087530673) | success |

Local run before pushing: 17 unit tests passed; Playwright 36 tests passed after fixing four failures found on the first run (two were test-stub mistakes, one a test limitation of the preview server, and one a real bug: signed-out deep links lost their return address, now fixed and covered by a test).

## Review findings (frontend review table) and their resolution
| Finding | Status on the current head | Fix and evidence |
|---|---|---|
| Invalid or expired token keeps the signed-in shell | Real, fixed | Any non-network refusal of the session check (401, 403 revoked or suspended, other) clears the token and returns to sign-in with an explanation; an unreachable server keeps the token and shows a warning. Tests: `an invalid or revoked session returns to sign-in…`, `expired token (401)…`, `a down server keeps the token…` |
| Actions not permission-aware | Already fixed by the contract implementation (`4f57a53`) | Every import, approve, publish, revoke, activate, invite, contain and request control is shown only with the matching server capability. Tests: `actions are shown only with the matching operation capability`, menu matrix. Display only; the server still enforces |
| Loading failures look like empty data | Real, fixed | Shared `Async` state shows loading, or an error with a retry button, and never an empty table for a failed or pending request. Tests: `a failed list is an error with a retry…`, `facility report failure is shown…` |
| Retries generate new request identifiers | Real, fixed | One identifier per form content, reused on retry and renewed after success or when the content changes (access request, facility registration, area import, code set import). Test: `a retry after a lost response reuses the same request identifier…` |
| Unknown URLs redirect to Overview | Already fixed by `4f57a53` | Registered routes only; everything else shows a translated 404. Test: `unknown, coded, deferred and malformed addresses show a translated 404` |
| Duplicate HTML field ids | Real, fixed | Generated unique ids. Test: `field identifiers are unique on every page` (crawls every page, including repeated labels) |
| Translation incomplete | Real, fixed | Table headers translated; audited actions, refusal reasons and security events shown in plain EN/FR through one dictionary. A unit test scans the Java sources and fails if any reason, action or event the server can produce is missing in either language. Tests: `plain-language codes` (3), `French workflow shows translated…`, `server refusal reasons are explained in the chosen language` |

Local run: 20 unit tests and 45 Playwright tests pass.

CI for commit `0efe796`: backend [48090627624](https://github.com/opeshealthsystems/medisentria/actions/runs/48090627624) and [48090642046](https://github.com/opeshealthsystems/medisentria/actions/runs/48090642046); web (typecheck, 20 unit, 45 browser) [48090627743](https://github.com/opeshealthsystems/medisentria/actions/runs/48090627743) and [48090642039](https://github.com/opeshealthsystems/medisentria/actions/runs/48090642039); upstream HealthCore [48090642134](https://github.com/opeshealthsystems/medisentria/actions/runs/48090642134). All success.

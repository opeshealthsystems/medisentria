# Route, permission and UI acceptance evidence

This is the implementation test plan. Every row remains pending until tests against the actual candidate commit pass. Documentation integrity checks are not application acceptance.

| ID | Required check | Expected evidence |
|---|---|---|
| UI-01 | Central catalogue covers all applicable modules and original pages; legacy mappings retained | Catalogue validator plus implemented route/tab traceability per delivered module |
| UI-02 | Paths, links, redirects, breadcrumbs, titles and rendered labels contain no specification codes | Vitest assertions plus rendered DOM and navigation crawl; internal JSON metadata excluded |
| UI-03 | Canonical foundation routes, details, reports, refresh, back/forward, safe filters and deep links | Playwright direct-navigation tests; hosting fallback works without rewriting API/asset errors |
| UI-04 | Unknown routes, unknown record, invalid IDs, observed aliases, external returnTo | Safe 404/403, encoded params, explicit redirects only; no open redirect |
| UI-05 | Each role/capability/scope combination shows correct sidebar and actions | Positive and negative matrix; grantless/unknown role, multi-role, expired/revoked grant included |
| UI-06 | Direct URL and direct API calls cannot bypass hidden menus/buttons | Actual Java/API tests with valid synthetic JWTs and restricted PostgreSQL role; not mocked HTTP |
| UI-07 | Cross-tenant/facility/programme, unassigned record, forged scope and stale session | Denied list/detail/counts/mutation/attachments/export/print/download; no existence leak |
| UI-08 | Maker/checker, workflow state, policy version, concurrency and duplicate submit | Self-approval denied, stale revision 409, idempotent retry, no duplicated event/receipt |
| UI-09 | Scope switch and revocation | Cancel outstanding fetches, clear scoped caches/selections, no stale content flash/back-navigation leak |
| UI-10 | EN/FR parity and long translations | All labels/errors/statuses/breadcrumbs translated; no raw role IDs or untranslated fallback keys |
| UI-11 | Layout at 360/390/768/1024/1280/1440px, zoom and reflow | Screenshots for each active page plus overflow assertions; no clipping/overlap/cramped controls |
| UI-12 | Keyboard and screen reader | Tab order, skip link, focus return, drawer/dialog trap/Escape, tabs, table headers, live errors |
| UI-13 | Colours and semantics | Automated contrast pairs, browser accessibility scan and manual focus/status inspection |
| UI-14 | Every defined state | loading, empty, filtered-empty, ready, partial, stale, offline, pending-review, validation-error, forbidden, not-found, conflict, rate-limited, not-configured, dependency-unavailable, committed-with-receipt, rejected, reconciled |
| UI-15 | Forms and actions | All original required fields and negative cases; server errors preserved, draft protection, no dead buttons |
| UI-16 | Reports/export/print | Separate authorisation, scoped data, missing vs zero, CSV formula defence, download revocation, readable print output and synthetic marking |
| UI-17 | API/domain integration | Real source revision/receipt reflected; transport success never presented as official acceptance; mocks labelled |
| UI-18 | Build and regression | Existing backend tests unchanged and passing; frontend typecheck/build/unit/browser checks; exact commands and CI jobs |

## Test implementation guidance

Extend apps/web/src/routes.test.ts and apps/web/e2e/app.spec.ts. Existing path tests accept only single-segment URLs: update them to accept this registered nested-route grammar while still rejecting module/screen codes, duplicate paths, unknown parameters and unsafe redirect targets. Keep dictionaries' parity checks. Add tests for active parent selection (/facilities vs unrelated prefixes), empty sidebar groups, hidden deferred modules and personal account vs security administration.

Generate the role/operation/resource-scope matrix from real backend grants; include at least one allowed and denied case per delivered route and action. Compare frontend decisions with server outcomes. Browser tests that mock APIs establish rendering only, not authorisation or persistence. Use synthetic records and local/synthetic identity provider only. No live OHN/DHIS2 calls.

For each delivered screen, record friendly URL, role/grants, scope, original module/page/legacy IDs, API operations, form fields, workflow states, test file/test name, result and screenshot paths. Record missing mappings or blocked external dependencies explicitly. Do not claim whole-module completion from shared component tests.

## Handoff integrity check

Run `python3 docs/ui-ux/check_contract.py`. It checks route/module/page coverage against the committed master, unique routes, preserved legacy mapping, safe path grammar and colour contrast. It does not run or prove application behaviour. When implementing, add appropriate checks to frontend CI without excluding existing backend checks.

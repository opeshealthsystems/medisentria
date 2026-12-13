# Facility dashboard: blueprint and data map

Status: proposal for owner review, 2026-12-13. Baseline: `origin/main` at `eef2e7a`. This document changes no product code. Every statement about the server below was read from the repository; where something could not be confirmed it is marked **verify**.

## Executive summary (for the owner)

**What it is.** One calm "home" screen for a person who works at a single health facility. It answers four questions in the first screen: *Is my facility reporting on time? Is anything wrong that needs me? What is waiting for me to do? What is the state of my stock and programmes?*

**The bottom line.** Part of it can be built today with real data and part cannot, and the difference is a server fact, not a design choice:

| | What this means in plain words |
|---|---|
| **Can be built now (real data)** | Disease signals and notifications for this facility, stock positions for this facility, and maternal-health and the four other programme reports that the server already limits to a person's own facility. |
| **Cannot be shown honestly yet** | Reporting completeness and next-due dates, data-quality issues, devices and sync, cold chain, health-worker team status and recent activity. The server returns these for the **whole country**, not for one facility, so a facility screen cannot show them without either leaking other facilities' data or filtering in the browser, which our own design rules forbid. |
| **Cannot be shown yet at all** | The person's own facility name and licence status. The server does not tell the app which facility a person is assigned to. |

**Decision needed from you** (details in section 8): approve one small server change, "tell the app which facilities this person is assigned to, and let the performance, data-quality and cold-chain lists be asked for one facility". Without it the dashboard ships with the first group only, and shows "not available for your facility yet" for the rest. That is honest, and it is the rule: **missing is never shown as zero.**

**Challenge to the premise.** "A facility dashboard" sounds like a screen. The real work is the permission model underneath it. Most of today's server data is national. Drawing a facility screen on top of national data would look finished and be wrong. The spec therefore builds the screen around what the server can already prove for one facility, and lists the rest as named gaps.

**Business impact.** Phase 1 (no server change): a useful, safe screen for facility staff in the existing release, lowest risk. Phase 2 (one small server change, estimated as one service-level filter plus one field on `/access/me`): the full reporting and task picture. Risk if skipped: facility staff keep using several separate pages and have no single "what do I do today" view.

---

## 1. The user and their jobs-to-be-done

Who: staff assigned to one facility. Personas from `docs/ui-ux/permissions.md`: facility administrator, facility registrar, facility surveillance officer, and clinicians or midwives assigned to the facility. Facility access in this system is a grant whose scope is `facility:<uuid>` (table `access_grant.resource_scope`).

| Job, in plain words | Needs |
|---|---|
| "Did we send what we owe, and on time?" | Reporting completeness, next due date |
| "Is anything unusual happening here?" | Signals and notifications for my facility, overdue notifications |
| "What is waiting for me?" | Items to classify, review, acknowledge, correct |
| "Do we have stock, and is any about to expire?" | Stock positions with source time and expiry |
| "How are my programmes doing?" | Programme indicators my grants allow, with small numbers withheld |
| "Is my team and equipment working?" | Staff verification, device sync (later) |

Not for: district, regional, national or clinical-record browsing. Those keep their own pages.

## 2. Route, gating and how it is registered

- **Friendly URL:** `/my-facility`. Chosen over `/facility` because `/facilities` (the register) already exists and the two would be confused in menus and by screen readers. Whole-segment route matching means there is no technical collision. No module codes in the URL, title or menu. Label keys: `nav.facilityDashboard` ("My facility" / "Mon établissement") and `desc.facilityDashboard`.
- **Registration:** add one entry to `REGISTERED` and `AVAILABILITY` in `apps/web/src/routes.ts`: key `facilityDashboard`, base `/my-facility`, group `overview`, icon `hospital`, `namespace: null`, `inSidebar: true`, `hasRecords: false`, `hasReports: false`, stage `cross-cutting`, `enabled: true`. Because `namespace` is null the generic `allowed()` would admit everyone, so this area needs its own rule: **visible only when the person holds at least one of the facility-scoped read capabilities below.** Add the area to `CROSS_CUTTING` in `routes.test.ts` and document it in `routes.md`.
- **Capabilities that gate visibility (any one), all read from `Capabilities.FACILITY_SCOPED` or the facility-scoped programme list:**
  `surveillance.overview.read`, `surveillance.cases.read`, `surveillance.notifications.read`, `logistics.commodities.read`, `programmes.maternal-health.read`, `programmes.hiv.read`, `programmes.tuberculosis.read`, `programmes.noncommunicable-diseases.read`, `programmes.neglected-tropical-diseases.read`, `surveillance.one-health.read`, `integrations.civil-registration.read`.
  A person with only national reading roles (for example `dashboard.read`) does not see this area; they keep `/dashboard`.
- **Server remains the authority.** The browser only hides the menu item. Every request goes through `Gate.requireScoped` / `requireScopes`, which return the set of facility ids the caller's grants cover and filter in SQL before any page limit. A hidden or forged URL returns the server's refusal, shown as the standard "not allowed" page.

## 3. Data map: every section, its real source, and honest status

Facts used: `Capabilities.FACILITY_SCOPED` lists the facility-scoped keys (commodities, surveillance overview/cases/notifications, one-health, maternal, civil registration); HIV, TB, NCD and NTD are facility-scoped through `Capabilities.facilityScoped`. A search for `requireScoped`, `requireScopes`, `canScoped`, `heldScopes` finds only: `Gate`, `Capabilities`, `SurveillanceService`, `OneHealthService`, `CommodityService`, `CivilRegistrationService`, `MaternalService`, `HivService`, `TuberculosisService`, `NcdService`, `NtdService`. Every other service below checks tenant-wide roles.

Base for URLs: `/api/v1`. Foundation paths are under `/api/v1/foundation`.

| # | Dashboard section | Endpoint(s) (existing) | Fields used | Capability | Facility scoping | Status | Empty / partial / error |
|---|---|---|---|---|---|---|---|
| 0 | Who am I, what may I see | `GET /foundation/access/me` | `subject`, `roles`, `capabilities` | none (signed in) | n/a | **AVAILABLE NOW** | Not signed in: public page. No capabilities: existing no-access page. |
| 1 | Facility header (name, code, status, licence expiry, eligibility) | `GET /foundation/facilities/{ref}` (needs the facility id) | `officialCode`, `state`, `licenceExpiry`, `eligibleForOfficialReports`, `geographyCode` | `facilities.read` | **Tenant roles only.** `FacilityService` does not use `requireScoped`. `/access/me` returns no facility ids. | **GAP** (no way to learn "my facility id", and read not facility-scoped) | Show only "Your facility" with the label from section 4 if any is exposed; otherwise omit, never invent a name. |
| 2 | Reporting completeness and next due | `GET /reports/performance/obligations`, `GET /reports/performance/report?period=` | `expected`, `received`, `completenessPercent`, `onTime`, `timelinessPercent`, `dueAt`, `status` | `reports.facility-performance.read` (roles facility_admin, district_officer, analyst) | **Tenant-wide.** Returns every facility's rows. | **GAP** (needs `facilityRef` filter on the server) | "Not available for your facility yet". A facility with no report is "no report received", never 0%. |
| 3 | Signals needing action | `GET /surveillance/report`, `GET /surveillance/signals?state=` | report: `signalsPendingClassification`, `quarantined`, `classified`, `averageIngestionLatencyMinutes`; signal: `signalId`, `conditionCode`, `state`, `classification`, `eventTime`, `ingestedAt` | `surveillance.cases.read` (list), `surveillance.overview.read` (report) | **Facility-scoped** in SQL before the cap | **AVAILABLE NOW** | Empty list: "Nothing waiting". Failure: standard retry notice; counts are not shown as 0. |
| 4 | Notifications (sent, awaiting receipt, overdue, escalated) | `GET /surveillance/report`, `GET /surveillance/notifications` | `notificationsAcknowledgedOnTime`, `notificationsAwaitingReceipt`, `notificationsOverdue`, `notificationsEscalated`; notification `state`, `deadline` | `surveillance.notifications.read` | **Facility-scoped** | **AVAILABLE NOW** | As above. Overdue highlighted with text plus icon, not colour alone. |
| 5 | Pending tasks | Derived from 3 and 4 only (to classify, awaiting receipt, overdue). Reviews, approvals and data-quality tasks: see rows 6 to 8 | counts only | as rows 3 and 4 | Facility-scoped | **PARTIAL** (surveillance tasks only) | Each task count links to the existing page, which applies its own checks. |
| 6 | Data-quality issues | `GET /reports/data-quality/issues`, `/report` | `unresolvedBySeverity`, `unresolvedByRule` | `reports.data-quality.read` (roles data_steward, facility_data_officer) | **Tenant-wide** | **GAP** | "Not available for your facility yet." |
| 7 | Facility report submissions (draft, approved, sent, accepted) | `GET /reports/government/summary`, `/submissions` | `drafts`, `approved`, `sendFailed`, `accepted`, `acceptedOnTime` | `reports.facility.read` | **Tenant-wide** (not in `FACILITY_SCOPED`) | **GAP** | As row 6. |
| 8 | Programme indicators | Maternal `GET /programmes/maternal-health/report`; HIV, TB, NCD, NTD `GET /programmes/<programme>/report` (**verify** each path and shape against its controller before building) | maternal: `indicators[]` cells with suppression, `unverifiedEvents`, `definitionVersion`, `suppressionThreshold` | each programme's `…report.read` | **Facility-scoped** (`requireScopes`) | **AVAILABLE NOW** for maternal; HIV/TB/NCD/NTD **AVAILABLE NOW pending verify** | Withheld small numbers show "withheld", never 0. Show `definitionVersion` and a "synthetic data" label. |
| 9 | Stock and expiry | `GET /logistics/commodities/positions` | items: `productCode`, `lotRef`, `locationRef`, `quantity`, `unit`, `observedAt`, `expiryDate`, `sourceVersion`; page: `sourceWatermark` | `logistics.commodities.read` | **Facility-scoped** | **AVAILABLE NOW** | Show the source watermark (freshness) next to every figure. No data: "No stock position received yet", not zero. |
| 10 | Cold chain | `GET /logistics/cold-chain/sensors`, `/lots`, `/report` | `calibrationState`, `lastReadingAt`, `freshness`; report `openExcursions` | `logistics.cold-chain.read` | **Tenant-wide** (not facility-scoped) | **GAP** | As row 6. |
| 11 | Team (staff verification) | `GET /administration/health-workers/report` and `/workers` | counts by status | `administration.health-workers.read` | **Tenant-wide** | **GAP** | As row 6. |
| 12 | Devices and sync | `GET /synchronisation/report`, `/devices` | `devicesByState`, `conflictsOpen`, `maxBacklog…` | `synchronisation.read` | **Tenant-wide** | **GAP** | As row 6. |
| 13 | Recent activity | Audit trail `GET /foundation/audit/register` | actor, action, time | `audit-trail.read` | **Tenant-wide, sensitive** | **GAP, not recommended**: personal activity belongs on the existing audit page | Omit. Link to the audit page only for people who hold `audit-trail.read`. |

Rule for every aggregate on the page: show **scope** (this facility), **period** (the report period or "as at" time), **freshness** (source time or watermark) and **completeness** (what is missing). Missing, withheld and zero are three different things and look different. No number is ever computed in the browser from a wider data set.

## 4. Layout blueprint

```mermaid
flowchart TD
  A["Header: My facility - scope, period, freshness"] --> B["Quick actions (only those the person may perform)"]
  B --> C["Needs attention: overdue notifications, signals to classify"]
  C --> D["Reporting status: completeness, next due (Phase 2)"]
  D --> E["Programmes: indicators my grants allow"]
  E --> F["Stock and expiry"]
  F --> G["Team, devices, cold chain (Phase 2)"]
```

Quick actions come before figures. They are links to existing pages (for example "Classify signals", "Review notifications", "Record stock"), each shown only if the matching capability is held; the target page enforces it again.

| Width | Layout |
|---|---|
| 360 | Single column. Header, then quick actions as a vertical list of 44px rows, then each section as a full-width card in the order above. Tables become labelled record cards. No horizontal scroll. |
| 768 | Two columns for the figure cards; "Needs attention" spans both. Quick actions as a wrapped row. |
| 1280 | Three-column grid under a two-row header: attention and reporting on the left two-thirds, programmes and stock right, team/devices full width below. Content maximum 1440px. |

Every card has: title, one-line plain explanation, the figure or list, its scope/period/freshness line, and a "View all" link to the existing page. Calm entrance only; reduced motion respected. No gradients, shadows or glow; tokens from `docs/ui-ux/tokens.css`.

## 5. Sections (summary)

1. **Header**: "My facility"; facility name only if the server exposes it (Phase 2); scope line; last refreshed.
2. **Quick actions**.
3. **Needs attention**: signals pending classification; notifications overdue, awaiting receipt, escalated.
4. **Reporting status** (Phase 2): completeness, timeliness, next due date, "no report received" state.
5. **Programmes**: maternal, HIV, TB, NCD, NTD cards the grants allow; withheld cells marked.
6. **Stock and expiry**: positions with source time; expiring soon highlighted with text.
7. **Team and devices** (Phase 2).
8. **Cold chain** (Phase 2).

Not included: recent activity (see row 13).

## 6. Permission matrix by persona

Roles are presentation defaults from `permissions.md`, not grants. The server decides; this is what the page should expect.

| Persona | Surveillance (3, 4) | Stock (9) | Programmes (8) | Phase 2 sections (2, 6, 7, 10 to 12) |
|---|---|---|---|---|
| Facility administrator (`facility_admin`) | Only if granted surveillance keys at facility scope | If granted at facility scope | Only if granted | Needs the Phase 2 server change. Today the performance role is tenant-wide. |
| Facility registrar | No default | No default | No | No |
| Facility surveillance officer | Yes at facility scope | No default | No | No |
| Midwife, clinician, programme staff | No | No | Own programme, facility scope | No |
| Pharmacist, logistics officer | No | Yes at facility scope | No | No |
| District or regional officer | Not this page (no area hierarchy yet, see section 8) | | | |
| National user | Not this page; uses `/dashboard` | | | |
| Support, administrator without clinical keys | Never default | | | |

A person whose capabilities give them none of the gating keys does not see the menu item. A person with some sees only those sections; absent sections are not rendered empty.

## 7. Acceptance checks and test plan

Evidence rules from `docs/ui-ux/acceptance.md` apply (UI-05, UI-07, UI-09, UI-11 to UI-14, UI-17).

- **Unit (Vitest):** the visibility rule for the new area against the capability list (positive and negative); route registered, whole-segment matched, listed in `CROSS_CUTTING`; EN/FR dictionary parity for every new key; no module codes in any rendered string.
- **Browser, stubbed API (Playwright, synthetic JSON):** all states per section: loading, empty, ready, partial (some sections forbidden), stale, error with retry, withheld small cell, missing figure shown as "not available" and never 0; 401 ends the session; forbidden direct URL; keyboard order and focus after route change; axe clean with and without reduced motion; six widths (360, 390, 768, 1024, 1280, 1440) in English and French with long values: no overflow, no text under 14px, 44px targets. A stub test proves a facility section is **not** computed client-side from a tenant-wide list.
- **Real-stack (existing `e2e-real`):** a facility-scoped synthetic user sees only their facility's signals and stock; a user with a grant for a different facility sees none of them; a tenant-scope national user does not get the menu item. **Status today: PARTIAL.** The real-stack suite needs the backend and PostgreSQL and is not run in this session's tooling; mock UI tests must not be presented as authorisation proof.
- **Server (Java, only if the Phase 2 change is approved):** tests that the new facility filter on performance, data-quality and cold-chain returns only granted facilities and that `/access/me` lists only the caller's facility ids.
- **Evidence to record:** commit SHA, CI job links, screenshots at six widths in both languages, and a row in `docs/engineering/audit-tracker.md` with reused versus new pieces (reuses `Page`, `PageHeader`, `Section`, `Table`, `StatusBadge`, `Async`, `FilterBar`, existing `api()` and capability model; nothing in `third_party/healthcore` applies to a UI home screen).

## 8. Gaps and decisions for the owner

1. **Which facility is mine?** `/access/me` returns subject, roles and capabilities, with no facility ids. Decision: approve adding the caller's facility ids (and names) to `/access/me`. Small server change; needed for the header and for Phase 2.
2. **Performance, data-quality, cold-chain, devices, health-worker and report-submission data are national.** Decision: approve adding a facility filter, enforced on the server before any list limit, following the pattern already used in `SurveillanceService` and `CommodityService`. Until then these sections show "not available for your facility yet".
3. **No district or regional hierarchy.** The existing audit-tracker notes record that scoping is by single facility only. District and regional versions of this dashboard are a separate decision.
4. **Programme report paths for HIV, TB, NCD and NTD were not read line by line.** Verify path and response shape against each controller before building those cards.
5. **Route name:** `/my-facility` proposed. Say if you prefer `/facility`.
6. **Recent activity** is deliberately left out of the home screen (sensitive, tenant-wide).
7. **Real-stack proof** of facility isolation is PARTIAL in this environment. All eight national release gates remain OPEN; this screen shows synthetic data only and carries the "synthetic test data" marking the other pages use.
8. **Wording and French:** all new text needs a native-speaker review before release.

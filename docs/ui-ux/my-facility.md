# My facility (`/my-facility`)

Cross-cutting home screen for people who work at one facility. It is not one of the specified modules, so it has no entry in `routes.json`; the design, data map and open decisions are in [facility-dashboard.md](facility-dashboard.md). The route is registered in `apps/web/src/routes.ts` as `facilityDashboard` (stage `cross-cutting`, group Overview).

## Visibility

Shown in the sidebar and routable only when the person holds at least one capability that unlocks a data section: `surveillance.overview.read` (Needs attention), `programmes.maternal-health.report.read` (maternal indicators) or `logistics.commodities.read` (Stock and expiry). A capability that unlocks only a quick-action link (for example `surveillance.notifications.read` on its own) does not open this page; that person uses the target page directly. National-only roles do not see it. The browser only hides the menu item; the server checks every request.

## Sections and their (existing) sources

| Section | Endpoint | Capability | Notes |
|---|---|---|---|
| Today (quick actions) | none | per target area | Links to existing pages the registry allows |
| Needs attention | `GET /api/v1/surveillance/report` | `surveillance.overview.read` | Signals and notifications; overdue shown with text and icon; a failed load is "not available", never 0 |
| Programme indicators (maternal) | `GET /api/v1/programmes/maternal-health/report` | `programmes.maternal-health.report.read` | Withheld small cells shown as withheld; definition version shown |
| Stock and expiry | `GET /api/v1/logistics/commodities/positions` | `logistics.commodities.read` | Source watermark shown; only items expiring within 90 days listed |
| Reporting status | none | n/a | Deliberately "not available for your facility yet": the server returns reporting completeness for the whole country, so it is not shown here |

Every call is limited by the server to the caller's facilities. The page never filters or computes a facility figure from wider data. Synthetic test data only; all eight release gates remain OPEN.

## Not built yet (see the blueprint, section 8)

Facility name and licence header (the server does not yet say which facility a person is assigned to), reporting completeness and tasks, data quality, cold chain, team and devices, and the HIV, TB, NCD and NTD cards (paths to be verified against each controller).

## Freshness

The masthead shows **Page loaded** (the browser's own load time), not a data time. Real source times appear beside the figures they belong to: the stock list shows the source watermark returned by the server. The surveillance and maternal reports return no data time, so none is shown for them.

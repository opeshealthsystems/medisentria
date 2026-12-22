# National overview (`/national-overview`): user guide and data map

The home for a national programme officer, in the Medicuria pattern (see `medicuria-pattern.md`; look from drawings 12 and 19, wording and menus are MEDISENTRIA's). A cross-cutting page with no module code in its address or text.

## Who sees it
The sidebar entry shows when the server grants `dashboard.region.read` or `emergencies.coordination.read`. Each section needs its own capability and is hidden without it. If none of the section capabilities is held the page says "Your grants do not include this section".

## What each part reads (existing endpoints only)
| Part | Endpoint | Capability | Notes |
|---|---|---|---|
| What the figures cover, area picker | `GET /dashboard/region` | `dashboard.region.read` | One area at a time, chosen from the areas the server lists |
| Programme indicators, Reporting | `GET /dashboard/region` (`total` row) | `dashboard.region.read` | Grouped by source; Reporting holds the facility-reporting and data-quality sources |
| Outbreak responses open, tasks overdue | `GET /surveillance/outbreaks/report` | `surveillance.outbreaks.report.read` | Server-limited to the person's scope |
| Emergencies open, escalations pending | `GET /emergencies/coordination/report` | `emergencies.coordination.report.read` | Server-limited to the person's scope |
| Programme areas | none (links) | each programme area's own read capability | Only areas the person can open |

## Honesty rules
- Figures are for the selected area only. The page says so and never labels them a country total; the server publishes no country-wide total.
- A figure is a number only when the server returns status OK. Withheld small counts, missing data and not-permitted show as words, never 0. A failed section shows "Not available" with a retry.
- **Gap:** reporting completeness as a percentage is not published by any endpoint; the page says so and shows reports due and overdue instead.

## Behaviour
Refresh button re-reads every section. English and French. Mobile first, flat, tokens only, targets of at least 44px.

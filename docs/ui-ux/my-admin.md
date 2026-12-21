# Administrator home (`/my-admin`): user guide and data map

A cross-cutting home in the Medicuria pattern (same frame as `my-work.md`), for people who run the platform or their organisation: access, integrations, monitoring, backups and support. It is not a contract module, so it has no module code in its address or text.

## Who sees it
The sidebar entry shows when the server grants any of `team-access.read`, `operations.backups.read`, `operations.monitoring.read`, `support.incidents.read` or `integrations.exchanges.read`. Each section also needs its own report capability (`<area>.report.read`); without it the section is absent. With none, the page says "Your grants do not include this section". Gating is by capability, never by role name.

## What each part reads (existing endpoints only)
| Section | Endpoint | Capability |
|---|---|---|
| Access: grants ending within 30 days, denied attempts | `GET /access/report` | `team-access.report.read` |
| Monitoring: incidents, open incidents | `GET /operations/monitoring/report` | `operations.monitoring.report.read` |
| Backups: unresolved exceptions, restore success rate, average restore time | `GET /operations/backups/report` | `operations.backups.report.read` |
| Support: open cases, past response time, security cases | `GET /support/incidents/report` | `support.incidents.report.read` |
| Integrations: waiting, undelivered, set aside | `GET /integrations/exchanges/report` | `integrations.exchanges.report.read` |

Every figure is computed by the server. A figure the server does not return (for example a restore success rate with no restores) shows "Not available", never 0. A failed section shows an error with Retry; the others still show.

## Behaviour
Refreshes every minute while visible, with a Refresh button and an "Updated hh:mm" label. English and French. Each card links to the full area, shown only if the person may open it.

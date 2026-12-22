# Auditor home (`/my-audit`): user guide and data map

A cross-cutting home in the Medicuria pattern (same frame as `my-work.md`), for people who review the platform: audit trail, access reviews, integrity checks and exports. It is not a contract module, so it has no module code in its address or text.

## Who sees it
The sidebar entry shows when the server grants any of `audit-trail.read`, `reports.exports.read` or `team-access.report.read`. Each section needs its own capability; without it the section is absent. With none, the page says "Your grants do not include this section". Gating is by capability, never by role name.

## What each part reads (existing endpoints only)
| Section | Endpoint | Capability |
|---|---|---|
| Audit trail: chain integrity, entries verified | `GET /audit/verification` | `audit-trail.read` |
| Audit trail: entries recorded, allowed, denied | `GET /audit/coverage` | `audit-trail.read` |
| Access reviews: grants ending within 30 days, denied attempts | `GET /access/report` | `team-access.report.read` |
| Exports: awaiting decision, approved, sent, failed | `GET /reports/exports/report` | `reports.exports.report.read` |

Every figure is computed by the server. A missing figure shows "Not available", never 0. A broken audit chain is shown in the integrity figure and in "Needs attention". A failed section shows an error with Retry; the others still show.

## Behaviour
Refreshes every minute while visible, with a Refresh button and an "Updated hh:mm" label. English and French.

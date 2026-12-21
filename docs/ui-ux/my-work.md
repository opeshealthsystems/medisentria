# My work (`/my-work`): user guide and data map

The first dashboard drawn in the Medicuria pattern (see `medicuria-pattern.md`), for the surveillance officer demo login (`officer.synthetic`). It lives in its own frame (`components/pattern/PatternShell.tsx`); every other page keeps the existing shell. A cross-cutting page, not one of the contract modules, so it has no module code in its address or text.

## Who sees it
The sidebar entry shows when the server grants any of `surveillance.cases.read`, `surveillance.notifications.read` or `surveillance.overview.read`. Each section also needs its own capability and is hidden or shows "Your grants do not include this section" without it. The server still limits every list and figure to the facilities the person is granted; the browser filters nothing wider.

## What each part reads (existing endpoints only)
| Part | Endpoint | Capability | Notes |
|---|---|---|---|
| Four main figures, set-aside figure, needs-attention list | `GET /surveillance/report` | `surveillance.overview.read` | Current position, server-computed |
| Signal queue, recent signals, next signal | `GET /surveillance/signals` | `surveillance.cases.read` | Newest 200 only; the page says so when the cap is reached |
| Overdue banner, bell, row urgency | `GET /surveillance/notifications` | `surveillance.notifications.read` | |
| Outbreak responses open | `GET /surveillance/outbreaks/incidents` | `surveillance.outbreaks.read` | Not closed and not ruled out |
| Lab results not yet linked | `GET /surveillance/laboratory/results` | `surveillance.laboratory.read` | Effective results with no case link |

Queue groups come from stored values: Waiting = state CANDIDATE; Set aside = QUARANTINED; In review = CLASSIFIED with an open notification; Escalated = notification ESCALATED; Done = CLASSIFIED with no open notification. Retracted signals are not listed. Pill colour is chosen from those stored values, never from the word.

## Gaps (shown as "Not available", never as 0)
- **Reporting, last 5 weeks:** the server publishes no weekly reporting history.
- **Completeness:** no endpoint reports it; the page says so in the data-basis line.
- **Per-user recent activity:** none; "Recent signals" shows the newest signals instead.
- **Server-side paging and counts per group:** the signals list is not paged; group counts are taken from the newest 200.

## Behaviour
Updates every minute while the tab is visible, with a Refresh button and an "Updated hh:mm" label (the time fresh data last arrived). Keyboard: Ctrl+K or `/` focuses page search, `?` shows shortcuts, Esc closes panels. Print gives a plain daily summary marked as synthetic. English and French throughout.

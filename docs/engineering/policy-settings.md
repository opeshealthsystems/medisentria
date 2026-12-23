# In-app policy settings

Screen `/administration/settings`; API `/api/v1/foundation/settings`; catalogue `foundation/settings/Setting.java`; migration `V2026121500__policy_settings.sql` (two append-only tables, forced row-level security).

## How a change works
1. A security or organisation administrator proposes a value with a reason (`foundation_administration` purpose).
2. A different security administrator or privacy officer approves or rejects it with fresh two-step sign-in. Self-decision is refused and audited.
3. Approval is effective at once, for that organisation only. Who, when, old, new and both reasons are kept; nothing can be updated or deleted.

Approval is refused if the value is out of range or the value in force changed since the proposal (propose again). With no approved value the standard value applies, equal to the earlier hardcoded one. A stored value that is unreadable or out of range is ignored (standard value, warning logged). Values are per organisation inside national limits fixed in code; there is no national administrator role.

## Settings

| Setting | Standard | Limits |
|---|---|---|
| Small-count hiding threshold | 5 | 5 to 20, raise only |
| Feed stale after (days) | 7 | 1 to 31 |
| Stock report too old (days) | 35 | 7 to 90 |
| Expiry warning window (days) | 90 | 30 to 365 |
| Low stock / overstock (days of stock) | 30 / 180 | 7 to 90 / 91 to 730 |
| Support response: critical, high, medium, low (hours) | 1, 4, 24, 72 | 1-4, 1-24, 4-72, 24-168 |
| Device clock difference (hours) | 24 | 1 to 24 |
| Offline reference data life (days) | 7 | 1 to 7 |
| Longest device enrolment (days) | 366 | 1 to 366 |
| Longest access grant (days) | 366 | 1 to 366 |
| Government reports: always need an approved recipient code | no | yes or no; DHIS2 always needs one |
| Government reports: facilities without a recipient code stop the report | no (left out and listed) | yes or no |
| Facility malaria report: by week | no (by month) | yes or no |
| Received notifications: accept version 1.0 / version 1.1 (corrections) | yes / yes | yes or no |
| Text reminder: days before a dose is due | 3 | 0 to 30 |
| Text reminders: most per person in a week | 2 | 1 to 7 |
| Text reminders: no message from / before (hour, country's time) | 20 / 8 | 17 to 23 / 6 to 12 |

Deployment only (operator, stricter only; a bad value stops start-up): `MEDISENTRIA_STEP_UP_WINDOW_SECONDS` (60 to 900), `MEDISENTRIA_SUPPORT_MAX_ACCESS_MINUTES` (15 to 480).

## Effects worth knowing
- A support target applies to cases opened after its approval.
- After the threshold is raised, older dashboard and map snapshots, exports and research outputs that would show a smaller count cannot be approved or released; prepare them again. Already stored or already released figures are not rewritten, so comparing an old and a new report may still allow subtraction.
- A shorter grant limit is re-checked when a pending grant is approved; approved grants and enrolled devices keep their end dates.
- Raise only: a threshold set too high cannot be lowered from the screen, hence the ceiling of 20.

## Not wired
Offline batch size (200, operator value in the inventory); a from-a-stated-date option for the threshold (it takes effect at approval); expiry-warning horizons, cold-chain silence, retry counts and other rows of the inventory outside its first batch; tenant suspension (separate work).

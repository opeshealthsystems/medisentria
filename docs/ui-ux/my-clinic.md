# Clinician (`/my-clinic`): user guide and data map

A role home in the Medicuria pattern (see `medicuria-pattern.md`), built like My work. A cross-cutting page, not one of the contract modules, so it has no module code in its address or text.

## Who sees it
The sidebar entry shows when the server grants any of `programmes.child-health.read`, `programmes.maternal-health.read` or `surveillance.cases.read`. Each section also needs its own capability and shows "Your grants do not include this section" without it. Access is decided by capabilities the server computes, never by role names. The server limits every list and figure to what the person is granted.

## What each part reads (existing endpoints only)
| Part | Endpoint | Capability | Notes |
|---|---|---|---|
| Open referrals and measurements-to-verify figures; follow-up queue | `GET /programmes/child-health/records` | `programmes.child-health.read` | Queue lists referrals with no outcome, soonest due first, first 25 |
| Mother visits and newborn links to verify | `GET /programmes/maternal-health/report` | `programmes.maternal-health.read` | |
| Signals waiting to be classified | `GET /surveillance/signals` | `surveillance.cases.read` | Count of signals in state CANDIDATE |

## Gaps (shown as "Not available", never as 0)
- **Coverage:** needs the child health report with a period; the home says so and points to the reports.
- A figure the server does not return, or a section that fails to load, is shown as "Not available".

## Sections
Welcome and three actions (child health, maternal health, case register); figures strip; follow-up queue with All open / Overdue filter; Needs attention; Coverage. English and French throughout. Tests: `e2e/my-clinic.spec.ts` (synthetic stub `e2e/myHomesStub.ts`).

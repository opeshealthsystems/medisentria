# Records (`/my-records`): user guide and data map

A role home in the Medicuria pattern (see `medicuria-pattern.md`), built like My work. A cross-cutting page, not one of the contract modules, so it has no module code in its address or text.

## Who sees it
The sidebar entry shows when the server grants any of `identity.patients.read`, `programmes.child-health.read` or `programmes.maternal-health.read`. Each section also needs its own capability and shows "Your grants do not include this section" without it. Access is decided by capabilities the server computes, never by role names.

## What each part reads (existing endpoints only)
| Part | Endpoint | Capability | Notes |
|---|---|---|---|
| Possible duplicates, changes awaiting a decision, unmatched sources, corrections recorded | `GET /identity/patients/report` | `identity.patients.read` | Server-computed |
| Person records list | `GET /identity/patients/records` | `identity.patients.read` | First 10 shown; the register has the full list |
| Child measurements to verify | `GET /programmes/child-health/records` | `programmes.child-health.read` | |
| Mother visits and newborn links to verify | `GET /programmes/maternal-health/report` | `programmes.maternal-health.read` | |

## Gaps
A figure the server does not return, or a section that fails to load, is shown as "Not available", never 0. There is no per-person list of corrections without opening a record; the corrections figure links to the person register.

## Sections
Welcome and three actions (person register, child records, maternal records); figures strip; person records table; Needs checking. English and French throughout. Tests: `e2e/my-records.spec.ts`.

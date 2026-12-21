# Coverage audit, 2026-12-21

Scope: what the signed-in web app covers today (read from `apps/web/src/routes.ts`) against the Medicuria drawing pack personas. Generated from the code, not from memory. All figures are for the web app only; backend coverage is proven by the Java tests in CI.

## Bottom line

- **67 areas are enabled**, 61 with a record page and 60 with a report page, every one with the new app look (axe zero violations, EN and FR, reduced motion).
- **Role homes:** 5 exist (a surveillance officer's "My work"; facility, district and regional dashboards; national overview; my approvals) plus the Overview index. Four personas have no tailored home yet: clinician, administration/IT, records, auditor. The national programme officer (`/national-overview`) and approver (`/my-approvals`) homes are built.
- **Not yet built:** no form or report is known to be missing from the 67 areas, but that claim is only as good as the original scope list (`docs/specifications/v3.14.0/scope.json`); a line-by-line comparison of each area against its original page spec is the next audit step.
- **Not verifiable here:** the real backend (Java 25 needed, sandbox has 21). CI runs it.

## Areas by section

| Section | Areas | With record page | With report page |
|---|---|---|---|
| administration | 16 | 16 | 15 |
| analytics | 5 | 5 | 5 |
| community | 1 | 1 | 1 |
| emergencies | 1 | 1 | 1 |
| governance | 2 | 2 | 2 |
| integrations | 4 | 4 | 4 |
| logistics | 2 | 2 | 2 |
| operations | 3 | 3 | 3 |
| overview | 7 | 1 | 1 |
| programmes | 10 | 10 | 10 |
| reports | 4 | 4 | 4 |
| surveillance | 12 | 12 | 12 |

## Role homes: built and missing

| Persona (pack drawing) | MEDISENTRIA home today | Status |
|---|---|---|
| Surveillance officer | `/my-work` | Built |
| Facility, district, regional staff (Director, 12) | `/dashboard/facility`, `/dashboard/district`, `/dashboard/region` | Built (server data, headline strip) |
| Health programmes (19) | Programme areas (10) via Overview | Index only, no tailored home |
| Clinician (Doctor, 2) | Overview index | **Missing home** |
| Administration / IT (15) | Administration areas (16) via Overview | **Missing home** |
| Records (21) | Overview index | **Missing home** |
| National programme officer | `/national-overview` | Built (server data; area-scoped, never a country total) |
| Approver (maker-checker) | `/my-approvals` | Built (eight existing approval queues; own requests separated) |
| Auditor | Audit trail area | **Missing home** |

Pack drawings for hospital cash, payroll, pharmacy-retail and similar hospital-only workflows are out of scope for a national surveillance platform and are deliberately not built.

## Next steps

1. Build the four missing role homes on the shared pattern (one PR each, stubbed-API tests, axe).
2. Line-by-line compare every area against its original page spec and record gaps here.
3. Demo data mode so every workflow can be viewed populated.
4. Release pack: checklist, rollback plan, gate evidence. Nothing is deployed; all eight national release gates remain OPEN.

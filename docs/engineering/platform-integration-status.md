# Platform integration status

Branch `build/claude-platform-integration`. States: UNSTARTED, IN_PROGRESS, BLOCKED, VERIFIED. A module is never VERIFIED here until all original and mapped legacy requirements are evidenced.

| Group | Module | State | Evidence / next action |
|---|---|---|---|
| Gate | HC-READY-FOUNDATION | VERIFIED (foundation scope only) | `healthcore-readiness.md`, real-stack run 48161476870 |
| Gate | HC-REUSE-LATER: person matching, offline clock | approved, integration pending | Integrated only with MS-11 and CORE-19 respectively |
| A | CORE-01, 03, 06, 07, 09, 17 | IN_PROGRESS (PARTIAL scenarios, see `traceability.csv`) | Real OIDC sign-in and real-stack smoke added; next: facility review/activation and terminology release usage against the real API |
| A | CORE-02, 24, 04, 05, 08, 16 | UNSTARTED | After the gate |
| B | MS-03 case signals | PARTIAL | `surveillance/SurveillanceService`, V11, `pages/surveillance.tsx`; tests `SurveillanceServiceIntegrationTest` (3 tests) + real-stack journey; run [48173109448](https://github.com/opeshealthsystems/medisentria/actions/runs/48173109448). Gaps: verified lab source (MS-09), district scope, export, full case-definition configuration (MS-35) |
| B | MS-04 notifications | PARTIAL | Same code and runs. Gaps: real OHN/facility routes are synthetic, offline urgent fallback needs CORE-19, scoped export |
| B | MS-05 episode registry | PARTIAL | Link, ambiguity refusal, split, append-only correction, policy episode window, UI and reports verified: commit 4651975, [real-stack run 48178227491](https://github.com/opeshealthsystems/medisentria/actions/runs/48178227491). Open: district scoping, governed export, person-matching review (HealthCore matcher lands with MS-11) |
| B | MS-10 malaria | PARTIAL | Definitions on approved rules, confirmed-episode records, append-only evidence (no dose field), independent recurrence review, reports from the episode engine: commit 0b5562f, [real-stack run 48184374453](https://github.com/opeshealthsystems/medisentria/actions/runs/48184374453). Open: real test/treatment feeds, governed export, facility/district scoping |
| B | MS-11 vaccination | PARTIAL | Approved schedule data, people registered through the integrated HealthCore matcher, dose rules, void, explicit unknown history, overdue, coverage and dropout: commit fd26666, [real-stack run 48230081639](https://github.com/opeshealthsystems/medisentria/actions/runs/48230081639). Open: national schedule content, facility scoping, governed export |
| B | MS-34 government reporting | PARTIAL | Approved mappings, validation refusing incomplete totals, independent approval, send through a labelled TEST adapter, reconciliation of the import summary: commit 077146c, [real-stack run 48231315737](https://github.com/opeshealthsystems/medisentria/actions/runs/48231315737). Real DHIS2 conformance remains OPEN |
| B | MS-36 facility performance | PARTIAL | Obligations for active facilities, received reports, completeness and timeliness (no report is never zero), corrective tasks with independent verification: commit 674922f, [real-stack run 48232496966](https://github.com/opeshealthsystems/medisentria/actions/runs/48232496966). Facility and district scoping OPEN |
| C | CORE-19 offline operations | PARTIAL | Signed device batches, conflict quarantine, revocation and wipe, HealthCore clock integrated: [run 48234992605](https://github.com/opeshealthsystems/medisentria/actions/runs/48234992605). Key custody and clinical offline forms OPEN |
| B | MS-01 national dashboard | PARTIAL | Aggregates with small-count and differencing controls, per-figure feed freshness, reviewed-snapshot export approved by a different person: commit ff04e03, [real-stack run 48233630143](https://github.com/opeshealthsystems/medisentria/actions/runs/48233630143). Geographic scoping and real recipient OPEN |
| C, D, E | All remaining modules | UNSTARTED | After group B |

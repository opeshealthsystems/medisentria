# Platform integration status

Branch `build/claude-platform-integration`. States: UNSTARTED, IN_PROGRESS, BLOCKED, VERIFIED. A module is never VERIFIED here until all original and mapped legacy requirements are evidenced.

| Group | Module | State | Evidence / next action |
|---|---|---|---|
| Gate | HC-READY-FOUNDATION | VERIFIED (foundation scope only) | `healthcore-readiness.md`, real-stack run 48161476870 |
| Gate | HC-REUSE-LATER: person matching, offline clock | approved, integration pending | Integrated only with MS-11 and CORE-19 respectively |
| A | CORE-01, 03, 06, 07, 09, 17 | IN_PROGRESS (PARTIAL scenarios, see `traceability.csv`) | Real OIDC sign-in and real-stack smoke added; next: facility review/activation and terminology release usage against the real API |
| A | CORE-02, 24, 04, 05, 08, 16 | UNSTARTED | After the gate |
| B | MS-03, 04, 05 (existing code preserved), 10, 11, 34, 36, 01 | IN_PROGRESS | Order MS-03 -> MS-04 -> MS-05 -> MS-10 -> MS-11 -> MS-34 -> MS-36 -> MS-01 |
| C, D, E | All remaining modules | UNSTARTED | After group B |

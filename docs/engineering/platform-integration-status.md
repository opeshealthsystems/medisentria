# Platform integration status

Branch `build/claude-platform-integration`. States: UNSTARTED, IN_PROGRESS, BLOCKED, VERIFIED. A module is never VERIFIED here until all original and mapped legacy requirements are evidenced.

| Group | Module | State | Evidence / next action |
|---|---|---|---|
| Gate | HC-READY | BLOCKED (owner decision) | `healthcore-readiness.md` |
| A | CORE-01, 03, 06, 07, 09, 17 | IN_PROGRESS (PARTIAL scenarios, see `traceability.csv`) | Real OIDC sign-in and real-stack smoke added; next: facility review/activation and terminology release usage against the real API |
| A | CORE-02, 24, 04, 05, 08, 16 | UNSTARTED | After the gate |
| B | MS-03, 04, 05 (existing code preserved), 10, 11, 34, 36, 01 | UNSTARTED | After the gate |
| C, D, E | All remaining modules | UNSTARTED | After group B |

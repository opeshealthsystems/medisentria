# Audit tracker

One row per merged PR/commit. HealthCore reuse column says what was reused from `third_party/healthcore` (or "none, reason").

| Date | PR | Module | Commit | CI run | HealthCore reused | New code | Gaps / state |
|---|---|---|---|---|---|---|---|
| 2026-12-11 | (this PR) | process | - | - | n/a | Owner rules in CLAUDE.md, this tracker | - |

## Module queue

| Module | State | Branch |
|---|---|---|
| CORE-02 | IN_PROGRESS | build/claude-core02-tenant-lifecycle |
| CORE-04 | IN_PROGRESS | build/claude-core04-health-workers |
| CORE-05 | IN_PROGRESS | build/claude-core05-patient-identity |
| CORE-08 | IN_PROGRESS | build/claude-core08-consent-governance |
| CORE-24 | IN_PROGRESS | build/claude-core24-bilingual-config |
| MS-15 | IN_PROGRESS | build/claude-ms15-hiv |
| CORE-13, 21, 22, 23; MS-16..22, 24..28, 30 | UNSTARTED | - |
| PR #17 evidence collision fix | to port onto main (old base, V11 clash) | build/evidence-event-collision-v3.82 |

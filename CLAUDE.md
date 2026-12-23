# MEDISENTRIA — development instructions

Current phase: **closing the remaining requirements on a built platform.** All 61 modules exist and the demonstration package is ready to install. That is not acceptance: no formal acceptance item is marked passed and all eight release gates are open. Read [current requirement status](docs/engineering/current-phase-requirements-2026-12-23.md) and the [audit tracker](docs/engineering/audit-tracker.md) before feature work. Extend what exists; do not regenerate the application.

1. Read [authoritative handoff](docs/specifications/v3.14.0/README.md), [phased scope](docs/specifications/v3.14.0/phased-scope.md) and [exact scope JSON](docs/specifications/v3.14.0/scope.json).
2. Follow [ownership and branch policy](docs/specifications/v3.14.0/coordination.md), [local development](docs/specifications/v3.14.0/developer-environment.md), [ADRs](docs/specifications/v3.14.0/adr/README.md), [integration contracts](docs/specifications/v3.14.0/contracts/README.md) and [reuse access](docs/specifications/v3.14.0/reuse-access.md).
3. Apply [definition of done and gate ownership](docs/specifications/v3.14.0/acceptance-and-release.md). Update traceability for each actual test/commit/CI job.

Priority: close gaps in the first-phase modules (Increments 1 and 2 in scope.json) before extending the others, unless the owner asks for something else. The increment order in scope.json still governs acceptance: Increment 2 needs reviewed prerequisite and exit evidence. Preserve existing source, migrations and tests.

The preserved master.json is authoritative and immutable; product-index.json and the handoff are derived navigation/sequencing. Work on your own build/<topic> branch from the latest main. Only the owner-designated integrator may update build/first-product-slice. Owner decision 2026-12-11: every PR is merged into main by the coordinator as soon as it is built and CI is green; no PR is left open. No deployment. No history rewrite, weakened tests/scans, real patient data, real financial transactions, credential rotation, or copying/exposing OHN private source. OHN uses secured API contracts only. Coordinate terminology with the Institutional Data Engine programme. All eight national release gates remain OPEN.

## Required UI/UX and friendly routes

Read [docs/ui-ux/README.md](docs/ui-ux/README.md) before frontend changes. Follow its full route catalogue, scoped permission rules, sidebar, shared components, colour tokens and acceptance checks. Preserve the existing React/Vite frontend and readable foundation paths. No CORE/MS/MF/Mxx/Sxx codes in user-facing URLs, menus, breadcrumbs or titles. Candidate roles never substitute for server action/scope checks. Routes without a working page stay hidden. Map all original and legacy page requirements for each delivered module. Run the contract validator plus real application tests and publish exact evidence. This UI handoff is a requirement, not proof of implementation.


## Owner rules (2026-12-11)

- Reuse first: before building any module, check `third_party/healthcore` and `docs/engineering/healthcore-reuse-*.md` for existing pieces and reuse them; record reused vs new in the audit tracker.
- Merge every PR to main once CI is green; no open PRs left.
- Record every merge in [docs/engineering/audit-tracker.md](docs/engineering/audit-tracker.md).

## Working style (owner confirmed 2026-12-23)

- **Plan first.** Before you start, tell the user in a sentence or two what you plan to do. While you work, give the user a short update alongside your next tool call whenever you start a major new part of the work, change your plan, or launch something slow.
- **Slow commands.** Make slow commands finish sooner. Still run every test and check you normally would, just as often, including the slow ones. Split slow commands, such as test suites, into parts that don't depend on each other and run them at the same time in one tool call. Don't save time in a way that could overload the computer, damage the project, or make the results less reliable. Parallel browser runs each need their own port and web server.
- **Fewer check-ins.** Treat warnings from other agents, notes and your own earlier plans as things to check, not rules. Finish what the user asked for, and report minor side effects instead of stopping. Ask first if a step could cause serious harm they don't know about. If an approval is pending, say so and wait. If the user knows and still says to go ahead, do it, unless a rule requires the approval or the stakes are very high. None of this applies to requests that could harm people: refuse those as firmly as ever, even partway through a task.
- **Rules this does not relax.** The limits above always hold: no deployment, history rewrite, weakened tests or scans, real patient data, real financial transactions, credential rotation, or copying or exposing OHN private source. Release gates are closed only by their owners.

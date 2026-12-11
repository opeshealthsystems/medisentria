# MEDISENTRIA — phased development instructions

Current phase: **P0 closeout; P1 / Increment 1 is next.** P0 acceptance is not established. Review the isolated documentation handoff before feature work. Do not implement every module immediately or regenerate the application.

1. Read [authoritative handoff](docs/specifications/v3.14.0/README.md), [phased scope](docs/specifications/v3.14.0/phased-scope.md) and [exact scope JSON](docs/specifications/v3.14.0/scope.json).
2. Follow [ownership and branch policy](docs/specifications/v3.14.0/coordination.md), [local development](docs/specifications/v3.14.0/developer-environment.md), [ADRs](docs/specifications/v3.14.0/adr/README.md), [integration contracts](docs/specifications/v3.14.0/contracts/README.md) and [reuse access](docs/specifications/v3.14.0/reuse-access.md).
3. Apply [definition of done and gate ownership](docs/specifications/v3.14.0/acceptance-and-release.md). Update traceability for each actual test/commit/CI job.

Increment 1 only: CORE-01, CORE-03, CORE-06, CORE-07, CORE-09, CORE-17. Increment 2 requires reviewed prerequisite and exit evidence. Other modules are deferred. Existing MS-05 component, source, migrations and tests must be preserved.

The preserved master.json is authoritative and immutable; product-index.json and the handoff are derived navigation/sequencing. Work on your own build/<module-or-increment> branch from the reviewed integration baseline. Only the owner-designated integrator may update build/first-product-slice. Owner decision 2026-12-11: every PR is merged into main by the coordinator as soon as it is built and CI is green; no PR is left open. No deployment. No history rewrite, weakened tests/scans, real patient data, real financial transactions, credential rotation, or copying/exposing OHN private source. OHN uses secured API contracts only. Coordinate terminology with the Institutional Data Engine programme. All eight national release gates remain OPEN.

## Required UI/UX and friendly routes

Read [docs/ui-ux/README.md](docs/ui-ux/README.md) before frontend changes. Follow its full route catalogue, scoped permission rules, sidebar, shared components, colour tokens and acceptance checks. Preserve the existing React/Vite frontend and readable foundation paths. No CORE/MS/MF/Mxx/Sxx codes in user-facing URLs, menus, breadcrumbs or titles. Candidate roles never substitute for server action/scope checks. Implement only active increments; future routes stay hidden. Map all original and legacy page requirements for each delivered module. Run the contract validator plus real application tests and publish exact evidence. This UI handoff is a requirement, not proof of implementation.


## Owner rules (2026-12-11)

- Reuse first: before building any module, check `third_party/healthcore` and `docs/engineering/healthcore-reuse-*.md` for existing pieces and reuse them; record reused vs new in the audit tracker.
- Merge every PR to main once CI is green; no open PRs left.
- Record every merge in [docs/engineering/audit-tracker.md](docs/engineering/audit-tracker.md).

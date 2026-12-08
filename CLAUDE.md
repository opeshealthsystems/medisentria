# MEDISENTRIA — phased development instructions

Current phase: **P0 closeout; P1 / Increment 1 is next.** P0 acceptance is not established. Review the isolated documentation handoff before feature work. Do not implement every module immediately or regenerate the application.

1. Read [authoritative handoff](docs/specifications/v3.14.0/README.md), [phased scope](docs/specifications/v3.14.0/phased-scope.md) and [exact scope JSON](docs/specifications/v3.14.0/scope.json).
2. Follow [ownership and branch policy](docs/specifications/v3.14.0/coordination.md), [local development](docs/specifications/v3.14.0/developer-environment.md), [ADRs](docs/specifications/v3.14.0/adr/README.md), [integration contracts](docs/specifications/v3.14.0/contracts/README.md) and [reuse access](docs/specifications/v3.14.0/reuse-access.md).
3. Apply [definition of done and gate ownership](docs/specifications/v3.14.0/acceptance-and-release.md). Update traceability for each actual test/commit/CI job.

Increment 1 only: CORE-01, CORE-03, CORE-06, CORE-07, CORE-09, CORE-17. Increment 2 requires reviewed prerequisite and exit evidence. Other modules are deferred. Existing MS-05 component, source, migrations and tests must be preserved.

The preserved master.json is authoritative and immutable; product-index.json and the handoff are derived navigation/sequencing. Work on your own build/<module-or-increment> branch from the reviewed integration baseline. Only the owner-designated integrator may update build/first-product-slice. No merge or deployment. No history rewrite, weakened tests/scans, real patient data, real financial transactions, credential rotation, or copying/exposing OHN private source. OHN uses secured API contracts only. Coordinate terminology with the Institutional Data Engine programme. All eight national release gates remain OPEN.

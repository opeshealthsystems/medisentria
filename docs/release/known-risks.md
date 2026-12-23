# Known risks (ranked)

| # | Risk | Severity | Owner (proposed) | Evidence / mitigation |
|---|---|---|---|---|
| 1 | All eight national release gates are OPEN; no legal, clinical, security, hosting or completeness sign-off | Critical | Repository owner, gate owners | `gate-evidence.md` |
| 2 | Real-backend behaviour is proven only in GitHub CI (JDK 25, PostgreSQL 18) and on synthetic data; never run on production-like hosting | High | Release engineer / SRE | `real-stack-smoke.yml`; run on staging first |
| 3 | The packaged sign-in service, second factor and step-up are proven in CI only, not on real hosting; an outside national provider is untested and its organisation and facility claims undecided | High | Security lead, IdP owner | `deploy/install-verify.sh`; checklist section 4 |
| 4 | First-administrator tool (`first-administrator.md`) is tested on disposable databases and in the installation check; not rehearsed on real hosting | Medium | Release engineer, security lead | `FirstAdminBootstrapIntegrationTest` |
| 5 | Clinical rules, schedules and protocols are synthetic and unreviewed | Critical for real use | Health authority, clinical governance | REL-02 |
| 6 | No approved Cameroon hosting, backup, DR, load test; the outside audit copy is only as safe as its storage | High | Infra/SRE, privacy/legal | `hosting-and-versions.md`, gap register |
| 7 | Real DHIS2 and national ID integrations are mocks | High | Integration lead, OHN owner | REL-06 |
| 8 | 46 of 60 module areas are visible but outside the agreed phased scope and have the weakest evidence; 14 modules have 26 required fields with no trace in code | High | Product lead | `requirements-audit.md` |
| 9 | Closed "national SaaS run" tenant-isolation branches (more than 70 on origin) have never been reviewed by the owner; some isolation checks may exist only there | Medium-High | Security lead, repository owner | `git branch -r | grep national-saas` |
| 10 | Branch clean-up pending an admin (104 merged branches, delete script `dev/delete-merged-branches.sh`, list `docs/engineering/branch-cleanup-2026-12-21.md`) | Low | Repository admin | Housekeeping, not a go-live blocker |
| 11 | French wording has no native-speaker review | Medium | Product owner | Public and signed-in text in `apps/web/src/*Text.ts`, `codes.ts` |
| 12 | Stock and expiry figures (commodities, cold chain) freshness not proven; some lists capped by design; records without a facility reference are outside every dashboard roll-up; immunisation coverage uses an under-five proxy | Medium | Programme owners | Gap register section B |
| 13 | Export recipient approval absent in some areas | Medium | Security lead | Gap register section B |
| 14 | 116 synthetic test accounts and the test IdP must never reach production | High if missed | Release engineer | Checklist sections 1, 6, 8 |
| 15 | Return and restore rehearsed on CI machines only; database is forward-only, so going back loses later entries | High | SRE | `rollback-plan.md` |
| 16 | Local verification used JDK 21 in some runs (CI uses 25) | Low | Developers | Gap register section B |
| 17 | No VITE_DEMO_DATA flag exists, so "demo data off" cannot be checked by flag; a request-access form's delivery target is not stated in the repo | Low-Medium | Product owner | Checklist section 6 |
- **No alarms are sent** (medium, SRE): `deploy/install.sh status` shows failed backups, drills and certificates, but somebody must look every day until monitoring exists.
- **Sign-out needs a confirmation** (low, product owner): the packaged sign-in service asks "Do you want to log out?"; on a shared computer the person must confirm, otherwise the sign-in stays open for up to 30 idle minutes.
- **Tenant suspension** (medium, backend owner): request-time enforcement is implemented and tested locally, not in a deployed environment. It does nothing until `APP_PLATFORM_REGISTER_TENANT_ID` is set, and unsetting or changing it lifts earlier suspensions. A write in flight can commit just after suspension. The reporting catalogue has no authority approval. See [configuration-policy.md](configuration-policy.md).

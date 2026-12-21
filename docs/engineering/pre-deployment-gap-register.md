# Pre-deployment gap register

Status on 2026-12-14. All eight national release gates are OPEN (0 of 8). No deployment is permitted until each gate has its evidence and owner sign-off. This register separates what engineering can close from what needs outside people. All data in the product is synthetic.

## A. Release gates: owner sheet (needs outside people)

| Gate | Evidence the owner must supply | Owner role (from acceptance-and-release.md) | What engineering prepares |
|---|---|---|---|
| REL-01 Architecture and source evidence | Real repository revisions, permission and data-owner map, compatibility checks, reviewed design records | Architecture integrator; repository owners; IP/legal reviewer | Design records and compatibility notes already in `docs/engineering` |
| REL-02 Clinical and public health governance | Approved case definitions, programme rules, vaccine schedule, reporting rules | Public-health programme owner; independent clinical governance; designated health authority | Versioned, reviewable content registers (all current content is synthetic) |
| REL-03 Finance and coverage governance | Payer/CSU scheme rules, contracts, tariffs, audited controls | Finance lead; payer/treasury owners; independent finance reviewer | Nothing: outside this product's scope boundary |
| REL-04 Privacy and legal | Cameroon legal review, controller/processor roles, lawful purposes, disclosure rules | Cameroon-qualified legal counsel; privacy/data protection lead | Consent, disclosure suppression and audit controls already built |
| REL-05 Security | Penetration test, threat model, supply-chain review, key custody, incident response, signed release evidence | Security lead; independent assurance reviewer; credential owners | Tenant-isolation tests, audit trail, dependency scanning in CI |
| REL-06 Interoperability | Real endpoints, mappings, credentials, conformance results, verified government receipts | Integration lead; OHN owner; authorised DHIS2/government recipient | Mock transports labelled TEST; contracts documented |
| REL-07 Reliability | Measured national load, failover, restore and network-interruption drills on approved hosting | Infrastructure/SRE lead; approved hosting and DR provider; independent DR reviewer | Backup and recovery service, runbooks, load-test scripts (to write) |
| REL-08 Implementation completeness | Every module, page, API, form, role, schema and event requirement mapped to code and executed tests | Product lead; QA lead; integrator; independent domain reviewers | `traceability.csv` and `audit-tracker.md` |

## B. Technical gaps engineering can close

| Gap | Risk if left | State |
|---|---|---|
| Lists load only the newest 100 to 1000 rows with no paging (about 25 services) | Older records invisible | Real keyset paging merged for about 20 lists (#111); the remaining lists (contact tracing, maternal and child health, prevention, malaria, cold chain, reporting, analytics, portal, identity, civil registration, health workers, consent, backups, support, monitoring and the rest) are paged in #114. Still capped on purpose: duplicate-matching candidate sets, the readings embedded in one excursion, import problem rows, area dashboard rows (see the audit tracker) |
| No facility, district or regional dashboard; no district roll-up role | Field and district staff have no home screen | Facility, district and regional dashboards merged (#112); cold chain (governed facility link), mortality, civil registration and immunisation coverage added (#115). Open: records with no facility reference stay outside every roll-up; coverage uses an under-five proxy |
| Real production identity provider not connected (only the labelled synthetic test provider) | Nobody real can sign in | Waiting for the real provider details |
| Facility scope is enforced in some modules, tenant-wide in others | Wrong people may see too much or too little | Swept (#116): scoped where a record carries a facility, tenant-wide (a facility grant opens nothing, audited) where it does not; reads outside the scope are now audited. Open: mortality register and episodes stay tenant-wide, the facility civil report still withholds death completeness |
| No independent write-once retention for the audit trail | Weak evidence for regulators | Needs hosting decision (REL-05/REL-07) |
| Export recipient approval absent in some areas | Data may leave without a second approval | Open |
| Real DHIS2 and national ID links are mocked | Government reporting not real | Needs credentials (REL-06) |
| 116 synthetic test accounts exist in seeds | Must never reach production | Production deployment must exclude `dev/seed` and the test provider |
| Backend verified locally on Java 21/PostgreSQL 16 only when GitHub is unavailable | Small version-specific risk | GitHub checks run the project versions |
| All clinical rules, schedules and protocols are synthetic | Unsafe for real decisions | Needs REL-02 content |

## C. Things that must exist before any deployment

- An approved Cameroon hosting setup with backups and tested disaster recovery.
- Real user onboarding through the production identity provider, with the test provider and test accounts excluded.
- Named owners for support, incidents and on-call.
- A written go/no-go decision from the owners of all eight gates.

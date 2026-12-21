# Route catalogue

Internal IDs below are traceability metadata only. They must never be rendered in the product. Page/detail/report routes, fields and candidate actors are in routes.json. All 60 modules are mapped; deferred routes are not enabled by this document.

| Module | Capability | Friendly base URL | Stage |
|---|---|---|---|
| CORE-01 | National administrative geography | `/administrative-areas` | increment-1 |
| CORE-02 | Organisation and tenant lifecycle | `/administration/organisations` | deferred |
| CORE-03 | Facility registration and verification | `/facilities` | increment-1 |
| CORE-04 | Health worker registry | `/administration/health-workers` | deferred |
| CORE-05 | Patient identity and MPI | `/identity/patients` | deferred |
| CORE-06 | Authentication and identity | `/account-security` | increment-1 |
| CORE-07 | RBAC ABAC and delegation | `/team-access` | increment-1 |
| CORE-08 | Consent and information governance | `/governance/consent` | deferred |
| CORE-09 | Terminology and institutional data | `/code-sets` | increment-1 |
| CORE-10 | Workflow engine | `/administration/workflows` | deferred |
| CORE-11 | Forms and questionnaire engine | `/administration/forms` | deferred |
| CORE-12 | Notifications and communication | `/administration/notifications` | deferred |
| CORE-13 | Subscription licensing and entitlements | `/administration/subscriptions` | deferred |
| CORE-14 | Document management | `/documents` | deferred |
| CORE-15 | API and developer portal | `/integrations/developer-portal` | deferred |
| CORE-16 | Integration and synchronisation | `/integrations/exchanges` | deferred |
| CORE-17 | Audit and provenance | `/audit-trail` | increment-1 |
| CORE-18 | Reporting and export engine | `/reports/exports` | deferred |
| CORE-19 | Offline operations | `/synchronisation` | deferred |
| CORE-20 | Data quality management | `/reports/data-quality` | deferred |
| CORE-21 | System monitoring and administration | `/operations/monitoring` | deferred |
| CORE-22 | Support and incident management | `/support/incidents` | deferred |
| CORE-23 | Backup and disaster recovery | `/operations/backups` | deferred |
| CORE-24 | Bilingual Cameroon configuration | `/administration/languages` | deferred |
| MS-01 | National public health dashboard | `/dashboard` | increment-2 |
| MS-02 | Population and demographic intelligence | `/analytics/population` | deferred |
| MS-03 | Disease surveillance engine | `/surveillance/overview` | increment-2 |
| MS-04 | Notifiable disease management | `/surveillance/notifications` | increment-2 |
| MS-05 | Disease case and episode registry | `/surveillance/cases` | increment-2 |
| MS-06 | Outbreak detection | `/surveillance/alerts` | deferred |
| MS-07 | Outbreak investigation and response | `/surveillance/outbreaks` | deferred |
| MS-08 | Contact tracing | `/surveillance/contacts` | deferred |
| MS-09 | Laboratory surveillance | `/surveillance/laboratory` | deferred |
| MS-10 | Malaria programme | `/programmes/malaria` | increment-2 |
| MS-11 | Immunisation and vaccination | `/programmes/immunisation` | increment-2 |
| MS-12 | Vaccination campaigns | `/programmes/vaccination-campaigns` | deferred |
| MS-13 | Vaccine safety and adverse events | `/surveillance/vaccine-safety` | deferred |
| MS-14 | Cold chain monitoring | `/logistics/cold-chain` | deferred |
| MS-15 | HIV/AIDS programme | `/programmes/hiv` | deferred |
| MS-16 | Tuberculosis programme | `/programmes/tuberculosis` | deferred |
| MS-17 | Neglected tropical diseases | `/programmes/neglected-tropical-diseases` | deferred |
| MS-18 | Noncommunicable diseases | `/programmes/noncommunicable-diseases` | deferred |
| MS-19 | Maternal and neonatal health | `/programmes/maternal-health` | deferred |
| MS-20 | Child health and nutrition | `/programmes/child-health` | deferred |
| MS-21 | Community health workers | `/community/health-workers` | deferred |
| MS-22 | Antimicrobial resistance | `/surveillance/antimicrobial-resistance` | deferred |
| MS-23 | Pharmacovigilance | `/surveillance/pharmacovigilance` | deferred |
| MS-24 | Mortality and morbidity surveillance | `/surveillance/mortality` | deferred |
| MS-25 | Civil registration integration | `/integrations/civil-registration` | deferred |
| MS-26 | Environmental and One Health surveillance | `/surveillance/one-health` | deferred |
| MS-27 | Medical commodity monitoring | `/logistics/commodities` | deferred |
| MS-28 | Disease prevention campaigns | `/programmes/prevention-campaigns` | deferred |
| MS-29 | Geospatial epidemiology | `/analytics/maps` | deferred |
| MS-30 | Epidemiological modelling and forecasting | `/analytics/forecasting` | deferred |
| MS-31 | Public health emergency coordination | `/emergencies/coordination` | deferred |
| MS-32 | Research and programme evaluation | `/analytics/research` | deferred |
| MS-33 | National health indicators | `/analytics/indicators` | deferred |
| MS-34 | DHIS2 and government reporting | `/reports/facility` | increment-2 |
| MS-35 | Programme configuration and case definitions | `/reports/programme-definitions` | deferred |
| MS-36 | Facility surveillance performance | `/reports/facility-performance` | increment-2 |

## Public pages (no sign-in, no health data)

These pages are open to anyone, signed in or not, and sit outside the signed-in shell and the 60 modules above. They carry no module codes and no data from the platform. They are registered in `PUBLIC_PATHS` (apps/web/src/routes.ts); none may equal or sit under a signed-in area's base URL or the sign-in path.

| Page | Friendly URL | Purpose |
|---|---|---|
| Landing | `/` (signed out; signed-in visitors continue to their last workspace) | What the platform does, four-slide introduction, Sign in |
| About | `/about` | What the platform is, how it works, its pilot status |
| What we monitor | `/what-we-monitor` | The areas monitored, grouped in plain language |
| Who it is for | `/who-it-is-for` | The kinds of users and what each can do |
| Request access | `/request-access` | How a person gets an account: accounts are issued by their organisation and access is granted by approval. Informational only: no form, no data collected, no mailto or phone links. There is deliberately no public self-signup |

Sign-in (`/sign-in`) is a public page outside the signed-in shell. It carries three one-shot states on the same address: the session-ended notice (after an expired or revoked session), the signed-out confirmation (after sign-out) and the failure notice. The identity provider's test environment and the developer token box are labelled test-only and never appear in production builds. The no-access page is shown inside the signed-in shell to a person with no active role. Public acceptance checks are in `apps/web/e2e/public.spec.ts` and `public-pages.spec.ts`: one h1 and a unique title per page, no overflow, no text under 14px, 44px targets, no control overlap, axe clean with and without reduced motion, English/French structure parity, mobile menu keyboard behaviour, logo not clipped, favicon served, no module codes.

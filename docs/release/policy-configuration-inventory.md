# Policy and configuration inventory

Written 2026-12-22 from main 3d57f2a. Method: searching and reading Java, SQL migrations and web code. **Nothing was built, run or tested.** The search targeted business and policy values; ordinary input-format limits (text lengths and the like) are left out, so this is not every number in the code. Paths without a prefix are under `src/main/java/com/opeshealth/medisentria/`; `db/` is `src/main/resources/db/migration/`; `resources/` is `src/main/resources/`. Tenant suspension is out of scope here.

## Bottom line

1. **Much of the clinical and reporting policy is already configurable** and approved by a second person: notification deadlines, immunisation schedules, alert thresholds, temperature limits, retention per contact-tracing purpose, message templates, workflows. These need real approved values, not new code.
2. **The main hardcoded decisions** are the small-count hiding threshold (copied in seven places), data freshness, stock and expiry windows, support response targets, offline device rules, access durations and the 15-minute step-up window.
3. **Some things should stay fixed**: no self-approval, unchangeable audit records, tenant isolation, small-count protection against subtraction, no household-level maps. Making them settings would remove the protection.
4. **There is no "national administrator" role today.** Settings are held per tenant. Before building, decide who sets national values: a designated national tenant, or each tenant within fixed national limits (recommended).
5. **Not found:** automatic escalation of overdue notifications, a retention/purge policy for audit and health records, and a platform-wide rate limit. These are missing decisions, not just hardcoded ones.

## Where should a setting live?

| Option | Suits | Gain | Cost |
|---|---|---|---|
| A. Deployment config (environment variable, operator) | Technical limits, identity, timeouts, step-up window | Small change; not editable by any app user | Needs a restart and an operator; no in-app history or approval |
| B. In-app setting with two-person approval | Disclosure, freshness, supply, deadline and access policy | Business owner controls it; versioned and audited; no release needed | New table, screen and tests; a wrong approved value takes effect at once |
| C. Fixed in code (reviewed release) | Safety and legal invariants, role powers, validated algorithms | Cannot be weakened by an administrator | Change takes a release |

Recommendation: B for policy, A for technical limits, C for invariants. Every A or B value gets a safe default (today's value) and a hard floor or ceiling in code.

## Proposed flow

Reuse the existing pattern (proposed, then decided by a different person with step-up, stored as append-only events), already used by `case_policy` (db/V11__disease_surveillance.sql:3-17), `od_threshold`, `pv_threshold`, `cc_policy`, `ct_purpose`, `imm_schedule` and `pk_pack`. `pk_tenant_setting` (db/V30__programme_definitions.sql:34) shows the operator-only variant. One new table, `policy_setting` with `policy_setting_event`, would serve all simple values.

```mermaid
flowchart TD
    C[Code registry: key, default, floor, ceiling] --> R
    O[Operator: deployment config] --> R
    P[Proposer enters new value and reason] --> D{Different person approves with step-up}
    D -- reject --> H[(Append-only history)]
    D -- approve --> H
    H --> R[Policy reader: per tenant, with effective date]
    R --> E[Server rules apply the value]
    E --> S[Reports and snapshots record the value used]
```

Two design points. Snapshots, exports and research outputs must record the value used (`dash_snapshot` already stores the threshold; the export and research definition fingerprints include it, reporting/ExportService.java:43, ResearchService.java:70). Disclosure must apply one value consistently, or two reports at different thresholds can be subtracted from each other; only allow raising it, from a stated date.

## Inventory: before go-live

"Keep" means the mechanism is adequate and only the values need approval.

| # | Area | Decision | Current value | Where (file:line) | Configurable today | Who should change it | Risk if wrong |
|---|---|---|---|---|---|---|---|
| 1 | Disclosure | Small counts hidden from reports (small-cell threshold) | Counts 1-4 hidden (threshold 5); same number copied in 7 places | reporting/Disclosure.java:15; programmes/HivService.java:28, NcdService.java:29, MaternalService.java:32, TuberculosisService.java:29, ChildHealthRules.java:16; surveillance/MortalityRules.java:24; MalariaService.java:242 borrows NCD; db/V17__national_dashboard.sql:4 allows 2-100 | No | App, two-person; may only be raised. Floor of 5 fixed until legal/DPO say otherwise | Too low can identify patients; too high hides real outbreaks |
| 2 | Security | How recent a second-factor sign-in must be for sensitive actions (step-up) | 900 s (15 min); 60 s clock tolerance | foundation/Principal.java:15,37 | No | Operator at deployment, with a fixed ceiling (15 min) | Too long: an unattended screen can approve; too short: constant re-prompts |
| 3 | Security | Sign-in session length, idle timeout, password and MFA rules | Set by the identity provider; none in this code | SecurityConfiguration.java:17-27; apps/web/src/oidc.ts:5-6 | Yes, at the identity provider | Operator / IdP owner | Long sessions widen the damage of a stolen token |
| 4 | Security | Longest access grant | 366 days | foundation/access/AccessService.java:42,95 | No | App, two-person; fixed ceiling 366 | Stale access stays live |
| 5 | Freshness | When a data feed shows as STALE | 7 days, same for every feed | reporting/Disclosure.java:16,42-44 | No | App, two-person, per feed | Silent facility looks healthy, or everything looks stale |
| 6 | Supply | Stock report too old; expiry-risk window; low and overstock days of stock | 35 days; 90 days; under 30 / over 180 days | logistics/CommodityRules.java:26-27 | No | App, two-person (supply authority) | Missed stock-outs or wasted stock |
| 7 | Deadlines | Support case response targets; longest support access to tenant data | Critical 1 h, High 4 h, Medium 24 h, Low 72 h; access 480 min | foundation/support/SupportCaseService.java:35-36; db/V2026121122__support_cases.sql:22 | No | Targets: app, two-person. Access ceiling: operator, never above 480 | Breaches unnoticed; vendor staff see data too long |
| 8 | Offline | Offline device rules: clock difference allowed, offline data bundle life, longest device enrolment, batch size | 24 h; 7 days; 366 days; 200 | offline/OfflineService.java:41-42,88,156 | No | App, two-person (ceilings fixed); batch size: operator | Lost devices keep data longer, or field workers are rejected |
| 9 | Deadlines | Time limit to notify a notifiable disease, legal basis, episode window | Per disease: 1-720 h; window default 21 days | db/V11__disease_surveillance.sql:6; db/V12__disease_episodes.sql:3; surveillance/SurveillanceService.java:85,316 | Yes: per tenant, approved by a second person with step-up | Keep as is; national health authority enters real values | Missed legal deadline |
| 10 | Deadlines | Automatic escalation of overdue notifications | None: a person escalates; no timer or second-level deadline found | surveillance/SurveillanceService.java:343-354 | Nothing to configure (feature absent) | Authority decides whether it is required | Overdue cases wait for someone to look |
| 11 | Clinical | Immunisation schedule (ages, intervals, due and overdue days) | Entered as data; only input bounds in code | db/V14__immunisation.sql:8-12; programmes/ImmunisationService.java:100,375-376 | Yes: per tenant, two-person | Keep; clinical authority supplies approved schedule | Children wrongly shown as not due |
| 12 | Clinical | Outbreak and medicine-safety alert thresholds, cold-chain temperature limits, case definitions and protocols | Entered as data (window 1-90 or 1-730 days, minimum cases) | db/V27__outbreak_detection.sql:5-6; db/V41__pharmacovigilance.sql:45-46; db/V34__cold_chain_monitoring.sql:19; db/V30__programme_definitions.sql; db/V2026121392__outbreak_protocol_register.sql | Yes: per tenant, two-person | Keep; replace synthetic values before use | Missed or false alarms |
| 13 | Roles | Which roles exist, what each may do, which actions need step-up | Fixed lists in code; who holds a role is data | foundation/access/AccessService.java:21-45; foundation/access/Capabilities.java; each service's Gate.Requirement constants | Grants: yes. Role powers: no | Keep in code, changed by reviewed release | Editable role powers would let an administrator give themselves anything |
| 14 | Deployment | Database, identity provider, bind address, sign-in client | Environment variables; bind default 127.0.0.1; client medisentria-web | resources/application.properties:1-12; apps/web/src/oidc.ts:5-6; SecurityConfiguration.java:20 (audience "medisentria" fixed) | Yes: deployment config | Operator | Outage or wrong identity provider trusted |
| 15 | Privacy | Contact-tracing retention and purposes; research data retention | Per approved purpose, 1-3650 days; research 1-3650 days, expiry at most 5 years ahead | db/V2026121393__contact_purpose_register.sql:7; surveillance/ContactTracingService.java:119,240; db/V40__research_evaluation.sql:7; reporting/ResearchService.java:107 | Partly: per record/purpose | Keep; legal decides values; 5-year ceiling in code | Unlawful retention |
| 16 | Privacy | Retention of audit trail, health records and documents | No purge job found; document date must be within 30 years | documents/DocumentService.java:58; db/V24__document_management.sql:2-3 | No policy exists | Legal decision first; records stay append-only | Keeping too long or deleting evidence |

## Inventory: later

| # | Area | Decision | Current value | Where (file:line) | Configurable today | Who should change it | Risk if wrong |
|---|---|---|---|---|---|---|---|
| 17 | Expiry warnings | Licence / assignment / subscription / access expiring soon | 30 days (workers, subscriptions, access, research) but 60 days for facilities | workforce/HealthWorkerRules.java:10; foundation/entitlement/EntitlementRules.java:13; foundation/access/AccessService.java:241; reporting/ResearchService.java:402; foundation/facility/FacilityService.java:264 | No | App, two-person not essential (warning only) | Licences lapse unnoticed |
| 18 | Freshness | Cold-chain sensor counted silent | 1 hour | logistics/ColdChainRules.java:22 | No | App, two-person, per equipment policy | Spoiled vaccine missed |
| 19 | Messaging | Delivery retries | Notifications 3; data exchange 5 | notifications/NotificationService.java:35; exchange/ExchangeService.java:25 | No | Operator | Lost or repeated messages |
| 20 | Limits | Partner API rate limit; general request rate limit | Per client 1-6000 per minute, returned to the gateway; no platform-wide limiter found | portal/PortalService.java:65,145-154; db/V25__developer_portal.sql:6 | Per client: yes | Keep per client; gateway limit: operator | Overload or blocked partners |
| 21 | Limits | List page sizes and search scan budget | 200 (facilities 500; patients 25 default, 100 max; scan 2000; area rows 50/200; programme lists 200) | foundation/Keyset.java:22-23,163; foundation/facility/FacilityService.java:174; patients/PatientIdentityService.java:201; reporting/AreaDashboardService.java:43; programmes/ProgrammePaging.java:17 | No | Operator, or leave fixed | Slow pages or bulk data extraction |
| 22 | Limits | Upload, import and export size limits | Import 5000 rows / 2 MB; document 1 MB; audit export 366 days; population 5000 lines | imports/ImportService.java:46-47; documents/DocumentRules.java:8; foundation/audit/AuditEvidenceService.java:28; reporting/PopulationService.java:35 | No | Operator (database checks are the ceiling) | Memory exhaustion or blocked real files |
| 23 | Clinical | Possible-duplicate person score needed before a human review | 0.68, copied in 4 services | patients/PatientIdentityService.java:33; programmes/ImmunisationService.java:166, ChildHealthService.java:39, MaternalService.java:75 | No | Nobody in the app: validated matcher setting, changed by reviewed release; make it one constant | Wrong merges or duplicate patients |
| 24 | Clinical | Clock tolerance for "event in the future" dates | 5 min (some screens 1 day) | surveillance/SurveillanceService.java:188; community/CommunityHealthService.java:41; programmes/ImmunisationService.java:286 | No | Leave fixed | Bad dates accepted or honest entries refused |
| 25 | Defaults | Population estimate counted out of date | 5 years; the person running the report can pick 1-50 | reporting/PopulationService.java:36,217-219 | Per report | Leave as is | Old denominators |
| 26 | Defaults | Forecast method settings | 80% interval, 3 seasons, minimum 8 errors; model version 1.0.0 | analytics/SeasonalMeanModel.java:17-20; analytics/SeasonalNaiveModel.java:17-21 | No | Leave fixed per model version | Old forecasts stop being reproducible |
| 27 | Language | Languages and default language | English and French; default English | apps/web/src/session.tsx:25; apps/web/src/i18n.ts:1; notifications/NotificationService.java:128 | User choice only | Default: operator. Set of languages: release | French-speaking users land in English |
| 28 | Branding | Product name, seal, carousel timing, dashboard refresh | MEDISENTRIA; 8 s; 60 s | apps/web/src/components/pattern/Seal.tsx:10,57; apps/web/src/components/HeroCarousel.tsx:7; apps/web/src/pages/myWork.tsx:20 | No | Operator (name/seal) if ever needed | Low |
| 29 | Integration | Outbound timeouts and OHN connection mode | 5 s connect, 10 s request; mode disabled by default | foundation/ohn/SecuredOhnAdapter.java:22,39,51; foundation/ohn/OhnConfiguration.java:10-11 | Mode/URL/token: yes. Timeouts: no | Operator | Hung requests |

## Inventory: keep fixed (safety and legal invariants)

| # | Area | Decision | Current value | Where (file:line) | Configurable today | Who should change it | Risk if wrong |
|---|---|---|---|---|---|---|---|
| 30 | Invariant | Proposer or subject can never approve their own request | About 50 refusals in code | foundation/access/AccessService.java:121; surveillance/SurveillanceService.java:114,235; programmes/ImmunisationService.java:100 | No | Nobody: two-person control is the safeguard for every setting above | One person controls the system |
| 31 | Invariant | Audit and evidence records cannot be edited; each tenant sees only its own rows | Append-only triggers; forced row-level security | db/V30__programme_definitions.sql (end block) and equivalents | No | Nobody: legal evidence and isolation | Tampering or cross-tenant leak |
| 32 | Invariant | Linked figures hidden together; missing is never shown as zero | Always on | reporting/Disclosure.java:19-40; reporting/AreaDisclosure.java:8-12 | No | Nobody: stops small counts being worked out by subtraction | Re-identification, false reassurance |
| 33 | Invariant | Maps refuse point, address or household precision | Fixed list | reporting/MapRules.java:18; reporting/MapService.java:74 | No | Nobody: privacy | Patients located |
| 34 | Invariant | Cameroon jurisdiction, Africa/Douala display, XAF, UTC storage | Fixed in code and database checks | administration/LocalisationRules.java:13-14; db/V2026121124__bilingual_cameroon_configuration.sql:7 | No | Nobody, within this product scope (changing it is a new release) | Wrong deadlines and dates |
| 35 | Invariant | Safety channels can never be sold as features; synthetic programme packs cannot go live in production; offline entries are drafts only; consent never replaces statute | Always on | foundation/entitlement/EntitlementRules.java:18-32; reporting/PackService.java:238; offline/OfflineService.java:212; db/V2026121108__consent_governance.sql:3-5 | Production flag: privileged provisioning only | Nobody: patient safety and law | Unsafe or unlawful use |

## Recommended first batch (at most 10)

| Order | Item | Row | Type | Note |
|---|---|---|---|---|
| 1 | Shared policy-setting mechanism (table, approval, reader, floors and ceilings) | - | Build | Prerequisite; reuse the `case_policy` pattern |
| 2 | Small-count threshold, one value everywhere | 1 | App | Default 5, floor 5 |
| 3 | Step-up window | 2 | Deployment | Default and ceiling 900 s |
| 4 | Data freshness window | 5 | App | Default 7 days |
| 5 | Stock staleness, expiry-risk and stock-level windows | 6 | App | Defaults 35, 90, 30, 180 |
| 6 | Support response targets and access ceiling | 7 | App / deployment | Today's values |
| 7 | Offline device limits | 8 | App | Today's values as ceilings |
| 8 | Longest access grant | 4 | App | Ceiling 366 days |

Alongside, not code: the authority supplies real values for rows 9, 11 and 12; legal decides retention (rows 15-16); decide whether automatic escalation is required (row 10); configure session rules at the identity provider (row 3). Every change needs a test that the default behaves exactly as today. Items outside the accepted increment need owner approval before implementation.

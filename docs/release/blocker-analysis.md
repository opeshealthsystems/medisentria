# Blocker analysis: missing fields and tenant suspension

Written 2026-12-21 from main 48593ff. Method: reading the specification, Java, SQL migrations and web code. **Nothing was built, run or tested.** "Confirmed" below means confirmed by reading code.

## Status update 2026-12-22 (branch build/claude-suspension-enforcement, not merged)

Request-time enforcement of suspension and offboarding, a single configured platform register, and the gate on the three evidence endpoints are implemented and tested locally; settings are in [configuration-policy.md](configuration-policy.md). The text below is the analysis as written on 2026-12-21, **before** that change. Differences from the design proposal: the register is named by deployment configuration (not a database table), a continuity reference opens only a fixed reporting catalogue, and evidence endpoints require an unsuspended person but no role grant (still to be decided). Not done: authority approval of the catalogue, second-person approval of suspensions, closing the concurrent-write window.

## Bottom line

1. **Tenant suspension does not work. Confirmed. Treat as a go-live blocker.** Suspending an organisation writes a history record and nothing else: its users can still sign in, read and write. Offboarding behaves the same way. Today the only way to contain a problem is to cut access at the identity provider or platform level.
2. **A second, smaller access gap was found:** the three original evidence endpoints skip the permission gate, so a suspended or revoked *user* holding a valid token can still use them.
3. **The "26 missing fields" figure overstates the gap.** 19 exist under another name, 2 are partly there in current-phase modules, 5 belong to deferred modules and are not required now, and none is wholly missing in the current phase. "Present" means stored and served by code; it is not acceptance, and no module is accepted.

| Decision for the business owner | Option | What you gain | What it costs |
|---|---|---|---|
| Suspension, what a suspended organisation can still do | A. Block everything (recommended for security incidents) | Contains a leak immediately | The organisation cannot report disease cases through the platform while suspended; needs an off-platform fallback |
| | B. Block writes, allow reads | Staff can still see their records | Does not contain a privacy leak |
| | C. Block all except a named statutory reporting list | Public health reporting continues | Most design and test work; the list needs authority approval |
| Who may suspend | Only one designated platform operator tenant (recommended) | No organisation can shut down another | One more setting to provision correctly |
| Deferred-module field gaps | Leave as is, or switch those areas off at go-live | No new work outside the accepted phase | Areas stay incomplete or hidden |

## Task 1: the 26 fields

Phase rule used: [phased-scope.md](../specifications/v3.14.0/phased-scope.md), "Exact exclusions and reconciliation" (only CORE-01/03/06/07/09/17 and MS-01/03/04/05/10/11/34/36 are staged) and "Everything else is out of scope for new implementation". A deferred field that already exists is shown as PRESENT; a deferred field that is absent or incomplete is NOT REQUIRED, with its real state noted. Sizes are relative (S/M/L).

| Result | Count |
|---|---|
| PRESENT under another name | 19 |
| PARTIAL (current phase) | 2 |
| TRULY MISSING (current phase) | 0 |
| NOT REQUIRED IN THIS PHASE | 5 (3 absent, 2 partial underneath) |

Paths: `db/` = `src/main/resources/db/migration/`, `java/` = `src/main/java/com/opeshealth/medisentria/`, `web/` = `apps/web/src/pages/`.

| Module (phase) | Required field | Result | Evidence / work needed |
|---|---|---|---|
| CORE-01 (inc 1) | region_code | PRESENT | `code` where `level='REGION'`: db/V7__geography.sql:14-15; web/regions.tsx:81 |
| CORE-01 (inc 1) | district_code | PRESENT | same, `level='DISTRICT'`, linked by `parentCode` (java/foundation/geography/GeographyService.java:29) |
| CORE-01 (inc 1) | health_area_code | PRESENT | same, `level='HEALTH_AREA'` |
| CORE-20 (deferred) | issue_state | PRESENT | latest `dq_issue_event.state`: java/reporting/DataQualityService.java:29 |
| CORE-20 (deferred) | observed_version | NOT REQUIRED (absent) | `dq_issue.observed` is the observed value (for example "0/3"), not a source record version. Database + server + screen, S/M |
| MS-05 (inc 2) | evidence_refs | PRESENT | episode `signalIds` -> `case_signal.evidence_ref`: java/surveillance/EpisodeService.java:23, db/V11__disease_surveillance.sql:19. Seen by opening each signal, not listed on the episode page |
| MS-05 (inc 2) | episode_start | PARTIAL | signal `event_time`/`onset_date` are stored; the episode view and page give no start date (`opened_at` is record creation). Server + screen, S. Decide which date counts |
| MS-05 (inc 2) | rule_version | PARTIAL | each signal carries `casePolicyVersion` (java/surveillance/SurveillanceService.java:49); the episode view and web pages do not show it. Server + screen, S. If signals in one episode used different versions, decide what to show |
| MS-07 (deferred) | signal_refs | PRESENT | `signalRef` (the evaluation id): db/V29__outbreak_response.sql:5, java/surveillance/OutbreakResponseService.java:38. One signal per incident by design |
| MS-07 (deferred) | investigation_status | PRESENT | `status` from `ob_state`: db/V29__outbreak_response.sql:10-11 |
| MS-08 (deferred) | contact_status | PRESENT | latest `ct_outcome.outcome`: java/surveillance/ContactTracingService.java:55 |
| MS-08 (deferred) | exposure_period | NOT REQUIRED (partial) | one `exposure_date` only: db/V31__contact_tracing.sql:9-11. Database + server + screen, S |
| MS-08 (deferred) | followup_due | NOT REQUIRED (absent) | no due date or follow-up window found. Database + server + screen, M |
| MS-10 (inc 2) | test_evidence | PRESENT | `malaria_evidence.kind='TEST'` with reference and result: db/V13__malaria_programme.sql:23-26; web/malaria.tsx:26-27 |
| MS-11 (inc 2) | administration_time | PRESENT | `administered_at`: db/V14__immunisation.sql:35; web/immunisation.tsx:180 |
| MS-12 (deferred) | dose_count | PRESENT | `cp_evidence.administered`: db/V35__vaccination_campaigns.sql:25 |
| MS-12 (deferred) | wastage_count | PRESENT | `cp_evidence.wasted`, same line |
| MS-13 (deferred) | vaccine_event_ref | PRESENT | `aefi_report.dose_id` (or explicit UNKNOWN exposure): db/V36__vaccine_safety.sql:6 |
| MS-29 (deferred) | boundary_version | PRESENT | `geography_version_id`: db/V38__geospatial_snapshots.sql:6; web/maps.tsx:124 |
| MS-30 (deferred) | uncertainty | PRESENT | `lower_text`/`upper_text`/`level_percent`: db/V2026121160__forecasting.sql:31; web/forecasting.tsx:241-243 |
| MS-33 (deferred) | indicator_code | PRESENT | `indicator_key`: db/V32__national_indicators.sql:5 |
| MS-33 (deferred) | numerator_rule | PRESENT | `numerator_key` (a governed figure, not free text): db/V32__national_indicators.sql:6 |
| MS-33 (deferred) | denominator_rule | PRESENT | `denominator_key`, same line |
| MS-33 (deferred) | disaggregation | NOT REQUIRED (absent) | no breakdown dimension in definition or snapshot. Database + server (source figures must supply dimensions, with small-count suppression) + screen, L |
| MS-35 (deferred) | value_set_refs | NOT REQUIRED (partial) | a pack references one `value_set_release_id`: db/V30__programme_definitions.sql:8. A list needs database + server + screen, M |
| MS-36 (inc 2) | received_count | PRESENT | `received`: java/reporting/PerformanceService.java:32; web/performance.tsx:141 |

Not re-checked: the audit's separate "not found on the page (may be server-side)" items and its shared-filter notes.

## Task 2: tenant suspension

### Verdict: CONFIRMED, suspension is not enforced

`suspend` (java/foundation/tenancy/TenantLifecycleService.java:163) appends a `tl_event` row and an audit record. The only other place that reads the suspended state to refuse something is `amend` (line 189), which guards the tenancy record itself. The class comment (line 18) says writes to a suspended tenancy are refused; that is true only of that register record.

| Layer on the request path | Checks | Tenant status? |
|---|---|---|
| Token validation and URL rules (java/SecurityConfiguration.java:28-37) | issuer, audience, expiry, tenant/facility claims, OAuth scope | No |
| Custom filters, interceptors, aspects, scheduled jobs | none found | n/a |
| `Gate.require*`, `can*`, `held*` -> `sessionProblem` (java/foundation/Gate.java:192) | subject suspended/revoked, session and device revocation, grants, step-up | No |
| `Capabilities` / `GET .../access/me` | built on `Gate.can` | No |
| Evidence endpoints (java/EvidenceService.java:25, 55, 68) | token scope and row-level security only; **no Gate** | No, and no user suspension either |
| Support-session check (java/foundation/identity/IdentityService.java:118) | its own session and subject checks | No |
| Row-level security policies | `tenant_id` equals the transaction setting | No |
| Database roles | one runtime login, insert/select only | No |

A static scan of the calls from controllers to services found no other path that never reaches `Gate`, apart from `ReportExporter.csv` (formats data already obtained). The scan counts a method as gated if any branch reaches `Gate`, so it is not proof for every branch.

Two facts that shape the fix:

- The register rows belong to the **registrar's** tenant. Row-level security hides them from the suspended tenant's own requests, so adding a query to `Gate` alone would silently find nothing.
- Nothing limits which tenant may act as a register. Any tenant with registrar, reviewer and administrator grants could register another tenant's id and, once enforcement exists, suspend it. Only self-registration is refused (line 106).

### Request flow today and proposed

```mermaid
flowchart TD
  R[Request with bearer token] --> S{Token valid and URL scope held?}
  S -- no --> X401[Refuse 401 or 403]
  S -- yes --> T{PROPOSED: tenant status filter}
  T -- SUSPENDED or OFFBOARDED and operation not allowed --> X403[Refuse 403 TENANT_SUSPENDED and audit]
  T -- lookup fails --> X503[Refuse, fail closed]
  T -- allowed --> C[Controller]
  C --> E{Evidence endpoint?}
  E -- yes, today skips Gate --> D[(Database with row-level security)]
  E -- no --> G{Gate: subject, session, grant, step-up}
  G -- PROPOSED: same tenant check again inside the transaction --> D
  G -- fails --> X403b[Refuse 403 and audit]
```

### Design proposal (not implemented)

1. **Projection the suspended tenant can see.** New append-only table `tenant_access_state(tenant_id, seq, register_tenant_id, state, continuity_ref, occurred_at)`, filled by a trigger on `tl_event` (join to `tl_request.provisioned_tenant_id`) for SUSPENDED, ACTIVE and OFFBOARDED. Row-level security: insert only where `register_tenant_id` is the current tenant; select where `tenant_id` or `register_tenant_id` is. Append-only trigger, insert/select grants, added to the startup database guard. Avoids privileged functions, which forced row-level security would complicate.
2. **One designated register.** A `platform_register` table written only by privileged provisioning (pattern: `pk_tenant_setting`). Only rows from it take effect. The register tenant itself can never be suspended.
3. **Two enforcement points, one helper.** (a) A filter after token authentication, on every `/api/v1/**` request, in its own short transaction; it covers endpoints that skip `Gate`. (b) The same test first in `Gate.sessionProblem`, so it covers offline replay, imports and internal callers, inside the write transaction. Also add it to `supportSessionActive`, and put the evidence endpoints behind `Gate` (roles to be decided).
4. **Fail closed.** No row for a tenant means allowed (most tenants, including the synthetic seed, are not registered). An unknown state, a query error or a missing table means refused. If no platform register is configured in a production tenant, start-up should fail. Do not cache at first; any later cache needs a short, stated expiry.
5. **Race with queued writes.** A write already past the check could commit just after suspension. Either accept and document that window, or take a shared advisory lock per tenant in the check and an exclusive one in `suspend`.
6. **Continuity path.** Today `continuityRef` is free text that nothing interprets, and `amend` is its only use. Phase 1: block everything, ignore the reference. Phase 2, only with authority approval (the specification says "approved statutory fallback"): a fixed server-side list of named operations (for example notifiable-disease signal ingest), each suspension naming which list applies. Never accept the reference from the request to unlock access.
7. **Step-up and audit.** `suspend`, `reactivate` and `offboard` already require step-up and are audited (in the register tenant). Add: a denial audit in the affected tenant (`TENANT_SUSPENDED`), audit of every request allowed by continuity, and consider requiring a second person for suspend and reactivate. The denial audit write itself must stay allowed.
8. **Also decide:** whether a suspended tenant's auditors may still export audit evidence; backfill of any existing suspension events (the migration owner is subject to forced row-level security, so verify the backfill inserted rows).

### Tests that would prove it (PostgreSQL integration, synthetic tenants)

| Test | Expected |
|---|---|
| Suspend tenant B; B reads and writes on a sample of every controller, including evidence | all 403 `TENANT_SUSPENDED`, no rows written, denials audited |
| Route sweep over all mappings with a suspended token | no 2xx except health |
| Tenant C and the register tenant during B's suspension | unaffected |
| Reactivate B | access restored, earlier records intact, no leakage |
| Offboard | stays blocked |
| Non-designated tenant registers and suspends B | no effect |
| Platform register tenant targeted by any register | never blocked |
| Offline queue replayed and import approved after suspension | rejected, nothing partial |
| Status lookup forced to fail | request refused |
| Write concurrent with suspension | behaves as the chosen rule in point 5 |
| Runtime login tries to insert state for another register | refused by the database |

Maps to CORE-02-T02 and G01-T01 in master.json (CORE-02 is deferred in the phased scope, but the risk exists because the screen is enabled: the owner should approve a scoped amendment).

### Risks

| Risk | Mitigation |
|---|---|
| Platform administrator locked out, so nobody can reactivate | Designated register is exempt; reactivation runs in that tenant; document a database-level break-glass procedure |
| One organisation suspends another | Designated register only (point 2) |
| Suspension interrupts statutory disease notification | Off-platform fallback now; approved operation list later |
| Every request gains a lookup | Indexed latest-row query; measure before caching |
| Wrong tenant id typed at registration suspends the wrong organisation | Confirm organisation name and tenant id at suspend; second-person approval |

## Not verified

Nothing was executed, so no behaviour here is runtime-proven. Not examined: identity-provider or gateway controls outside this repository, and the unreviewed national-SaaS branches noted in known-risks.md.

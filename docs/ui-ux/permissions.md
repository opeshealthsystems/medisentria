# Permissions, routing and navigation

## Authorisation contract

Default deny. Candidate actor roles in routes.json are workflow participants from the master, not grants. Permission keys proposed by this handoff must be explicitly mapped to the actual backend policy and published in OpenAPI/traceability. Do not change existing JWT authorities silently. Define separate `read`, `create`, `update-draft`, `submit`, `review`, `approve`, `publish`, `correct`, `retract`, `export`, `print` and `admin` operations where the domain permits them. Omit inapplicable operations. Never grant a generic delete or unrestricted status update for clinical evidence.

Allow an operation only when: authenticated and current session; feature implemented/enabled; explicit operation grant; authorised tenant/facility/geography/programme; permitted record assignment and data class; applicable purpose/legal basis/consent; allowed workflow state; required independent reviewer and effective policy version. Check this on every API request, including list, counts, search suggestions, attachments, bulk actions, export jobs and download/print endpoints. Check resource scope before returning existence-sensitive information. Preserve database RLS and restricted runtime roles.

Do not infer wider access from hierarchy or an administrator role. Government, national, regional and district users have delegated scopes; default aggregate views do not grant patient details. A facility administrator manages metadata, not all clinical records. Reviewers cannot approve their own submissions. Unknown roles/claims and missing scope grant nothing. Revocation, tenant suspension and policy expiry must take effect server-side; stale UI capabilities cannot authorise actions.

## Sidebar personas (presentation defaults, not grants)

| Persona / master roles | Useful groups, subject to explicit capabilities | Exclusions |
|---|---|---|
| tenant_admin, security_admin | Administration; scoped users/access and security metadata | No default clinical records or disclosure |
| facility_admin, facility_registrar, registry_steward | Authorised facilities/geography and administration | No blanket case access; registry publication requires separate approval |
| facility_surveillance_officer, surveillance_officer | Surveillance, assigned cases/notifications and facility reports | Other facilities and national named data |
| district_officer, regional_officer | Scoped completeness, surveillance, incident response and aggregates | Unassigned named cases |
| national_programme_officer, government_reviewer | Delegated programmes, aggregates, approved reviews | No implicit national patient access |
| malaria_officer, epi_officer, vaccinator | Assigned malaria/immunisation workflows | Unrelated programmes and unassigned records |
| terminology_steward, clinical_reviewer | Code sets, approved terminology review tasks | No automatic clinical record access or self-approval |
| auditor, privacy_officer | Authorised audit/provenance and privacy cases | Auditor cannot mutate source records |
| analyst, epidemiologist, reporting_officer, report_reviewer | Authorised analytics/reports and disclosure-safe drilldowns | Exports require separate permission and recipient policy |
| integration_admin, partner_developer, facility_integration_officer | Scoped integration metadata, sandbox and receipts | No private OHN code, credentials or unrelated payloads |
| sre, support_agent | Approved operational/support metadata | No patient content; support access is scoped/time-bound |

Other programme roles use their master-defined assignment and explicit capabilities. Service identities are not interactive users. Unknown or grantless users get /overview with a plain access explanation and sign-out/account actions; no protected data requests.

## Navigation behaviour

- Desktop sidebar 272px, compact optional 72px; tablet drawer; mobile modal drawer. Group order: Overview, Surveillance, Programmes, Reports, Analytics, Community, Logistics, Emergency response, Governance, Integrations, Administration, Operations. Only show groups containing permitted implemented destinations. No placeholder links for deferred modules.
- Scope selector and EN/FR toggle in top bar; current tenant/facility and scope readable without raw internal identifiers. Role labels human-readable. Translate navigation, breadcrumbs, validation and statuses. Keep URL slugs stable across languages; browser language preference does not affect access.
- Use Lucide line icons at 20px with text; 16px for compact inline icons. No emoji navigation. Active item uses pale blue fill, strong blue label and a non-colour cue; use aria-current. Only one leaf active; details/reports retain the correct parent. Match route segments, not naive string prefixes.
- Breadcrumbs from route metadata and safe record reference. Names/diagnoses/tokens never in browser titles, query strings, telemetry, public notifications or URLs. Opaque record IDs are permitted but never an access control.
- Escape closes drawer, focus is trapped in modal drawer and restored to trigger; backdrop closes it; navigation closes it; page title receives focus after route navigation. Tooltips on collapsed items are accessible by keyboard. Avoid focus trapped under sticky headers. Add skip-to-content.
- Landing path: last authorised, enabled safe route in current scope, otherwise /overview. Deep links survive refresh and permitted OIDC return. Validate returnTo as a same-origin allowlisted local route; reject protocol-relative/absolute external destinations. Expired session does not expose old tenant content while redirecting.
- Tenant/facility switch cancels in-flight requests, clears scoped caches/selection/download links, revalidates capabilities and routes, then fetches new scope. Cache keys include scope, permission/policy version and locale as appropriate. Back/forward navigation must not restore another scope's content.

## URLs and errors

Use routes.json. Existing /overview, /facilities, /administrative-areas, /code-sets, /team-access, /account-security and /audit-trail stay canonical. /account is personal account management; /account-security remains privileged security administration. A future /dashboard is a public-health dashboard, not the foundation home.

Use lowercase kebab-case path segments; typed builders encode each parameter. Collections, /records/:recordId and /reports are reserved by this contract; additional meaningful children such as /create, /revisions and /receipts require explicit registration and tests. URL filters may contain safe period, status, pagination and sort values; avoid patient names, diagnoses and other sensitive search values. Validate query keys/values, clamp limits and allowlist sorting. Never use module/screen codes in paths, fragments, query values, breadcrumbs, labels, demo-login targets, redirects or exports' filenames.

Do not rewrite backend APIs solely to match browser routes; document the browser-route-to-API mapping. Where observed old coded links exist, add explicit authorised redirects to the exact equivalent destination, preserve only safe query values and test them. Never redirect arbitrary coded strings to a generic page or bypass a guard. Unknown routes show translated 404; forbidden known areas show safe 403; APIs return 401 unauthenticated, policy-consistent 403/404 for denied records. Show 409 for conflicts, 422 validation, 429 with retry guidance and dependency unavailable/not configured without suggesting success. Do not leak backend exceptions.

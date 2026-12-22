# Configuration policy: suspended tenants

Deployment settings (application properties or environment variables). They are read once at start-up, so a change needs a restart. The effective policy is written to the start-up log. An unknown or malformed value stops start-up. There is no admin screen.

| Key (environment variable) | What it does | Allowed values | Default | Risk of changing it |
|---|---|---|---|---|
| `app.suspension.platform-register-tenant-id` (`APP_PLATFORM_REGISTER_TENANT_ID`) | Names the one tenant whose tenancy register may suspend, reactivate and offboard, and whose entries are enforced. That tenant can never be blocked. | A tenant UUID, or empty | empty | Empty: suspend, reactivate and offboard are refused and **nobody is blocked**, including tenants suspended earlier. Changing it stops enforcing the old register's suspensions. A wrong id gives another tenant the power to lock organisations out. |
| `app.suspension.mode` (`APP_SUSPENSION_MODE`) | What a suspended tenant can still do. | `BLOCK_ALL`, `BLOCK_ALL_EXCEPT_REPORTING`, `BLOCK_WRITES` | `BLOCK_ALL_EXCEPT_REPORTING` | `BLOCK_ALL` also stops disease reporting through the platform (needs an off-platform route). `BLOCK_WRITES` lets the tenant keep reading and downloading records, so it **does not contain a privacy leak**; it also refuses reporting writes. |
| `app.suspension.allowed-reporting-actions` (`APP_SUSPENSION_ALLOWED_REPORTING_ACTIONS`) | Which catalogue actions remain under `BLOCK_ALL_EXCEPT_REPORTING`. | `NONE`, or a comma list from the catalogue below | all seven | Removing an entry can break the reporting chain (for example no receipt can be recorded). Nothing outside the catalogue can be added. |
| `app.suspension.require-continuity-reference` (`APP_SUSPENSION_REQUIRE_CONTINUITY_REFERENCE`) | Whether the suspension must name a continuity reference before any reporting action is allowed. | `true`, `false` | `true` | `false` keeps reporting open for every suspension, including security ones. |

## Catalogue (fixed in code: `ReportingAction`)

| Name | Route | Why it is there |
|---|---|---|
| `REPORT_CASE` | `POST /api/v1/surveillance/signals` | the case report |
| `CLASSIFY_CASE` | `POST /api/v1/surveillance/signals/{id}/classification` | a notification cannot be prepared for an unclassified signal |
| `READ_CASE` | `GET /api/v1/surveillance/signals/{id}` | the second officer must see what they classify |
| `PREPARE_NOTIFICATION` | `POST /api/v1/surveillance/notifications` | step before sending |
| `SEND_NOTIFICATION` | `POST /api/v1/surveillance/notifications/{id}/dispatch` | sends the statutory notification |
| `RECORD_NOTIFICATION_RECEIPT` | `POST /api/v1/surveillance/notifications/{id}/receipt` | a notification is not successful without a receipt |
| `READ_NOTIFICATION` | `GET /api/v1/surveillance/notifications/{id}` | confirm sent and acknowledged |

Normal grants, facility scope and separation of duties still apply to these. Lists, reports, exports, retraction, escalation, policy changes and offline synchronisation stay refused, so the web screens that start from a list do not work for a suspended tenant.

## Not configurable

That suspension is enforced; that offboarded tenants get nothing in every mode; row-level security; auditing of every refusal and exception (reason `TENANT_SUSPENDED:<mode>` or `SUSPENSION_EXCEPTION:<mode>`, in the affected tenant); the permission gate on the evidence endpoints.

## First-time setup and upgrade

1. Choose the platform operator's tenant id and provision its registrar, reviewer and administrator grants.
2. Set `APP_PLATFORM_REGISTER_TENANT_ID` and restart. Check the start-up log line.
3. Migration `V2026121397` copies earlier activation, suspension and offboarding events. Once the setting names their register, **earlier suspensions start to apply**; review them first. Entries made by other registers never apply: a tenant registered elsewhere must be registered and approved again in the platform register before it can be suspended.
4. Break-glass: there is no in-application override. If the platform register's own people lose access, restore it through privileged database provisioning of grants.

## Limits

A write that has already passed both checks can commit just after a suspension is recorded. The status is looked up on each request (no cache).

# MEDISENTRIA

Private OPES Health Systems product, Cameroon only. First review-only vertical slice: append-only disease evidence revisions (MS-05). It is not a production release, official public health report, or real financial transaction system.

## Run
JDK 25, Gradle 9.2.1, PostgreSQL 18. Set APP_DB_URL, APP_DB_USER (dedicated medisentria_runtime login), APP_DB_PASSWORD, APP_MIGRATION_DB_USER, APP_MIGRATION_DB_PASSWORD, APP_AUTH_ISSUER and APP_AUTH_JWKS_URI. Provision the dedicated runtime login before Flyway migrations using the role requirements in docs/database-scope.md; use separate migration credentials. Use a dedicated synthetic database and a trusted development OIDC issuer. Run gradle clean check bootJar and gradle bootRun. The server binds to loopback by default. CI provisions its own PostgreSQL service. No anonymous business endpoint or default credentials. The API requires a signed, unexpired token with audience medisentria, UUID tenant_id and facility_id claims, subject, and scopes surveillance:read or surveillance:write. Claims are trusted only from the configured issuer; live membership verification is not yet implemented.

## Scope
/api/v1/episodes is the first persisted product API; see docs/first-slice.md. No UI, production infrastructure, national load/DR, institutional approval, OHN live integration, or completed product authorization model. All eight production gates remain open. No OHN source is included. Baseline OPES-CMR-NATIONAL-SAAS-001 v3.14.0, SHA-256 28077a0156bbcd30738975c31fff6b5e410495337d7614fd40ca87b4d952fd30; preserve the full local master and product handoff.

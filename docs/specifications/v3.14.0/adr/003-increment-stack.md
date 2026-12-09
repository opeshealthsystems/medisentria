# ADR-003 — Target stack by increment

Status: PROPOSED. Owner: architecture integrator, DevEx, security and frontend leads.

| Technology | Increment 1 (P1) | Increment 2 (P2) | Deferred / trade-off |
|---|---|---|---|
| Java 25/Spring Boot 4/PostgreSQL 18/Flyway | Preserve current verified pins, wrapper, restricted runtime and synthetic tests | Add scoped persistence, revisions and receipts | Security patch and dependency-lock/image-digest review before release |
| Keycloak | In scope: synthetic dev realm, OIDC/PKCE, MFA, scoped identity and revocation tests for CORE-06/07; pin compatible version, preserve current JWT test issuer | Reuse dev identity for facility workflows | Live federation/national identity, external agreements, key custody and production realms |
| Kafka | Broker deferred; define versioned events and required local durable outbox/inbox only | PostgreSQL-based mock delivery/replay for scoped workflows | Broker/schema registry once ordering, resilience and operating model verified; full CORE-16 not in scope |
| ClickHouse | Deferred | Bounded PostgreSQL aggregate projections for MS-01/36 | Separate analytics read model and scale evidence in later phases |
| Kong | Deferred external gateway; protect local loopback API with Spring Security | Same; no public exposure | Production WAF, mTLS, rate limits and approved routing in P5/approved earlier need |
| Next.js/React/TypeScript | In scope: minimal responsive EN/FR app shell, auth, geography/facility, access, terminology and audit views for six modules. Pin compatible toolchain and lock dependencies | In scope: disease, IDSR, malaria, immunisation, facility reports/completeness and aggregate dashboard for scoped modules | All other pages and full design rollout; server permission checks still required |
| Python forecasting, Redis, Kubernetes, HA, PostGIS, object store | Deferred unless approved scoped prerequisite | Deferred | MS-30, national hosting and scale architecture in P4/P5 |

Direct synthetic SaaS only. Do not introduce unneeded services, extra modules or live exchange. Deferred master dependencies and full phase exits remain open. No stack component is deemed delivered by this ADR.

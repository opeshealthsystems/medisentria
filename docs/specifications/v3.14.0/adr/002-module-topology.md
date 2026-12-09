# ADR-002 — Spring Modulith versus distributed services

Status: PROPOSED. Owner: architecture integrator and DB/security lead.

| Option | Benefits | Trade-offs |
|---|---|---|
| Modular monolith | Simpler development, transactions and local operation; preserves existing Spring Boot backend | Needs strict package boundaries and module-owned persistence; whole-process scaling |
| Immediate service split | Independent scaling and deployment/fault isolation | Distributed transactions, retries, identity propagation, observability, migration and operating costs |

Proposed for Increments 1/2: one Java 25/Spring Boot 4 deployable with bounded domain packages mapped to master IDs and logical service groups; module-owned tables, ports, no cross-module repository writes. Adopt compatible Spring Modulith/ArchUnit enforcement only after dependency and test review. Do not upgrade frameworks blindly. Use durable PostgreSQL outbox/inbox primitives where scoped workflows require them; preserve Flyway sole schema ownership, restricted role and RLS. Do not run HealthCore Liquibase against product tables.

Re-evaluate service split in P4/P5 using actual scaling, ownership and isolation measurements. If approved, use versioned contracts, idempotent async delivery and reconciliation, no implicit distributed database transaction. No claim of existing Modulith adoption or full national scalability.

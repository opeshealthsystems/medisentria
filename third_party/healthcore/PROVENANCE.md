# HealthCore reuse — provenance

Source repository: https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features
Pinned commit: 3261fcca05fa1f0053f595788e1d7caf7a70b1e4 (identical blob at inspected HEAD 399ab037a13deb11d11707111b8b98a3578bbcdb).

| Upstream path | Destination | Treatment | Blob SHA-256 (verbatim copy) |
|---|---|---|---|
| healthcore-security-audit/src/main/java/com/opeshealth/healthcore/security/audit/PhiRedactionConverter.java | third_party/healthcore/src/main/java/com/opeshealth/healthcore/security/audit/PhiRedactionConverter.java | Verbatim, unmodified, header and author notice retained | 936b82ca66893ffbb4b5c13a2f9e4c60ad8f299823dff1267f959a7bd4817a82 |
| healthcore-starter-mpi/src/main/java/com/opeshealth/healthcore/mpi/match/FellegiSunterMatcher.java | third_party/healthcore/src/main/java/com/opeshealth/healthcore/mpi/match/FellegiSunterMatcher.java | ADAPTED: `PatientAggregateEntity` argument replaced by the plain record `Person`; a null-name guard added. Weights, thresholds, phonetic key unchanged. Header retained. First real consumer: MEDISENTRIA vaccination person registration (MS-11). | f4f600654a5d8d0d0e979915382f785a2d3e7113715a050d46b015426cd98dfc (upstream blob, before adaptation) |
| healthcore-starter-offline-sync/src/main/java/com/opeshealth/healthcore/sync/clock/HybridLogicalClock.java | third_party/healthcore/src/main/java/com/opeshealth/healthcore/sync/clock/HybridLogicalClock.java | ADAPTED: the unrelated `Ed25519QrHealthCardSigner` (a fresh in-memory key, no custody) removed; wall clock injectable; counter overflow guard; node-id validation; `parse`/`compareTo`/`withinSkew` added; advance and merge rules unchanged. Header retained. First real consumer: MEDISENTRIA offline synchronisation (CORE-19). | 835bf36119680cc5a7e6a0eaae7282f59f3501286aad3a9351d8bcba852369a6 (upstream blob, before adaptation) |

Licence: the pinned tree contains no LICENSE or NOTICE file. Upstream headers name "Opes Health Systems" as author/architect. **Permission: OPES Health Systems, the owner of both HealthCore and MEDISENTRIA, has given permission to reuse HealthCore in MEDISENTRIA (stated by the owner in the build session, 2026-12-08).** A signed licence/notice file is still recommended for the release record (gate REL-01); until then do not redistribute outside the OPES private repositories.

Compatibility: pure Java (regex) plus a Logback `MessageConverter`; no JPA, Liquibase, Spring or persistence dependency. Built with Java 25 and the Spring Boot 4.0.0 dependency BOM (now 4.0.11, a patch upgrade for security fixes) (Logback is `compileOnly`; the application provides it).

No upstream unit test exists for this class. Tests added here are MEDISENTRIA-authored (`PhiRedactionConverterTest`). Other adapted logic (audit hash chain, code-system patterns) lives in the product source and is listed in docs/engineering/healthcore-reuse-inventory.md.

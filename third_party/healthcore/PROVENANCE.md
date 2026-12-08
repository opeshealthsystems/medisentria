# HealthCore reuse — provenance

Source repository: https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features
Pinned commit: 3261fcca05fa1f0053f595788e1d7caf7a70b1e4 (identical blob at inspected HEAD 399ab037a13deb11d11707111b8b98a3578bbcdb).

| Upstream path | Destination | Treatment | Blob SHA-256 (verbatim copy) |
|---|---|---|---|
| healthcore-security-audit/src/main/java/com/opeshealth/healthcore/security/audit/PhiRedactionConverter.java | third_party/healthcore/src/main/java/com/opeshealth/healthcore/security/audit/PhiRedactionConverter.java | Verbatim, unmodified, header and author notice retained | 936b82ca66893ffbb4b5c13a2f9e4c60ad8f299823dff1267f959a7bd4817a82 |

Licence: the pinned tree contains no LICENSE or NOTICE file. Upstream headers name "Opes Health Systems" as author/architect. Reuse is performed on the repository owner's explicit instruction to reuse HealthCore in MEDISENTRIA; this is not a substitute for a written licence grant. The owner must confirm rights and supply a licence/notice (gate REL-01). Do not redistribute outside the private product repository until confirmed.

Compatibility: pure Java (regex) plus a Logback `MessageConverter`; no JPA, Liquibase, Spring or persistence dependency. Built with Java 25 and the Spring Boot 4.0.0 dependency BOM (Logback is `compileOnly`; the application provides it).

No upstream unit test exists for this class. Tests added here are MEDISENTRIA-authored (`PhiRedactionConverterTest`). Other adapted logic (audit hash chain, code-system patterns) lives in the product source and is listed in docs/engineering/healthcore-reuse-inventory.md.

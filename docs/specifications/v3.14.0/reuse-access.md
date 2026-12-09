# Reuse access, licensing and provenance

## HealthCore pinned reference

Public/readable repository [exerateanalytical/resuseable-emr-ehr-hie-features](https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features), pinned commit 3261fcca05fa1f0053f595788e1d7caf7a70b1e4 verified.

```bash
git clone https://github.com/exerateanalytical/resuseable-emr-ehr-hie-features.git ../healthcore-reference
git -C ../healthcore-reference checkout --detach 3261fcca05fa1f0053f595788e1d7caf7a70b1e4
git -C ../healthcore-reference rev-parse HEAD
```

Read-only reference, outside product tree. No nested clone, history, credentials or data imported. No root licence/notice found at inspected pinned tree; public access is not redistribution permission. Owner must confirm rights and component licensing. Candidate modules: persistence-core, security-audit, tenant-governance, disease-surveillance, public-health, programs-immunization, integration-ops and workflow-engine; MPI interfaces only as needed and terminology-cdss through IDE owner. See ../../reuse.md for previously adapted source. Pin compatible reviewed versions or original bounded adaptations after rights confirmation; no full quickstart import or duplicate schema authority. Current HealthCore PR #44 full assurance workflow remains blocked; independently verify candidate tests before reuse.

## Access inventory (observed connected-account access, not developer grants)

| Repository | Visibility / observed access | Reuse rule |
|---|---|---|
| exerateanalytical/resuseable-emr-ehr-hie-features | Public/read; pin verified | Candidate only; owner/licence and compatibility review |
| Opesware-Technologies/ohn | Private/read via connected account | Secured API/contracts only; no private source required or copied |
| opeshealth/medicuria | Public/read | Facility integration reference candidate; pin and rights review if needed |
| exerateanalytical/opeshealth-skills | Public/read | Workflow/design reference; rights and revision review |
| Opesware-Technologies/drugtrace | Private/read via connected account | Deferred traceability candidate; MEDICATRA authority/mapping not assumed |
| exerateanalytical/opescorebanking, exerateanalytical/OpesInsure, exerateanalytical/merita360 | Private/read via connected account | Other-scope finance/ERP references, not needed now; no copy |
| MEDICABRIA, MEDICATRA, separate IDE repository | Exact separate access/revision unconfirmed | Owner to provide approved contract/artifact; no guessed repo. IDE coordinates HealthCore terminology. |

Connected account permissions do not grant Claude or other developers access. Owner supplies least-privilege authorized read access only where required, without sharing credentials. Private OHN access is unnecessary to implement the proposed mock contracts. Never move private source to a public repository.

For every adopted component record repository, exact commit/artifact version and SHA-256, original paths, owner approval/licence/notice terms, modifications, dependency lock/SBOM, vulnerability review, schema owner, compatible tests and exact CI jobs. Preserve authorship/notices. Unknown licence or access blocks adoption; use reviewed contract mocks or independent implementation instead. No unreviewed dependencies, real data or private source transfer.

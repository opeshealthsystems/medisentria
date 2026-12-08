# Proposed synthetic integration contracts

- [OHN OpenAPI 3.1](ohn.openapi.json), [amended lab event](examples/ohn-amended-lab.json), [receipt](examples/ohn-receipt.json).
- [MS-34 DHIS2 reporting OpenAPI 3.1](dhis2.openapi.json), [revision correction](examples/dhis2-correction.json), [incomplete negative fixture](examples/dhis2-incomplete-negative.json), [mock receipt](examples/dhis2-mock-receipt.json).

These are **proposed MEDISENTRIA-side adapter contracts**, not discovered OHN/DHIS2 routes, deployed endpoints or certified FHIR profiles. All example hosts are reserved .invalid names and all records are synthetic. No OHN private source is required. No direct access to an OHN database, credentials or implementation code. Real profiles, routes, mappings and permissions must be independently agreed.

## OHN evidence exchange

Support the scoped synthetic signed encounter, verified/amended lab, immunisation, classification and report receipt event types. Other master events remain future contracts. Preserve required envelope, authoritative source namespace/record/revision, aggregate/version, epoch, purpose, correlation/causation, scoped membership and immutable correction history. Coded laboratory test/method/specimen require versioned evidence; do not infer clinical classification from broad result text. Report receipt events must not carry a patient subject reference.

Compute lowercase SHA-256 over UTF-8 RFC 8785 canonical JSON of payload. The amended lab sample hash is 4410e3d67341fac931656b7310bfe3308539de2b023f7be350e703e1264867a8. Validate authenticated client against tenant, facility, purpose, data class and authority binding; do not trust asserted scope. Durable inbox and receipt before acknowledgement; duplicate identical envelope returns prior receipt; conflicting key/hash/revision rejected or quarantined; missing preceding revision is buffered and reconciled. One authoritative writer per dataset/scope/epoch; no duplicate episode authority. Receipts are not diagnoses or official government acceptance.

## DHIS2 facility reporting (MS-34)

The adapter accepts a report obligation, revision, period, mapping/policy versions, completeness and scoped indicators. It is not the external DHIS2 /api/dataValueSets API. Verified zero is zero; missing or unverified data is null. Reject an incomplete report for publication (422 or retain as unsubmitted draft); never fabricate zero or send to a live endpoint. Revision 2 must refer to existing revision 1, preserve prior evidence, and reconcile the correction with the same authority. Validate approved data elements, org units, denominators and time boundaries. Exactly one reporting route per obligation/epoch/revision (not both OHN and direct). Transport success is not acceptance; persist import summary and business errors. MOCK_ACCEPTED/RECONCILED in synthetic tests are not official acknowledgement.

## Authorization before any real endpoint

Required: signed institutional data sharing/controller-processor agreement, legal basis, explicit purpose and data-class/recipient authorization; verified facility/tenant membership and authority registry including dataset/owner/adapter/epoch/approval; approved case definitions, schedules, reporting mandate and mapping version; verified partner sandbox contract/profile, conformance and replay tests; Cameroon hosting/egress approval; separately issued purpose-scoped credentials, validated issuer/audience/expiry and mTLS trust; privacy/consent/disclosure review, clinical/public-health and security sign-off. Government production endpoints additionally require explicit designated authority approval. None assumed. Until approved, fail closed/queue as unconfigured or unavailable, with documented lawful urgent fallback. No live requests.

The draft uses OpenAPI 3.1 and synthetic examples; required fields, types, enum/conditional constraints and sample hash were checked during authoring. Full schema conformance, endpoint implementation, authenticated behavior, source sequence validation and external certification remain pending. All REL gates OPEN.

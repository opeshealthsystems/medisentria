# Current-phase requirements check, 22 December 2026

## Bottom line

**The 14 current-phase modules are not ready to be accepted or used for real reporting.** The core rules (who may do what, second-person approval, audit history, no double counting, missing is never zero) are built and tested. The weak points are at the edges: sending information out, checking who is allowed to report, and the filters and report details the screen specification asks for.

This is an engineering check, not acceptance. No release gate is closed (all eight stay OPEN), `traceability.csv` and `master.json` are unchanged, and no code was changed.

| Verdict | Traceability rows | Screen fields | Total |
|---|---|---|---|
| MET with test | 89 | 96 | 185 |
| IMPLEMENTED untested | 0 | 3 | 3 |
| PARTIAL | 62 | 66 | 128 |
| MISSING | 7 | 93 | 100 |
| NEEDS OUTSIDE OWNER | 15 | 0 | 15 |
| **Total** | **173** | **258** | **431** |

Row-by-row detail, with the evidence file and test name, is in [current-phase-requirements-2026-12-22.csv](current-phase-requirements-2026-12-22.csv).

## How to read the verdicts

- **MET with test**: the behaviour is built and a test that passed in this check exercises it. It does not mean the module is accepted. Test receivers, test sign-in and test data still apply.
- For **screen fields**, "MET with test" means the data or filter is built, tested on the server or in the browser, and the screen code shows it. Not every value on every screen has its own on-screen assertion.
- **PARTIAL**: part of it works. The note says what is absent.
- **NEEDS OUTSIDE OWNER**: cannot be finished by engineering alone (health authority content, government receiver, identity provider, or another product).

## By module

| Module | Met | Built, untested | Partial | Missing | Outside owner |
|---|---|---|---|---|---|
| CORE-01 Administrative areas | 7 | 0 | 14 | 4 | 0 |
| CORE-03 Facilities | 11 | 0 | 9 | 7 | 0 |
| CORE-06 Sign-in and accounts | 16 | 0 | 4 | 5 | 1 |
| CORE-07 Access and delegation | 12 | 0 | 6 | 7 | 0 |
| CORE-09 Code sets | 13 | 0 | 13 | 7 | 0 |
| CORE-17 Audit | 25 | 0 | 6 | 2 | 0 |
| MS-01 National dashboard | 7 | 0 | 10 | 9 | 0 |
| MS-03 Surveillance | 15 | 0 | 7 | 7 | 1 |
| MS-04 Notifications | 8 | 0 | 8 | 12 | 0 |
| MS-05 Case register | 17 | 1 | 11 | 8 | 0 |
| MS-10 Malaria | 15 | 0 | 8 | 12 | 12 |
| MS-11 Immunisation | 9 | 0 | 8 | 8 | 1 |
| MS-34 Government reporting | 14 | 1 | 14 | 5 | 0 |
| MS-36 Facility performance | 16 | 1 | 10 | 7 | 0 |

## Gaps to fix, ranked by business risk

Size: **S** = one check or one screen; **M** = several screens or one new workflow with tests; **L** = a new subsystem or an outside integration.

| Rank | Gap | Why it matters | Size |
|---|---|---|---|
| 1 | A disease notification marked "sent" is only recorded; nothing is transmitted, and the receipt is typed in by a person. There is no urgent fallback when offline and no national intake that receives, checks or quarantines notices (MS-04). | Staff could believe an outbreak was reported when nobody received it. | L (needs the receiving partner) |
| 2 | Government reports accept any typed organisation unit, and neither report preparation nor notification checks that the facility is verified and licensed (CORE-03-T02, G20-T01, MS-34). The eligibility rule already exists and is used by other modules. | Official figures could go out for an unverified or unlicensed facility. | S to M |
| 3 | The access-grant record does not show the scope being granted (CORE-07 `resource_scope`). | An approver can approve national or facility access without seeing which. | S |
| 4 | Surveillance evidence is typed by hand and not verified against the laboratory or clinical source; signals are not generated automatically (MS-03, SUR-F-P02). | Cases depend on manual transcription; errors and omissions go unnoticed. | L |
| 5 | Person linkage on disease episodes is a typed reference, not resolved against the person register (MS-05-T01). | The same patient can be counted twice or two patients merged. | M |
| 6 | No signed code-set releases and no independently held copy of the audit trail (CORE-09, CORE-17). Audit events also do not record the version of the record acted on. | Someone with database control could rewrite history; a release cannot be proven authentic. | M (key custody needs an owner) |
| 7 | National dashboard has no period or area selection, no trend and no drill-down (MS-01). Malaria report has no period, region, age or sex filter and no positivity or incidence rate (MS-10). | Decision makers cannot see whether things are getting worse, or where. | M to L |
| 8 | Report pages mostly lack period, definition version, data "as of" time, recipient and approval before export. MS-03, MS-04, MS-05 and MS-36 reports have no export (52 report fields missing). | A figure that leaves the system cannot be traced or defended. | M (one shared component, then each page) |
| 9 | List pages lack period filters almost everywhere and status or text search on many; scope is never shown or selectable (38 list fields missing; scope partial on every module). | Staff cannot find work in a full register or tell which scope they are seeing. | M |
| 10 | Record pages hide some captured data: area units (CORE-01), concepts (CORE-09), batch and facility on doses (MS-11), patient link (MS-05), mapping version (MS-34), condition and notice version (MS-04), episode reference (MS-10). | Reviewers approve or correct without seeing the full record. | S each |
| 11 | No retention, legal hold or disclosure-incident workflow in the audit module (X-N-P08). | Legal obligations cannot be met in the system. | M (needs legal input) |
| 12 | No reporting calendar or effective-dated expected reporters, no outlier or stale-policy detection (MS-36). | Completeness figures rely on someone adding each facility and month by hand. | M |
| 13 | Screen test "skip link, one heading per page" fails on first try and passes on retry. | Unreliable accessibility evidence. | S |

## Needs an outside owner (engineering cannot close these)

- Approved Cameroon immunisation schedule and case definitions (public health authority).
- Real government (DHIS2) receiver, notification partner and official facility registry.
- Real identity provider and partner credentials.
- Release signing key custody and independent audit retention.
- Clinical screens for fever screening, treatment and admission (clinical record product); claims, costs and funding (finance product).

## What was run

| Check | Result |
|---|---|
| Backend tests (`gradle test`, PostgreSQL 16, JDK 21 instead of 25) | 542 run, 540 passed. The 2 failures are in `EvidenceRevisionRuntimeGuardIntegrationTest`, which insists on database port 5432; this check used another port. |
| Web unit tests (`vitest`) | 139 passed |
| Browser tests `app.spec` and `navigation.spec` (stubbed server) | 211 run: 210 passed, 1 passed on retry |
| Full browser suite (832 tests) | Not completed (time limit). About 480 ran; the only failure seen was the same retry case. |
| Real-stack browser run (`e2e-real`) | Not run here |

Versions of Java and PostgreSQL differ from CI (25 and 18), so CI remains the authoritative run. The temporary Java version change was not committed.

## Limits of this check

- Verdicts come from reading code and tests and matching them to each requirement. They are a judgement, not an independent review.
- Legacy page rows (SUR-, MAL-, X-) were judged against their three generic test sentences and the page's form fields; individual form fields of those legacy pages were not scored separately.
- Rows added to `traceability.csv` for individual fixes were judged on the narrow behaviour they describe.

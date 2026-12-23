# Current-phase requirements, repeated on 23 December 2026

The same 431 rows as on 22 December, scored again after the work in pull requests #171 to #175. An engineering check by the team that built it, not acceptance and not an independent review. All eight release gates stay OPEN; `traceability.csv` and `master.json` are unchanged.

| Verdict | 22 December | 23 December |
|---|---|---|
| MET with test | 185 | 336 |
| IMPLEMENTED untested | 3 | 2 |
| PARTIAL | 128 | 56 |
| MISSING | 100 | 22 |
| NEEDS OUTSIDE OWNER | 15 | 15 |

A row moved to "met" only where a named change and its tests cover it. Rows that were improved but not completed stay "partial". Connections to a health authority and to DHIS2 count as met only as software proven against a stand-in.

Still open, in short: partner connection page and activation gate; signed code-set releases; retention and legal hold in the audit module; severity of a case; transfer of a case between facilities with notice to the origin; automatic notice of a correction to the source and the clinician; drug efficacy and vector data; malaria vaccine specifics; dashboard status and text filters; report periods on the area, facility, access, code and case reports.

Row by row: [current-phase-requirements-2026-12-23.csv](current-phase-requirements-2026-12-23.csv).

# Current-phase requirements, repeated on 23 December 2026

The same 431 rows as on 22 December, scored again after the work in pull requests #171 to #175, and in a second pass after the report periods, case severity and messages, dashboard snapshots by period and area, and partner agreements; older entries were compared again with today's tests. An engineering check by the team that built it, not acceptance and not an independent review. All eight release gates stay OPEN; `traceability.csv` and `master.json` are unchanged.

| Verdict | 22 December | 23 December | 23 December, second pass | 23 December, third pass |
|---|---|---|---|---|
| MET with test | 185 | 336 | 378 | 381 |
| IMPLEMENTED untested | 3 | 2 | 0 | 0 |
| PARTIAL | 128 | 56 | 32 | 29 |
| MISSING | 100 | 22 | 6 | 6 |
| NEEDS OUTSIDE OWNER | 15 | 15 | 15 | 15 |

A row moved to "met" only where a named change and its tests cover it. Rows that were improved but not completed stay "partial". Connections to a health authority and to DHIS2 count as met only as software proven against a stand-in.

Still open, in short: a partner tied to a registered facility; signed code-set releases; retention and legal hold in the audit module; transfer of a case between facilities with notice to the origin; a corrected notification sent out by itself; drug efficacy and vector data; malaria vaccine specifics; status and text filters on the dashboard page (proposed as not applicable).

Row by row: [current-phase-requirements-2026-12-23.csv](current-phase-requirements-2026-12-23.csv).

# Current-phase requirements, repeated on 23 December 2026

The same 431 rows as on 22 December, scored again after the work in pull requests #171 to #175, and in a second pass after the report periods, case severity and messages, dashboard snapshots by period and area, and partner agreements; older entries were compared again with today's tests. An engineering check by the team that built it, not acceptance and not an independent review. All eight release gates stay OPEN; `traceability.csv` and `master.json` are unchanged.

| Verdict | 22 December | 23 December | 23 December, second pass | 23 December, third pass | 23 December, fourth pass |
|---|---|---|---|---|---|
| MET with test | 185 | 336 | 378 | 381 | 392 |
| IMPLEMENTED untested | 3 | 2 | 0 | 0 | 0 |
| PARTIAL | 128 | 56 | 32 | 29 | 19 |
| MISSING | 100 | 22 | 6 | 6 | 5 |
| NEEDS OUTSIDE OWNER | 15 | 15 | 15 | 15 | 15 |

A row moved to "met" only where a named change and its tests cover it. Rows that were improved but not completed stay "partial". Connections to a health authority and to DHIS2 count as met only as software proven against a stand-in.

Still open, in short: signed code-set releases (who holds the signing key is not decided); separate mapping of organisation units and tariffs in the code sets; a notification filled in from an encounter, and one prepared by itself after classification; sending corrections through the automatic sender; a facility malaria report of its own; drug efficacy and vector data (needs the research authority); malaria vaccine specifics (needs an approved schedule); and a few page details.

Row by row: [current-phase-requirements-2026-12-23.csv](current-phase-requirements-2026-12-23.csv).

## Phone app (demonstration only)

`apps/mobile` holds a first phone app for reporting and following case signals. It is not counted in the table above: no row was changed because of it. It talks to the public demonstration with invented data, and its checks run in a browser against a local stand-in, not on a phone. What it does, and what is not verified, is in [its README](../../apps/mobile/README.md). It is not accepted, and all eight release gates stay OPEN.

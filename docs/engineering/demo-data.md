# Demo data mode

A build-time option that lets the business owner click through every workflow in the web app with populated, synthetic data. It runs entirely in the browser; the Java server is not involved and nothing is saved.

## How to run

```
cd apps/web
npm run demo          # opens http://localhost:5199 with demo data
npm run e2e:demo      # builds with the flag and runs e2e/demo-data.spec.ts (set SHOTS_DIR to also write screenshots)
```

Any normal build (`npm run build`, CI, production) has the flag off: the fixture code is not part of the output. This was checked with a production build: no fixture chunk is produced and the bundle contains none of the demo strings.

## What you see

- A banner at the foot of every page: "Demo data: synthetic, nothing is saved" (English and French).
- The sign-in page offers a labelled synthetic sign-in as one of ten people: surveillance officer, facility user, district officer, regional officer, clinician, records officer, national programme officer, administrator, auditor, approver. The banner can switch person at any time. Each person holds a different set of capabilities, so menus and buttons differ as they would for real users.
- The banner also switches the data view: Full, Empty (`?demo=empty`) or Error (`?demo=error`). The choice is kept for the browser session; `?demo=on` returns to Full.

## How it works

`apps/web/scripts/gen-demo-catalog.mjs` reads the page code with the TypeScript compiler and lists every API call with its path and the response shape the page parses (`src/demo/catalog.ts`, generated; re-run after adding calls). `src/demo/synth.ts` builds values from those shapes, deterministically: a list row, its record page and its report agree. Names are obviously fake ("Demo Facility 01"), emails use `example.test`, ids look like `demo-case-01`, free text is bilingual. Lists have 14 rows over two pages, cycle through every status the page knows (so each status, including rejected, overdue and failed ones, appears), and have a few missing optional values. Figures are numbers; fields the real server would leave empty stay empty so the pages show their "Not available" wording.

Writes (`src/demo/engine.ts`): creating something adds a row at the top of its list and opens as a record; decisions and actions change the row's status. All of it lives in memory and resets on reload.

## Coverage

All enabled areas in `apps/web/src/routes.ts` (workspace, record and report pages) open for a persona that may see them, with at least one data row where the area has a list, no error banner and one heading. `e2e/demo-data.spec.ts` checks this for every area and fails if a page calls an endpoint the demo cannot answer.

## Not covered

- Data is generated from the shapes, not from a clinical model, so figures on one page are not arithmetically tied to figures on another (for example a dashboard total and the number of list rows).
- Filters and searches apart from `status`/`state` do not narrow results; "show more" paging works.
- CSV exports and downloads return a small fixed sample.
- Document content, file uploads, step-up sign-in and real two-step enrolment are not simulated; their buttons succeed or return an empty answer.
- Forms accept any input the page itself accepts; server-side validation messages and conflicts are not reproduced.
- Access is decided by the demo person's capability set only; server scope rules (facility, district) are not simulated.

# Demo-data mode (design review only)

Owner request (2026-12-21): "fill the platform with data; every workflow should have demo data so we can see how it actually looks; no missing button, item, workflow, form or filter tab."

## What it is, and what it is not

A **frontend-only fixture layer** that answers the app's own API calls with rich **synthetic** data, and lets actions change an in-memory copy, so every page can be reviewed populated. It is a **mock for design review**. It never proves server behaviour (permissions, audit, idempotency, RLS): only the Java tests and CI prove that. Real seed data for the backend is a separate, later track (`dev/seed/`).

## Hard rules

1. **Off by default.** Active only when the app is built or served with `VITE_DEMO_DATA=true`. A normal `npm run build` must contain none of the demo code or data (load it with a dynamic `import()` behind `import.meta.env.VITE_DEMO_DATA === 'true'`, so it is tree-shaken). A test proves this.
2. **Never mistaken for real.** While active, the shell shows a persistent flat banner "Demo data: synthetic, not real" (EN/FR), and `document.title` gets a "Demo" suffix.
3. **Synthetic only.** Obviously fictional names and organisations, fictional country/regions, fake identifiers (no real phone, email, national ID, address, facility, person). No real OHN or institutional data.
4. **Response shapes match the real API.** Derive them from the page code that consumes each endpoint (`api<T>(...)`, interfaces in `src/pages/*.tsx`) and from the Java controllers/records under `src/main/java/com/opeshealth/medisentria/**`. When a page expects a field, supply it; never rely on `undefined`.
5. **Honest edges stay.** Keep some realistic edge cases: a withheld small number, a "Not available" source, a stale feed, a late reporter, a rejected item with a reason, an expired lot, a pending second-person approval. Missing data is never 0.
6. **Workflows work in memory.** Each POST/PUT action implemented by a page must change the in-memory store consistently (state transition, history/audit event with actor and time, receipt/reference), obey the same preconditions the page shows (e.g. proposer cannot approve own item: return the same 403/409 reason codes the page maps in `src/codes.ts`), and be idempotent on the `Idempotency-Key` header where the page sends one.
7. **Cross-linked world.** One shared synthetic world (`src/demo/world.ts`): tenant, geography (regions > districts > areas), ~40 facilities with codes, health workers, synthetic people with opaque ids, conditions with real code systems (ICD-10 codes are fine), reporting periods. Dates are relative to "now" so pages always look current. Counts on summary pages must equal the rows behind them.
8. **Per-persona capabilities.** `/access/me` returns roles and capabilities for the signed-in demo persona (sign-in is the existing token paste with a synthetic JWT whose `sub` is the persona): facility officer, district officer, regional officer, national programme officer, clinician, reviewer/approver, administrator, auditor, plus the existing `officer.synthetic`-style names from `dev/synthetic-idp.mjs`. Capability sets come from `src/routes.ts` `requires` (read-only). Personas without a capability get the same 403 the real server gives.
9. **No hand-waving.** If an endpoint cannot be faked faithfully, say so in your report and leave that page showing its real empty/"Not available" state; never invent behaviour the product does not have.
10. Flat design, no new colours, EN/FR text in the same dictionaries the page already uses (demo content strings that are data, like names, may be English only; labels are not).

## Files

- `src/demo/engine.ts` (agent D0): installs a `fetch` override used by `src/api.ts`; router with path patterns and params; helpers for paging (`limit`, `beforeSeq`, `cursor`), filtering from query strings, sorting, ids, ISO times, idempotency; in-memory store with reset; artificial latency 80-250 ms; ability to simulate 401/403/409/422/500 via `?demo-error=` on the page URL for state review.
- `src/demo/world.ts` (D0): the shared entities above.
- `src/demo/personas.ts` (D0): persona -> roles + capabilities.
- `src/demo/<group>.ts` (D1-D4): one module per group registering handlers with `register(engine)`, exporting nothing else.
- `src/demo/index.ts` (D0): the only module imported by `api.ts`, dynamically.
- `e2e/demo.spec.ts` (D5), plus screenshots.

Group ownership: D1 surveillance, D2 programmes, D3 logistics + community + emergencies + reports + analytics + dashboards (national dashboard, My work, My facility), D4 administration + governance + integrations + operations + foundation (areas, facilities, code sets, team access, audit, account).

## Done means

Every enabled area (see `AREAS` in `src/routes.ts`) opens populated in demo mode for a persona that may see it: list screens with 15-60 rows, filter chips/tabs with non-zero counts and working filters, detail record pages, report pages, forms with usable lookups, receipts, history, exports that download a CSV, and at least one working state-changing action per workflow. A table in this file's final section lists, per area, endpoints implemented, endpoints missing, and any button/tab/form on the page that stayed inert, with the reason.

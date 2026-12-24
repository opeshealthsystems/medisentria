# Printed documents: design note (2026-12-23)

## One description, four outputs

| Step | File in `apps/web/src/print/` | Does |
|---|---|---|
| Describe | `definitions/*.ts`, `model.ts` | Reads the existing report, list or record addresses and says what the document contains |
| Lay out | `layout.ts`, `font.ts` | Places every word and line on A4 pages, in points, from the widths in the font files |
| Draw | `SheetView.tsx`, `pdf.ts` | The same lines as SVG (preview and paper) and as PDF |
| Hand over | `data.ts` | CSV and FHIR from the same description |

The outputs cannot disagree, because none of them asks the server again and none of them lays out text by itself.

## Decisions

| # | Question | Decision | Why |
|---|---|---|---|
| 1 | How to make the PDF | jsPDF 4.2 (MIT, maintained), loaded only when used, drawing our own layout | Real text and lines. Pictures of a page cannot be searched. `npm audit`: 0 findings on 2026-12-23 |
| 2 | Fonts | Inter 400 and 650, Newsreader 600, made from the platform's own files by `dev/print-fonts.py`; 31 to 34 kB each | No font from another address. Figures have one width, so columns line up |
| 3 | When to register | When a document leaves, not when it is previewed | The register then lists real papers |
| 4 | Who makes the fingerprint | The browser, over the content in a fixed order. The server stores it | The server never receives the content. It therefore proves that a number was issued, not what the paper says |
| 5 | Public check across organisations | A row rule that shows one row, the one whose number was asked for | No list can be read, and an unknown number gets the answer of a malformed one. 31^8 numbers |
| 6 | Pages without their own definition | "This page, as it is shown" reads the tables and facts on the page | It cannot contain more than the person already sees |
| 7 | Long lists | 100 rows unless the person chooses 50, 250 or 500; the total is stated | A demonstration can hold hundreds of thousands of rows |
| 8 | Weekly bulletin | New address `GET /api/v1/surveillance/disease-bulletin`: every notifiable disease by period, month and region | No existing address had all diseases by place. Counts under the limit are withheld, the others rounded, as on the national dashboard. Somebody limited to their own facilities gets exact counts of those |

## Look

A4, margins 15 mm. Page 1: logo, country, authority, contact, official seal, one navy line. Later pages: a slim line with logo, title and number. Foot of every page: number, check code, date, classification, page. The seal is the watermark, in one very pale ink. Flat colours from the platform's tokens; no gradient, glow, shadow or blur.

A heading keeps the first two rows of its table with it. The heading of a table is repeated. A row stays on one page unless it is longer than a page. A word wider than its column is broken, never cut. Eight or more columns turn the page to landscape unless the person chooses otherwise.

## Reuse

| From | What |
|---|---|
| Vaccination certificates | QR library, the check page's look, the number alphabet, the public-status pattern |
| Branding | Logo lettering and the official seal, from their own geometry |
| HealthCore | Nothing: it has no document or report layout. Its audit approach is already in use |

## Not done

- The PDF has no accessibility tags; the preview offers the same document as text instead.
- The FHIR file has not been tried with a receiver.
- Lists other than cases, outbreaks, stock, cold chain, contacts and overdue vaccines do not know their total, and say "there are more".

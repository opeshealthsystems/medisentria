# Printed documents: guide

Every page with figures, a list or a record has one button, **Print / PDF**. It opens a preview of the exact pages. From there a person prints, downloads a PDF, or downloads the figures for another system.

## Steps

1. Open the page and press **Print / PDF**.
2. Choose the document. A page can offer several: its own report, an empty form, and "This page, as it is shown".
3. Choose period, place, number of rows, language and sections. The preview follows.
4. Press **Print** or **Download PDF**. The document then gets a number, a check code and a square code.

If the server refuses or cannot be reached, nothing is printed or saved.

## What is on the paper

| Part | Meaning |
|---|---|
| Letterhead | Country, health authority and contact from the country profile (`MEDISENTRIA_HEALTH_AUTHORITY_NAME`, `MEDISENTRIA_DATA_CONTROLLER_NAME`, `MEDISENTRIA_DATA_CONTROLLER_CONTACT`; see `country-profile.md`). Left empty, only the country is printed |
| Colours | Red and a diamond: critical. Amber and a triangle: waiting or late. Green and a disc: in order. Blue and a ring: information. Each also has its word, so black and white is enough |
| "Withheld" | A small number that could point to a person. It is never shown as zero |
| "No data" | Nothing was received. It is never shown as zero |
| "First 100 of 81,204" | A list is never printed whole. At most 500 rows; choose others with the filters. If the total is not known, the page says that there are more |
| Watermark words | DEMONSTRATION: invented data. CONFIDENTIAL: people can be identified. COPY: chosen by the person |

## Checking a document

Scan the square code, or open `/verify-document` and type the number. Anyone can do this without signing in. The answer is one of three:

| Answer | What it shows |
|---|---|
| Genuine | Number, check code, kind, date, organisation. Compare them with the paper |
| Withdrawn | The same, with the advice not to use it |
| Unknown | Nothing more |

The check does not show what the document says. It proves that the number was issued, not that nobody changed a figure on the paper afterwards. If a figure matters, ask the office that issued it.

To withdraw a document: **My account**, "Documents I printed or downloaded", **Withdraw**. Only the person who issued it can do so, and it cannot be undone.

## Data for other systems

| File | Content | State |
|---|---|---|
| CSV | One figure on each line, with its unit and "reported", "withheld" or "missing". A simple list keeps its columns | In use |
| FHIR R4, `MeasureReport` in JSON | The same figures. A withheld one keeps its place and is marked `masked` | **Offered only. No receiving system has accepted it.** The `measure` addresses are names, not pages that can be opened. Agree the measures with the receiver before use |

Documents about people have no data file. The audit extract has none either: use its approved export, which needs a second person.

## For the administrator

- New tables: `printed_document` and `printed_document_event` (migration `V2026122451`). They hold number, kind, period, place, a fingerprint of the content, who and when. They hold no content and no personal data. Rows cannot be changed or deleted.
- Each output is in the audit trail as `DOCUMENT_OUTPUT`, each withdrawal as `DOCUMENT_WITHDRAW`.
- The person needs the permission that opens the same content on screen. The server checks it at every output.
- The public check sits behind the same request limit as the rest of the application (`deploy/nginx.conf`).
- A person can still use the print command of the browser on any page. That prints the page and is not registered.

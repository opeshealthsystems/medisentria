# Connecting government reporting to DHIS2

**Plain answer: the connection is built and tested against a stand-in server on our own machine. It has not been tried with a real DHIS2, and it is switched off until you turn it on.** While it is off, reports go only to the built-in test receiver and the screens say so. Turning it on sends real figures to a government system: do that only with the health authority's written agreement and after a trial on their DHIS2 test server. The release gates stay open.

## What you need from the health authority
- The address of their DHIS2 (it must start with `https://`), first a test server, later the live one.
- A user account in DHIS2 made for this platform, allowed only to enter and read data for the agreed data set and organisation units, and a **personal access token** created for that account.
- The identifier of the data set. DHIS2 identifiers are 11 letters and digits, for example `pBOMPrpg1QX`.
- The list of data elements (with category option combinations) and the organisation unit identifier of each facility, area or the country.

## Settings (once per installation, read at start-up)
Put them in `country-profile.env` next to the other installation settings, then restart. A missing or wrong value stops the application with a message; it never falls back silently.

| Setting | Meaning | If not set |
|---|---|---|
| `APP_DHIS2_ENABLED` | `true` turns the connection on | off |
| `APP_DHIS2_BASE_URL` | DHIS2 address without `/api`, for example `https://dhis2.example.org/dhis` | needed when on |
| `APP_DHIS2_TOKEN_FILE` | Path, inside the application container, of a file holding only the token. Preferred: put the file in the folder named by `NOTIFY_SECRETS_DIR` in `deploy/.env` (readable by user 10001) and write `/run/notify/` before its name, for example `/run/notify/dhis2-token` | needed when on, this or the next |
| `APP_DHIS2_TOKEN` | The token itself. Use one of the two, not both | |
| `APP_DHIS2_DATA_SET` | Data set identifier | needed when on |
| `APP_DHIS2_TENANT_ID` | The one organisation on this installation allowed to use the connection. Others never see it | needed when on |
| `APP_DHIS2_TIMEOUT_SECONDS` | How long to wait for each answer, at most 60 | 30 |
| `APP_DHIS2_ALLOW_PRIVATE_ADDRESS` | `true` allows an address inside a private network. Meant for tests; `https` is still required | not allowed |

The token is never shown on screen, written to the log or stored in the database. If it may have leaked, delete it in DHIS2 and create a new one. Redirects are not followed.

## Setting it up in the application
1. The integration administrator proposes a **mapping**: which of our figures is which DHIS2 data element (`element` or `element.category`, joined by a full stop). A report reviewer approves it.
2. The integration administrator proposes the **code at the recipient** for each facility, area or the whole organisation. A report reviewer approves each one. A change is a new version. Without an approved code no report can be prepared for DHIS2. Codes can be entered one at a time or brought in from a file (next section).

### Codes from a file
On the government reporting page, under "Missing and doubtful recipient codes", download the CSV: it lists every active facility and area with its code. Fill in the empty cells of `external_org_unit` and bring the file back under "Recipient codes from a file".

| Column | Content |
|---|---|
| `kind` | `facility`, `area` or `organisation` |
| `code` | Official facility code, area code, or the name used after `orgunit:` (normally `national`) |
| `external_org_unit` | Code at the recipient. For DHIS2: 11 characters, a letter first. Empty: nothing changes |
| `area`, `status` | For information only; may be left out |

- The file is checked row by row first (at most 5,000 rows and 2 MB). One wrong row stops the whole file and nothing is stored.
- The codes that change are proposed together and approved or rejected together by another person with fresh two-step sign-in. Approval is refused when a newer code was approved in between, a facility has closed, or two units would share one code. Two units may swap codes in one file.
- A code cannot be removed, only replaced. A closed facility keeps its code, so nobody else can use that code until it is replaced.

### What is missing
The same section shows, for each recipient: active facilities without an approved code, codes used by several units (proposals included), and codes of facilities or areas that are closed, suspended, without a valid licence or no longer in the geography.

### Settings (Settings page, two people)
| Setting | Standard | Effect |
|---|---|---|
| Government reports: always need an approved recipient code | no | Yes: the test receiver needs codes too. DHIS2 always does, whatever is chosen |
| Government reports: facilities without a recipient code stop the report | no | No: in a report for an area or the whole organisation, facilities without a code are **left out of the figures** and named, and a reviewer must allow the partial report. Yes: the report is refused |

A report for a facility, area or organisation that itself has no approved code is always refused where codes are needed. If no facility in an area has a code, the area report is refused too. "People registered for immunisation" is counted for the whole organisation, so leaving out a facility does not change it.

A reviewed facility malaria report can be the starting point of a report: see [facility-malaria-report.md](facility-malaria-report.md).

## What happens to a report
1. **Prepare.** Only for a month that is over. The figures are those of that month, for that facility, area or the whole organisation. "People registered for immunisation" is the total up to the end of the month and exists only for the whole organisation.
2. **Checks before approval.** The page shows what must be settled, and records who decided and on what basis:
   - *Zeros:* the person who prepared the report confirms they are true zeros. Missing figures are never zero and block the report.
   - *Small totals:* a reviewer withholds them or sends them with a legal basis. "Small" follows the small-count setting of the organisation (5 unless raised).
   - *Facilities without a recipient code:* left out of the figures and listed, or the report is refused (see the settings above). The partial-report label names how many.
   - *Expected facilities:* if some did not send a complete report, a reviewer may allow a **partial report**. The label is sent with every figure as a comment.
3. **Approve** by someone other than the person who prepared it, then **send**. DHIS2 first checks the report in a trial run that stores nothing. Any problem there stops the sending and is shown. Only then are the figures stored.
4. **Reconcile.** The platform reads back what DHIS2 holds. The report is "accepted" only if every figure is the same.

## What the states mean
| Shown | Meaning | What to do |
|---|---|---|
| Send failed | Nothing was stored | Read the receiver's message. Send again, or prepare a new version (a newer approved mapping can be chosen) |
| Sent, not yet reconciled | DHIS2 answered, perhaps with conflicts | Reconcile |
| No clear answer, reconcile | The answer never came or was unreadable. The figures may or may not be there | Reconcile. If DHIS2 holds none of them, the report can be sent again |
| Reconciliation error | DHIS2 holds something different, or refused part of it | Correct the cause and prepare a new version |

## Limits to know
- DHIS2 gives no receipt number. The reference shown is a fingerprint of what was sent.
- The platform never marks a data set "complete" in DHIS2; the authority's staff do that.
- If an earlier version sent a figure and a later one withholds it, the earlier figure stays in DHIS2 until someone removes it there.
- The platform cannot see what other systems upload to the same data set. Agree with the authority which system is the single source.
- Report comments and the receiver's messages are shown as received, not translated.

## First trial, on the authority's test server
Send one report and check in DHIS2 that the figures, month and organisation unit are right; send one with a wrong data element and see it refused; withdraw the token and see "Send failed"; put it back. Keep the results as evidence for the release gates.

# Facility malaria reports (`/programmes/malaria-facility-reports`)

A cross-cutting tool, not one of the 60 specified modules, so it is not listed in `routes.json`; `apps/web/src/routes.test.ts`
(`CROSS_CUTTING`) checks that it never shadows a contract path. It has its own address because staff of one facility use it, and
the malaria programme page is for people with access to the whole organisation. How it works: [facility-malaria-report.md](../release/facility-malaria-report.md).

| Page | Path | Who |
|---|---|---|
| Prepare, list, figures in the report | `/programmes/malaria-facility-reports` | `programmes.malaria-facility-reports.read`, `.prepare`, `.indicators.propose`, `.indicators.decide` |
| One report: figures, review, print, download | `/programmes/malaria-facility-reports/records/:id` | `.read`; approving or returning needs `.review` |

- Staff with access to one facility see and choose only that facility. Others type the official facility code.
- The period field asks for a month or an ISO week, as the organisation's setting says.
- A figure without a value shows why: "Not collected", "No data received", "Not configured at the source" or "Withheld (small count)". Never a zero.
- The page says whether counts are exact (inside the facility) or rounded (outside).
- A report that is not reviewed says so in words, on screen and on paper. Print and download appear only after the review.
- The person who prepared a report, or proposed a list of figures, sees no decision buttons. The server refuses it as well.

The government reporting page (`/reports/facility`) gained three sections: **Prepare from a facility malaria report**, **Recipient codes
from a file** and **Missing and doubtful recipient codes**. They use the existing `reports.facility.*` permissions.

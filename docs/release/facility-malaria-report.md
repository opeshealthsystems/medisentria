# Facility malaria report

One facility, one finished month or ISO week, with the malaria figures the platform really holds. Test stage: synthetic data only, no deployment, release gates open.

## How it works
1. A malaria officer or facility surveillance officer **prepares** the report. The figures are read from the malaria records at that moment and never change afterwards.
2. **Another person** (malaria officer, clinical reviewer or government reviewer) says the figures are right, or returns the report with a reason. A correction is a new version; earlier versions stay readable. A second version cannot start while one is waiting.
3. A reviewed report can be **printed** or **downloaded** (CSV). Not before.
4. A reviewed **monthly** report can become a **government report** under Government reporting. The recipient's approved mapping must ask for malaria figures, and the facility needs an approved recipient code where the recipient asks for one. From there the ordinary steps apply: checks, approval, sending, reconciliation.

A government report is refused when the report is not reviewed or was replaced, when the mapping asks for a malaria figure the reviewed report does not show, or when the malaria records have changed since the review.

## What the figures are
| Figure | Source |
|---|---|
| Suspected cases; people tested, negative results included; severe cases; cases in pregnancy | **Not collected.** Malaria records begin with a confirmed case. The report says so and never shows a zero |
| Confirmed cases | Cases confirmed now, by the day the illness started, at the facility that first reported them |
| Confirmed cases tested, with a positive test, with treatment recorded, without an outcome, follow-up overdue | Evidence attached to those same cases |
| Deaths recorded; reviewed as due to malaria; awaiting review | Outcome of those cases, and the clinical review |

- "No data received": the facility never sent a malaria record and did not declare the month complete. If it declared the month complete, no cases is a true zero. For weeks there is no such declaration.
- "Not configured at the source": the organisation has no approved malaria case definition.
- Because negative tests are missing, no positivity rate can be worked out.

## Who sees what
Staff with access to one facility see only that facility's reports, with exact counts. Everyone else in the malaria programme sees counts rounded to the small-count setting (5 unless raised), and small ones withheld, as in the national malaria report. The same applies to print and CSV. Government reporting staff see the exact totals of the government report they handle, as before.

## Settings
| Setting | Standard | Where |
|---|---|---|
| Facility malaria report: by week | no (by month) | Settings page, proposed and approved by two people |
| Figures in the report and their order | the standard list of ten | On the page: proposed by a government reviewer, approved by another with fresh two-step sign-in. Applies to reports prepared afterwards |
| Small-count hiding threshold; malaria follow-up due | 5; 28 days | Existing settings |

Only the listed figures can be chosen. A new kind of figure needs new data collection first.

## Limits
- A weekly report cannot become a government report: the sending route works by month.
- The new government report takes the reviewed figures once; a later revision of it reads the records again and is no longer tied to the facility report.

# Dashboards: audit, plan and result (2026-12-23)

The owner reported that the dashboards of the demonstration looked empty, cramped and unfinished, and that the page to choose a demonstration account had no design. The running demonstration was checked with six accounts, every menu page.

| # | Found | Cause | Change |
|---|---|---|---|
| 1 | Everyone landed on a list of links | The start page was a menu | The start page shows the person's own dashboard, the next deadlines, and each area with its own figures |
| 2 | Facility, district and region dashboards used one narrow column | All sources were stacked in one card | Key figures first, twelve months, places side by side, then one panel per source across the page |
| 3 | Half the figures said "No data" | The invented data did not cover them | Invented stock, fridge readings, deaths, civil notices, population, laboratory, outbreaks and five follow-up programmes (`deploy/demo/demo-boards.sql`) |
| 4 | The surveillance overview was 20,000 pixels long | 50 deadlines at a time in tall rows | 10 at a time, "Show more" |
| 5 | Codes, account numbers and American dates | Names were not read | Facility and area names, disease names with their code, day before month |
| 6 | 97 unstyled buttons, most accounts with three menu entries | A test page shown to visitors | 13 invented people with a whole job each, two citizens, the test accounts folded away with a search |
| 7 | 2 to 3 seconds of "Loading" on every page | The permission list asked the database hundreds of questions; pages were sent uncompressed | One question, same answers (tested capability by capability); compression and caching |
| 8 | The yellow line covered "Sign out"; no seal on the sign-in page; the header wrapped | Never designed together | The page keeps room for the line; official seal; at most two roles named in the header |

## Rules kept

- A home card asks for figures only when the person holds that area's report permission, the same one the server checks.
- Missing, withheld and not-permitted figures stay words, never zero. District and region trends are rounded and withheld like the national ones; a facility person sees the exact count of their own facilities only (`GET /api/v1/dashboard/trends`).
- The permission list is for display. Every request is still authorised on its own.
- The invented people and their data exist only in the demonstration. Two-person rules apply to them as to anyone.

An existing demonstration keeps its old data: the new invented data is loaded only into an empty system (`deploy/demo.sh reset`, then `start`).

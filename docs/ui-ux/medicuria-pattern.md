# The Medicuria drawing pattern, and how MEDISENTRIA uses it

Learned 2026-12-21 from `Medicuria-drawings-needed.zip` (22 role drawings, 17 December 2026). The zip and its unpacked copy are kept, outside git, in `docs/ui-ux/reference/medicuria-drawings/` (35 MB: `Medicuria-drawings-needed.zip` and `unpacked/`).

## Executive summary

- The drawings are a **complete working method**, not just pictures: one fixed screen frame, one token file, one status-colour language and a per-role catalogue of menus and screens. Each role gets a "My work" home, then queues, records and reports.
- The owner's rule for this project: **we draw these in the platform's own frontend (React, existing components, lucide icons), never as HTML.** The drawing is the specification of look, layout and wording; its scripts are sample behaviour and are never copied (the pack says so itself).
- The pack is for a **hospital** system (Medicuria). MEDISENTRIA is a **national surveillance** platform. We take the pattern (frame, tokens, components, colour meanings, home layout), not the hospital content, patient-level rows or sample numbers.
- Open decisions for the owner are at the bottom (token adoption, glass seal, patient-level rows, the facility dashboard already drawn in the other style).

## 1. The frame every screen sits in

| Part | What it is | Notes |
|---|---|---|
| Top bar | White, 64px: product logo, facility and role, one search box, state chip, bell with count, user menu | Search is global, not per page |
| Sidebar | Navy `#073656`, 272px, white text; groups introduced by small upper-case labels; selected item solid lighter navy | Menu is per role, in a fixed order, ending with Notifications and Help |
| Content | Warm canvas `#F7F5F0`, cards on white, max 1600px | One h1 per page, page actions top right |
| Phone | Sidebar becomes a drawer; a bottom bar for at most four destinations | Controls grow to 48px |
| Dialog and toast | One dialog pattern with a dimmed backdrop; one toast | Floating menus are the only thing allowed a shadow |

## 2. The home screen ("My work")

Same layout for every role, so people learn it once:

1. **Welcome card** (pale blue): name, role, date.
2. **Three big actions** beside it: the first solid navy ("Consult next patient", "Next approval"), the other two outlined.
3. **Red alert banner** when something critical waits, with one action button.
4. **KPI strip**: four cards, each a coloured dot, a small label and one large number. No pie or ring charts anywhere: short tables with totals, and one bar list at most.
5. **Main list card** ("Waiting for your decision" / "Patient queue"): filter chips with counts, then rows with a status pill and one action button per row.
6. **Right column**: "Needs attention" (items with an Open button), then a small "last 5 days" bar list.

## 3. Screens inside a role

Each role's menu leads to queues, record pages, forms, approvals, history, a printed copy and settings. Pattern for a list screen: heading, page actions, search, sort, filter chips with counts, table with bold navy column headings, status pills, one filled button per list, row menu called "More". Pattern for a record page: header with the key facts, underlined tabs, history of who did what and when (taken from records, never typed), and print preview with a plain on-screen view.

## 4. Tokens (single source: the `*.theme.css` files; they are copies of each other)

| Group | Values |
|---|---|
| Surfaces | canvas `#F7F5F0`, surface `#FFFFFF`, subtle `#F3F5F7`, hover `#F5F7FA` |
| Text | body `#172B4D`, muted `#526174`, navy `#073656` (headings, actions), link `#0B4AA2`, focus ring `#1664D4` |
| Lines | border `#D9E0E7`, control border `#64748B` (3:1) |
| Selected | background `#E8F0FE`, text `#0B4AA2` |
| Type | Inter; page title 1.75rem/2.25rem (1.5rem phone), section 1.25rem, card title 1rem, body 1rem, helper .875rem (nothing smaller) |
| Spacing | 4 8 12 16 24 32 40 48 64 |
| Radius | cards 8px, controls 6px, badges 4px |
| Sizes | control 44px (bedside 48px), badge 24px, table row 48px (clinical 56px), icons 16/20/24/32, stroke 2 |
| Layers | sticky < menu < bar < drawer < modal < toast < tooltip < skip link (no raw z-index) |
| Breakpoints | 360, 600, 768, 1024, 1200, 1440; acceptance widths 375, 768, 1024, 1280, 1440 |
| Shadow | one only: `0 4px 12px rgba(0,0,0,.12)` on floating menus; never on cards, buttons or dialogs |

## 5. What each colour means (the pack's COLOURS.md)

| Colour | Meaning | Text on fill |
|---|---|---|
| Red, solid | Critical: act now | white on `#B42318` |
| Red, outlined | Urgent: before anything routine | `#B42318` on `#FDECEC`; thin even red edge on the row, no thick side strip |
| Amber | Waiting, late, needs attention | `#854D0E` on `#FFF4D6` |
| Green | Finished or in order | `#166534` on `#E8F5EC` |
| Blue | Information, routine, under way | `#174EA6` on `#EAF2FF` |
| Grey | Not live (draft, cancelled, closed) | `#526174` on `#F1F3F5` |
| Navy | Actions, selection, headings | `#073656` |

Rules: one meaning per colour; never colour alone (always the word, ideally an icon); red is never decoration; **the app takes the colour from the stored status value, never by reading the word** (the drawings' `mc-colors` script does the latter and must not be copied). "No critical" and "not urgent" are not red.

## 6. Shared components to build once (then reuse everywhere)

Button (primary, secondary, icon, quiet, danger), card, page heading, list table with row actions, search with chips and sort, status pill, form dialog, settings page, document preview with letterhead, underlined tabs, timeline, bar list, KPI card, alert banner, welcome card, big-action button. Button, tab and card sizes: page actions and screen tabs 44px, row buttons and filter chips 32px, phone 48px. Unselected tab or chip: white with dark text; selected: solid navy; no tinted fills.

## 7. Rules the pack states that we keep

- Copy the **look**, not the scripts. Behaviour is rebuilt as real components with server-side permission checks.
- Settings are not hard-coded; deadlines and thresholds in the drawings are suggestions.
- Names, figures, dates and prices in drawings are samples; real values come from the server. In MEDISENTRIA all data is synthetic.
- "To be built" must never be shown as working. "Preview as" and "Show state" are preview controls, not product.
- Gated modules stay gated.
- English and French, WCAG 2.2 AA, 44px targets, no new component library.

## 8. How this maps to MEDISENTRIA dashboards

| MEDISENTRIA user | Closest drawing | Home "My work" would show |
|---|---|---|
| Facility officer | 19-health-programmes (surveillance officer, clinician), 14, 16 | Signals and notifications waiting, reports due, stock expiring, withheld-small-number figures |
| District / regional officer | 19 (programme lead, surveillance officer), 12-director | Facilities late to report, signals to review, outbreaks open, approvals |
| Clinician | 2-doctor, 19 (clinician) | Cases assigned, results to review, follow-ups |
| National programme officer | 12-director, 19 (programme lead) | National indicators with scope, period, completeness; approvals; alerts |
| Reviewer or approver | 12-director (Approvals) | Second-person approvals queue |
| Administrator | 15-administration-it | Accounts, roles, access reviews, audit |

Menu structure per role, for every drawing, was extracted from the `*.INTEGRATION.md` files; the full per-screen field lists are there.

## 9. Differences we must decide (not assumed)

1. **Token adoption.** Medicuria navy `#073656` / canvas `#F7F5F0` / radius 8-6-4 differ from MEDISENTRIA's `#0B2A4A` / `#F5F7F9` / radius 12-8. Adopting the pattern means changing the shell and tokens app-wide.
2. **Seal watermark and glass cards.** The drawings put the facility seal at 16% behind the home screen with 55%-white "flat glass" cards. This project's UI rules forbid glass effects. Proposed: keep cards solid; the seal appears only in the top bar and on sign-in.
3. **Patient-level rows.** The drawings list named patients by MRN. MEDISENTRIA defaults to aggregate views; named patient detail needs a purpose, a grant and a facility scope. District, regional and national homes stay aggregate.
4. **Fonts and icons.** The pack links Google Fonts and Tabler icons from CDNs. We self-host Inter and use the existing lucide icons (map Tabler names to the lucide icon of the same meaning).
5. **The pack's own project rules** (live sample data, "100% parity", agent counts, `D:\Medicuria\AGENTS.md`) belong to the Medicuria project and do not apply here. In MEDISENTRIA: synthetic data only, existing screens never removed, server decides permissions.
6. **Public pages** use the separate "scientific atlas" direction chosen by the owner. This pattern applies to the signed-in platform only.
7. The earlier frontend-only facility page was dropped; the real facility, district and regional dashboards on main (`/dashboard/*`) are the ones to restyle into this pattern.

## 10. Known gaps in the pack itself

Printing on paper, real phones after the last changes, accessibility over the seal, French proofreading and every form's save step were not proven by its authors. Report totals do not all match their lists. `mobile/`, `patient-list-*.html` and the `.csv` files are not to be built from.

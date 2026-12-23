# Facility, district and regional dashboards — user guide

Three friendly pages next to the national dashboard (`/dashboard`): **`/dashboard/facility`**, **`/dashboard/district`** and **`/dashboard/region`**.
They are cross-cutting presentation pages, not one of the 60 specified modules, so they are not listed in `routes.json`;
`apps/web/src/routes.test.ts` (`CROSS_CUTTING`) checks that they never shadow a contract path. No module codes appear in URLs, menus, breadcrumbs or titles.
Route visibility comes only from server capabilities (`dashboard.facility.read`, `dashboard.district.read`, `dashboard.region.read`); every request is authorised again on the server.

## Who sees what

| Page | Who | Scope | Server check |
|---|---|---|---|
| `/dashboard/facility` | a person holding facility-scoped grants (`facility:<id>`) in the owning modules | exactly the facilities they hold, per source | each source is read through its owning service and authorised by that service's own role and purpose at the person's facility scope; a source the person may not read shows "Not available to you", never zero; a tenant-wide grant is not a facility person (use the national dashboard) |
| `/dashboard/district` | `district_data_officer` / `area_dashboard` | one published district (`area:<district code>`) | `Gate.requireAreas`: only an approved, unexpired, unrevoked grant over exactly that area; another district is refused and audited (`AREA_NOT_GRANTED`) |
| `/dashboard/region` | `regional_data_officer` / `area_dashboard` | one published region (`area:<region code>`) | as above |

The two area roles can only be requested with an `area:<code>` scope that is a unit of the right level (district or region) in the published geography in force, and the usual access-grant rules apply: requested by one person, approved by a different security administrator, time-limited (at most 366 days), revocable.
The hierarchy facility to health area to district to region is read from the published geography (CORE-01 versions) in force today; a facility whose registered area is not in force belongs to no area dashboard.

## Figures

Facility dashboard figures, each with the owning source and its freshness: reports due soon and overdue, follow-ups assigned to you, case signals waiting for classification, notifications waiting for a receipt and overdue, stockouts and stock expired or close to expiry, open data-quality items.
District and regional dashboards show the same figures rolled up (open follow-ups instead of "assigned to you", plus facilities not reporting stock), with the whole area first and then one card per facility (district) or per district (region).

* **Missing is never zero.** A source with no data for those facilities shows "No data" with freshness "No data received". A figure the person may not read shows "Not available to you".
* **Freshness** per source: up to date (data in the last 7 days), stale, or no data received.
* **Small counts.** Roll-ups withhold any count above zero and below 5. When a facility or district count is withheld, the total is withheld too ("Withheld, protects a small count"), so it cannot be worked out by subtraction (`reporting/AreaDisclosure.java`).
* Rows beyond 200 are not listed; the total covers all of them.

## Landing

`/overview` is the start page (`apps/web/src/pages/Overview.tsx`):

1. **Your dashboard**: the widest dashboard the person holds (national, region, district, facility) with its key figures and monthly charts, and a button to each.
2. **Next deadlines**: the five nearest, for people who may read the surveillance overview.
3. **Every area they may open**, with up to three figures from that area's own report (`homeCards.ts`). The figures are asked for only with `<area>.report.read`, and only when the card comes into view.

## Twelve months

`GET /api/v1/dashboard/trends?level=FACILITY|DISTRICT|REGION&area=<code>` returns monthly totals of case signals, notifications and vaccine doses, never a breakdown. A district or region needs the same area grant as its dashboard, and is rounded and withheld like the national trend. A facility person gets the exact counts of the facilities they hold for each source. Refusals are audited.

## Cold chain, mortality, civil registration and immunisation

Each is read through its owner's facility-set method, authorised by the owner's own role and purpose at the person's facility scope (a facility person without that role sees "Not available to you").

* **Cold chain** (open excursions, lots in quarantine or waiting for a decision). Sensors and lots carry only a free-text location, so a location counts for a facility only through a governed link: proposed by one person (cold chain officer), approved by a different person with step-up (reviewer), append-only, never changed in place. Linking to no facility withdraws a link. A location with no approved link, or whose linked locations never reported, is "No data", not zero. An excursion, and the readings that show data is arriving, belong to the location of their lot as linked today (not the sensor's). The link is managed on the cold chain page ("Links to registered facilities").
* **Mortality** (cases with no outcome received, deaths without a coded cause) and **civil registration** (notices not yet registered, notices rejected, deaths without a registered civil notice). Mortality records carry no facility, so a record belongs to the facility of the first case signal still linked to its episode; an episode with no linked signal belongs to no facility. Notices count at the facility that prepared them. No person link and no cause of death is ever shown.
* **Immunisation** (first-dose coverage, last-dose coverage, dropout between them). Counted for the tracer vaccine: the vaccine with the most doses in the approved schedule, doses given in one calendar year, voided doses excluded, doses attributed through a registered facility id. Coverage needs an approved under-five population for the area (the latest of this and the two previous years): a single facility has none, so it shows "No approved denominator", as does any area without one; never zero. Dropout is a ratio of two counts and needs no denominator. A percentage is shown only from counts that are themselves shown (small counts and a total next to a withheld row stay withheld).

## Not covered yet

Doses recorded with a free-text facility reference, mortality records whose episode has no linked case signal, and notices prepared without a facility belong to no facility roll-up. The link between cold-chain locations and facilities has no history view beyond the list of proposals. Immunisation coverage uses a stated under-five proxy because the approved schedule carries no target age group. All release gates remain open.

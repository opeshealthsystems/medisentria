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

`/overview` shows a "Your dashboard" panel with a button to the person's own dashboard page(s) whenever the server reports the matching capability.

## Not covered yet

Cold-chain excursions: the cold chain service is tenant-wide and holds only free-text locations, so no facility-scoped read exists. Mortality, civil registration and immunisation coverage are not rolled up yet.

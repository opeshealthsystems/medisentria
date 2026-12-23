# Citizen app (`/my-health`) and citizen requests (`/community/citizen-requests`)

Two sides of one service. The design, measures, security decisions and gap audit are in `docs/design/citizen-app.md`.

| Side | Address | Who |
|---|---|---|
| The person's own app: vaccines, certificates, family, centres, concerns, messages, area, privacy | `/my-health` and below | a sign-in with the permission `citizen:self` only, linked to one record by a health centre |
| Questions, corrections, centres | `/community/citizen-requests` | `community.citizen-requests.read` (immunisation officer) |
| Health concerns | same page | `community.citizen-requests.concerns` (surveillance and district officers) |
| Health advice, names of diseases and vaccines | same page | the same two rights as official notices; the approver needs a recent two-step sign-in |
| Text messages: sent, waiting, given up | same page | `community.citizen-requests.read` |
| Official notices | same page | `.notices.propose`; another person with `.notices.decide` |
| Code for the phone, children | on the immunisation record | `community.citizen-requests.link` (vaccinator, immunisation officer) |

`/community/citizen-requests` is a cross-cutting tool, not one of the 60 specified modules, so it is not listed in `routes.json`; `apps/web/src/routes.test.ts`
(`CROSS_CUTTING`) checks that it never shadows a contract path. The citizen app has its own frame and is not part of the staff menu.

**Sign-in service.** Citizens need their own accounts, marked by the permission `citizen:self` or by any claim the operator names, and never carrying a staff permission. The staff addresses refuse such a sign-in before looking at roles, the citizen addresses refuse staff, and one that is both is refused on both: `docs/release/citizen-sign-in.md`.

**Health advice.** The app shows only advice that a second person approved. Without it, a disease page shows the name and says that there is no approved advice yet. Specimen advice exists only in the demonstration and says so. Names not yet approved come from a standing list.

**Text messages.** Off unless the operator configures a provider: `docs/release/text-messages.md`.

A concern is a sign to check: no case is created from it. A correction request never changes a record; staff correct the record by the usual rules and then close the request.

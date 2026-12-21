# My approvals (`/my-approvals`): user guide and data map

The maker-checker home: everything awaiting this person's decision across areas, in the Medicuria pattern (look from drawing 12, Approvals). A cross-cutting page with no module code in its address or text.

## Who sees it
The sidebar entry shows when the server grants any of the decide capabilities below. A queue is read only when its own capability is granted; the server still scopes every list and enforces who may decide. The page never decides anything: Review opens the area where the decision is made.

## What each queue reads (existing endpoints only)
| Kind of request | Endpoint | Capability | Waiting when |
|---|---|---|---|
| Case-definition policy | `GET /surveillance/policies` | `surveillance.cases.policies.decide` | state PROPOSED |
| Alert threshold | `GET /surveillance/alerts/thresholds` | `surveillance.alerts.decide` | state PROPOSED |
| Outbreak response protocol | `GET /surveillance/outbreaks/protocols` | `surveillance.outbreaks.protocols.decide` | state PROPOSED |
| Message template | `GET /administration/notifications/templates` | `administration.notifications.decide` | state PROPOSED |
| Workflow | `GET /administration/workflows/definitions` | `administration.workflows.decide` | state PROPOSED |
| Form | `GET /administration/forms/definitions` | `administration.forms.decide` | state PROPOSED |
| Access request | `GET /access/grants` | `team-access.decide` | state REQUESTED |
| Evidence export | `GET /audit/exports` | `audit-trail.export.decide` | state REQUESTED |

## The rule
A person never approves their own request. A request whose stored requester (`proposedBy` or `requestedBy`) is the signed-in person is listed in "Your own requests" with "Someone else decides" and no Review button; it is never counted as waiting for them. The server enforces the same rule; this page only shows it plainly.

## Gaps and limits
- Only the first page of each list is read; the page says so when a list has more.
- A queue that fails to load shows a partial-load notice (or "Not available" when all fail), never 0.

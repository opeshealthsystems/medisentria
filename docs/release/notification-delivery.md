# Sending disease notifications to the health authority

As installed, this system does **not** send disease notifications anywhere. People deliver them by the official channel and record it. This page explains how to switch on real sending, and how a national installation receives notifications from other systems.

No real authority has been connected or tested yet. Switch this on only with a written agreement with the authority, and test first with invented data.

## What the authority must give you

1. A web address (starting with `https://`) that accepts the message described below.
2. An access key (a token), or a client certificate file (`.p12`) with its password, or both.
3. Confirmation that it recognises your facility codes and disease codes, and that it handles a repeated key as the same message.

## Settings

Put these in `deploy/country-profile.env` and restart. A wrong value stops the application with a message naming the setting. Nothing secret belongs in this file: put keys in separate files that only the server can read.

| Setting (all start with `MEDISENTRIA_NOTIFY_`) | Meaning | If not set |
|---|---|---|
| `MODE` | `disabled` or `https` | `disabled` |
| `URL` | The authority's address. Must be `https://` | needed |
| `ORGANISATIONS` | Identifiers of the organisations whose notifications are sent, separated by commas. All share the one address and key | needed |
| `BEARER_FILE` | File holding the access key. It is read at every sending, so a renewed key works without a restart | a key or a certificate is needed |
| `BEARER` | The key itself. For tests; prefer the file | |
| `CLIENT_CERTIFICATE_FILE`, `CLIENT_CERTIFICATE_PASSWORD_FILE` | Your certificate (`.p12`) and a file with its password | |
| `TRUSTED_AUTHORITY_FILE` | Certificate (`.pem`) of the authority's own certificate issuer, if it does not use a public one. Then only that issuer is trusted | public issuers |
| `ALLOW_PRIVATE_NETWORK` | `true` only when the authority is reached over a private government network | `false` |
| `TIMEOUT_SECONDS` | How long to wait for an answer (1 to 30) | 10 |
| `MAX_ATTEMPTS` | Automatic attempts before a person must act (1 to 20) | 8 |
| `FIRST_RETRY_SECONDS` | Wait before the second attempt (1 to 3600). Each later wait is four times longer, at most 6 hours | 60 |
| `HELD_CHECK_MINUTES` | How often to ask again about a message the authority is reviewing (1 to 1440) | 60 |
| `INTERVAL_SECONDS` | How often the automatic sender looks for work (10 to 3600) | 60 |

The files must be readable by the application, which runs as user number 10001 (`chown 10001` and `chmod 400`). Put them in one folder on the server and set `NOTIFY_SECRETS_DIR` in `deploy/.env` to that folder; the application sees it, read-only, as `/run/notify`. For example `MEDISENTRIA_NOTIFY_BEARER_FILE=/run/notify/token`.

### Allow the automatic sender

The automatic sender is treated like a member of staff: it can do nothing until an administrator gives it access. In **Team access**, in each organisation listed above, request access for:

- person: `system:notification-dispatcher`
- role: *Automatic notification sender*
- purpose: disease surveillance, for the whole organisation

A second administrator approves it. Renew it before it expires. Without it, notifications stay queued, one refusal an hour appears in the audit trail, and an officer can still press **Send waiting messages now**.

## What staff see

| On the notification | Meaning | What to do |
|---|---|---|
| Queued to send / Being sent | Waiting for the next attempt | Nothing |
| Not delivered yet, will be tried again | No clear answer. The same message is repeated with the same key, so the authority does not count it twice | Nothing, or deliver by hand if urgent |
| Received, under review at the authority | The authority has it but a person there must decide | Nothing. The system asks again |
| Delivered, receipt received | Done. The receipt is the authority's own | Nothing |
| Refused by the authority | It will not be repeated by itself. The reason is shown | Correct the cause and **Try sending again**, or deliver by hand |
| Not delivered, no more automatic attempts | The attempts are used up | Same |

A notification is complete only with a receipt. An urgent notification can always be delivered by hand: **Record as sent** stops the automatic sending. If an earlier attempt had no clear answer, tell the authority, because it may already have it. The reporting facility must have an official code in the facility register.

"Try sending again" repeats the same stored message. It helps when the problem was on the authority's side or in the settings. If the content itself was wrong, deliver a corrected notification by hand.

## Letting the system prepare and send by itself

As installed, a person prepares every notification and every correction. This can be changed on the **Surveillance cases** page, under **Automatic notifications**. One government reviewer proposes a setting. Another approves it with a fresh two-step sign-in. It applies to that organisation only, from the moment it is approved. Nothing changes for cases that were already classified.

1. **Approve the recipient.** Give the authority's reference and choose how corrections reach it:
   - *Sent by a person* (standard)
   - *Sent by the system*
2. **Choose what happens for a disease** when a case is classified. The disease needs an approved reporting rule and an approved recipient.

| Choice | What happens |
|---|---|
| Nothing (standard) | A person prepares the notification |
| Prepares a draft | The system writes the draft. An officer checks it and sends it |
| Prepares and sends it | The draft also goes into the sending queue. Nobody checks it first, so agree this with the authority |

The latest approved setting counts. **End** switches a setting off at once; someone other than the person who proposed it does this.

What to know:

- The deadline and legal basis come from the reporting rule the case was judged by.
- The draft is marked **Prepared by the system**. The audit trail names `system:notification-preparer`. The officer who sends it is recorded.
- A case has one notification at a time. The database refuses a second one.
- If the case is withdrawn or reclassified before the draft goes out, the draft is withdrawn with the reason and kept. After a reclassification the system prepares a new draft (version 2) with the new classification.
- If the system cannot prepare a draft, the classification still stands. The case appears under **Deadlines** on the surveillance overview as *Notification still to be prepared*, with the reason. Prepare it by hand on the case page.
- If it can prepare but not send (sending is not set up, or the facility may not send), the draft stays for an officer, with the reason.
- Real sending still needs the settings above and the automatic sender's access.

### Corrections

When a case changes after its notification went out, a correction is owed. With *Sent by the system*, it is queued and sent through the same connection, with the same retries, receipt and "no more attempts" state as a notification.

- It is queued only once the authority's receipt for the notification is here, and it names that receipt. So it can never arrive first.
- Corrections of one notification go in order. If an earlier one is under review at the authority, the next one waits. If an earlier one had no clear answer, the later one replaces it and the earlier one is not repeated.
- A notification that a person delivered by hand is corrected by hand too, because the connection never carried it.
- If a case is withdrawn while it is unknown whether the notification arrived, a correction is listed. The system sends it if the receipt still comes. Otherwise tell the authority yourself.
- With *Sent by a person*, an officer can still press **Send correction now** when the system sent the original.

Corrections are shown on the notification, in **Corrections to send**, and under **Deadlines** on the surveillance overview.

## The message (contract version 1.0)

`POST` to the address, `Content-Type: application/json`, with `Authorization: Bearer <key>` when a key is used, and an `Idempotency-Key` header equal to the field in the body. All values are text. There is no name, no patient reference and no contact detail.

```json
{
  "contractVersion": "1.0",
  "idempotencyKey": "0b8c6f0e-6f1c-3b0e-9d53-2f6f3b1f2a11",
  "notificationReference": "5b1f2c1e-0000-4000-8000-000000000001",
  "codeSystem": "ICD-10-WHO",
  "codeVersion": "2019",
  "conditionCode": "A00",
  "facilityOfficialCode": "SYN-F1",
  "eventTime": "2026-12-20T08:00:00Z",
  "classification": "CONFIRMED",
  "deadline": "2026-12-21T08:00:00Z",
  "legalBasis": "Synthetic law, article 1"
}
```

`classification` is `SUSPECTED`, `PROBABLE` or `CONFIRMED`. Times are UTC.

The answer, with HTTP status 200, 201 or 202 and at most 16 KB:

```json
{ "contractVersion": "1.0", "idempotencyKey": "0b8c6f0e-6f1c-3b0e-9d53-2f6f3b1f2a11", "status": "ACCEPTED", "receiptRef": "receipt:123", "reason": null, "receivedAt": "2026-12-20T09:00:00Z" }
```

- `ACCEPTED` needs a `receiptRef`. This alone completes the notification.
- `HELD`: received, a person must review it. The same message sent again returns the current status.
- `REJECTED`: final, with a `reason` in capital letters and underscores.
- HTTP 400, 409, 410, 413, 415 or 422 is a final refusal. Every other status, a redirect, a timeout, or an answer that does not repeat the same key is treated as "not known", and the message is sent again with the same key.

### Corrections (contract version 1.1, our proposal)

Version 1.1 is our own proposal. No authority has agreed to it yet, and each one must do so. Ask the authority whether it accepts this message before you choose *Sent by the system*. If it does not, it should refuse it (HTTP 422), and staff then see the correction as refused. It goes to the same address, with the same key rules and the same answer. The answer may say version `1.0` or `1.1`.

```json
{
  "contractVersion": "1.1",
  "messageType": "CORRECTION",
  "idempotencyKey": "7c0e2b52-3a55-3f0e-8a53-0c9f3b1f2a44",
  "correctionReference": "9d1f2c1e-0000-4000-8000-000000000002",
  "correctionNumber": "1",
  "correctionKind": "RECLASSIFIED",
  "originalIdempotencyKey": "0b8c6f0e-6f1c-3b0e-9d53-2f6f3b1f2a11",
  "originalReceiptRef": "receipt:123",
  "notificationReference": "5b1f2c1e-0000-4000-8000-000000000001",
  "codeSystem": "ICD-10-WHO",
  "codeVersion": "2019",
  "conditionCode": "A00",
  "facilityOfficialCode": "SYN-F1",
  "eventTime": "2026-12-20T08:00:00Z",
  "classification": "PROBABLE"
}
```

`correctionKind` is `RECLASSIFIED` (with the new `classification`) or `WITHDRAWN` (without one: the case no longer counts). `correctionNumber` grows with each correction of the same notification; numbers can be missing, and the highest one received is the current state. The reason staff typed is not sent.

## Receiving notifications (national installation)

Address: `https://<your site>/api/v1/surveillance/notification-intake`, with the same message and answer.

1. Create an identity for the sending system with your sign-in service, for the national organisation, with the `surveillance:write` permission. Its access token expires, so the sending side must renew it and write it to its key file. This system does not fetch new tokens by itself.
2. In **Team access**, give that identity the role *Sending system* with the purpose disease surveillance, for the whole organisation or for one facility only.

A valid message gets a receipt at once. A message with an unknown facility, an unknown disease code, an invalid value or a repeated reference is held and appears under **Received from other systems** on the notifications page, with the reasons. A government reviewer or district officer, never the sender, accepts it (correcting the facility or disease code if needed) or rejects it. The sender gets the decision when it asks again. Invalid values are not stored, and a message with extra fields is refused completely, because extra fields could identify a person.

A disease code is known when the national organisation has an approved reporting rule for it. A facility is known when it is approved in the facility register.

### Corrections received here

The intake also takes corrections (version 1.1) at the same address. It keeps the correction beside the first message and changes neither. The list shows one line for each notification, with what counts now and **Show corrections** for the history. The totals count each notification once, by its corrected classification; a withdrawn one no longer counts.

A repeat of the same correction gets the same receipt. A correction is refused (HTTP 422) with one of these reasons:

| Reason | Meaning |
|---|---|
| `ORIGINAL_UNKNOWN` | `originalReceiptRef` is not our receipt for an accepted notification |
| `ORIGINAL_FROM_ANOTHER_SENDER` | Another system sent that notification |
| `ORIGINAL_DIFFERENT` | The key, reference, codes, facility or event time are not those of the original |
| `CORRECTION_OUT_OF_ORDER` | This number or a higher one was already received. Missing numbers are allowed |
| `INVALID_CORRECTION` | A value is missing or not valid |
| `FACILITY_NOT_ALLOWED_FOR_SENDER` | The sender may no longer speak for this facility |
| `UNSUPPORTED_CONTRACT` | This organisation does not accept the version |

Both versions are accepted as installed. In **Policy settings**, each version can be switched off (1 = yes, 0 = no), with approval by a second person. A message received before that still gets its answer when it is repeated.

## Limits

- One authority address per installation.
- A correction is sent by the system only where that was approved for the recipient (see *Corrections*). Otherwise tell the authority yourself.
- Version 1.1 works between two installations of this system. Any other recipient must first agree to it.
- Receiving a notification does not open a case, because the message identifies no person.

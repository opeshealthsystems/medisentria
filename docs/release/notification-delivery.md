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

## Receiving notifications (national installation)

Address: `https://<your site>/api/v1/surveillance/notification-intake`, with the same message and answer.

1. Create an identity for the sending system with your sign-in service, for the national organisation, with the `surveillance:write` permission. Its access token expires, so the sending side must renew it and write it to its key file. This system does not fetch new tokens by itself.
2. In **Team access**, give that identity the role *Sending system* with the purpose disease surveillance, for the whole organisation or for one facility only.

A valid message gets a receipt at once. A message with an unknown facility, an unknown disease code, an invalid value or a repeated reference is held and appears under **Received from other systems** on the notifications page, with the reasons. A government reviewer or district officer, never the sender, accepts it (correcting the facility or disease code if needed) or rejects it. The sender gets the decision when it asks again. Invalid values are not stored, and a message with extra fields is refused completely, because extra fields could identify a person.

A disease code is known when the national organisation has an approved reporting rule for it. A facility is known when it is approved in the facility register.

## Limits

- One authority address per installation.
- Withdrawing a case after delivery is not sent to the authority. Tell it yourself.
- Receiving a notification does not open a case, because the message identifies no person.

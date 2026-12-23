# Text messages to citizens

As installed, this system sends **no** text messages and the citizen app says so. This page explains how to switch them on with any provider that accepts one HTTPS request for one message. No real provider has been connected or tested; the tests use an invented one on the same machine. The demonstration keeps text messages off.

## What a citizen gets

1. In the app, under **Me, Reminders, Text messages**, the person types a mobile number and receives a code of 6 digits. It works for 10 minutes, five wrong tries lock it, and at most three codes a day are sent per person and per number.
2. After the code is typed, reminders start. **Turn off** in the same place stops them at once, also for messages that were still waiting.
3. A message says only: "You have a reminder in the MEDISENTRIA app." or "Vous avez un rappel dans l'application MEDISENTRIA." It never contains a name, an illness, a vaccine or a date. The language is the one the app had when the person turned messages on.

Each dose is announced once per due date. Doses of a family that come up together share one message. A person who switched off "When a vaccine is due" gets none.

## Settings of the operator

Put them in the country profile file (`/etc/medisentria/country-profile.env`, or `deploy/country-profile.env`) and run `install` again or restart. A wrong or missing value stops the application with a message naming the setting. All names start with `MEDISENTRIA_SMS_`.

| Setting | Meaning | If not set |
|---|---|---|
| `MODE` | `off` or `https` | `off` |
| `ORGANISATIONS` | Identifiers of the organisations that send, separated by commas | needed |
| `URL` | The provider's address, `https://` only. Redirects are refused | needed |
| `METHOD` | `POST` or `PUT`. Not `GET`: numbers in an address end up in logs | `POST` |
| `HEADER_NAME`, `HEADER_SECRET_FILE` | The header that carries your key, and a file with its whole value, for example `Bearer abc`. Read at every sending | needed |
| `BODY_FORMAT` | `json` or `form` | `json` |
| `BODY` | The request, with `{number}` (+237670000001) or `{digits}` (237670000001), and `{text}`. Optional: `{id}` (the same when a message is repeated) and `{sender}` | needed |
| `SENDER` | The sender name agreed with the provider. Needs `{sender}` in the body | none |
| `SUCCESS_STATUS` | Answers that mean accepted | `200,201,202` |
| `MESSAGE_ID_POINTER` | Where the provider's own message number is in its JSON answer, for example `/messages/0/id`. When set, an answer without it counts as refused | not kept |
| `NUMBER_PREFIXES` | Country codes that may be used, for example `+237`. The first is offered in the app | needed |
| `ALLOW_PRIVATE_NETWORK` | `true` only when the provider is reached over a private network | `false` |
| `TIMEOUT_SECONDS` | 1 to 30 | 10 |
| `MAX_ATTEMPTS` | 1 to 10 | 5 |
| `FIRST_RETRY_SECONDS` | 1 to 3600. Each later wait is four times longer, at most 6 hours | 60 |
| `INTERVAL_SECONDS` | How often waiting messages are sent, 10 to 3600 | 300 |

Example (invented):

```
MEDISENTRIA_SMS_MODE=https
MEDISENTRIA_SMS_ORGANISATIONS=11111111-1111-4111-8111-111111111111
MEDISENTRIA_SMS_URL=https://sms.example.org/v1/messages
MEDISENTRIA_SMS_HEADER_NAME=Authorization
MEDISENTRIA_SMS_HEADER_SECRET_FILE=/run/notify/sms-key
MEDISENTRIA_SMS_BODY={"to":"{number}","from":"{sender}","text":"{text}","reference":"{id}"}
MEDISENTRIA_SMS_SENDER=HEALTH
MEDISENTRIA_SMS_MESSAGE_ID_POINTER=/id
MEDISENTRIA_SMS_NUMBER_PREFIXES=+237
```

The key file goes in the folder `NOTIFY_SECRETS_DIR`, readable by user number 10001, as in [notification-delivery.md](notification-delivery.md).

## Settings in the application

Under **Policy settings**, one person proposes and another approves: days before a dose is due (standard 3, 0 to 30), most reminders per person in a week (2, 1 to 7), no message from (20 h, 17 to 23) and before (8 h, 6 to 12), in the country's time. Codes a person asks for are sent at any hour.

## When something goes wrong

A message without a clear answer is repeated with the same `{id}`, then given up. **Citizen requests** shows how many were sent and wait, and those given up with the reason and **Try again**; no number or name is shown there. To stop all sending at once, set `MODE=off`, or suspend the account `system:reminder-sender` in the application.

## Before switching on

- A written agreement with the provider: where numbers are kept, for how long, and that a repeated `{id}` is not sent twice. Without that, an unclear answer can lead to a second, identical message.
- The data protection officer agrees. Numbers are personal data; like every record here they are kept in the history after a person turns messages off, and are visible in the database, never on a staff page.
- The message itself tells whoever holds the telephone that its owner uses this app.

# Demonstration installation

One command puts the real application online with invented data, so people can see and use it before the production requirements (real sign-in service, legal approvals, official health rules) are met. **It is not a production installation and closes no release gate.**

| | Demonstration | Production ([deployment-package.md](deployment-package.md)) |
|---|---|---|
| Data | Invented: four facilities, twelve months of cases, tests, notifications and vaccine doses | Real |
| Sign-in | A test page: choose any invented user, no password | Your sign-in service with two-step verification |
| Who can open it | Anyone holding the secret access link | Named, approved staff |
| Warning | On every page, in English and French | None |
| Backups | None | Encrypted every day, with a weekly restore drill |

## What the server needs

- Linux with Docker (with Compose) and Git; 4 GB of memory and 20 GB of disk are a sensible start, not a measured minimum
- a web address pointing at the server, with ports 80 and 443 open
- an e-mail address for the free automatic certificate, or your own certificate. With neither, the demonstration makes its own and browsers show a warning

## Commands

```
CERT_EMAIL=you@example.org deploy/demo.sh start https://demo.example.org
deploy/demo.sh link      # shows the access link again
deploy/demo.sh renew     # asks for the certificate again (otherwise automatic, twice a day)
deploy/demo.sh stop      # keeps the data
deploy/demo.sh reset     # deletes the demonstration completely
```

`CERT_EMAIL` obtains a certificate from Let's Encrypt and renews it by itself; run as root so that renewal can be scheduled. Giving the address accepts their terms. To use your own certificate, set `CERT_DIR` instead: a folder with `fullchain.pem` and `privkey.pem`, readable by Docker. The first start builds the application and takes longer. Passwords and the access key are generated on the server in `deploy/demo-data/`, which is never committed. To replace a leaked link, use `reset` and start again.

To pull a newer version: update the code, delete `build/deploy` and `apps/web/dist`, then run `start` again.

Test vaccination certificates: [vaccination-certificates.md](vaccination-certificates.md) explains how to show them.

## Rules

- Never enter details of a real person, even your own.
- Share the link only with people you invite: whoever has it can sign in as any invented user, including administrators.
- Use a server that holds nothing else of value.
- The health rules, regions and vaccine schedule in it are invented. Do not use its figures for any decision.

## How it is checked

`deploy/demo-verify.sh` runs in CI on every change to the application or the package. It boots the demonstration and checks that every address is closed without the link, that sign-in works and returns only to the demonstration, that the dashboard shows the invented figures, that unsigned callers are refused, and that a restart keeps the data, and that a test vaccination certificate can be issued, checked and cancelled.

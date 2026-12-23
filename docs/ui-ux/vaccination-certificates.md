# Vaccination certificates (`/programmes/vaccination-certificates`)

A cross-cutting tool, not one of the 60 specified modules, so it is not listed in `routes.json`; `apps/web/src/routes.test.ts`
(`CROSS_CUTTING`) checks that it never shadows a contract path. The design of the certificate itself, every measure and every
protection is in `docs/design/vaccination-certificates.md`.

| Page | Path | Who |
|---|---|---|
| Certificates issued, certificate rules | `/programmes/vaccination-certificates` | `programmes.vaccination-certificates.read`, `.rules.propose`, `.rules.decide` |
| One certificate: full page, phone, print, cancel | `/programmes/vaccination-certificates/records/:id` | `.read`; cancelling needs `.issue` |
| Issue for a recorded dose | on the person's immunisation record | `.issue`; never the person who recorded the dose |
| Vaccines and certificate designs | `/certificates` | everyone; specimens only, reads nothing from the server |
| Check a certificate | `/verify` | everyone |

`/verify` accepts the camera, a picture and a typed number. A scanned certificate is read and checked in the browser and is not
sent anywhere. A typed number is sent, and only its state comes back: never the holder. The small second code opens
`/verify#n=NUMBER`; the part after `#` is not sent with the page address. The list of keys and cancelled certificates is kept
in the browser, its time is always shown, and a warning appears when it is more than one day old.

The server decides every permission. Every certificate in this stage carries "TEST CERTIFICATE. NOT VALID FOR TRAVEL".

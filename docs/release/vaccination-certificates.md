# Vaccination certificates

**Certificates are tests, not valid for travel, unless the live stage is switched on.** The words are on every test certificate, and its code carries a country code that no country has, so another system cannot accept it by mistake.

## What works now

| Step | Who | Protection |
|---|---|---|
| Propose how long a vaccination counts | reviewer | nothing is built in; the rule states its legal basis |
| Approve the rule | another reviewer | never the same person |
| Issue for a recorded dose | immunisation officer | never the person who recorded the dose; needs a batch and an open, licensed facility |
| Check | anyone, at `/verify` on the address of the platform | signature, list of cancelled certificates, dates |
| Cancel | immunisation officer | every check then says "Cancelled" |

The code follows WHO's format for digital certificates (HCERT 1.1.1) and the fields of its digital yellow fever card (SMART ICVP 0.3.0). The design is in `docs/design/vaccination-certificates.md`.

## Settings

Put them in `country-profile.env`, the file the application reads. An unusable value stops start-up.

| Setting | Default | Effect |
|---|---|---|
| `APP_CERTIFICATES_TENANT_ID` | none | The organisation that issues. This and the two key files go together; without them certificates are off |
| `APP_CERTIFICATES_SIGNING_KEY_FILE` | none | P-256 private key, PKCS#8 PEM, readable only by user 10001 |
| `APP_CERTIFICATES_PUBLIC_KEY_FILE` | none | Its public key, PEM |
| `APP_CERTIFICATES_EARLIER_PUBLIC_KEY_FILES` | none | Public keys used before, separated by commas. Their certificates still pass the check |
| `APP_CERTIFICATES_SIGNATURE_YEARS` | `2` | How long a signature lasts, 1 to 10 years. The vaccination itself may count for longer |
| `APP_CERTIFICATES_STAGE` | `test` | `test` or `live` |
| `APP_CERTIFICATES_ISSUER_NAME_EN` | none | Issuer's name in English, at most 80 characters. Shown on live certificates only |
| `APP_CERTIFICATES_ISSUER_NAME_FR` | none | The same in French |
| `APP_CERTIFICATES_ISSUER_COUNTRY` | none | Two-letter ISO 3166 code, for example `CM`. Signed into live certificates only; a test always carries `XX` |
| `APP_CERTIFICATES_ISSUER_APPROVAL_REF` | none | Reference of the issuer's written approval. Kept with each live certificate, not shown to the public |
| `APP_CERTIFICATES_LIVE_CONFIRMATION` | none | The operator's confirmation, see below |

Key files go in the folder named by `SIGNING_KEYS_DIR` in `deploy/.env` (default `deploy/signing-keys`), which the application sees as `/run/signing`. **Replacing the key makes every certificate already issued fail the check, unless its public key is added to the earlier keys. If the private key is lost, no new certificate can be signed with it.** If a key was stolen, do not list it as an earlier key.

The demonstration makes its own key in `deploy/demo-data/certificates` and keeps it.

## The live stage

The application starts with `APP_CERTIFICATES_STAGE=live` only when all of this is true:

- the organisation, both key files, both issuer names, the country and the approval reference are set
- `APP_CERTIFICATES_LIVE_CONFIRMATION` is exactly `ISSUE REAL VACCINATION CERTIFICATES`
- the key has never signed a test certificate in this database. A live key cannot go back to signing tests either
- it is not a demonstration: `APP_DEMONSTRATION` is not set (the demonstration package sets it) and the invented sign-in is not in use

The software checks that an approval reference is written, not that the approval exists.

| | Test | Live |
|---|---|---|
| Page, phone, print | "Test certificate: not valid for travel" | Name of the issuer |
| Tiny ring of the seal | "TEST NOT VALID FOR TRAVEL" | "CERTIFICATE OF VACCINATION" |
| Check | Says it is a test | Names the issuer and its country |
| Country in the signed code | `XX` | The issuer's country |

Each certificate keeps the stage and issuer it was issued with. The checking page reads the stage from the signed code, not from the server. A code that claims to be live but was signed with a key for tests is refused as not genuine. A test certificate does not prevent a live one for the same dose.

To move from test to live, use a new key and list the public key of the tests as an earlier key: the old tests then still check, as tests.

## Trying it in the demonstration

1. Sign in as "Synthetic immunisation programme officer", open Immunisation and search for the invented family name "Exemple".
2. Issue a certificate for the yellow fever dose, then open it: full page, phone view, print.
3. Open "Check a certificate" at the bottom of a public page and scan it. A phone must have opened the demonstration link once, because the whole demonstration is closed to others.
4. Cancel it and check it again.
5. Citizen app: open `/my-health`, sign in as "Invented citizen: Amina". To show the code, give one to Paul Exemple on his immunisation record, then sign in as "Invented citizen: Paul".

## Before real certificates

The settings do not replace these steps outside the platform.

- [ ] The Ministry of Health is the issuer and approves the design, the rules and the wording in writing
- [ ] The Ministry's keys are kept in secure hardware, with a plan for replacing them. This version reads the key from a file only
- [ ] The country is confirmed as a member of WHO's certification network, so that other countries can check the certificates. **Not verified here**
- [ ] The Ministry's public key is delivered to that network. The platform does not do this
- [ ] WHO confirms where the vaccination fields belong inside its code format. Test and live certificates both use the place left free for development, because no official number was confirmed. **Until this is settled, live certificates can be checked on this platform's own page, not in other countries' systems**
- [ ] Privacy review of the names and identity document numbers on certificates
- [ ] A security printer for UV and hologram paper, if wanted

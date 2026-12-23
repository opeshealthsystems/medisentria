# Vaccination certificates: test stage

**Certificates issued now are tests and are not valid for travel.** The words are on every certificate, and the code itself is marked as development data with a country code that no country has, so another system cannot accept it by mistake.

## What works now

| Step | Who | Protection |
|---|---|---|
| Propose how long a vaccination counts | reviewer | nothing is built in; the rule states its legal basis |
| Approve the rule | another reviewer | never the same person |
| Issue for a recorded dose | immunisation officer | never the person who recorded the dose; needs a batch and an open, licensed facility |
| Check | anyone, at `/verify` on the address of the platform | signature, list of cancelled certificates, dates |
| Cancel | immunisation officer | every check then says "Cancelled" |

The code follows WHO's format for digital certificates (HCERT 1.1.1) and the fields of its digital yellow fever card (SMART ICVP 0.3.0). The design is in `docs/design/vaccination-certificates.md`.

## Switching it on

Off until all three are set. An unusable value stops start-up.

```
APP_CERTIFICATES_TENANT_ID=            # the organisation that issues
APP_CERTIFICATES_SIGNING_KEY_FILE=     # P-256 private key, PKCS#8 PEM, readable only by user 10001
APP_CERTIFICATES_PUBLIC_KEY_FILE=      # its public key, PEM
```

The demonstration makes its own key in `deploy/demo-data/certificates` and keeps it. **Losing or replacing the key makes every certificate already issued fail the full check.**

## Trying it in the demonstration

1. Sign in as "Synthetic immunisation programme officer", open Immunisation and search for the invented family name "Exemple".
2. Issue a certificate for the yellow fever dose, then open it: full page, phone view, print.
3. Open "Check a certificate" at the bottom of a public page and scan it. A phone must have opened the demonstration link once, because the whole demonstration is closed to others.
4. Cancel it and check it again.
5. Citizen app: open `/my-health`, sign in as "Invented citizen: Amina". To show the code, give one to Paul Exemple on his immunisation record, then sign in as "Invented citizen: Paul".

## Before real certificates

- [ ] The Ministry of Health is the issuer and approves the design, the rules and the wording
- [ ] The Ministry's keys are kept in secure hardware, with a plan for replacing them
- [ ] The country is confirmed as a member of WHO's certification network, so that other countries can check the certificates. Not verified here
- [ ] Privacy review of the names and identity document numbers on certificates
- [ ] A security printer for UV and hologram paper, if wanted
- [ ] The test marks are removed by a reviewed change, not by a setting

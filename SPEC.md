# SPEC: citizen app and vaccination certificates (demonstration stage)

## §G Goal
Citizen sees own and children's vaccines on any phone, shows a signed certificate, anyone can check it on the platform's own address. Invented people, test signature.

## §C Constraints
- C1 WHO SMART ICVP 0.3.0 fields (`n dob s ntl nid ndt gn v[vp dt cn is bo vls vle]`) inside HCERT 1.1.1: CBOR, COSE ES256, zlib, base45, prefix `HC1:`.
- C2 test stage only: hcert sub-claim is negative (WHO "development" range), issuer `XX`, "Not valid for travel" on every view and print.
- C3 WHO list holds yellow fever and polio only; other vaccines get a national certificate, never called international.
- C4 web app, nothing to install; own mobile shell with bottom tabs; EN and FR; text >= 14px; no glow, no gradient text; WCAG AA.
- C5 no real person, no deployment, release gates stay OPEN. New tables append-only with row security.
- C7 certificate shows every WHO field (name, birth date, sex, nationality, identity document, guardian, vaccine, manufacturer, batch, date, clinician, institution, valid from and until) plus certificate number, issue date, holder signature line and seal; two layouts: A4 desktop/print and phone
- C8 fine-line layers: DNA strand, heartbeat, rosette per vaccine, woven border, tiny text, seal with the official emblem; no red cross (protected emblem), no WHO or state emblem without permission
- C9 eight designs at the start: yellow fever, polio, COVID-19, meningitis, cholera, measles, Ebola, mpox; each has a line drawing of its germ (cholera and meningococcus are bacteria, not viruses); a further disease is added as approved data
- C6 domain comes from configuration: `medisentria.com` live, `demo.medisentria.com` demonstration.

## §I Interfaces
- I.public pages `/certificates` (all vaccines, designs, ways to check), `/verify`
- I.trust `GET /api/v1/public/certificate-trust` -> public keys, cancelled digests, institution names; no personal data
- I.citizen pages `/my-health` + `/vaccines` `/certificates/:id` `/family` `/centres` `/area` `/reports` `/reports/new` `/messages` `/messages/:id` `/me` `/me/access` `/me/correction` `/me/reminders` `/activate`
- I.api `/api/v1/my-health/**` (role `citizen`, purpose `own_record`)
- I.staff immunisation record: issue, cancel, give activation code; workspace: certificate rules; inbox: messages, concerns, corrections
- I.keys `app.certificates.signing-key-file`, `app.certificates.public-key-file`; absent -> issuing off

## §V Invariants
- V1 a certificate needs an un-withdrawn dose with a batch, an approved rule, and an issuer other than the person who recorded the dose
- V2 withdrawing the dose or cancelling the certificate makes every check say "Cancelled" once the list is refreshed
- V3 one changed character, an unknown key or a missing signature -> "Not genuine"
- V4 yellow fever counts from 10 days after the dose, for life; the rule is approved data, never code
- V5 a citizen reads only own person and children linked by a health centre; anything else reads as not found
- V6 checking happens in the checker's browser; the certificate is never sent to the server (link carries it after `#`)
- V7 test certificates always say so, on screen, on paper and in the check result
- V8 a check with an old cancellation list says how old it is
- V9 QR with the logo inside still scans: proven by decoding the rendered picture
- V10 a citizen report is a concern, never a case, until an officer decides
- V11 messages are not for emergencies and say so; staff answer under the institution's name
- V12 trends for citizens use the same rounding and hiding as every public figure

## §T Tasks
id|status|task|cites
T1|x|designs of every page and certificate, for approval|C4,V7,V9
T2|x|signing and encoding, checked against fixed examples|C1,C2,V3
T3|x|rules, issue, cancel, trust list|V1,V2,V4,I.trust,I.keys
T4|x|`/verify` and `/certificates`, scanning, picture upload, typed code|V3,V6,V7,V8,V9,I.public
T5|x|certificate card, wallet view, print and PDF|V7,V9,C3
T6|x|citizen account, activation code, family links|V5,I.api
T7|x|citizen home, vaccines, family, centres, area, me|V5,V12,I.citizen
T8|x|concerns, corrections, messages, with the staff inbox|V10,V11,I.staff
T9|x|demonstration data, whole-system journey, accessibility and phone checks|C5,V1,V2,V5

## §B Bugs
id|date|cause|fix

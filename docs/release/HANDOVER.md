# Handover

Written 23 December 2026 for the owner. Plain answer first: **the demonstration can be put online with invented data. The production package can be installed, but must not receive real patients' information yet.** All eight national release gates are **OPEN**; software work alone cannot close any of them. Nothing here is legal advice, and nothing here records an acceptance.

## What exists

| Part | What it is | Where |
|---|---|---|
| Application | Health surveillance platform: web pages in English and French, and a server that checks every request for role, purpose and place, and records it | `apps/web`, `src` |
| Database | PostgreSQL; organisations are separated inside the database itself | `src/main/resources/db/migration` |
| Demonstration | One command, invented data, test sign-in | `deploy/demo.sh`, [demonstration.md](demonstration.md) |
| Production package | Application, database, sign-in service with compulsory second factor, HTTPS certificate, encrypted backups, restore drill, outside audit copy, update and return | `deploy/install.sh`, [deployment-package.md](deployment-package.md) |
| Account tool | Adds, disables and resets the people who may sign in | `deploy/accounts.sh` |
| Guides | How to install and run | [DEPLOYMENT-GUIDE.md](DEPLOYMENT-GUIDE.md) |
| Requirements and decisions | The specification, its reading order, and what was merged when | `docs/specifications/v3.14.0`, `docs/engineering/audit-tracker.md` |

## How it is built and tested

- Every change goes through automatic checks on GitHub before it joins the main version: server tests against a real database, browser tests, a complete run with sign-in, and three installations from nothing (package, demonstration, production with sign-in service). The list is in `.github/workflows`.
- The production check signs in with a password and a telephone code through the real sign-in pages, confirms that a person without a code cannot enter, that sensitive actions need a fresh sign-in, that administration pages are closed, and that a failing update returns to the old version.
- **What this does not prove:** use on your real server, behaviour under many users, resistance to a professional attacker, correctness of any health rule, or legal fitness. All test data is invented.
- Requirement-by-requirement status: `docs/specifications/v3.14.0/traceability.csv` and `docs/engineering/`. No module has formal acceptance.

## What the owner must hold

Keep these in the owner's name, not in a technician's or developer's. At least two trusted people should be able to reach each one.

| Item | Why it matters |
|---|---|
| Domain medisentria.com at the registrar | Whoever controls it controls the site |
| Accounts at Contabo and, later, the Cameroon provider | Can stop or erase the servers |
| GitHub organisation or account that holds the code | The product itself |
| Sealed copy of `/etc/medisentria` from the production server | Contains the backup passphrase and all passwords. **Lost means backups cannot be opened** |
| E-mail address given for the certificate | Receives notices |
| List of people with server access, operator and witness record, signed decision of the installation | Evidence for auditors |
| Demonstration access link | Anyone with it enters the demonstration |

No password is written in the code or in these documents. If one ever appears in an e-mail or a chat, treat it as leaked and replace it.

## What is still open, and who must supply it

| Needed | From whom | Until then |
|---|---|---|
| Official disease definitions, notification deadlines, vaccine schedule, reporting calendar | Health authority | Everything in the system is invented; the application accepts the official versions as approved entries |
| Address, format and credentials for sending notifications, and written agreement | Health authority | Sending is built and switched **off** ([notification-delivery.md](notification-delivery.md)); it has only been tested against a stand-in. Staff deliver by hand and record it |
| DHIS2 address, test account, data element list, agreement | Ministry's DHIS2 team | The connection is built and switched **off** ([government-reporting-connection.md](government-reporting-connection.md)); no live exchange |
| Written mandate to run the platform and to receive data from facilities | Ministry of Public Health | No legal basis can be assumed |
| Data protection registration or authorisation, officer named, impact assessment | Owner, data protection officer, Cameroonian counsel, authority | See the draft below |
| Independent security test | Outside security company | See the scope below |
| Hosting in Cameroon, second site, contract | Hosting provider | Contabo for invented data only |
| E-mail or SMS sending service | Owner | Accounts and passwords are handed over in person |
| Alerts to a person's telephone when the server has a problem; 24-hour duty rota | Hosting provider or operator | Somebody runs `status` every day |
| Review of all French wording by a native speaker with health experience | Owner | Not reviewed |
| Load test with expected numbers of users | Hosting provider, developer | Server sizes are only a starting point |
| Access to the partner system (OHN) through its secured interface | Partner | Not connected |

## The eight release gates

Evidence so far and what is missing: [gate-evidence.md](gate-evidence.md). Only the named outside owner can supply the closing evidence.

| Gate | Subject | Status |
|---|---|---|
| REL-01 | Architecture and source evidence | OPEN |
| REL-02 | Clinical and public health governance | OPEN |
| REL-03 | Finance and coverage governance | OPEN |
| REL-04 | Privacy and legal | OPEN |
| REL-05 | Security | OPEN |
| REL-06 | Interoperability | OPEN |
| REL-07 | Reliability | OPEN |
| REL-08 | Implementation completeness | OPEN |

## Draft checklist for the data protection officer

A working list to start the conversation, prepared without legal review. The country profile names Law No. 2024/017 as the applicable Cameroonian law; **counsel must confirm which law, authority, forms and deadlines apply.**

- [ ] Data controller named in writing; each other organisation's role (controller, joint controller, processor) agreed
- [ ] Officer appointed, contact published (the account page shows it once entered in the country profile)
- [ ] Declaration or authorisation from the data protection authority obtained before the first real record
- [ ] Legal basis written for each use: disease notification, programme follow-up, vaccination, statistics, research
- [ ] Register of processing: which data, whose, why, who sees it, how long
- [ ] Notice to patients in English, French and, where needed, local languages, available at facilities
- [ ] Contracts with the hosting provider and anyone with server access; confidentiality undertakings signed
- [ ] Any storage or access outside the country identified and authorised, backups included
- [ ] Retention periods decided. The audit trail and most records are never erased by design: counsel must agree how this fits with erasure requests
- [ ] Procedure for access, correction and objection requests, with a named person and a time limit
- [ ] Procedure for a leak: who decides, whom to inform, within what time
- [ ] Staff trained; access reviewed at fixed intervals

### Draft outline for the impact assessment

1. **Description:** purposes, categories of people, sensitive data (HIV, tuberculosis, maternal and child health), volumes, data flow from facility to national level.
2. **Need and proportion:** why each item is collected; whether a less identifying one would do.
3. **Risks to people**, each with likelihood, severity, existing measure, remaining risk and owner:

| Risk | Measures already in the software | Still to decide or do |
|---|---|---|
| Staff look at records without reason | Role, purpose and place checked for each request; every access and refusal recorded | Regular review of the audit trail by a named person |
| One organisation sees another's data | Separation enforced inside the database | Independent test |
| Stolen password | Compulsory code; fresh sign-in for sensitive actions; slowing after wrong tries | Training; quick reporting of lost telephones |
| Small numbers reveal a person | Small counts withheld in statistics | Health authority confirms the threshold |
| Server or backup stolen | Backups encrypted; private network inside the server | Disk encryption and physical security from the hosting provider |
| Database administrator alters history | Linked audit entries and outside copy | Copy stored where that administrator cannot write |
| Wrong health rule harms care | Rules versioned, approved by a second person | Clinical approval |
| Loss of service | Daily backup, weekly restore test | Second site, paper fallback |

4. **Consultation:** health workers, patient representatives, authority. 5. **Decision, signature, date of next review.**

## Proposed scope for an independent security test

- **By** a company that had no part in building the software, under a signed permission naming dates and addresses, on a separate copy with invented data. Never on real records.
- **Include:** crossing from one organisation, facility or area to another; gaining a higher role; approving one's own request; the sign-in pages, second factor, repeat sign-in, expired and altered access tokens; the public web pages and every programming interface address; file imports and exports; the partner interface; suspension of an organisation; leakage through small counts, error messages and logs; server settings, container separation, open ports, backup files; accuracy of the audit trail under attack; review of outside components for known weaknesses.
- **Give the testers:** two organisations with several roles in each, this documentation, and read access to the code.
- **Exclude** unless agreed in writing: overload attacks, tricking staff, the hosting provider's own systems.
- **Receive:** ranked findings with steps to reproduce, a retest after correction, and a letter stating what was and was not tested. Also have the repository's closed "national SaaS" branches reviewed ([known-risks.md](known-risks.md)).

## Next steps, in order

1. Put the demonstration on Contabo and use it with the Ministry and health authority.
2. Appoint the data protection officer and counsel; start the declaration and impact assessment.
3. Obtain the mandate, official health rules and schedule.
4. Contract hosting in Cameroon; install production there with invented data; rehearse a restore on a second server.
5. Independent security test and correction; French review; load test.
6. Gate owners decide in writing. Only then real information, starting with a small pilot.

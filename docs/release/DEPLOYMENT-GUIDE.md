# Deployment guide

For the owner (part 1) and the technician who types the commands (parts 2 to 7). Nothing in this guide approves use with real patients: all eight national release gates are open ([HANDOVER.md](HANDOVER.md)).

## 1. Choose: demonstration or production

| | Demonstration | Production |
|---|---|---|
| Purpose | Show the real application to people | Work with real information |
| Address | demo.medisentria.com | medisentria.com |
| Server | Contabo, now | A server in Cameroon, later |
| Information in it | **Invented only. Never a real person, not even yourself** | Real, once the owner has the approvals in the handover |
| Sign-in | Pick an invented user; no password | Personal account, password and a code from the telephone |
| Who gets in | Anyone holding the secret link | Named people with approved access |
| Backups | None | Encrypted every day, tested every week |
| Guide | Part 2 | Parts 3 to 7 |

Do not install production on Contabo "for now" and move later with real data. Do not put the demonstration on the production server.

**What the owner needs before calling a technician**

- Control of the domain medisentria.com at the company where it was bought (to add one DNS line).
- A server with Ubuntu 24.04 and nothing else on it. As a starting point, not a measured minimum: demonstration 4 processor cores, 8 GB memory, 80 GB disk; production 8 cores, 16 GB memory, 200 GB fast disk plus a **separate** disk or remote folder for backups. Nobody has yet measured the load of real use; expect to adjust.
- For production: the decisions listed in part 3.

**DNS.** In the domain's DNS settings add one line of type `A`: name `demo` (demonstration) or `@` (production), value the server's numeric address. Wait until `ping demo.medisentria.com` shows that address; this can take some hours. If you add an `AAAA` line (IPv6), it must also lead to this server.

**Network.** Ports 80 and 443 must be open to everyone, port 22 only to the technician's own address if possible. Nothing else needs to be open. Port 80 stays open: it is needed to renew the certificate. If the provider has a firewall page, set it there: Docker bypasses the simple firewall (`ufw`) inside Ubuntu.

## 2. Demonstration, step by step

Connect with `ssh root@SERVER-ADDRESS`, then:

```
apt-get update && apt-get -y upgrade
apt-get install -y git openssl curl docker.io docker-compose-v2 docker-buildx
git clone https://github.com/opeshealthsystems/medisentria.git /opt/medisentria   # if the code is private, it asks for a sign-in
cd /opt/medisentria
CERT_EMAIL=you@example.org deploy/demo.sh start https://demo.medisentria.com
```

**With the package you were sent (`medisentria-….zip`)**, copy it to the server and unpack it instead of using `git clone`: `apt-get install -y unzip && unzip medisentria-*.zip -d /opt`. The application inside is already built, so the first start is quicker and does not depend on public download services, which sometimes refuse for a while ("too many requests"). Everything else in this guide is the same, for the demonstration and for production.

 Use an address you read for `CERT_EMAIL`; giving it accepts the terms of Let's Encrypt, which supplies the free certificate. The first start builds the application and takes several minutes. It ends by printing the **access link**. Whoever has the link can enter as any invented user, so send it only to people you invite.

Check: the link opens the site without a browser warning; the address *without* the link shows "403"; every page carries the "Demonstration only" banner.

| To | Command (in `/opt/medisentria`) |
|---|---|
| See the link again | `deploy/demo.sh link` |
| Stop, keeping what was entered / start | `deploy/demo.sh stop` / `deploy/demo.sh start` |
| Replace a leaked link, or start afresh (deletes everything entered) | `deploy/demo.sh reset`, then the first start command |
| Try the certificate again | `deploy/demo.sh renew` |
| Update | `git pull && rm -rf build/deploy apps/web/dist && deploy/demo.sh start` |

The certificate renews by itself twice a day when due. More: [demonstration.md](demonstration.md).

## 3. Production: the decisions first

The installer refuses to start while any of these is missing. Agree them in writing before the day.

| Decision | Who decides |
|---|---|
| Data controller: the organisation legally responsible, and how to reach it | Owner with counsel |
| Country profile (Cameroon is the default) and allowed backup regions | Owner with counsel |
| Where encrypted backups and the outside copy of the audit trail are kept: another disk or a mounted remote folder, in an allowed country | Owner with the hosting provider |
| Sign-in: the service in this package, or a provider you already have. **Cannot be changed later** | Owner |
| Accounts for citizens: none, packaged or your own provider; self-registration and second factor ([citizen-sign-in.md](citizen-sign-in.md)). Can be changed later | Owner with the data protection officer |
| Certificate: automatic (Let's Encrypt) or supplied by you | Technician |
| The first two administrators: two different real people, each with a telephone and an authenticator application | Owner |
| An operator (types) and a witness (watches; not one of the administrators), and the reference of the written decision | Owner |

Which provider to choose for sign-in: take the packaged one unless a national or ministry sign-in service already exists. An external one must meet section 4 of [go-live-checklist.md](go-live-checklist.md), including two-step sign-in.

## 4. Production, step by step

```
ssh root@SERVER-ADDRESS
apt-get update && apt-get -y upgrade && apt-get install -y git
git clone https://github.com/opeshealthsystems/medisentria.git /opt/medisentria
cd /opt/medisentria
deploy/install.sh prepare                     # installs Docker and writes two files to fill in
nano /etc/medisentria/decisions.env           # address, certificate, backups, administrators, operator, witness
nano /etc/medisentria/country-profile.env     # country and data controller
deploy/install.sh install
```

Each line in the two files is explained there. `install` checks everything first and lists what is missing without changing anything. It then makes the passwords, builds, starts, obtains the certificate, creates the two administrators through the audited tool, makes the first backup, proves it can be restored, and schedules the daily work. **If it stops, correct what it says and run the same command again**; it keeps data and passwords.

The backup disk must already be mounted, and mounted again after a restart (`/etc/fstab`), before you run `install`.

### Do these three things at once

1. **Seal a copy of the folder `/etc/medisentria`** on an encrypted stick in a safe, away from the server. It holds the backup passphrase and all passwords. Without it, no backup can ever be opened. Nobody can recover it for you.
2. Hand each administrator their line from `/etc/medisentria/first-accounts.txt` in person, then delete the file: `shred -u /etc/medisentria/first-accounts.txt`.
3. Note the organisation number that is shown at the end.

### First sign-in of the administrators

Each opens `https://medisentria.com`, chooses **Sign in**, enters the user name and temporary password, scans the square code with an authenticator application (Google Authenticator, Microsoft Authenticator, FreeOTP or similar), types the 6 digits, and chooses their own password (12 characters or more). Sensitive actions then ask for the password and a new code again; that is intended.

Their access ends after 30 days. Before then they must request lasting access for each other in the application, and each approve the other's request ([first-administrator.md](first-administrator.md)).

### Checks after installing

| Check | Expected |
|---|---|
| `deploy/install.sh status` | every line begins with `ok` |
| Open `https://medisentria.com` on a telephone using mobile data | the site, no warning |
| Open `http://medisentria.com` | moves to `https` |
| Open `https://medisentria.com/auth/admin/` | "not found": administration is not on the internet |
| Sign in with a correct password and a wrong code | refused |
| Restart the server (`reboot`), wait five minutes, `status` again | every line begins with `ok` |
| `systemctl list-timers 'medisentria-*'` | daily, weekly and certificate are listed |
| Look in the backup folder | today's files, ending in `.gpg` |

Then go through [go-live-checklist.md](go-live-checklist.md). Until its section 0 is signed, enter invented data only.

## 5. Daily operation

| When | Do |
|---|---|
| Every working day | `deploy/install.sh status`. The server does **not** send alarms by itself; a line starting with `PROBLEM` needs action that day |
| Always | On a shared computer, choose **Sign out** and then confirm with **Logout** on the next page; without the second step the next person could get in |
| Every week | Check that the backup folder is also copied to a second place |
| Every month | `apt-get update && apt-get -y upgrade`, restart, `status` |
| Every three months | Restore a backup on a spare server (part 7) and write down how long it took |

### People and accounts

There is no web page for accounts, on purpose. On the server:

| To | Command |
|---|---|
| Add a person | `deploy/accounts.sh add --username jean.dupont --name "Jean Dupont" --email jean@example.org --facility FACILITY-NUMBER` |
| See everyone | `deploy/accounts.sh list` |
| Forgotten password | `deploy/accounts.sh new-password jean.dupont` |
| Lost or new telephone | `deploy/accounts.sh new-code jean.dupont` |
| Person leaves | `deploy/accounts.sh disable jean.dupont`, and an administrator revokes their access in the application |
| Person changes facility | `deploy/accounts.sh move jean.dupont --facility FACILITY-NUMBER` |

Accounts for the citizen app are separate: `deploy/accounts.sh --citizens ...`, see [citizen-sign-in.md](citizen-sign-in.md). Text messages to citizens are off unless set up: [text-messages.md](text-messages.md).

Before a new password or code, confirm it is really that person by calling a number you already know. An account alone opens nothing: an administrator requests the role in the application with the **account ID** that `add` prints, and the other administrator approves. The facility number is the identifier of the facility in the application's facility register; staff without one facility (administrators, national staff) can be added without `--facility`.

## 6. Updating and going back

```
cd /opt/medisentria
git log -1 --format=%H            # note this: the version you are leaving
git pull
deploy/install.sh update
```

With a package instead of Git: keep the old folder under another name (`mv /opt/medisentria /opt/medisentria-old`), unpack the new package, and run `MEDISENTRIA_KEEP_BUILD=yes deploy/install.sh update`, which uses the application inside it. Do the same with `deploy/demo.sh start` for the demonstration, after copying the folder `deploy/demo-data` across from the old one.

It builds while people work, then stops the site for some minutes, makes a backup, and starts the new version. **If the new version does not start, it returns to the old version and its data by itself.** Choose a quiet hour and tell people.

To go back later: `deploy/install.sh rollback`, then `git checkout THE-NOTED-VERSION`. **Everything entered since the update is lost from the running system**, so the owner decides, not the technician. The replaced data is kept in the server as a second database until the next restore. Only the last update can be undone this way. See [rollback-plan.md](rollback-plan.md).

## 7. Backups and disaster

- Every night an encrypted backup of the records and of the accounts is written; copies older than `BACKUP_KEEP_DAYS` are removed after a new one succeeds.
- Every Sunday the newest backup is restored into a scratch copy and every table is counted against the backup.
- Every night new audit events are copied outside and the earlier ones compared. A line starting with `ALARM` in `/etc/medisentria/status/daily.log` means history was changed or is missing: tell the security and privacy leads at once, and change nothing.

| Situation | Do |
|---|---|
| Wrong or damaged data | `deploy/install.sh restore /path/medisentria-….dump.gpg` (the `signin-…` file of the same time must be beside it). Everything entered since that backup is lost: owner's decision |
| Server lost | New server: `prepare`; put the sealed `/etc/medisentria` folder back; make the backup folder available; point DNS to the new address; `install`; then `restore` with the newest backup |
| After any restore | The next audit copy raises an alarm for events that are gone. Record why, keep the old audit folder, and set `AUDIT_COPY_DIR` to a new empty folder |

At worst one day of work is lost, since backups are daily. Continuous backup and a second standing site are not included.

## 8. Problems and fixes

| What you see | Likely reason and fix |
|---|---|
| "These decisions are missing or wrong" | Fill in the named lines and run `install` again |
| "Port 80 (or 443) is already used by: ..." | The message names the program. Usually another web server: `systemctl disable --now nginx apache2` |
| "The certificate was not obtained" | The address does not yet lead to this server, or port 80 is closed. Fix, then run `install` again (after several failures Let's Encrypt makes you wait an hour) |
| Browser warns about the certificate | `deploy/install.sh status`, then `deploy/install.sh job certificate` |
| "The new version did not start" during an update | It has gone back by itself. Send the messages shown to the developer |
| Code from the telephone always refused | The clock is wrong. Telephone: automatic time. Server: `timedatectl` must show it is synchronised |
| "Account is disabled / invalid username or password" after several tries | Wait up to 15 minutes; five wrong tries slow an account down |
| Signed in, but no areas appear | No approved access yet for that account ID; an administrator requests it |
| Sent back to sign-in after about 30 minutes | Intended. The time is `ACCESS_MINUTES`, fixed at installation. Save work regularly |
| Backup `FAILED` | Is the backup disk mounted and not full? `df -h`, then `deploy/install.sh backup` |
| Restore drill `FAILED` | Treat it as having no backup: `deploy/install.sh backup`, then `drill`; if it fails again, call the developer |
| Disk nearly full | `docker system df`; `docker image prune` is safe. **Never** `docker system prune --volumes` or `docker volume rm`: that deletes the records |
| The site does not answer | `deploy/install.sh status`, `deploy/install.sh start`, `deploy/install.sh logs` |

When asking for help, send the output of `status` and `logs`. Never send anything from `/etc/medisentria`.

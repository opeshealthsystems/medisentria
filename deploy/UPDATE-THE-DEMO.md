# For the deployment session: update demo.medisentria.com

The demonstration already runs. This replaces the application and the invented data, and keeps the address, the access link, the certificate and the ports. Everything visitors entered is deleted (it is invented data). Allow about 15 minutes; the site is down for a few of them.

1. **Look first.** On the server, in the folder the demonstration runs from (normally `/opt/medisentria`):
   ```
   deploy/demo.sh link                                  # note it: it must be the same afterwards
   docker ps --filter name=medisentria-demo             # these containers are the demonstration
   git status --short                                   # changes made by hand on the server
   ```
   If `git status` lists files, save them (`git diff > /root/medisentria-local-changes.patch`) and tell the owner before going on. If the folder came from a zip, keep it (`mv /opt/medisentria /opt/medisentria-old`), unpack the new one, and copy `medisentria-old/deploy/demo-data` to the same place in the new folder.
2. **Update.**
   ```
   git fetch origin && git checkout main && git pull --ff-only
   rm -rf build/deploy apps/web/dist
   deploy/demo.sh refresh
   ```
   Skip the `rm` line with a zip: the application in it is already built.
3. **Check.**
   ```
   deploy/demo.sh link                                                                            # the same link
   curl -s -o /dev/null -w '%{http_code}\n' https://demo.medisentria.com/sign-in                  # 403 without the link
   curl -s https://demo.medisentria.com/healthz                                                   # "UP" (also open without the link)
   ```
   Then in a browser: open the link, choose **Dr Grace Ekani**. The start page shows charts, deadlines and figures. Choose **Samuel Ondoa**: the regional dashboard has no "No data". On a phone, open the link and choose **Amina**.

**The site is open to everyone today.** On 23 December `/sign-in` answered 200 without the link, so something in front of the demonstration (the server's own nginx) lets visitors past it. Look for a rule there that sends the `demo_access` cookie or replaces the demonstration's own rules, and remove it, unless the owner has said that the demonstration is meant to be public. The proxy in front must pass the visitor's `Host` header and cookies unchanged, and must not remove `Set-Cookie`.

If something fails: `docker compose -p medisentria-demo logs --tail 80 app migrate seed` shows why. Never use this for a real installation, and never enter information about a real person.

The logo, seals, icons and colours are in [`branding/`](../branding/README.md).

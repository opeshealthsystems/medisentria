# For the deployment session: update demo.medisentria.com

The demonstration already runs. This replaces the application and the invented data, and keeps the address, the access link, the certificate and the ports. Everything visitors entered is deleted (it is invented data). Allow about 45 minutes, most of it loading the invented data: about 5 GB, with every module busy. The site is down during the loading.

**Disk:** `df -h /` must show at least 15 GB free, better 25; with less, a small set of data is loaded instead and the output says so. To choose the small set yourself: `DEMO_DATA=small deploy/demo.sh refresh`.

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
   deploy/demo.sh open                                                                            # the owner's decision: anyone may visit
   curl -s -o /dev/null -w '%{http_code}\n' https://demo.medisentria.com/sign-in                  # 200
   curl -s https://demo.medisentria.com/healthz                                                   # "UP" (also open without the link)
   ```
   Then in a browser: open the link, choose **Dr Grace Ekani**. The start page shows charts, deadlines and figures. Choose **Samuel Ondoa**: the regional dashboard has no "No data". On a phone, open the link and choose **Amina**.

**The owner has decided that this demonstration is open to everyone** (23 December 2026). `deploy/demo.sh open` does that properly: the banner, the request limits and the rule for search engines stay. `deploy/demo.sh close` asks for the link again. If the server's own nginx in front had a rule of its own to let visitors past the link, remove that rule: it is no longer needed. That front server must pass the visitor's `Host` header and cookies unchanged, and must not remove `Set-Cookie`.

If something fails: `docker compose -p medisentria-demo logs --tail 80 app migrate seed` shows why. Never use this for a real installation, and never enter information about a real person.

The logo, seals, icons and colours are in [`branding/`](../branding/README.md). They are already built into the site: updating the site installs them, nothing is copied by hand and no other logo or colour is put in their place. To prove the running site has them, from the folder of the demonstration:

```
for f in favicon.svg seal.svg seal-light.svg app-icon-512.png apple-touch-icon.png og-image.png; do
  curl -fsS "$(deploy/demo.sh link | grep -oE 'https://[^/ ]+' | head -1)/$f" | cmp - "apps/web/public/$f" && echo "$f is the agreed one"
done
```

Six lines must appear. If one is missing, the site still runs an older version, or something in front of it (a cache, another web server) answers in its place.

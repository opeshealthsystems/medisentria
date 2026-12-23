"""Signs in to an installed package the way a person does (real sign-in pages, password, one-time code) and calls the API. Used by deploy/install-verify.sh; standard library only.
usage: verify-signin.py enrol|again|citizen|citizen-closed <state file> <site address> [<user name> <temporary password> ...]"""
import base64, hashlib, hmac, html, http.cookiejar, json, os, re, secrets, socket, ssl, struct, sys, time, urllib.error, urllib.parse, urllib.request

mode, state_file, site = sys.argv[1:4]
lookup = socket.getaddrinfo
socket.getaddrinfo = lambda host, port, *a, **k: lookup("127.0.0.1" if host == urllib.parse.urlsplit(site).hostname else host, port, *a, **k)
people = mode.startswith("citizen")  # the citizens' own accounts, never the staff ones
issuer = site + "/auth/realms/medisentria" + ("-citizens" if people else "")
client, wanted = ("medisentria-citizen", "openid citizen:self") if people else ("medisentria-web", "openid foundation:read foundation:write surveillance:read surveillance:write")
tls = ssl._create_unverified_context()  # the test certificate authority is not a public one; the certificate itself is checked in install-verify.sh


def check(what, ok, detail=""):
    print(("ok   " if ok else "FAIL ") + what + ("" if ok else f": {detail}"))
    if not ok: sys.exit(1)


class Stay(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None if newurl.startswith(site + "/sign-in") else super().redirect_request(req, fp, code, msg, headers, newurl)


class Browser:
    def __init__(self): self.open = urllib.request.build_opener(urllib.request.ProxyHandler({}), urllib.request.HTTPSHandler(context=tls), urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()), Stay()).open

    def go(self, url, form=None, headers={}):
        try: r = self.open(urllib.request.Request(url, urllib.parse.urlencode(form).encode() if form is not None else None, headers), timeout=30)
        except urllib.error.HTTPError as e: r = e
        self.status, self.location, self.page = r.status, r.headers.get("Location", ""), r.read().decode()
        return self

    def authorize(self, **extra):
        self.verifier = secrets.token_urlsafe(48)
        challenge = base64.urlsafe_b64encode(hashlib.sha256(self.verifier.encode()).digest()).rstrip(b"=").decode()
        q = {"response_type": "code", "client_id": client, "redirect_uri": site + "/sign-in", "scope": wanted, "state": "s", "code_challenge": challenge, "code_challenge_method": "S256", **extra}
        return self.go(issuer + "/protocol/openid-connect/auth?" + urllib.parse.urlencode({k: v for k, v in q.items() if v is not None}))

    def submit(self, **fields):
        form = re.search(r'<form[^>]*action="([^"]+)"', self.page)
        check("the sign-in page has a form", bool(form), f"{self.status} {self.page[:1500]}")
        hidden = {n: html.unescape(v) for tag in re.findall(r'<input[^>]*type="hidden"[^>]*>', self.page) for n in re.findall(r'name="([^"]+)"', tag) for v in re.findall(r'value="([^"]*)"', tag)}
        return self.go(html.unescape(form[1]), {**hidden, **fields})

    def signed_in(self): return self.status == 302 and "code=" in self.location

    def token(self):
        code = urllib.parse.parse_qs(urllib.parse.urlsplit(self.location).query)["code"][0]
        self.go(issuer + "/protocol/openid-connect/token", {"grant_type": "authorization_code", "code": code, "client_id": client, "redirect_uri": site + "/sign-in", "code_verifier": self.verifier})
        body = json.loads(self.page); check("the one-time answer is exchanged for access", "access_token" in body, body)
        check("no long-lived token is issued", "refresh_token" not in body, body.keys())
        self.access = body["access_token"]; part = self.access.split(".")[1]
        self.claims = json.loads(base64.urlsafe_b64decode(part + "=" * (-len(part) % 4)))
        return self


used = {}
def code(user):
    """Each code works once, so wait for the next one when it was just used."""
    secret = base64.b32decode(user["secret"] + "=" * (-len(user["secret"]) % 8))
    while (step := int(time.time()) // 30) <= user.get("step", 0): time.sleep(1)
    user["step"] = step; save()
    digest = hmac.new(secret, struct.pack(">Q", step), hashlib.sha1).digest(); at = digest[-1] & 15
    return f"{(struct.unpack('>I', digest[at:at + 4])[0] & 0x7fffffff) % 1000000:06d}"


def api(browser, method, path, body=None):
    req = urllib.request.Request(site + "/api/v1" + ("" if people else "/foundation") + path, json.dumps(body).encode() if body else None, {"Authorization": "Bearer " + browser.access, "Content-Type": "application/json"}, method=method)
    try: r = Browser().open(req, timeout=30)
    except urllib.error.HTTPError as e: r = e
    text = r.read().decode()
    return r.status, (json.loads(text) if text else {})


def full(browser, user, password=None): return browser.submit(username=user["name"], password=password or user["password"], credentialId="").submit(otp=code(user))
def grant(subject): return {"requestId": secrets.token_hex(4) + "-1111-4111-8111-" + secrets.token_hex(6), "subject": subject, "role": "security_admin", "resourceScope": "tenant", "purpose": "foundation_administration", "validFrom": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime(time.time() - 60)), "validTo": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime(time.time() + 5 * 86400))}
def save():
    with open(os.open(state_file, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600), "w") as f: json.dump(users, f)


def enrol(user):
    b = Browser().authorize(); check("the sign-in page opens", b.status == 200 and 'name="password"' in b.page, b.status)
    b.submit(username=user["name"], password="wrong-password-1"); check("a wrong password is refused", b.status == 200 and not b.signed_in(), b.status)
    b.submit(username=user["name"], password=user["temporary"])
    done = {"code": False, "password": False}
    while not b.signed_in():
        if 'name="totpSecret"' in b.page and not done["code"]:
            check("without a second factor nobody gets in: it must be set up first", not b.signed_in())
            outside = Browser().go(issuer + "/protocol/openid-connect/token", {"grant_type": "password", "client_id": client, "username": user["name"], "password": user["temporary"]})
            check("a password alone gives no access by the programming route", outside.status in (400, 401), outside.status)
            raw = html.unescape(re.search(r'name="totpSecret"[^>]*value="([^"]+)"', b.page)[1])
            user["secret"] = base64.b32encode(raw.encode()).decode().rstrip("="); done["code"] = True
            b.submit(totp=code(user), userLabel="verification")
        elif 'name="password-new"' in b.page and not done["password"]:
            done["password"] = True; b.submit(**{"password-new": "short", "password-confirm": "short"})
            check("a weak password is refused", 'name="password-new"' in b.page, b.status)
            user["password"] = secrets.token_urlsafe(18); b.submit(**{"password-new": user["password"], "password-confirm": user["password"]})
        else: check("first sign-in completes", False, f"{done} {b.status} {b.page[:3000]}")
    check("the first sign-in demanded a new password and a second factor", all(done.values()), done)
    save(); return b.token()


if mode == "enrol":
    users = [{"name": n, "temporary": p} for n, p in zip(sys.argv[4::2], sys.argv[5::2])]
    first = enrol(users[0]); second = enrol(users[1])
    me = first.claims["sub"]; other = second.claims["sub"]
    for c in ("tenant_id", "facility_id", "auth_time"): check(f"the access carries {c}", c in first.claims, first.claims)
    check("the access is for this application only", first.claims["aud"] == "medisentria", first.claims["aud"])
    check("the access is short", first.claims["exp"] - first.claims["iat"] <= 3600, first.claims)
    status, body = api(first, "GET", "/access/me"); check("the first administrator is recognised by the application", status == 200 and sorted(body["roles"]) == ["security_admin", "tenant_admin"], (status, body))
    asked = grant(other); status, body = api(second, "POST", "/access/grants", asked); check("the second administrator requests lasting access", status == 200, (status, body))
    decide = lambda request: api(first, "POST", f"/access/grants/{request['requestId']}/decision", {"decision": "APPROVE", "approvalRef": "verify:1"})
    status, body = decide(asked); check("a sensitive action is refused before a two-step sign-in", (status, body.get("reason")) == (403, "STEP_UP_REQUIRED"), (status, body))
    before = first.claims["auth_time"]; time.sleep(2)
    again = first.authorize(); check("a second visit does not ask again", again.signed_in(), again.status)
    check("a second visit does not pretend to be a fresh sign-in", first.token().claims["auth_time"] == before, first.claims)
    first.authorize(max_age="0", prompt="login"); check("a sensitive action asks for the person again", not first.signed_in() and 'name="password"' in first.page, first.status)
    first.submit(username=users[0]["name"], password=users[0]["password"], credentialId=""); check("the password alone does not complete it", not first.signed_in() and 'name="otp"' in first.page, first.page[:1500])
    first.submit(otp="000000"); check("a wrong code is refused", not first.signed_in(), first.location)
    first.submit(otp=code(users[0])); check("password and code complete it", first.signed_in(), first.page[:1500]); first.token()
    check("the access says that two steps were used, just now", set(first.claims["amr"]) == {"pwd", "mfa"} and first.claims["auth_time"] > before, first.claims)
    status, body = decide(asked); check("the sensitive action is now accepted", status == 200 and body["state"] == "APPROVED", (status, body))
    own = grant(other); api(first, "POST", "/access/grants", own); status, body = decide(own); check("nobody approves their own request", body.get("reason") == "SELF_APPROVAL", (status, body))
    for what, change in {"another return address": {"redirect_uri": "https://elsewhere.invalid/sign-in"}, "a longer return address": {"redirect_uri": site + "/sign-in/other"}}.items():
        b = Browser().authorize(**change); check(f"sign-in does not return to {what}", b.status == 400, b.status)
    b = Browser().authorize(code_challenge=None, code_challenge_method=None); check("sign-in without the one-time proof (PKCE) is refused", b.status == 302 and "error=invalid_request" in b.location or b.status == 400, (b.status, b.location))
elif mode == "citizen-closed":
    b = Browser().authorize(); check("citizens can sign in, but no longer open an account themselves", 'name="password"' in b.page and "login-actions/registration" not in b.page, b.page[:1500])
elif mode == "citizen":
    users = [{"name": "invented.citizen", "password": secrets.token_urlsafe(18)}]; me = users[0]
    b = Browser().authorize(); link = re.search(r'href="([^"]*login-actions/registration[^"]*)"', b.page); check("a person may open an account", bool(link), b.page[:1500])
    b.go(urllib.parse.urljoin(site, html.unescape(link[1]))); check("the form asks for a user name and a password only", 'name="password-confirm"' in b.page and not re.search(r'name="(email|firstName|lastName|tenant_id|facility_id)"', b.page), b.page[:3000])
    b.submit(username=me["name"], password=me["password"], **{"password-confirm": me["password"]})
    if not b.signed_in():
        check("a second factor is demanded before the first access", 'name="totpSecret"' in b.page, b.page[:3000])
        raw = html.unescape(re.search(r'name="totpSecret"[^>]*value="([^"]+)"', b.page)[1]); me["secret"] = base64.b32encode(raw.encode()).decode().rstrip("=")
        b.submit(totp=code(me), userLabel="verification")
    check("the account is open", b.signed_in(), b.page[:3000]); b.token(); save()
    check("the access carries the citizen permission and no staff permission", "citizen:self" in b.claims["scope"].split() and not re.search(r"(foundation|surveillance):", b.claims["scope"]), b.claims["scope"])
    status, body = api(b, "GET", "/my-health"); check("a new account shows nothing until a health centre links it", status == 200 and body["linked"] is False, (status, body))
    for page in ("/foundation/access/me", "/community/citizen-requests/inbox", "/surveillance/signals"): status, body = api(b, "GET", page); check(f"a citizen cannot reach staff pages: {page}", status == 403, (status, body))
    outside = Browser().go(site + "/auth/realms/medisentria/protocol/openid-connect/auth?" + urllib.parse.urlencode({"response_type": "code", "client_id": "medisentria-citizen", "redirect_uri": site + "/sign-in", "scope": "openid"})); check("the staff accounts know no citizens' app", outside.status == 400, outside.status)
else:
    users = json.load(open(state_file))
    b = Browser().authorize(); full(b, users[0]); check("the administrator signs in with password and code", b.signed_in(), b.page[:1500])
    status, body = api(b.token(), "GET", "/access/me"); check("the application answers with the same access", status == 200 and "security_admin" in body["roles"], (status, body))

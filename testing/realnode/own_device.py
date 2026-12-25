"""own_device.py <leg> <ver> <base port> <test port>: what only the device itself may do, asked for by the real app and by other names. A first run on an empty home, sign out,
sign in with the name and the password, "stay signed in" asked for; then a second device joins in its app. Then the same routes once more by hand: with the Host an app
uses (127.0.0.1, localhost, a name without a dot) and with one a page on the internet would bring (a name with a dot). The sign-in through a browser is only asked where it
would lead; nothing is opened and nobody signs in there. The app's folder is private (0700), so that it keeps a sign-in."""
from http.client import HTTPConnection
from legs import *
leg, ver, base, tp = sys.argv[1], sys.argv[2], int(sys.argv[3]), int(sys.argv[4]); hub = [f"127.0.0.1:{base}"]; bad = []
s = Dev(leg, "s", base, ver=ver); a, d = Dev(leg, "a", base + 4, tp, ver=ver, dial=hub), Dev(leg, "d", base + 8, tp + 1, ver=ver, dial=hub)
for x in (a, d): (x.dir / "jhome").mkdir(exist_ok=True); (x.dir / "jhome").chmod(0o700)


def ask(host, method, path, body=None, token=None):
    """One request to A's own port with this Host. (status, reason or where it leads)."""
    c = HTTPConnection("127.0.0.1", a.port + 1, timeout=15); h = {"Host": f"{host}:{a.port + 1}", "Content-Type": "application/json", **({"Authorization": f"Bearer {token}"} if token else {})}
    c.request(method, path, json.dumps(body) if body is not None else None, h); r = c.getresponse(); t = r.read().decode("utf-8", "replace")
    try: j = json.loads(t)
    except ValueError: j = {}
    to = r.getheader("Location") or ""; return r.status, (j.get("reason_id") or (j.get("detail") if isinstance(j.get("detail"), str) else "") or re.sub(r"[?#].*", "", to))[:80]


try:
    s.node_up(); s.claim_cli(); settle(a); reopen(a); rc = a.setup("new_id"); a.say(f"RESULT the first run on an empty home: rc {rc}, on {a.d.screen()}"); bad += ["first run"] if rc else []
    a.tap("destination_me"); a.tap("nav_me_id"); time.sleep(2); a.d.scroll_to("btn_logout"); a.tap("btn_logout"); time.sleep(1.5); [a.tap(e.test_tag) for e in a.has("btn_sign_out_confirm")]; out = bool(until("signed out", lambda: a.d.screen() == "Login", 60, soft=True)); a.still("signed-out")
    w = signin(a); a.still("signed-in"); a.say(f"RESULT signed out {out}; signed in again: {w}"); bad += [] if out and w == "CommunityChats" else ["sign-in"]; a.login()
    settle(d); reopen(d); code = a.api("POST", "/v1/self/add-device", {})[1]["code"]; d.tap("btn_setup_you_add_device"); time.sleep(1); d.d.input("input_add_device_name", "Kitchen phone"); d.d.input("input_add_device_contact", code, verify=False); time.sleep(1.5); d.d.scroll_to("btn_add_device_send"); d.tap("btn_add_device_send")
    link = until("the request", lambda: next((str(x["link"]) for x in (a.api("GET", "/v1/self/add-device")[1] or {}).get("requests") or []), None), 120, 1, soft=True)
    if link:
        a.api("POST", f"/v1/self/add-device/{link}/confirm", {}, timeout=90)
        for tag in ("step_setup_you__next.you", "step_setup_secure__next.secure", "step_setup_private__next.private", "step_setup_review__next.review"): until(tag, lambda: d.has(re.escape(tag)), 90, .5); d.d.click(tag); time.sleep(1.5)
        until("the shell", lambda: d.has("destination_chats|btn_direct_connect_not_now"), 120, .5, soft=True)
        for _ in range(3):                                       # the router question, if it comes: only ever Not now
            time.sleep(1)
            try: [d.d.click(e.test_tag) for e in d.has("btn_direct_connect_not_now")]
            except DriverError: pass
        until("the shell", lambda: d.has("destination_chats"), 60, .5, soft=True); d.still("second-device")
    page = d.d.screen(); d.say(f"RESULT the second device joined: request {bool(link)}, on {page}"); bad += [] if page == "CommunityChats" else ["second device"]
    # ── by hand, with the Host an app brings and with others ──
    for host in ("127.0.0.1", "localhost", "my-mac", "my-mac.example.org"):
        got = {"remember": ask(host, "POST", "/v1/auth/remember", {}, a.token), "add a device": ask(host, "GET", "/v1/self/add-device", None, a.token), "sign in": ask(host, "POST", "/v1/auth/login", {"username": a.user, "password": PASSWORD}),
               "join": ask(host, "GET", "/v1/setup/add-device"), "health": ask(host, "GET", "/health"), "contacts, with the session": ask(host, "GET", "/v1/contacts", None, a.token), "setup status": ask(host, "GET", "/v1/setup/status"), "providers": ask(host, "GET", "/v1/auth/oauth/providers"), "through the browser": ask(host, "GET", "/v1/auth/oauth/google/login")}
        a.say(f"RESULT Host {host}: {got}")
        if "." not in host.replace("127.0.0.1", "") and any(got[k][0] >= 400 for k in ("remember", "add a device", "sign in", "setup status")): bad.append(f"Host {host}")
    a.say(f"RESULT not as it should be: {bad or 'nothing'}")
finally:
    for x in (a, d): x.app_down()
    for x in (a, d, s): x.node_down()
for x in (s, a, d):
    t = "".join((x.dir / f).read_text(errors="replace") for f in ("node.log", "app.log") if (x.dir / f).exists()); x.say(f"RESULT panics in its log: {t.count('panicked at')}")
sys.exit(bool(bad))

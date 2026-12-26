"""update_stay.py <leg> <ver> <base port> <test port> [cases, by commas]: the app's update on one home and one server (`APPJAR_OLD`, then `APPJAR`). Who has to sign
in again, what the app says about it, and is everything still there? A home is made with the old app: a contact, a chat with messages, a group, a name, a file.
Then it is closed as each case says, and opened with the new app:
  every    "Require sign-in every time" is on: sign in with the name and the password, in the old app as in the new
  stay     it is off, as by default where no other account of the computer can read what is kept: signed in before the update and after it
  none     off, but what was kept is gone: sign in again
  session  off, and only the session was kept, not the token that renews it: what the new app does with a session that doesn't say whose it is
  spoiled  off, but what is kept can't be read: sign in again, and the sentence that says so
  out      off, and signed out in the old app: sign in again
  away     off, and the first start of the new app is connected to another device; the start after it is at home again: signed in there
With `NEWVER=<ver>` the new app brings that server for this home, as a release of both does; the other person keeps the old one, and a new message goes each way.
Not played: a sign-in with Google or Apple (nobody can sign in with one here)."""
import base64, shutil
from legs import *
leg, ver, base, tp = sys.argv[1], sys.argv[2], int(sys.argv[3]), int(sys.argv[4]); cases = (sys.argv[5] if len(sys.argv) > 5 else "stay,every,session,none,spoiled,out,away").split(","); OLD = os.environ["APPJAR_OLD"]; NEW = os.environ["APPJAR"]; OK = (200, 201, 202); hub = [f"127.0.0.1:{base}"]; bad = []
NEWVER = os.environ.get("NEWVER")          # the server that comes with the new app; the others keep theirs. No way back to the old one, so one case.
if NEWVER and len(cases) > 1: sys.exit("NEWVER: one case at a time")
s = Dev(leg, "s", base, ver=ver); a = Dev(leg, "a", base + 4, tp, ver=ver, dial=hub); b = Dev(leg, "b", base + 8, ver=ver, dial=hub)
OF_OLD = ("access_token", "legacy_slot_read", "own_fed_id_name", "remember_token", "remember_token_issued_at", "require_sign_in_every_time", "setup_name_typed", "sign_in_method")
CHOSEN = {"ciris_language": "de", "brightness_preference": "DARK", "color_theme": "FOREST", "live_background_enabled": "false"}
(a.dir / "jhome").mkdir(exist_ok=True); (a.dir / "jhome").chmod(0o700)          # as a person's own folder is: the app keeps a sign-in only where no other account can read it


def kept(*how):
    o = subprocess.run(["java", str(HERE / "java/Kept.java"), str(a.home), *how], capture_output=True, text=True).stdout
    return dict(l.split(" ", 1) for l in o.splitlines() if re.fullmatch(r"\S+ [0-9a-f]{6}", l))


def snap():
    g = lambda p: a.api("GET", p)[1] or {}
    return {"name": g("/v1/self/name").get("display_name"), "contacts": sorted(c.get("key_id", "") for c in g("/v1/contacts").get("contacts", [])),
            "rooms": sorted(str((c.get("community_id"), c.get("member_count"), c.get("name"))) for c in g("/v1/communities").get("communities", [])),
            "messages": sorted(m.get("body") or "" for m in g(f"/v1/chat/{room}/messages").get("messages", []) if "old" in (m.get("body") or "")), "file": len(g(f"/v1/chat/{room}/files/{fid}").get("data_base64") or "")}


def opened(jar, tag):
    """Starts the app, says where it came to and what it said on the way there. The page, or None."""
    if NEWVER and jar == NEW: a.setver(NEWVER)
    a.jar = jar; settle(a); said = []; a.app_up(); t = time.monotonic(); page = None
    while time.monotonic() - t < 150:
        try: tr = a.d.tree(); page = a.d.screen()
        except DriverError: time.sleep(.5); continue
        for e in tr:
            if e.text and re.search(r"sign.?in|signed|meld(en|e|et) |anmeld|angemeldet", e.text, re.I) and e.text not in said: said.append(e.text)
        if page not in ("Startup", "", "unknown", None) and time.monotonic() - t > 3: break
        time.sleep(.25)
    time.sleep(3); page = a.d.screen(); a.still(f"{tag}-first-page"); a.say(f"{tag}: opened on {page} after {time.monotonic() - t:.0f} s; said about signing in: {said[:6]}"); return page


def lock(on, tag):
    """"Require sign-in every time" as the case wants it, set in the old app; then the old app's own next start, which has to agree."""
    a.tap("destination_me"); a.tap("nav_me_preferences"); time.sleep(2)
    if not a.has("opt_require_sign_in"): a.tap("nav_epistemic_agent_settings"); time.sleep(2)
    a.d.scroll_to("opt_require_sign_in"); state = lambda: next((e.text for e in a.has("opt_require_sign_in")), None); was = state()
    if was != str(on).lower():
        a.tap("opt_require_sign_in"); time.sleep(3); a.still(f"{tag}-lock")
        if a.has("input_username") or a.has("btn_local_login"): signin(a)
        until("the switch", lambda: state() == str(on).lower() or None, 20, soft=True)
    a.say(f"{tag}: 'every time' was {was}, is {state()}"); close_all(a); page = opened(OLD, f"{tag}-old"); a.say(f"{tag}: the old app's own next start: {page}")
    if (page == "Login") != on: bad.append(f"{tag}: the old app opened on {page}")
    if page == "Login": signin(a)


def there(tag):
    a.token = None; a.login(); now = snap(); d = {k: (before[k], now[k]) for k in before if before[k] != now[k]}; a.say(f"RESULT {tag}: {'everything there' if not d else 'DIFFERENT ' + json.dumps(d)[:600]}")
    if d: bad.append(tag)
    for page, name in (("destination_chats", "chats"), ("destination_people", "people"), ("destination_me", "me")): a.tap(page); time.sleep(3); a.still(f"{tag}-{name}")


def talk_by_node():
    """A new message each way after the update, over the nodes: the seconds until it is there, None where it never came."""
    took = {}
    for x, y in ((a, b), (b, a)):
        w = f"new from {x.name} {uuid.uuid4().hex[:5]}"; until("sent", lambda: x.api("POST", f"/v1/chat/{room}/messages", {"body": w}, timeout=60)[0] in OK, 90, 2); t = time.monotonic()
        got = until("it arrives", lambda: w in [m.get("body") for m in (y.api("GET", f"/v1/chat/{room}/messages")[1] or {}).get("messages", [])], 90, .3, soft=True); took[f"{x.name} to {y.name}"] = round(time.monotonic() - t, 1) if got else None
    a.say(f"RESULT new messages, seconds: {took}"); return took


try:
    s.node_up(); s.claim_cli(); b.node_up(); b.claim_cli(); b.api("PUT", "/v1/self/name", {"display_name": "Noor Haddad"}); a.jar = OLD; settle(a); w = reopen(a); assert w != "Setup" or a.setup("new_id") == 0; a.login(); a.api("PUT", "/v1/self/name", {"display_name": "Maya Chen"})
    for x, y in ((a, b), (b, a)): until("added", lambda: x.api("POST", "/v1/contacts", {"key_id": code_of(y)["code"]}, timeout=60)[0] in OK, 60, 2)
    until("A asks for a chat", lambda: a.api("POST", "/v1/chat", {"key_id": b.c["person"]}, timeout=90)[0] in OK, 120, 3)
    room = until("the chat", lambda: ([b.api("POST", f"/v1/self/invites/{i['proposal_id']}/accept", {}, timeout=60) for i in (b.api("GET", "/v1/self/invites")[1] or {}).get("invites", [])], next((c for m, c in members(a) if m == 2 and (m, c) in members(b)), None))[1], 180, 2)
    for i in range(6): until("sent", lambda: (a, b)[i % 2].api("POST", f"/v1/chat/{room}/messages", {"body": f"old message {i}"}, timeout=60)[0] in OK, 90, 2)
    fid = until("the file", lambda: (a.api("POST", f"/v1/chat/{room}/files", {"name": "list.txt", "data_base64": base64.b64encode(b"kept across the update\n" * 40).decode()}, timeout=60)[1] or {}).get("attestation_id"), 60, 2); a.api("POST", "/v1/communities", {"name": "Garden"}); time.sleep(8); before = snap(); a.say(f"before: contacts {len(before['contacts'])}, rooms {len(before['rooms'])}, messages {len(before['messages'])}, file {before['file']}, name {before['name']}")
    # Settings somebody chose, written as the app writes them: German, dark, another palette, no moving background.
    close_all(a); [kept("put", k, v) for k, v in CHOSEN.items()]; a.say(f"the old app with them: {opened(OLD, 'chosen')}"); [signin(a) for _ in range(1) if a.d.screen() == "Login"]
    for case in cases:
        lock(case == "every", case)
        if case == "out":
            a.tap("destination_me"); a.tap("nav_me_id"); time.sleep(2); a.tap("btn_logout"); time.sleep(1.5); [a.tap(e.test_tag) for e in a.has("btn_sign_out_confirm")]; until("signed out", lambda: a.d.screen() == "Login", 60, soft=True)
        close_all(a); had = kept(); a.say(f"{case}: kept before {sorted(had)}")
        for k in kept():
            if k not in OF_OLD and k not in CHOSEN: kept("drop", k)                                  # what a new app of an earlier case wrote: the update is from the old app alone
        if case in ("none", "spoiled"): [kept("drop" if case == "none" else "spoil", k) for k in ("remember_token", "access_token")]
        if case == "session": kept("drop", "remember_token")
        if case == "away":
            # By this computer's address in its network: another CIRIS under 127.0.0.1 would count as this device. B listens on 127.0.0.1 alone, so nothing answers there.
            lan = next((x for i in ("en0", "en1") if (x := subprocess.run(["ipconfig", "getifaddr", i], capture_output=True, text=True).stdout.strip())), "nobody.local")
            kept("put", "current_server_url", f"http://{lan}:{b.port + 1}"); page = opened(NEW, "away-there"); a.say(f"RESULT away: connected to another device at its start, it opens on {page}"); close_all(a); kept("drop", "current_server_url")
        page = opened(NEW, f"{case}-new"); want = "CommunityChats" if case in ("stay", "away") else "Login"
        if page != want: bad.append(f"{case}: opened on {page}, not {want}"); a.say(f"RESULT {case}: opened on {page}, NOT {want}")
        else: a.say(f"RESULT {case}: opened on {page}, as it should: {'no sign-in' if want != 'Login' else 'sign in again'}")
        if page == "Login": signin(a); time.sleep(4)
        there(case); now = kept(); lost = sorted(k for k in had if k not in now); moved = sorted(k for k in had if k in now and had[k] != now[k]); a.say(f"{case}: settings gone {lost}, changed {moved}, new {sorted(k for k in now if k not in had)}")
        for k in CHOSEN:
            if k not in now or had.get(k) != now[k]: bad.append(f"{case}: {k} {'gone' if k not in now else 'written anew'}")
        if NEWVER:
            a.say(f"RESULT {case}: servers now {[(x.name, (http('GET', x.url + '/health', timeout=5)[1] or {}).get('version')) for x in (a, b)]}"); ways = talk_by_node()
            if None in ways.values(): bad.append(f"{case}: a new message")
        close_all(a); page = opened(NEW, f"{case}-again"); a.say(f"RESULT {case}: the start after that opens on {page}"); bad.extend([f"{case}: again {page}"] if (page == "Login") != (case == "every") else [])
        if page == "Login": signin(a)
        if case != cases[-1]: close_all(a); opened(OLD, f"{case}-old-again"); [signin(a) for _ in range(1) if a.d.screen() == "Login"]
    a.say(f"RESULT {len(cases)} cases; not as it should be: {bad or 'nothing'}")
finally:
    a.app_down()
    for x in (a, b, s): x.node_down()
sys.exit(bool(bad))

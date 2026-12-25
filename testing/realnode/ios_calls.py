"""ios_calls.py <leg> <ver of the other person's node> <base port> [times a chat is opened]: chats and calls in the iOS simulator. The app is up already, in
test mode and owned (docs/local-ios.md). Noor, a node alone, is added in the app by her code, the app starts the chat and she accepts. The chat is opened so many
times from Chats; then Noor calls twice (answered, she hangs up; answered, the app hangs up) and the app calls once. After each step: is the app still there?
A picture after each press. Exit 1 where the app ended or a step wasn't possible. What iOS draws itself is never pressed."""
from legs import *
leg, ver, base = sys.argv[1], sys.argv[2], int(sys.argv[3]); times = int((sys.argv[4:] or ["5"])[0]); OK = (200, 201, 202); bad = []; n = 0
b = Dev(leg, "b", base, ver=ver, dial=["127.0.0.1:4242"]); app = TestAutomationServer("http://127.0.0.1:9091", timeout=25); out = R / "evidence" / leg


def there():
    for _ in range(3):
        try: app.tree(); return True
        except DriverError: time.sleep(2)
    return False


def has(p): return [e for e in app.tree() if re.fullmatch(p, e.test_tag)]
def look(name):
    global n; n += 1; time.sleep(1.5); subprocess.run(["xcrun", "simctl", "io", "booted", "screenshot", str(out / f"{n:02d}-{name}.png")], capture_output=True)
    assert there(), f"THE APP HAS ENDED at {name}"


def press(p, name, wait=25):
    f = until(p, lambda: has(p), wait, .4, soft=True)
    if not f: bad.append(f"{name}: {p}"); b.say(f"NOT THERE: {p} for {name}; {[e.test_tag for e in app.tree()][:40]}"); look(f"{name}-missing"); return False
    for i in range(8):
        try: app.click(f[0].test_tag); break
        except DriverError as e:                                          # below the fold
            if i == 7 or "off screen" not in str(e): raise
            app._call("POST", "/scroll", {"testTag": f[0].test_tag, "amount": 600}); time.sleep(1)
    look(name); return True


def home(tag):
    for _ in range(4):
        if has(tag): break
        if has("btn_nav_back"): app.click("btn_nav_back"); time.sleep(1.5)
    return press(tag, tag.removeprefix("destination_"))


def call(video=False): st, r = b.api("POST", f"/v1/chat/{room}/call", {"video": video, "alert": "ring"}, timeout=60); b.say(f"Noor calls: {st} {(r or {}).get('reason_id') or ''}"); return st in OK
def off(): return b.api("DELETE", f"/v1/chat/{room}/call", timeout=30)[0]
def together(): j = (b.api("GET", f"/v1/chat/{room}/call", timeout=8)[1] or {}).get("joined") or {}; return len(j.get("attendees") or []) >= 2
def says(): return {e.test_tag: (e.text or "")[:60] for e in app.tree() if re.match(r"(txt|state|btn|row)_call", e.test_tag)}


def answered(name):
    """The ring in the app, its answer, and both in the call."""
    if not press(r"btn_call_answer_.*", f"{name}-answered", 45): return False
    if has("btn_call_voice"): press("btn_call_voice", f"{name}-voice", 5)
    b.api("POST", f"/v1/chat/{room}/call", {"video": False}, timeout=60)
    both = bool(until("both in the call", together, 45, 1, soft=True)); look(f"{name}-in-the-call"); time.sleep(8); look(f"{name}-later"); b.say(f"RESULT {name}: both in the call {both}; the app says {says()}")
    if not both: bad.append(f"{name}: not both in the call")
    return both


try:
    b.node_up(); b.claim_cli(); b.api("PUT", "/v1/self/name", {"display_name": "Noor Haddad"}); home("destination_people")
    if not has("input_contacts_add_key"): press("btn_contacts_add_open", "add-open")
    app.input("input_contacts_add_key", code_of(b)["code"], verify=False); press("btn_contacts_add_submit", "add-sent")
    if until("the add's question", lambda: has("btn_contacts_add_confirm"), 5, .3, soft=True): press("btn_contacts_add_confirm", "add-confirmed")
    me = until("Noor hears of the app's person", lambda: next((r for r in (b.api("GET", "/v1/contacts/requests")[1] or {}).get("requests") or []), None) or (b.api("GET", "/v1/self/invites")[1] or {}).get("invites"), 90, 2, soft=True); b.keep("heard", me)
    row = r"btn_contacts_(chat|open_chat|start_chat|message)_" + re.escape(b.c["person"]); b.say(f"on People: {[e.test_tag[:60] for e in has(r'btn_contacts_.*')]}")
    if has(row): press(row, "chat-asked"); [press(e.test_tag, "chat-confirmed", 3) for e in has(r"btn_\w*(chat|start)\w*_confirm|btn_chats_start_confirm")[:1]]
    def accept():
        for i in (b.api("GET", "/v1/self/invites")[1] or {}).get("invites", []): b.api("POST", f"/v1/self/invites/{i['proposal_id']}/accept", {}, timeout=60)
        for r in (b.api("GET", "/v1/contacts/requests")[1] or {}).get("requests") or []: b.api("POST", "/v1/contacts", {"key_id": r.get("requester_key_id")}, timeout=60)
        return next((c for m, c in members(b) if m == 2), None)
    room = until("the chat at Noor's", accept, 180, 2); them = until("who that is", lambda: next((c.get("chat_with") for c in (b.api("GET", "/v1/communities")[1] or {}).get("communities", []) if c.get("community_id") == room), None), 60, 2); until("a message goes", lambda: b.api("POST", f"/v1/chat/{room}/messages", {"body": "Shall we call later?"}, timeout=60)[0] in OK, 90, 2)
    # ── the chat, opened again and again ──
    for i in range(times): home("destination_chats"); press(re.escape(f"btn_community_chats_open_pair.{room}"), f"chat-{i + 1}", 90); time.sleep(6); look(f"chat-{i + 1}-later")
    b.say(f"RESULT the chat was opened {times} times and the app is there")
    # ── Noor calls, twice ──
    if call() and answered("call-1"): off(); time.sleep(6); look("call-1-she-hung-up")
    if has("btn_call_leave"): press("btn_call_leave", "call-1-left")
    off(); home("destination_chats"); time.sleep(12)
    if call() and answered("call-2"): press("btn_call_leave", "call-2-hung-up"); time.sleep(4)
    off(); home("destination_chats"); time.sleep(12)
    # ── the app calls ──
    press(re.escape(f"btn_community_chats_open_pair.{room}"), "chat-again"); press("btn_chat_call", "call-3")
    if has("btn_call_voice"): press("btn_call_voice", "call-3-voice")
    rung = until("it rings at Noor's", lambda: (b.api("GET", "/v1/calls/ringing", timeout=5)[1] or {}).get("ringing"), 45, .5, soft=True); b.api("POST", f"/v1/chat/{room}/call", {"video": False}, timeout=60)
    both = bool(until("both in the call", together, 45, 1, soft=True)); time.sleep(6); look("call-3-in-the-call"); b.say(f"RESULT call-3: rang {bool(rung)}, both in the call {both}"); press("btn_call_leave", "call-3-hung-up", 8); off(); time.sleep(3); look("the-end")
    # ── a group of hers, joined in the app and opened ──
    group = b.api("POST", "/v1/communities", {"name": "Garden"})[1]["community_id"]
    home("destination_chats"); time.sleep(3); stood = {e.test_tag for e in has(r"btn_invitation_accept_.*")}          # those of earlier rounds: nobody is behind them any more
    until("the app's person is invited", lambda: b.api("POST", f"/v1/communities/{group}/invites", {"key_id": them}, timeout=60)[0] in OK, 120, 3); t = time.monotonic()
    new = until("the invitation, on the open page", lambda: next((e.test_tag for e in has(r"btn_invitation_accept_.*") if e.test_tag not in stood), None), 180, 1, soft=True); b.say(f"RESULT the group's invitation stands on the open page after {time.monotonic() - t:.0f} s: {bool(new)}")
    if press(re.escape(new or "no invitation"), "group-invited", 3):
        for e in has(r"btn_\w*accept\w*_confirm")[:1]: press(e.test_tag, "group-accepted", 3)
        for p in until("somebody to be voiced for", lambda: (b.api("GET", f"/v1/chat/{group}/pending")[1] or {}).get("pending"), 60, 2, soft=True) or []: b.api("POST", f"/v1/chat/{group}/pending/{p.get('row')}/voice", {})
        until("both in the group", lambda: (2, group) in members(b), 180, 2, soft=True); until("a message goes", lambda: b.api("POST", f"/v1/chat/{group}/messages", {"body": "The tomatoes are ripe."}, timeout=60)[0] in OK, 90, 2, soft=True)
        home("destination_chats"); press(re.escape(f"btn_community_chats_open_room.{group}"), "group", 90); time.sleep(6); look("group-later"); home("destination_chats")
    b.say(f"RESULT the app is there after {n} pictures in {out}; not possible: {bad or 'nothing'}")
except AssertionError as e: bad.append(str(e)); b.say(f"RESULT {e}")
finally: b.node_down()
sys.exit(bool(bad))
